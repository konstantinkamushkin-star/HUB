//
//  UserProfileView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI

struct UserProfileView: View {
    let userId: String
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var feedViewModel = FeedViewModel()
    @State private var user: User?
    @State private var isLoading = true
    @State private var errorMessage: String?
    @State private var friendIds: Set<String> = []
    @State private var chatSheetConversation: ChatConversation?
    @State private var openChatAlertMessage: String?
    @State private var activeHashtag: String?
    @State private var profileSummary: UserProfileSummary?
    @State private var friendCertifications: [Certification] = []
    @State private var showUnfriendConfirm = false
    @State private var unfriendErrorMessage: String?
    
    private var canMessageFriend: Bool {
        guard let me = AuthenticationService.shared.currentUser?.id else { return false }
        return me != userId && friendIds.contains(userId)
    }

    private var canUnfriend: Bool {
        guard let me = AuthenticationService.shared.currentUser?.id else { return false }
        return me != userId && (friendIds.contains(userId) || profileSummary?.isFriend == true)
    }
    
    var body: some View {
        ScrollView {
            if isLoading && user == nil {
                ProgressView()
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding()
            } else if let errorMessage = errorMessage, user == nil {
                Text("\("ui_label_error".localized): \(errorMessage)")
                    .foregroundColor(.red)
                    .padding()
            } else if let user = user {
                VStack(alignment: .leading, spacing: 16) {
                    ProfileHeaderView(user: user)
                    
                    friendDivingSection

                    Divider()
                    
                    Text(localizationService.localizedString("feed", table: "feed"))
                        .font(.headline)
                        .padding(.horizontal)
                    
                    if feedViewModel.isLoading && feedViewModel.posts.isEmpty {
                        ProgressView()
                            .frame(maxWidth: .infinity)
                            .padding()
                    } else if feedViewModel.posts.isEmpty {
                        Text(
                            feedViewModel.error != nil
                                ? localizationService.localizedString("profileFeedPrivate", table: "feed")
                                : localizationService.localizedString("noPostsYet", table: "feed")
                        )
                            .font(.subheadline)
                            .foregroundColor(.secondary)
                            .padding(.horizontal)
                    } else {
                        LazyVStack(spacing: 12) {
                            ForEach(Array(feedViewModel.posts.enumerated()), id: \.element.id) { index, post in
                                FeedPostRow(post: post, viewModel: feedViewModel)
                                    .onAppear {
                                        if index == feedViewModel.posts.count - 1 {
                                            Task { await feedViewModel.loadMoreProfileFeed() }
                                        }
                                    }
                            }
                            if feedViewModel.isLoadingMore {
                                ProgressView()
                                    .frame(maxWidth: .infinity)
                                    .padding()
                            }
                        }
                        .padding(.horizontal)
                    }
                }
            }
        }
        .navigationTitle(user?.displayName ?? "profile".localized)
        .navigationBarTitleDisplayMode(.inline)
        .feedHashtagNavigation(activeHashtag: $activeHashtag)
        .toolbar {
            ToolbarItemGroup(placement: .navigationBarTrailing) {
                if canMessageFriend {
                    Button {
                        Task { await openChatWithUser() }
                    } label: {
                        Image(systemName: "message.fill")
                    }
                }
                if canUnfriend {
                    Button(role: .destructive) {
                        showUnfriendConfirm = true
                    } label: {
                        Image(systemName: "person.badge.minus")
                    }
                    .accessibilityLabel(localizationService.localizedString("unfriend", table: "social"))
                }
            }
        }
        .sheet(item: $chatSheetConversation) { conversation in
            NavigationStack {
                ChatDetailView(conversation: conversation)
            }
        }
        .confirmationDialog(
            localizationService.localizedString("unfriend", table: "social"),
            isPresented: $showUnfriendConfirm,
            titleVisibility: .visible
        ) {
            Button(localizationService.localizedString("unfriend", table: "social"), role: .destructive) {
                Task { await unfriendUser() }
            }
            Button(localizationService.localizedString("cancel", table: "common"), role: .cancel) {}
        } message: {
            Text(localizationService.localizedString("unfriendConfirm", table: "social"))
        }
        .alert(
            localizationService.localizedString("error", table: "common"),
            isPresented: Binding(
                get: { openChatAlertMessage != nil },
                set: { if !$0 { openChatAlertMessage = nil } }
            ),
            actions: {
                Button("ok".localized, role: .cancel) { openChatAlertMessage = nil }
            },
            message: { Text(openChatAlertMessage ?? "") }
        )
        .alert(
            localizationService.localizedString("error", table: "common"),
            isPresented: Binding(
                get: { unfriendErrorMessage != nil },
                set: { if !$0 { unfriendErrorMessage = nil } }
            ),
            actions: {
                Button("ok".localized, role: .cancel) { unfriendErrorMessage = nil }
            },
            message: { Text(unfriendErrorMessage ?? "") }
        )
        .task {
            await loadUser()
            if user != nil {
                await loadFriendIds()
                await loadProfileSummary()
                await feedViewModel.loadProfileFeed(userId: userId)
            }
        }
    }

    @ViewBuilder
    private var friendDivingSection: some View {
        if let summary = profileSummary {
            VStack(alignment: .leading, spacing: 12) {
                Text(localizationService.localizedString("statistics"))
                    .font(.headline)

                if let city = summary.city, !city.isEmpty {
                    Label(city, systemImage: "mappin.and.ellipse")
                        .font(.subheadline)
                        .foregroundColor(.secondary)
                }

                if let level = summary.certificationLevel, !level.isEmpty {
                    HStack(alignment: .firstTextBaseline) {
                        Text(localizationService.localizedString("profileOnboardingCertLevel", table: "onboarding"))
                            .foregroundColor(.secondary)
                        Spacer(minLength: 12)
                        Text(DiverProfileCatalogLabels.certificationLevelLabel(for: level))
                            .fontWeight(.semibold)
                            .multilineTextAlignment(.trailing)
                    }
                }

                if let agencies = summary.certifyingAgencies, !agencies.isEmpty {
                    Text(agencies.joined(separator: ", "))
                        .font(.caption)
                        .foregroundColor(.secondary)
                }

                if let total = summary.totalDives {
                    HStack {
                        Text("ui_profile_total_dives".localized)
                            .foregroundColor(.secondary)
                        Spacer()
                        Text("\(total)").fontWeight(.semibold)
                    }
                }

                if let deepest = summary.deepestDiveMeters {
                    HStack {
                        Text("ui_profile_max_depth".localized)
                            .foregroundColor(.secondary)
                        Spacer()
                        Text(String(format: "%.0f m", deepest)).fontWeight(.semibold)
                    }
                }

                if let sites = summary.uniqueDiveSitesCount {
                    HStack {
                        Text("ui_profile_unique_sites".localized)
                            .foregroundColor(.secondary)
                        Spacer()
                        Text("\(sites)").fontWeight(.semibold)
                    }
                }

                if let countries = summary.countriesDived, !countries.isEmpty {
                    Text("ui_profile_countries_dived".localized)
                        .font(.subheadline)
                        .foregroundColor(.secondary)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack {
                            ForEach(countries, id: \.self) { code in
                                Text(code)
                                    .font(.caption.weight(.medium))
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 6)
                                    .background(Color(.secondarySystemFill))
                                    .clipShape(Capsule())
                            }
                        }
                    }
                }

                if !friendCertifications.isEmpty {
                    Text(localizationService.localizedString("certifications", table: "common"))
                        .font(.subheadline)
                        .foregroundColor(.secondary)
                    ForEach(friendCertifications) { cert in
                        HStack(alignment: .firstTextBaseline) {
                            Text(cert.organization)
                            Spacer(minLength: 12)
                            Text(DiverProfileCatalogLabels.certificationLevelLabel(for: cert.level))
                                .fontWeight(.medium)
                                .multilineTextAlignment(.trailing)
                        }
                        .font(.caption)
                    }
                }
            }
            .padding(.horizontal)
        } else if let totalDives = user?.totalDives {
            VStack(alignment: .leading, spacing: 12) {
                Text(localizationService.localizedString("statistics"))
                    .font(.headline)
                HStack {
                    Text("ui_profile_total_dives".localized)
                        .foregroundColor(.secondary)
                    Spacer()
                    Text("\(totalDives)")
                        .fontWeight(.semibold)
                }
            }
            .padding(.horizontal)
        }
    }
    
    private func loadUser() async {
        isLoading = true
        errorMessage = nil
        do {
            user = try await NetworkService.shared.getUser(userId: userId)
        } catch {
            errorMessage = NetworkError.userFacingMessage(error)
        }
        isLoading = false
    }
    
    private func loadFriendIds() async {
        do {
            let friends = try await NetworkService.shared.getFriends()
            friendIds = Set(friends.map(\.id))
        } catch {
            friendIds = []
        }
    }

    private func loadProfileSummary() async {
        do {
            profileSummary = try await NetworkService.shared.getUserProfileSummary(userId: userId)
            if profileSummary?.certificationLevel != nil {
                friendCertifications = try await NetworkService.shared.getCertificationsForUser(userId: userId)
            } else {
                friendCertifications = []
            }
        } catch {
            profileSummary = nil
            friendCertifications = []
        }
    }
    
    private func openChatWithUser() async {
        do {
            let conv = try await NetworkService.shared.openChatConversation(
                peerType: "user",
                peerId: userId
            )
            chatSheetConversation = conv
        } catch {
            openChatAlertMessage = NetworkError.userFacingMessage(error)
        }
    }

    private func unfriendUser() async {
        do {
            try await NetworkService.shared.unfriend(userId: userId)
            friendIds.remove(userId)
            if var summary = profileSummary {
                summary = UserProfileSummary(
                    userId: summary.userId,
                    isFriend: false,
                    username: summary.username,
                    city: summary.city,
                    totalDives: summary.totalDives,
                    certificationLevel: summary.certificationLevel,
                    certifyingAgencies: summary.certifyingAgencies,
                    countriesDived: summary.countriesDived,
                    uniqueDiveSitesCount: summary.uniqueDiveSitesCount,
                    deepestDiveMeters: summary.deepestDiveMeters
                )
                profileSummary = summary
            }
        } catch {
            unfriendErrorMessage = NetworkError.userFacingMessage(error)
        }
    }
}
