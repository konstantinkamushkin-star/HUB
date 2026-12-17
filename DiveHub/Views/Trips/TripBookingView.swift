//
//  TripBookingView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI

enum ParticipantStatus: String, CaseIterable, Identifiable {
    case certified = "certified"
    case discoverScuba = "discover_scuba"
    case wantCourse = "want_course"

    var id: String { rawValue }

    var localizedKey: String {
        switch self {
        case .certified:
            return "participantStatusCertified"
        case .discoverScuba:
            return "participantStatusDiscoverScuba"
        case .wantCourse:
            return "participantStatusWantCourse"
        }
    }

    var systemImage: String {
        switch self {
        case .certified: return "water.waves"
        case .discoverScuba: return "figure.pool.swim"
        case .wantCourse: return "graduationcap"
        }
    }
}

struct TripBookingView: View {
    let trip: Trip
    @StateObject private var viewModel = TripViewModel()
    @Environment(\.dismiss) var dismiss
    @StateObject private var authService = AuthenticationService.shared
    @StateObject private var localizationService = LocalizationService.shared

    @State private var participantStatus: ParticipantStatus = .certified
    @State private var participants: [TripParticipantForm] = []
    @State private var selectedCourses: Set<String> = []
    /// Selected roomPrices / yachtPrices row id when the trip has a cabin/room catalog.
    @State private var selectedPriceOptionId: String? = nil
    @State private var needsEquipmentRental: Bool = false
    @State private var gearCatalog: [DiveCenterRentalGear] = []
    @State private var selectedGearIds: Set<String> = []
    @State private var gearLoading = false
    @State private var gearError: String?
    @State private var notes: String = ""
    /// Default on-site; card / Apple Pay use PaymentSheet then pending + pi_ until webhook.
    @State private var paymentMethod: Booking.Payment.PaymentMethod = .onSite
    @State private var isLoading = false
    @State private var errorMessage: String?
    /// After PaymentSheet succeeds, reuse this PI on retry so we never charge twice.
    @State private var paidTransactionIdForRetry: String?
    @State private var clientRequestIdForRetry: String?
    @State private var showSuccess = false
    @State private var successPaymentStatus: Booking.Payment.PaymentStatus = .pending
    /// Non-blocking: seats claimed but trip group chat missing.
    @State private var successChatWarning: String?
    @State private var showAddParticipantOptions = false
    @State private var showFriendPicker = false
    @State private var friends: [User] = []
    @State private var loadingFriends = false

    private var selectedGearItems: [DiveCenterRentalGear] {
        gearCatalog.filter { selectedGearIds.contains($0.id) }
    }

    private var pricedGearItemIds: [String] {
        selectedGearItems.compactMap { item in
            item.pricedAmount != nil ? item.id : nil
        }
    }

    /// Card requires priced SKUs when rental is requested; on-request / unscoped → on-site.
    private var rentalBlocksCard: Bool {
        (needsEquipmentRental && pricedGearItemIds.isEmpty)
            || selectedGearItems.contains { $0.pricedAmount == nil }
    }

    private var allowsCardPayment: Bool {
        guard let total = quotedTotalPrice, total > 0 else { return false }
        guard !rentalBlocksCard else { return false }
        return trip.organizerType == .diveCenter && !trip.organizerId.isEmpty
    }

    init(trip: Trip) {
        self.trip = trip
        let rooms = (trip.priceDetails.roomPrices ?? []).filter { $0.divingPrice > 0 || $0.nonDivingPrice > 0 }
        let cabins = (trip.priceDetails.yachtPrices ?? []).filter { $0.divingPrice > 0 || $0.nonDivingPrice > 0 }
        let defaultId: String?
        if rooms.count == 1 {
            defaultId = rooms[0].id
        } else if cabins.count == 1 {
            defaultId = cabins[0].id
        } else {
            defaultId = nil
        }
        _selectedPriceOptionId = State(initialValue: defaultId)
    }

    private func tripsString(_ key: String) -> String {
        localizationService.localizedString(key, table: "trips")
    }

    private func commonString(_ key: String) -> String {
        localizationService.localizedString(key, table: "common")
    }

    /// Explicit quote when every participant has a root unit price; `nil` = on request (never invent $0).
    private var quotedTotalPrice: Double? { calculateQuotedTotalPrice() }
    private var currencyCode: String { trip.priceDetails.currency }

    var body: some View {
        NavigationStack {
            ZStack(alignment: .bottom) {
                Color(.systemGroupedBackground).ignoresSafeArea()

                ScrollView {
                    VStack(alignment: .leading, spacing: 16) {
                        tripSummaryCard
                        statusCard
                        participantSections
                        priceOptionCard
                        equipmentCard
                        paymentCard
                        notesCard
                        Spacer(minLength: 100)
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 8)
                    .padding(.bottom, 24)
                }

                bottomBar
            }
            .navigationTitle(tripsString("bookTrip"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(commonString("cancel")) { dismiss() }
                }
            }
            .onAppear {
                initializeParticipants()
                Task { await loadRentalGearIfNeeded() }
            }
            .onValueChange(of: needsEquipmentRental) { _, on in
                if !on { selectedGearIds = [] }
                if on && allowsCardPayment == false,
                   paymentMethod != .onSite {
                    paymentMethod = .onSite
                }
            }
            .onValueChange(of: selectedGearIds) { _, _ in
                if rentalBlocksCard, paymentMethod != .onSite {
                    paymentMethod = .onSite
                }
            }
            .confirmationDialog(
                tripsString("addParticipant"),
                isPresented: $showAddParticipantOptions,
                titleVisibility: .visible
            ) {
                Button(tripsString("addFriendParticipant")) {
                    showFriendPicker = true
                    Task { await loadFriends() }
                }
                Button(tripsString("addManually")) {
                    appendManualParticipant()
                }
                Button(commonString("cancel"), role: .cancel) {}
            }
            .sheet(isPresented: $showFriendPicker) {
                friendPickerSheet
            }
            .onValueChange(of: participantStatus) { _, newStatus in
                for i in participants.indices {
                    participants[i].status = newStatus
                    participants[i].isDiving = newStatus == .certified
                }
            }
            .alert(commonString("success"), isPresented: $showSuccess) {
                Button(commonString("ok")) { dismiss() }
            } message: {
                Text(successAlertMessage)
            }
            .alert(commonString("error"), isPresented: Binding(
                get: { errorMessage != nil },
                set: { if !$0 { errorMessage = nil } }
            )) {
                Button(commonString("ok")) { errorMessage = nil }
            } message: {
                if let error = errorMessage { Text(error) }
            }
            .overlay {
                if isLoading {
                    Color.black.opacity(0.25).ignoresSafeArea()
                    ProgressView()
                        .padding(20)
                        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                }
            }
        }
    }

    // MARK: - Cards

    private var tripSummaryCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(trip.name.isEmpty ? trip.country : trip.name)
                .font(.title3.weight(.semibold))
            Text(tripLocationSubtitle)
                .font(.subheadline)
                .foregroundStyle(.secondary)
            HStack(spacing: 12) {
                Label(tripDateRange, systemImage: "calendar")
                if trip.availableSpots > 0 {
                    Label(
                        String(format: tripsString("spotsAvailableFormat"), trip.availableSpots),
                        systemImage: "person.2"
                    )
                }
            }
            .font(.caption)
            .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(bookingCardBackground)
    }

    private var tripLocationSubtitle: String {
        if let region = trip.region, !region.isEmpty {
            return "\(region), \(trip.country)"
        }
        return trip.country
    }

    private var tripDateRange: String {
        let f = Date.FormatStyle(date: .abbreviated, time: .omitted)
        return "\(trip.startDate.formatted(f)) – \(trip.endDate.formatted(f))"
    }

    private var statusCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            sectionTitle(tripsString("selectStatus"))
            VStack(spacing: 8) {
                ForEach(ParticipantStatus.allCases) { status in
                    statusChip(status)
                }
            }
        }
        .padding(16)
        .background(bookingCardBackground)
    }

    private func statusChip(_ status: ParticipantStatus) -> some View {
        let selected = participantStatus == status
        return Button {
            participantStatus = status
        } label: {
            HStack(spacing: 12) {
                Image(systemName: status.systemImage)
                    .font(.body.weight(.semibold))
                    .foregroundStyle(selected ? Color.divePrimary : .secondary)
                    .frame(width: 28)
                Text(tripsString(status.localizedKey))
                    .font(.body.weight(selected ? .semibold : .regular))
                    .foregroundStyle(.primary)
                    .multilineTextAlignment(.leading)
                Spacer(minLength: 0)
                if selected {
                    Image(systemName: "checkmark.circle.fill")
                        .foregroundStyle(Color.divePrimary)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .background(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(selected ? Color.divePrimary.opacity(0.12) : Color(.tertiarySystemFill))
            )
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(selected ? Color.divePrimary.opacity(0.55) : Color.clear, lineWidth: 1.5)
            )
        }
        .buttonStyle(.plain)
    }

    @ViewBuilder
    private var participantSections: some View {
        if participants.isEmpty { EmptyView() }
        else if participantStatus == .certified { certifiedDiverSection }
        else if participantStatus == .discoverScuba { discoverScubaSection }
        else { wantCourseSection }
    }

    @ViewBuilder
    private var priceOptionCard: some View {
        let rooms = (trip.priceDetails.roomPrices ?? []).filter { $0.divingPrice > 0 || $0.nonDivingPrice > 0 }
        let cabins = (trip.priceDetails.yachtPrices ?? []).filter { $0.divingPrice > 0 || $0.nonDivingPrice > 0 }
        if !rooms.isEmpty || !cabins.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                sectionTitle(
                    rooms.isEmpty
                        ? tripsString("cabinPrices")
                        : tripsString("roomPrices")
                )
                ForEach(rooms) { row in
                    priceOptionChip(
                        id: row.id,
                        title: "\(row.roomType) · diving \(row.divingPrice) · non \(row.nonDivingPrice)"
                    )
                }
                ForEach(cabins) { row in
                    priceOptionChip(
                        id: row.id,
                        title: "\(row.cabinType) · diving \(row.divingPrice) · non \(row.nonDivingPrice)"
                    )
                }
            }
            .padding(16)
            .background(bookingCardBackground)
        }
    }

    private func priceOptionChip(id: String, title: String) -> some View {
        let selected = selectedPriceOptionId == id
        return Button {
            selectedPriceOptionId = id
        } label: {
            HStack {
                Text(title)
                    .font(.body.weight(selected ? .semibold : .regular))
                    .foregroundStyle(.primary)
                    .multilineTextAlignment(.leading)
                Spacer(minLength: 0)
                if selected {
                    Image(systemName: "checkmark.circle.fill")
                        .foregroundStyle(Color.divePrimary)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .background(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(selected ? Color.divePrimary.opacity(0.12) : Color(.tertiarySystemFill))
            )
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(selected ? Color.divePrimary.opacity(0.55) : Color.clear, lineWidth: 1.5)
            )
        }
        .buttonStyle(.plain)
    }

    @ViewBuilder
    private var equipmentCard: some View {
        if trip.equipmentRentalAvailable && participantStatus == .certified {
            VStack(alignment: .leading, spacing: 8) {
                sectionTitle(tripsString("equipment"))
                Toggle(tripsString("rentEquipment"), isOn: $needsEquipmentRental)
                    .tint(Color.divePrimary)
                if needsEquipmentRental {
                    if gearLoading {
                        ProgressView()
                            .padding(.top, 4)
                    } else if let gearError {
                        Text(gearError)
                            .font(.caption)
                            .foregroundStyle(.red)
                        Button(commonString("retry")) {
                            Task { await loadRentalGearIfNeeded() }
                        }
                        .font(.caption.weight(.semibold))
                    } else if gearCatalog.isEmpty {
                        Text(tripsString("gearCatalogEmpty"))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    } else {
                        ForEach(gearCatalog) { item in
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(item.name)
                                        .font(.body.weight(.semibold))
                                    Text(gearPriceSubtitle(item))
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                                Spacer(minLength: 0)
                                Toggle("", isOn: Binding(
                                    get: { selectedGearIds.contains(item.id) },
                                    set: { on in
                                        if on { selectedGearIds.insert(item.id) }
                                        else { selectedGearIds.remove(item.id) }
                                    }
                                ))
                                .labelsHidden()
                                .tint(Color.divePrimary)
                            }
                            .padding(.vertical, 4)
                        }
                    }
                }
            }
            .padding(16)
            .background(bookingCardBackground)
        }
    }

    private func gearPriceSubtitle(_ item: DiveCenterRentalGear) -> String {
        if let amount = item.pricedAmount {
            let code = (item.currency?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty == false)
                ? item.currency! : currencyCode
            return "\(item.displaySize) · \(amount.formatted(.currency(code: code)))"
        }
        return "\(item.displaySize) · \(localizationService.localizedString("priceOnRequest", table: "courses"))"
    }

    private func loadRentalGearIfNeeded() async {
        guard trip.equipmentRentalAvailable,
              trip.organizerType == .diveCenter,
              !trip.organizerId.isEmpty else { return }
        gearLoading = true
        gearError = nil
        do {
            let list = try await NetworkService.shared.getDiveCenterRentalGear(centerId: trip.organizerId)
            gearCatalog = list
            selectedGearIds = selectedGearIds.filter { id in list.contains { $0.id == id } }
        } catch {
            gearCatalog = []
            selectedGearIds = []
            gearError = NetworkError.userFacingMessage(error)
        }
        gearLoading = false
    }

    private var notesCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            sectionTitle(localizationService.localizedString("notes", table: "trips"))
            TextField(
                localizationService.localizedString("notesPlaceholder", table: "trips"),
                text: $notes,
                axis: .vertical
            )
            .lineLimit(3...6)
            .padding(12)
            .background(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(Color(.tertiarySystemFill))
            )
        }
        .padding(16)
        .background(bookingCardBackground)
    }

    private var paymentCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            sectionTitle(localizationService.localizedString("payment", table: "booking"))
            Picker("", selection: $paymentMethod) {
                Text(localizationService.localizedString("payOnSite", table: "courses"))
                    .tag(Booking.Payment.PaymentMethod.onSite)
                if allowsCardPayment {
                    Text(localizationService.localizedString("payOnline", table: "courses"))
                        .tag(Booking.Payment.PaymentMethod.online)
                    Text(localizationService.localizedString("payApplePay", table: "courses"))
                        .tag(Booking.Payment.PaymentMethod.applePay)
                    Text(localizationService.localizedString("payGooglePay", table: "courses"))
                        .tag(Booking.Payment.PaymentMethod.googlePay)
                }
            }
            .pickerStyle(.segmented)
            .onValueChange(of: allowsCardPayment) { _, allowed in
                if !allowed { paymentMethod = .onSite }
            }
            if !allowsCardPayment {
                Text(tripsString("tripPayOnSiteOnly"))
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .padding(16)
        .background(bookingCardBackground)
    }

    private var successAlertMessage: String {
        var lines = [tripsString("tripBooked")]
        if allowsCardPayment || paymentMethod != .onSite {
            let payKey = successPaymentStatus == .paid ? "tripPaymentPaid" : "tripPaymentPending"
            lines.append(tripsString(payKey))
        }
        if let successChatWarning, !successChatWarning.isEmpty {
            lines.append(successChatWarning)
        }
        return lines.joined(separator: "\n")
    }

    /// Legacy 409 after a prior seat commit (old 503 / timeout) — treat as success.
    private func isAlreadyOnTripConflict(_ error: Error) -> Bool {
        guard NetworkError.isConflict(error) else { return false }
        let detail: String
        if case .serverErrorWithDetail(_, let message) = error as? NetworkError {
            detail = message
        } else {
            detail = error.localizedDescription
        }
        let lower = detail.lowercased()
        return lower.contains("already joined") || lower.contains("already booked")
    }

    private func chatWarningForBookResult(
        _ result: NetworkService.BookTripResult,
        wantsCard: Bool
    ) -> String? {
        if let id = result.chatConversationId, !id.isEmpty { return nil }
        // Unpaid card attach intentionally omits chat until seats claim.
        if wantsCard, let bookingId = result.paymentBookingId, !bookingId.isEmpty {
            return nil
        }
        return tripsString("tripBookSuccessChatWarning")
    }

    private func finishBookAsAlreadyOnTrip(wantsCard: Bool, paymentIntentId: String?) async {
        if wantsCard, let pi = paymentIntentId {
            successPaymentStatus = await StripeBookingPayment.pollServerPaymentStatus(
                bookingId: nil,
                paymentIntentId: pi
            )
        }
        if (try? await NetworkService.shared.getTripChatConversationId(tripId: trip.id)) != nil {
            successChatWarning = nil
        } else {
            successChatWarning = tripsString("tripBookSuccessChatWarning")
        }
        paidTransactionIdForRetry = nil
        clientRequestIdForRetry = nil
        showSuccess = true
    }

    private var bottomBar: some View {
        VStack(spacing: 0) {
            Divider()
            HStack(alignment: .center, spacing: 16) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(localizationService.localizedString("total", table: "trips"))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    if let total = quotedTotalPrice {
                        Text(total, format: .currency(code: currencyCode))
                            .font(.title3.weight(.bold))
                    } else {
                        Text(localizationService.localizedString("priceOnRequest", table: "courses"))
                            .font(.title3.weight(.bold))
                    }
                }
                Spacer()
                Button {
                    Task { await bookTrip() }
                } label: {
                    Text(localizationService.localizedString("confirm", table: "trips"))
                        .font(.body.weight(.semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 22)
                        .padding(.vertical, 12)
                        .background(
                            Capsule().fill(isBookingValid && !isLoading ? Color.divePrimary : Color.secondary.opacity(0.35))
                        )
                }
                .disabled(!isBookingValid || isLoading)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .background(.ultraThinMaterial)
        }
    }

    private var bookingCardBackground: some View {
        RoundedRectangle(cornerRadius: 16, style: .continuous)
            .fill(Color(.secondarySystemGroupedBackground))
    }

    private func sectionTitle(_ text: String) -> some View {
        Text(text)
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(.secondary)
    }

    // MARK: - Participant sections

    private static let knownCertificationLevels: [String] = [
        "Open Water",
        "Advanced Open Water",
        "Rescue Diver",
        "Divemaster",
    ]

    /// Map free-form profile cert strings onto picker tags (avoids SwiftUI Picker crash).
    private static func normalizeCertificationLevel(_ raw: String?) -> String? {
        guard let raw = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return nil
        }
        if knownCertificationLevels.contains(raw) { return raw }
        let lower = raw.lowercased()
        if lower.contains("divemaster") || lower.contains("dive master") { return "Divemaster" }
        if lower.contains("rescue") { return "Rescue Diver" }
        if lower.contains("advanced") { return "Advanced Open Water" }
        if lower.contains("open water") || lower == "ow" { return "Open Water" }
        return nil
    }

    private func certificationBinding(at index: Int) -> Binding<String?> {
        Binding(
            get: {
                guard participants.indices.contains(index) else { return nil }
                return Self.normalizeCertificationLevel(participants[index].certificationLevel)
            },
            set: { newValue in
                guard participants.indices.contains(index) else { return }
                participants[index].certificationLevel = newValue
            }
        )
    }

    private var certifiedDiverSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            sectionTitle(localizationService.localizedString("participantInfo", table: "trips"))
            ForEach(participants) { participant in
                if let index = participants.firstIndex(where: { $0.id == participant.id }) {
                    participantCard(index: index) {
                        certifiedFields(index: index)
                    }
                }
            }
            addParticipantButton
        }
    }

    private var discoverScubaSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            sectionTitle(localizationService.localizedString("participantInfo", table: "trips"))
            ForEach(participants) { participant in
                if let index = participants.firstIndex(where: { $0.id == participant.id }) {
                    participantCard(index: index) {
                        discoverFields(index: index)
                    }
                }
            }
            addParticipantButton
        }
    }

    private var wantCourseSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            if !trip.availableCourses.isEmpty {
                VStack(alignment: .leading, spacing: 10) {
                    sectionTitle(localizationService.localizedString("selectCourse", table: "trips"))
                    ForEach(trip.availableCourses, id: \.self) { courseId in
                        let label = courseTitle(
                            id: courseId,
                            name: viewModel.courses.first(where: { $0.id == courseId })?.name
                        )
                        Toggle(label, isOn: Binding(
                            get: { selectedCourses.contains(courseId) },
                            set: { isOn in
                                if isOn { selectedCourses.insert(courseId) }
                                else { selectedCourses.remove(courseId) }
                            }
                        ))
                        .tint(Color.divePrimary)
                    }
                    if let coursesErr = viewModel.coursesLoadError, !coursesErr.isEmpty {
                        Text(coursesErr)
                            .font(.caption)
                            .foregroundColor(.red)
                    }
                }
                .padding(16)
                .background(bookingCardBackground)
            }

            VStack(alignment: .leading, spacing: 12) {
                sectionTitle(localizationService.localizedString("participantInfo", table: "trips"))
                ForEach(participants) { participant in
                    if let index = participants.firstIndex(where: { $0.id == participant.id }) {
                        participantCard(index: index) {
                            discoverFields(index: index)
                        }
                    }
                }
                addParticipantButton
            }
        }
    }

    private var addParticipantButton: some View {
        Button {
            showAddParticipantOptions = true
        } label: {
            Label(localizationService.localizedString("addParticipant", table: "trips"), systemImage: "plus.circle.fill")
                .font(.body.weight(.semibold))
                .foregroundStyle(Color.divePrimary)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 14)
                .background(bookingCardBackground)
        }
        .buttonStyle(.plain)
        .disabled(participants.count >= trip.availableSpots)
        .opacity(participants.count >= trip.availableSpots ? 0.45 : 1)
    }

    private var friendPickerSheet: some View {
        NavigationStack {
            Group {
                if loadingFriends {
                    ProgressView()
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if friends.isEmpty {
                    Text(tripsString("noFriendsToAdd"))
                        .foregroundStyle(.secondary)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    List(friends) { friend in
                        Button {
                            appendFriendParticipant(friend)
                            showFriendPicker = false
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(friend.displayName)
                                        .foregroundStyle(.primary)
                                    if !isPrivateRelayEmail(friend.email) {
                                        Text(friend.email)
                                            .font(.caption)
                                            .foregroundStyle(.secondary)
                                    }
                                }
                                Spacer()
                                if participants.contains(where: { $0.linkedUserId == friend.id }) {
                                    Image(systemName: "checkmark.circle.fill")
                                        .foregroundStyle(Color.divePrimary)
                                }
                            }
                        }
                        .disabled(participants.contains(where: { $0.linkedUserId == friend.id }))
                    }
                }
            }
            .navigationTitle(tripsString("addFriendParticipant"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(commonString("cancel")) { showFriendPicker = false }
                }
            }
        }
    }

    private func appendManualParticipant() {
        participants.append(TripParticipantForm(
            id: UUID().uuidString,
            name: "",
            email: nil,
            phoneNumber: nil,
            certificationLevel: nil,
            isDiving: participantStatus == .certified,
            status: participantStatus
        ))
    }

    private func appendFriendParticipant(_ friend: User) {
        guard !participants.contains(where: { $0.linkedUserId == friend.id }) else { return }
        guard participants.count < trip.availableSpots else { return }
        var friendCert: Certification?
        if let certLevel = friend.certificationLevel {
            friendCert = parseCertificationFromString(certLevel)
        }
        let emailToStore = isPrivateRelayEmail(friend.email) ? nil : friend.email
        // Prefill-only: do not force-link friend onto roster/chat (server refuses).
        participants.append(TripParticipantForm(
            id: UUID().uuidString,
            name: friend.displayName,
            email: emailToStore,
            phoneNumber: friend.phoneNumber,
            certification: friendCert,
            certificationLevel: Self.normalizeCertificationLevel(friend.certificationLevel),
            isDiving: participantStatus == .certified,
            status: participantStatus,
            linkedUserId: friend.id // UI dedup only — not sent as participant userId
        ))
    }

    private func loadFriends() async {
        loadingFriends = true
        defer { loadingFriends = false }
        do {
            friends = try await NetworkService.shared.getFriends()
        } catch {
            friends = []
            errorMessage = NetworkError.userFacingMessage(error)
        }
    }

    @ViewBuilder
    private func participantCard<Content: View>(index: Int, @ViewBuilder fields: () -> Content) -> some View {
        if participants.indices.contains(index) {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    Text(String(format: tripsString("participantNumber"), index + 1))
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(.secondary)
                    Spacer()
                    if participants.count > 1 {
                        Button(role: .destructive) {
                            let id = participants[index].id
                            participants.removeAll { $0.id == id }
                        } label: {
                            Image(systemName: "trash")
                                .font(.subheadline)
                        }
                        .buttonStyle(.plain)
                    }
                }
                labeledField(tripsString("name")) {
                    TextField(tripsString("name"), text: $participants[index].name)
                }
                labeledField(tripsString("email")) {
                    TextField(tripsString("email"), text: Binding(
                        get: { displayEmailBinding(participants[index].email) },
                        set: { participants[index].email = normalizedEmailInput($0) }
                    ))
                    .keyboardType(.emailAddress)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                }
                if index > 0 && participants[index].linkedUserId == nil {
                    Text(tripsString("inviteEmailHint"))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                labeledField(tripsString("phone")) {
                    TextField(tripsString("phonePlaceholder"), text: Binding(
                        get: { participants[index].phoneNumber ?? "" },
                        set: { participants[index].phoneNumber = $0.isEmpty ? nil : $0 }
                    ))
                    .keyboardType(.phonePad)
                }
                fields()
            }
            .padding(16)
            .background(bookingCardBackground)
        }
    }

    @ViewBuilder
    private func certifiedFields(index: Int) -> some View {
        labeledField(localizationService.localizedString("certificationLevel", table: "trips")) {
            Picker("", selection: certificationBinding(at: index)) {
                Text(localizationService.localizedString("none", table: "trips")).tag(nil as String?)
                ForEach(Self.knownCertificationLevels, id: \.self) { level in
                    Text(DiverProfileCatalogLabels.certificationLevelLabel(for: level)).tag(level as String?)
                }
            }
            .labelsHidden()
            .tint(Color.divePrimary)
        }

        HStack {
            Text(localizationService.localizedString("numberOfDives", table: "trips"))
                .foregroundStyle(.secondary)
            Spacer()
            TextField("0", value: $participants[index].numberOfDives, format: .number)
                .keyboardType(.numberPad)
                .multilineTextAlignment(.trailing)
                .frame(width: 72)
        }

        if let lastDive = participants[index].lastDiveDate {
            DatePicker(
                localizationService.localizedString("lastDive", table: "trips"),
                selection: Binding(
                    get: { lastDive },
                    set: { participants[index].lastDiveDate = $0 }
                ),
                displayedComponents: .date
            )
            .tint(Color.divePrimary)
        } else {
            Button {
                participants[index].lastDiveDate = Date()
            } label: {
                Text(localizationService.localizedString("setLastDive", table: "trips"))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Color.divePrimary)
            }
            .buttonStyle(.plain)
        }
    }

    @ViewBuilder
    private func discoverFields(index: Int) -> some View {
        Toggle(localizationService.localizedString("canSwim", table: "trips"), isOn: Binding(
            get: { participants[index].canSwim ?? false },
            set: { participants[index].canSwim = $0 }
        ))
        .tint(Color.divePrimary)

        HStack {
            Text(localizationService.localizedString("height", table: "trips"))
                .foregroundStyle(.secondary)
            Spacer()
            TextField(commonString("unitCm"), value: $participants[index].height, format: .number)
                .keyboardType(.decimalPad)
                .multilineTextAlignment(.trailing)
                .frame(width: 72)
            Text(commonString("unitCm"))
                .foregroundStyle(.secondary)
        }

        HStack {
            Text(localizationService.localizedString("weight", table: "trips"))
                .foregroundStyle(.secondary)
            Spacer()
            TextField(commonString("unitKg"), value: $participants[index].weight, format: .number)
                .keyboardType(.decimalPad)
                .multilineTextAlignment(.trailing)
                .frame(width: 72)
            Text(commonString("unitKg"))
                .foregroundStyle(.secondary)
        }

        labeledField(localizationService.localizedString("instructorLanguage", table: "trips")) {
            Picker("", selection: Binding(
                get: { participants[index].instructorLanguage ?? "ru" },
                set: { participants[index].instructorLanguage = $0 }
            )) {
                Text(tripsString("langRussian")).tag("ru")
                Text(tripsString("langEnglish")).tag("en")
                Text(tripsString("langSpanish")).tag("es")
                Text(tripsString("langFrench")).tag("fr")
                Text(tripsString("langGerman")).tag("de")
                Text(tripsString("langChinese")).tag("zh")
                Text(tripsString("langArabic")).tag("ar")
            }
            .labelsHidden()
            .tint(Color.divePrimary)
        }
    }

    private func labeledField<Content: View>(_ title: String, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title)
                .font(.caption)
                .foregroundStyle(.secondary)
            content()
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .fill(Color(.tertiarySystemFill))
                )
        }
    }

    // MARK: - Email helpers

    private func courseTitle(id: String, name: String?) -> String {
        let trimmed = name?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if trimmed.isEmpty || trimmed == id || looksLikeCourseId(trimmed) { return "—" }
        return trimmed
    }

    private func looksLikeCourseId(_ value: String) -> Bool {
        value.range(
            of: "^[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}$",
            options: .regularExpression
        ) != nil
    }

    private func isPrivateRelayEmail(_ email: String?) -> Bool {
        (email ?? "").lowercased().contains("privaterelay.appleid.com")
    }

    private func displayEmailBinding(_ email: String?) -> String {
        guard let email, !email.isEmpty else { return "" }
        if isPrivateRelayEmail(email) { return "" }
        return email
    }

    private func normalizedEmailInput(_ value: String) -> String? {
        let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed
    }

    // MARK: - Init / validation / booking

    private func initializeParticipants() {
        if let user = authService.currentUser {
            let rawName = user.displayName.trimmingCharacters(in: .whitespacesAndNewlines)
            let looksLikeEmail = rawName.contains("@")
            let localPart = user.email.components(separatedBy: "@").first ?? LocalizationService.shared.localizedString("diverFallback", table: "social")
            let name: String = {
                if !rawName.isEmpty && !looksLikeEmail { return rawName }
                return localPart
            }()

            var userCert: Certification?
            if let certLevel = user.certificationLevel {
                userCert = parseCertificationFromString(certLevel)
            }

            let emailToStore = isPrivateRelayEmail(user.email) ? nil : user.email

            participants = [TripParticipantForm(
                id: UUID().uuidString,
                name: name,
                email: emailToStore,
                phoneNumber: user.phoneNumber,
                certification: userCert,
                certificationLevel: Self.normalizeCertificationLevel(user.certificationLevel),
                isDiving: true,
                status: participantStatus
            )]
        } else {
            participants = []
        }

        Task {
            await viewModel.loadCourses()
            await viewModel.ensureCourseNames(for: trip.availableCourses)
        }
    }

    private func parseCertificationFromString(_ string: String) -> Certification? {
        let parts = string.components(separatedBy: " - ")
        guard parts.count >= 2 else { return nil }
        let organization = parts[0].trimmingCharacters(in: .whitespaces)
        let level = parts[1].trimmingCharacters(in: .whitespaces)
        return Certification(
            id: UUID().uuidString,
            organization: organization,
            level: level,
            cardImageURL: nil,
            issueDate: nil,
            verificationStatus: .pending,
            instructorNumber: nil
        )
    }

    private var isBookingValid: Bool {
        let participantsEmpty = participants.isEmpty
        let allNamesNotEmpty = participants.allSatisfy { !$0.name.trimmingCharacters(in: .whitespaces).isEmpty }
        let participantsCountValid = participants.count <= trip.availableSpots
        let requiresCourseSelection = participantStatus == .wantCourse && !trip.availableCourses.isEmpty
        let hasRequiredCourses = !requiresCourseSelection || !selectedCourses.isEmpty
        // Extra guests (incl. friend-prefill) need email so we can send an invite.
        let guestsHaveEmail = participants.enumerated().allSatisfy { index, form in
            if index == 0 { return true }
            let email = (form.email ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            return email.contains("@") && email.contains(".")
        }
        // On-request / unquotable room-yacht: do not allow on-site without a quote.
        let hasHonestQuote =
            quotedTotalPrice != nil
            && !trip.priceDetails.hasUnquotableRoomYachtPrices(selectedOptionId: selectedPriceOptionId)
        return !participantsEmpty && allNamesNotEmpty && participantsCountValid
            && hasRequiredCourses && guestsHaveEmail && hasHonestQuote
    }

    private func calculateQuotedTotalPrice() -> Double? {
        let hasExpenses = trip.additionalExpenses.contains { $0.cost > 0 }
        guard let units = trip.priceDetails.guestUnitPrices(selectedOptionId: selectedPriceOptionId) else {
            // Expense-only with unusable catalog units still quotes expenses.
            guard hasExpenses else { return nil }
            return calculateExpenseOnlyTotal()
        }
        // Both-null guestUnitPrices returns (0,0); refuse $0 with no expenses (free → join).
        if units.dive == 0, units.non == 0,
           trip.priceDetails.divingPrice == nil,
           trip.priceDetails.nonDivingPrice == nil,
           !hasExpenses {
            return nil
        }
        var total: Double = 0
        for participant in participants {
            total += participant.isDiving ? units.dive : units.non
        }
        // Align with server priceTrip: additional expenses are per guest unless
        // pricingUnit is per_booking / once / per_trip.
        let guestCount = Double(participants.count)
        for expense in trip.additionalExpenses {
            let unit = (expense.pricingUnit ?? "per_person")
                .trimmingCharacters(in: .whitespacesAndNewlines)
                .lowercased()
            let qty: Double =
                (unit == "per_booking" || unit == "once" || unit == "per_trip")
                ? 1 : guestCount
            total += expense.cost * qty
        }
        // Priced center_gear_items — same as server bookTrip + sumPricedGearCatalogTotal.
        if needsEquipmentRental || !selectedGearIds.isEmpty {
            for item in selectedGearItems {
                if let amount = item.pricedAmount {
                    total += amount
                }
            }
        }
        return total
    }

    /// Catalog units absent — quote additional expenses (+ priced gear) only.
    private func calculateExpenseOnlyTotal() -> Double? {
        var total: Double = 0
        let guestCount = Double(participants.count)
        for expense in trip.additionalExpenses {
            let unit = (expense.pricingUnit ?? "per_person")
                .trimmingCharacters(in: .whitespacesAndNewlines)
                .lowercased()
            let qty: Double =
                (unit == "per_booking" || unit == "once" || unit == "per_trip")
                ? 1 : guestCount
            total += expense.cost * qty
        }
        if needsEquipmentRental || !selectedGearIds.isEmpty {
            for item in selectedGearItems {
                if let amount = item.pricedAmount {
                    total += amount
                }
            }
        }
        return total > 0 ? total : nil
    }

    private func buildGearRentalPayload() -> [Booking.GearRental]? {
        let gear = selectedGearItems.map { item in
            Booking.GearRental(
                id: UUID().uuidString,
                gearItemId: item.id,
                gearName: item.name,
                size: item.displaySize,
                quantity: 1,
                price: item.pricedAmount ?? 0
            )
        }
        if needsEquipmentRental {
            return gear.isEmpty
                ? [
                    Booking.GearRental(
                        id: UUID().uuidString,
                        gearItemId: "rental-request",
                        gearName: tripsString("gearRentalRequested"),
                        size: "TBD",
                        quantity: max(1, participants.count),
                        price: 0
                    )
                ]
                : gear
        }
        return gear.isEmpty ? nil : gear
    }

    private func positiveMeasure(_ value: Double?) -> Double? {
        guard let value, value > 0 else { return nil }
        return value
    }

    private func diveDay(_ date: Date?) -> String? {
        guard let date else { return nil }
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.string(from: date)
    }

    private func bookTrip() async {
        guard let user = authService.currentUser else { return }
        if trip.organizerType == .user && trip.organizerId == user.id {
            errorMessage = localizationService.localizedString("cannotBookOwnTrip", table: "trips")
            return
        }

        isLoading = true
        errorMessage = nil
        successPaymentStatus = .pending

        let tripParticipants = participants.enumerated().map { index, form in
            let certLevelString: String?
            if let cert = form.certification {
                certLevelString = cert.displayName
            } else {
                certLevelString = form.certificationLevel
            }
            // Only the booker is account-linked; guests stay nil (no friend force-link).
            return Trip.TripParticipant(
                id: form.id,
                userId: index == 0 ? user.id : nil,
                name: form.name,
                email: form.email,
                phoneNumber: form.phoneNumber,
                certificationLevel: certLevelString,
                instructorLanguage: form.status == .certified ? nil : (form.instructorLanguage ?? "ru"),
                numberOfDives: form.status == .certified ? form.numberOfDives : nil,
                canSwim: form.status == .certified ? nil : (form.canSwim ?? false),
                heightCm: form.status == .certified ? nil : positiveMeasure(form.height),
                weightKg: form.status == .certified ? nil : positiveMeasure(form.weight),
                lastDiveDate: form.status == .certified ? diveDay(form.lastDiveDate) : nil,
                isDiving: form.isDiving,
                bookedAt: Date()
            )
        }

        let wantsCard =
            allowsCardPayment
            && (paymentMethod == .online || paymentMethod == .applePay || paymentMethod == .googlePay)
        // On-request / unquotable room-yacht — never invent $0 on-site or card.
        guard let amount = quotedTotalPrice,
              !trip.priceDetails.hasUnquotableRoomYachtPrices(selectedOptionId: selectedPriceOptionId) else {
            errorMessage = localizationService.localizedString("priceOnRequest", table: "courses")
            isLoading = false
            return
        }
        let currency = currencyCode
        let priceOptionId = selectedPriceOptionId
        let gearPayload = buildGearRentalPayload()
        let gearIdsForPi = pricedGearItemIds

        do {
            var transactionId: String? = nil
            let resolvedMethod: Booking.Payment.PaymentMethod
            if wantsCard {
                guard amount > 0 else {
                    errorMessage = localizationService.localizedString("priceOnRequest", table: "courses")
                    isLoading = false
                    return
                }
                if let existingPi = paidTransactionIdForRetry {
                    transactionId = existingPi
                } else {
                    transactionId = try await StripeBookingPayment.confirmOnlinePayment(
                        diveCenterId: trip.organizerId,
                        amount: amount,
                        currency: currency,
                        tripId: trip.id,
                        participantsCount: tripParticipants.count,
                        bookingDate: trip.startDate,
                        bookingDateEnd: trip.endDate,
                        needsEquipmentRental: needsEquipmentRental,
                        participantIsDiving: tripParticipants.map(\.isDiving),
                        gearItemIds: gearIdsForPi.isEmpty ? nil : gearIdsForPi,
                        priceOptionId: priceOptionId
                    )
                    paidTransactionIdForRetry = transactionId
                }
                resolvedMethod = paymentMethod
            } else {
                resolvedMethod = .onSite
            }

            let payment = Booking.Payment(
                method: resolvedMethod,
                amount: amount,
                currency: currency,
                status: .pending,
                transactionId: transactionId,
                paidAt: nil
            )
            let trimmedNotes = notes.trimmingCharacters(in: .whitespacesAndNewlines)
            let requestedCourses: [Trip.RequestedCourse]? = participantStatus == .wantCourse
                ? selectedCourses.map { id in
                    Trip.RequestedCourse(
                        id: id,
                        name: viewModel.courses.first(where: { $0.id == id })?.name ?? id
                    )
                }
                : nil
            let clientRequestId = clientRequestIdForRetry ?? UUID().uuidString
            clientRequestIdForRetry = clientRequestId
            let result: NetworkService.BookTripResult
            do {
                result = try await viewModel.bookTrip(
                    tripId: trip.id,
                    participants: tripParticipants,
                    payment: payment,
                    notes: trimmedNotes.isEmpty ? nil : trimmedNotes,
                    clientRequestId: clientRequestId,
                    priceOptionId: priceOptionId,
                    gearRental: gearPayload,
                    requestedCourses: requestedCourses
                )
            } catch {
                // Paid PI already succeeded — reclaim booking row, then retry book so seats attach.
                guard wantsCard,
                      let pi = transactionId,
                      StripeBookingPayment.isReclaimablePaymentIntentId(pi) else {
                    throw error
                }
                _ = try await NetworkService.shared.reclaimPaymentIntent(pi)
                result = try await viewModel.bookTrip(
                    tripId: trip.id,
                    participants: tripParticipants,
                    payment: payment,
                    notes: trimmedNotes.isEmpty ? nil : trimmedNotes,
                    clientRequestId: clientRequestId,
                    priceOptionId: priceOptionId,
                    gearRental: gearPayload,
                    requestedCourses: requestedCourses
                )
            }

            if wantsCard, let pi = transactionId {
                successPaymentStatus = await StripeBookingPayment.pollServerPaymentStatus(
                    bookingId: result.paymentBookingId,
                    paymentIntentId: pi
                )
            }
            successChatWarning = chatWarningForBookResult(result, wantsCard: wantsCard)
            paidTransactionIdForRetry = nil
            clientRequestIdForRetry = nil
            showSuccess = true
        } catch {
            if isAlreadyOnTripConflict(error) {
                await finishBookAsAlreadyOnTrip(
                    wantsCard: allowsCardPayment
                        && (paymentMethod == .online || paymentMethod == .applePay || paymentMethod == .googlePay),
                    paymentIntentId: paidTransactionIdForRetry
                )
            } else {
                let detail = NetworkError.userFacingMessage(error)
                if paidTransactionIdForRetry != nil {
                    errorMessage = String(format: LocalizationService.shared.localizedString("paySavedFailed", table: "trips"), detail)
                } else {
                    errorMessage = detail
                }
            }
        }

        isLoading = false
    }
}

struct TripParticipantForm: Identifiable {
    let id: String
    var name: String
    var email: String?
    var phoneNumber: String?
    var certification: Certification?
    var certificationLevel: String?
    var isDiving: Bool
    var status: ParticipantStatus = .certified
    /// Friend from the app — sent as this user's id on book (not the booker's).
    var linkedUserId: String? = nil

    var selectedSpecializations: Set<Specialization> = []
    var selectedCustomCourses: Set<String> = []

    var numberOfDives: Int?
    var lastDiveDate: Date?

    var canSwim: Bool?
    var height: Double?
    var weight: Double?
    var instructorLanguage: String?

    var certificationLevelString: String? {
        get {
            if let cert = certification { return cert.displayName }
            return certificationLevel
        }
        set { certificationLevel = newValue }
    }
}
