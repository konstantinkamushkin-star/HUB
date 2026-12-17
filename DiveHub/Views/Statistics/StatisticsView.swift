//
//  StatisticsView.swift
//  DiveHub
//

import SwiftUI
import Combine

struct StatisticsView: View {
    @StateObject private var viewModel = StatisticsViewModel()
    @StateObject private var localizationService = LocalizationService.shared

    var body: some View {
        ScrollView {
            VStack(spacing: 24) {
                HStack(spacing: 16) {
                    StatCard(
                        title: localizationService.localizedString("totalDives", table: "logbook"),
                        value: "\(viewModel.statistics.totalDives)",
                        icon: "divehub.logo",
                        color: .blue
                    )
                    StatCard(
                        title: localizationService.localizedString("bottomTime", table: "logbook"),
                        value: formatBottomTime(viewModel.statistics.totalBottomTime),
                        icon: "clock",
                        color: .green
                    )
                }
                .padding(.horizontal)

                HStack(spacing: 16) {
                    StatCard(
                        title: localizationService.localizedString("deepest", table: "logbook"),
                        value: "\(Int(viewModel.statistics.deepestDive))m",
                        icon: "arrow.down",
                        color: .purple
                    )
                    StatCard(
                        title: localizationService.localizedString("duration", table: "courses"),
                        value: "\(viewModel.statistics.longestDive)min",
                        icon: "timer",
                        color: .orange
                    )
                }
                .padding(.horizontal)

                VStack(alignment: .leading, spacing: 16) {
                    Text("ui_statistics_dives_by_month".localized)
                        .font(.headline)
                        .padding(.horizontal)

                    if viewModel.statistics.diveByMonth.isEmpty {
                        Text(localizationService.localizedString("noDivesLogged", table: "logbook"))
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding()
                            .cardStyle()
                            .padding(.horizontal)
                    } else {
                        VStack(spacing: 8) {
                            ForEach(Array(viewModel.statistics.diveByMonth.keys.sorted()), id: \.self) { month in
                                HStack {
                                    Text(month)
                                        .font(.caption)
                                        .frame(width: 80, alignment: .leading)

                                    GeometryReader { geometry in
                                        let maxVal = max(viewModel.statistics.diveByMonth.values.max() ?? 1, 1)
                                        let count = viewModel.statistics.diveByMonth[month] ?? 0
                                        Rectangle()
                                            .fill(Color.divePrimary)
                                            .frame(
                                                width: geometry.size.width * CGFloat(count) / CGFloat(maxVal)
                                            )
                                    }
                                    .frame(height: 20)

                                    Text("\(viewModel.statistics.diveByMonth[month] ?? 0)")
                                        .font(.caption)
                                        .frame(width: 30, alignment: .trailing)
                                }
                            }
                        }
                        .padding()
                        .cardStyle()
                        .padding(.horizontal)
                    }
                }

                if !viewModel.statistics.milestones.isEmpty {
                    VStack(alignment: .leading, spacing: 12) {
                        Text("ui_statistics_recent_milestones".localized)
                            .font(.headline)
                            .padding(.horizontal)

                        ForEach(viewModel.statistics.milestones.prefix(5)) { milestone in
                            MilestoneRow(milestone: milestone)
                        }
                        .padding(.horizontal)
                    }
                }
            }
            .padding(.vertical)
        }
        .navigationTitle("ui_statistics_statistics".localized)
        .diveHubNavigationChrome()
        .task {
            await viewModel.loadStatistics()
        }
        .refreshable {
            await viewModel.loadStatistics()
        }
    }

    private func formatBottomTime(_ minutes: Int) -> String {
        let h = minutes / 60
        let m = minutes % 60
        if h > 0 {
            return "\(h)h \(m)m"
        }
        return "\(m)m"
    }
}

struct StatCard: View {
    let title: String
    let value: String
    let icon: String
    let color: Color

    var body: some View {
        VStack(spacing: 8) {
            DiveHubSystemIcon(name: icon, color: color, size: 24)

            Text(value)
                .font(.title)
                .fontWeight(.bold)

            Text(title)
                .font(.caption)
                .foregroundColor(.secondary)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding()
        .cardStyle()
    }
}

struct MilestoneRow: View {
    let milestone: DiveStatistics.Milestone

    var body: some View {
        HStack {
            Image(systemName: "trophy.fill")
                .foregroundColor(.diveAccent)

            VStack(alignment: .leading, spacing: 4) {
                Text(milestone.title)
                    .font(.headline)
                Text(milestone.description)
                    .font(.caption)
                    .foregroundColor(.secondary)
            }

            Spacer()

            Text(milestone.achievedAt.formatted(date: .medium, time: .none))
                .font(.caption)
                .foregroundColor(.secondary)
        }
        .padding()
        .cardStyle()
    }
}

@MainActor
class StatisticsViewModel: ObservableObject {
    @Published var statistics = DiveStatistics.empty
    @Published var isLoading = false

    func loadStatistics() async {
        isLoading = true
        defer { isLoading = false }

        #if DEBUG
        if AppStoreScreenshot.isActive {
            statistics = DiveStatistics.computed(from: AppStoreFixtures.diveLogs)
            return
        }
        #endif

        guard let userId = AuthenticationService.shared.currentUser?.id else {
            let offline = (try? StorageService.shared.loadOfflineDiveLogs()) ?? []
            statistics = DiveStatistics.computed(from: offline)
            return
        }

        let pending = ((try? StorageService.shared.loadPendingOfflineDiveLogs()) ?? [])
            .filter { ($0.syncedServerDiveLogId ?? "").isEmpty }
            .filter { $0.userId.trimmingCharacters(in: .whitespacesAndNewlines) == userId }

        do {
            let logs = try await NetworkService.shared.getDiveLogs(userId: userId)
            statistics = DiveStatistics.computed(from: Self.mergeIncludingPending(logs, pending: pending))
        } catch {
            let offline = (try? StorageService.shared.loadOfflineDiveLogs()) ?? []
            statistics = DiveStatistics.computed(from: Self.mergeIncludingPending(offline, pending: pending))
        }
    }

    /// Pending offline creates must count in stats — otherwise synced-yet-queued dives vanish.
    private static func mergeIncludingPending(_ base: [DiveLog], pending: [DiveLog]) -> [DiveLog] {
        if pending.isEmpty { return base }
        if base.isEmpty { return pending }
        var byId: [String: DiveLog] = [:]
        for log in base { byId[log.id] = log }
        for offline in pending where byId[offline.id] == nil {
            byId[offline.id] = offline
        }
        return Array(byId.values)
    }
}

#Preview {
    NavigationStack {
        StatisticsView()
    }
}
