//
//  DiverProfileModels.swift
//  DiveHub
//
//  Extended diver profile stored in `users.diver_profile` (merged on PATCH /api/auth/me).
//

import Foundation

struct DiverPrivacyPayload: Codable, Hashable {
    var showProfilePhoto: Bool?
    var showCertificationLevel: Bool?
    var showNumberOfDives: Bool?
    var showLocation: Bool?
    var showLastDive: Bool?
    var showEquipment: Bool?
    var showBuddySearchStatus: Bool?
    var showLogbook: Bool?
    var showContactOptions: Bool?
}

struct DiverEmergencyPayload: Codable, Hashable {
    var emergencyContactName: String?
    var emergencyContactPhone: String?
    var medicalNotes: String?
    var insuranceStatus: String?
    var insuranceExpiryDate: String?
}

/// Partner/admin dashboard layout stored under `diver_profile.adminDashboardLayout` (server merge on PATCH).
/// Keys match Android JSON: `managed`, `kpi`, `bookings`, `inventory`, `trips`, plus iOS-only `quick`, `cal`.
struct AdminDashboardLayoutPayload: Codable, Hashable {
    var managed: Bool?
    var kpi: Bool?
    var bookings: Bool?
    var inventory: Bool?
    var trips: Bool?
    var quick: Bool?
    var cal: Bool?
    /// Порядок блоков на главной админки: `quick`, затем `cal` (или наоборот).
    var sectionOrder: [String]?
    /// Видимость быстрых действий внутри блока `quick`.
    var quickActionInstructors: Bool?
    var quickActionServices: Bool?
    /// Порядок карточек быстрых действий: `instructors`, `services`.
    var quickActionOrder: [String]?
    /// Ключи вкладок, скрытые из нижней панели партнёра (`dashboard` игнорируется — главная всегда видна).
    var bottomBarHiddenTabs: [String]?
    /// Порядок вкладок в нижней панели (подмножество `PartnerShellTab.orderedKeys`); пусто = порядок по умолчанию.
    var bottomBarOrder: [String]?
    /// Быстрые действия на главной: ключи вкладок (`dashboard`…`profile`) и/или `instructors` (ярлык на профиль).
    var quickActionTargets: [String]?

    static let accountDefaults = AdminDashboardLayoutPayload(
        managed: true,
        kpi: true,
        bookings: true,
        inventory: true,
        trips: true,
        quick: true,
        cal: true,
        sectionOrder: ["quick", "cal"],
        quickActionInstructors: true,
        quickActionServices: true,
        quickActionOrder: ["instructors", "services"],
        bottomBarHiddenTabs: [],
        bottomBarOrder: nil,
        quickActionTargets: ["instructors", "services"],
    )
}

struct DiverProfilePayload: Codable, Hashable {
    var displayName: String?
    var username: String?
    var city: String?
    var certificationLevel: String?
    var certifyingAgency: String?
    /// Несколько агентств (дубликаты с `certifyingAgency` для обратной совместимости).
    var certifyingAgencies: [String]?
    /// When agency is "None yet" — informational for UI / buddy matching.
    var noCertYet: Bool?
    var totalDivesRange: String?
    var lastDiveDate: String?
    var preferredDiveTypes: [String]?
    var preferredDepthRange: String?
    var diveInterests: [String]?
    var ownEquipment: [String]?
    var languagesSpoken: [String]?
    var lookingForBuddy: Bool?
    var privacy: DiverPrivacyPayload?
    var emergency: DiverEmergencyPayload?
    /// Server-owned optimistic concurrency for `emergency` (do not PATCH as author).
    var emergencyRev: Int?
    var emergencyUpdatedAt: String?
    /// Required when writing `emergency`: last known `emergencyRev` (409 if stale).
    var expectedEmergencyRev: Int?
    var onboardingCompleted: Bool?
    var adminDashboardLayout: AdminDashboardLayoutPayload?
    /// Server-owned optimistic concurrency for `adminDashboardLayout` (do not PATCH as author).
    var adminDashboardLayoutRev: Int?
    var adminDashboardLayoutUpdatedAt: String?
    /// Required when writing `adminDashboardLayout`: last known `adminDashboardLayoutRev` (409 if stale).
    var expectedAdminDashboardLayoutRev: Int?
    /// Cross-device gear size kits (Android uses the same key + epoch ms fields).
    var savedGearProfiles: [SavedGearProfilePayload]?
    /// Server-owned optimistic concurrency for `savedGearProfiles` (do not PATCH as author).
    var savedGearProfilesRev: Int?
    var savedGearProfilesUpdatedAt: String?
    /// Required when writing `savedGearProfiles`: last known `savedGearProfilesRev` (409 if stale).
    var expectedSavedGearProfilesRev: Int?
    /// Server-owned notification prefs (PATCH `/users/me/settings/notifications` only).
    var notificationSettings: NotificationSettingsPayload?
    var notificationSettingsRev: Int?
    var notificationSettingsUpdatedAt: String?
}

struct NotificationSettingsPayload: Codable, Hashable {
    var pushNotifications: Bool?
    var bookingReminders: Bool?
    var friendActivity: Bool?
    var newMessages: Bool?
}

/// Wire format shared with Android `GearProfileStored` under `diverProfile.savedGearProfiles`.
struct SavedGearProfilePayload: Codable, Hashable, Identifiable {
    let id: String
    var name: String
    var items: [SavedGearProfileItemPayload]
    var createdAtMs: Int64
    var updatedAtMs: Int64
}

struct SavedGearProfileItemPayload: Codable, Hashable, Identifiable {
    let id: String
    var category: String
    var size: String
    var notes: String?
}

extension GearProfile {
    func toSavedPayload() -> SavedGearProfilePayload {
        SavedGearProfilePayload(
            id: id,
            name: name,
            items: items.map {
                SavedGearProfileItemPayload(
                    id: $0.id,
                    category: $0.category.rawValue,
                    size: $0.size,
                    notes: $0.notes
                )
            },
            createdAtMs: Int64((createdAt.timeIntervalSince1970 * 1000.0).rounded()),
            updatedAtMs: Int64((updatedAt.timeIntervalSince1970 * 1000.0).rounded())
        )
    }

    static func fromSavedPayload(_ payload: SavedGearProfilePayload) -> GearProfile {
        GearProfile(
            id: payload.id,
            name: payload.name,
            items: payload.items.map {
                GearProfileItem(
                    id: $0.id,
                    category: GearItem.GearCategory(rawValue: $0.category) ?? .other,
                    size: $0.size,
                    notes: $0.notes
                )
            },
            createdAt: Date(timeIntervalSince1970: TimeInterval(payload.createdAtMs) / 1000.0),
            updatedAt: Date(timeIntervalSince1970: TimeInterval(payload.updatedAtMs) / 1000.0)
        )
    }
}

enum DiverProfileCatalog {
    static let certificationLevels: [String] = [
        "TRY_SCUBA",
        "OPEN_WATER",
        "ADVANCED_OPEN_WATER",
        "RESCUE",
        "DIVEMASTER",
        "INSTRUCTOR",
        "NITROX",
        "ADVANCED_NITROX",
        "DECO_PROCEDURES",
        "EXTENDED_RANGE",
        "TRIMIX",
        "ADVANCED_TRIMIX",
        "DEEP_TRIMIX",
        "FREEDIVER",
        "OTHER",
    ]

    static let certifyingAgencies: [String] = [
        "PADI", "SSI", "CMAS", "NAUI", "RAID", "GUE", "OTHER", "NONE_YET",
    ]

    static let diveCountRanges: [String] = [
        "0", "1_10", "11_25", "26_50", "51_100", "100_PLUS",
    ]

    static let diveInterests: [String] = [
        "WRECK", "DRIFT", "NIGHT", "CAVE", "PHOTOGRAPHY", "VIDEOGRAPHY",
        "MACRO", "BIG_ANIMALS", "TECHNICAL", "FREEDIVING", "COLD_WATER", "CORAL_REEFS",
    ]

    static let equipmentKeys: [String] = [
        "BCD", "REGULATOR", "COMPUTER", "MASK_FINS_SNORKEL", "WETSUIT_DRY_SUIT",
        "TORCH", "CAMERA",
    ]
}

extension User {
    /// Heuristic 0…1 for Explore banner (ТЗ ~70%).
    func profileCompletionFraction() -> Double {
        var score = 0.0
        let parts: [Bool] = [
            diverProfile?.onboardingCompleted == true,
            !(diverProfile?.displayName?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true)
                || !((firstName ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && (lastName ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty),
            !(countryCode ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            diverProfile?.certificationLevel != nil || diverProfile?.noCertYet == true,
            diverProfile?.totalDivesRange != nil,
            diverProfile?.certifyingAgency != nil || !(diverProfile?.certifyingAgencies ?? []).isEmpty,
            diverProfile?.privacy != nil,
            !(avatarURL ?? "").isEmpty,
            !(diverProfile?.city ?? "").isEmpty,
            !(diverProfile?.diveInterests ?? []).isEmpty,
        ]
        score = parts.reduce(0) { $0 + ($1 ? 1 : 0) }
        return score / Double(parts.count)
    }
}
