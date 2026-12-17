//
//  OpenStreetMapView.swift
//  DiveHub
//
//  OpenStreetMap integration using MapKit with custom tile overlay
//

import SwiftUI
import MapKit
import CoreLocation
import CoreImage

struct OpenStreetMapView: UIViewRepresentable {
    @Binding var region: MapRegion
    @Binding var annotations: [DiveMapAnnotation]
    @Binding var showsUserLocation: Bool
    /// Bump to apply `region` to the map (locate / zoom buttons / one-shot recenter).
    /// Without this, SwiftUI re-renders (e.g. annotation reloads) fight pinch/scroll and snap zoom out.
    var cameraRevision: Int = 0
    var onAnnotationTapped: ((DiveMapAnnotation) -> Void)?
    var onMapTapped: ((CLLocationCoordinate2D) -> Void)?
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
        
        let currentAnnotationIds = Set(mapView.annotations.compactMap { ($0 as? DiveMapAnnotationMK)?.annotation.id })
        let newAnnotationIds = Set(annotations.map { $0.id })
        
        if currentAnnotationIds != newAnnotationIds {
            mapView.removeAnnotations(mapView.annotations.filter { !($0 is MKUserLocation) })
            
            for annotation in annotations {
                let mkAnnotation = DiveMapAnnotationMK(annotation: annotation)
                mapView.addAnnotation(mkAnnotation)
            }
        }
    }
    
    func makeCoordinator() -> Coordinator {
        Coordinator(self)
    }
    
    class Coordinator: NSObject, MKMapViewDelegate {
        var parent: OpenStreetMapView
        var lastCameraRevision: Int = -1
        /// Tracks which basemap is applied (`nil` = not yet).
        private var appliedDarkBasemap: Bool?
        private var pendingRegionUpdate: MapRegion?
        private var updateTimer: Timer?
        private var settleFromUserGesture = false
        private var suppressRegionCallbacksUntil: Date?
        
        init(_ parent: OpenStreetMapView) {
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
        
        func mapView(_ mapView: MKMapView, didSelect view: MKAnnotationView) {
            guard let annotation = view.annotation as? DiveMapAnnotationMK else { return }
            parent.onAnnotationTapped?(annotation.annotation)
        }
        
        func mapView(_ mapView: MKMapView, didDeselect view: MKAnnotationView) {
            // Handle deselection if needed
        }
        
        func mapView(_ mapView: MKMapView, regionWillChangeAnimated animated: Bool) {
            if isSuppressingRegionCallbacks { return }
            if isUserGesture(on: mapView) {
                settleFromUserGesture = true
            }
        }
        
        func mapView(_ mapView: MKMapView, regionDidChangeAnimated animated: Bool) {
            if isSuppressingRegionCallbacks { return }
            guard settleFromUserGesture else { return }

            pendingRegionUpdate = MapRegion(center: mapView.region.center, span: mapView.region.span)
            updateTimer?.invalidate()
            // Debounce so mid-pinch updates don't thrash site loads / SwiftUI.
            let timer = Timer(timeInterval: 0.35, repeats: false) { [weak self] _ in
                guard let self, let update = self.pendingRegionUpdate else { return }
                self.settleFromUserGesture = false
                self.parent.region = update
                self.parent.onRegionSettled?(update)
                self.pendingRegionUpdate = nil
            }
            RunLoop.main.add(timer, forMode: .common)
            updateTimer = timer
        }
        
        func mapView(_ mapView: MKMapView, viewFor annotation: MKAnnotation) -> MKAnnotationView? {
            // Don't customize user location annotation
            if annotation is MKUserLocation {
                return nil
            }
            
            guard let diveAnnotation = annotation as? DiveMapAnnotationMK else {
                return nil
            }

            // Raster brand JPEG does not render inside MKMarkerAnnotationView glyph (often a white square).
            if diveAnnotation.annotation.iconName == "divehub.logo" {
                let id = DiveHubLogoMapPin.reuseIdentifier
                var view = mapView.dequeueReusableAnnotationView(withIdentifier: id)
                if view == nil {
                    view = MKAnnotationView(annotation: annotation, reuseIdentifier: id)
                }
                view?.annotation = annotation
                guard let logoView = view else { return nil }
                if let img = DiveHubLogoMapPin.pinImage() {
                    logoView.image = img
                    logoView.centerOffset = CGPoint(x: 0, y: -img.size.height / 2)
                }
                logoView.canShowCallout = true
                logoView.rightCalloutAccessoryView = UIButton(type: .detailDisclosure)
                return logoView
            }

            let identifier = "DiveAnnotation"
            var annotationView = mapView.dequeueReusableAnnotationView(withIdentifier: identifier)
            
            if annotationView == nil {
                annotationView = MKMarkerAnnotationView(annotation: annotation, reuseIdentifier: identifier)
                annotationView?.canShowCallout = true
            } else {
                annotationView?.annotation = annotation
            }
            
            if let markerView = annotationView as? MKMarkerAnnotationView {
                markerView.markerTintColor = UIColor(diveAnnotation.annotation.color)
                Self.applyGlyph(to: markerView, iconName: diveAnnotation.annotation.iconName)
            }
            
            let button = UIButton(type: .detailDisclosure)
            annotationView?.rightCalloutAccessoryView = button
            
            return annotationView
        }
        
        func mapView(_ mapView: MKMapView, rendererFor overlay: MKOverlay) -> MKOverlayRenderer {
            if let tileOverlay = overlay as? MKTileOverlay {
                return MKTileOverlayRenderer(tileOverlay: tileOverlay)
            }
            return MKOverlayRenderer(overlay: overlay)
        }

        /// Swap raster tiles when light/dark mode changes (OSM vs dark-filtered OSM).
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
        
        func mapView(_ mapView: MKMapView, annotationView view: MKAnnotationView, calloutAccessoryControlTapped control: UIControl) {
            guard let annotation = view.annotation as? DiveMapAnnotationMK else { return }
            parent.onAnnotationTapped?(annotation.annotation)
        }

        private static func applyGlyph(to markerView: MKMarkerAnnotationView, iconName: String) {
            markerView.glyphImage = UIImage(systemName: iconName)?.withRenderingMode(.alwaysTemplate)
            markerView.glyphTintColor = .white
        }
    }
}

/// Light: OpenStreetMap raster. Dark: same OSM tiles with a night-mode color matrix
/// (`invert` + `hue-rotate(180)` so water stays blue). Carto is unused — their
/// public raster tiles now watermark "API KEY REQUIRED".
final class DiveHubRasterTileOverlay: MKTileOverlay {
    private let dark: Bool

    private static let colorSpace = CGColorSpaceCreateDeviceRGB()
    private static let ciContext = CIContext(options: [.workingColorSpace: colorSpace])

    init(dark: Bool) {
        self.dark = dark
        super.init(urlTemplate: "https://tile.openstreetmap.org/{z}/{x}/{y}.png")
        minimumZ = 0
        maximumZ = 19
        canReplaceMapContent = true
    }

    override func url(forTilePath path: MKTileOverlayPath) -> URL {
        let subdomain = ["a", "b", "c"][Int(path.x + path.y) % 3]
        return URL(string: String(
            format: "https://%@.tile.openstreetmap.org/%d/%d/%d.png",
            subdomain, path.z, path.x, path.y
        ))!
    }

    override func loadTile(at path: MKTileOverlayPath, result: @escaping (Data?, Error?) -> Void) {
        let applyDark = dark
        super.loadTile(at: path) { data, error in
            if applyDark, let data, error == nil, let darkened = Self.darkenedPNG(from: data) {
                result(darkened, nil)
            } else {
                result(data, error)
            }
        }
    }

    /// Combined sRGB matrix matching Android `DiveHubMapTileSources` (CSS
    /// `invert(1) hue-rotate(180deg) brightness(95%) contrast(90%)`).
    private static func darkenedPNG(from data: Data) -> Data? {
        guard let input = CIImage(data: data) else { return nil }
        let filter = CIFilter(name: "CIColorMatrix")
        filter?.setValue(input, forKey: kCIInputImageKey)
        filter?.setValue(CIVector(x: 0.490770, y: -1.222650, z: -0.123120, w: 0), forKey: "inputRVector")
        filter?.setValue(CIVector(x: -0.364230, y: -0.367650, z: -0.123120, w: 0), forKey: "inputGVector")
        filter?.setValue(CIVector(x: -0.364230, y: -1.222650, z: 0.731880, w: 0), forKey: "inputBVector")
        filter?.setValue(CIVector(x: 0, y: 0, z: 0, w: 1), forKey: "inputAVector")
        filter?.setValue(CIVector(x: 0.905196, y: 0.905196, z: 0.905196, w: 0), forKey: "inputBiasVector")
        guard let output = filter?.outputImage,
              let png = ciContext.pngRepresentation(
                of: output.cropped(to: input.extent),
                format: .RGBA8,
                colorSpace: colorSpace
              )
        else { return nil }
        return png
    }
}

// DiveMapAnnotationMK is now defined in Models/DiveMapAnnotationMK.swift
