//
//  DiveEditorRecentStore.swift
//  DiveHub
//

import Foundation
import UIKit
import AVFoundation

enum DiveEditorRecentKind: String, Codable, Equatable {
    case image
    case video
}

struct DiveEditorRecentEntry: Identifiable, Codable, Equatable {
    let id: String
    let createdAt: Date
    let thumbnailFilename: String
    let kind: DiveEditorRecentKind
    var remoteId: String?
    var remoteMediaPath: String?
    var remoteThumbnailPath: String?
    var processingSource: String
    var needsSync: Bool

    init(
        id: String,
        createdAt: Date,
        thumbnailFilename: String,
        kind: DiveEditorRecentKind = .image,
        remoteId: String? = nil,
        remoteMediaPath: String? = nil,
        remoteThumbnailPath: String? = nil,
        processingSource: String = "offline",
        needsSync: Bool = true
    ) {
        self.id = id
        self.createdAt = createdAt
        self.thumbnailFilename = thumbnailFilename
        self.kind = kind
        self.remoteId = remoteId
        self.remoteMediaPath = remoteMediaPath
        self.remoteThumbnailPath = remoteThumbnailPath
        self.processingSource = processingSource
        self.needsSync = needsSync
    }

    private enum CodingKeys: String, CodingKey {
        case id
        case createdAt
        case thumbnailFilename
        case kind
        case remoteId
        case remoteMediaPath
        case remoteThumbnailPath
        case processingSource
        case needsSync
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        createdAt = try c.decode(Date.self, forKey: .createdAt)
        thumbnailFilename = try c.decode(String.self, forKey: .thumbnailFilename)
        kind = try c.decodeIfPresent(DiveEditorRecentKind.self, forKey: .kind) ?? .image
        remoteId = try c.decodeIfPresent(String.self, forKey: .remoteId)
        remoteMediaPath = try c.decodeIfPresent(String.self, forKey: .remoteMediaPath)
        remoteThumbnailPath = try c.decodeIfPresent(String.self, forKey: .remoteThumbnailPath)
        processingSource = try c.decodeIfPresent(String.self, forKey: .processingSource) ?? "offline"
        needsSync = try c.decodeIfPresent(Bool.self, forKey: .needsSync) ?? (remoteId == nil)
    }
}

final class DiveEditorRecentStore {
    static let shared = DiveEditorRecentStore()

    private let fm = FileManager.default
    private let entriesKey = "dive_editor_recent_entries"
    private let maxEntries = 60
    var rootDir: URL {
        let doc = fm.urls(for: .documentDirectory, in: .userDomainMask)[0]
        return doc.appendingPathComponent("DiveEditor", isDirectory: true)
    }

    private init() {
        try? fm.createDirectory(at: rootDir, withIntermediateDirectories: true)
    }

    func loadEntries() -> [DiveEditorRecentEntry] {
        guard let data = UserDefaults.standard.data(forKey: entriesKey),
              let list = try? JSONDecoder().decode([DiveEditorRecentEntry].self, from: data) else {
            return []
        }
        return list.sorted { $0.createdAt > $1.createdAt }
    }

    func thumbnailURL(for entry: DiveEditorRecentEntry) -> URL {
        rootDir.appendingPathComponent(entry.thumbnailFilename)
    }

    func fullImageURL(for entry: DiveEditorRecentEntry) -> URL {
        rootDir.appendingPathComponent("\(entry.id)_full.jpg")
    }

    func fullVideoURL(for entry: DiveEditorRecentEntry) -> URL {
        rootDir.appendingPathComponent("\(entry.id)_full.mp4")
    }

    func loadFullImage(for entry: DiveEditorRecentEntry) -> UIImage? {
        guard entry.kind == .image else { return nil }
        let url = fullImageURL(for: entry)
        if let data = try? Data(contentsOf: url), let image = UIImage(data: data) {
            return image
        }
        return nil
    }

    func loadThumbnail(for entry: DiveEditorRecentEntry) -> UIImage? {
        let url = thumbnailURL(for: entry)
        if let data = try? Data(contentsOf: url), let image = UIImage(data: data) {
            return image
        }
        return nil
    }

    /// Saves full JPEG and a small thumbnail; returns new entry.
    func saveExport(
        fullImage: UIImage,
        jpegQuality: CGFloat = 0.92,
        source: String = "offline"
    ) throws -> DiveEditorRecentEntry {
        let id = UUID().uuidString
        let thumbSize: CGFloat = 200
        let thumb = fullImage.downscaled(maxSide: thumbSize) ?? fullImage
        guard let fullData = fullImage.jpegData(compressionQuality: jpegQuality),
              let thumbData = thumb.jpegData(compressionQuality: 0.82) else {
            throw NSError(domain: "DiveEditorRecentStore", code: 1, userInfo: [NSLocalizedDescriptionKey: "encode failed"])
        }
        let fullName = "\(id)_full.jpg"
        let thumbName = "\(id)_thumb.jpg"
        try fullData.write(to: rootDir.appendingPathComponent(fullName))
        try thumbData.write(to: rootDir.appendingPathComponent(thumbName))

        let entry = DiveEditorRecentEntry(
            id: id,
            createdAt: Date(),
            thumbnailFilename: thumbName,
            kind: .image,
            processingSource: source,
            needsSync: true
        )
        persistInserting(entry)
        return entry
    }

    /// Saves processed MP4 and a small thumbnail; returns new entry.
    func saveExport(videoURL: URL, source: String = "offline") throws -> DiveEditorRecentEntry {
        let id = UUID().uuidString
        let thumbName = "\(id)_thumb.jpg"
        let fullName = "\(id)_full.mp4"

        let destVideoURL = rootDir.appendingPathComponent(fullName)
        if fm.fileExists(atPath: destVideoURL.path) {
            try? fm.removeItem(at: destVideoURL)
        }
        try fm.copyItem(at: videoURL, to: destVideoURL)

        let asset = AVAsset(url: destVideoURL)
        let generator = AVAssetImageGenerator(asset: asset)
        generator.appliesPreferredTrackTransform = true
        let time = CMTime(seconds: 0, preferredTimescale: 600)
        let cgImage = try generator.copyCGImage(at: time, actualTime: nil)
        let image = UIImage(cgImage: cgImage)
        let thumbSize: CGFloat = 200
        let thumb = image.downscaled(maxSide: thumbSize) ?? image
        guard let thumbData = thumb.jpegData(compressionQuality: 0.82) else {
            throw NSError(domain: "DiveEditorRecentStore", code: 1, userInfo: [NSLocalizedDescriptionKey: "encode failed"])
        }
        try thumbData.write(to: rootDir.appendingPathComponent(thumbName))

        let entry = DiveEditorRecentEntry(
            id: id,
            createdAt: Date(),
            thumbnailFilename: thumbName,
            kind: .video,
            processingSource: source,
            needsSync: true
        )
        persistInserting(entry)
        return entry
    }

    func loadFullVideo(for entry: DiveEditorRecentEntry) -> URL? {
        guard entry.kind == .video else { return nil }
        let url = fullVideoURL(for: entry)
        if fm.fileExists(atPath: url.path) { return url }
        if let path = entry.remoteMediaPath,
           let abs = NetworkService.shared.fullImageURL(from: path),
           let remote = URL(string: abs) {
            return remote
        }
        return nil
    }

    func update(_ entry: DiveEditorRecentEntry) {
        var list = loadEntries()
        if let idx = list.firstIndex(where: { $0.id == entry.id }) {
            list[idx] = entry
        } else {
            list.insert(entry, at: 0)
        }
        persist(list)
    }

    func mergeRemote(_ items: [ProcessedMediaDTO]) {
        var list = loadEntries()
        var byId = Dictionary(uniqueKeysWithValues: list.map { ($0.id, $0) })
        for item in items {
            let kind: DiveEditorRecentKind = item.kind == "video" ? .video : .image
            var entry = byId[item.clientId] ?? DiveEditorRecentEntry(
                id: item.clientId,
                createdAt: item.createdAt,
                thumbnailFilename: "\(item.clientId)_thumb.jpg",
                kind: kind,
                processingSource: item.source,
                needsSync: false
            )
            entry.remoteId = item.id
            entry.remoteMediaPath = item.mediaPath
            entry.remoteThumbnailPath = item.thumbnailPath
            entry.processingSource = item.source
            entry.needsSync = false
            byId[item.clientId] = entry
            cacheRemoteFilesIfNeeded(entry)
        }
        list = Array(byId.values).sorted { $0.createdAt > $1.createdAt }
        if list.count > maxEntries { list = Array(list.prefix(maxEntries)) }
        persist(list)
    }

    func delete(entry: DiveEditorRecentEntry) {
        var list = loadEntries()
        list.removeAll { $0.id == entry.id }
        persist(list)

        try? fm.removeItem(at: thumbnailURL(for: entry))
        let full = entry.kind == .image ? fullImageURL(for: entry) : fullVideoURL(for: entry)
        try? fm.removeItem(at: full)
    }

    /// Wipe gallery + on-disk exports so the next account cannot see or re-upload prior media.
    func clearSession() {
        let entries = loadEntries()
        UserDefaults.standard.removeObject(forKey: entriesKey)
        for entry in entries {
            try? fm.removeItem(at: thumbnailURL(for: entry))
            let full = entry.kind == .image ? fullImageURL(for: entry) : fullVideoURL(for: entry)
            try? fm.removeItem(at: full)
        }
        // Drop any orphaned DiveEditor files left after partial writes.
        if let kids = try? fm.contentsOfDirectory(at: rootDir, includingPropertiesForKeys: nil) {
            for url in kids {
                try? fm.removeItem(at: url)
            }
        }
    }

    private func persistInserting(_ entry: DiveEditorRecentEntry) {
        var list = loadEntries()
        list.insert(entry, at: 0)
        if list.count > maxEntries { list = Array(list.prefix(maxEntries)) }
        persist(list)
    }

    private func persist(_ list: [DiveEditorRecentEntry]) {
        let data = try? JSONEncoder().encode(list)
        UserDefaults.standard.set(data, forKey: entriesKey)
    }

    private func cacheRemoteFilesIfNeeded(_ entry: DiveEditorRecentEntry) {
        let thumbURL = thumbnailURL(for: entry)
        if !fm.fileExists(atPath: thumbURL.path),
           let path = entry.remoteThumbnailPath ?? (entry.kind == .image ? entry.remoteMediaPath : nil),
           let abs = NetworkService.shared.fullImageURL(from: path),
           let url = URL(string: abs),
           let data = try? Data(contentsOf: url) {
            try? data.write(to: thumbURL)
        }
        if entry.kind == .image {
            let full = fullImageURL(for: entry)
            if !fm.fileExists(atPath: full.path),
               let path = entry.remoteMediaPath,
               let abs = NetworkService.shared.fullImageURL(from: path),
               let url = URL(string: abs),
               let data = try? Data(contentsOf: url) {
                try? data.write(to: full)
            }
        }
    }
}

private extension UIImage {
    func downscaled(maxSide: CGFloat) -> UIImage? {
        let m = max(size.width, size.height)
        guard m > maxSide else { return self }
        let scale = maxSide / m
        let nw = size.width * scale
        let nh = size.height * scale
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: nw, height: nh))
        return renderer.image { _ in draw(in: CGRect(origin: .zero, size: CGSize(width: nw, height: nh))) }
    }
}
