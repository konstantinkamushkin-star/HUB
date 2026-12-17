//
//  SocialTrackingMapView.swift
//  DiveHub
//
//  OpenStreetMap basemap (same as Explore) with circular profile-photo pins.
//

import SwiftUI
import MapKit
import CoreLocation

enum SocialMapPinKind {
    case friend
    case discover
}

struct SocialMapPin: Identifiable, Equatable {
    let id: String
    let userId: String
    let coordinate: CLLocationCoordinate2D
    let displayName: String
    let avatarUrl: String?
    let kind: SocialMapPinKind
    let distanceKm: Double?
    let updatedAt: Date?

    static func == (lhs: SocialMapPin, rhs: SocialMapPin) -> Bool {
        lhs.id == rhs.id
            && lhs.coordinate.latitude == rhs.coordinate.latitude
            && lhs.coordinate.longitude == rhs.coordinate.longitude
            && lhs.updatedAt == rhs.updatedAt
    }
}

struct SocialTrackingMapView: UIViewRepresentable {
    @Binding var region: MapRegion
    /// Bump to apply `region` to the map (locate / zoom buttons / one-shot recenter).
    var cameraRevision: Int = 0
    let pins: [SocialMapPin]
    var showsUserLocation: Bool = true
    /// Fit all pins once when they first arrive. Never re-fits after user moves the map.
    var autoFitToPins: Bool = true
    var onPinSelected: ((SocialMapPin) -> Void)?
    var onRegionSettled: ((MapRegion) -> Void)?

    func makeUIView(context: Context) -> MKMapView {
        let mapView = MKMapView(frame: .zero)
        mapView.delegate = context.coordinator
        mapView.showsUserLocation = showsUserLocation
        mapView.userTrackingMode = .none
        mapView.mapType = .standard
        mapView.isZoomEnabled = true
        mapView.isScrollEnabled = true
        mapView.isRotateEnabled = true
        mapView.isPitchEnabled = true
        context.coordinator.syncRasterBasemap(mapView: mapView)
        context.coordinator.applyCamera(
            to: mapView,
            region: MKCoordinateRegion(center: region.center, span: region.span),
            animated: false
        )
        context.coordinator.lastCameraRevision = cameraRevision
        return mapView
    }

    func updateUIView(_ mapView: MKMapView, context: Context) {
        context.coordinator.parent = self
        context.coordinator.syncRasterBasemap(mapView: mapView)
        mapView.showsUserLocation = showsUserLocation

        // Only move camera when parent explicitly bumps cameraRevision (not on every SwiftUI pass).
        if cameraRevision != context.coordinator.lastCameraRevision {
            context.coordinator.lastCameraRevision = cameraRevision
            context.coordinator.applyCamera(
                to: mapView,
                region: MKCoordinateRegion(center: region.center, span: region.span),
                animated: true
            )
        }

        context.coordinator.syncAnnotations(on: mapView, pins: pins)
    }

    func makeCoordinator() -> Coordinator {
        Coordinator(self)
    }

    final class Coordinator: NSObject, MKMapViewDelegate {
        var parent: SocialTrackingMapView
        var lastCameraRevision: Int = -1
        private var appliedDarkBasemap: Bool?
        private var pendingRegionUpdate: MapRegion?
        private var updateTimer: Timer?
        private var lastPinSignature: String = ""
        private var didAutoFit = false
        private var userMovedCamera = false
        private var settleFromUserGesture = false
        private var suppressRegionCallbacksUntil: Date?
        private var imageCache: [String: UIImage] = [:]

        init(_ parent: SocialTrackingMapView) {
            self.parent = parent
        }

        deinit {
            updateTimer?.invalidate()
        }

        func applyCamera(to mapView: MKMapView, region: MKCoordinateRegion, animated: Bool) {
            suppressRegionCallbacksUntil = Date().addingTimeInterval(animated ? 0.55 : 0.15)
            settleFromUserGesture = false
            mapView.setRegion(region, animated: animated)
        }

        func syncAnnotations(on mapView: MKMapView, pins: [SocialMapPin]) {
            let signature = pins.map { "\($0.id):\($0.coordinate.latitude):\($0.coordinate.longitude)" }
                .joined(separator: "|")
            guard signature != lastPinSignature else { return }
            lastPinSignature = signature
            mapView.removeAnnotations(mapView.annotations.filter { !($0 is MKUserLocation) })
            for pin in pins {
                mapView.addAnnotation(SocialMapPinMK(pin: pin))
            }
            // One-shot fit only: never after the user has panned/zoomed, never on empty→reload.
            guard parent.autoFitToPins, !didAutoFit, !userMovedCamera, !pins.isEmpty else { return }
            didAutoFit = true
            fitMap(mapView, pins: pins)
        }

        private func fitMap(_ mapView: MKMapView, pins: [SocialMapPin]) {
            var coords = pins.map(\.coordinate)
            if let user = mapView.userLocation.location?.coordinate {
                coords.append(user)
            }
            guard !coords.isEmpty else { return }
            let mkRegion: MKCoordinateRegion
            if coords.count == 1 {
                mkRegion = MKCoordinateRegion(
                    center: coords[0],
                    span: MKCoordinateSpan(latitudeDelta: 0.08, longitudeDelta: 0.08)
                )
            } else {
                var minLat = coords[0].latitude
                var maxLat = coords[0].latitude
                var minLng = coords[0].longitude
                var maxLng = coords[0].longitude
                for c in coords {
                    minLat = min(minLat, c.latitude)
                    maxLat = max(maxLat, c.latitude)
                    minLng = min(minLng, c.longitude)
                    maxLng = max(maxLng, c.longitude)
                }
                mkRegion = MKCoordinateRegion(
                    center: CLLocationCoordinate2D(
                        latitude: (minLat + maxLat) / 2,
                        longitude: (minLng + maxLng) / 2
                    ),
                    span: MKCoordinateSpan(
                        latitudeDelta: max(0.04, (maxLat - minLat) * 1.6 + 0.02),
                        longitudeDelta: max(0.04, (maxLng - minLng) * 1.6 + 0.02)
                    )
                )
            }
            applyCamera(to: mapView, region: mkRegion, animated: true)
            parent.region = MapRegion(center: mkRegion.center, span: mkRegion.span)
        }

        private var isSuppressingRegionCallbacks: Bool {
            if let until = suppressRegionCallbacksUntil, until > Date() {
                return true
            }
            return false
        }

        private func isUserGesture(on mapView: MKMapView) -> Bool {
            func active(_ recognizers: [UIGestureRecognizer]?) -> Bool {
                recognizers?.contains {
                    $0.state == .began || $0.state == .changed || $0.state == .ended
                } ?? false
            }
            if active(mapView.gestureRecognizers) { return true }
            for sub in mapView.subviews {
                if active(sub.gestureRecognizers) { return true }
            }
            return false
        }

        func syncRasterBasemap(mapView: MKMapView) {
            let dark = mapView.traitCollection.userInterfaceStyle == .dark
            if appliedDarkBasemap == dark { return }
            appliedDarkBasemap = dark
            let existing = mapView.overlays.compactMap { $0 as? MKTileOverlay }
            mapView.removeOverlays(existing)
            let overlay = DiveHubRasterTileOverlay(dark: dark)
            overlay.canReplaceMapContent = true
            mapView.addOverlay(overlay, level: .aboveLabels)
        }

        func mapView(_ mapView: MKMapView, rendererFor overlay: MKOverlay) -> MKOverlayRenderer {
            if let tileOverlay = overlay as? MKTileOverlay {
                return MKTileOverlayRenderer(tileOverlay: tileOverlay)
            }
            return MKOverlayRenderer(overlay: overlay)
        }

        func mapView(_ mapView: MKMapView, viewFor annotation: MKAnnotation) -> MKAnnotationView? {
            if annotation is MKUserLocation { return nil }
            guard let pinAnnotation = annotation as? SocialMapPinMK else { return nil }
            let id = SocialAvatarMapAnnotationView.reuseIdentifier
            let view = mapView.dequeueReusableAnnotationView(withIdentifier: id)
                as? SocialAvatarMapAnnotationView
                ?? SocialAvatarMapAnnotationView(annotation: annotation, reuseIdentifier: id)
            view.annotation = annotation
            view.configure(pin: pinAnnotation.pin, cache: imageCache) { [weak self] url, image in
                self?.imageCache[url] = image
            }
            return view
        }

        func mapView(_ mapView: MKMapView, didSelect view: MKAnnotationView) {
            guard let pinAnnotation = view.annotation as? SocialMapPinMK else { return }
            parent.onPinSelected?(pinAnnotation.pin)
            mapView.deselectAnnotation(view.annotation, animated: false)
        }

        func mapView(_ mapView: MKMapView, regionWillChangeAnimated animated: Bool) {
            if isSuppressingRegionCallbacks { return }
            if isUserGesture(on: mapView) {
                userMovedCamera = true
                didAutoFit = true
                settleFromUserGesture = true
            }
        }

        func mapView(_ mapView: MKMapView, regionDidChangeAnimated animated: Bool) {
            if isSuppressingRegionCallbacks { return }
            guard settleFromUserGesture else { return }

            pendingRegionUpdate = MapRegion(center: mapView.region.center, span: mapView.region.span)
            updateTimer?.invalidate()
            let timer = Timer(timeInterval: 0.4, repeats: false) { [weak self] _ in
                guard let self, let update = self.pendingRegionUpdate else { return }
                self.settleFromUserGesture = false
                self.parent.region = update
                self.parent.onRegionSettled?(update)
                self.pendingRegionUpdate = nil
            }
            RunLoop.main.add(timer, forMode: .common)
            updateTimer = timer
        }
    }
}

private final class SocialMapPinMK: NSObject, MKAnnotation {
    let pin: SocialMapPin
    var coordinate: CLLocationCoordinate2D { pin.coordinate }
    var title: String? { pin.displayName }

    init(pin: SocialMapPin) {
        self.pin = pin
    }
}

private final class SocialAvatarMapAnnotationView: MKAnnotationView {
    static let reuseIdentifier = "SocialAvatarPin"
    private let photoView = UIImageView()
    private let initialsLabel = UILabel()
    private var loadToken = UUID()

    override init(annotation: MKAnnotation?, reuseIdentifier: String?) {
        super.init(annotation: annotation, reuseIdentifier: reuseIdentifier)
        frame = CGRect(x: 0, y: 0, width: 48, height: 48)
        centerOffset = CGPoint(x: 0, y: -24)
        canShowCallout = false
        setup()
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    private func setup() {
        layer.shadowColor = UIColor.black.cgColor
        layer.shadowOpacity = 0.25
        layer.shadowRadius = 4
        layer.shadowOffset = CGSize(width: 0, height: 2)

        photoView.frame = bounds
        photoView.layer.cornerRadius = 22
        photoView.clipsToBounds = true
        photoView.contentMode = .scaleAspectFill
        addSubview(photoView)

        initialsLabel.frame = bounds
        initialsLabel.textAlignment = .center
        initialsLabel.font = .systemFont(ofSize: 17, weight: .semibold)
        initialsLabel.textColor = .white
        initialsLabel.layer.cornerRadius = 22
        initialsLabel.clipsToBounds = true
        addSubview(initialsLabel)
    }

    func configure(
        pin: SocialMapPin,
        cache: [String: UIImage],
        onLoaded: @escaping (String, UIImage) -> Void
    ) {
        let border: UIColor = pin.kind == .friend
            ? UIColor.systemBlue
            : UIColor.systemOrange
        layer.borderWidth = 3
        layer.borderColor = border.cgColor
        layer.cornerRadius = 24

        initialsLabel.isHidden = true
        photoView.isHidden = false
        photoView.contentMode = .scaleAspectFill

        if let preset = ProfileAvatarPresets.uiImage(forAvatarURL: pin.avatarUrl) {
            photoView.image = preset
            photoView.backgroundColor = .clear
            return
        }

        applyLogoFallback()

        guard let path = pin.avatarUrl,
              let urlString = NetworkService.shared.fullImageURL(from: path),
              let url = URL(string: urlString)
        else { return }

        if let cached = cache[urlString] {
            photoView.image = cached
            photoView.backgroundColor = .clear
            photoView.contentMode = .scaleAspectFill
            return
        }

        let token = UUID()
        loadToken = token
        URLSession.shared.dataTask(with: url) { [weak self] data, _, _ in
            guard let self, self.loadToken == token,
                  let data, let image = UIImage(data: data)
            else { return }
            DispatchQueue.main.async {
                guard self.loadToken == token else { return }
                self.photoView.image = image
                self.photoView.backgroundColor = .clear
                self.photoView.contentMode = .scaleAspectFill
                self.photoView.isHidden = false
                self.initialsLabel.isHidden = true
                onLoaded(urlString, image)
            }
        }.resume()
    }

    private func applyLogoFallback() {
        photoView.image = UIImage(named: "BrandLogoMask")
        photoView.contentMode = .scaleAspectFit
        photoView.backgroundColor = UIColor.secondarySystemFill
        photoView.isHidden = false
        initialsLabel.isHidden = true
    }
}
