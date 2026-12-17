//
//  LogbookViewModel.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation
import Combine

@MainActor
class LogbookViewModel: ObservableObject {
    enum SortOption: String, CaseIterable {
        case newestFirst
        case oldestFirst
        case depth
        case duration
        case alphabet
    }

    @Published var diveLogs: [DiveLog] = []
    @Published var searchText: String = ""
    @Published var sortOption: SortOption = .newestFirst
    @Published var statistics = DiveStatistics.empty
    @Published var isLoading = false
    @Published var error: Error?
    /// Mirrored from OfflineDiveLogSyncMonitor for callers that still read this property.
    var syncErrorMessage: String? {
        get { OfflineDiveLogSyncMonitor.shared.syncErrorMessage }
        set { OfflineDiveLogSyncMonitor.shared.syncErrorMessage = newValue }
    }
    
    private let authService = AuthenticationService.shared
    
    var filteredAndSortedLogs: [DiveLog] {
        let filtered = diveLogs.filter { log in
            guard !searchText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return true }
            let query = searchText.lowercased()
            let haystack = [
                log.location.name,
                log.notes,
                log.current ?? "",
                log.fishSpecies.joined(separator: " "),
                log.conditions ?? ""
            ].joined(separator: " ").lowercased()
            return haystack.contains(query)
        }

        switch sortOption {
        case .newestFirst:
            return filtered.sorted { $0.date > $1.date }
        case .oldestFirst:
            return filtered.sorted { $0.date < $1.date }
        case .depth:
            return filtered.sorted { $0.maxDepth > $1.maxDepth }
        case .duration:
            return filtered.sorted { $0.bottomTime > $1.bottomTime }
        case .alphabet:
            return filtered.sorted { displayTitle(for: $0).localizedCaseInsensitiveCompare(displayTitle(for: $1)) == .orderedAscending }
        }
    }

    func loadLogs() async {
        #if DEBUG
        if AppStoreScreenshot.isActive {
            diveLogs = AppStoreFixtures.diveLogs
            calculateStatistics()
            isLoading = false
            error = nil
            OfflineDiveLogSyncMonitor.shared.syncErrorMessage = nil
            return
        }
        #endif
        guard let userId = authService.currentUser?.id else { return }
        
        isLoading = true
        error = nil
        
        // Flush pending offline creates before/while refreshing (ideal toward Android parity).
        await flushPendingOfflineCreates()
        
        let pending = ((try? StorageService.shared.loadPendingOfflineDiveLogs()) ?? [])
            .filter { ($0.syncedServerDiveLogId ?? "").isEmpty }
            // Only merge current-user owned pending — ownerless/foreign must not look syncable.
            .filter { $0.userId.trimmingCharacters(in: .whitespacesAndNewlines) == userId }
        
        do {
            let remote = try await NetworkService.shared.getDiveLogs(userId: userId)
            diveLogs = Self.mergeRemote(remote, pending: pending)
            calculateStatistics()
            isLoading = false
        } catch {
            // Merge offline queue into whatever we already have — never replace a full
            // in-memory list with a tiny offline snapshot (prior wipe bug).
            let cached = (try? StorageService.shared.loadOfflineDiveLogs()) ?? []
            let offlineCombined = Self.mergeRemote(cached, pending: pending)
            if diveLogs.isEmpty {
                diveLogs = offlineCombined
            } else {
                diveLogs = Self.mergeRemote(diveLogs, pending: offlineCombined)
            }
            calculateStatistics()
            self.error = error
            isLoading = false
        }
    }

    /// Upload pending offline creates; surface failures; never silently drop entries.
    func flushPendingOfflineCreates() async {
        await OfflineDiveLogSyncMonitor.shared.flushPendingCreates()
    }

    /// Pending fills gaps only — never wipe a full remote list with a tiny offline snapshot.
    private static func mergeRemote(_ remote: [DiveLog], pending: [DiveLog]) -> [DiveLog] {
        if pending.isEmpty { return remote }
        if remote.isEmpty { return pending.sorted { $0.date > $1.date } }
        var byId: [String: DiveLog] = [:]
        for log in remote { byId[log.id] = log }
        for offline in pending where byId[offline.id] == nil {
            byId[offline.id] = offline
        }
        return Array(byId.values).sorted { $0.date > $1.date }
    }
    
    private func calculateStatistics() {
        statistics = DiveStatistics.computed(from: diveLogs)
    }

    func deleteLog(_ log: DiveLog) async {
        error = nil
        let pendingIds = Set(((try? StorageService.shared.loadPendingOfflineDiveLogs()) ?? []).map(\.id))
        if pendingIds.contains(log.id) {
            do {
                try StorageService.shared.removePendingOfflineDiveLog(id: log.id)
                try StorageService.shared.removeOfflineDiveLog(id: log.id)
                diveLogs.removeAll { $0.id == log.id }
                calculateStatistics()
            } catch {
                self.error = error
            }
            return
        }
        do {
            try await NetworkService.shared.deleteDiveLog(logId: log.id)
            diveLogs.removeAll { $0.id == log.id }
            calculateStatistics()
            // Explicitly purge this id from offline cache + pending — rewriting the whole
            // in-memory list with try? can fail silently and let a deleted log resurrect.
            try StorageService.shared.removeOfflineDiveLog(id: log.id)
            try StorageService.shared.removePendingOfflineDiveLog(id: log.id)
            // Drop feed-only retry rows that point at this server dive.
            let feedOnly = ((try? StorageService.shared.loadPendingOfflineDiveLogs()) ?? [])
                .filter { $0.syncedServerDiveLogId == log.id }
            for row in feedOnly {
                try? StorageService.shared.removePendingOfflineDiveLog(id: row.id)
            }
        } catch {
            self.error = error
        }
    }

    func displayTitle(for log: DiveLog) -> String {
        DiveLogTitle.resolve(
            customTitle: log.title,
            reefOrSite: log.locationName ?? (log.location.name.isEmpty ? nil : log.location.name),
            date: log.date,
            diveNumber: max(log.diveNumber, 1)
        )
    }
}
