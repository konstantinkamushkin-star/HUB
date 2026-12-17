import SwiftUI

struct CourseBookingView: View {
    let course: Course
    @ObservedObject var courseViewModel: CourseViewModel
    @Environment(\.dismiss) private var dismiss
    
    @StateObject private var localizationService = LocalizationService.shared
    @State private var preferredDate = Date()
    /// Default on-site; card only when the course has a positive quote.
    @State private var paymentMethod: Booking.Payment.PaymentMethod = .onSite
    @State private var notes = ""
    @State private var participants: [Booking.Participant] = []
    @State private var participantName = ""
    @State private var participantEmail = ""
    @State private var isLoading = false
    @State private var errorMessage: String?
    @State private var completedBooking: Booking?
    @State private var centerInstructors: [Instructor] = []
    /// Выбранный инструктор (user id), если у курса несколько ведущих.
    @State private var selectedInstructorUserId: String = ""
    
    private var assignedInstructorIds: [String] {
        course.assignedInstructorUserIds
    }

    /// Card / Apple Pay / Google Pay only when the course has a positive quote.
    private var allowsCardPayment: Bool {
        course.quotedPriceOrNil != nil
    }
    
    /// (userId, displayName) для выбора; если API не вернул карточки — показываем id.
    private var instructorPickerOptions: [(String, String)] {
        let set = Set(assignedInstructorIds)
        let fromApi = centerInstructors.filter { set.contains($0.id) }.map { ($0.id, $0.name) }
        if !fromApi.isEmpty { return fromApi }
        return assignedInstructorIds.map { ($0, $0) }
    }

    /// Android parity: when several instructors are assigned, require an explicit pick
    /// (never silent-default to the first option).
    private var instructorSelectionReady: Bool {
        let ids = assignedInstructorIds
        if ids.count <= 1 { return true }
        return !selectedInstructorUserId.isEmpty && ids.contains(selectedInstructorUserId)
    }
    
    var body: some View {
        NavigationView {
            Form {
                Section {
                    Text(course.name)
                        .font(.headline)
                    Text(course.level.displayName)
                        .font(.caption)
                        .foregroundColor(.secondary)
                    if let quoted = course.quotedPriceOrNil {
                        Text(
                            String(
                                format: localizationService.localizedString("priceEstimateConfirmedByCenter", table: "courses"),
                                String(format: "%.0f %@", quoted, course.quotedCurrencyOrUSD)
                            )
                        )
                        .font(.caption)
                        .foregroundColor(.secondary)
                    } else {
                        Text(localizationService.localizedString("priceOnRequest", table: "courses"))
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                } header: {
                    Text(localizationService.localizedString("courseDetails", table: "courses"))
                }
                
                if assignedInstructorIds.count > 1 {
                    Section {
                        Picker(localizationService.localizedString("selectInstructorForEnrollment", table: "courses"), selection: $selectedInstructorUserId) {
                            Text(localizationService.localizedString("selectInstructorForEnrollment", table: "courses"))
                                .tag("")
                            ForEach(instructorPickerOptions, id: \.0) { pair in
                                Text(pair.1).tag(pair.0)
                            }
                        }
                    } footer: {
                        Text(localizationService.localizedString("mustSelectInstructor", table: "courses"))
                            .font(.caption)
                    }
                }
                
                Section {
                    DatePicker(
                        localizationService.localizedString("preferredDate", table: "courses"),
                        selection: $preferredDate,
                        in: Date()...,
                        displayedComponents: .date
                    )
                }
                
                Section {
                    TextField(localizationService.localizedString("name", table: "common"), text: $participantName)
                    TextField(localizationService.localizedString("email", table: "common"), text: $participantEmail)
                        .keyboardType(.emailAddress)
                        .textInputAutocapitalization(.never)
                    
                    Button(localizationService.localizedString("addParticipant", table: "trips")) {
                        guard participants.count < course.maxParticipants else { return }
                        participants.append(
                            Booking.Participant(
                                id: UUID().uuidString,
                                name: participantName.trimmingCharacters(in: .whitespacesAndNewlines),
                                email: participantEmail.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : participantEmail.trimmingCharacters(in: .whitespacesAndNewlines),
                                phoneNumber: nil,
                                certificationLevel: nil,
                                isFriend: false,
                                friendUserId: nil
                            )
                        )
                        participantName = ""
                        participantEmail = ""
                    }
                    .disabled(
                        participantName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                            || participants.count >= course.maxParticipants
                    )
                    
                    ForEach(Array(participants.enumerated()), id: \.element.id) { _, participant in
                        VStack(alignment: .leading, spacing: 2) {
                            Text(participant.name)
                            if let email = participant.email, !email.isEmpty {
                                Text(email)
                                    .font(.caption)
                                    .foregroundColor(.secondary)
                            }
                        }
                    }
                    .onDelete { indexSet in
                        participants.remove(atOffsets: indexSet)
                    }
                } header: {
                    Text(localizationService.localizedString("participants", table: "trips"))
                }
                
                Section {
                    Picker(localizationService.localizedString("payment", table: "booking"), selection: $paymentMethod) {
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
                    .onValueChange(of: allowsCardPayment) { _, allowed in
                        if !allowed { paymentMethod = .onSite }
                    }
                    if !allowsCardPayment {
                        Text(localizationService.localizedString("tripPayOnSiteOnly", table: "trips"))
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                }
                
                Section {
                    TextEditor(text: $notes)
                        .frame(minHeight: 90)
                } header: {
                    Text(localizationService.localizedString("notes", table: "trips"))
                }
                
                if let errorMessage {
                    Section {
                        Text(errorMessage)
                            .foregroundColor(.red)
                    }
                }
            }
            .navigationTitle(localizationService.localizedString("bookCourse", table: "courses"))
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(localizationService.localizedString("cancel", table: "common")) { dismiss() }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(localizationService.localizedString("confirm", table: "trips")) {
                        Task { await confirmBooking() }
                    }
                    .disabled(isLoading || participants.isEmpty || !instructorSelectionReady)
                }
            }
            .fullScreenCover(item: $completedBooking) { booking in
                NavigationView {
                    BookingConfirmationView(booking: booking)
                }
            }
            .task {
                await loadInstructorsForCourse()
                let ids = assignedInstructorIds
                // Only auto-pick when exactly one assigned instructor (Android CourseBooking parity).
                // Multiple → leave empty until the user chooses; never silent-first.
                if ids.count == 1, let only = ids.first {
                    selectedInstructorUserId = only
                } else if ids.count > 1 {
                    selectedInstructorUserId = ""
                }
            }
        }
    }
    
    private func loadInstructorsForCourse() async {
        guard let dc = course.diveCenterId else {
            centerInstructors = []
            return
        }
        do {
            centerInstructors = try await NetworkService.shared.getDiveCenterInstructors(diveCenterId: dc)
        } catch {
            // Do not pretend a failed instructor catalog is an empty assignment list.
            centerInstructors = []
            errorMessage = NetworkError.userFacingMessage(error)
        }
    }
    
    private func confirmBooking() async {
        guard instructorSelectionReady else {
            errorMessage = localizationService.localizedString("mustSelectInstructor", table: "courses")
            return
        }
        isLoading = true
        errorMessage = nil
        do {
            let instructorArg: String? = assignedInstructorIds.count > 1
                ? selectedInstructorUserId.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty
                : nil
            let booking = try await courseViewModel.bookCourse(
                course,
                preferredDate: preferredDate,
                participants: participants,
                paymentMethod: paymentMethod,
                notes: notes.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : notes,
                instructorUserId: instructorArg
            )
            completedBooking = booking
        } catch {
            errorMessage = NetworkError.userFacingMessage(error)
        }
        isLoading = false
    }
}

#Preview {
    CourseBookingView(
        course: Course(
            id: "demo-course",
            name: "Open Water Diver",
            level: .basic,
            description: "Learn fundamentals",
            trainingSystems: ["PADI"],
            program: [],
            duration: 4,
            prerequisites: nil,
            diveCenterId: "dc-1",
            instructorId: nil,
            instructorIds: [],
            photos: [],
            createdAt: Date(),
            updatedAt: Date()
        ),
        courseViewModel: CourseViewModel()
    )
}

private extension String {
    var nilIfEmpty: String? {
        isEmpty ? nil : self
    }
}
