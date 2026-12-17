//
//  UVMBackgroundVideoSession.swift
//  DiveHub
//
//  UVM video POST. Uses a long-lived foreground session while the app is active
//  (reliable large MP4 response). Falls back to a background URLSession when
//  starting from the background so minimize/relaunch still works.
//

import Foundation
import UIKit

extension Notification.Name {
    static let uvmBackgroundVideoProgress = Notification.Name("uvmBackgroundVideoProgress")
    static let uvmBackgroundVideoFinished = Notification.Name("uvmBackgroundVideoFinished")
}

/// Payload for `uvmBackgroundVideoFinished`.
struct UVMBackgroundVideoFinishInfo: Sendable {
    let jobId: String
    let resultFileURL: URL?
    let statusCode: Int?
    let error: Error?
}

final class UVMBackgroundVideoSession: NSObject, URLSessionDataDelegate, URLSessionTaskDelegate {
    static let shared = UVMBackgroundVideoSession()

    private let lock = NSLock()
    private var backgroundSession: URLSession!
    private var foregroundSession: URLSession!
    private var eventsCompletionHandler: (() -> Void)?

    /// taskIdentifier → jobId (background session only)
    private var jobByTask: [Int: String] = [:]
    private var responsePaths: [String: URL] = [:]
    private var responseHandles: [String: FileHandle] = [:]
    private var statusByJob: [String: Int] = [:]
    private var uploadBytes: [String: (sent: Int64, total: Int64)] = [:]
    private var startedAt: [String: Date] = [:]
    private var foregroundTasks: [String: URLSessionTask] = [:]
    private var progressHighWater: [String: Double] = [:]
    private var downloadBytes: [String: Int64] = [:]

    private let mapKey = "uvm_bg_video_task_map_v1"
    private let responseDir: URL = {
        let doc = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
        let dir = doc.appendingPathComponent("VideoEnhancement/Responses", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }()

    private override init() {
        super.init()
        let bg = URLSessionConfiguration.background(withIdentifier: UVMVideoRequestBuilder.sessionIdentifier)
        bg.isDiscretionary = false
        bg.sessionSendsLaunchEvents = true
        bg.waitsForConnectivity = true
        bg.shouldUseExtendedBackgroundIdleMode = true
        bg.requestCachePolicy = .reloadIgnoringLocalCacheData
        bg.urlCache = nil
        bg.timeoutIntervalForRequest = UVMVideoRequestBuilder.Timeouts.requestSeconds()
        bg.timeoutIntervalForResource = UVMVideoRequestBuilder.Timeouts.resourceSeconds()
        backgroundSession = URLSession(configuration: bg, delegate: self, delegateQueue: nil)

        let fg = URLSessionConfiguration.default
        fg.waitsForConnectivity = true
        fg.shouldUseExtendedBackgroundIdleMode = true
        fg.requestCachePolicy = .reloadIgnoringLocalCacheData
        fg.urlCache = nil
        fg.timeoutIntervalForRequest = UVMVideoRequestBuilder.Timeouts.requestSeconds()
        fg.timeoutIntervalForResource = UVMVideoRequestBuilder.Timeouts.resourceSeconds()
        foregroundSession = URLSession(configuration: fg, delegate: self, delegateQueue: nil)

        jobByTask = loadMap()
    }

    /// Recreate/reattach after `handleEventsForBackgroundURLSession`.
    func reconnect(completionHandler: @escaping () -> Void) {
        lock.lock()
        eventsCompletionHandler = completionHandler
        lock.unlock()
        _ = backgroundSession
    }

    /// Starts upload. Cancels only *previous* tasks for this jobId (by task id), never by description.
    @discardableResult
    func startUpload(jobId: String, request: URLRequest, bodyFileURL: URL) -> Int {
        cancelExistingTasks(for: jobId)

        let resp = responseDir.appendingPathComponent("uvm_resp_\(jobId).mp4")
        try? FileManager.default.removeItem(at: resp)
        FileManager.default.createFile(atPath: resp.path, contents: nil)

        lock.lock()
        responsePaths[jobId] = resp
        responseHandles[jobId] = try? FileHandle(forWritingTo: resp)
        statusByJob[jobId] = nil
        uploadBytes[jobId] = (0, 0)
        downloadBytes[jobId] = 0
        progressHighWater[jobId] = 0.02
        startedAt[jobId] = Date()
        lock.unlock()

        var req = request
        req.timeoutInterval = UVMVideoRequestBuilder.Timeouts.resourceSeconds()

        // Foreground session while active: large MP4 response bodies are reliable.
        // Background session when already suspended / starting from background.
        let useBackground: Bool = {
            let state = UIApplication.shared.applicationState
            return state != .active
        }()

        let session = useBackground ? backgroundSession! : foregroundSession!
        let task = session.uploadTask(with: req, fromFile: bodyFileURL)
        task.taskDescription = jobId
        lock.lock()
        if useBackground {
            jobByTask[task.taskIdentifier] = jobId
            persistMapLocked()
        } else {
            foregroundTasks[jobId] = task
        }
        lock.unlock()
        #if DEBUG
        print("[UVMVideo] startUpload job=\(jobId) bg=\(useBackground) task=\(task.taskIdentifier)")
        #endif
        task.resume()
        return task.taskIdentifier
    }

    func cancel(jobId: String) {
        cancelExistingTasks(for: jobId)
        lock.lock()
        cleanupJobLocked(jobId, removeResponse: true)
        lock.unlock()
    }

    func progressSnapshot(jobId: String, durationSeconds: TimeInterval) -> VideoUnderwaterProcessingProgress? {
        lock.lock()
        let up = uploadBytes[jobId]
        let started = startedAt[jobId]
        let hasStatus = statusByJob[jobId] != nil
        let downloaded = downloadBytes[jobId] ?? 0
        var hw = progressHighWater[jobId] ?? 0.02
        lock.unlock()
        guard up != nil || started != nil else { return nil }

        let t0 = started ?? Date()
        let elapsed = Date().timeIntervalSince(t0)
        let total = max(up?.total ?? 1, 1)
        let sent = up?.sent ?? 0

        // Upload phase: 2% → 16%
        var upFrac = Double(sent) / Double(total)
        if sent == 0, elapsed > 0.2 {
            upFrac = min(0.95, elapsed / max(5, Double(total) / 280_000))
        }
        var p = 0.02 + min(1, upFrac) * 0.14

        let uploadingDone = sent >= total && total > 1
        if uploadingDone || hasStatus || downloaded > 0 {
            let chaos = VideoProcessProgressChaos.fraction01(
                elapsedSec: elapsed,
                sourceDurationSec: durationSeconds,
                highWater: max(hw, p),
                downloading: hasStatus || downloaded > 0
            )
            p = max(p, chaos.value)
            hw = chaos.newHighWater
        } else {
            hw = max(hw, p)
            // Soft creep during early upload so the bar never sits still.
            hw = min(0.16, hw + 0.0015)
            p = max(p, hw)
        }

        lock.lock()
        progressHighWater[jobId] = hw
        lock.unlock()

        let eta = VideoProcessProgressChaos.etaSec(elapsedSec: elapsed, sourceDurationSec: durationSeconds)
        return VideoUnderwaterProcessingProgress(
            fraction01: min(0.985, p),
            estimatedSecondsRemaining: eta
        )
    }

    // MARK: - URLSessionDelegate

    func urlSession(
        _ session: URLSession,
        task: URLSessionTask,
        didSendBodyData bytesSent: Int64,
        totalBytesSent: Int64,
        totalBytesExpectedToSend: Int64
    ) {
        let jobId = resolveJobId(task)
        guard let jobId else { return }
        lock.lock()
        uploadBytes[jobId] = (totalBytesSent, max(totalBytesExpectedToSend, totalBytesSent))
        lock.unlock()
        NotificationCenter.default.post(
            name: .uvmBackgroundVideoProgress,
            object: nil,
            userInfo: ["jobId": jobId]
        )
    }

    func urlSession(
        _ session: URLSession,
        dataTask: URLSessionDataTask,
        didReceive response: URLResponse,
        completionHandler: @escaping (URLSession.ResponseDisposition) -> Void
    ) {
        let jobId = resolveJobId(dataTask)
        if let jobId, let http = response as? HTTPURLResponse {
            lock.lock()
            statusByJob[jobId] = http.statusCode
            // Reset response file for a clean body.
            if let path = responsePaths[jobId] {
                try? responseHandles[jobId]?.close()
                try? FileManager.default.removeItem(at: path)
                FileManager.default.createFile(atPath: path.path, contents: nil)
                responseHandles[jobId] = try? FileHandle(forWritingTo: path)
            }
            lock.unlock()
            #if DEBUG
            print("[UVMVideo] response job=\(jobId) status=\(http.statusCode)")
            #endif
        }
        completionHandler(.allow)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        let jobId = resolveJobId(dataTask)
        guard let jobId else { return }
        lock.lock()
        if let handle = responseHandles[jobId] {
            try? handle.write(contentsOf: data)
        }
        downloadBytes[jobId, default: 0] += Int64(data.count)
        lock.unlock()
        NotificationCenter.default.post(
            name: .uvmBackgroundVideoProgress,
            object: nil,
            userInfo: ["jobId": jobId]
        )
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        let jobId = resolveJobId(task)
        guard let jobId else {
            callEventsCompletionIfNeeded()
            return
        }

        lock.lock()
        try? responseHandles[jobId]?.synchronize()
        try? responseHandles[jobId]?.close()
        responseHandles[jobId] = nil
        let path = responsePaths[jobId]
        let code = statusByJob[jobId]
        foregroundTasks[jobId] = nil
        for (tid, jid) in jobByTask where jid == jobId {
            jobByTask.removeValue(forKey: tid)
        }
        persistMapLocked()
        let size = path.flatMap { try? FileManager.default.attributesOfItem(atPath: $0.path)[.size] as? NSNumber }?.int64Value ?? 0
        lock.unlock()

        #if DEBUG
        print("[UVMVideo] complete job=\(jobId) status=\(code as Any) bytes=\(size) err=\(String(describing: error))")
        #endif

        let info: UVMBackgroundVideoFinishInfo
        if let error {
            info = UVMBackgroundVideoFinishInfo(jobId: jobId, resultFileURL: nil, statusCode: code, error: error)
        } else if let path, let code, (200...299).contains(code), size > 32, UVMVideoRequestBuilder.isMP4File(at: path) {
            info = UVMBackgroundVideoFinishInfo(jobId: jobId, resultFileURL: path, statusCode: code, error: nil)
        } else {
            let msg: String
            if let path, let data = try? Data(contentsOf: path), !data.isEmpty {
                msg = String(data: data.prefix(2000), encoding: .utf8)
                    ?? "video processing failed (status \(code ?? 0), \(size) bytes)"
            } else {
                msg = "video processing failed (status \(code ?? 0), empty body)"
            }
            let err = NetworkError.visionModuleHTTPError(statusCode: code ?? 500, message: msg)
            info = UVMBackgroundVideoFinishInfo(jobId: jobId, resultFileURL: nil, statusCode: code, error: err)
        }

        DispatchQueue.main.async {
            VideoEnhancementBackgroundService.shared.handleBackgroundUploadFinished(info)
        }
        callEventsCompletionIfNeeded()
    }

    func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        callEventsCompletionIfNeeded()
    }

    // MARK: - Private

    /// Cancel only previously tracked task *identifiers* — never match by taskDescription
    /// (that raced with newly created uploads and aborted them mid-flight).
    private func cancelExistingTasks(for jobId: String) {
        lock.lock()
        let bgIds = Set(jobByTask.filter { $0.value == jobId }.map(\.key))
        for tid in bgIds {
            jobByTask.removeValue(forKey: tid)
        }
        persistMapLocked()
        let fg = foregroundTasks.removeValue(forKey: jobId)
        lock.unlock()

        fg?.cancel()
        if !bgIds.isEmpty {
            backgroundSession.getAllTasks { all in
                for t in all where bgIds.contains(t.taskIdentifier) {
                    t.cancel()
                }
            }
        }
    }

    private func resolveJobId(_ task: URLSessionTask) -> String? {
        lock.lock()
        defer { lock.unlock() }
        if let id = jobByTask[task.taskIdentifier] { return id }
        if let desc = task.taskDescription, !desc.isEmpty {
            if foregroundTasks[desc] != nil || responsePaths[desc] != nil {
                return desc
            }
            jobByTask[task.taskIdentifier] = desc
            persistMapLocked()
            return desc
        }
        return nil
    }

    private func cleanupJobLocked(_ jobId: String, removeResponse: Bool) {
        try? responseHandles[jobId]?.close()
        responseHandles[jobId] = nil
        if removeResponse, let p = responsePaths[jobId] {
            try? FileManager.default.removeItem(at: p)
        }
        responsePaths[jobId] = nil
        statusByJob[jobId] = nil
        uploadBytes[jobId] = nil
        downloadBytes[jobId] = nil
        progressHighWater[jobId] = nil
        startedAt[jobId] = nil
        foregroundTasks[jobId] = nil
    }

    private func callEventsCompletionIfNeeded() {
        DispatchQueue.main.async {
            self.lock.lock()
            let handler = self.eventsCompletionHandler
            self.eventsCompletionHandler = nil
            self.lock.unlock()
            handler?()
        }
    }

    private func loadMap() -> [Int: String] {
        guard let raw = UserDefaults.standard.dictionary(forKey: mapKey) as? [String: String] else { return [:] }
        var out: [Int: String] = [:]
        for (k, v) in raw {
            if let i = Int(k) { out[i] = v }
        }
        return out
    }

    private func persistMapLocked() {
        var raw: [String: String] = [:]
        for (k, v) in jobByTask {
            raw[String(k)] = v
        }
        UserDefaults.standard.set(raw, forKey: mapKey)
    }
}
