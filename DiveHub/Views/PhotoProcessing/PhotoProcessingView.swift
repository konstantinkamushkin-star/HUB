//
//  PhotoProcessingView.swift
//  DiveHub
//
//  Улучшение подводных фото и видео.
//

import AVKit
import PhotosUI
import SwiftUI
import UIKit

struct PhotoProcessingView: View {
    @ObservedObject private var enhancementQueue = PhotoEnhancementBackgroundService.shared
    @ObservedObject private var videoJobs = VideoEnhancementBackgroundService.shared
    @StateObject private var localizationService = LocalizationService.shared

    @State private var mediaItem: PhotosPickerItem?
    @State private var videoMediaItem: PhotosPickerItem?
    @State private var sourceImage: UIImage?
    @State private var sourceVideoURL: URL?
    @State private var processedVideoURL: URL?
    @State private var videoJobId: String?
    @State private var isLoadingVideo = false
    @State private var videoPlayer: AVPlayer?
    @State private var savedVideoToPhotos = false
    @State private var activeJobId: String?
    @State private var isLoadingMedia = false
    @State private var moduleReachable: Bool?
    @State private var errorMessage: String?
    @State private var noticeMessage: String?
    @State private var showPostSheet = false
    @State private var processedResultID = UUID()

    private var activeJob: PhotoEnhancementJob? {
        guard let activeJobId else { return nil }
        return enhancementQueue.job(id: activeJobId)
    }

    private var activeVideoJob: VideoEnhancementJob? {
        guard let videoJobId else { return nil }
        return videoJobs.job(id: videoJobId)
    }

    private var isProcessingVideo: Bool {
        guard let job = activeVideoJob else { return false }
        switch job.state {
        case .pending, .preparing, .uploading, .running: return true
        default: return false
        }
    }

    private var videoProgress: VideoUnderwaterProcessingProgress? {
        guard let videoJobId else { return nil }
        if let snap = videoJobs.progressByJobId[videoJobId] { return snap }
        guard let job = activeVideoJob else { return nil }
        return VideoUnderwaterProcessingProgress(
            fraction01: job.progressFraction,
            estimatedSecondsRemaining: job.progressETA
        )
    }

    private var isProcessing: Bool {
        activeJob?.state == .pending || activeJob?.state == .running
    }

    private var processedImage: UIImage? {
        guard let entryId = activeJob?.resultEntryId,
              let entry = DiveEditorRecentStore.shared.loadEntries().first(where: { $0.id == entryId })
        else { return nil }
        return DiveEditorRecentStore.shared.loadFullImage(for: entry)
    }

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    Text(localizationService.localizedString("photoAIIntro", table: "imageEditing"))
                        .font(.body)
                        .foregroundColor(.diveTextSecondary)
                        .fixedSize(horizontal: false, vertical: true)

                    if moduleReachable == false {
                        offlineServiceBanner
                    }

                    if let src = sourceImage {
                        sourcePreview(src)
                        if isProcessing {
                            Text(localizationService.localizedString("photoEnhancementBackgroundHint", table: "imageEditing"))
                                .font(.footnote)
                                .foregroundColor(.diveTextSecondary)
                                .multilineTextAlignment(.center)
                        }
                    } else if let videoURL = sourceVideoURL {
                        videoPreviewBlock(videoURL)
                    } else {
                        pickPhotoButton
                        pickVideoButton
                    }

                    if processedImage != nil {
                        resultBlock
                    }

                    if processedVideoURL != nil {
                        videoResultActions
                    }
                }
                .padding()
            }
            .background(Color.diveBackground)
            .navigationTitle(localizationService.localizedString("photoProcessing", table: "common"))
            .navigationBarTitleDisplayMode(.large)
            .sheet(isPresented: $showPostSheet) {
                if let img = processedImage {
                    PostProcessedPhotoSheet(image: img) {
                        showPostSheet = false
                    }
                }
            }
            .onValueChange(of: activeJob?.state) { state in
                if state == .completed {
                    processedResultID = UUID()
                }
                if state == .failed, let msg = activeJob?.errorMessage, msg != "cancelled" {
                    errorMessage = msg
                }
            }
            .onValueChange(of: mediaItem) { new in
                Task { await loadMediaFromLibrary(new) }
            }
            .onValueChange(of: videoMediaItem) { new in
                Task { await loadVideoFromLibrary(new) }
            }
            .alert(localizationService.localizedString("error", table: "common"), isPresented: Binding(
                get: { errorMessage != nil },
                set: { if !$0 { errorMessage = nil } }
            )) {
                Button(localizationService.localizedString("ok", table: "common"), role: .cancel) { errorMessage = nil }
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
            .onAppear {
                enhancementQueue.resumeIncompleteJobs()
                videoJobs.resumeIncompleteJobs()
            }
            .onReceive(videoJobs.$jobs) { _ in
                syncVideoJob()
            }
            .onReceive(videoJobs.$progressByJobId) { _ in
                syncVideoJob()
            }
            .onDisappear {
                videoPlayer?.pause()
            }
            .task {
                await refreshHealth()
            }
        }
    }

    private var pickPhotoButton: some View {
        PhotosPicker(
            selection: $mediaItem,
            matching: .images,
            photoLibrary: .shared()
        ) {
            HStack {
                if isLoadingMedia {
                    ProgressView()
                }
                Label(
                    localizationService.localizedString("diveEditorChoosePhoto", table: "imageEditing"),
                    systemImage: "photo.on.rectangle.angled"
                )
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 14)
            .background(Color.divePrimary)
            .foregroundColor(.white)
            .cornerRadius(12)
        }
        .buttonStyle(.plain)
        .disabled(isLoadingMedia || isLoadingVideo)
    }

    private var pickVideoButton: some View {
        PhotosPicker(
            selection: $videoMediaItem,
            matching: .videos,
            photoLibrary: .shared()
        ) {
            HStack {
                if isLoadingVideo {
                    ProgressView()
                }
                Label(
                    localizationService.localizedString("diveEditorChooseVideo", table: "imageEditing"),
                    systemImage: "video.fill"
                )
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 14)
            .background(Color.diveCard)
            .foregroundColor(.diveText)
            .cornerRadius(12)
        }
        .buttonStyle(.plain)
        .disabled(isLoadingMedia || isLoadingVideo || isProcessingVideo)
    }

    private func sourcePreview(_ src: UIImage) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            ZStack {
                Image(uiImage: processedImage ?? src)
                    .resizable()
                    .scaledToFit()
                    .frame(maxWidth: .infinity)
                    .cornerRadius(12)
                    .id(processedResultID)

                if isProcessing {
                    RoundedRectangle(cornerRadius: 12)
                        .fill(Color.black.opacity(0.35))
                    VStack(spacing: 10) {
                        ProgressView()
                            .scaleEffect(1.2)
                            .tint(.white)
                        Text(localizationService.localizedString("processingPleaseWait", table: "imageEditing"))
                            .font(.subheadline.weight(.medium))
                            .foregroundColor(.white)
                    }
                }
            }

            Button {
                resetSelection()
            } label: {
                Label(
                    localizationService.localizedString("diveEditorPickAnother", table: "imageEditing"),
                    systemImage: "arrow.counterclockwise"
                )
                .font(.subheadline)
            }
            .foregroundColor(.diveTextSecondary)
            .disabled(isProcessing)
        }
    }

    private func videoPreviewBlock(_ url: URL) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Group {
                if let videoPlayer {
                    VideoPlayer(player: videoPlayer)
                        .aspectRatio(16 / 9, contentMode: .fit)
                } else {
                    RoundedRectangle(cornerRadius: 12)
                        .fill(Color.diveCard)
                        .aspectRatio(16 / 9, contentMode: .fit)
                        .overlay { ProgressView() }
                }
            }
            .cornerRadius(12)

            if isProcessingVideo, let videoProgress {
                VideoUnderwaterProgressBanner(progress: videoProgress)
            }

            if isProcessingVideo {
                Text(localizationService.localizedString("videoProcessingBackgroundHint", table: "imageEditing"))
                    .font(.footnote)
                    .foregroundColor(.diveTextSecondary)
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity, alignment: .center)
            }

            Button {
                resetVideoSelection()
            } label: {
                Label(
                    localizationService.localizedString("diveEditorPickAnother", table: "imageEditing"),
                    systemImage: "arrow.counterclockwise"
                )
                .font(.subheadline)
            }
            .foregroundColor(.diveTextSecondary)
        }
    }

    private var videoResultActions: some View {
        HStack(spacing: 12) {
            Button {
                guard let url = processedVideoURL else { return }
                UnderwaterVideoProcessing.saveToPhotoLibrary(url: url) { ok in
                    if ok {
                        savedVideoToPhotos = true
                    } else {
                        errorMessage = localizationService.localizedString("errorPhotoProcessing", table: "imageEditing")
                    }
                }
            } label: {
                Label(
                    savedVideoToPhotos
                        ? localizationService.localizedString("diveEditorSavedToPhotos", table: "imageEditing")
                        : localizationService.localizedString("saveVideoToPhotos", table: "imageEditing"),
                    systemImage: savedVideoToPhotos ? "checkmark.circle.fill" : "square.and.arrow.down"
                )
                .frame(maxWidth: .infinity)
                .padding(.vertical, 10)
            }
            .buttonStyle(.bordered)
            .disabled(savedVideoToPhotos)

            Button {
                if let url = processedVideoURL {
                    SharePresenter.present(
                        items: ProcessedMediaShare.items(for: url, localizationService: localizationService)
                    )
                }
            } label: {
                Label(
                    localizationService.localizedString("shareProcessed", table: "imageEditing"),
                    systemImage: "square.and.arrow.up"
                )
                .frame(maxWidth: .infinity)
                .padding(.vertical, 10)
            }
            .buttonStyle(.bordered)
        }
    }

    private var offlineServiceBanner: some View {
        HStack(alignment: .top, spacing: 10) {
            Image(systemName: "wifi.exclamationmark")
                .font(.title3)
                .foregroundColor(.orange)
            Text(localizationService.localizedString("photoProcessingServiceUnavailable", table: "imageEditing"))
                .font(.subheadline)
                .foregroundColor(.diveText)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.orange.opacity(0.12))
        .cornerRadius(12)
    }

    @ViewBuilder
    private var resultBlock: some View {
        if let src = sourceImage, let out = processedImage {
            Text(localizationService.localizedString("resultCompare", table: "imageEditing"))
                .font(.headline)
                .padding(.top, 4)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 12) {
                    compareThumb(
                        label: localizationService.localizedString("before", table: "imageEditing"),
                        image: src
                    )
                    compareThumb(
                        label: localizationService.localizedString("after", table: "imageEditing"),
                        image: out
                    )
                }
            }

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

            HStack(spacing: 12) {
                Button {
                    UIImageWriteToSavedPhotosAlbum(out, nil, nil, nil)
                } label: {
                    Label(
                        localizationService.localizedString("saveToPhotos", table: "imageEditing"),
                        systemImage: "square.and.arrow.down"
                    )
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                }
                .buttonStyle(.bordered)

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
                    .padding(.vertical, 10)
                }
                .buttonStyle(.bordered)
            }
        }
    }

    private func compareThumb(label: String, image: UIImage) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label)
                .font(.caption)
                .foregroundColor(.diveTextSecondary)
            Image(uiImage: image)
                .resizable()
                .scaledToFit()
                .frame(height: 200)
                .cornerRadius(10)
        }
    }

    private func resetSelection() {
        sourceImage = nil
        activeJobId = nil
        mediaItem = nil
    }

    private func resetVideoSelection() {
        if let videoJobId {
            VideoEnhancementBackgroundService.shared.cancel(jobId: videoJobId)
        }
        videoJobId = nil
        videoPlayer?.pause()
        videoPlayer = nil
        sourceVideoURL = nil
        processedVideoURL = nil
        savedVideoToPhotos = false
        videoMediaItem = nil
    }

    private func refreshHealth() async {
        let ok = await NetworkService.shared.checkUnderwaterVisionModuleHealth()
        await MainActor.run { moduleReachable = ok }
    }

    private func loadVideoFromLibrary(_ item: PhotosPickerItem?) async {
        guard let item else { return }

        if let seconds = UnderwaterVideoPrep.durationSeconds(for: item),
           UnderwaterVideoPrep.exceedsMaxDuration(seconds) {
            await MainActor.run {
                noticeMessage = localizationService.localizedString("videoMaxLength60Seconds", table: "imageEditing")
                videoMediaItem = nil
            }
            return
        }

        await MainActor.run { isLoadingVideo = true }
        defer {
            Task { @MainActor in
                isLoadingVideo = false
                videoMediaItem = nil
            }
        }

        let picked: PickedVideoFile
        do {
            guard let loaded = try await item.loadTransferable(type: PickedVideoFile.self) else {
                await MainActor.run {
                    errorMessage = localizationService.localizedString("unsupportedFileFormat", table: "imageEditing")
                }
                return
            }
            picked = loaded
        } catch is PickedVideoDurationError {
            await MainActor.run {
                noticeMessage = localizationService.localizedString("videoMaxLength60Seconds", table: "imageEditing")
            }
            return
        } catch {
            await MainActor.run {
                errorMessage = localizationService.localizedString("unsupportedFileFormat", table: "imageEditing")
            }
            return
        }

        let url = picked.url
        await MainActor.run {
            resetVideoSelection()
            sourceVideoURL = url
            videoPlayer = AVPlayer(url: url)
            PhotoEnhancementLocalNotifications.requestAuthorizationIfNeeded()
            videoJobId = VideoEnhancementBackgroundService.shared.enqueue(sourceURL: url)
            if videoJobId == nil {
                errorMessage = localizationService.localizedString("errorPhotoProcessing", table: "imageEditing")
            }
        }
    }

    private func syncVideoJob() {
        guard let videoJobId, let job = videoJobs.job(id: videoJobId) else { return }
        switch job.state {
        case .completed:
            if let name = job.resultFilename {
                let url = VideoEnhancementJobStore.shared.url(for: name)
                processedVideoURL = url
                videoPlayer = AVPlayer(url: url)
            }
        case .failed:
            let msg = job.errorMessage ?? localizationService.localizedString("errorPhotoProcessing", table: "imageEditing")
            if msg == "cancelled" { return }
            if UnderwaterVideoProcessing.isDurationLimitError(
                NSError(domain: "", code: 0, userInfo: [NSLocalizedDescriptionKey: msg])
            ) || msg.lowercased().contains("too long") || msg.contains("1 минут") {
                noticeMessage = msg
            } else {
                errorMessage = msg
            }
        default:
            break
        }
    }

    private func loadMediaFromLibrary(_ item: PhotosPickerItem?) async {
        guard let item else { return }
        await MainActor.run { isLoadingMedia = true }
        defer {
            Task { @MainActor in
                isLoadingMedia = false
                mediaItem = nil
            }
        }

        guard let data = try? await item.loadTransferable(type: Data.self) else {
            await MainActor.run {
                errorMessage = localizationService.localizedString("errorPhotoProcessing", table: "imageEditing")
            }
            return
        }

        let (jpeg, preview) = await Task.detached(priority: .userInitiated) {
            let jpeg = PhotoEnhancementProcessor.jpegData(from: data)
            let preview = jpeg.flatMap { UIImage(data: $0) } ?? CloudImageJPEGEncoder.previewImage(from: data)
            return (jpeg, preview)
        }.value

        guard let preview else {
            await MainActor.run {
                errorMessage = localizationService.localizedString("errorPhotoProcessing", table: "imageEditing")
            }
            return
        }

        await MainActor.run { sourceImage = preview }

        if let jpeg {
            await MainActor.run {
                activeJobId = PhotoEnhancementBackgroundService.shared.enqueue(jpeg: jpeg)
                if activeJobId == nil {
                    errorMessage = localizationService.localizedString("errorPhotoProcessing", table: "imageEditing")
                }
            }
            return
        }

        let jobId = await PhotoEnhancementBackgroundService.shared.enqueue(image: preview)
        await MainActor.run {
            activeJobId = jobId
            if jobId == nil {
                errorMessage = localizationService.localizedString("errorPhotoProcessing", table: "imageEditing")
            }
        }
    }
}

#Preview {
    PhotoProcessingView()
}
