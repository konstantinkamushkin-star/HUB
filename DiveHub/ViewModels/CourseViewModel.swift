//
//  CourseViewModel.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation
import Combine

@MainActor
class CourseViewModel: ObservableObject {
    @Published var courses: [Course] = []
    @Published var isLoading = false
    @Published var errorMessage: String?
    
    /// After PaymentSheet succeeds, reuse this PI on retry so we never charge twice.
    private var paidTransactionIdForRetry: String?
    private var clientRequestIdForRetry: String?

    enum CourseBookingError: LocalizedError {
        case notAuthenticated
        case missingDiveCenter
        case emptyParticipants
        case instructorRequired
        case paidCreateFailed(String)
        
        var errorDescription: String? {
            switch self {
            case .notAuthenticated:
                return LocalizationService.shared.localizedString("courseNotSignedIn", table: "courses")
            case .missingDiveCenter:
                return LocalizationService.shared.localizedString("courseNoCenter", table: "courses")
            case .emptyParticipants:
                return LocalizationService.shared.localizedString("courseNeedParticipant", table: "courses")
            case .instructorRequired:
                return LocalizationService.shared.localizedString("mustSelectInstructor", table: "courses")
            case .paidCreateFailed(let detail):
                return String(format: LocalizationService.shared.localizedString("paySavedFailed", table: "trips"), detail)
            }
        }
    }
    
    func loadCourses(diveCenterId: String? = nil) async {
        isLoading = true
        errorMessage = nil
        
        #if DEBUG
        // Use test data if explicitly requested or if no user is logged in
        if ProcessInfo.processInfo.environment["USE_TEST_DATA"] == "true" || AuthenticationService.shared.currentUser == nil {
            courses = TestData.testCourses
            isLoading = false
            return
        }
        #endif
        
        do {
            let loadedCourses = try await NetworkService.shared.getCourses(diveCenterId: diveCenterId)
            // Replace courses instead of appending to avoid duplicates
            courses = loadedCourses
            isLoading = false
        } catch {
            // Never inject test courses on API failure — that looks like a real catalog.
            errorMessage = NetworkError.userFacingMessage(error)
            isLoading = false
        }
    }
    
    func createCourse(_ course: Course) async throws -> Course {
        return try await NetworkService.shared.createCourse(course)
    }
    
    func updateCourse(_ course: Course) async throws -> Course {
        return try await NetworkService.shared.updateCourse(course)
    }
    
    func deleteCourse(courseId: String) async throws {
        try await NetworkService.shared.deleteCourse(courseId: courseId)
        courses.removeAll { $0.id == courseId }
    }
    
    func bookCourse(
        _ course: Course,
        preferredDate: Date,
        participants: [Booking.Participant],
        paymentMethod: Booking.Payment.PaymentMethod,
        notes: String?,
        instructorUserId: String? = nil
    ) async throws -> Booking {
        guard let user = AuthenticationService.shared.currentUser else {
            throw CourseBookingError.notAuthenticated
        }
        guard let diveCenterId = course.diveCenterId, !diveCenterId.isEmpty else {
            throw CourseBookingError.missingDiveCenter
        }
        guard !participants.isEmpty else {
            throw CourseBookingError.emptyParticipants
        }
        
        let assigned = course.assignedInstructorUserIds
        let resolvedInstructor: String?
        if assigned.count > 1 {
            guard let picked = instructorUserId, assigned.contains(picked) else {
                throw CourseBookingError.instructorRequired
            }
            resolvedInstructor = picked
        } else if assigned.count == 1 {
            resolvedInstructor = assigned[0]
        } else {
            resolvedInstructor = instructorUserId ?? course.instructorId
        }
        
        // Server model: courses.price_amount is per person × guest count.
        let unitQuoted = course.quotedPriceOrNil
        let payCurrency = unitQuoted != nil ? course.quotedCurrencyOrUSD : "USD"
        let guestCount = max(1, participants.count)
        let payAmount = (unitQuoted ?? 0) * Double(guestCount)
        let requestedCard =
            paymentMethod == .online || paymentMethod == .applePay || paymentMethod == .googlePay
        // Card only with a positive quote — never invent $0 for PaymentSheet.
        let wantsCardConfirm = requestedCard && (unitQuoted ?? 0) > 0
        if requestedCard && !wantsCardConfirm {
            throw StripeBookingPaymentError.amountRequired
        }
        var noteLines: [String] = []
        if let notes, !notes.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            noteLines.append(notes.trimmingCharacters(in: .whitespacesAndNewlines))
        }
        if let unitQuoted {
            noteLines.append(
                "client_price_estimate=\(String(format: "%.2f %@", payAmount, payCurrency)) (\(String(format: "%.2f", unitQuoted)) × \(guestCount))"
            )
            noteLines.append("price_verification=manual_by_dive_center")
        } else {
            noteLines.append(LocalizationService.shared.localizedString("coursePriceOnRequest", table: "trips"))
        }

        // Course.duration is days; PI daySpan matches Android open-water semantics
        // (between start→end). End = start + days so span == days when days > 1.
        let courseDays = max(1, min(365, course.duration))
        let bookingDateEnd: Date? =
            courseDays > 1
            ? Calendar.current.date(byAdding: .day, value: courseDays, to: preferredDate)
            : nil

        var transactionId: String? = nil
        let resolvedMethod: Booking.Payment.PaymentMethod
        if wantsCardConfirm {
            if let existingPi = paidTransactionIdForRetry {
                // Retry after create failure — reuse confirmed PI (no second charge).
                transactionId = existingPi
            } else {
                // Confirm with PaymentSheet first; paid status comes from webhook only.
                transactionId = try await StripeBookingPayment.confirmOnlinePayment(
                    diveCenterId: diveCenterId,
                    amount: payAmount,
                    currency: payCurrency,
                    courseId: course.id,
                    participantsCount: guestCount,
                    days: courseDays,
                    bookingDate: preferredDate,
                    bookingDateEnd: bookingDateEnd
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
            userId: user.id,
            diveCenterId: diveCenterId,
            serviceId: course.id,
            diveSiteId: nil,
            instructorId: resolvedInstructor,
            date: preferredDate,
            startTime: "09:00",
            participants: participants,
            gearRental: nil,
            payment: Booking.Payment(
                method: resolvedMethod,
                amount: payAmount,
                currency: payCurrency,
                status: .pending,
                transactionId: transactionId,
                paidAt: nil
            ),
            status: .pending,
            notes: noteLines.isEmpty ? nil : noteLines.joined(separator: "\n"),
            dateEnd: bookingDateEnd,
            createdAt: Date(),
            updatedAt: Date()
        )
        booking.clientRequestId = clientRequestId

        do {
            var created: Booking
            do {
                created = try await NetworkService.shared.createBooking(booking)
            } catch {
                // Paid PI already succeeded — reclaim, then retry create so the
                // orphan skeleton upgrades with real participants / instructor.
                guard wantsCardConfirm,
                      let pi = transactionId,
                      StripeBookingPayment.isReclaimablePaymentIntentId(pi) else {
                    throw error
                }
                _ = try await NetworkService.shared.reclaimPaymentIntent(pi)
                created = try await NetworkService.shared.createBooking(booking)
            }
            if wantsCardConfirm, let pi = transactionId {
                let status = await StripeBookingPayment.pollServerPaymentStatus(
                    bookingId: created.id,
                    paymentIntentId: pi
                )
                if status == .paid {
                    created.payment.status = .paid
                }
            }
            paidTransactionIdForRetry = nil
            clientRequestIdForRetry = nil
            return created
        } catch {
            if paidTransactionIdForRetry != nil {
                let detail = NetworkError.userFacingMessage(error)
                throw CourseBookingError.paidCreateFailed(detail)
            }
            throw error
        }
    }
}
