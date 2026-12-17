//
//  LocationSharingService.swift
//  DiveHub
//

import Foundation
import CoreLocation
import Combine

@MainActor
final class LocationSharingService: NSObject, ObservableObject {
    static let shared = LocationSharingService()

    @Published private(set) var lastFix: CLLocation?
    /// Set after repeated background upload failures while sharing stays ON.
    @Published var uploadErrorMessage: String?
    private let manager = CLLocationManager()
    private var isUpdating = false
    private var lastUploadAt: Date?
    private var lastUploadedCoordinate: CLLocationCoordinate2D?
    private var consecutiveUploadFailures = 0
    private var lastFailureSurfaceAt: Date?
    private static let persistedFixKey = "locationSharingLastFix"
    /// Skip duplicate POSTs when the fix has not moved / aged.
    private static let minUploadInterval: TimeInterval = 15
    private static let minUploadDistanceMeters: CLLocationDistance = 40
    /// Treat cached fixes older than this as stale for map / discover.
    private static let freshFixMaxAge: TimeInterval = 90
    private static let failuresBeforeSurface = 3
    private static let surfaceCooldown: TimeInterval = 120

    private struct PersistedFix: Codable {
        let latitude: Double
        let longitude: Double
        let accuracyMeters: Double?
        let timestamp: Date
    }

    override private init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyHundredMeters
        manager.distanceFilter = 100
        lastFix = loadPersistedFix()
    }

    /// Reuse a fix from Explore/Map so Social does not wait on a second `CLLocationManager`.
    func ingest(_ location: CLLocation) {
        remember(location)
        Task { await upload(location) }
    }

    /// Request GPS for the social map (discover + friends list), even if user does not share location with others.
    func ensureMapLocation() {
        switch manager.authorizationStatus {
        case .authorizedAlways, .authorizedWhenInUse:
            if !isUpdating {
                manager.startUpdatingLocation()
                isUpdating = true
            }
            manager.requestLocation()
        case .notDetermined:
            manager.requestWhenInUseAuthorization()
        default:
            break
        }
    }

    func refreshIfSharingEnabled() {
        guard SettingsService.shared.privacySettings.shareLocation else { return }
        ensureMapLocation()
    }

    /// Waits briefly for a GPS fix after `ensureMapLocation()` (map / discover flows).
    /// Prefers a fresh fix; an old cached point only returns after the timeout.
    func awaitMapLocationFix(timeout: TimeInterval = 8) async -> CLLocation? {
        ensureMapLocation()
        if let fresh = freshestAvailableFix() { return fresh }

        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            try? await Task.sleep(nanoseconds: 200_000_000)
            if let fresh = freshestAvailableFix() { return fresh }
        }
        // Fall back to whatever we have so the map still centers.
        if let fix = lastFix { return fix }
        if let cached = manager.location {
            remember(cached)
            return cached
        }
        return nil
    }

    /// Push coordinates when sharing is on (toggle, Social discover, map).
    @discardableResult
    func uploadSharedLocationIfEnabled() async -> Bool {
        guard SettingsService.shared.privacySettings.shareLocation else { return true }
        hydrateLastFixIfNeeded()
        ensureMapLocation()
        if let fresh = freshestAvailableFix() {
            return await upload(fresh)
        }
        if let fix = lastFix {
            return await upload(fix)
        }
        // No fix yet — sharing stays on; GPS will publish when available.
        return true
    }

    /// After login / foreground / privacy toggle: start GPS and publish a point.
    /// - Returns `false` only when an upload was attempted and failed (caller may roll back toggle).
    /// - Returns `true` when sharing is off, unauthenticated, no fix yet, or upload succeeded.
    @discardableResult
    func syncLastKnownToServerIfSharing() async -> Bool {
        guard SettingsService.shared.privacySettings.shareLocation,
              AuthenticationService.shared.isAuthenticated else { return true }
        hydrateLastFixIfNeeded()
        // Always start updates so the DB does not stay stuck on a days-old persisted fix.
        ensureMapLocation()
        if let fresh = freshestAvailableFix() {
            return await upload(fresh)
        }
        if let fix = lastFix {
            return await upload(fix)
        }
        return true
    }

    func stopUpdates() {
        if isUpdating {
            manager.stopUpdatingLocation()
            isUpdating = false
        }
    }

    private func freshestAvailableFix() -> CLLocation? {
        let candidates = [lastFix, manager.location].compactMap { $0 }
        let fresh = candidates
            .filter { $0.timestamp.timeIntervalSinceNow > -Self.freshFixMaxAge }
            .sorted { $0.timestamp > $1.timestamp }
        if let best = fresh.first {
            if lastFix == nil || best.timestamp > (lastFix?.timestamp ?? .distantPast) {
                remember(best)
            }
            return best
        }
        return nil
    }

    private func hydrateLastFixIfNeeded() {
        if lastFix == nil, let loaded = loadPersistedFix() {
            lastFix = loaded
        }
    }

    private func remember(_ location: CLLocation) {
        lastFix = location
        persist(location)
    }

    private func persist(_ location: CLLocation) {
        let payload = PersistedFix(
            latitude: location.coordinate.latitude,
            longitude: location.coordinate.longitude,
            accuracyMeters: location.horizontalAccuracy >= 0 ? location.horizontalAccuracy : nil,
            timestamp: location.timestamp
        )
        if let data = try? JSONEncoder().encode(payload) {
            UserDefaults.standard.set(data, forKey: Self.persistedFixKey)
        }
    }

    private func loadPersistedFix() -> CLLocation? {
        guard let data = UserDefaults.standard.data(forKey: Self.persistedFixKey),
              let payload = try? JSONDecoder().decode(PersistedFix.self, from: data) else {
            return nil
        }
        return CLLocation(
            coordinate: CLLocationCoordinate2D(
                latitude: payload.latitude,
                longitude: payload.longitude
            ),
            altitude: 0,
            horizontalAccuracy: payload.accuracyMeters ?? -1,
            verticalAccuracy: -1,
            timestamp: payload.timestamp
        )
    }

    private func shouldSkipUpload(for location: CLLocation) -> Bool {
        guard let lastUploadAt,
              let lastCoord = lastUploadedCoordinate,
              Date().timeIntervalSince(lastUploadAt) < Self.minUploadInterval else {
            return false
        }
        let previous = CLLocation(latitude: lastCoord.latitude, longitude: lastCoord.longitude)
        return location.distance(from: previous) < Self.minUploadDistanceMeters
    }

    @discardableResult
    private func upload(_ location: CLLocation) async -> Bool {
        guard SettingsService.shared.privacySettings.shareLocation else { return true }
        guard AuthenticationService.shared.isAuthenticated,
              NetworkService.shared.getAuthToken() != nil else { return true }
        guard !shouldSkipUpload(for: location) else { return true }

        let source: String
        if location.timestamp.timeIntervalSinceNow > -120 {
            source = "live"
        } else {
            source = "last_known"
        }
        do {
            try await NetworkService.shared.reportUserLocation(
                latitude: location.coordinate.latitude,
                longitude: location.coordinate.longitude,
                accuracyMeters: location.horizontalAccuracy >= 0
                    ? location.horizontalAccuracy
                    : nil,
                source: source,
                shareLocation: true
            )
            lastUploadAt = Date()
            lastUploadedCoordinate = location.coordinate
            consecutiveUploadFailures = 0
            return true
        } catch {
            #if DEBUG
            print("⚠️ [LocationSharing] upload failed: \(error)")
            #endif
            consecutiveUploadFailures += 1
            if consecutiveUploadFailures >= Self.failuresBeforeSurface {
                let now = Date()
                if lastFailureSurfaceAt.map({ now.timeIntervalSince($0) >= Self.surfaceCooldown }) ?? true {
                    lastFailureSurfaceAt = now
                    consecutiveUploadFailures = 0
                    let detail = NetworkError.userFacingMessage(error)
                    uploadErrorMessage = LocalizationService.shared.localizedString(
                        "locationUploadStillOnFailed",
                        table: "settings"
                    ) + (detail.isEmpty ? "" : " (\(detail))")
                }
            }
            return false
        }
    }
}

extension LocationSharingService: CLLocationManagerDelegate {
    nonisolated func locationManager(
        _ manager: CLLocationManager,
        didUpdateLocations locations: [CLLocation]
    ) {
        guard let loc = locations.last else { return }
        Task { @MainActor in
            remember(loc)
            await upload(loc)
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        // Ignore transient errors
    }

    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        Task { @MainActor in
            ensureMapLocation()
            refreshIfSharingEnabled()
            await syncLastKnownToServerIfSharing()
        }
    }
}
