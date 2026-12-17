//
//  StripeBookingPayment.swift
//  DiveHub
//
//  Presents Stripe PaymentSheet for booking card / Apple Pay confirm.
//  Does not mark bookings paid — webhook (or matching backend confirm) does.
//

import Foundation
import StripePaymentSheet
import UIKit

enum StripeBookingPaymentError: LocalizedError {
    case missingPublishableKey
    case missingClientSecret
    case missingPaymentIntentId
    case noPresenter
    case canceled
    case failed(String)
    /// Sheet dismissed but unpaid PI cancel failed — hold may remain until TTL.
    case cancelReleaseFailed(String)
    case amountRequired
    case gearMetadataTooLong
    case participantDivingMetadataTooLong

    var errorDescription: String? {
        switch self {
        case .missingPublishableKey, .missingClientSecret, .missingPaymentIntentId, .noPresenter:
            return LocalizationService.shared.localizedString("paySetup", table: "trips")
        case .canceled:
            return LocalizationService.shared.localizedString("payCanceled", table: "trips")
        case .failed(let message):
            return String(format: LocalizationService.shared.localizedString("payFailed", table: "trips"), message)
        case .cancelReleaseFailed(let detail):
            return String(format: LocalizationService.shared.localizedString("payReleaseFailed", table: "trips"), detail)
        case .amountRequired:
            return LocalizationService.shared.localizedString("payAmount", table: "trips")
        case .gearMetadataTooLong:
            return LocalizationService.shared.localizedString("payGearLimit", table: "trips")
        case .participantDivingMetadataTooLong:
            return LocalizationService.shared.localizedString("payGuestLimit", table: "trips")
        }
    }
}

struct StripePaymentIntentResult: Codable {
    let clientSecret: String?
    let paymentIntentId: String?
    let publishableKey: String?
    let amount: Double?
    let currency: String?
}

enum StripeBookingPayment {
    /// True for a Stripe PaymentIntent id safe to reclaim (`pi_…`, not a client secret).
    static func isReclaimablePaymentIntentId(_ raw: String?) -> Bool {
        guard let id = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !id.isEmpty else {
            return false
        }
        return id.hasPrefix("pi_") && !id.contains("_secret_")
    }

    /// ISO date string for PaymentIntent metadata (`bookingDate` / `bookingDateEnd`).
    static func isoBookingDateString(_ date: Date?) -> String? {
        guard let date else { return nil }
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime]
        return f.string(from: date)
    }

    /// Creates a PaymentIntent via backend (server-priced) and presents PaymentSheet.
    /// Returns the PaymentIntent id on Completed (store as `transactionId`, keep payment status pending).
    @MainActor
    static func confirmOnlinePayment(
        diveCenterId: String,
        amount: Double? = nil,
        currency: String? = nil,
        serviceId: String? = nil,
        courseId: String? = nil,
        tripId: String? = nil,
        participantsCount: Int? = nil,
        days: Int? = nil,
        bookingDate: Date? = nil,
        bookingDateEnd: Date? = nil,
        needsEquipmentRental: Bool? = nil,
        needsPrivateInstructor: Bool? = nil,
        participantIsDiving: [Bool]? = nil,
        gearItemIds: [String]? = nil,
        priceOptionId: String? = nil
    ) async throws -> String {
        if let amount, amount <= 0 { throw StripeBookingPaymentError.amountRequired }
        // Stripe metadata values max 500 chars — fail before PI create (server also rejects).
        if let gearItemIds {
            let csv = gearItemIds.joined(separator: ",")
            if csv.count > 500 {
                throw StripeBookingPaymentError.gearMetadataTooLong
            }
        }
        // Compact "1,0,1" encoding — same as backend encodeParticipantIsDiving.
        if let participantIsDiving {
            let divingCsv = participantIsDiving.map { $0 ? "1" : "0" }.joined(separator: ",")
            if divingCsv.count > 500 {
                throw StripeBookingPaymentError.participantDivingMetadataTooLong
            }
        }

        let pi = try await NetworkService.shared.createBookingPaymentIntent(
            diveCenterId: diveCenterId,
            amount: amount,
            currency: currency,
            serviceId: serviceId,
            courseId: courseId,
            tripId: tripId,
            participantsCount: participantsCount,
            days: days,
            bookingDate: isoBookingDateString(bookingDate),
            bookingDateEnd: isoBookingDateString(bookingDateEnd),
            needsEquipmentRental: needsEquipmentRental,
            needsPrivateInstructor: needsPrivateInstructor,
            participantIsDiving: participantIsDiving,
            gearItemIds: gearItemIds,
            priceOptionId: priceOptionId
        )
        guard let clientSecret = pi.clientSecret?.trimmingCharacters(in: .whitespacesAndNewlines),
              !clientSecret.isEmpty else {
            throw StripeBookingPaymentError.missingClientSecret
        }
        guard let publishableKey = pi.publishableKey?.trimmingCharacters(in: .whitespacesAndNewlines),
              !publishableKey.isEmpty else {
            throw StripeBookingPaymentError.missingPublishableKey
        }
        guard let paymentIntentId = pi.paymentIntentId?.trimmingCharacters(in: .whitespacesAndNewlines),
              paymentIntentId.hasPrefix("pi_"),
              !paymentIntentId.contains("_secret_") else {
            throw StripeBookingPaymentError.missingPaymentIntentId
        }

        STPAPIClient.shared.publishableKey = publishableKey

        var configuration = PaymentSheet.Configuration()
        configuration.merchantDisplayName = "DiveHub"
        let sheet = PaymentSheet(
            paymentIntentClientSecret: clientSecret,
            configuration: configuration
        )

        guard let presenter = topViewController() else {
            throw StripeBookingPaymentError.noPresenter
        }

        return try await withCheckedThrowingContinuation { continuation in
            sheet.present(from: presenter) { result in
                switch result {
                case .completed:
                    continuation.resume(returning: paymentIntentId)
                case .canceled:
                    // Await cancel — sheet dismiss ≠ payment outcome. If PI is already
                    // terminal (succeeded/processing/requires_capture), treat as success.
                    Task {
                        await Self.finishAfterSheetDismiss(
                            paymentIntentId: paymentIntentId,
                            failedMessage: nil,
                            continuation: continuation
                        )
                    }
                case .failed(let error):
                    let message = error.localizedDescription
                    Task {
                        await Self.finishAfterSheetDismiss(
                            paymentIntentId: paymentIntentId,
                            failedMessage: message,
                            continuation: continuation
                        )
                    }
                }
            }
        }
    }

    /// Resolves PaymentSheet cancel/fail after attempting unpaid PI cancel.
    private static func finishAfterSheetDismiss(
        paymentIntentId: String,
        failedMessage: String?,
        continuation: CheckedContinuation<String, Error>
    ) async {
        let terminal: Set<String> = ["succeeded", "processing", "requires_capture"]
        do {
            let res = try await NetworkService.shared.cancelBookingPaymentIntent(paymentIntentId)
            let status = (res.status ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            let statusLc = status.lowercased()
            let canceled = (res.canceled == true) || statusLc == "canceled" || statusLc == "cancelled"
            if canceled {
                if let failedMessage {
                    continuation.resume(throwing: StripeBookingPaymentError.failed(failedMessage))
                } else {
                    continuation.resume(throwing: StripeBookingPaymentError.canceled)
                }
            } else if terminal.contains(statusLc) {
                // PI already charged/processing despite sheet dismiss — proceed to booking create.
                continuation.resume(returning: paymentIntentId)
            } else {
                let detail = status.isEmpty ? "unknown" : status
                continuation.resume(throwing: StripeBookingPaymentError.cancelReleaseFailed(detail))
            }
        } catch {
            let detail = error.localizedDescription
            continuation.resume(throwing: StripeBookingPaymentError.cancelReleaseFailed(detail))
        }
    }

    /// Lightweight poll after PaymentSheet — returns `.paid` only if the server/webhook says so.
    /// Never invents paid locally. Times out as `.pending`.
    @MainActor
    static func pollServerPaymentStatus(
        bookingId: String? = nil,
        paymentIntentId: String? = nil,
        attempts: Int = 8,
        intervalNanoseconds: UInt64 = 1_500_000_000
    ) async -> Booking.Payment.PaymentStatus {
        let bid = bookingId?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let pi = paymentIntentId?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        guard !bid.isEmpty || (pi.hasPrefix("pi_") && !pi.contains("_secret_")) else {
            return .pending
        }
        for _ in 0..<max(1, attempts) {
            try? await Task.sleep(nanoseconds: intervalNanoseconds)
            guard let bookings = try? await NetworkService.shared.getBookings() else { continue }
            let match = bookings.first { b in
                if !bid.isEmpty, b.id == bid { return true }
                if !pi.isEmpty, b.payment.transactionId == pi { return true }
                return false
            }
            if let match, match.payment.status == .paid {
                return .paid
            }
        }
        return .pending
    }

    private static func topViewController(base: UIViewController? = nil) -> UIViewController? {
        let root = base ?? UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap(\.windows)
            .first(where: \.isKeyWindow)?
            .rootViewController

        if let navigation = root as? UINavigationController {
            return topViewController(base: navigation.visibleViewController)
        }
        if let tab = root as? UITabBarController {
            return topViewController(base: tab.selectedViewController)
        }
        if let presented = root?.presentedViewController, !presented.isBeingDismissed {
            return topViewController(base: presented)
        }
        return root
    }
}
