//
//  DiveEditorAppGallerySheet.swift
//  DiveHub
//

import SwiftUI
import UIKit

/// Photos already attached to dive logs (URLs) + recent Dive Editor exports.
struct DiveEditorAppGallerySheet: View {
    @Environment(\.dismiss) private var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var logbook = LogbookViewModel()
    @State private var errorMessage: String?
    @State private var showError = false
    @State private var loadingURL: URL?
    var onPick: (UIImage) -> Void

    private var remotePhotoURLs: [URL] {
        logbook.diveLogs.flatMap(\.photos).compactMap { path -> URL? in
            if path.hasPrefix("http") { return URL(string: path) }
            return URL(string: NetworkService.shared.baseURL + (path.hasPrefix("/") ? path : "/" + path))
        }
    }

    var body: some View {
        NavigationStack {
            List {
                Section(localizationService.localizedString("diveEditorAppGalleryLogPhotos", table: "imageEditing")) {
                    if remotePhotoURLs.isEmpty {
                        Text(localizationService.localizedString("diveEditorNoLogPhotos", table: "imageEditing"))
                            .foregroundColor(.secondary)
                    } else {
                        ForEach(Array(remotePhotoURLs.enumerated()), id: \.offset) { _, url in
                            Button {
                                Task { await loadRemote(url) }
                            } label: {
                                HStack {
                                    AsyncImage(url: url) { phase in
                                        switch phase {
                                        case .success(let i):
                                            i.resizable().scaledToFill()
                                        default:
                                            Color.gray.opacity(0.2)
                                        }
                                    }
                                    .frame(width: 56, height: 56)
                                    .clipped()
                                    .cornerRadius(8)
                                    Text(url.lastPathComponent)
                                        .lineLimit(1)
                                        .foregroundColor(.primary)
                                    if loadingURL == url {
                                        Spacer()
                                        ProgressView()
                                    }
                                }
                            }
                            .disabled(loadingURL != nil)
                        }
                    }
                }
            }
            .navigationTitle(localizationService.localizedString("diveEditorAppGallery", table: "imageEditing"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(localizationService.localizedString("cancel", table: "common")) { dismiss() }
                }
            }
            .alert(localizationService.localizedString("error", table: "common"), isPresented: $showError) {
                Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                    showError = false
                }
            } message: {
                Text(errorMessage ?? "")
            }
            .task {
                await logbook.loadLogs()
            }
        }
    }

    private func loadRemote(_ url: URL) async {
        await MainActor.run { loadingURL = url }
        defer {
            Task { @MainActor in loadingURL = nil }
        }
        do {
            let (data, _) = try await URLSession.shared.data(from: url)
            guard let img = UIImage(data: data) else {
                await MainActor.run {
                    errorMessage = localizationService.localizedString("errorPhotoProcessing", table: "imageEditing")
                    showError = true
                }
                return
            }
            await MainActor.run {
                DiveEditorAnalyticsService.shared.track(.photoSelected, fileType: "app_gallery_url")
                onPick(img)
                dismiss()
            }
        } catch {
            await MainActor.run {
                errorMessage = NetworkError.userFacingMessage(error)
                showError = true
            }
        }
    }
}
