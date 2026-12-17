//
//  DiveEditorTabView.swift
//  DiveHub
//

import AVFoundation
import PhotosUI
import SwiftUI
import UIKit

private struct DiveEditorImagePayload: Identifiable {
    let id = UUID()
    let jobId: String
    let image: UIImage
}

private struct DiveEditorVideoPayload: Identifiable {
    let id = UUID()
    let sourceURL: URL
}

struct DiveEditorTabView: View {
    @ObservedObject private var enhancementQueue = PhotoEnhancementBackgroundService.shared
    @StateObject private var localizationService = LocalizationService.shared
    @State private var mediaItem: PhotosPickerItem?
    @State private var videoMediaItem: PhotosPickerItem?
    @State private var isLoadingPick = false
    @State private var isLoadingVideoPick = false
    @State private var errorMessage: String?
    @State private var noticeMessage: String?
    @State private var showAppGallery = false
    @State private var editorPayload: DiveEditorImagePayload?
    @State private var videoEditorPayload: DiveEditorVideoPayload?
    @State private var recent: [DiveEditorRecentEntry] = []
    @State private var previewEntry: DiveEditorRecentEntry?
    @State private var isRetryingCloudSync = false

    private var pendingCloudSyncCount: Int {
        recent.filter { $0.needsSync || $0.remoteId == nil }.count
    }

    var body: some View {
        ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    Text(localizationService.localizedString("diveEditorHeadline", table: "imageEditing"))
                        .font(.title2.bold())
                        .foregroundColor(.diveText)

                    Text(localizationService.localizedString("diveEditorSimpleHeroHint", table: "imageEditing"))
                        .font(.subheadline)
                        .foregroundColor(.diveTextSecondary)

                    if !enhancementQueue.activeJobs.isEmpty {
                        HStack(spacing: 10) {
                            ProgressView()
                            Text(localizationService.localizedString("photoEnhancementActiveBanner", table: "imageEditing"))
                                .font(.subheadline)
                                .foregroundColor(.diveText)
                        }
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Color.divePrimary.opacity(0.1))
                        .cornerRadius(12)
                    }

                    if let persistErr = enhancementQueue.lastPersistError, !persistErr.isEmpty {
                        Text(persistErr)
                            .font(.subheadline)
                            .foregroundColor(.red)
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(Color.red.opacity(0.12))
                            .cornerRadius(12)
                            .onTapGesture {
                                enhancementQueue.clearPersistError()
                            }
                    }

                    if pendingCloudSyncCount > 0 {
                        VStack(alignment: .leading, spacing: 8) {
                            Text(localizationService.localizedString("diveEditorCloudSyncPending", table: "imageEditing"))
                                .font(.subheadline)
                                .foregroundColor(.diveText)
                            Button {
                                Task { await retryCloudSync() }
                            } label: {
                                HStack {
                                    if isRetryingCloudSync { ProgressView().scaleEffect(0.85) }
                                    Text(localizationService.localizedString("diveEditorCloudSyncRetry", table: "imageEditing"))
                                        .font(.subheadline.weight(.semibold))
                                }
                            }
                            .disabled(isRetryingCloudSync)
                        }
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Color.orange.opacity(0.15))
                        .cornerRadius(12)
                    }

                    VStack(spacing: 12) {
                        PhotosPicker(
                            selection: $mediaItem,
                            matching: .images,
                            photoLibrary: .shared()
                        ) {
                            Label(
                                localizationService.localizedString("diveEditorChoosePhoto", table: "imageEditing"),
                                systemImage: "photo.on.rectangle.angled"
                            )
                            .font(.headline)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 16)
                            .background(Color.divePrimary)
                            .foregroundColor(.white)
                            .cornerRadius(14)
                        }
                        .buttonStyle(.plain)
                        .disabled(isLoadingPick)

                        PhotosPicker(
                            selection: $videoMediaItem,
                            matching: .videos,
                            photoLibrary: .shared()
                        ) {
                            Label(
                                localizationService.localizedString("diveEditorChooseVideo", table: "imageEditing"),
                                systemImage: "video.fill"
                            )
                            .font(.headline)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 16)
                            .background(Color.diveCard)
                            .foregroundColor(.diveText)
                            .cornerRadius(14)
                        }
                        .buttonStyle(.plain)
                        .disabled(isLoadingVideoPick)

                        Button {
                            showAppGallery = true
                        } label: {
                            Label(localizationService.localizedString("diveEditorAppGallery", table: "imageEditing"), systemImage: "square.grid.2x2")
                                .font(.subheadline.weight(.semibold))
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 12)
                                .background(Color.diveCard)
                                .foregroundColor(.diveText)
                                .cornerRadius(12)
                        }
                    }

                    diveEditorSampleBlock

                    if !recent.isEmpty {
                        Text(localizationService.localizedString("diveEditorRecent", table: "imageEditing"))
                            .font(.headline)
                            .foregroundColor(.diveText)
                        LazyVGrid(columns: [GridItem(.adaptive(minimum: 88), spacing: 8)], spacing: 8) {
                            ForEach(recent) { entry in
                                Button {
                                    previewEntry = entry
                                } label: {
                                    recentThumbnail(for: entry)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }
                .padding()
            }
            .background(Color.diveBackground)
            .navigationTitle(localizationService.localizedString("diveEditorTabTitle", table: "imageEditing"))
            .diveHubNavigationChrome()
            .onAppear {
                recent = DiveEditorRecentStore.shared.loadEntries()
                enhancementQueue.resumeIncompleteJobs()
                DiveEditorAnalyticsService.shared.track(.underwaterTabOpened)
                Task {
                    await ProcessingGallerySync.syncPending()
                    await MainActor.run {
                        recent = DiveEditorRecentStore.shared.loadEntries()
                    }
                }
                #if DEBUG
                if AppStoreScreenshot.openDiveEditor,
                   let sample = AppStoreScreenshot.sampleUnderwaterImage()
                {
                    openEditor(with: sample)
                }
                #endif
            }
            .onValueChange(of: enhancementQueue.jobs.filter { $0.state == .completed }.count) { _, _ in
                recent = DiveEditorRecentStore.shared.loadEntries()
            }
            .onValueChange(of: mediaItem) { _, new in
                Task { await loadMediaFromPhotosPicker(new) }
            }
            .onValueChange(of: videoMediaItem) { _, new in
                Task { await loadVideoFromPhotosPicker(new) }
            }
            .sheet(isPresented: $showAppGallery) {
                DiveEditorAppGallerySheet { img in
                    openEditor(with: img)
                }
            }
            .fullScreenCover(item: $editorPayload) { payload in
                NavigationStack {
                    DiveEditorEditorView(jobId: payload.jobId, image: payload.image) {
                        editorPayload = nil
                        recent = DiveEditorRecentStore.shared.loadEntries()
                    }
                }
            }
            .fullScreenCover(item: $videoEditorPayload) { payload in
                NavigationStack {
                    DiveEditorVideoProcessingView(sourceURL: payload.sourceURL) {
                        videoEditorPayload = nil
                        recent = DiveEditorRecentStore.shared.loadEntries()
                    }
                }
            }
            .fullScreenCover(item: $previewEntry) { entry in
                DiveEditorRecentPreviewView(entry: entry) {
                    previewEntry = nil
                    recent = DiveEditorRecentStore.shared.loadEntries()
                }
            }
            .overlay {
                if isLoadingPick || isLoadingVideoPick {
                    ZStack {
                        Color.black.opacity(0.2).ignoresSafeArea()
                        ProgressView()
                            .scaleEffect(1.2)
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
            .alert("", isPresented: Binding(
                get: { noticeMessage != nil },
                set: { if !$0 { noticeMessage = nil } }
            )) {
                Button(localizationService.localizedString("ok", table: "common"), role: .cancel) { noticeMessage = nil }
            } message: {
                Text(noticeMessage ?? "")
            }
    }

    private func loadVideoFromPhotosPicker(_ item: PhotosPickerItem?) async {
        guard let item else { return }

        if let seconds = UnderwaterVideoPrep.durationSeconds(for: item),
           UnderwaterVideoPrep.exceedsMaxDuration(seconds) {
            await MainActor.run {
                noticeMessage = LocalizationService.shared.localizedString("videoMaxLength60Seconds", table: "imageEditing")
                videoMediaItem = nil
            }
            return
        }

        await MainActor.run { isLoadingVideoPick = true }
        defer {
            Task { @MainActor in
                isLoadingVideoPick = false
                videoMediaItem = nil
            }
        }

        let picked: PickedVideoFile
        do {
            guard let loaded = try await item.loadTransferable(type: PickedVideoFile.self) else {
                await MainActor.run {
                    errorMessage = LocalizationService.shared.localizedString("unsupportedFileFormat", table: "imageEditing")
                }
                return
            }
            picked = loaded
        } catch is PickedVideoDurationError {
            await MainActor.run {
                noticeMessage = LocalizationService.shared.localizedString("videoMaxLength60Seconds", table: "imageEditing")
            }
            return
        } catch {
            await MainActor.run {
                errorMessage = LocalizationService.shared.localizedString("unsupportedFileFormat", table: "imageEditing")
            }
            return
        }

        await MainActor.run {
            DiveEditorAnalyticsService.shared.track(.photoSelected, fileType: "video_picker")
            videoEditorPayload = DiveEditorVideoPayload(sourceURL: picked.url)
        }
    }

    private var diveEditorSampleBlock: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(localizationService.localizedString("diveEditorSampleTitle", table: "imageEditing"))
                .font(.headline)
            HStack(spacing: 12) {
                sampleCard(title: localizationService.localizedString("before", table: "imageEditing"), systemImage: "photo")
                Image(systemName: "arrow.right")
                    .foregroundColor(.diveTextSecondary)
                sampleCard(title: localizationService.localizedString("after", table: "imageEditing"), systemImage: "wand.and.stars")
            }
        }
        .padding()
        .background(Color.diveCard)
        .cornerRadius(14)
    }

    @ViewBuilder
    private func recentThumbnail(for entry: DiveEditorRecentEntry) -> some View {
        let pending = entry.needsSync || entry.remoteId == nil
        let url = DiveEditorRecentStore.shared.thumbnailURL(for: entry)
        ZStack(alignment: .topTrailing) {
            Group {
                if let data = try? Data(contentsOf: url), let ui = UIImage(data: data) {
                    Image(uiImage: ui)
                        .resizable()
                        .scaledToFill()
                        .frame(width: 96, height: 96)
                        .clipped()
                        .cornerRadius(10)
                        .overlay {
                            RoundedRectangle(cornerRadius: 10)
                                .strokeBorder(Color.divePrimary.opacity(0.25), lineWidth: 1)
                        }
                } else if let remote = entry.remoteThumbnailPath ?? entry.remoteMediaPath {
                    RemoteImageView(urlString: remote, displayMode: .fill, failureSystemImage: entry.kind == .video ? "video" : "photo")
                        .scaledToFill()
                        .frame(width: 96, height: 96)
                        .clipped()
                        .cornerRadius(10)
                        .overlay {
                            RoundedRectangle(cornerRadius: 10)
                                .strokeBorder(Color.divePrimary.opacity(0.25), lineWidth: 1)
                        }
                } else {
                    RoundedRectangle(cornerRadius: 10)
                        .fill(Color.diveCard)
                        .frame(width: 96, height: 96)
                        .overlay {
                            Image(systemName: entry.kind == .video ? "video" : "photo")
                                .foregroundColor(.diveTextSecondary)
                        }
                }
            }
            if pending {
                Text(localizationService.localizedString("diveEditorPendingBadge", table: "imageEditing"))
                    .font(.caption2.weight(.bold))
                    .foregroundColor(.white)
                    .padding(.horizontal, 5)
                    .padding(.vertical, 2)
                    .background(Color.orange.opacity(0.95))
                    .cornerRadius(6)
                    .padding(4)
            }
        }
    }

    private func retryCloudSync() async {
        await MainActor.run { isRetryingCloudSync = true }
        await ProcessingGallerySync.syncPending()
        await MainActor.run {
            recent = DiveEditorRecentStore.shared.loadEntries()
            isRetryingCloudSync = false
        }
    }

    private func sampleCard(title: String, systemImage: String) -> some View {
        VStack(spacing: 6) {
            Image(systemName: systemImage)
                .font(.title2)
                .foregroundColor(.divePrimary)
            Text(title)
                .font(.caption)
                .foregroundColor(.diveTextSecondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 20)
        .background(Color(.secondarySystemBackground))
        .cornerRadius(12)
    }

    private func openEditor(with imageData: Data, preview: UIImage, preparedJPEG: Data? = nil) {
        Task {
            let jobId: String?
            if let preparedJPEG {
                jobId = await MainActor.run {
                    PhotoEnhancementBackgroundService.shared.enqueue(jpeg: preparedJPEG)
                }
            } else {
                let jpeg = await Task.detached(priority: .userInitiated) {
                    PhotoEnhancementProcessor.jpegData(from: imageData)
                }.value
                if let jpeg {
                    jobId = await MainActor.run {
                        PhotoEnhancementBackgroundService.shared.enqueue(jpeg: jpeg)
                    }
                } else {
                    jobId = await PhotoEnhancementBackgroundService.shared.enqueue(image: preview)
                }
            }
            guard let jobId else {
                await MainActor.run {
                    errorMessage = localizationService.localizedString("errorPhotoProcessing", table: "imageEditing")
                }
                return
            }
            await MainActor.run {
                editorPayload = DiveEditorImagePayload(jobId: jobId, image: preview)
            }
        }
    }

    private func openEditor(with image: UIImage) {
        Task {
            guard let jobId = await PhotoEnhancementBackgroundService.shared.enqueue(image: image) else {
                await MainActor.run {
                    errorMessage = localizationService.localizedString("errorPhotoProcessing", table: "imageEditing")
                }
                return
            }
            await MainActor.run {
                editorPayload = DiveEditorImagePayload(jobId: jobId, image: image)
            }
        }
    }

    private func loadMediaFromPhotosPicker(_ item: PhotosPickerItem?) async {
        guard let item else { return }
        await MainActor.run { isLoadingPick = true }
        defer {
            Task { @MainActor in
                isLoadingPick = false
                mediaItem = nil
            }
        }

        guard let data = try? await item.loadTransferable(type: Data.self) else {
            await MainActor.run {
                errorMessage = LocalizationService.shared.localizedString("unsupportedFileFormat", table: "imageEditing")
            }
            return
        }

        let (jpeg, preview) = await Task.detached(priority: .userInitiated) {
            let jpeg = PhotoEnhancementProcessor.jpegData(from: data)
            let preview = jpeg.flatMap { UIImage(data: $0) } ?? UIImage(data: data)
            return (jpeg, preview)
        }.value

        guard let preview else {
            await MainActor.run {
                errorMessage = LocalizationService.shared.localizedString("unsupportedFileFormat", table: "imageEditing")
            }
            return
        }

        await MainActor.run {
            DiveEditorAnalyticsService.shared.track(.photoSelected, fileType: "photos_picker")
        }
        openEditor(with: data, preview: preview, preparedJPEG: jpeg)
    }
}

#Preview {
    NavigationStack {
        DiveEditorTabView()
    }
}
