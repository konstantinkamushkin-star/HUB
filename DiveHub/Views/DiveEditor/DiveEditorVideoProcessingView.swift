//
//  DiveEditorVideoProcessingView.swift
//  DiveHub
//

import AVKit
import SwiftUI

struct DiveEditorVideoProcessingView: View {
    let sourceURL: URL
    var onDismiss: () -> Void

    @StateObject private var localizationService = LocalizationService.shared
    @ObservedObject private var videoJobs = VideoEnhancementBackgroundService.shared
    @State private var jobId: String?
    @State private var processedURL: URL?
    @State private var isProcessing = false
    @State private var errorMessage: String?
    @State private var noticeMessage: String?
    @State private var savedToPhotos = false
    @State private var showPostSheet = false
    @State private var player: AVPlayer?

    private var previewURL: URL { processedURL ?? sourceURL }

    private var activeJob: VideoEnhancementJob? {
        guard let jobId else { return nil }
        return videoJobs.job(id: jobId)
    }

    private var progress: VideoUnderwaterProcessingProgress? {
        guard let jobId else { return nil }
        if let snap = videoJobs.progressByJobId[jobId] { return snap }
        guard let job = activeJob else { return nil }
        return VideoUnderwaterProcessingProgress(
            fraction01: job.progressFraction,
            estimatedSecondsRemaining: job.progressETA
        )
    }

    var body: some View {
        VStack(spacing: 0) {
            if let player {
                VideoPlayer(player: player)
                    .aspectRatio(16 / 9, contentMode: .fit)
                    .cornerRadius(12)
                    .padding()
            } else {
                RoundedRectangle(cornerRadius: 12)
                    .fill(Color.diveCard)
                    .aspectRatio(16 / 9, contentMode: .fit)
                    .overlay { ProgressView() }
                    .padding()
            }

            if isProcessing, let progress {
                VideoUnderwaterProgressBanner(progress: progress)
                    .padding(.horizontal)
            }

            if isProcessing {
                Text(localizationService.localizedString("videoProcessingBackgroundHint", table: "imageEditing"))
                    .font(.footnote)
                    .foregroundColor(.diveTextSecondary)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 8)
            }

            Spacer(minLength: 0)

            if processedURL != nil {
                VStack(spacing: 10) {
                    Button {
                        UnderwaterVideoProcessing.saveToPhotoLibrary(url: previewURL) { ok in
                            if ok {
                                savedToPhotos = true
                            } else {
                                errorMessage = localizationService.localizedString("errorPhotoProcessing", table: "imageEditing")
                            }
                        }
                    } label: {
                        Label(
                            savedToPhotos
                                ? localizationService.localizedString("diveEditorSavedToPhotos", table: "imageEditing")
                                : localizationService.localizedString("saveVideoToPhotos", table: "imageEditing"),
                            systemImage: savedToPhotos ? "checkmark.circle.fill" : "square.and.arrow.down"
                        )
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                    }
                    .buttonStyle(.bordered)
                    .disabled(savedToPhotos)

                    Button {
                        showPostSheet = true
                    } label: {
                        Label(
                            localizationService.localizedString("shareToFeed", table: "logbook"),
                            systemImage: "square.and.arrow.up.on.square"
                        )
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(.divePrimary)

                    Button {
                        SharePresenter.present(
                            items: ProcessedMediaShare.items(for: previewURL, localizationService: localizationService)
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

                    Button(localizationService.localizedString("done", table: "common")) {
                        onDismiss()
                    }
                    .fontWeight(.semibold)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 12)
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 16)
            } else if !isProcessing, errorMessage != nil {
                Button {
                    startJob()
                } label: {
                    Text(localizationService.localizedString("retry", table: "common"))
                        .fontWeight(.semibold)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                }
                .buttonStyle(.borderedProminent)
                .tint(.divePrimary)
                .padding(.horizontal, 16)
                .padding(.bottom, 16)
            }
        }
        .background(Color.diveBackground)
        .navigationTitle(localizationService.localizedString("diveEditorAutomaticProcessing", table: "imageEditing"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) {
                Button(localizationService.localizedString("cancel", table: "common")) {
                    if let jobId {
                        VideoEnhancementBackgroundService.shared.cancel(jobId: jobId)
                    }
                    onDismiss()
                }
            }
        }
        .sheet(isPresented: $showPostSheet) {
            PostProcessedVideoSheet(videoURL: previewURL) {
                showPostSheet = false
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
        .onAppear {
            if player == nil {
                player = AVPlayer(url: sourceURL)
            }
            if jobId == nil, processedURL == nil, !isProcessing {
                startJob()
            }
        }
        .onReceive(videoJobs.$jobs) { _ in
            syncFromJob()
        }
        .onReceive(videoJobs.$progressByJobId) { _ in
            syncFromJob()
        }
        .onDisappear {
            player?.pause()
            player = nil
        }
    }

    private func startJob() {
        errorMessage = nil
        processedURL = nil
        savedToPhotos = false
        isProcessing = true
        PhotoEnhancementLocalNotifications.requestAuthorizationIfNeeded()
        jobId = VideoEnhancementBackgroundService.shared.enqueue(sourceURL: sourceURL)
        if jobId == nil {
            isProcessing = false
            errorMessage = localizationService.localizedString("errorPhotoProcessing", table: "imageEditing")
        }
    }

    private func syncFromJob() {
        guard let jobId, let job = videoJobs.job(id: jobId) else { return }
        switch job.state {
        case .completed:
            if let name = job.resultFilename {
                let url = VideoEnhancementJobStore.shared.url(for: name)
                if processedURL != url {
                    processedURL = url
                    player = AVPlayer(url: url)
                }
            }
            isProcessing = false
        case .failed:
            isProcessing = false
            let msg = job.errorMessage ?? localizationService.localizedString("errorPhotoProcessing", table: "imageEditing")
            if msg == "cancelled" { return }
            if msg.lowercased().contains("too long") || msg.contains("1 минут") {
                noticeMessage = msg
            } else {
                errorMessage = msg
            }
        case .pending, .preparing, .uploading, .running:
            isProcessing = true
        }
    }
}
