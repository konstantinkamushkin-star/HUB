//
//  PostProcessedVideoSheet.swift
//  DiveHub
//

import AVKit
import SwiftUI

struct PostProcessedVideoSheet: View {
    let videoURL: URL
    var onPosted: () -> Void

    @Environment(\.dismiss) private var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var viewModel = CreatePostViewModel()
    @State private var caption = ""

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    VideoPlayer(player: AVPlayer(url: videoURL))
                        .aspectRatio(16 / 9, contentMode: .fit)
                        .clipShape(RoundedRectangle(cornerRadius: 12))

                    TextField(
                        localizationService.localizedString("postProcessedCaptionPlaceholder", table: "imageEditing"),
                        text: $caption,
                        axis: .vertical
                    )
                    .lineLimit(3...6)
                    .textFieldStyle(.roundedBorder)
                }
                .padding()
            }
            .background(Color.diveBackground)
            .navigationTitle(localizationService.localizedString("shareToFeed", table: "logbook"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(localizationService.localizedString("cancel", table: "common")) {
                        dismiss()
                    }
                    .disabled(viewModel.isLoading)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(localizationService.localizedString("post", table: "feed")) {
                        Task { await submit() }
                    }
                    .fontWeight(.semibold)
                    .disabled(viewModel.isLoading)
                }
            }
            .overlay {
                if viewModel.isLoading {
                    ZStack {
                        Color.black.opacity(0.25).ignoresSafeArea()
                        ProgressView()
                            .scaleEffect(1.2)
                    }
                }
            }
            .alert(localizationService.localizedString("error", table: "common"), isPresented: Binding(
                get: { viewModel.errorMessage != nil },
                set: { if !$0 { viewModel.errorMessage = nil } }
            )) {
                Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                    viewModel.errorMessage = nil
                }
            } message: {
                Text(viewModel.errorMessage ?? "")
            }
        }
    }

    private func submit() async {
        let text = caption.trimmingCharacters(in: .whitespacesAndNewlines)
        let ok = await viewModel.createPost(
            content: text.isEmpty ? nil : text,
            diveLogId: nil,
            photos: [],
            videoURL: videoURL
        )
        if ok {
            onPosted()
            dismiss()
        }
    }
}
