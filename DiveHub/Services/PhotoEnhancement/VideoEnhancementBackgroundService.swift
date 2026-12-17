//
//  VideoEnhancementBackgroundService.swift
//  DiveHub
//
//  Video enhancement queue: prepare → background URLSession UVM upload →
//  gallery + local notification. Survives minimize / relaunch.
//

import Combine
import Foundation
import UIKit

@MainActor
final class VideoEnhancementBackgroundService: ObservableObject {
    static let shared = VideoEnhancementBackgroundService()

    @Published private(set) var jobs: [VideoEnhancementJob] = []
    @Published private(set) var progressByJobId: [String: VideoUnderwaterProcessingProgress] = [:]
    /// Set when the on-disk job queue is corrupt or a persist fails — do not pretend enqueue/progress saved.
    @Published private(set) var lastPersistError: String?

    private var prepareTasks: [String: Task<Void, Never>] = [:]
    private var waitContinuations: [String: [CheckedContinuation<(URL, String), Error>]] = [:]
    private let store = VideoEnhancementJobStore.shared
    private var progressTicker: Task<Void, Never>?

    private init() {
        jobs = store.loadJobs()
        if store.queueCorrupt {
            lastPersistError = LocalizationService.shared.localizedString(
                "errorPhotoProcessing",
                table: "imageEditing"
            )
        }
        NotificationCenter.default.addObserver(
            forName: .uvmBackgroundVideoProgress,
            object: nil,
            queue: .main
        ) { [weak self] note in
            guard let jobId = note.userInfo?["jobId"] as? String else { return }
            Task { @MainActor in
                self?.refreshProgress(jobId: jobId)
            }
        }
        startProgressTicker()
    }

    func clearPersistError() {
        lastPersistError = nil
    }

    func job(id: String) -> VideoEnhancementJob? {
        jobs.first { $0.id == id }
    }

    var activeJobs: [VideoEnhancementJob] {
        jobs.filter {
            switch $0.state {
            case .pending, .preparing, .uploading, .running: return true
            default: return false
            }
        }
    }

    /// Enqueue and return job id. Processing continues in background.
    @discardableResult
    func enqueue(sourceURL: URL) -> String? {
        let id = UUID().uuidString
        do {
            let sourceName = try store.copySource(from: sourceURL, jobId: id)
            let duration = UnderwaterVideoPrep.durationSecondsSync(at: sourceURL) ?? 30
            let job = VideoEnhancementJob(
                id: id,
                state: .pending,
                createdAt: Date(),
                completedAt: nil,
                sourceFilename: sourceName,
                uploadFilename: nil,
                resultFilename: nil,
                engine: NetworkService.cardLookProfile.engine,
                durationSeconds: duration,
                bgTaskId: nil,
                resultEntryId: nil,
                processingSource: nil,
                errorMessage: nil,
                progressFraction: 0.02,
                progressETA: max(40, duration * 2.5)
            )
            jobs.insert(job, at: 0)
            try persist()
            lastPersistError = nil
            PhotoEnhancementLocalNotifications.requestAuthorizationIfNeeded()
            startProcessing(jobId: id)
            return id
        } catch {
            lastPersistError = NetworkError.userFacingMessage(error)
            return nil
        }
    }

    /// Enqueue and await result (for callers that still use processDetailed).
    func enqueueAndWait(
        sourceURL: URL,
        progress: @escaping @MainActor (VideoUnderwaterProcessingProgress) -> Void
    ) async throws -> (url: URL, source: String) {
        guard let id = enqueue(sourceURL: sourceURL) else {
            throw UnderwaterVideoPrep.PrepError.exportFailed
        }
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { (cont: CheckedContinuation<(URL, String), Error>) in
                if let job = self.job(id: id) {
                    if job.state == .completed, let name = job.resultFilename {
                        cont.resume(returning: (self.store.url(for: name), job.processingSource ?? "server"))
                        return
                    }
                    if job.state == .failed {
                        let msg = job.errorMessage ?? "failed"
                        cont.resume(throwing: NSError(domain: "VideoEnhancement", code: 1, userInfo: [NSLocalizedDescriptionKey: msg]))
                        return
                    }
                }
                waitContinuations[id, default: []].append(cont)
                Task { @MainActor in
                    while true {
                        if Task.isCancelled {
                            cancel(jobId: id)
                            return
                        }
                        guard let job = self.job(id: id) else { return }
                        if job.state == .completed || job.state == .failed { return }
                        progress(
                            VideoUnderwaterProcessingProgress(
                                fraction01: job.progressFraction,
                                estimatedSecondsRemaining: job.progressETA
                            )
                        )
                        try? await Task.sleep(nanoseconds: 280_000_000)
                    }
                }
            }
        } onCancel: {
            Task { @MainActor in
                self.cancel(jobId: id)
            }
        }
    }

    func resumeIncompleteJobs() {
        // Ensure background session is alive to receive leftover events.
        _ = UVMBackgroundVideoSession.shared
        for job in jobs {
            switch job.state {
            case .pending, .preparing:
                if prepareTasks[job.id] == nil {
                    startProcessing(jobId: job.id)
                }
            case .uploading, .running:
                // Upload may still be in flight in the background session.
                refreshProgress(jobId: job.id)
            case .completed, .failed:
                break
            }
        }
    }

    func cancel(jobId: String) {
        prepareTasks[jobId]?.cancel()
        prepareTasks[jobId] = nil
        UVMBackgroundVideoSession.shared.cancel(jobId: jobId)
        fail(jobId: jobId, message: "cancelled", notify: false)
        resumeWaiters(jobId: jobId, result: .failure(CancellationError()))
    }

    func handleBackgroundUploadFinished(_ info: UVMBackgroundVideoFinishInfo) {
        guard let job = job(id: info.jobId) else { return }
        guard job.state == .uploading || job.state == .running || job.state == .preparing else { return }

        if let err = info.error {
            if NetworkError.isCancellation(err) {
                fail(jobId: info.jobId, message: "cancelled", notify: false)
                resumeWaiters(jobId: info.jobId, result: .failure(CancellationError()))
                return
            }
            // Offline fallback when app is active and we still have source.
            if UIApplication.shared.applicationState == .active,
               let sourceName = job.sourceFilename {
                Task { await self.runOfflineFallback(jobId: info.jobId, sourceName: sourceName) }
                return
            }
            let msg = UnderwaterVideoProcessing.userFacingError(err)
            fail(jobId: info.jobId, message: msg, notify: true)
            resumeWaiters(jobId: info.jobId, result: .failure(err))
            return
        }

        guard let resultURL = info.resultFileURL else {
            let err = NetworkError.noData
            fail(jobId: info.jobId, message: NetworkError.userFacingMessage(err), notify: true)
            resumeWaiters(jobId: info.jobId, result: .failure(err))
            return
        }

        let sourceName = job.sourceFilename
        Task {
            await self.finalizeServerResult(jobId: info.jobId, resultURL: resultURL, sourceName: sourceName)
        }
    }

    private func finalizeServerResult(jobId: String, resultURL: URL, sourceName: String?) async {
        var videoURL = resultURL
        if let sourceName {
            let sourceURL = store.url(for: sourceName)
            if FileManager.default.fileExists(atPath: sourceURL.path) {
                let remuxed = await Task.detached(priority: .userInitiated) {
                    (try? await UnderwaterVideoAudioRemux.ensureAudio(on: resultURL, from: sourceURL)) ?? resultURL
                }.value
                videoURL = remuxed
            }
        }

        do {
            let resultName = try store.saveResult(from: videoURL, jobId: jobId)
            if videoURL.path != resultURL.path {
                try? FileManager.default.removeItem(at: videoURL)
            }
            let dest = store.url(for: resultName)
            let entry = try DiveEditorRecentStore.shared.saveExport(videoURL: dest, source: "server")
            updateJob(jobId) { job in
                job.state = .completed
                job.resultFilename = resultName
                job.resultEntryId = entry.id
                job.processingSource = "server"
                job.completedAt = Date()
                job.errorMessage = nil
                job.progressFraction = 1
                job.progressETA = 0
            }
            if let j = self.job(id: jobId) {
                store.deleteArtifacts(for: j, keepResult: true)
            }
            setProgress(jobId: jobId, VideoUnderwaterProcessingProgress(fraction01: 1, estimatedSecondsRemaining: 0))
            PhotoEnhancementLocalNotifications.notifyVideoReady(jobId: jobId)
            Task { await ProcessingGallerySync.sync(entry: entry) }
            resumeWaiters(jobId: jobId, result: .success((dest, "server")))
        } catch {
            fail(jobId: jobId, message: NetworkError.userFacingMessage(error), notify: true)
            resumeWaiters(jobId: jobId, result: .failure(error))
        }
    }

    // MARK: - Pipeline

    private func startProcessing(jobId: String) {
        prepareTasks[jobId]?.cancel()
        updateJob(jobId) {
            $0.state = .preparing
            $0.progressFraction = 0.04
        }

        prepareTasks[jobId] = Task {
            do {
                try await BackgroundProcessing.runVideoKeepAlive {
                    guard !Task.isCancelled else { return }
                    guard let job = await MainActor.run(body: { self.job(id: jobId) }),
                          let sourceName = job.sourceFilename else {
                        await MainActor.run {
                            self.fail(jobId: jobId, message: LocalizationService.shared.localizedString("errorPhotoProcessing", table: "imageEditing"), notify: true)
                        }
                        return
                    }
                    let sourceURL = VideoEnhancementJobStore.shared.url(for: sourceName)
                    let duration = job.durationSeconds
                    let fileBytes = (try? FileManager.default.attributesOfItem(atPath: sourceURL.path)[.size] as? NSNumber)?.int64Value ?? 0
                    let preferOffline = await VideoProcessingRoute.preferOffline(
                        durationSeconds: duration,
                        fileBytes: fileBytes
                    )

                    if preferOffline {
                        await self.runOfflineFallback(jobId: jobId, sourceName: sourceName)
                        return
                    }

                    await MainActor.run {
                        self.updateJob(jobId) {
                            $0.progressFraction = 0.06
                            $0.progressETA = max(35, duration * 2.4)
                        }
                        self.setProgress(
                            jobId: jobId,
                            VideoUnderwaterProcessingProgress(
                                fraction01: 0.06,
                                estimatedSecondsRemaining: max(35, duration * 2.4)
                            )
                        )
                    }

                    let prepared = try await UnderwaterVideoPrep.prepare(from: sourceURL)
                    guard !Task.isCancelled else { return }

                    let uploadName = "upload_\(jobId).mp4"
                    let uploadURL = VideoEnhancementJobStore.shared.url(for: uploadName)
                    try prepared.uploadData.write(to: uploadURL, options: .atomic)

                    let multipart = try VideoEnhancementJobStore.shared.writeMultipartBody(
                        from: uploadURL,
                        jobId: jobId
                    )
                    let base = NetworkService.underwaterVisionModuleBaseURLString()
                    guard let url = UVMVideoRequestBuilder.processVideoURL(baseURLString: base, engine: job.engine) else {
                        throw NetworkError.invalidURL
                    }
                    let request = UVMVideoRequestBuilder.makeUploadRequest(
                        url: url,
                        contentType: multipart.contentType,
                        authorizationBearer: UVMVideoRequestBuilder.nestProxyAuthorizationBearer(
                            baseURLString: base,
                            accessToken: NetworkService.shared.getAuthToken()
                        )
                    )
                    let bodyURL = VideoEnhancementJobStore.shared.url(for: multipart.filename)

                    await MainActor.run {
                        self.updateJob(jobId) { j in
                            j.state = .uploading
                            j.uploadFilename = uploadName
                            j.progressFraction = 0.12
                        }
                        let tid = UVMBackgroundVideoSession.shared.startUpload(
                            jobId: jobId,
                            request: request,
                            bodyFileURL: bodyURL
                        )
                        self.updateJob(jobId) { $0.bgTaskId = tid }
                    }
                }
            } catch is CancellationError {
                await MainActor.run {
                    self.resumeWaiters(jobId: jobId, result: .failure(CancellationError()))
                }
            } catch {
                guard !Task.isCancelled else { return }
                // Try offline if prepare/server setup failed while active.
                if let job = await MainActor.run(body: { self.job(id: jobId) }),
                   let sourceName = job.sourceFilename,
                   await MainActor.run(body: { UIApplication.shared.applicationState == .active }) {
                    await runOfflineFallback(jobId: jobId, sourceName: sourceName)
                } else {
                    await MainActor.run {
                        self.fail(
                            jobId: jobId,
                            message: UnderwaterVideoProcessing.userFacingError(error),
                            notify: true
                        )
                        self.resumeWaiters(jobId: jobId, result: .failure(error))
                    }
                }
            }
            await MainActor.run {
                self.prepareTasks[jobId] = nil
            }
        }
    }

    private func runOfflineFallback(jobId: String, sourceName: String) async {
        updateJob(jobId) {
            $0.state = .running
            $0.progressFraction = 0.1
        }
        let sourceURL = store.url(for: sourceName)
        do {
            let out = try await BackgroundProcessing.runVideoKeepAlive {
                try await BechUnderwaterVideoProcessor.process(sourceURL: sourceURL) { snap in
                    Task { @MainActor in
                        self.updateJob(jobId) {
                            $0.progressFraction = snap.fraction01
                            $0.progressETA = snap.estimatedSecondsRemaining
                        }
                        self.setProgress(jobId: jobId, snap)
                    }
                }
            }
            let resultName = try store.saveResult(from: out, jobId: jobId)
            let dest = store.url(for: resultName)
            let entry = try DiveEditorRecentStore.shared.saveExport(videoURL: dest, source: "offline")
            updateJob(jobId) { job in
                job.state = .completed
                job.resultFilename = resultName
                job.resultEntryId = entry.id
                job.processingSource = "offline"
                job.completedAt = Date()
                job.errorMessage = nil
                job.progressFraction = 1
                job.progressETA = 0
            }
            if let j = job(id: jobId) {
                store.deleteArtifacts(for: j, keepResult: true)
            }
            setProgress(jobId: jobId, VideoUnderwaterProcessingProgress(fraction01: 1, estimatedSecondsRemaining: 0))
            PhotoEnhancementLocalNotifications.notifyVideoReady(jobId: jobId)
            await ProcessingGallerySync.sync(entry: entry)
            resumeWaiters(jobId: jobId, result: .success((dest, "offline")))
        } catch is CancellationError {
            resumeWaiters(jobId: jobId, result: .failure(CancellationError()))
        } catch {
            fail(jobId: jobId, message: UnderwaterVideoProcessing.userFacingError(error), notify: true)
            resumeWaiters(jobId: jobId, result: .failure(error))
        }
    }

    private func refreshProgress(jobId: String) {
        guard let job = job(id: jobId) else { return }
        if let snap = UVMBackgroundVideoSession.shared.progressSnapshot(
            jobId: jobId,
            durationSeconds: job.durationSeconds
        ) {
            setProgress(jobId: jobId, snap)
            updateJob(jobId) {
                $0.progressFraction = snap.fraction01
                $0.progressETA = snap.estimatedSecondsRemaining
            }
        }
    }

    private func startProgressTicker() {
        progressTicker?.cancel()
        progressTicker = Task { @MainActor in
            while !Task.isCancelled {
                for job in activeJobs {
                    switch job.state {
                    case .uploading, .running:
                        refreshProgress(jobId: job.id)
                    case .pending, .preparing:
                        let elapsed = Date().timeIntervalSince(job.createdAt)
                        let creep = min(0.12, 0.03 + elapsed * 0.01)
                        let p = max(job.progressFraction, creep)
                        setProgress(
                            jobId: job.id,
                            VideoUnderwaterProcessingProgress(
                                fraction01: p,
                                estimatedSecondsRemaining: max(20, job.durationSeconds * 2.2 - elapsed)
                            )
                        )
                        updateJob(job.id) {
                            $0.progressFraction = p
                            $0.progressETA = max(20, job.durationSeconds * 2.2 - elapsed)
                        }
                    case .completed, .failed:
                        break
                    }
                }
                try? await Task.sleep(nanoseconds: 320_000_000)
            }
        }
    }

    private func fail(jobId: String, message: String, notify: Bool) {
        updateJob(jobId) { job in
            job.state = .failed
            job.errorMessage = message
            job.completedAt = Date()
        }
        if notify {
            PhotoEnhancementLocalNotifications.notifyVideoFailed(jobId: jobId)
        }
    }

    /// Reassign published collections so `$jobs` / `$progressByJobId` always emit
    /// (in-place `jobs[i] = …` / `dict[k] = …` often skips Combine publishers).
    private func updateJob(_ id: String, mutate: (inout VideoEnhancementJob) -> Void) {
        guard let idx = jobs.firstIndex(where: { $0.id == id }) else { return }
        var copy = jobs
        mutate(&copy[idx])
        jobs = copy
        do {
            try persist()
            lastPersistError = nil
        } catch {
            lastPersistError = NetworkError.userFacingMessage(error)
        }
    }

    private func setProgress(jobId: String, _ snap: VideoUnderwaterProcessingProgress) {
        var copy = progressByJobId
        copy[jobId] = snap
        progressByJobId = copy
    }

    private func persist() throws {
        if jobs.count > 24 {
            let drop = jobs.suffix(from: 24)
            for j in drop where j.state == .completed || j.state == .failed {
                store.deleteArtifacts(for: j, keepResult: false)
            }
            jobs = Array(jobs.prefix(24))
        }
        try store.saveJobs(jobs)
    }

    private func resumeWaiters(jobId: String, result: Result<(URL, String), Error>) {
        let conts = waitContinuations.removeValue(forKey: jobId) ?? []
        for c in conts {
            switch result {
            case .success(let v): c.resume(returning: v)
            case .failure(let e): c.resume(throwing: e)
            }
        }
    }
}
