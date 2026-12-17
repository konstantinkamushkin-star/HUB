//
//  DiveEditorRecentPreviewView.swift
//  DiveHub
//

import AVKit
import Photos
import SwiftUI
import UIKit

struct DiveEditorRecentPreviewView: View {
    let entry: DiveEditorRecentEntry
    var onDismiss: () -> Void

    @StateObject private var localizationService = LocalizationService.shared
    @State private var savedToPhotos = false
    @State private var showPostSheet = false
    @State private var showDeleteConfirm = false
    @State private var isDeleting = false
    @State private var errorMessage: String?
    @State private var isRetryingCloudSync = false
    @State private var cloudPending: Bool = false

    private var image: UIImage? { DiveEditorRecentStore.shared.loadFullImage(for: entry) }
    private var videoURL: URL? { DiveEditorRecentStore.shared.loadFullVideo(for: entry) }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                ZStack {
                    Color.black.ignoresSafeArea()
                    switch entry.kind {
                    case .image:
                        if let image {
                            DiveEditorZoomableImage(image: image)
                        } else {
                            recentPlaceholder(icon: "photo")
                        }
                    case .video:
                        if let videoURL {
                            VideoPlayer(player: AVPlayer(url: videoURL))
                                .aspectRatio(16 / 9, contentMode: .fit)
                        } else {
                            recentPlaceholder(icon: "video")
                        }
                    }
                }

                VStack(spacing: 10) {
                    if cloudPending {
                        VStack(alignment: .leading, spacing: 8) {
                            Text(localizationService.localizedString("diveEditorCloudSyncPending", table: "imageEditing"))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .frame(maxWidth: .infinity, alignment: .leading)
                            Button {
                                Task { await retryCloudSync() }
                            } label: {
                                HStack {
                                    if isRetryingCloudSync { ProgressView().scaleEffect(0.8) }
                                    Text(localizationService.localizedString("diveEditorCloudSyncRetry", table: "imageEditing"))
                                }
                            }
                            .buttonStyle(.bordered)
                            .disabled(isRetryingCloudSync)
                        }
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Color.orange.opacity(0.12))
                        .cornerRadius(10)
                    }

                    Button {
                        showPostSheet = true
                    } label: {
                        Label(
                            localizationService.localizedString("shareToFeed", table: "logbook"),
                            systemImage: "square.and.arrow.up.on.square"
                        )
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(.divePrimary)
                    .disabled(image == nil && videoURL == nil)

                    Button {
                        switch entry.kind {
                        case .image:
                            if let image {
                                SharePresenter.present(
                                    items: ProcessedMediaShare.items(for: image, localizationService: localizationService)
                                )
                            }
                        case .video:
                            if let videoURL {
                                SharePresenter.present(
                                    items: ProcessedMediaShare.items(for: videoURL, localizationService: localizationService)
                                )
                            }
                        }
                    } label: {
                        Label(
                            localizationService.localizedString("shareProcessed", table: "imageEditing"),
                            systemImage: "square.and.arrow.up"
                        )
                    }
                    .buttonStyle(.bordered)
                    .disabled(image == nil && videoURL == nil)

                    Button {
                        saveToPhotoLibrary()
                    } label: {
                        Label(
                            savedToPhotos
                                ? localizationService.localizedString("diveEditorSavedToPhotos", table: "imageEditing")
                                : (entry.kind == .video
                                   ? localizationService.localizedString("saveVideoToPhotos", table: "imageEditing")
                                   : localizationService.localizedString("saveToPhotos", table: "imageEditing")),
                            systemImage: savedToPhotos ? "checkmark.circle.fill" : "square.and.arrow.down"
                        )
                    }
                    .buttonStyle(.bordered)
                    .disabled(savedToPhotos || (image == nil && videoURL == nil))

                    Button(role: .destructive) {
                        showDeleteConfirm = true
                    } label: {
                        Label(
                            localizationService.localizedString("delete", table: "common"),
                            systemImage: "trash"
                        )
                    }
                    .buttonStyle(.bordered)
                }
                .padding(16)
                .background(Color.diveBackground)
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(.visible, for: .navigationBar)
            .toolbarBackground(Color.black.opacity(0.85), for: .navigationBar)
            .toolbarColorScheme(.dark, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(action: onDismiss) {
                        Image(systemName: "xmark.circle.fill")
                            .font(.title2)
                            .symbolRenderingMode(.hierarchical)
                            .foregroundStyle(.white.opacity(0.85))
                    }
                }
            }
            .sheet(isPresented: $showPostSheet) {
                shareSheet()
            }
            .alert(
                localizationService.localizedString("diveEditorRecentDeleteTitle", table: "imageEditing"),
                isPresented: $showDeleteConfirm
            ) {
                Button(role: .destructive) {
                    Task { await deleteEntryAndDismiss() }
                } label: {
                    Text(localizationService.localizedString("delete", table: "common"))
                }
                .disabled(isDeleting)
                Button(role: .cancel) {
                    showDeleteConfirm = false
                } label: {
                    Text(localizationService.localizedString("cancel", table: "common"))
                }
            } message: {
                Text(localizationService.localizedString("diveEditorRecentDeleteMessage", table: "imageEditing"))
            }
            .alert(localizationService.localizedString("error", table: "common"), isPresented: Binding(
                get: { errorMessage != nil },
                set: { if !$0 { errorMessage = nil } }
            )) {
                Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {}
            } message: {
                Text(errorMessage ?? "")
            }
            .onAppear {
                refreshCloudPending()
            }
        }
    }

    private func refreshCloudPending() {
        let latest = DiveEditorRecentStore.shared.loadEntries().first { $0.id == entry.id } ?? entry
        cloudPending = latest.needsSync || latest.remoteId == nil
    }

    private func retryCloudSync() async {
        isRetryingCloudSync = true
        defer { isRetryingCloudSync = false }
        let latest = DiveEditorRecentStore.shared.loadEntries().first { $0.id == entry.id } ?? entry
        await ProcessingGallerySync.sync(entry: latest)
        refreshCloudPending()
    }

    @ViewBuilder
    private func shareSheet() -> some View {
        switch entry.kind {
        case .image:
            if let image {
                PostProcessedPhotoSheet(image: image) {
                    showPostSheet = false
                    onDismiss()
                }
            } else {
                EmptyView()
            }
        case .video:
            if let videoURL {
                PostProcessedVideoSheet(videoURL: videoURL) {
                    showPostSheet = false
                    onDismiss()
                }
            } else {
                EmptyView()
            }
        }
    }

    private func saveToPhotoLibrary() {
        if entry.kind == .image {
            guard let full = image, let data = full.jpegData(compressionQuality: 0.92) else {
                errorMessage = localizationService.localizedString("errorPhotoProcessing", table: "imageEditing")
                return
            }
            PHPhotoLibrary.requestAuthorization(for: .addOnly) { status in
                DispatchQueue.main.async {
                    guard status == .authorized || status == .limited else {
                        errorMessage = localizationService.localizedString(
                            "photoLibraryAccessDeniedMessage",
                            table: "settings"
                        )
                        return
                    }
                    PHPhotoLibrary.shared().performChanges {
                        PHAssetCreationRequest.forAsset().addResource(with: .photo, data: data, options: nil)
                    } completionHandler: { success, _ in
                        DispatchQueue.main.async {
                            if success {
                                savedToPhotos = true
                            } else {
                                errorMessage = localizationService.localizedString(
                                    "errorPhotoProcessing",
                                    table: "imageEditing"
                                )
                            }
                        }
                    }
                }
            }
        } else {
            guard let url = videoURL else {
                errorMessage = localizationService.localizedString("errorPhotoProcessing", table: "imageEditing")
                return
            }
            UnderwaterVideoProcessing.saveToPhotoLibrary(url: url) { ok in
                DispatchQueue.main.async {
                    if ok {
                        savedToPhotos = true
                    } else {
                        errorMessage = localizationService.localizedString("errorPhotoProcessing", table: "imageEditing")
                    }
                }
            }
        }
    }

    private func deleteEntryAndDismiss() async {
        guard !isDeleting else { return }
        isDeleting = true
        defer { isDeleting = false }
        do {
            try await ProcessingGallerySync.deleteRemote(entry)
            DiveEditorRecentStore.shared.delete(entry: entry)
            onDismiss()
        } catch {
            errorMessage = NetworkError.userFacingMessage(error)
            showDeleteConfirm = false
        }
    }

    @ViewBuilder
    private func recentPlaceholder(icon: String) -> some View {
        VStack(spacing: 12) {
            Image(systemName: icon)
                .font(.largeTitle)
                .foregroundStyle(.white.opacity(0.7))
            Text(localizationService.localizedString("errorPhotoProcessing", table: "imageEditing"))
                .font(.subheadline)
                .foregroundStyle(.white.opacity(0.7))
                .multilineTextAlignment(.center)
        }
        .padding()
    }
}

private struct DiveEditorZoomableImage: UIViewRepresentable {
    let image: UIImage

    func makeUIView(context: Context) -> UIScrollView {
        let scrollView = UIScrollView()
        scrollView.delegate = context.coordinator
        scrollView.minimumZoomScale = 1
        scrollView.maximumZoomScale = 4
        scrollView.backgroundColor = .clear
        scrollView.showsHorizontalScrollIndicator = false
        scrollView.showsVerticalScrollIndicator = false

        let imageView = UIImageView(image: image)
        imageView.contentMode = .scaleAspectFit
        imageView.translatesAutoresizingMaskIntoConstraints = false
        scrollView.addSubview(imageView)
        NSLayoutConstraint.activate([
            imageView.leadingAnchor.constraint(equalTo: scrollView.contentLayoutGuide.leadingAnchor),
            imageView.trailingAnchor.constraint(equalTo: scrollView.contentLayoutGuide.trailingAnchor),
            imageView.topAnchor.constraint(equalTo: scrollView.contentLayoutGuide.topAnchor),
            imageView.bottomAnchor.constraint(equalTo: scrollView.contentLayoutGuide.bottomAnchor),
            imageView.widthAnchor.constraint(equalTo: scrollView.frameLayoutGuide.widthAnchor),
            imageView.heightAnchor.constraint(equalTo: scrollView.frameLayoutGuide.heightAnchor),
        ])
        context.coordinator.imageView = imageView
        return scrollView
    }

    func updateUIView(_ scrollView: UIScrollView, context: Context) {
        context.coordinator.imageView?.image = image
    }

    func makeCoordinator() -> Coordinator { Coordinator() }

    final class Coordinator: NSObject, UIScrollViewDelegate {
        var imageView: UIImageView?

        func viewForZooming(in scrollView: UIScrollView) -> UIView? {
            imageView
        }
    }
}
