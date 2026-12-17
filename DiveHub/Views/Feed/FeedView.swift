//
//  FeedView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import UIKit
import AVKit

struct FeedView: View {
    @StateObject private var viewModel = FeedViewModel()
    @StateObject private var localizationService = LocalizationService.shared
    @State private var showCreatePost = false
    @State private var activeHashtag: String?

    var body: some View {
        NavigationStack {
            ScrollView {
                LazyVStack(spacing: 16) {
                    // Recommendations section
                    if !viewModel.recommendations.isEmpty {
                        RecommendationsSection(recommendations: viewModel.recommendations)
                    }
                    
                    if viewModel.isLoading && viewModel.posts.isEmpty {
                        ProgressView()
                            .frame(maxWidth: .infinity, alignment: .center)
                            .padding()
                    } else if let error = viewModel.error, viewModel.posts.isEmpty {
                        VStack(spacing: 16) {
                            Image(systemName: "exclamationmark.triangle")
                                .font(.system(size: 50))
                                .foregroundColor(.orange)
                            Text(localizationService.localizedString("errorLoadingData", table: "errors"))
                                .font(.headline)
                            Text(NetworkError.userFacingMessage(error))
                                .font(.subheadline)
                                .foregroundColor(.secondary)
                                .multilineTextAlignment(.center)
                            Button(localizationService.localizedString("retry")) {
                                Task { await viewModel.loadFeed() }
                            }
                            .buttonStyle(.borderedProminent)
                        }
                        .padding()
                    } else if viewModel.posts.isEmpty {
                        VStack(spacing: 16) {
                            Image(systemName: "newspaper")
                                .font(.system(size: 50))
                                .foregroundColor(.secondary)
                            Text(localizationService.localizedString("noPostsYet", table: "feed"))
                                .font(.headline)
                                .foregroundColor(.secondary)
                            Text(localizationService.localizedString("beFirstToShare", table: "feed"))
                                .font(.subheadline)
                                .foregroundColor(.secondary)
                                .multilineTextAlignment(.center)
                            Button {
                                showCreatePost = true
                            } label: {
                                Text(localizationService.localizedString("createPost", table: "feed"))
                                    .fontWeight(.semibold)
                            }
                            .buttonStyle(.borderedProminent)
                        }
                        .padding()
                    } else {
                        ForEach(Array(viewModel.posts.enumerated()), id: \.element.id) { index, post in
                            FeedPostRow(post: post, viewModel: viewModel)
                                .onAppear {
                                    if index == viewModel.posts.count - 1 {
                                        Task { await viewModel.loadMoreFeed() }
                                    }
                                }
                        }
                        if viewModel.isLoadingMore {
                            ProgressView()
                                .frame(maxWidth: .infinity)
                                .padding()
                        }
                    }
                }
                .padding()
                .padding(.bottom, 36)
            }
            .background(Color(uiColor: .systemGroupedBackground))
            .navigationTitle(localizationService.localizedString("feed", table: "feed"))
            .diveHubNavigationChrome()
            .refreshable {
                await viewModel.loadFeed()
            }
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(action: {
                        showCreatePost = true
                    }) {
                        Image(systemName: "plus.circle.fill")
                            .font(.title3)
                    }
                }
            }
            .sheet(isPresented: $showCreatePost) {
                CreatePostView()
                    .onDisappear {
                        Task {
                            await viewModel.loadFeed()
                        }
                    }
            }
            .task {
                await viewModel.loadFeed()
                await viewModel.loadRecommendations()
            }
            .feedHashtagNavigation(activeHashtag: $activeHashtag)
        }
    }
}

struct FeedPostRow: View {
    let post: FeedPost
    @ObservedObject var viewModel: FeedViewModel
    @StateObject private var localizationService = LocalizationService.shared
    @State private var showComments = false
    @State private var showDeleteConfirm = false
    @State private var fullscreenPhotos: FullscreenImagePresentation?

    private var isOwnPost: Bool {
        guard let me = viewModel.currentUserId else { return false }
        return post.userId == me
    }
    
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            // User header
            HStack {
                if let user = post.user {
                    NavigationLink(destination: UserProfileView(userId: user.id)) {
                        HStack(spacing: 8) {
                            DiveHubUserAvatarView(avatarURL: user.avatarURL, size: 40)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(user.displayName)
                                    .font(.headline)
                                    .foregroundStyle(.primary)
                                Text(post.createdAt.formatted(date: .abbreviated, time: .shortened))
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                    .buttonStyle(PlainButtonStyle())
                }
                Spacer()
                if isOwnPost {
                    Menu {
                        Button(role: .destructive) {
                            showDeleteConfirm = true
                        } label: {
                            Label(
                                localizationService.localizedString("deletePost", table: "feed"),
                                systemImage: "trash"
                            )
                        }
                    } label: {
                        Image(systemName: "ellipsis")
                            .foregroundStyle(.secondary)
                            .frame(width: 32, height: 32)
                            .contentShape(Rectangle())
                    }
                }
            }
            
            // Post content
            if let content = post.content {
                FeedPostContentText(content: content)
            }
            
            // Dive log preview
            if let diveLog = post.diveLog {
                NavigationLink(destination: DiveLogDetailView(log: diveLog)) {
                    DiveLogPostPreview(diveLog: diveLog)
                }
                .buttonStyle(.plain)
            }
            
            // Photos
            if !post.photos.isEmpty {
                TabView {
                    ForEach(Array(post.photos.enumerated()), id: \.offset) { index, photoURL in
                        RemoteImageView(urlString: photoURL, displayMode: .fill)
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                            .clipped()
                            .onTapOpenFullscreen {
                                fullscreenPhotos = .remote(post.photos, startAt: index)
                            }
                    }
                }
                .frame(height: 300)
                .tabViewStyle(.page)
            }

            // Videos
            if !post.videos.isEmpty {
                TabView {
                    ForEach(post.videos, id: \.self) { videoURL in
                        FeedPostVideoPlayer(urlString: videoURL)
                    }
                }
                .frame(height: 300)
                .tabViewStyle(.page)
            }
            
            // Actions
            HStack(spacing: 24) {
                Button(action: {
                    Task {
                        await viewModel.toggleLike(postId: post.id)
                    }
                }) {
                    HStack(spacing: 4) {
                        Image(systemName: post.isLiked == true ? "heart.fill" : "heart")
                            .foregroundStyle(post.isLiked == true ? Color.red : Color.primary)
                        Text("\(post.likes)")
                            .font(.caption)
                            .foregroundStyle(.primary)
                    }
                }
                
                Button(action: {
                    showComments = true
                }) {
                    HStack(spacing: 4) {
                        Image(systemName: "bubble.right")
                        Text("\(post.comments)")
                            .font(.caption)
                    }
                    .foregroundStyle(.primary)
                }
                
                Spacer()
            }
        }
        .padding()
        .background(Color(uiColor: .secondarySystemGroupedBackground))
        .cornerRadius(12)
        .sheet(isPresented: $showComments) {
            PostCommentsView(postId: post.id)
        }
        .fullscreenImageCover($fullscreenPhotos)
        .confirmationDialog(
            localizationService.localizedString("deletePost", table: "feed"),
            isPresented: $showDeleteConfirm,
            titleVisibility: .visible
        ) {
            Button(
                localizationService.localizedString("deletePost", table: "feed"),
                role: .destructive
            ) {
                Task { await viewModel.deletePost(postId: post.id) }
            }
            Button(localizationService.localizedString("cancel", table: "common"), role: .cancel) {}
        } message: {
            Text(localizationService.localizedString("deletePostConfirm", table: "feed"))
        }
    }
}

struct DiveLogPostPreview: View {
    let diveLog: DiveLog
    @StateObject private var settingsService = SettingsService.shared
    @StateObject private var localizationService = LocalizationService.shared
    
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                DiveHubLogoMark(color: .divePrimary)
                    .aspectRatio(1, contentMode: .fit)
                    .frame(width: 22, height: 22)
                Text(localizationService.localizedString("diveLog", table: "feed"))
                    .font(.headline)
                    .foregroundStyle(.primary)
                Spacer()
                Text(diveLog.date.formatted(date: .abbreviated, time: .omitted))
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            
            HStack(spacing: 16) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(localizationService.localizedString("maxDepth", table: "feed"))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Text(formatDepth(diveLog.maxDepth))
                        .font(.headline)
                        .foregroundStyle(.primary)
                }
                
                VStack(alignment: .leading, spacing: 4) {
                    Text(localizationService.localizedString("bottomTime", table: "feed"))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Text(formatBottomTime(diveLog.bottomTime))
                        .font(.headline)
                        .foregroundStyle(.primary)
                }
                
                if !diveLog.fishSpecies.isEmpty {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(localizationService.localizedString("fish", table: "feed"))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                        Text("\(diveLog.fishSpecies.count)")
                            .font(.headline)
                            .foregroundStyle(.primary)
                    }
                }
            }
        }
        .padding()
        .background(Color(uiColor: .tertiarySystemGroupedBackground))
        .cornerRadius(8)
    }
    
    private func formatDepth(_ meters: Double) -> String {
        guard meters.isFinite, meters >= 0, meters <= 500 else {
            return "—"
        }
        if settingsService.measurementUnits.depth == .feet {
            let feet = Int(meters.metersToFeet())
            return "\(feet)ft"
        }
        return "\(Int(meters))m"
    }

    private func formatBottomTime(_ minutes: Int) -> String {
        guard minutes >= 0, minutes <= 24 * 60 else {
            return "—"
        }
        return "\(minutes) min"
    }
}

struct PostCommentsView: View {
    let postId: String
    @StateObject private var viewModel = FeedViewModel()
    @StateObject private var localizationService = LocalizationService.shared
    @Environment(\.dismiss) var dismiss
    @State private var commentText = ""
    @State private var isPosting = false
    
    var body: some View {
        NavigationStack {
            VStack {
                List {
                    ForEach(viewModel.comments) { comment in
                        CommentRow(comment: comment)
                    }
                }
                
                if let error = viewModel.error {
                    Text(NetworkError.userFacingMessage(error))
                        .font(.caption)
                        .foregroundColor(.red)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal)
                }
                
                HStack {
                    TextField(localizationService.localizedString("addComment", table: "feed"), text: $commentText)
                        .textFieldStyle(RoundedBorderTextFieldStyle())
                    Button(localizationService.localizedString("post", table: "feed")) {
                        Task {
                            guard !isPosting else { return }
                            isPosting = true
                            viewModel.error = nil
                            let posted = await viewModel.addComment(postId: postId, content: commentText)
                            if posted {
                                commentText = ""
                            }
                            isPosting = false
                        }
                    }
                    .disabled(commentText.isEmpty || isPosting)
                }
                .padding()
            }
            .navigationTitle(localizationService.localizedString("comments", table: "feed"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("ui_feed_done".localized) {
                        dismiss()
                    }
                }
            }
            .task {
                await viewModel.loadComments(postId: postId)
            }
        }
    }
}

struct CommentRow: View {
    let comment: FeedComment
    
    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            if comment.user != nil {
                DiveHubUserAvatarView(avatarURL: comment.user?.avatarURL, size: 32)
            }
            
            VStack(alignment: .leading, spacing: 4) {
                if let user = comment.user {
                    Text(user.displayName)
                        .font(.caption)
                        .fontWeight(.semibold)
                }
                FeedPostContentText(content: comment.content)
                Text(comment.createdAt.formatted(date: .abbreviated, time: .shortened))
                    .font(.caption2)
                    .foregroundColor(.secondary)
            }
            
            Spacer()
        }
    }
}

struct RecommendationsSection: View {
    let recommendations: [FeedRecommendation]
    @StateObject private var localizationService = LocalizationService.shared
    
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(localizationService.localizedString("recommendations", table: "feed"))
                .font(.headline)
                .foregroundStyle(.primary)
                .padding(.horizontal)
            
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 12) {
                    ForEach(recommendations) { recommendation in
                        RecommendationCard(recommendation: recommendation)
                    }
                }
                .padding(.horizontal)
            }
        }
    }
}

struct FeedPostVideoPlayer: View {
    let urlString: String
    @State private var player: AVPlayer?
    @State private var failed = false

    private var resolvedURL: URL? {
        guard let full = NetworkService.shared.fullImageURL(from: urlString) else { return nil }
        return URL(string: full)
    }

    var body: some View {
        ZStack {
            Color.black.opacity(0.92)
            if failed {
                VStack(spacing: 8) {
                    Image(systemName: "play.slash")
                        .font(.title)
                        .foregroundStyle(.secondary)
                    Text("ui_feed_video_unavailable".localized)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                }
                .padding()
            } else if let player {
                VideoPlayer(player: player)
            } else {
                ProgressView()
            }
        }
        .aspectRatio(16 / 9, contentMode: .fit)
        .clipShape(RoundedRectangle(cornerRadius: 10))
        .task(id: urlString) {
            await loadPlayer()
        }
        .onDisappear {
            player?.pause()
            player = nil
        }
    }

    @MainActor
    private func loadPlayer() async {
        failed = false
        player?.pause()
        player = nil
        guard let url = resolvedURL else {
            failed = true
            return
        }
        let item = AVPlayerItem(url: url)
        let p = AVPlayer(playerItem: item)
        player = p
        for _ in 0..<30 {
            try? await Task.sleep(nanoseconds: 200_000_000)
            if item.status == .failed {
                failed = true
                player = nil
                return
            }
            if item.status == .readyToPlay {
                return
            }
        }
    }
}

struct RecommendationCard: View {
    let recommendation: FeedRecommendation
    
    var iconName: String {
        switch recommendation.type {
        case .location:
            return "location.fill"
        case .friend:
            return "person.2.fill"
        case .diveSite:
            return "divehub.logo"
        }
    }
    
    var body: some View {
        Button(action: recommendation.action) {
            VStack(alignment: .leading, spacing: 8) {
                DiveHubSystemIcon(name: iconName, color: .divePrimary, size: 26)
                
                Text(recommendation.title)
                    .font(.subheadline)
                    .fontWeight(.semibold)
                    .foregroundStyle(.primary)
                    .multilineTextAlignment(.leading)
                    .lineLimit(2)
                    .minimumScaleFactor(0.85)
                
                Text(recommendation.description)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.leading)
                    .lineLimit(3)
                    .minimumScaleFactor(0.9)
            }
            .padding(12)
            .frame(width: 220, alignment: .leading)
            .background(Color(uiColor: .secondarySystemGroupedBackground))
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(Color.primary.opacity(0.08), lineWidth: 1)
            )
        }
        .buttonStyle(PlainButtonStyle())
    }
}
