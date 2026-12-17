//
//  DiveEditorEditorView.swift
//  DiveHub
//

import Photos
import SwiftUI
import UIKit

struct DiveEditorEditorView: View {
    let image: UIImage
    var onDismiss: () -> Void

    @State private var currentJobId: String
    @ObservedObject private var bg = PhotoEnhancementBackgroundService.shared
    @StateObject private var localizationService = LocalizationService.shared
    @State private var showPostSheet = false
    @State private var savedToPhotos = false
    @State private var errorMessage: String?
    @State private var compareMode: DiveEditorCompareMode = .after
    @State private var splitDragRatio: CGFloat = 0.5

    init(jobId: String, image: UIImage, onDismiss: @escaping () -> Void) {
        _currentJobId = State(initialValue: jobId)
        self.image = image
        self.onDismiss = onDismiss
    }

    private var job: PhotoEnhancementJob? { bg.job(id: currentJobId) }
    private var isRunning: Bool { job?.state == .pending || job?.state == .running }
    private var resultImage: UIImage? {
        guard let entryId = job?.resultEntryId,
              let entry = DiveEditorRecentStore.shared.loadEntries().first(where: { $0.id == entryId })
        else { return nil }
        return DiveEditorRecentStore.shared.loadFullImage(for: entry)
    }
    private var hasResult: Bool { resultImage != nil }

    var body: some View {
        VStack(spacing: 0) {
            compareArea
                .frame(maxHeight: .infinity)

            if isRunning {
                Text(localizationService.localizedString("photoEnhancementBackgroundHint", table: "imageEditing"))
                    .font(.footnote)
                    .foregroundColor(.diveTextSecondary)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 10)
            }

            if let err = job?.errorMessage, job?.state == .failed {
                Text(err)
                    .font(.caption)
                    .foregroundColor(.orange)
                    .padding(.horizontal, 16)
                    .padding(.bottom, 8)
                    .multilineTextAlignment(.center)

                Button {
                    Task {
                        if let newId = await bg.enqueue(image: image) {
                            currentJobId = newId
                        }
                    }
                } label: {
                    Text(localizationService.localizedString("retry", table: "common"))
                        .fontWeight(.semibold)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                }
                .buttonStyle(.borderedProminent)
                .tint(.divePrimary)
                .padding(.horizontal, 16)
            }

            if hasResult {
                Picker("", selection: $compareMode) {
                    Text(localizationService.localizedString("diveEditorCompareAfter", table: "imageEditing")).tag(DiveEditorCompareMode.after)
                    Text(localizationService.localizedString("diveEditorCompareBefore", table: "imageEditing")).tag(DiveEditorCompareMode.before)
                    Text(localizationService.localizedString("diveEditorCompareSplit", table: "imageEditing")).tag(DiveEditorCompareMode.split)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.top, 8)

                VStack(spacing: 10) {
                    if let out = resultImage {
                        Button {
                            showPostSheet = true
                        } label: {
                            Label(
                                localizationService.localizedString("shareToFeed", table: "logbook"),
                                systemImage: "square.and.arrow.up.on.square"
                            )
                            .fontWeight(.semibold)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 14)
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(.divePrimary)

                        Button {
                            DiveEditorAnalyticsService.shared.track(.savePressed)
                            saveToPhotoLibrary()
                        } label: {
                            Label(
                                savedToPhotos
                                    ? localizationService.localizedString("diveEditorSavedToPhotos", table: "imageEditing")
                                    : localizationService.localizedString("saveToPhotos", table: "imageEditing"),
                                systemImage: savedToPhotos ? "checkmark.circle.fill" : "square.and.arrow.down"
                            )
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                        }
                        .buttonStyle(.bordered)
                        .disabled(savedToPhotos)

                        Button {
                            SharePresenter.present(
                                items: ProcessedMediaShare.items(for: out, localizationService: localizationService)
                            )
                        } label: {
                            Label(
                                localizationService.localizedString("shareProcessed", table: "imageEditing"),
                                systemImage: "square.and.arrow.up"
                            )
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                        }
                        .buttonStyle(.bordered)
                    }

                    Button(localizationService.localizedString("done", table: "common")) {
                        onDismiss()
                    }
                    .font(.subheadline)
                    .foregroundColor(.diveTextSecondary)
                }
                .padding(16)
            } else if isRunning {
                Button(localizationService.localizedString("done", table: "common")) {
                    onDismiss()
                }
                .font(.subheadline.weight(.medium))
                .foregroundColor(.divePrimary)
                .padding(.bottom, 16)
            }
        }
        .background(Color.diveBackground)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarLeading) {
                Button {
                    onDismiss()
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.title2)
                        .symbolRenderingMode(.hierarchical)
                        .foregroundColor(.diveTextSecondary)
                }
            }
        }
        .sheet(isPresented: $showPostSheet) {
            if let out = resultImage {
                PostProcessedPhotoSheet(image: out) {
                    showPostSheet = false
                }
            }
        }
        .alert(localizationService.localizedString("error", table: "common"), isPresented: Binding(
            get: { errorMessage != nil },
            set: { if !$0 { errorMessage = nil } }
        )) {
            Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {}
        } message: {
            Text(errorMessage ?? "")
        }
    }

    @ViewBuilder
    private var compareArea: some View {
        GeometryReader { geo in
            ZStack {
                Color.black.opacity(0.06)
                if compareMode == .split, let out = resultImage {
                    splitCompare(before: image, after: out, geo: geo)
                } else if compareMode == .before {
                    Image(uiImage: image)
                        .resizable()
                        .aspectRatio(contentMode: .fit)
                } else if let out = resultImage {
                    Image(uiImage: out)
                        .resizable()
                        .aspectRatio(contentMode: .fit)
                } else {
                    Image(uiImage: image)
                        .resizable()
                        .aspectRatio(contentMode: .fit)
                }

                if isRunning {
                    Color.black.opacity(0.35)
                    VStack(spacing: 12) {
                        ProgressView()
                            .scaleEffect(1.4)
                            .tint(.white)
                        Text(localizationService.localizedString("processingPleaseWait", table: "imageEditing"))
                            .font(.subheadline.weight(.medium))
                            .foregroundColor(.white)
                    }
                }
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
    }

    private func splitCompare(before: UIImage, after: UIImage, geo: GeometryProxy) -> some View {
        ZStack(alignment: .leading) {
            Image(uiImage: after)
                .resizable()
                .aspectRatio(contentMode: .fit)
                .frame(width: geo.size.width, height: geo.size.height)
            Image(uiImage: before)
                .resizable()
                .aspectRatio(contentMode: .fit)
                .frame(width: geo.size.width, height: geo.size.height)
                .mask(
                    HStack(spacing: 0) {
                        Rectangle()
                            .frame(width: max(8, geo.size.width * splitDragRatio))
                        Spacer(minLength: 0)
                    }
                )
            Rectangle()
                .fill(Color.white)
                .frame(width: 3)
                .position(x: geo.size.width * splitDragRatio, y: geo.size.height / 2)
                .shadow(radius: 2)
        }
        .gesture(
            DragGesture(minimumDistance: 0)
                .onChanged { g in
                    splitDragRatio = max(0, min(1, g.location.x / geo.size.width))
                }
        )
    }

    private func saveToPhotoLibrary() {
        guard let full = resultImage, let data = full.jpegData(compressionQuality: 0.92) else {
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
    }
}
