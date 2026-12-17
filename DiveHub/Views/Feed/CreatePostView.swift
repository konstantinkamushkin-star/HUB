//
//  CreatePostView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import PhotosUI
import Combine
import UIKit
import AVKit

private struct CreatePostDiveEditorImage: Identifiable {
    let id = UUID()
    let jobId: String
    let image: UIImage
}

struct CreatePostView: View {
    @Environment(\.dismiss) var dismiss
    @StateObject private var viewModel = CreatePostViewModel()
    @StateObject private var localizationService = LocalizationService.shared
    @AppStorage(FeatureFlags.underwaterEditorKey) private var diveEditorEnabled = true
    @AppStorage("create_post_draft_text") private var draftText = ""
    @AppStorage("create_post_draft_dive_id") private var draftDiveId = ""
    @State private var diveEditorSheet: CreatePostDiveEditorImage?
    @State private var content = ""
    @State private var selectedPhotos: [PhotosPickerItem] = []
    @State private var selectedPhotoImages: [UIImage] = []
    @State private var selectedVideoItem: PhotosPickerItem?
    @State private var selectedVideoURL: URL?
    @State private var showDiveLogPicker = false
    @State private var diveLogs: [DiveLog] = []
    @State private var diveLogsLoading = false
    @State private var diveLogsLoadError: String?
    @State private var selectedDiveLog: DiveLog?
    @State private var restoreDraftDiveAfterLoad = false
    
    private let quickTags = ["#wreck", "#reef", "#nightdive", "#deep"]
    
    private var canPost: Bool {
        !content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            || !selectedPhotoImages.isEmpty
            || selectedVideoURL != nil
            || selectedDiveLog != nil
    }
    
    private var placeholderText: String {
        localizationService.localizedString("postPlaceholder", table: "feed")
    }
    
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    // Text block
                    VStack(alignment: .leading, spacing: 10) {
                        ZStack(alignment: .topLeading) {
                            TextField("", text: $content, axis: .vertical)
                                .lineLimit(4...14)
                                .font(.body)
                            if content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                                Text(placeholderText)
                                    .foregroundColor(.secondary)
                                    .padding(.top, 8)
                                    .allowsHitTesting(false)
                            }
                        }
                        
                        // Quick tags
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(quickTags, id: \.self) { tag in
                                    Button(tag) {
                                        appendTag(tag)
                                    }
                                    .font(.caption)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 6)
                                    .background(Color.diveBackground)
                                    .cornerRadius(12)
                                }
                            }
                        }
                    }
                    
                    // Photos block (shown after selection)
                    if !selectedPhotoImages.isEmpty {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 12) {
                                ForEach(Array(selectedPhotoImages.enumerated()), id: \.offset) { index, image in
                                    ZStack(alignment: .bottomLeading) {
                                        Image(uiImage: image)
                                            .resizable()
                                            .aspectRatio(contentMode: .fill)
                                            .frame(width: 110, height: 110)
                                            .clipShape(RoundedRectangle(cornerRadius: 10))
                                        if diveEditorEnabled {
                                            Button {
                                                Task {
                                                    if let jobId = await PhotoEnhancementBackgroundService.shared.enqueue(image: image) {
                                                        await MainActor.run {
                                                            diveEditorSheet = CreatePostDiveEditorImage(jobId: jobId, image: image)
                                                        }
                                                    }
                                                }
                                            } label: {
                                                Label(localizationService.localizedString("edit", table: "common"), systemImage: "camera.filters")
                                                    .font(.caption2.weight(.semibold))
                                                    .padding(6)
                                                    .background(.ultraThinMaterial)
                                                    .cornerRadius(6)
                                            }
                                            .padding(6)
                                        }
                                    }
                                    .overlay(alignment: .topTrailing) {
                                        Button(action: { removePhoto(at: index) }) {
                                            Image(systemName: "xmark.circle.fill")
                                                .foregroundColor(.white)
                                                .background(Color.black.opacity(0.6))
                                                .clipShape(Circle())
                                        }
                                        .padding(4)
                                    }
                                }
                                
                                PhotosPicker(selection: $selectedPhotos, maxSelectionCount: 10, matching: .images) {
                                    ZStack {
                                        RoundedRectangle(cornerRadius: 10)
                                            .stroke(style: StrokeStyle(lineWidth: 1, dash: [4]))
                                            .frame(width: 110, height: 110)
                                        Image(systemName: "plus")
                                            .font(.title3)
                                    }
                                }
                                .onValueChange(of: selectedPhotos) { _, newItems in
                                    Task { await loadSelectedImages(newItems) }
                                }
                            }
                        }
                    }

                    if let videoURL = selectedVideoURL {
                        VStack(alignment: .leading, spacing: 8) {
                            VideoPlayer(player: AVPlayer(url: videoURL))
                                .aspectRatio(16 / 9, contentMode: .fit)
                                .clipShape(RoundedRectangle(cornerRadius: 10))
                            Button("ui_remove".localized) {
                                selectedVideoURL = nil
                                selectedVideoItem = nil
                            }
                            .font(.footnote)
                            .foregroundColor(.red)
                        }
                    }
                    
                    if let dive = selectedDiveLog {
                        HStack(spacing: 10) {
                            Image(systemName: "figure.open.water.swim")
                                .foregroundStyle(Color.divePrimary)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(dive.location.name.isEmpty ? localizationService.localizedString("diveLog", table: "feed") : dive.location.name)
                                    .font(.subheadline.weight(.semibold))
                                Text("\(Int(dive.maxDepth)) m · \(dive.bottomTime) min")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            Spacer()
                            Button("ui_remove".localized) {
                                selectedDiveLog = nil
                                draftDiveId = ""
                            }
                            .font(.caption)
                            .foregroundColor(.red)
                        }
                        .padding(12)
                        .background(Color.diveBackground)
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }

                    if canPost {
                        Divider()

                        VStack(alignment: .leading, spacing: 6) {
                            Text("ui_feed_preview_post".localized)
                                .font(.headline)
                            if !content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                                Text(content)
                                    .font(.subheadline)
                                    .lineLimit(3)
                            }
                            HStack(spacing: 10) {
                                if !selectedPhotoImages.isEmpty {
                                    Text("📷 \(selectedPhotoImages.count)")
                                }
                                if selectedVideoURL != nil {
                                    Text(localizationService.localizedString("videoAttached", table: "feed"))
                                }
                                if selectedDiveLog != nil {
                                    Text(localizationService.localizedString("diveAttached", table: "feed"))
                                }
                            }
                            .font(.caption)
                            .foregroundColor(.secondary)
                        }
                    }
                    
                    mediaAttachBar
                    if let diveLogsLoadError {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(
                                String(
                                    format: localizationService.localizedString("diveLogsLoadError", table: "feed"),
                                    diveLogsLoadError
                                )
                            )
                            .font(.caption)
                            .foregroundColor(.red)
                            Button(localizationService.localizedString("retry", table: "common")) {
                                Task { await loadDiveLogs() }
                            }
                            .font(.caption)
                        }
                    } else if !diveLogsLoading && diveLogs.isEmpty {
                        Text(localizationService.localizedString("noDivesForPost", table: "feed"))
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                }
            }
            .padding()
            .navigationTitle(localizationService.localizedString("createPost", table: "feed"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("ui_cancel".localized) {
                        dismiss()
                    }
                    .disabled(viewModel.isLoading)
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    if viewModel.isLoading {
                        ProgressView()
                    } else {
                        Button(localizationService.localizedString("post", table: "feed")) {
                            Task {
                                let success = await viewModel.createPost(
                                    content: content.isEmpty ? nil : content,
                                    diveLogId: selectedDiveLog?.id,
                                    photos: selectedPhotoImages,
                                    videoURL: selectedVideoURL
                                )
                                if success {
                                    clearDraft()
                                    dismiss()
                                }
                            }
                        }
                        .disabled(!canPost)
                    }
                }
            }
            .alert(
                localizationService.localizedString("error", table: "common"),
                isPresented: Binding(
                    get: { viewModel.errorMessage != nil },
                    set: { if !$0 { viewModel.errorMessage = nil } }
                )
            ) {
                let notLoggedIn = localizationService.localizedString("userNotLoggedIn", table: "logbook")
                if viewModel.errorMessage == notLoggedIn {
                    Button(localizationService.localizedString("signIn", table: "auth")) {
                        viewModel.errorMessage = nil
                        AuthenticationService.shared.signOut()
                    }
                }
                Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                    viewModel.errorMessage = nil
                }
            } message: {
                Text(viewModel.errorMessage ?? "")
            }
            .sheet(isPresented: $showDiveLogPicker) {
                DiveLogPickerView(diveLogs: diveLogs, selectedLog: $selectedDiveLog)
            }
            .fullScreenCover(item: $diveEditorSheet) { payload in
                NavigationStack {
                    DiveEditorEditorView(
                        jobId: payload.jobId,
                        image: payload.image
                    ) {
                        diveEditorSheet = nil
                    }
                }
            }
            .task {
                if content.isEmpty {
                    content = draftText
                }
                restoreDraftDiveAfterLoad = !draftDiveId.isEmpty
                await loadDiveLogs()
            }
            .onValueChange(of: content) { _, value in
                draftText = value
            }
            .onValueChange(of: selectedDiveLog?.id) { _, value in
                draftDiveId = value ?? ""
            }
        }
    }

    private var mediaAttachBar: some View {
        HStack(spacing: 8) {
            PhotosPicker(selection: $selectedPhotos, maxSelectionCount: 10, matching: .images) {
                CreatePostAttachTile(
                    title: localizationService.localizedString("photo", table: "feed"),
                    icon: "photo.on.rectangle"
                )
            }
            .disabled(selectedVideoURL != nil)
            .onValueChange(of: selectedPhotos) { _, newItems in
                Task { await loadSelectedImages(newItems) }
            }

            PhotosPicker(selection: $selectedVideoItem, matching: .videos) {
                CreatePostAttachTile(
                    title: localizationService.localizedString("video", table: "feed"),
                    icon: "video.fill"
                )
            }
            .disabled(!selectedPhotoImages.isEmpty)
            .onValueChange(of: selectedVideoItem) { _, newItem in
                Task { await loadSelectedVideo(newItem) }
            }

            Button {
                if diveLogsLoadError != nil {
                    Task { await loadDiveLogs() }
                } else if !diveLogsLoading && !diveLogs.isEmpty {
                    showDiveLogPicker = true
                }
            } label: {
                CreatePostAttachTile(
                    title: localizationService.localizedString("attachDive", table: "feed"),
                    icon: diveLogsLoading ? "arrow.triangle.2.circlepath" : "figure.open.water.swim"
                )
            }
            .disabled(diveLogsLoading)
        }
    }

    private func loadDiveLogs() async {
        guard let userId = AuthenticationService.shared.currentUser?.id else { return }
        diveLogsLoading = true
        diveLogsLoadError = nil
        defer { diveLogsLoading = false }
        do {
            diveLogs = try await NetworkService.shared.getDiveLogs(userId: userId)
            if restoreDraftDiveAfterLoad, let restored = diveLogs.first(where: { $0.id == draftDiveId }) {
                selectedDiveLog = restored
            }
            restoreDraftDiveAfterLoad = false
        } catch {
            diveLogsLoadError = NetworkError.userFacingMessage(error)
        }
    }
    
    private func loadSelectedImages(_ newItems: [PhotosPickerItem]) async {
        var images: [UIImage] = []
        for item in newItems {
            if let data = try? await item.loadTransferable(type: Data.self),
               let image = UIImage(data: data) {
                images.append(image)
            }
        }
        selectedPhotoImages = images
    }

    private func loadSelectedVideo(_ item: PhotosPickerItem?) async {
        guard let item else {
            selectedVideoURL = nil
            return
        }
        if let seconds = UnderwaterVideoPrep.durationSeconds(for: item),
           UnderwaterVideoPrep.exceedsMaxDuration(seconds) {
            selectedVideoItem = nil
            selectedVideoURL = nil
            return
        }
        do {
            guard let loaded = try await item.loadTransferable(type: PickedVideoFile.self) else {
                selectedVideoItem = nil
                selectedVideoURL = nil
                return
            }
            selectedVideoURL = loaded.url
        } catch {
            selectedVideoItem = nil
            selectedVideoURL = nil
        }
    }
    
    private func removePhoto(at index: Int) {
        selectedPhotoImages.remove(at: index)
        if index < selectedPhotos.count {
            selectedPhotos.remove(at: index)
        }
    }
    
    private func appendTag(_ tag: String) {
        if content.isEmpty {
            content = "\(tag) "
        } else if !content.contains(tag) {
            content += " \(tag)"
            if !content.hasSuffix(" ") {
                content += " "
            }
        }
    }
    
    private func clearDraft() {
        draftText = ""
        draftDiveId = ""
    }
}

private struct CreatePostAttachTile: View {
    let title: String
    let icon: String

    var body: some View {
        VStack(spacing: 6) {
            Image(systemName: icon)
                .font(.system(size: 20, weight: .medium))
            Text(title)
                .font(.caption.weight(.medium))
                .lineLimit(1)
                .minimumScaleFactor(0.75)
        }
        .foregroundStyle(.primary)
        .frame(maxWidth: .infinity)
        .padding(.vertical, 12)
        .padding(.horizontal, 4)
        .background(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(Color.secondary.opacity(0.35), lineWidth: 1)
        )
        .contentShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
    }
}

struct DiveLogPickerView: View {
    let diveLogs: [DiveLog]
    @Binding var selectedLog: DiveLog?
    @Environment(\.dismiss) var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @State private var searchText = ""
    
    var filteredLogs: [DiveLog] {
        if searchText.isEmpty {
            return diveLogs
        }
        return diveLogs.filter { log in
            log.location.name.localizedCaseInsensitiveContains(searchText) ||
            log.notes.localizedCaseInsensitiveContains(searchText)
        }
    }
    
    var body: some View {
        NavigationView {
            List {
                ForEach(filteredLogs) { log in
                    Button(action: {
                        selectedLog = log
                        dismiss()
                    }) {
                        HStack {
                            VStack(alignment: .leading) {
                                Text(log.date.formatted(date: .long, time: .omitted))
                                    .font(.headline)
                                Text(log.location.name)
                                    .font(.caption)
                                    .foregroundColor(.secondary)
                            }
                            Spacer()
                            if selectedLog?.id == log.id {
                                Image(systemName: "checkmark")
                                    .foregroundColor(.divePrimary)
                            }
                        }
                    }
                }
            }
            .navigationTitle(localizationService.localizedString("selectDiveLog", table: "feed"))
            .navigationBarTitleDisplayMode(.inline)
            .searchable(text: $searchText, prompt: localizationService.localizedString("search"))
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("ui_feed_done".localized) {
                        dismiss()
                    }
                }
            }
        }
    }
}

@MainActor
class CreatePostViewModel: ObservableObject {
    @Published var isLoading = false
    @Published var errorMessage: String?
    
    func createPost(content: String?, diveLogId: String?, photos: [UIImage], videoURL: URL? = nil) async -> Bool {
        guard AuthenticationService.shared.currentUser?.id != nil else {
            errorMessage = LocalizationService.shared.localizedString("userNotLoggedIn", table: "logbook")
            return false
        }
        
        let trimmedContent = content?.trimmingCharacters(in: .whitespacesAndNewlines)
        let hasText = !(trimmedContent?.isEmpty ?? true)
        let hasPhotos = !photos.isEmpty
        let hasVideo = videoURL != nil
        let hasDive = diveLogId != nil
        guard hasText || hasPhotos || hasVideo || hasDive else {
            errorMessage = LocalizationService.shared.localizedString("createPostNeedContent", table: "errors")
            return false
        }
        
        let inferredType: FeedPost.PostType = hasDive ? .dive : (hasVideo ? .video : (hasPhotos ? .photo : .text))
        
        isLoading = true
        
        var photoURLs: [String] = []
        if !photos.isEmpty {
            for (index, image) in photos.enumerated() {
                guard let data = Self.jpegDataForFeedUpload(from: image) else { continue }
                do {
                    let url = try await NetworkService.shared.uploadMediaImage(data, fileName: "post_\(index).jpg")
                    photoURLs.append(url)
                } catch {
                    errorMessage = NetworkError.userFacingMessage(error)
                    isLoading = false
                    return false
                }
            }
            if photoURLs.isEmpty {
                errorMessage = LocalizationService.shared.localizedString("errorPhotoProcessing", table: "imageEditing")
                isLoading = false
                return false
            }
        }

        var videoURLs: [String] = []
        if let videoURL {
            do {
                let data = try await UnderwaterVideoPrep.dataForFeedUpload(from: videoURL)
                let url = try await NetworkService.shared.uploadMediaVideo(data, fileName: "post_video.mp4")
                videoURLs.append(url)
            } catch {
                errorMessage = NetworkError.userFacingMessage(error)
                isLoading = false
                return false
            }
        }
        
        do {
            _ = try await NetworkService.shared.createFeedPost(
                type: inferredType,
                content: trimmedContent,
                diveLogId: diveLogId,
                photos: photoURLs,
                videos: videoURLs
            )
            isLoading = false
            return true
        } catch {
            errorMessage = NetworkError.userFacingMessage(error)
            isLoading = false
            return false
        }
    }

    /// Сжатие перед загрузкой в ленту (обработанные подводные кадры часто очень большие).
    private static func jpegDataForFeedUpload(from image: UIImage, maxSide: CGFloat = 2048) -> Data? {
        let m = max(image.size.width, image.size.height)
        let toDraw: UIImage
        if m > maxSide {
            let scale = maxSide / m
            let sz = CGSize(width: image.size.width * scale, height: image.size.height * scale)
            let renderer = UIGraphicsImageRenderer(size: sz)
            toDraw = renderer.image { _ in
                image.draw(in: CGRect(origin: .zero, size: sz))
            }
        } else {
            toDraw = image
        }
        return toDraw.jpegData(compressionQuality: 0.85)
    }
}
