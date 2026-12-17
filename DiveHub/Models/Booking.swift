//
//  Booking.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation

struct Booking: Identifiable, Codable {
    enum BookingType: String, Codable {
        case openWater = "open_water"
        case pool = "pool"
    }
    
    enum RequestMode: String, Codable {
        case instant = "instant"
        case manualApproval = "manual_approval"
    }
    
    struct InstructorPreferences: Codable {
        var language: String?
        var notes: String?
        /// When true, server applies private-instructor surcharge on catalog quote.
        var privateInstructor: Bool?
    }
    
    struct EquipmentRentalRequest: Codable {
        var required: Bool
        var items: [String]?
    }
    
    let id: String
    /// Client idempotency key for create retries (server unique per user when set).
    var clientRequestId: String? = nil
    var userId: String
    /// Null for instructor-organized trip holds (no dive center).
    var diveCenterId: String?
    var serviceId: String
    /// Resolved title for `serviceId` when the list API can name the service, course, or trip.
    var serviceName: String? = nil
    /// Resolved dive center title for `diveCenterId`.
    var diveCenterName: String? = nil
    var diveSiteName: String? = nil
    var instructorName: String? = nil
    var diveSiteId: String?
    var instructorId: String?
    var date: Date
    var startTime: String
    var participants: [Participant]
    var gearRental: [GearRental]?
    var payment: Payment
    var status: BookingStatus
    var notes: String?
    var bookingType: BookingType? = nil
    var requestMode: RequestMode? = nil
    var dateEnd: Date? = nil
    var sessionId: String? = nil
    var participantsCount: Int? = nil
    var instructorPreferences: InstructorPreferences? = nil
    var equipmentRental: EquipmentRentalRequest? = nil
    var createdAt: Date
    var updatedAt: Date

    var manualVerificationNote: String? {
        guard let notes else { return nil }
        let lines = notes.split(whereSeparator: \.isNewline).map(String.init)
        guard let raw = lines.first(where: { $0.hasPrefix("manual_note=") }) else {
            return nil
        }
        let value = String(raw.dropFirst("manual_note=".count)).trimmingCharacters(in: .whitespacesAndNewlines)
        return value.isEmpty ? nil : value
    }

    var manualVerifiedPriceText: String? {
        guard let notes else { return nil }
        let lines = notes.split(whereSeparator: \.isNewline).map(String.init)
        guard let raw = lines.first(where: { $0.hasPrefix("manual_verified_price=") }) else {
            return nil
        }
        let value = String(raw.dropFirst("manual_verified_price=".count)).trimmingCharacters(in: .whitespacesAndNewlines)
        return value.isEmpty ? nil : value
    }

    var isPriceVerifiedByDiveCenter: Bool {
        manualVerifiedPriceText != nil
    }

    /// Guest-written notes, without the center's price and verification lines.
    var guestVisibleNotes: String? {
        guard let notes else { return nil }
        let kept = notes.split(whereSeparator: \.isNewline).map(String.init).filter { line in
            let trimmed = line.trimmingCharacters(in: .whitespacesAndNewlines)
            return !trimmed.isEmpty
                && !trimmed.hasPrefix("manual_verified_price=")
                && !trimmed.hasPrefix("manual_note=")
                && !trimmed.hasPrefix("client_price_estimate=")
                && !trimmed.hasPrefix("price_verification=")
        }
        let text = kept.joined(separator: "\n")
        return text.isEmpty ? nil : text
    }

    var participantNameList: String? {
        let names = participants.map { $0.name.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
        return names.isEmpty ? nil : names.joined(separator: ", ")
    }

    static func localizedInstructorLanguage(_ raw: String) -> String {
        let key: String
        switch raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
        case "ru": key = "langRussian"
        case "en": key = "langEnglish"
        case "es": key = "langSpanish"
        case "fr": key = "langFrench"
        case "de": key = "langGerman"
        case "zh": key = "langChinese"
        case "ar": key = "langArabic"
        default: return raw
        }
        return LocalizationService.shared.localizedString(key, table: "trips")
    }
    
    enum BookingStatus: String, Codable {
        case pending = "pending"
        case quoted = "quoted"
        case confirmed = "confirmed"
        case completed = "completed"
        case cancelled = "cancelled"
        case refunded = "refunded"
        case needsReview = "needs_review"

        var displayName: String {
            let key: String
            switch self {
            case .pending: key = "bookingStatusPending"
            case .quoted: key = "bookingStatusQuoted"
            case .confirmed: key = "bookingStatusConfirmed"
            case .completed: key = "bookingStatusCompleted"
            case .cancelled: key = "bookingStatusCancelled"
            case .refunded: key = "bookingStatusRefunded"
            case .needsReview: key = "bookingStatusNeedsReview"
            }
            return LocalizationService.shared.localizedString(key, table: "admin")
        }
    }
    
    struct Participant: Identifiable, Codable {
        let id: String
        var name: String
        var email: String?
        var phoneNumber: String?
        var certificationLevel: String?
        var isFriend: Bool
        var friendUserId: String?
    }
    
    struct GearRental: Identifiable, Codable {
        let id: String
        var gearItemId: String
        var gearName: String
        var size: String
        var quantity: Int
        var price: Double
    }
    
    struct Payment: Codable {
        var method: PaymentMethod
        var amount: Double
        var currency: String
        var status: PaymentStatus
        var transactionId: String?
        var paidAt: Date?
        
        enum PaymentMethod: String, Codable {
            case online = "online"
            case onSite = "on_site"
            case applePay = "apple_pay"
            case googlePay = "google_pay"
        }
        
        enum PaymentStatus: String, Codable {
            case pending = "pending"
            case paid = "paid"
            case refunded = "refunded"
            case failed = "failed"
            case needsReview = "needs_review"
        }
    }
}
