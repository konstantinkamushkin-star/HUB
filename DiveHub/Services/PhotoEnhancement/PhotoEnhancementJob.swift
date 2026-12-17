//
//  PhotoEnhancementJob.swift
//  DiveHub
//

import Foundation

struct PhotoEnhancementJob: Identifiable, Codable, Equatable {
    enum State: String, Codable {
        case pending
        case running
        case completed
        case failed
    }

    let id: String
    var state: State
    let createdAt: Date
    var completedAt: Date?
    /// `source_<id>.jpg` в каталоге задач.
    let sourceFilename: String
    /// `DiveEditorRecentEntry.id` после успеха.
    var resultEntryId: String?
    var errorMessage: String?
}

final class PhotoEnhancementJobStore {
    static let shared = PhotoEnhancementJobStore()

    private let fm = FileManager.default
    private let jobsKey = "photo_enhancement_jobs_v1"
    /// When true, [saveJobs] refuses to write so a corrupt decode cannot wipe the queue.
    private(set) var queueCorrupt = false

    private var rootDir: URL {
        let doc = fm.urls(for: .documentDirectory, in: .userDomainMask)[0]
        return doc.appendingPathComponent("PhotoEnhancement", isDirectory: true)
    }

    private init() {
        try? fm.createDirectory(at: rootDir, withIntermediateDirectories: true)
    }

    func loadJobs() -> [PhotoEnhancementJob] {
        guard let data = UserDefaults.standard.data(forKey: jobsKey) else {
            queueCorrupt = false
            return []
        }
        do {
            let list = try JSONDecoder().decode([PhotoEnhancementJob].self, from: data)
            queueCorrupt = false
            return list.sorted { $0.createdAt > $1.createdAt }
        } catch {
            // Corrupt queue must not be treated as empty then overwritten.
            queueCorrupt = true
            return []
        }
    }

    func saveJobs(_ jobs: [PhotoEnhancementJob]) throws {
        if queueCorrupt {
            throw CocoaError(.fileReadCorruptFile)
        }
        let data = try JSONEncoder().encode(jobs)
        UserDefaults.standard.set(data, forKey: jobsKey)
        queueCorrupt = false
    }

    func sourceURL(for job: PhotoEnhancementJob) -> URL {
        rootDir.appendingPathComponent(job.sourceFilename)
    }

    func writeSourceJPEG(_ data: Data, jobId: String) throws -> String {
        let name = "source_\(jobId).jpg"
        try data.write(to: rootDir.appendingPathComponent(name), options: .atomic)
        return name
    }

    func loadSourceImage(for job: PhotoEnhancementJob) -> Data? {
        try? Data(contentsOf: sourceURL(for: job))
    }

    func deleteSource(for job: PhotoEnhancementJob) {
        try? fm.removeItem(at: sourceURL(for: job))
    }
}
