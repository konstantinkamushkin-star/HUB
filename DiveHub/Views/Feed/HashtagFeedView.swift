//
//  HashtagFeedView.swift
//  DiveHub
//

import SwiftUI

struct HashtagFeedView: View {
    let hashtag: String
    @StateObject private var viewModel = FeedViewModel()
    @StateObject private var localizationService = LocalizationService.shared

    private var displayTag: String {
        let n = FeedHashtagParser.normalize(hashtag)
        return n.isEmpty ? hashtag : "#\(n)"
    }

    var body: some View {
        ScrollView {
            LazyVStack(spacing: 16) {
                if viewModel.isLoading && viewModel.posts.isEmpty {
                    ProgressView()
                        .frame(maxWidth: .infinity)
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
                            Task { await viewModel.loadHashtagFeed(hashtag: hashtag) }
                        }
                        .buttonStyle(.borderedProminent)
                    }
                    .padding()
                } else if viewModel.posts.isEmpty {
                    VStack(spacing: 12) {
                        Image(systemName: "number")
                            .font(.system(size: 44))
                            .foregroundColor(.secondary)
                        Text(localizationService.localizedString("noPostsForHashtag", table: "feed"))
                            .font(.subheadline)
                            .foregroundColor(.secondary)
                            .multilineTextAlignment(.center)
                    }
                    .padding()
                } else {
                    if let error = viewModel.error {
                        Text(NetworkError.userFacingMessage(error))
                            .font(.caption)
                            .foregroundColor(.red)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    ForEach(Array(viewModel.posts.enumerated()), id: \.element.id) { index, post in
                        FeedPostRow(post: post, viewModel: viewModel)
                            .onAppear {
                                if index == viewModel.posts.count - 1 {
                                    Task { await viewModel.loadMoreHashtagFeed() }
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
        }
        .background(Color(uiColor: .systemGroupedBackground))
        .navigationTitle(displayTag)
        .navigationBarTitleDisplayMode(.inline)
        .refreshable {
            await viewModel.loadHashtagFeed(hashtag: hashtag)
        }
        .task {
            await viewModel.loadHashtagFeed(hashtag: hashtag)
        }
    }
}
