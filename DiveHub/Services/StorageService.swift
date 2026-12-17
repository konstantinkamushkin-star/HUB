//
//  StorageService.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation

class StorageService {
    static let shared = StorageService()
    
    private let fileManager = FileManager.default
    private let documentsDirectory: URL
    
    private init() {
        documentsDirectory = fileManager.urls(for: .documentDirectory, in: .userDomainMask)[0]
    }
    
    // MARK: - Local Storage
    
    func save<T: Codable>(_ object: T, forKey key: String) throws {
        let data = try JSONEncoder().encode(object)
        let url = documentsDirectory.appendingPathComponent("\(key).json")
        try data.write(to: url)
    }
    
    func load<T: Codable>(_ type: T.Type, forKey key: String) throws -> T? {
        let url = documentsDirectory.appendingPathComponent("\(key).json")
        guard fileManager.fileExists(atPath: url.path) else { return nil }
        let data = try Data(contentsOf: url)
        return try JSONDecoder().decode(T.self, from: data)
    }
    
    func delete(forKey key: String) throws {
        let url = documentsDirectory.appendingPathComponent("\(key).json")
        if fileManager.fileExists(atPath: url.path) {
            try fileManager.removeItem(at: url)
        }
    }
    
    // MARK: - Cache Management
    
    func cacheImage(data: Data, key: String) throws {
        let cacheDir = documentsDirectory.appendingPathComponent("Cache/Images")
        try fileManager.createDirectory(at: cacheDir, withIntermediateDirectories: true)
        
        let url = cacheDir.appendingPathComponent("\(key).jpg")
        try data.write(to: url)
    }
    
    func getCachedImage(key: String) -> Data? {
        let url = documentsDirectory.appendingPathComponent("Cache/Images/\(key).jpg")
        return try? Data(contentsOf: url)
    }
    
    func clearCache() throws {
        let cacheDir = documentsDirectory.appendingPathComponent("Cache")
        if fileManager.fileExists(atPath: cacheDir.path) {
            try fileManager.removeItem(at: cacheDir)
        }
    }
    
    // MARK: - Offline Data
    
    func saveOfflineDiveSites(_ sites: [DiveSite]) throws {
        try save(sites, forKey: "offline_dive_sites")
    }
    
    func loadOfflineDiveSites() throws -> [DiveSite]? {
        return try load([DiveSite].self, forKey: "offline_dive_sites")
    }
    
    func saveOfflineDiveLogs(_ logs: [DiveLog]) throws {
        try save(logs, forKey: "offline_dive_logs")
    }
    
    func loadOfflineDiveLogs() throws -> [DiveLog]? {
        return try load([DiveLog].self, forKey: "offline_dive_logs")
    }

    /// Upsert one log into the offline cache — never replace the whole array with a single entry.
    /// Load failures must propagate (never treat corrupt JSON as `[]` then overwrite).
    func upsertOfflineDiveLog(_ log: DiveLog) throws {
        var existing = try loadOfflineDiveLogs() ?? []
        if let idx = existing.firstIndex(where: { $0.id == log.id }) {
            existing[idx] = log
        } else {
            existing.insert(log, at: 0)
        }
        try saveOfflineDiveLogs(existing)
    }

    /// Remove one log from the offline cache so a successful remote delete cannot resurrect on merge.
    func removeOfflineDiveLog(id: String) throws {
        var existing = try loadOfflineDiveLogs() ?? []
        existing.removeAll { $0.id == id }
        try saveOfflineDiveLogs(existing)
    }

    // MARK: - Pending offline creates (needs sync)

    private let pendingDiveLogsKey = "offline_dive_logs_pending"

    func savePendingOfflineDiveLogs(_ logs: [DiveLog]) throws {
        try save(logs, forKey: pendingDiveLogsKey)
    }

    func loadPendingOfflineDiveLogs() throws -> [DiveLog]? {
        return try load([DiveLog].self, forKey: pendingDiveLogsKey)
    }

    /// Queue a create that failed due to network — upsert by id, never wipe the queue.
    func upsertPendingOfflineDiveLog(_ log: DiveLog) throws {
        var existing = try loadPendingOfflineDiveLogs() ?? []
        if let idx = existing.firstIndex(where: { $0.id == log.id }) {
            existing[idx] = log
        } else {
            existing.insert(log, at: 0)
        }
        try savePendingOfflineDiveLogs(existing)
    }

    /// Remove after successful flush or delete so the log cannot resurrect on merge.
    func removePendingOfflineDiveLog(id: String) throws {
        var existing = try loadPendingOfflineDiveLogs() ?? []
        existing.removeAll { $0.id == id }
        try savePendingOfflineDiveLogs(existing)
        removeOfflineDiveLogPhotoDir(id: id)
    }

    /// Logout / account switch — drop pending creates and offline log cache + local photos.
    func clearOfflineDiveLogQueues() {
        try? delete(forKey: "offline_dive_logs")
        try? delete(forKey: pendingDiveLogsKey)
        let docs = fileManager.urls(for: .documentDirectory, in: .userDomainMask).first
            ?? fileManager.temporaryDirectory
        let root = docs.appendingPathComponent("offline_dive_logs", isDirectory: true)
        try? fileManager.removeItem(at: root)
    }

    // MARK: - Local photos for pending offline creates

    func offlineDiveLogPhotoDirectory(id: String) -> URL {
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        return docs.appendingPathComponent("offline_dive_logs/\(id)", isDirectory: true)
    }

    /// Persist JPEG bytes locally; returns `file://` URLs for later flush upload.
    func persistOfflineDiveLogPhotos(id: String, jpegDataList: [Data]) throws -> [String] {
        guard !jpegDataList.isEmpty else { return [] }
        let dir = offlineDiveLogPhotoDirectory(id: id)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        var urls: [String] = []
        for (index, data) in jpegDataList.enumerated() {
            guard !data.isEmpty else { continue }
            let file = dir.appendingPathComponent("photo_\(index).jpg")
            try data.write(to: file, options: .atomic)
            urls.append(file.absoluteString)
        }
        return urls
    }

    func removeOfflineDiveLogPhotoDir(id: String) {
        let dir = offlineDiveLogPhotoDirectory(id: id)
        try? FileManager.default.removeItem(at: dir)
    }

    // MARK: - Add-dive form draft photos (survive process death)

    private static let addDiveLogDraftPhotoId = "add_dive_log_draft_current"

    @discardableResult
    func persistAddDiveLogDraftPhotos(jpegDataList: [Data]) throws -> [String] {
        removeAddDiveLogDraftPhotos()
        return try persistOfflineDiveLogPhotos(id: Self.addDiveLogDraftPhotoId, jpegDataList: jpegDataList)
    }

    /// Local `file://` URLs for draft JPEGs (empty if none).
    func loadAddDiveLogDraftPhotoFileURLs() -> [URL] {
        let dir = offlineDiveLogPhotoDirectory(id: Self.addDiveLogDraftPhotoId)
        guard let files = try? FileManager.default.contentsOfDirectory(
            at: dir,
            includingPropertiesForKeys: nil
        ) else { return [] }
        return files
            .filter { $0.pathExtension.lowercased() == "jpg" || $0.pathExtension.lowercased() == "jpeg" }
            .sorted { $0.lastPathComponent < $1.lastPathComponent }
    }

    func removeAddDiveLogDraftPhotos() {
        removeOfflineDiveLogPhotoDir(id: Self.addDiveLogDraftPhotoId)
    }
}
