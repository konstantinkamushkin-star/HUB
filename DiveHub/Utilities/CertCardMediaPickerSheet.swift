//
//  CertCardMediaPickerSheet.swift
//  DiveHub
//

import Combine
import Photos
import SwiftUI
import UIKit

/// Gallery grid + camera in one sheet.
struct CertCardMediaPickerSheet: View {
    @Environment(\.dismiss) private var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var recents = RecentPhotoLibraryModel()

    let onImagePicked: (UIImage) -> Void

    @State private var showCamera = false

    private let columnCount = 3
    private let spacing: CGFloat = 2

    private var gridColumns: [GridItem] {
        Array(repeating: GridItem(.flexible(), spacing: spacing), count: columnCount)
    }

    var body: some View {
        NavigationStack {
            Group {
                switch recents.authorization {
                case .authorized, .limited:
                    recentsGrid
                case .denied, .restricted:
                    accessDeniedView
                case .notDetermined:
                    ProgressView()
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                @unknown default:
                    accessDeniedView
                }
            }
            .background(Color(uiColor: .systemGroupedBackground))
            .navigationTitle(localizationService.localizedString("recentPhotos", table: "settings"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button {
                        dismiss()
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .symbolRenderingMode(.hierarchical)
                            .font(.title2)
                            .foregroundStyle(.secondary)
                    }
                }
                ToolbarItem(placement: .primaryAction) {
                    Button {
                        showCamera = true
                    } label: {
                        Image(systemName: "camera.fill")
                    }
                    .accessibilityLabel(localizationService.localizedString("takeCertCardPhoto", table: "settings"))
                }
            }
        }
        .onAppear {
            recents.refreshAuthorizationAndAssets()
        }
        .fullScreenCover(isPresented: $showCamera) {
            ImagePicker(source: .camera, selectedImage: Binding(
                get: { nil },
                set: { image in
                    guard let image else { return }
                    showCamera = false
                    onImagePicked(image)
                    dismiss()
                }
            ))
            .ignoresSafeArea()
        }
    }

    private var recentsGrid: some View {
        ScrollView {
            LazyVGrid(columns: gridColumns, spacing: spacing) {
                Button {
                    showCamera = true
                } label: {
                    cameraTileContent
                        .certGridCell()
                }
                .buttonStyle(CertGridCellButtonStyle())

                ForEach(recents.assets) { item in
                    Button {
                        pickAsset(item)
                    } label: {
                        RecentPhotoThumbnail(asset: item.asset)
                            .certGridCell()
                    }
                    .buttonStyle(CertGridCellButtonStyle())
                }
            }
            .padding(spacing)
        }
    }

    private var cameraTileContent: some View {
        ZStack {
            Color(uiColor: .secondarySystemGroupedBackground)
            VStack(spacing: 8) {
                Image(systemName: "camera.fill")
                    .font(.title)
                Text(localizationService.localizedString("certCardCameraCell", table: "settings"))
                    .font(.caption)
                    .fontWeight(.semibold)
            }
            .foregroundStyle(.primary)
        }
    }

    private var accessDeniedView: some View {
        DiveHubContentUnavailableWithActions(
            title: localizationService.localizedString("photoLibraryAccessDeniedTitle", table: "settings"),
            systemImage: "photo.on.rectangle",
            description: Text(localizationService.localizedString("photoLibraryAccessDeniedMessage", table: "settings"))
        ) {
            Button(localizationService.localizedString("takeCertCardPhoto", table: "settings")) {
                showCamera = true
            }
            .buttonStyle(.borderedProminent)

            if let url = URL(string: UIApplication.openSettingsURLString) {
                Button(localizationService.localizedString("openSettings", table: "settings")) {
                    UIApplication.shared.open(url)
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func pickAsset(_ item: RecentPhotoAsset) {
        let options = PHImageRequestOptions()
        options.deliveryMode = .highQualityFormat
        options.isNetworkAccessAllowed = true
        options.version = .current

        PHImageManager.default().requestImageDataAndOrientation(for: item.asset, options: options) { data, _, _, _ in
            let image: UIImage?
            if let data {
                image = CertificateCardImageProcessor.imageFromPhotoData(data)
            } else {
                image = nil
            }
            guard let image else { return }
            DispatchQueue.main.async {
                onImagePicked(image)
                dismiss()
            }
        }
    }
}

// MARK: - Grid cell layout (tap area = visible square)

private struct CertGridCellButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .contentShape(Rectangle())
            .opacity(configuration.isPressed ? 0.88 : 1)
    }
}

private extension View {
    /// Квадратная ячейка; hit-test совпадает с видимой областью.
    func certGridCell() -> some View {
        frame(maxWidth: .infinity)
            .aspectRatio(1, contentMode: .fit)
            .clipped()
            .contentShape(Rectangle())
    }
}

// MARK: - Thumbnail

private struct RecentPhotoThumbnail: View {
    let asset: PHAsset
    @State private var image: UIImage?

    var body: some View {
        GeometryReader { geometry in
            ZStack {
                Color(uiColor: .tertiarySystemFill)
                if let image {
                    Image(uiImage: image)
                        .resizable()
                        .scaledToFill()
                        .frame(width: geometry.size.width, height: geometry.size.height)
                        .clipped()
                }
            }
            .onAppear { loadThumbnail(for: geometry.size) }
            .onValueChange(of: geometry.size) { _ in
                loadThumbnail(for: geometry.size)
            }
        }
    }

    private func loadThumbnail(for size: CGSize) {
        guard size.width > 1, size.height > 1 else { return }
        let scale = UIScreen.main.scale
        let target = CGSize(width: size.width * scale, height: size.height * scale)
        let options = PHImageRequestOptions()
        options.deliveryMode = .opportunistic
        options.resizeMode = .fast
        options.isNetworkAccessAllowed = true

        PHImageManager.default().requestImage(
            for: asset,
            targetSize: target,
            contentMode: .aspectFill,
            options: options
        ) { img, _ in
            if let img {
                image = img
            }
        }
    }
}

// MARK: - Photo library model

@MainActor
final class RecentPhotoLibraryModel: ObservableObject {
    @Published private(set) var authorization: PHAuthorizationStatus = .notDetermined
    @Published private(set) var assets: [RecentPhotoAsset] = []

    func refreshAuthorizationAndAssets() {
        let current = PHPhotoLibrary.authorizationStatus(for: .readWrite)
        authorization = current

        switch current {
        case .authorized, .limited:
            loadRecentAssets()
        case .notDetermined:
            PHPhotoLibrary.requestAuthorization(for: .readWrite) { [weak self] status in
                guard let self else { return }
                Task { @MainActor in
                    self.authorization = status
                    if status == .authorized || status == .limited {
                        self.loadRecentAssets()
                    }
                }
            }
        default:
            assets = []
        }
    }

    private func loadRecentAssets() {
        let options = PHFetchOptions()
        options.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: false)]
        options.fetchLimit = 60

        let result = PHAsset.fetchAssets(with: .image, options: options)
        var items: [RecentPhotoAsset] = []
        items.reserveCapacity(result.count)
        result.enumerateObjects { asset, _, _ in
            items.append(RecentPhotoAsset(id: asset.localIdentifier, asset: asset))
        }
        assets = items
    }
}

struct RecentPhotoAsset: Identifiable {
    let id: String
    let asset: PHAsset
}
