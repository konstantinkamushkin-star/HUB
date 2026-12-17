//
//  SettingsService.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation
import Combine
import SwiftUI

/// Тема интерфейса: системная или принудительно светлая/тёмная.
enum AppThemePreference: String, Codable, CaseIterable {
    case system
    case light
    case dark

    /// Для `.preferredColorScheme`: `nil` = как на устройстве.
    var colorScheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }
}

/// Глобальный масштаб интерфейса (корневой `scaleEffect` в `DiveHubApp`).
enum InterfaceScalePreset: String, Codable, CaseIterable, Identifiable {
    case compact
    case standard
    case comfortable
    case large

    var id: String { rawValue }

    var factor: CGFloat {
        switch self {
        case .compact: return 0.9
        case .standard: return 1.0
        case .comfortable: return 1.1
        case .large: return 1.25
        }
    }
}

enum MeasurementUnit: String, Codable, CaseIterable {
    case metric = "metric"
    case imperial = "imperial"
    
    var displayName: String {
        switch self {
        case .metric: return LocalizationService.shared.localizedString("unitMetric", table: "settings")
        case .imperial: return LocalizationService.shared.localizedString("unitImperial", table: "settings")
        }
    }
}

enum DepthUnit: String, Codable {
    case meters = "meters"
    case feet = "feet"
}

enum TemperatureUnit: String, Codable {
    case celsius = "celsius"
    case fahrenheit = "fahrenheit"
}

struct MeasurementUnits: Codable {
    var depth: DepthUnit = .meters
    var temperature: TemperatureUnit = .celsius
    
    static var metric: MeasurementUnits {
        MeasurementUnits(depth: .meters, temperature: .celsius)
    }
    
    static var imperial: MeasurementUnits {
        MeasurementUnits(depth: .feet, temperature: .fahrenheit)
    }
}

class SettingsService: ObservableObject {
    static let shared = SettingsService()
    
    @Published var notificationSettings = NotificationSettings()
    @Published var privacySettings = PrivacySettings()
    @Published var measurementUnits = MeasurementUnits.metric
    @Published var themePreference: AppThemePreference = .system
    @Published var interfaceScalePreset: InterfaceScalePreset = .standard
    /// Last failed privacy/notification sync (user-facing); cleared on success.
    @Published var settingsSyncError: String?

    private let notificationSettingsKey = "notification_settings"
    private let privacySettingsKey = "privacy_settings"
    private let measurementUnitsKey = "measurement_units"
    private let themePreferenceKey = "app_theme_preference"
    private let interfaceScalePresetKey = "interface_scale_preset"
    
    private init() {
        loadSettings()
    }
    
    func loadSettings() {
        // Load from UserDefaults
        if let data = UserDefaults.standard.data(forKey: notificationSettingsKey),
           let settings = try? JSONDecoder().decode(NotificationSettings.self, from: data) {
            notificationSettings = settings
        }
        
        if let data = UserDefaults.standard.data(forKey: privacySettingsKey),
           let settings = try? JSONDecoder().decode(PrivacySettings.self, from: data) {
            privacySettings = settings
        }
        
        if let data = UserDefaults.standard.data(forKey: measurementUnitsKey),
           let units = try? JSONDecoder().decode(MeasurementUnits.self, from: data) {
            measurementUnits = units
        }

        if let raw = UserDefaults.standard.string(forKey: themePreferenceKey),
           let pref = AppThemePreference(rawValue: raw) {
            themePreference = pref
        }

        if let raw = UserDefaults.standard.string(forKey: interfaceScalePresetKey),
           let preset = InterfaceScalePreset(rawValue: raw) {
            interfaceScalePreset = preset
        }
    }

    /// Значение для корневого масштаба (с ограничением).
    var interfaceScale: CGFloat {
        min(max(interfaceScalePreset.factor, 0.8), 1.35)
    }

    func saveThemePreference(_ value: AppThemePreference) {
        themePreference = value
        UserDefaults.standard.set(value.rawValue, forKey: themePreferenceKey)
    }

    func saveInterfaceScalePreset(_ value: InterfaceScalePreset) {
        interfaceScalePreset = value
        UserDefaults.standard.set(value.rawValue, forKey: interfaceScalePresetKey)
    }
    
    func saveNotificationSettings() {
        // Optimistic UI already mutated `notificationSettings`; only persist after API OK
        // (parity with Android ProfilePreferencesRepository rollback).
        let attempted = notificationSettings
        let previous = persistedNotificationSettings()
        Task { @MainActor in
            let ok = await syncNotificationSettingsToAPI()
            if ok {
                if let data = try? JSONEncoder().encode(attempted) {
                    UserDefaults.standard.set(data, forKey: notificationSettingsKey)
                }
            } else {
                notificationSettings = previous
            }
        }
    }
    
    func savePrivacySettings() {
        let attempted = privacySettings
        let previous = persistedPrivacySettings()
        let previousShare = AuthenticationService.shared.currentUser?.shareLocation
        let previousShowInSearch = AuthenticationService.shared.currentUser?.showInFriendSearch

        // Optimistic in-memory profile so UI stays consistent until sync finishes.
        if var user = AuthenticationService.shared.currentUser {
            user.shareLocation = privacySettings.shareLocation
            user.showInFriendSearch = privacySettings.showInFriendSearch
            AuthenticationService.shared.currentUser = user
        }
        
        Task { @MainActor in
            let ok = await syncPrivacySettingsToAPI()
            if ok {
                if privacySettings.shareLocation {
                    // POST /location also sends shareLocation:true if privacy PATCH lagged.
                    let locOk = await LocationSharingService.shared.syncLastKnownToServerIfSharing()
                    let newlyEnabled = attempted.shareLocation && !previous.shareLocation
                    if !locOk && newlyEnabled {
                        // Keep share ON (already patched). Never roll local prefs back
                        // while the server still has sharing enabled (fake "off").
                        if let data = try? JSONEncoder().encode(attempted) {
                            UserDefaults.standard.set(data, forKey: privacySettingsKey)
                        }
                        settingsSyncError = LocalizationService.shared.localizedString(
                            "locationUploadFailed",
                            table: "settings"
                        )
                        return
                    }
                } else {
                    LocationSharingService.shared.stopUpdates()
                }
                if let data = try? JSONEncoder().encode(attempted) {
                    UserDefaults.standard.set(data, forKey: privacySettingsKey)
                }
            } else {
                // Do not leave toggles/UserDefaults looking like a successful cloud save.
                privacySettings = previous
                if var user = AuthenticationService.shared.currentUser {
                    user.shareLocation = previousShare
                    user.showInFriendSearch = previousShowInSearch
                    AuthenticationService.shared.currentUser = user
                }
            }
        }
    }

    private func persistedNotificationSettings() -> NotificationSettings {
        if let data = UserDefaults.standard.data(forKey: notificationSettingsKey),
           let settings = try? JSONDecoder().decode(NotificationSettings.self, from: data) {
            return settings
        }
        return NotificationSettings()
    }

    private func persistedPrivacySettings() -> PrivacySettings {
        if let data = UserDefaults.standard.data(forKey: privacySettingsKey),
           let settings = try? JSONDecoder().decode(PrivacySettings.self, from: data) {
            return settings
        }
        return PrivacySettings()
    }

    /// Merge privacy flags from authenticated user profile (server source of truth).
    func applyPrivacyFromServerUser(_ user: User) {
        var changed = false
        if let share = user.shareLocation, privacySettings.shareLocation != share {
            privacySettings.shareLocation = share
            changed = true
        }
        if let show = user.showInFriendSearch, privacySettings.showInFriendSearch != show {
            privacySettings.showInFriendSearch = show
            changed = true
        }
        if let rev = user.privacySettingsRev, privacySettings.privacySettingsRev != rev {
            privacySettings.privacySettingsRev = rev
            changed = true
        }
        if let ns = user.diverProfile?.notificationSettings {
            if let v = ns.pushNotifications, notificationSettings.pushNotifications != v {
                notificationSettings.pushNotifications = v
                changed = true
            }
            if let v = ns.bookingReminders, notificationSettings.bookingReminders != v {
                notificationSettings.bookingReminders = v
                changed = true
            }
            if let v = ns.friendActivity, notificationSettings.friendActivity != v {
                notificationSettings.friendActivity = v
                changed = true
            }
            if let v = ns.newMessages, notificationSettings.newMessages != v {
                notificationSettings.newMessages = v
                changed = true
            }
        }
        if let rev = user.diverProfile?.notificationSettingsRev,
           notificationSettings.notificationSettingsRev != rev {
            notificationSettings.notificationSettingsRev = rev
            changed = true
        }
        guard changed else { return }
        if let data = try? JSONEncoder().encode(privacySettings) {
            UserDefaults.standard.set(data, forKey: privacySettingsKey)
        }
        if let data = try? JSONEncoder().encode(notificationSettings) {
            UserDefaults.standard.set(data, forKey: notificationSettingsKey)
        }
    }

    func syncPrivacyToServer() async {
        _ = await syncPrivacySettingsToAPI()
    }
    
    @discardableResult
    private func syncNotificationSettingsToAPI() async -> Bool {
        do {
            struct SettingsRequest: Codable {
                let pushNotifications: Bool
                let bookingReminders: Bool
                let friendActivity: Bool
                let newMessages: Bool
                let expectedNotificationSettingsRev: Int
            }
            struct SettingsResponse: Codable {
                let ok: Bool?
                let notificationSettingsRev: Int?
            }
            
            let request = SettingsRequest(
                pushNotifications: notificationSettings.pushNotifications,
                bookingReminders: notificationSettings.bookingReminders,
                friendActivity: notificationSettings.friendActivity,
                newMessages: notificationSettings.newMessages,
                expectedNotificationSettingsRev: notificationSettings.notificationSettingsRev
            )
            
            let res: SettingsResponse = try await NetworkService.shared.request(
                endpoint: "/api/users/me/settings/notifications",
                method: .patch,
                body: request
            )
            if let rev = res.notificationSettingsRev {
                notificationSettings.notificationSettingsRev = rev
                if let data = try? JSONEncoder().encode(notificationSettings) {
                    UserDefaults.standard.set(data, forKey: notificationSettingsKey)
                }
            }
            settingsSyncError = nil
            return true
        } catch {
            if NetworkError.isConflict(error) {
                await rebasePrefsFromServer()
            }
            settingsSyncError = NetworkError.userFacingMessage(error)
            return false
        }
    }
    
    @discardableResult
    private func syncPrivacySettingsToAPI() async -> Bool {
        do {
            struct PrivacyRequest: Codable {
                let shareLocation: Bool
                let publicProfile: Bool
                let showInFriendSearch: Bool
                let shareLogbook: Bool
                let expectedPrivacySettingsRev: Int
            }
            struct PrivacyResponse: Codable {
                let ok: Bool?
                let privacySettingsRev: Int?
            }
            
            let request = PrivacyRequest(
                shareLocation: privacySettings.shareLocation,
                publicProfile: privacySettings.publicProfile,
                showInFriendSearch: privacySettings.showInFriendSearch,
                shareLogbook: privacySettings.shareLogbook,
                expectedPrivacySettingsRev: privacySettings.privacySettingsRev
            )
            
            let res: PrivacyResponse = try await NetworkService.shared.request(
                endpoint: "/api/users/me/settings/privacy",
                method: .patch,
                body: request
            )
            if let rev = res.privacySettingsRev {
                privacySettings.privacySettingsRev = rev
                if var user = AuthenticationService.shared.currentUser {
                    user.privacySettingsRev = rev
                    AuthenticationService.shared.currentUser = user
                }
                if let data = try? JSONEncoder().encode(privacySettings) {
                    UserDefaults.standard.set(data, forKey: privacySettingsKey)
                }
            }
            settingsSyncError = nil
            return true
        } catch {
            if NetworkError.isConflict(error) {
                await rebasePrefsFromServer()
            }
            settingsSyncError = NetworkError.userFacingMessage(error)
            return false
        }
    }

    /// Persist `diverProfile.privacy` show* flags (PATCH /auth/me strips nested `privacy`).
    @discardableResult
    func syncProfilePrivacyFlags(_ privacy: DiverPrivacyPayload) async -> Bool {
        do {
            struct ProfilePrivacyRequest: Codable {
                let profilePrivacy: DiverPrivacyPayload
                let expectedPrivacySettingsRev: Int
            }
            struct PrivacyResponse: Codable {
                let ok: Bool?
                let privacySettingsRev: Int?
            }
            let request = ProfilePrivacyRequest(
                profilePrivacy: privacy,
                expectedPrivacySettingsRev: privacySettings.privacySettingsRev
            )
            let res: PrivacyResponse = try await NetworkService.shared.request(
                endpoint: "/api/users/me/settings/privacy",
                method: .patch,
                body: request
            )
            if let rev = res.privacySettingsRev {
                privacySettings.privacySettingsRev = rev
                if var user = AuthenticationService.shared.currentUser {
                    user.privacySettingsRev = rev
                    AuthenticationService.shared.currentUser = user
                }
                if let data = try? JSONEncoder().encode(privacySettings) {
                    UserDefaults.standard.set(data, forKey: privacySettingsKey)
                }
            }
            settingsSyncError = nil
            return true
        } catch {
            if NetworkError.isConflict(error) {
                await rebasePrefsFromServer()
            }
            settingsSyncError = NetworkError.userFacingMessage(error)
            return false
        }
    }

    private func rebasePrefsFromServer() async {
        _ = await AuthenticationService.shared.refreshSessionUserFromServer()
        if let user = AuthenticationService.shared.currentUser {
            await MainActor.run {
                applyPrivacyFromServerUser(user)
            }
        }
    }
    
    func saveMeasurementUnits(_ units: MeasurementUnits) {
        measurementUnits = units
        if let data = try? JSONEncoder().encode(units) {
            UserDefaults.standard.set(data, forKey: measurementUnitsKey)
        }
        
        // Recalculate all dive logs
        Task {
            await recalculateDiveLogs()
        }
    }
    
    private func recalculateDiveLogs() async {
        // This will be called when units change
        // The actual recalculation happens in the views when displaying
        // But we can trigger a reload notification
        NotificationCenter.default.post(name: .measurementUnitsChanged, object: nil)
    }
}

extension Notification.Name {
    static let measurementUnitsChanged = Notification.Name("measurementUnitsChanged")
    /// Switch main tab to Explore (posted from Feed recommendations, etc.).
    static let diveHubNavigateToExploreDiveSitesMap = Notification.Name("diveHubNavigateToExploreDiveSitesMap")
    /// Apply map mode + dive sites after Explore tab is visible (posted from DiverTabView).
    static let diveHubExploreApplyDiveSitesMap = Notification.Name("diveHubExploreApplyDiveSitesMap")
    /// Switch main tab to Social (Feed friend recommendation).
    static let diveHubNavigateToSocial = Notification.Name("diveHubNavigateToSocial")
    /// Generic in-app deep link (`divehub://…`) from notifications / share.
    static let diveHubOpenURL = Notification.Name("diveHubOpenURL")
    /// `divehub://social?groupTripId=` — open Trips hub Group Trips segment.
    static let diveHubOpenGroupTrip = Notification.Name("diveHubOpenGroupTrip")
    /// Access/refresh tokens are invalid — `AuthenticationService` should sign out.
    static let diveHubSessionExpired = Notification.Name("diveHubSessionExpired")
}

struct NotificationSettings: Codable {
    var pushNotifications: Bool = true
    var bookingReminders: Bool = true
    var friendActivity: Bool = true
    var newMessages: Bool = true
    var notificationSettingsRev: Int = 0
}

struct PrivacySettings: Codable {
    var shareLocation: Bool = false
    var publicProfile: Bool = false
    var showInFriendSearch: Bool = true
    var shareLogbook: Bool = false // Allow others to see dives at dive sites
    var privacySettingsRev: Int = 0
}
