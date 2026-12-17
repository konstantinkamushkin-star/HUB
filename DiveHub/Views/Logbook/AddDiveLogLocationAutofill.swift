//
//  AddDiveLogLocationAutofill.swift
//  DiveHub
//

import CoreLocation
import SwiftUI
import Combine

@MainActor
final class AddDiveLogLocationAutofill: NSObject, ObservableObject, CLLocationManagerDelegate {
    @Published var isResolving = false
    @Published var lastErrorKey: String?

    private let manager = CLLocationManager()
    private var onResolved: ((String) -> Void)?

    override init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyHundredMeters
    }

    func autofillDivePlaceName(using onResolved: @escaping (String) -> Void) {
        self.onResolved = onResolved
        lastErrorKey = nil
        let status = manager.authorizationStatus
        if status == .notDetermined {
            manager.requestWhenInUseAuthorization()
            return
        }
        if status == .denied || status == .restricted {
            lastErrorKey = "diveGpsLocationDenied"
            return
        }
        if status == .authorizedWhenInUse || status == .authorizedAlways {
            requestOneShotLocation()
        }
    }

    private func requestOneShotLocation() {
        isResolving = true
        manager.requestLocation()
    }

    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let status = manager.authorizationStatus
        Task { @MainActor [weak self] in
            guard let self else { return }
            if status == .denied || status == .restricted {
                self.isResolving = false
                self.lastErrorKey = "diveGpsLocationDenied"
                self.onResolved = nil
            } else if (status == .authorizedWhenInUse || status == .authorizedAlways) && self.onResolved != nil {
                self.requestOneShotLocation()
            }
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let loc = locations.last else { return }
        CLGeocoder().reverseGeocodeLocation(loc) { [weak self] marks, _ in
            Task { @MainActor [weak self] in
                guard let self else { return }
                self.isResolving = false
                guard let finish = self.onResolved else { return }
                let name = Self.composePlaceLabel(from: marks?.first) ?? loc.coordinate.pretty
                self.onResolved = nil
                if !name.isEmpty {
                    self.lastErrorKey = nil
                    finish(name)
                } else {
                    self.lastErrorKey = "diveGpsLocationFailed"
                }
            }
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        Task { @MainActor [weak self] in
            guard let self else { return }
            self.isResolving = false
            self.onResolved = nil
            self.lastErrorKey = "diveGpsLocationFailed"
        }
    }

    private static func composePlaceLabel(from p: CLPlacemark?) -> String? {
        guard let p else { return nil }
        if let aoi = p.areasOfInterest?.first, !aoi.isEmpty { return aoi }
        if let o = p.ocean, !o.isEmpty { return o }
        if let w = p.inlandWater, !w.isEmpty { return w }
        if let t = p.thoroughfare, let c = p.locality, !c.isEmpty { return "\(t), \(c)" }
        if let c = p.locality, !c.isEmpty { return c }
        if let sub = p.subLocality, !sub.isEmpty { return sub }
        if let a = p.administrativeArea, !a.isEmpty { return a }
        if let n = p.name, !n.isEmpty { return n }
        return p.country
    }
}

private extension CLLocationCoordinate2D {
    var pretty: String { String(format: "%.4f, %.4f", latitude, longitude) }
}
