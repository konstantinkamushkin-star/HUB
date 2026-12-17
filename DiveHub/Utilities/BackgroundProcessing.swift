//
//  BackgroundProcessing.swift
//  DiveHub
//
//  Extends runtime briefly when the app is backgrounded (iOS budget).
//  Video also disables the idle timer so the screen stays awake in foreground.
//

import UIKit

nonisolated enum BackgroundProcessing {
    static func run<T: Sendable>(
        name: String,
        _ operation: @Sendable () async throws -> T
    ) async throws -> T {
        let token = await begin(name: name)
        defer { end(token) }
        return try await operation()
    }

    /// Holds a renewing background task + idle-timer disable for long video jobs.
    static func runVideoKeepAlive<T: Sendable>(
        _ operation: @Sendable () async throws -> T
    ) async throws -> T {
        await VideoProcessingKeepAlive.shared.begin()
        defer {
            Task { @MainActor in
                VideoProcessingKeepAlive.shared.end()
            }
        }
        return try await operation()
    }

    private static func begin(name: String) async -> UIBackgroundTaskIdentifier {
        await MainActor.run {
            final class Token: @unchecked Sendable {
                var id: UIBackgroundTaskIdentifier = .invalid
            }
            let token = Token()
            token.id = UIApplication.shared.beginBackgroundTask(withName: name) {
                let id = token.id
                if id != .invalid {
                    UIApplication.shared.endBackgroundTask(id)
                    token.id = .invalid
                }
            }
            return token.id
        }
    }

    private static func end(_ id: UIBackgroundTaskIdentifier) {
        guard id != .invalid else { return }
        Task { @MainActor in
            UIApplication.shared.endBackgroundTask(id)
        }
    }
}

/// Keeps video processing alive across brief backgrounding; renews the task when iOS expires it.
@MainActor
final class VideoProcessingKeepAlive {
    static let shared = VideoProcessingKeepAlive()

    private var holders = 0
    private var taskId: UIBackgroundTaskIdentifier = .invalid

    func begin() {
        holders += 1
        UIApplication.shared.isIdleTimerDisabled = true
        ensureTask()
    }

    func end() {
        holders = max(0, holders - 1)
        if holders == 0 {
            UIApplication.shared.isIdleTimerDisabled = false
            finishTask()
        }
    }

    private func ensureTask() {
        guard holders > 0 else { return }
        if taskId != .invalid { return }
        taskId = UIApplication.shared.beginBackgroundTask(withName: "UnderwaterVideo") { [weak self] in
            guard let self else { return }
            self.finishTask()
            // Ask for another slice while the job is still running (best-effort).
            if self.holders > 0 {
                self.ensureTask()
            }
        }
    }

    private func finishTask() {
        let id = taskId
        taskId = .invalid
        if id != .invalid {
            UIApplication.shared.endBackgroundTask(id)
        }
    }
}
