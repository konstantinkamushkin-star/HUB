//
//  BookingConfirmationView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import UIKit
import EventKit

struct BookingConfirmationView: View {
    let booking: Booking
    var onOpenChat: (() -> Void)? = nil
    /// Shown when booking succeeded but center chat / intro message could not be opened.
    var chatSetupWarning: String? = nil
    @Environment(\.dismiss) var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @State private var showCalendarAlert = false
    @State private var calendarAlertMessage = ""
    @State private var displayedPaymentStatus: Booking.Payment.PaymentStatus
    @State private var isRefreshingPayment = false

    init(booking: Booking, onOpenChat: (() -> Void)? = nil, chatSetupWarning: String? = nil) {
        self.booking = booking
        self.onOpenChat = onOpenChat
        self.chatSetupWarning = chatSetupWarning
        _displayedPaymentStatus = State(initialValue: booking.payment.status)
    }
    
    var body: some View {
        ScrollView {
            VStack(spacing: 24) {
                // Success Icon
                Image(systemName: "checkmark.circle.fill")
                    .font(.system(size: 80))
                    .foregroundColor(.green)
                    .padding(.top, 40)
                
                Text(booking.status == .pending ? "ui_booking_sent_title".localized : "ui_booking_confirmed_title".localized)
                    .font(.title)
                    .fontWeight(.bold)
                
                Text(
                    booking.status == .pending
                    ? "ui_booking_sent_message".localized
                    : "ui_booking_confirmed_message".localized
                )
                    .font(.body)
                    .foregroundColor(.secondary)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal)
                
                // Booking Details Card
                VStack(alignment: .leading, spacing: 16) {
                    Text("ui_booking_booking_details".localized)
                        .font(.headline)

                    if booking.isPriceVerifiedByDiveCenter {
                        HStack(spacing: 8) {
                            Image(systemName: "checkmark.seal.fill")
                                .foregroundColor(.green)
                            Text("ui_booking_verified_by_dive_center".localized)
                                .font(.subheadline)
                                .fontWeight(.semibold)
                                .foregroundColor(.green)
                        }
                    }
                    
                    DetailRow(label: "ui_booking_detail_id".localized, value: booking.id.prefix(8).uppercased())
                    DetailRow(label: "ui_booking_detail_date".localized, value: booking.date.formatted(date: .long, time: .none))
                    if let end = booking.dateEnd, !Calendar.current.isDate(end, inSameDayAs: booking.date) {
                        DetailRow(
                            label: localizationService.localizedString("endDate", table: "trips"),
                            value: end.formatted(date: .long, time: .none)
                        )
                    }
                    DetailRow(label: "ui_booking_detail_time".localized, value: booking.startTime)
                    if let siteTitle = booking.diveSiteName?.trimmingCharacters(in: .whitespacesAndNewlines),
                       !siteTitle.isEmpty {
                        DetailRow(
                            label: localizationService.localizedString("diveSite", table: "logbook"),
                            value: siteTitle
                        )
                    }
                    if let instructorTitle = booking.instructorName?.trimmingCharacters(in: .whitespacesAndNewlines),
                       !instructorTitle.isEmpty {
                        DetailRow(
                            label: localizationService.localizedString("instructor", table: "inventory"),
                            value: instructorTitle
                        )
                    }
                    DetailRow(label: "ui_booking_detail_participants".localized, value: "\(booking.participants.count)")
                    if let names = booking.participantNameList {
                        DetailRow(
                            label: localizationService.localizedString("participants", table: "admin"),
                            value: names
                        )
                    }
                    if let language = booking.instructorPreferences?.language?.trimmingCharacters(in: .whitespacesAndNewlines),
                       !language.isEmpty {
                        DetailRow(
                            label: localizationService.localizedString("instructorLanguage", table: "trips"),
                            value: Booking.localizedInstructorLanguage(language)
                        )
                    }
                    if booking.instructorPreferences?.privateInstructor == true {
                        DetailRow(
                            label: "ui_booking_needs_private_instructor".localized,
                            value: ""
                        )
                    }
                    if let instructorNotes = booking.instructorPreferences?.notes?.trimmingCharacters(in: .whitespacesAndNewlines),
                       !instructorNotes.isEmpty {
                        DetailRow(
                            label: localizationService.localizedString("notes", table: "trips"),
                            value: instructorNotes
                        )
                    }
                    if let guestNotes = booking.guestVisibleNotes {
                        DetailRow(
                            label: localizationService.localizedString("notes", table: "trips"),
                            value: guestNotes
                        )
                    }
                    if booking.equipmentRental?.required == true && (booking.gearRental?.isEmpty != false) {
                        DetailRow(
                            label: localizationService.localizedString("gearRentalRequested", table: "trips"),
                            value: ""
                        )
                    }
                    if let gear = booking.gearRental, !gear.isEmpty {
                        let value = gear.map { item in
                            let name = item.gearName.trimmingCharacters(in: .whitespacesAndNewlines)
                            let label = name.isEmpty ? item.gearItemId : name
                            return item.quantity > 1 ? "\(label) × \(item.quantity)" : label
                        }.joined(separator: ", ")
                        DetailRow(
                            label: localizationService.localizedString("gearRentalRequested", table: "trips"),
                            value: value
                        )
                    }
                    DetailRow(label: "ui_booking_detail_status".localized, value: localizedBookingStatus(booking.status))
                    
                    Divider()
                    if let verifiedPrice = booking.manualVerifiedPriceText {
                        DetailRow(label: "ui_booking_detail_final_verified_price".localized, value: verifiedPrice)
                    }
                    DetailRow(label: "ui_booking_detail_amount".localized, value: String(format: "%.2f %@", booking.payment.amount, booking.payment.currency))
                    DetailRow(label: "ui_booking_detail_payment_method".localized, value: localizedPaymentMethod(booking.payment.method))
                    DetailRow(
                        label: localizationService.localizedString("paymentStatus", table: "booking"),
                        value: localizedPaymentStatus(displayedPaymentStatus)
                            + (isRefreshingPayment ? "…" : "")
                    )
                    if let verificationNote = booking.manualVerificationNote {
                        DetailRow(label: "ui_booking_detail_center_note".localized, value: verificationNote)
                    }
                }
                .padding()
                .cardStyle()
                .padding(.horizontal)
                
                // Action Buttons
                VStack(spacing: 12) {
                    if let chatSetupWarning, !chatSetupWarning.isEmpty {
                        Text(chatSetupWarning)
                            .font(.footnote)
                            .foregroundColor(.orange)
                            .multilineTextAlignment(.center)
                            .frame(maxWidth: .infinity)
                            .padding(12)
                            .background(Color.orange.opacity(0.12))
                            .cornerRadius(12)
                    }

                    if let onOpenChat {
                        Button(action: onOpenChat) {
                            Label("ui_booking_open_chat".localized, systemImage: "message.fill")
                                .frame(maxWidth: .infinity)
                                .padding()
                                .background(Color(.systemGray6))
                                .foregroundColor(.primary)
                                .cornerRadius(12)
                        }
                    }

                    Button(action: {
                        addToCalendar()
                    }) {
                        Label("ui_booking_add_to_calendar".localized, systemImage: "calendar")
                            .frame(maxWidth: .infinity)
                            .padding()
                            .background(Color.divePrimary)
                            .foregroundColor(.white)
                            .cornerRadius(12)
                    }
                    
                    Button(action: {
                        SharePresenter.present(items: [shareSummary()])
                    }) {
                        Label("ui_booking_share_booking".localized, systemImage: "square.and.arrow.up")
                            .frame(maxWidth: .infinity)
                            .padding()
                            .background(Color(.systemGray6))
                            .foregroundColor(.primary)
                            .cornerRadius(12)
                    }
                    
                    Button(action: {
                        dismiss()
                    }) {
                        Text("ui_feed_done".localized)
                            .frame(maxWidth: .infinity)
                            .padding()
                            .background(Color.divePrimary.opacity(0.1))
                            .foregroundColor(.divePrimary)
                            .cornerRadius(12)
                    }
                }
                .padding(.horizontal)
                .padding(.bottom, 40)
            }
        }
        .navigationTitle("ui_booking_confirmation".localized)
        .navigationBarTitleDisplayMode(.inline)
        .alert("ui_booking_calendar".localized, isPresented: $showCalendarAlert) {
            Button("ok".localized, role: .cancel) {}
        } message: {
            Text(calendarAlertMessage)
        }
        .task(id: booking.id) {
            await refreshPaymentFromServerIfNeeded()
        }
    }

    /// Poll after card confirm — only flip to paid when webhook/server says so.
    private func refreshPaymentFromServerIfNeeded() async {
        let tx = booking.payment.transactionId?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let wantsPoll =
            displayedPaymentStatus == .pending
            && (booking.payment.method == .online
                || booking.payment.method == .applePay
                || booking.payment.method == .googlePay)
            && tx.hasPrefix("pi_")
            && !tx.contains("_secret_")
        guard wantsPoll else { return }
        isRefreshingPayment = true
        let status = await StripeBookingPayment.pollServerPaymentStatus(
            bookingId: booking.id,
            paymentIntentId: tx
        )
        displayedPaymentStatus = status
        isRefreshingPayment = false
    }
    
    private func addToCalendar() {
        let eventStore = EKEventStore()
        
        if #available(iOS 17.0, *) {
            Task {
                do {
                    let granted = try await eventStore.requestFullAccessToEvents()
                    await MainActor.run {
                        if granted {
                            let event = EKEvent(eventStore: eventStore)
                            event.title = calendarTitle
                            event.startDate = booking.date
                            event.endDate = calendarEnd
                            event.notes = shareSummary()
                            event.calendar = eventStore.defaultCalendarForNewEvents
                            
                            do {
                                try eventStore.save(event, span: .thisEvent)
                                calendarAlertMessage = "ui_booking_calendar_added_success".localized
                            } catch {
                                calendarAlertMessage = "\("ui_booking_calendar_add_failed".localized): \(NetworkError.userFacingMessage(error))"
                            }
                        } else {
                            calendarAlertMessage = "ui_booking_calendar_access_denied".localized
                        }
                        showCalendarAlert = true
                    }
                } catch {
                    await MainActor.run {
                        calendarAlertMessage = "\("ui_booking_calendar_access_request_failed".localized): \(NetworkError.userFacingMessage(error))"
                        showCalendarAlert = true
                    }
                }
            }
        } else {
            eventStore.requestAccess(to: .event) { granted, error in
                DispatchQueue.main.async {
                    if granted {
                        let event = EKEvent(eventStore: eventStore)
                        event.title = self.calendarTitle
                        event.startDate = self.booking.date
                        event.endDate = self.calendarEnd
                        event.notes = self.shareSummary()
                        event.calendar = eventStore.defaultCalendarForNewEvents
                        
                        do {
                            try eventStore.save(event, span: .thisEvent)
                            self.calendarAlertMessage = "ui_booking_calendar_added_success".localized
                        } catch {
                            self.calendarAlertMessage = "\("ui_booking_calendar_add_failed".localized): \(NetworkError.userFacingMessage(error))"
                        }
                    } else {
                        self.calendarAlertMessage = "ui_booking_calendar_access_denied".localized
                    }
                    self.showCalendarAlert = true
                }
            }
        }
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

    private func shareSummary() -> String {
        var lines: [String] = []
        lines.append(
            booking.status == .pending
                ? "ui_booking_sent_title".localized
                : "ui_booking_confirmed_title".localized
        )
        lines.append("\("ui_booking_detail_id".localized): \(booking.id.prefix(8).uppercased())")
        if let center = booking.diveCenterName?.trimmingCharacters(in: .whitespacesAndNewlines), !center.isEmpty {
            lines.append("\("ui_label_center".localized): \(center)")
        }
        if let service = booking.serviceName?.trimmingCharacters(in: .whitespacesAndNewlines), !service.isEmpty {
            lines.append("\("ui_label_service".localized): \(service)")
        }
        lines.append("\("ui_booking_detail_date".localized): \(booking.date.formatted(date: .long, time: .omitted))")
        if let end = booking.dateEnd, !Calendar.current.isDate(end, inSameDayAs: booking.date) {
            lines.append(
                "\(localizationService.localizedString("endDate", table: "trips")): \(end.formatted(date: .long, time: .omitted))"
            )
        }
        lines.append("\("ui_booking_detail_time".localized): \(booking.startTime)")
        if let site = booking.diveSiteName?.trimmingCharacters(in: .whitespacesAndNewlines), !site.isEmpty {
            lines.append("\(localizationService.localizedString("diveSite", table: "logbook")): \(site)")
        }
        if let instructor = booking.instructorName?.trimmingCharacters(in: .whitespacesAndNewlines), !instructor.isEmpty {
            lines.append("\(localizationService.localizedString("instructor", table: "inventory")): \(instructor)")
        }
        lines.append(
            "\("ui_booking_detail_amount".localized): \(String(format: "%.2f %@", booking.payment.amount, booking.payment.currency))"
        )
        return lines.joined(separator: "\n")
    }

    private func localizedBookingStatus(_ status: Booking.BookingStatus) -> String {
        switch status {
        case .pending:
            return localizationService.localizedString("bookingStatusPending", table: "admin")
        case .quoted:
            return localizationService.localizedString("bookingStatusQuoted", table: "admin")
        case .confirmed:
            return localizationService.localizedString("bookingStatusConfirmed", table: "admin")
        case .completed:
            return localizationService.localizedString("bookingStatusCompleted", table: "admin")
        case .cancelled:
            return localizationService.localizedString("bookingStatusCancelled", table: "admin")
        case .refunded:
            return localizationService.localizedString("bookingStatusRefunded", table: "admin")
        case .needsReview:
            return localizationService.localizedString("bookingStatusNeedsReview", table: "admin")
        }
    }

    private func localizedPaymentStatus(_ status: Booking.Payment.PaymentStatus) -> String {
        switch status {
        case .pending:
            return localizationService.localizedString("paymentStatusPending", table: "booking")
        case .paid:
            return localizationService.localizedString("paymentStatusPaid", table: "booking")
        case .failed:
            return localizationService.localizedString("paymentStatusFailed", table: "booking")
        case .refunded:
            return localizationService.localizedString("paymentStatusRefunded", table: "booking")
        case .needsReview:
            return localizationService.localizedString("paymentStatusNeedsReview", table: "booking")
        }
    }

    private func localizedPaymentMethod(_ method: Booking.Payment.PaymentMethod) -> String {
        switch method {
        case .online:
            return localizationService.localizedString("ui_booking_value_2", table: "ui")
        case .onSite:
            return localizationService.localizedString("ui_booking_on_site", table: "ui")
        case .applePay:
            return localizationService.localizedString("ui_booking_apple_pay", table: "ui")
        case .googlePay:
            return localizationService.localizedString("ui_booking_google_pay", table: "ui")
        }
    }
}

struct DetailRow: View {
    let label: String
    let value: String
    
    var body: some View {
        HStack(alignment: .top) {
            Text(label)
                .foregroundColor(.secondary)
            Spacer()
            Text(value)
                .fontWeight(.semibold)
                .multilineTextAlignment(.trailing)
        }
    }
}

#Preview {
    NavigationView {
        BookingConfirmationView(booking: Booking(
            id: UUID().uuidString,
            userId: "user1",
            diveCenterId: "center1",
            serviceId: "service1",
            diveSiteId: "site1",
            instructorId: "instructor1",
            date: Date(),
            startTime: "09:00",
            participants: [],
            gearRental: nil,
            payment: Booking.Payment(method: .online, amount: 100, currency: "USD", status: .paid, transactionId: nil, paidAt: Date()),
            status: .confirmed,
            notes: nil,
            createdAt: Date(),
            updatedAt: Date()
        ))
    }
}
