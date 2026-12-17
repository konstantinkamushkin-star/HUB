//
//  CoordinatePickerMapView.swift
//  DiveHub
//
//  Tap-to-pick coordinate map for forms (iOS 16 MKMapView, iOS 17+ SwiftUI Map).
//

import SwiftUI
import MapKit
import CoreLocation

struct CoordinatePickerMapView: View {
    @Binding var region: MKCoordinateRegion
    @Binding var pickedCoordinate: CLLocationCoordinate2D?
    var height: CGFloat = 220
    var onPick: ((CLLocationCoordinate2D) -> Void)?

    var body: some View {
        Group {
            if #available(iOS 17.0, *) {
                CoordinatePickerMapModernView(
                    region: $region,
                    pickedCoordinate: $pickedCoordinate,
                    height: height,
                    onPick: onPick
                )
            } else {
                CoordinatePickerMapLegacyView(
                    region: $region,
                    pickedCoordinate: $pickedCoordinate,
                    height: height,
                    onPick: onPick
                )
            }
        }
        .frame(height: height)
        .clipShape(RoundedRectangle(cornerRadius: 10))
    }
}

// MARK: - iOS 17+

@available(iOS 17.0, *)
private struct CoordinatePickerMapModernView: View {
    @Binding var region: MKCoordinateRegion
    @Binding var pickedCoordinate: CLLocationCoordinate2D?
    var height: CGFloat
    var onPick: ((CLLocationCoordinate2D) -> Void)?

    @State private var cameraPosition: MapCameraPosition = .automatic

    private var regionSyncKey: String {
        let c = region.center
        let s = region.span
        return "\(c.latitude),\(c.longitude),\(s.latitudeDelta),\(s.longitudeDelta)"
    }

    var body: some View {
        MapReader { proxy in
            Map(position: $cameraPosition) {
                if let coord = pickedCoordinate {
                    Annotation("", coordinate: coord) {
                        Image(systemName: "mappin.circle.fill")
                            .font(.title)
                            .foregroundStyle(.red)
                            .background(Circle().fill(.white).padding(-4))
                    }
                }
            }
            .mapStyle(.standard(elevation: .realistic))
            .contentShape(Rectangle())
            .onTapGesture { point in
                if let coord = proxy.convert(point, from: .local) {
                    pickedCoordinate = coord
                    onPick?(coord)
                }
            }
        }
        .onAppear {
            cameraPosition = .region(region)
        }
        .onValueChange(of: regionSyncKey) { _ in
            cameraPosition = .region(region)
        }
        .onMapCameraChange(frequency: .onEnd) { context in
            region = context.region
        }
    }
}

// MARK: - iOS 16

private struct CoordinatePickerMapLegacyView: UIViewRepresentable {
    @Binding var region: MKCoordinateRegion
    @Binding var pickedCoordinate: CLLocationCoordinate2D?
    var height: CGFloat
    var onPick: ((CLLocationCoordinate2D) -> Void)?

    func makeUIView(context: Context) -> MKMapView {
        let mapView = MKMapView(frame: .zero)
        mapView.delegate = context.coordinator
        mapView.isRotateEnabled = false
        mapView.isPitchEnabled = false
        mapView.setRegion(region, animated: false)
        context.coordinator.syncPin(on: mapView)
        let tap = UITapGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.handleTap(_:)))
        mapView.addGestureRecognizer(tap)
        return mapView
    }

    func updateUIView(_ mapView: MKMapView, context: Context) {
        context.coordinator.parent = self
        if !context.coordinator.isUserInteracting {
            let current = mapView.region
            if abs(current.center.latitude - region.center.latitude) > 0.000_01
                || abs(current.center.longitude - region.center.longitude) > 0.000_01
                || abs(current.span.latitudeDelta - region.span.latitudeDelta) > 0.000_01 {
                mapView.setRegion(region, animated: true)
            }
        }
        context.coordinator.syncPin(on: mapView)
    }

    func makeCoordinator() -> Coordinator {
        Coordinator(self)
    }

    final class Coordinator: NSObject, MKMapViewDelegate {
        var parent: CoordinatePickerMapLegacyView
        var isUserInteracting = false
        private var pinAnnotation: MKPointAnnotation?

        init(_ parent: CoordinatePickerMapLegacyView) {
            self.parent = parent
        }

        @objc func handleTap(_ gesture: UITapGestureRecognizer) {
            guard let mapView = gesture.view as? MKMapView else { return }
            let point = gesture.location(in: mapView)
            let coord = mapView.convert(point, toCoordinateFrom: mapView)
            parent.pickedCoordinate = coord
            parent.onPick?(coord)
            syncPin(on: mapView)
        }

        func syncPin(on mapView: MKMapView) {
            if let existing = pinAnnotation {
                mapView.removeAnnotation(existing)
                pinAnnotation = nil
            }
            guard let coord = parent.pickedCoordinate else { return }
            let pin = MKPointAnnotation()
            pin.coordinate = coord
            pinAnnotation = pin
            mapView.addAnnotation(pin)
        }

        func mapView(_ mapView: MKMapView, regionWillChangeAnimated animated: Bool) {
            isUserInteracting = true
        }

        func mapView(_ mapView: MKMapView, regionDidChangeAnimated animated: Bool) {
            isUserInteracting = false
            parent.region = mapView.region
        }

        func mapView(_ mapView: MKMapView, viewFor annotation: MKAnnotation) -> MKAnnotationView? {
            guard annotation is MKPointAnnotation else { return nil }
            let id = "PickPin"
            var view = mapView.dequeueReusableAnnotationView(withIdentifier: id) as? MKMarkerAnnotationView
            if view == nil {
                view = MKMarkerAnnotationView(annotation: annotation, reuseIdentifier: id)
            } else {
                view?.annotation = annotation
            }
            view?.markerTintColor = .systemRed
            view?.glyphImage = UIImage(systemName: "mappin")
            return view
        }
    }
}
