//
//  VideoEnhancementJob.swift
//  DiveHub
//

import Foundation

struct VideoEnhancementJob: Identifiable, Codable, Equatable {
    enum State: String, Codable {
        case pending
        case preparing
        case uploading
        case running
        case completed
        case failed
    }

    let id: String
    var state: State
    let createdAt: Date
    var completedAt: Date?
    /// Copied original in Documents/VideoEnhancement.
    var sourceFilename: String?
    /// Multipart body or prepared MP4 for upload.
    var uploadFilename: String?
    /// Processed result MP4.
    var resultFilename: String?
    var engine: String
    var durationSeconds: Double
    var bgTaskId: Int?
    /// `DiveEditorRecentEntry.id` after success.
    var resultEntryId: String?
    var processingSource: String?
    var errorMessage: String?
    var progressFraction: Double
    var progressETA: Double
}

final class VideoEnhancementJobStore {
    static let shared = VideoEnhancementJobStore()

    private let fm = FileManager.default
    private let jobsKey = "video_enhancement_jobs_v1"
    /// When true, [saveJobs] refuses to write so a corrupt decode cannot wipe the queue.
    private(set) var queueCorrupt = false

    var rootDir: URL {
        let doc = fm.urls(for: .documentDirectory, in: .userDomainMask)[0]
        return doc.appendingPathComponent("VideoEnhancement", isDirectory: true)
    }

    private init() {
        try? fm.createDirectory(at: rootDir, withIntermediateDirectories: true)
    }

    func loadJobs() -> [VideoEnhancementJob] {
        guard let data = UserDefaults.standard.data(forKey: jobsKey) else {
            queueCorrupt = false
            return []
        }
        do {
            let list = try JSONDecoder().decode([VideoEnhancementJob].self, from: data)
            queueCorrupt = false
            return list.sorted { $0.createdAt > $1.createdAt }
        } catch {
            // Corrupt queue must not be treated as empty then overwritten.
            queueCorrupt = true
            return []
        }
    }

    func saveJobs(_ jobs: [VideoEnhancementJob]) throws {
        if queueCorrupt {
            throw CocoaError(.fileReadCorruptFile)
        }
        let data = try JSONEncoder().encode(jobs)
        UserDefaults.standard.set(data, forKey: jobsKey)
        queueCorrupt = false
    }

    func url(for filename: String) -> URL {
        rootDir.appendingPathComponent(filename)
    }

    func copySource(from sourceURL: URL, jobId: String) throws -> String {
        let name = "source_\(jobId).mp4"
        let dest = url(for: name)
        if fm.fileExists(atPath: dest.path) {
            try fm.removeItem(at: dest)
        }
        try fm.copyItem(at: sourceURL, to: dest)
        return name
    }

    func writeUploadFile(from preparedURL: URL, jobId: String) throws -> String {
        let name = "upload_\(jobId).mp4"
        let dest = url(for: name)
        if fm.fileExists(atPath: dest.path) {
            try fm.removeItem(at: dest)
        }
        try fm.copyItem(at: preparedURL, to: dest)
        return name
    }

    func writeMultipartBody(from videoFile: URL, jobId: String) throws -> (filename: String, contentType: String) {
        let name = "body_\(jobId).multipart"
        let dest = url(for: name)
        let contentType = try UVMVideoRequestBuilder.writeMultipartBody(videoFileURL: videoFile, bodyURL: dest)
        return (name, contentType)
    }

    func saveResult(from processedURL: URL, jobId: String) throws -> String {
        let name = "result_\(jobId).mp4"
        let dest = url(for: name)
        if fm.fileExists(atPath: dest.path) {
            try fm.removeItem(at: dest)
        }
        try fm.copyItem(at: processedURL, to: dest)
        return name
    }

    func deleteArtifacts(for job: VideoEnhancementJob, keepResult: Bool = false) {
        let names = [job.sourceFilename, job.uploadFilename].compactMap { $0 }
        for n in names {
            try? fm.removeItem(at: url(for: n))
        }
        if !keepResult, let r = job.resultFilename {
            try? fm.removeItem(at: url(for: r))
        }
        // multipart body
        try? fm.removeItem(at: url(for: "body_\(job.id).multipart"))
    }
}
