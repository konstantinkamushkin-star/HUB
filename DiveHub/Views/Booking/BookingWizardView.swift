//
//  BookingWizardView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import Combine

struct BookingWizardView: View {
    var diveSiteId: String?
    var diveCenterId: String?
    var instructorId: String?

    @Environment(\.dismiss) private var dismiss
    @StateObject private var viewModel = BookingWizardViewModel()
    @State private var currentStep = 0
    @State private var completedBooking: Booking?
    @State private var chatConversation: ChatConversation?
    @State private var chatSetupWarning: String?
    @State private var pendingCenterIdForChat: String?
    @State private var showChatAfterConfirmation = false
    @State private var isRetryingChat = false

    var body: some View {
        NavigationView {
            VStack {
                ProgressView(value: Double(currentStep), total: Double(viewModel.totalSteps - 1))
                    .padding(.horizontal)

                TabView(selection: $currentStep) {
                    SelectBookingTypeAndCenterStep(viewModel: viewModel)
                        .tag(0)
                    ScheduleAndGroupStep(viewModel: viewModel)
                        .tag(1)
                    PreferencesStep(viewModel: viewModel)
                        .tag(2)
                    ParticipantsStep(viewModel: viewModel)
                        .tag(3)
                    ReviewAndPaymentStep(viewModel: viewModel)
                        .tag(4)
                }
                .tabViewStyle(.page(indexDisplayMode: .never))

                HStack {
                    if currentStep > 0 {
                        Button("ui_text_2".localized) {
                            withAnimation { currentStep -= 1 }
                        }
                    }

                    Spacer()

                    if currentStep < viewModel.totalSteps - 1 {
                        Button("ui_text".localized) {
                            withAnimation { currentStep += 1 }
                        }
                        .buttonStyle(.borderedProminent)
                        .disabled(!viewModel.canProceed(step: currentStep))
                    } else {
                        Button("ui_nn2_nn_n2on".localized) {
                            Task {
                                if let result = await viewModel.confirmBooking() {
                                    completedBooking = result.booking
                                    chatConversation = result.chatConversation
                                    pendingCenterIdForChat = result.centerId
                                    chatSetupWarning = result.chatConversation == nil
                                        ? LocalizationService.shared.localizedString("bookingChatOpenFailed", table: "trips")
                                        : nil
                                }
                            }
                        }
                        .buttonStyle(.borderedProminent)
                        .disabled(viewModel.isLoading || !viewModel.canProceed(step: currentStep))
                    }
                }
                .padding()
            }
            .navigationTitle("ui_booking_n3412_n34212".localized)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("ui_onnnn".localized) { dismiss() }
                }
            }
            .fullScreenCover(item: $completedBooking) { booking in
                NavigationView {
                    BookingConfirmationView(
                        booking: booking,
                        onOpenChat: pendingCenterIdForChat == nil ? nil : {
                            if chatConversation != nil {
                                showChatAfterConfirmation = true
                            } else {
                                Task { await retryOpenBookingChat() }
                            }
                        },
                        chatSetupWarning: chatSetupWarning
                    )
                }
            }
            .sheet(isPresented: $showChatAfterConfirmation) {
                if let conversation = chatConversation {
                    NavigationStack {
                        ChatDetailView(conversation: conversation)
                    }
                }
            }
        }
        .onAppear {
            if let centerId = diveCenterId {
                viewModel.selectedCenterId = centerId
            }
            if let siteId = diveSiteId {
                viewModel.selectedDiveSiteId = siteId
            }
            if let instructorId = instructorId {
                viewModel.selectedInstructorId = instructorId
            }
            Task {
                await viewModel.loadServicesForSelectedCenter()
                await viewModel.loadGearForSelectedCenter()
            }
        }
    }

    private func retryOpenBookingChat() async {
        guard let centerId = pendingCenterIdForChat, !isRetryingChat else { return }
        isRetryingChat = true
        defer { isRetryingChat = false }
        if let conversation = await viewModel.openBookingConversation(centerId: centerId) {
            chatConversation = conversation
            chatSetupWarning = nil
            showChatAfterConfirmation = true
        } else {
            chatSetupWarning = LocalizationService.shared.localizedString("bookingChatRetryFailed", table: "trips")
        }
    }
}

struct SelectBookingTypeAndCenterStep: View {
    @ObservedObject var viewModel: BookingWizardViewModel
    @StateObject private var exploreViewModel = ExploreViewModel()

    var body: some View {
        List {
            Section("ui_n3412_n34212_n".localized) {
                Picker("ui_booking_n12n_1".localized, selection: $viewModel.bookingType) {
                    ForEach(BookingWizardViewModel.BookingType.allCases, id: \.self) { type in
                        Text(type.displayName).tag(type)
                    }
                }
                .pickerStyle(.segmented)
            }

            Section("ui_12n12nn".localized) {
                if exploreViewModel.isLoading {
                    ProgressView()
                } else if let err = exploreViewModel.error {
                    Text(NetworkError.userFacingMessage(err))
                        .foregroundColor(.red)
                        .font(.subheadline)
                    Button("retry".localized) {
                        Task { await exploreViewModel.loadData() }
                    }
                } else {
                    ForEach(exploreViewModel.diveCenters) { center in
                        Button {
                            viewModel.selectedCenterId = center.id
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(center.name)
                                        .foregroundColor(.primary)
                                    Text(center.location.city)
                                        .font(.caption)
                                        .foregroundColor(.secondary)
                                }
                                Spacer()
                                if viewModel.selectedCenterId == center.id {
                                    Image(systemName: "checkmark.circle.fill")
                                        .foregroundColor(.divePrimary)
                                }
                            }
                        }
                    }
                }
            }

            Section("ui_nn3".localized) {
                if viewModel.isLoadingServices {
                    ProgressView()
                } else if let servicesError = viewModel.servicesError, !servicesError.isEmpty {
                    Text(servicesError)
                        .foregroundColor(.red)
                        .font(.subheadline)
                    Button("retry".localized) {
                        Task { await viewModel.loadServicesForSelectedCenter() }
                    }
                } else if viewModel.availableServices.isEmpty {
                    Text("ui_booking_services_not_configured_warning".localized)
                        .font(.caption)
                        .foregroundColor(.secondary)
                } else {
                    ForEach(viewModel.availableServices) { service in
                        Button {
                            viewModel.selectedServiceId = service.id
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(service.name)
                                        .foregroundColor(.primary)
                                    Text(
                                        service.price.amount > 0
                                            ? String(format: "%.0f %@", service.price.amount, service.price.currency)
                                            : "ui_booking_price_confirmed_by_center".localized
                                    )
                                        .font(.caption)
                                        .foregroundColor(.secondary)
                                }
                                Spacer()
                                if viewModel.selectedServiceId == service.id {
                                    Image(systemName: "checkmark.circle.fill")
                                        .foregroundColor(.divePrimary)
                                }
                            }
                        }
                    }
                }
            }
        }
        .task {
            await exploreViewModel.loadData()
            await viewModel.loadServicesForSelectedCenter()
            await viewModel.loadGearForSelectedCenter()
        }
        .onValueChange(of: viewModel.selectedCenterId) { _, _ in
            Task {
                await viewModel.loadServicesForSelectedCenter()
                await viewModel.loadGearForSelectedCenter()
            }
        }
    }
}

struct ScheduleAndGroupStep: View {
    @ObservedObject var viewModel: BookingWizardViewModel

    var body: some View {
        Form {
            if viewModel.bookingType == .openWater {
                Section("ui_34_o".localized) {
                    DatePicker("ui_booking_start_date".localized, selection: $viewModel.startDate, in: Date()..., displayedComponents: .date)
                    DatePicker("ui_booking_end_date".localized, selection: $viewModel.endDate, in: viewModel.startDate..., displayedComponents: .date)
                }
            } else {
                Section("ui_nn_n_2_nn112".localized) {
                    DatePicker("ui_booking_n".localized, selection: $viewModel.poolDate, in: Date()..., displayedComponents: .date)
                    Picker("ui_booking_n14n".localized, selection: $viewModel.poolTime) {
                        ForEach(BookingWizardViewModel.poolTimeSlots, id: \.self) { slot in
                            Text(slot).tag(slot)
                        }
                    }
                }
            }

            Section("ui_nn".localized) {
                Stepper("\("ui_label_participants".localized): \(viewModel.participantsCount)", value: $viewModel.participantsCount, in: 1...20)
            }
        }
    }
}

struct PreferencesStep: View {
    @ObservedObject var viewModel: BookingWizardViewModel
    @StateObject private var localizationService = LocalizationService.shared

    var body: some View {
        Form {
            if viewModel.bookingType == .openWater {
                Section("ui_3412_n_34_12nnnnon34nn".localized) {
                    Picker("ui_booking_no".localized, selection: $viewModel.preferredInstructorLanguage) {
                        Text("ui_booking_value_3".localized).tag("")
                        Text("ui_booking_language_russian".localized).tag("ru")
                        Text("ui_booking_english".localized).tag("en")
                        Text("ui_booking_espaaol".localized).tag("es")
                        Text("ui_booking_franaais".localized).tag("fr")
                        Text("ui_booking_language_german".localized).tag("de")
                        Text("ui_booking_language_chinese".localized).tag("zh")
                        Text("ui_booking_language_arabic".localized).tag("ar")
                    }
                    Toggle("ui_booking_needs_private_instructor".localized, isOn: $viewModel.needsPrivateInstructor)
                    TextEditor(text: $viewModel.instructorNotes)
                        .frame(minHeight: 110)
                }
            } else {
                Section("ui_343412_nn1234".localized) {
                    TextEditor(text: $viewModel.poolPreferences)
                        .frame(minHeight: 110)
                }
            }

            Section("ui_12nn12".localized) {
                Toggle("ui_booking_n12_n12_n12nn12_n".localized, isOn: $viewModel.needsEquipmentRental)
                    .onValueChange(of: viewModel.needsEquipmentRental) { _, on in
                        if !on { viewModel.selectedGearIds = [] }
                        if viewModel.rentalBlocksCard {
                            viewModel.paymentMethod = .onSite
                        }
                    }
                if viewModel.needsEquipmentRental {
                    if viewModel.isLoadingGear {
                        ProgressView()
                    } else if let gearError = viewModel.gearError, !gearError.isEmpty {
                        Text(gearError)
                            .foregroundColor(.red)
                            .font(.caption)
                        Button("retry".localized) {
                            Task { await viewModel.loadGearForSelectedCenter() }
                        }
                    } else if viewModel.gearCatalog.isEmpty {
                        Text(localizationService.localizedString("gearCatalogEmpty", table: "trips"))
                            .font(.caption)
                            .foregroundColor(.secondary)
                    } else {
                        ForEach(viewModel.gearCatalog) { item in
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(item.name)
                                    Text(gearPriceSubtitle(item))
                                        .font(.caption)
                                        .foregroundColor(.secondary)
                                }
                                Spacer()
                                Toggle("", isOn: Binding(
                                    get: { viewModel.selectedGearIds.contains(item.id) },
                                    set: { on in
                                        if on {
                                            viewModel.selectedGearIds.insert(item.id)
                                            // Android parity: selecting SKUs implies rental required.
                                            viewModel.needsEquipmentRental = true
                                        } else {
                                            viewModel.selectedGearIds.remove(item.id)
                                        }
                                        if viewModel.rentalBlocksCard {
                                            viewModel.paymentMethod = .onSite
                                        }
                                    }
                                ))
                                .labelsHidden()
                            }
                        }
                    }
                }
            }
        }
    }

    private func gearPriceSubtitle(_ item: DiveCenterRentalGear) -> String {
        if let amount = item.pricedAmount {
            let code = (item.currency?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty == false)
                ? item.currency! : viewModel.estimateCurrency
            return "\(item.displaySize) · \(String(format: "%.0f %@", amount, code))"
        }
        return "\(item.displaySize) · \(localizationService.localizedString("priceOnRequest", table: "courses"))"
    }
}

struct ParticipantsStep: View {
    @ObservedObject var viewModel: BookingWizardViewModel

    var body: some View {
        List {
            Section("ui_nnn12_o".localized) {
                ForEach($viewModel.participants) { $participant in
                    VStack(alignment: .leading, spacing: 8) {
                        TextField("ui_booking_name".localized, text: $participant.name)
                        TextField("ui_booking_email_optional".localized, text: Binding(
                            get: { participant.email ?? "" },
                            set: { participant.email = $0.isEmpty ? nil : $0 }
                        ))
                        .keyboardType(.emailAddress)
                        .textInputAutocapitalization(.never)
                    }
                    .padding(.vertical, 4)
                }
            }
        }
        .onAppear {
            viewModel.syncParticipantsWithCount()
        }
        .onValueChange(of: viewModel.participantsCount) { _, _ in
            viewModel.syncParticipantsWithCount()
        }
    }
}

struct ReviewAndPaymentStep: View {
    @ObservedObject var viewModel: BookingWizardViewModel
    @StateObject private var localizationService = LocalizationService.shared

    /// Card when service + all selected gear SKUs are priced (never invent $0 / unscoped rental).
    private var allowsCardPayment: Bool {
        guard let total = viewModel.estimatedTotalAmount, total > 0 else { return false }
        return !viewModel.rentalBlocksCard
    }

    var body: some View {
        Form {
            Section("ui_n343".localized) {
                Text("\("ui_label_type".localized): \(viewModel.bookingType.displayName)")
                Text("\("ui_label_participants".localized): \(viewModel.participantsCount)")
                if let selected = viewModel.selectedService {
                    Text("\("ui_label_service".localized): \(selected.name)")
                }
                if viewModel.bookingType == .openWater {
                    Text("\("ui_label_dates".localized): \(viewModel.startDate.formatted(date: .abbreviated, time: .omitted)) - \(viewModel.endDate.formatted(date: .abbreviated, time: .omitted))")
                } else {
                    Text("\("ui_label_slot".localized): \(viewModel.poolDate.formatted(date: .abbreviated, time: .omitted)), \(viewModel.poolTime)")
                }
                Text(viewModel.needsEquipmentRental
                     ? "\("ui_label_rental".localized): \("ui_rental_required".localized)"
                     : "\("ui_label_rental".localized): \("ui_rental_not_required".localized)")
                if !viewModel.selectedGearItems.isEmpty {
                    Text(viewModel.selectedGearItems.map(\.name).joined(separator: ", "))
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
                if let estimate = viewModel.estimatedTotalAmount, !viewModel.gearHasOnRequest {
                    Text("\("ui_label_estimated_price".localized): \(String(format: "%.0f %@", estimate, viewModel.estimateCurrency))")
                        .fontWeight(.semibold)
                    Text("ui_booking_final_amount_confirmed_manually".localized)
                        .font(.caption)
                        .foregroundColor(.secondary)
                } else {
                    Text("ui_booking_price_confirmed_by_center".localized)
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
            }

            Section("ui_n".localized) {
                Picker("ui_booking_method".localized, selection: $viewModel.paymentMethod) {
                    Text("ui_booking_on_site".localized).tag(Booking.Payment.PaymentMethod.onSite)
                    if allowsCardPayment {
                        Text("ui_booking_value_2".localized).tag(Booking.Payment.PaymentMethod.online)
                        Text("ui_booking_apple_pay".localized).tag(Booking.Payment.PaymentMethod.applePay)
                        Text("ui_booking_google_pay".localized).tag(Booking.Payment.PaymentMethod.googlePay)
                    }
                }
                .onValueChange(of: allowsCardPayment) { _, allowed in
                    if !allowed { viewModel.paymentMethod = .onSite }
                }
                if !allowsCardPayment {
                    Text(localizationService.localizedString("tripPayOnSiteOnly", table: "trips"))
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
            }

            Section("ui_34141412nn_1".localized) {
                TextEditor(text: $viewModel.generalNotes)
                    .frame(minHeight: 100)
            }

            if let error = viewModel.errorMessage, !error.isEmpty {
                Section {
                    Text(error)
                        .foregroundColor(.red)
                }
            }
        }
    }
}

@MainActor
final class BookingWizardViewModel: ObservableObject {
    enum BookingType: String, CaseIterable {
        case openWater = "open_water"
        case pool = "pool"

        var displayName: String {
            switch self {
            case .openWater: return "ui_booking_type_open_water".localized
            case .pool: return "ui_booking_type_pool".localized
            }
        }
    }

    struct ConfirmationResult {
        let booking: Booking
        let chatConversation: ChatConversation?
        let centerId: String
    }

    static let poolTimeSlots = ["08:00", "10:00", "12:00", "14:00", "16:00", "18:00", "20:00"]

    @Published var bookingType: BookingType = .openWater
    @Published var selectedCenterId: String?
    @Published var selectedDiveSiteId: String?
    @Published var selectedInstructorId: String?
    @Published var selectedServiceId: String?
    @Published var availableServices: [DiveCenterService] = []
    @Published var isLoadingServices = false
    /// Set when center services fail to load — distinct from empty/not-configured.
    @Published var servicesError: String?

    /// Public rental catalog (`GET …/rental-gear`) — Android BookingWizard parity.
    @Published var gearCatalog: [DiveCenterRentalGear] = []
    @Published var isLoadingGear = false
    @Published var gearError: String?
    @Published var selectedGearIds: Set<String> = []

    @Published var startDate = Date()
    @Published var endDate = Calendar.current.date(byAdding: .day, value: 3, to: Date()) ?? Date()
    @Published var poolDate = Date()
    @Published var poolTime = "10:00"

    @Published var participantsCount = 1
    @Published var participants: [Booking.Participant] = []

    @Published var preferredInstructorLanguage = ""
    @Published var instructorNotes = ""
    @Published var poolPreferences = ""
    @Published var needsEquipmentRental = false
    @Published var needsPrivateInstructor = false
    @Published var generalNotes = ""

    /// Default on-site; card / Apple Pay use PaymentSheet confirm then create booking.
    @Published var paymentMethod: Booking.Payment.PaymentMethod = .onSite
    @Published var isLoading = false
    @Published var errorMessage: String?
    /// After PaymentSheet succeeds, reuse this PI on retry so we never charge twice.
    private var paidTransactionIdForRetry: String?
    /// Stable create idempotency key across Stripe confirm + create retries.
    private var clientRequestIdForRetry: String?

    let totalSteps = 5

    var selectedService: DiveCenterService? {
        guard let selectedServiceId else { return nil }
        return availableServices.first(where: { $0.id == selectedServiceId })
    }

    var estimateCurrency: String {
        selectedService?.price.currency ?? "USD"
    }

    var selectedGearItems: [DiveCenterRentalGear] {
        gearCatalog.filter { selectedGearIds.contains($0.id) }
    }

    var pricedGearItemIds: [String] {
        selectedGearItems.compactMap { item in
            item.pricedAmount != nil ? item.id : nil
        }
    }

    var pricedGearTotal: Double {
        selectedGearItems.compactMap(\.pricedAmount).reduce(0, +)
    }

    var gearHasOnRequest: Bool {
        selectedGearItems.contains { $0.pricedAmount == nil }
    }

    /// Card requires priced SKUs when rental is requested; on-request / unscoped → on-site.
    var rentalBlocksCard: Bool {
        (needsEquipmentRental && pricedGearItemIds.isEmpty) || gearHasOnRequest
    }

    /// Service estimate only (Android `estimatedServiceAmount`) — null = on-request.
    var estimatedServiceAmount: Double? {
        guard let service = selectedService else { return nil }

        let base = service.price.amount
        // Do not present $0 as a real estimate — treat as on-request.
        guard base > 0 else { return nil }
        let unit = service.pricingUnit.lowercased()
        let days = max(1, Calendar.current.dateComponents([.day], from: startDate, to: endDate).day ?? 0)

        var total: Double
        switch unit {
        case "per_person":
            total = base * Double(participantsCount)
        case "per_group":
            total = base
        case "per_day":
            total = base * Double(days)
        case "per_dive":
            total = base * Double(participantsCount)
        default:
            total = base
        }

        if !needsEquipmentRental, let ownGearDiscountPercent = service.ownGearDiscountPercent {
            total -= total * (ownGearDiscountPercent / 100)
        }

        if let threshold = service.groupDiscountThreshold,
           participantsCount >= threshold,
           let groupDiscountPercent = service.groupDiscountPercent {
            total -= total * (groupDiscountPercent / 100)
        }

        // Match Android/server: night + private surcharges × guests for per_person / per_dive.
        let perGuestUnit = unit == "per_person" || unit == "per_dive"
        let surchargeMult = perGuestUnit ? Double(participantsCount) : 1.0

        if service.type == .nightDive, let nightSurcharge = service.nightDiveSurchargeAmount {
            total += nightSurcharge * surchargeMult
        }

        if needsPrivateInstructor, let privateSurcharge = service.privateInstructorSurchargeAmount {
            total += privateSurcharge * surchargeMult
        }

        return max(0, total)
    }

    /// Service + priced gear. Nil when service on-request (never invent $0).
    var estimatedTotalAmount: Double? {
        guard let service = estimatedServiceAmount else { return nil }
        return max(0, service + pricedGearTotal)
    }

    func canProceed(step: Int) -> Bool {
        switch step {
        case 0:
            guard selectedCenterId != nil else { return false }
            if availableServices.isEmpty { return true }
            return selectedServiceId != nil
        case 1:
            if bookingType == .openWater {
                return endDate >= startDate && participantsCount > 0
            }
            return !poolTime.isEmpty && participantsCount > 0
        case 2, 3:
            return participantsCount > 0
        case 4:
            return selectedCenterId != nil && participantsCount > 0
        default:
            return true
        }
    }

    func syncParticipantsWithCount() {
        if participants.count < participantsCount {
            let missing = participantsCount - participants.count
            for _ in 0..<missing {
                participants.append(
                    Booking.Participant(
                        id: UUID().uuidString,
                        name: "",
                        email: nil,
                        phoneNumber: nil,
                        certificationLevel: nil,
                        isFriend: false,
                        friendUserId: nil
                    )
                )
            }
        } else if participants.count > participantsCount {
            participants = Array(participants.prefix(participantsCount))
        }
    }

    func confirmBooking() async -> ConfirmationResult? {
        guard let userId = AuthenticationService.shared.currentUser?.id,
              let centerId = selectedCenterId else {
            errorMessage = "ui_booking_error_user_or_center_missing".localized
            return nil
        }

        syncParticipantsWithCount()
        errorMessage = nil
        isLoading = true

        let normalizedParticipants = normalizedParticipantsPayload()
        let bookingDate = bookingType == .openWater ? startDate : poolDate
        let startTime = bookingType == .openWater ? "09:00" : poolTime
        let serviceId = selectedServiceId ?? (bookingType == .openWater ? "open_water_request" : "pool_session_request")
        let estimatedAmount = estimatedTotalAmount
        let trimmedGeneralNotes = generalNotes.trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedPoolPreferences = poolPreferences.trimmingCharacters(in: .whitespacesAndNewlines)
        let mergedNotes: String? = {
            var lines: [String] = []
            if let estimatedAmount {
                lines.append("client_price_estimate=\(String(format: "%.2f %@", estimatedAmount, estimateCurrency))")
                lines.append("price_verification=manual_by_dive_center")
            }
            if bookingType == .pool {
                if !trimmedGeneralNotes.isEmpty && !trimmedPoolPreferences.isEmpty {
                    lines.append(trimmedGeneralNotes)
                    lines.append(String(format: LocalizationService.shared.localizedString("poolPreferencesLine", table: "errors"), trimmedPoolPreferences))
                    return lines.joined(separator: "\n")
                }
                if !trimmedGeneralNotes.isEmpty {
                    lines.append(trimmedGeneralNotes)
                    return lines.joined(separator: "\n")
                }
                if !trimmedPoolPreferences.isEmpty {
                    lines.append(String(format: LocalizationService.shared.localizedString("poolPreferencesLine", table: "errors"), trimmedPoolPreferences))
                    return lines.joined(separator: "\n")
                }
                return lines.isEmpty ? nil : lines.joined(separator: "\n")
            }
            if !trimmedGeneralNotes.isEmpty {
                lines.append(trimmedGeneralNotes)
            }
            return lines.isEmpty ? nil : lines.joined(separator: "\n")
        }()
        let gearPayload = buildGearRentalPayload()
        let gearIdsForPi = pricedGearItemIds
        let requestMode: Booking.RequestMode = .manualApproval
        let instructorPrefs = Booking.InstructorPreferences(
            language: preferredInstructorLanguage.isEmpty ? nil : preferredInstructorLanguage,
            notes: instructorNotes.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : instructorNotes.trimmingCharacters(in: .whitespacesAndNewlines),
            privateInstructor: needsPrivateInstructor ? true : nil
        )
        let equipmentRequest = Booking.EquipmentRentalRequest(
            required: needsEquipmentRental,
            items: nil
        )

        let serviceQuoted = estimatedServiceAmount ?? 0
        let amount = (estimatedServiceAmount.map { $0 + pricedGearTotal }) ?? 0
        let requestedCard =
            paymentMethod == .online || paymentMethod == .applePay || paymentMethod == .googlePay
        // Card must include priced gear SKUs; refuse when rental is on-request / unscoped.
        let wantsCardConfirm = requestedCard && amount > 0 && serviceQuoted > 0 && !rentalBlocksCard
        if requestedCard && !wantsCardConfirm {
            errorMessage = StripeBookingPaymentError.amountRequired.errorDescription
            isLoading = false
            paymentMethod = .onSite
            return nil
        }

        do {
            var transactionId: String? = nil
            let resolvedMethod: Booking.Payment.PaymentMethod
            if wantsCardConfirm {
                if let existingPi = paidTransactionIdForRetry {
                    // Retry after create failure — reuse confirmed PI (no second charge).
                    transactionId = existingPi
                } else {
                    // Confirm with PaymentSheet first; paid status comes from webhook only.
                    let days = max(
                        1,
                        Calendar.current.dateComponents([.day], from: startDate, to: endDate).day ?? 0
                    )
                    transactionId = try await StripeBookingPayment.confirmOnlinePayment(
                        diveCenterId: centerId,
                        amount: amount,
                        currency: estimateCurrency,
                        serviceId: serviceId,
                        participantsCount: participantsCount,
                        days: days,
                        bookingDate: bookingDate,
                        bookingDateEnd: bookingType == .openWater ? endDate : nil,
                        needsEquipmentRental: needsEquipmentRental,
                        needsPrivateInstructor: needsPrivateInstructor,
                        gearItemIds: gearIdsForPi.isEmpty ? nil : gearIdsForPi
                    )
                    paidTransactionIdForRetry = transactionId
                }
                resolvedMethod = paymentMethod
            } else {
                resolvedMethod = .onSite
            }

            let clientRequestId = clientRequestIdForRetry ?? UUID().uuidString
            clientRequestIdForRetry = clientRequestId
            var booking = Booking(
                id: UUID().uuidString,
                userId: userId,
                diveCenterId: centerId,
                serviceId: serviceId,
                diveSiteId: selectedDiveSiteId,
                instructorId: selectedInstructorId,
                date: bookingDate,
                startTime: startTime,
                participants: normalizedParticipants,
                gearRental: gearPayload,
                payment: Booking.Payment(
                    method: resolvedMethod,
                    amount: amount,
                    currency: estimateCurrency,
                    status: .pending,
                    transactionId: transactionId,
                    paidAt: nil
                ),
                status: .pending,
                notes: mergedNotes,
                bookingType: bookingType == .openWater ? .openWater : .pool,
                requestMode: requestMode,
                dateEnd: bookingType == .openWater ? endDate : nil,
                sessionId: bookingType == .pool ? "\(poolDate.formatted(date: .numeric, time: .omitted))-\(poolTime)" : nil,
                participantsCount: participantsCount,
                instructorPreferences: bookingType == .openWater ? instructorPrefs : nil,
                // Always bind rental required when requested (open water + pool) for server quote honesty.
                equipmentRental: needsEquipmentRental ? equipmentRequest : nil,
                createdAt: Date(),
                updatedAt: Date()
            )
            booking.clientRequestId = clientRequestId

            var createdBooking: Booking
            do {
                createdBooking = try await NetworkService.shared.createBooking(booking)
            } catch {
                // Paid PI already succeeded — reclaim, then retry create so the
                // orphan skeleton upgrades with real participants / gear / instructor.
                guard wantsCardConfirm,
                      let pi = transactionId,
                      StripeBookingPayment.isReclaimablePaymentIntentId(pi) else {
                    throw error
                }
                _ = try await NetworkService.shared.reclaimPaymentIntent(pi)
                createdBooking = try await NetworkService.shared.createBooking(booking)
            }
            if wantsCardConfirm, let pi = transactionId {
                let status = await StripeBookingPayment.pollServerPaymentStatus(
                    bookingId: createdBooking.id,
                    paymentIntentId: pi
                )
                if status == .paid {
                    createdBooking.payment.status = .paid
                }
            }
            paidTransactionIdForRetry = nil
            clientRequestIdForRetry = nil
            let conversation = await openBookingConversation(centerId: centerId)
            isLoading = false
            return ConfirmationResult(
                booking: createdBooking,
                chatConversation: conversation,
                centerId: centerId
            )
        } catch {
            let detail = NetworkError.userFacingMessage(error)
            if paidTransactionIdForRetry != nil {
                errorMessage = String(
                    format: LocalizationService.shared.localizedString("paySavedFailed", table: "trips"),
                    detail
                )
            } else {
                errorMessage = detail
            }
            isLoading = false
            return nil
        }
    }

    private func normalizedParticipantsPayload() -> [Booking.Participant] {
        participants.enumerated().map { index, participant in
            let trimmedName = participant.name.trimmingCharacters(in: .whitespacesAndNewlines)
            let safeName = trimmedName.isEmpty
                ? String(
                    format: LocalizationService.shared.localizedString("participantNumber", table: "trips"),
                    index + 1
                )
                : trimmedName
            let safeEmail: String? = {
                let raw = participant.email?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                return raw.isEmpty ? nil : raw
            }()
            return Booking.Participant(
                id: participant.id,
                name: safeName,
                email: safeEmail,
                phoneNumber: participant.phoneNumber,
                certificationLevel: participant.certificationLevel,
                isFriend: participant.isFriend,
                friendUserId: participant.friendUserId
            )
        }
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
                        gearName: LocalizationService.shared.localizedString("gearRentalRequested", table: "trips"),
                        size: "TBD",
                        quantity: participantsCount,
                        price: 0
                    )
                ]
                : gear
        }
        return gear.isEmpty ? nil : gear
    }

    private func isoDate(_ date: Date) -> String {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withFullDate]
        return formatter.string(from: date)
    }

    func openBookingConversation(centerId: String) async -> ChatConversation? {
        do {
            let conversation = try await NetworkService.shared.openChatConversation(
                peerType: "dive_center",
                peerId: centerId
            )
            let intro = makeBookingIntroMessage()
            _ = try await NetworkService.shared.sendChatMessage(
                conversationId: conversation.id,
                content: intro
            )
            return conversation
        } catch {
            return nil
        }
    }

    private func tripText(_ key: String) -> String {
        LocalizationService.shared.localizedString(key, table: "trips")
    }

    private func makeBookingIntroMessage() -> String {
        let selectedServiceLine = selectedService?.name ?? tripText("bookingIntroServiceUnknown")
        let estimateLine = estimatedTotalAmount.map { String(format: "%.0f %@", $0, estimateCurrency) } ?? tripText("bookingIntroPriceTbd")
        if bookingType == .openWater {
            let lang = preferredInstructorLanguage.isEmpty ? tripText("bookingIntroLangUnknown") : preferredInstructorLanguage
            let notes = instructorNotes.trimmingCharacters(in: .whitespacesAndNewlines)
            return String(
                format: tripText("bookingIntroDive"),
                selectedServiceLine,
                isoDate(startDate),
                isoDate(endDate),
                participantsCount,
                lang,
                notes.isEmpty ? tripText("bookingIntroNone") : notes,
                estimateLine
            )
        }

        let rental = needsEquipmentRental ? tripText("bookingIntroRentalYes") : tripText("bookingIntroRentalNo")
        let comment = poolPreferences.trimmingCharacters(in: .whitespacesAndNewlines)
        return String(
            format: tripText("bookingIntroPool"),
            selectedServiceLine,
            isoDate(poolDate),
            poolTime,
            participantsCount,
            rental,
            comment.isEmpty ? tripText("bookingIntroNone") : comment,
            estimateLine
        )
    }

    func loadServicesForSelectedCenter() async {
        guard let selectedCenterId else {
            availableServices = []
            selectedServiceId = nil
            servicesError = nil
            return
        }
        isLoadingServices = true
        servicesError = nil
        defer { isLoadingServices = false }
        do {
            let loaded = try await NetworkService.shared.getCenterServices(diveCenterId: selectedCenterId)
            availableServices = loaded.filter { $0.isActive }
            servicesError = nil
            if let selectedServiceId, availableServices.contains(where: { $0.id == selectedServiceId }) {
                return
            }
            selectedServiceId = availableServices.first?.id
        } catch {
            availableServices = []
            selectedServiceId = nil
            servicesError = NetworkError.userFacingMessage(error)
        }
    }

    func loadGearForSelectedCenter() async {
        guard let selectedCenterId else {
            gearCatalog = []
            selectedGearIds = []
            gearError = nil
            return
        }
        isLoadingGear = true
        gearError = nil
        defer { isLoadingGear = false }
        do {
            let list = try await NetworkService.shared.getDiveCenterRentalGear(centerId: selectedCenterId)
            gearCatalog = list
            selectedGearIds = selectedGearIds.filter { id in list.contains { $0.id == id } }
            gearError = nil
        } catch {
            gearCatalog = []
            selectedGearIds = []
            gearError = NetworkError.userFacingMessage(error)
        }
    }
}

#Preview {
    BookingWizardView()
}
