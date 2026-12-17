//
//  PhotoEnhancementBackgroundService.swift
//  DiveHub
//
//  Очередь улучшения фото: продолжает при сворачивании (background task),
//  возобновляет после перезапуска, шлёт локальное уведомление.
//

import Combine
import UIKit

@MainActor
final class PhotoEnhancementBackgroundService: ObservableObject {
    static let shared = PhotoEnhancementBackgroundService()

    @Published private(set) var jobs: [PhotoEnhancementJob] = []
    /// Set when queue JSON cannot be written — callers should surface this (not silent).
    @Published private(set) var lastPersistError: String?

    private var runningTasks: [String: Task<Void, Never>] = [:]
    private let store = PhotoEnhancementJobStore.shared

    var activeJobs: [PhotoEnhancementJob] {
        jobs.filter { $0.state == .pending || $0.state == .running }
    }

    private init() {
        jobs = store.loadJobs()
        if store.queueCorrupt {
            lastPersistError = LocalizationService.shared.localizedString(
                "errorPhotoProcessing",
                table: "imageEditing"
            )
        }
    }

    func clearPersistError() {
        lastPersistError = nil
    }

    func job(id: String) -> PhotoEnhancementJob? {
        jobs.first { $0.id == id }
    }

    /// JPEG уже подготовлен (ImageIO / cloud encoder).
    @discardableResult
    func enqueue(jpeg: Data) -> String? {
        let id = UUID().uuidString
        do {
            let sourceName = try store.writeSourceJPEG(jpeg, jobId: id)
            let job = PhotoEnhancementJob(
                id: id,
                state: .pending,
                createdAt: Date(),
                completedAt: nil,
                sourceFilename: sourceName,
                resultEntryId: nil,
                errorMessage: nil
            )
            jobs.insert(job, at: 0)
            try persist()
            lastPersistError = nil
            PhotoEnhancementLocalNotifications.requestAuthorizationIfNeeded()
            startProcessing(jobId: id)
            return id
        } catch {
            jobs.removeAll { $0.id == id }
            store.deleteSource(
                for: PhotoEnhancementJob(
                    id: id,
                    state: .failed,
                    createdAt: Date(),
                    completedAt: Date(),
                    sourceFilename: "source_\(id).jpg",
                    resultEntryId: nil,
                    errorMessage: nil
                )
            )
            lastPersistError = NetworkError.userFacingMessage(error)
            return nil
        }
    }

    /// Resize + JPEG в фоне из сырых байт галереи (быстрее, чем UIImage → JPEG).
    @discardableResult
    func enqueue(imageData: Data) async -> String? {
        let jpeg = await Task.detached(priority: .userInitiated) {
            PhotoEnhancementProcessor.jpegData(from: imageData)
        }.value
        guard let jpeg else { return nil }
        return enqueue(jpeg: jpeg)
    }

    /// Resize + JPEG в фоне, затем постановка в очередь.
    @discardableResult
    func enqueue(image: UIImage) async -> String? {
        let jpeg = await Task.detached(priority: .userInitiated) {
            PhotoEnhancementProcessor.jpegData(from: image)
        }.value
        guard let jpeg else { return nil }
        return enqueue(jpeg: jpeg)
    }

    func resumeIncompleteJobs() {
        for job in jobs where job.state == .pending || job.state == .running {
            if runningTasks[job.id] == nil {
                startProcessing(jobId: job.id)
            }
        }
    }

    func cancel(jobId: String) {
        runningTasks[jobId]?.cancel()
        runningTasks[jobId] = nil
        updateJob(jobId) { job in
            job.state = .failed
            job.errorMessage = "cancelled"
            job.completedAt = Date()
        }
        if let job = job(id: jobId) {
            store.deleteSource(for: job)
        }
    }

    private func startProcessing(jobId: String) {
        runningTasks[jobId]?.cancel()
        updateJob(jobId) { $0.state = .running }

        runningTasks[jobId] = Task {
            do {
                try await BackgroundProcessing.run(name: "PhotoEnhancement") {
                    guard !Task.isCancelled else {
                        await MainActor.run {
                            self.fail(jobId: jobId, message: "cancelled")
                        }
                        return
                    }

                    guard let job = await MainActor.run(body: { self.job(id: jobId) }),
                          let jpeg = PhotoEnhancementJobStore.shared.loadSourceImage(for: job) else {
                        await MainActor.run {
                            self.fail(jobId: jobId, message: LocalizationService.shared.localizedString("errorPhotoProcessing", table: "imageEditing"))
                        }
                        return
                    }

                    do {
                        let result = try await PhotoEnhancementProcessor.processResult(jpeg: jpeg)
                        guard !Task.isCancelled else {
                            await MainActor.run {
                                self.fail(jobId: jobId, message: "cancelled")
                            }
                            return
                        }
                        guard let ui = UIImage(data: result.jpeg) else {
                            throw NetworkError.decodingError
                        }
                        let entry = try DiveEditorRecentStore.shared.saveExport(fullImage: ui, source: result.source)
                        await MainActor.run {
                            self.complete(jobId: jobId, entryId: entry.id)
                            PhotoEnhancementLocalNotifications.notifyReady(jobId: jobId)
                            DiveEditorAnalyticsService.shared.track(
                                .autoAiCompleted,
                                processingMode: "background_queue",
                                success: true,
                                durationMs: nil
                            )
                        }
                        await ProcessingGallerySync.sync(entry: entry)
                    } catch {
                        let cancelled = Task.isCancelled || NetworkError.isCancellation(error)
                        await MainActor.run {
                            if cancelled {
                                self.fail(jobId: jobId, message: "cancelled")
                            } else {
                                self.fail(jobId: jobId, message: NetworkError.userFacingMessage(error))
                                PhotoEnhancementLocalNotifications.notifyFailed(jobId: jobId)
                            }
                        }
                    }
                }
            } catch {
                let cancelled = NetworkError.isCancellation(error)
                await MainActor.run {
                    self.fail(
                        jobId: jobId,
                        message: cancelled
                            ? "cancelled"
                            : NetworkError.userFacingMessage(error)
                    )
                    if !cancelled {
                        PhotoEnhancementLocalNotifications.notifyFailed(jobId: jobId)
                    }
                }
            }
            await MainActor.run {
                self.runningTasks[jobId] = nil
            }
        }
    }

    private func complete(jobId: String, entryId: String) {
        updateJob(jobId) { job in
            job.state = .completed
            job.resultEntryId = entryId
            job.completedAt = Date()
            job.errorMessage = nil
        }
        if let job = job(id: jobId) {
            store.deleteSource(for: job)
        }
    }

    private func fail(jobId: String, message: String) {
        updateJob(jobId) { job in
            job.state = .failed
            job.errorMessage = message
            job.completedAt = Date()
        }
    }

    private func updateJob(_ id: String, mutate: (inout PhotoEnhancementJob) -> Void) {
        guard let idx = jobs.firstIndex(where: { $0.id == id }) else { return }
        mutate(&jobs[idx])
        do {
            try persist()
            lastPersistError = nil
        } catch {
            lastPersistError = NetworkError.userFacingMessage(error)
        }
    }

    private func persist() throws {
        if jobs.count > 32 {
            jobs = Array(jobs.prefix(32))
        }
        try store.saveJobs(jobs)
    }
}
