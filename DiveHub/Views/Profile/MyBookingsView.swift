import EventKit
import SwiftUI

struct MyBookingsView: View {
    /// Optional deep-link focus (`divehub://bookings?bookingId=`).
    var initialBookingId: String? = nil

    @StateObject private var localizationService = LocalizationService.shared
    @State private var bookings: [Booking] = []
    @State private var tripBookings: [Trip] = []
    @State private var isLoading = false
    @State private var errorMessage: String?
    @State private var selectedBooking: Booking?
    @State private var selectedTrip: Trip?
    @State private var selectedStatusFilter: String = "all"
    @State private var chatSheetConversation: ChatConversation?
    @State private var openChatAlertMessage: String?
    @State private var didApplyInitialFocus = false

    private var filteredBookings: [Booking] {
        if selectedStatusFilter == "all" {
            return bookings
        }
        guard let status = Booking.BookingStatus(rawValue: selectedStatusFilter) else {
            return bookings
        }
        return bookings.filter { $0.status == status }
    }

    private var showTripSection: Bool {
        selectedStatusFilter == "all" || selectedStatusFilter == Booking.BookingStatus.confirmed.rawValue
    }

    private var isEmpty: Bool {
        filteredBookings.isEmpty && (!showTripSection || tripBookings.isEmpty)
    }

    var body: some View {
        List {
            Section {
                Picker("ui_profile_status".localized, selection: $selectedStatusFilter) {
                    Text(localizationService.localizedString("all", table: "common")).tag("all")
                    ForEach([
                        Booking.BookingStatus.pending,
                        .quoted,
                        .confirmed,
                        .completed,
                        .cancelled,
                        .refunded,
                        .needsReview
                    ], id: \.self) { status in
                        Text(status.displayName).tag(status.rawValue)
                    }
                }
            } header: {
                Text(localizationService.localizedString("filterByStatus", table: "admin"))
            }

            if isLoading {
                Section {
                    ProgressView()
                        .frame(maxWidth: .infinity)
                }
            } else if isEmpty {
                if let errorMessage, !errorMessage.isEmpty {
                    Section {
                        Text(errorMessage)
                            .foregroundColor(.red)
                    }
                } else {
                    Section {
                        Text(
                            bookings.isEmpty && tripBookings.isEmpty
                                ? localizationService.localizedString("noBookingsYet", table: "common")
                                : localizationService.localizedString("noBookingsForStatus", table: "common")
                        )
                        .foregroundColor(.secondary)
                    }
                }
            } else {
                if let errorMessage, !errorMessage.isEmpty {
                    Section {
                        Text(errorMessage)
                            .foregroundColor(.red)
                            .font(.footnote)
                    }
                }

                if showTripSection && !tripBookings.isEmpty {
                    Section {
                        ForEach(tripBookings) { trip in
                            TripBookingListRow(trip: trip)
                                .contentShape(Rectangle())
                                .onTapGesture { selectedTrip = trip }
                        }
                    } header: {
                        Text(localizationService.localizedString("trips", table: "trips"))
                    }
                }

                if !filteredBookings.isEmpty {
                    Section {
                        ForEach(filteredBookings) { booking in
                            BookingListRow(
                                booking: booking,
                                onOpenChat: {
                                    Task { await openChatWithDiveCenter(for: booking) }
                                }
                            )
                            .contentShape(Rectangle())
                            .onTapGesture {
                                selectedBooking = booking
                            }
                        }
                    } header: {
                        Text(localizationService.localizedString("bookings", table: "admin"))
                    }
                }
            }
        }
        .navigationTitle(localizationService.localizedString("bookings", table: "admin"))
        .sheet(item: $selectedBooking) { booking in
            NavigationStack {
                BookingConfirmationView(booking: booking)
            }
        }
        .sheet(item: $selectedTrip) { trip in
            NavigationStack {
                TripDetailView(trip: trip, showBooking: .constant(false))
            }
        }
        .sheet(item: $chatSheetConversation) { conversation in
            NavigationStack {
                ChatDetailView(conversation: conversation)
            }
        }
        .alert(
            localizationService.localizedString("error", table: "common"),
            isPresented: Binding(
                get: { openChatAlertMessage != nil },
                set: { if !$0 { openChatAlertMessage = nil } }
            ),
            actions: {
                Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                    openChatAlertMessage = nil
                }
            },
            message: { Text(openChatAlertMessage ?? "") }
        )
        .task {
            await loadBookings()
        }
        .refreshable {
            await loadBookings()
        }
    }

    private func loadBookings() async {
        isLoading = true
        defer { isLoading = false }

        // Load sources independently so one failure does not fake-empty the other.
        var services: [Booking] = []
        var trips: [Trip] = []
        var servicesFailed = false
        var tripsFailed = false
        var firstError: Error?

        do {
            services = try await NetworkService.shared.getBookings()
                .sorted { $0.createdAt > $1.createdAt }
        } catch {
            servicesFailed = true
            firstError = error
            services = []
        }

        do {
            trips = try await NetworkService.shared.getMyBookedTrips()
        } catch {
            tripsFailed = true
            if firstError == nil { firstError = error }
            trips = []
        }

        bookings = services
        tripBookings = trips

        if servicesFailed && tripsFailed, let firstError {
            errorMessage = NetworkError.userFacingMessage(firstError)
        } else if servicesFailed || tripsFailed {
            errorMessage = localizationService.localizedString("bookingsPartialLoadFailed", table: "common")
        } else {
            errorMessage = nil
        }

        if !didApplyInitialFocus,
           let focusId = initialBookingId?.trimmingCharacters(in: .whitespacesAndNewlines),
           !focusId.isEmpty,
           let match = services.first(where: { $0.id == focusId }) {
            selectedBooking = match
            didApplyInitialFocus = true
        }
    }

    private func openChatWithDiveCenter(for booking: Booking) async {
        guard let centerId = booking.diveCenterId?.trimmingCharacters(in: .whitespacesAndNewlines),
              !centerId.isEmpty else {
            openChatAlertMessage = LocalizationService.shared.localizedString("noDiveCenterLinked", table: "admin")
            return
        }
        do {
            let conv = try await NetworkService.shared.openChatConversation(
                peerType: "dive_center",
                peerId: centerId
            )
            chatSheetConversation = conv
        } catch {
            openChatAlertMessage = NetworkError.userFacingMessage(error)
        }
    }
}

private struct TripBookingListRow: View {
    let trip: Trip
    @StateObject private var localizationService = LocalizationService.shared

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(title)
                    .font(.headline)
                    .foregroundColor(.primary)
                Spacer()
                Text(localizationService.localizedString("confirmed", table: "common"))
                    .font(.caption)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(Color.blue.opacity(0.2))
                    .foregroundColor(.blue)
                    .cornerRadius(8)
            }

            Text(dateRange)
                .font(.subheadline)
                .foregroundColor(.secondary)

            if let mySpots = myParticipantCount, mySpots > 0 {
                Text(String(format: localizationService.localizedString("participantsCountFormat", table: "common"), mySpots))
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
        }
        .padding(.vertical, 4)
    }

    private var title: String {
        let name = trip.name.trimmingCharacters(in: .whitespacesAndNewlines)
        if !name.isEmpty { return name }
        if let region = trip.region, !region.isEmpty {
            return "\(region), \(trip.country)"
        }
        return trip.country
    }

    private var dateRange: String {
        let f = Date.FormatStyle(date: .abbreviated, time: .omitted)
        return "\(trip.startDate.formatted(f)) – \(trip.endDate.formatted(f))"
    }

    private var myParticipantCount: Int? {
        let uid = AuthenticationService.shared.currentUser?.id
        guard let uid else { return trip.participants.isEmpty ? nil : trip.participants.count }
        let n = trip.participants.filter { $0.userId == uid }.count
        return n > 0 ? n : nil
    }
}

private struct BookingListRow: View {
    let booking: Booking
    let onOpenChat: () -> Void
    @State private var calendarMessage: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(bookingDateLabel)
                    .font(.headline)
                    .foregroundColor(.primary)
                Spacer()
                Text(booking.status.displayName)
                    .font(.caption)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(statusColor.opacity(0.2))
                    .foregroundColor(statusColor)
                    .cornerRadius(8)
            }

            HStack {
                Button(action: onOpenChat) {
                    Label("ui_profile_open_chat".localized, systemImage: "message")
                        .font(.caption)
                }
                .buttonStyle(.bordered)
                .tint(.divePrimary)
                Button(action: { SharePresenter.present(items: [shareSummary()]) }) {
                    Label("ui_booking_share_booking".localized, systemImage: "square.and.arrow.up")
                        .font(.caption)
                }
                .buttonStyle(.bordered)
                Button(action: addToCalendar) {
                    Label("ui_booking_add_to_calendar".localized, systemImage: "calendar")
                        .font(.caption)
                }
                .buttonStyle(.bordered)
                Spacer()
            }

            if booking.isPriceVerifiedByDiveCenter {
                HStack(spacing: 6) {
                    Image(systemName: "checkmark.seal.fill")
                        .foregroundColor(.green)
                    Text("ui_booking_verified_by_dive_center".localized)
                        .font(.caption)
                        .fontWeight(.semibold)
                        .foregroundColor(.green)
                }
            }

            if let verifiedPrice = booking.manualVerifiedPriceText {
                Text("\("ui_booking_detail_final_verified_price".localized): \(verifiedPrice)")
                    .font(.subheadline)
                    .fontWeight(.semibold)
                    .foregroundColor(.primary)
            } else {
                Text(String(format: "\("ui_booking_detail_amount".localized): %.2f %@", booking.payment.amount, booking.payment.currency))
                    .font(.subheadline)
                    .foregroundColor(.secondary)
            }

            if let centerTitle = booking.diveCenterName?.trimmingCharacters(in: .whitespacesAndNewlines),
               !centerTitle.isEmpty {
                Text("\("ui_label_center".localized): \(centerTitle)")
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
            if let serviceTitle = booking.serviceName?.trimmingCharacters(in: .whitespacesAndNewlines),
               !serviceTitle.isEmpty {
                Text("\("ui_label_service".localized): \(serviceTitle)")
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
            if let siteTitle = booking.diveSiteName?.trimmingCharacters(in: .whitespacesAndNewlines),
               !siteTitle.isEmpty {
                Text("\(LocalizationService.shared.localizedString("diveSite", table: "logbook")): \(siteTitle)")
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
            if let instructorTitle = booking.instructorName?.trimmingCharacters(in: .whitespacesAndNewlines),
               !instructorTitle.isEmpty {
                Text("\(LocalizationService.shared.localizedString("instructor", table: "inventory")): \(instructorTitle)")
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
            if let names = booking.participantNameList {
                Text(names)
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
            if let language = booking.instructorPreferences?.language?.trimmingCharacters(in: .whitespacesAndNewlines),
               !language.isEmpty {
                Text("\(LocalizationService.shared.localizedString("instructorLanguage", table: "trips")): \(Booking.localizedInstructorLanguage(language))")
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
            if booking.instructorPreferences?.privateInstructor == true {
                Text("ui_booking_needs_private_instructor".localized)
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
            if let instructorNotes = booking.instructorPreferences?.notes?.trimmingCharacters(in: .whitespacesAndNewlines),
               !instructorNotes.isEmpty {
                Text(instructorNotes)
                    .font(.caption)
                    .foregroundColor(.secondary)
            }

            if let guestNotes = booking.guestVisibleNotes {
                Text("\(LocalizationService.shared.localizedString("notes", table: "trips")): \(guestNotes)")
                    .font(.caption)
                    .foregroundColor(.secondary)
            }

            if booking.equipmentRental?.required == true && (booking.gearRental?.isEmpty != false) {
                Text(LocalizationService.shared.localizedString("gearRentalRequested", table: "trips"))
                    .font(.caption)
                    .foregroundColor(.secondary)
            }

            if let gear = booking.gearRental, !gear.isEmpty {
                let value = gear.map { item in
                    let trimmed = item.gearName.trimmingCharacters(in: .whitespacesAndNewlines)
                    let label = trimmed.isEmpty ? item.gearItemId : trimmed
                    return item.quantity > 1 ? "\(label) × \(item.quantity)" : label
                }.joined(separator: ", ")
                Text("\(LocalizationService.shared.localizedString("gearRentalRequested", table: "trips")): \(value)")
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
        }
        .padding(.vertical, 4)
        .alert("ui_booking_calendar".localized, isPresented: Binding(
            get: { calendarMessage != nil },
            set: { if !$0 { calendarMessage = nil } }
        )) {
            Button("ok".localized, role: .cancel) { calendarMessage = nil }
        } message: {
            Text(calendarMessage ?? "")
        }
    }

    private func shareSummary() -> String {
        var lines: [String] = []
        lines.append("\("ui_booking_detail_id".localized): \(booking.id.prefix(8).uppercased())")
        lines.append("\("ui_booking_detail_status".localized): \(booking.status.displayName)")
        if let center = booking.diveCenterName?.trimmingCharacters(in: .whitespacesAndNewlines), !center.isEmpty {
            lines.append("\("ui_label_center".localized): \(center)")
        }
        if let service = booking.serviceName?.trimmingCharacters(in: .whitespacesAndNewlines), !service.isEmpty {
            lines.append("\("ui_label_service".localized): \(service)")
        }
        lines.append("\("ui_booking_detail_date".localized): \(bookingDateLabel)")
        lines.append("\("ui_booking_detail_time".localized): \(booking.startTime)")
        if let site = booking.diveSiteName?.trimmingCharacters(in: .whitespacesAndNewlines), !site.isEmpty {
            lines.append("\(LocalizationService.shared.localizedString("diveSite", table: "logbook")): \(site)")
        }
        lines.append(String(format: "\("ui_booking_detail_amount".localized): %.2f %@", booking.payment.amount, booking.payment.currency))
        return lines.joined(separator: "\n")
    }

    private var calendarTitle: String {
        let service = booking.serviceName?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !service.isEmpty { return service }
        let center = booking.diveCenterName?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !center.isEmpty { return center }
        return "ui_booking_calendar_event_title".localized
    }

    private var calendarEnd: Date {
        if let end = booking.dateEnd, end > booking.date {
            return end
        }
        return Calendar.current.date(byAdding: .hour, value: 3, to: booking.date) ?? booking.date
    }

    private func addToCalendar() {
        let eventStore = EKEventStore()
        let save: (Bool) -> Void = { granted in
            if granted {
                let event = EKEvent(eventStore: eventStore)
                event.title = calendarTitle
                event.startDate = booking.date
                event.endDate = calendarEnd
                event.notes = shareSummary()
                event.calendar = eventStore.defaultCalendarForNewEvents
                do {
                    try eventStore.save(event, span: .thisEvent)
                    calendarMessage = "ui_booking_calendar_added_success".localized
                } catch {
                    calendarMessage = "\("ui_booking_calendar_add_failed".localized): \(NetworkError.userFacingMessage(error))"
                }
            } else {
                calendarMessage = "ui_booking_calendar_access_denied".localized
            }
        }
        if #available(iOS 17.0, *) {
            Task {
                do {
                    let granted = try await eventStore.requestFullAccessToEvents()
                    await MainActor.run { save(granted) }
                } catch {
                    await MainActor.run {
                        calendarMessage = "\("ui_booking_calendar_access_request_failed".localized): \(NetworkError.userFacingMessage(error))"
                    }
                }
            }
        } else {
            eventStore.requestAccess(to: .event) { granted, _ in
                DispatchQueue.main.async { save(granted) }
            }
        }
    }

    private var bookingDateLabel: String {
        let start = booking.date.formatted(date: .abbreviated, time: .omitted)
        guard let end = booking.dateEnd, !Calendar.current.isDate(end, inSameDayAs: booking.date) else {
            return start
        }
        let endText = end.formatted(date: .abbreviated, time: .omitted)
        return "\(start) – \(endText)"
    }

    private var statusColor: Color {
        switch booking.status {
        case .pending: return .orange
        case .quoted: return .purple
        case .confirmed: return .blue
        case .completed: return .green
        case .cancelled: return .red
        case .refunded: return .gray
        case .needsReview: return .orange
        }
    }
}

#Preview {
    NavigationStack {
        MyBookingsView()
    }
}
