//
//  AchievementsView.swift
//  DiveHub
//

import SwiftUI
import Combine

struct AchievementsView: View {
    @StateObject private var viewModel = AchievementsViewModel()
    @StateObject private var localizationService = LocalizationService.shared
    @ObservedObject private var refreshService = AchievementRefreshService.shared
    @State private var selected: Achievement?
    @State private var isRetryingSync = false

    var body: some View {
        ScrollView {
            VStack(spacing: 24) {
                VStack(spacing: 16) {
                    Text("\(viewModel.unlockedCount) / \(viewModel.totalCount) \(localizationService.localizedString("achievements"))")
                        .font(.title2)
                        .fontWeight(.bold)

                    ProgressView(
                        value: Double(viewModel.unlockedCount),
                        total: Double(max(viewModel.totalCount, 1))
                    )
                    .progressViewStyle(LinearProgressViewStyle(tint: .divePrimary))
                }
                .padding()
                .cardStyle()
                .padding(.horizontal)

                if let friendsErr = refreshService.friendsLoadError, !friendsErr.isEmpty {
                    Text(friendsErr)
                        .font(.caption)
                        .foregroundStyle(.orange)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal)
                }

                let achScope = AchievementPersistence.scopeKey(
                    userId: AuthenticationService.shared.currentUser?.id
                )
                if refreshService.serverSyncError != nil
                    || AchievementPersistence.isServerSyncPending(scopeKey: achScope) {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(
                            refreshService.serverSyncError
                                ?? localizationService.localizedString("achievementsServerSyncFailed")
                        )
                        .font(.caption)
                        .foregroundStyle(.primary)
                        Button {
                            Task {
                                isRetryingSync = true
                                await refreshService.retryServerSync()
                                isRetryingSync = false
                            }
                        } label: {
                            HStack {
                                if isRetryingSync { ProgressView().scaleEffect(0.8) }
                                Text(localizationService.localizedString("achievementsServerSyncRetry"))
                                    .font(.caption.weight(.semibold))
                            }
                        }
                        .disabled(isRetryingSync)
                    }
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color.orange.opacity(0.12))
                    .cornerRadius(10)
                    .padding(.horizontal)
                }

                if viewModel.isLoading && viewModel.achievements.isEmpty {
                    ProgressView()
                        .padding(.top, 40)
                } else {
                    LazyVGrid(
                        columns: [
                            GridItem(.flexible()),
                            GridItem(.flexible()),
                            GridItem(.flexible()),
                        ],
                        spacing: 16
                    ) {
                        ForEach(viewModel.achievements) { achievement in
                            Button {
                                selected = achievement
                            } label: {
                                AchievementCard(achievement: achievement)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal)
                }
            }
            .padding(.vertical)
        }
        .navigationTitle("ui_achievements_achievements".localized)
        .diveHubNavigationChrome()
        .task {
            await viewModel.loadAchievements()
        }
        .refreshable {
            await viewModel.loadAchievements()
        }
        .sheet(item: $selected) { achievement in
            AchievementDetailSheet(achievement: achievement)
        }
    }
}

struct AchievementCard: View {
    let achievement: Achievement
    private var unlocked: Bool { achievement.unlockedAt != nil }

    var body: some View {
        VStack(spacing: 8) {
            DiveHubSystemIcon(
                name: achievement.iconName,
                color: unlocked ? .diveAccent : .gray.opacity(0.35),
                size: 36
            )
            .frame(width: 56, height: 56)

            Text(achievement.title)
                .font(.caption)
                .fontWeight(.semibold)
                .multilineTextAlignment(.center)
                .lineLimit(2)
                .foregroundStyle(.primary)

            if !unlocked, let text = achievement.progressText, !text.isEmpty {
                Text(text)
                    .font(.caption2)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                    .lineLimit(2)
            }

            if !unlocked, let frac = achievement.progressFraction {
                ProgressView(value: frac)
                    .progressViewStyle(LinearProgressViewStyle(tint: .divePrimary))
                    .scaleEffect(x: 1, y: 0.7, anchor: .center)
            }
        }
        .frame(maxWidth: .infinity, minHeight: 120)
        .padding(10)
        .background(unlocked ? Color.diveAccent.opacity(0.12) : Color(.systemGray6))
        .cornerRadius(12)
        .overlay(
            RoundedRectangle(cornerRadius: 12)
                .stroke(unlocked ? Color.diveAccent : Color.clear, lineWidth: 2)
        )
    }
}

struct AchievementDetailSheet: View {
    let achievement: Achievement
    @Environment(\.dismiss) private var dismiss

    private var unlocked: Bool { achievement.unlockedAt != nil }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 20) {
                    DiveHubSystemIcon(
                        name: achievement.iconName,
                        color: unlocked ? .diveAccent : .gray,
                        size: 64
                    )
                    .padding(.top, 8)

                    Text(achievement.title)
                        .font(.title2.bold())
                        .multilineTextAlignment(.center)

                    Text(achievement.description)
                        .font(.body)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal)

                    if unlocked, let at = achievement.unlockedAt {
                        Text(at.formatted(date: .abbreviated, time: .omitted))
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    } else if let text = achievement.progressText {
                        VStack(spacing: 8) {
                            if let frac = achievement.progressFraction {
                                ProgressView(value: frac)
                                    .progressViewStyle(LinearProgressViewStyle(tint: .divePrimary))
                                    .padding(.horizontal, 40)
                            }
                            Text(text)
                                .font(.subheadline.weight(.medium))
                        }
                    }
                }
                .frame(maxWidth: .infinity)
                .padding()
            }
            .navigationTitle("ui_achievements_achievements".localized)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("ui_close".localized) { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

struct AchievementUnlockOverlay: View {
    @ObservedObject var presenter = AchievementUnlockPresenter.shared

    var body: some View {
        if let a = presenter.current {
            ZStack {
                Color.black.opacity(0.45)
                    .ignoresSafeArea()
                    .onTapGesture { presenter.dismissCurrent() }

                VStack(spacing: 16) {
                    Text(LocalizationService.shared.localizedString("achievementUnlocked", table: "common"))
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.secondary)
                        .textCase(.uppercase)

                    DiveHubSystemIcon(name: a.iconName, color: .diveAccent, size: 56)

                    Text(a.title)
                        .font(.title3.bold())
                        .multilineTextAlignment(.center)

                    Text(a.description)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)

                    Button {
                        presenter.dismissCurrent()
                    } label: {
                        Text(LocalizationService.shared.localizedString("achievementAwesome", table: "common"))
                            .font(.headline)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(.divePrimary)
                }
                .padding(24)
                .frame(maxWidth: 320)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                .shadow(color: .black.opacity(0.25), radius: 24, y: 8)
                .padding(24)
                .transition(.scale.combined(with: .opacity))
            }
            .animation(.spring(response: 0.35, dampingFraction: 0.85), value: a.id)
        }
    }
}

@MainActor
class AchievementsViewModel: ObservableObject {
    @Published var achievements: [Achievement] = []
    @Published var isLoading = false

    var unlockedCount: Int {
        achievements.filter { $0.unlockedAt != nil }.count
    }

    var totalCount: Int {
        achievements.count
    }

    func loadAchievements() async {
        isLoading = true
        defer { isLoading = false }
        achievements = await AchievementRefreshService.shared.reevaluate(showPopups: false)
    }
}

#Preview {
    NavigationStack {
        AchievementsView()
    }
}
