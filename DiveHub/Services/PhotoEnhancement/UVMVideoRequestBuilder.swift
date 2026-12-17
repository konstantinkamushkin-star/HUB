//
//  UVMVideoRequestBuilder.swift
//  DiveHub
//
//  Builds UVM video process URL + multipart body on disk (shared by foreground
//  helpers and background URLSession).
//

import Foundation

enum UVMVideoRequestBuilder {
    static let sessionIdentifier = "ru.divehub.uvm.video"

    enum Timeouts {
        static func requestSeconds() -> TimeInterval { 3600 }
        static func resourceSeconds() -> TimeInterval { 10_800 }
    }

    /// Nest `/api/v1/process/video/{engine}` or direct UVM `:8010/v1/process/video/{engine}`.
    static func processVideoURL(
        baseURLString: String,
        engine: String,
        videoMode: String = "fast",
        sampleFrames: Int = 12,
        maxSide: Int = 1280
    ) -> URL? {
        let trimmed = baseURLString.trimmingCharacters(in: .whitespacesAndNewlines)
        let normalized = trimmed.hasSuffix("/") ? String(trimmed.dropLast()) : trimmed
        let pathEngine = engine.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? engine
        let fullPath: String
        if isDirectUnderwaterVisionHost(normalized) {
            fullPath = "\(normalized)/v1/process/video/\(pathEngine)"
        } else {
            let withApi = normalized.hasSuffix("/api") ? normalized : "\(normalized)/api"
            fullPath = "\(withApi)/v1/process/video/\(pathEngine)"
        }
        var c = URLComponents(string: fullPath)
        c?.queryItems = [
            URLQueryItem(name: "video_mode", value: videoMode),
            URLQueryItem(name: "sample_frames", value: String(sampleFrames)),
            URLQueryItem(name: "max_side", value: String(maxSide)),
        ]
        return c?.url
    }

    static func isDirectUnderwaterVisionHost(_ base: String) -> Bool {
        let b = base.trimmingCharacters(in: .whitespacesAndNewlines)
        if b.hasSuffix(":8010") { return true }
        guard let u = URL(string: b) else { return b.contains(":8010") }
        if u.port == 8010 { return true }
        return false
    }

    /// Writes multipart body to `bodyURL`. Returns Content-Type header value.
    @discardableResult
    static func writeMultipartBody(
        videoFileURL: URL,
        bodyURL: URL,
        boundary: String = UUID().uuidString
    ) throws -> String {
        let videoData = try Data(contentsOf: videoFileURL)
        return try writeMultipartBody(videoData: videoData, bodyURL: bodyURL, boundary: boundary)
    }

    @discardableResult
    static func writeMultipartBody(
        videoData: Data,
        bodyURL: URL,
        boundary: String = UUID().uuidString
    ) throws -> String {
        if FileManager.default.fileExists(atPath: bodyURL.path) {
            try FileManager.default.removeItem(at: bodyURL)
        }
        FileManager.default.createFile(atPath: bodyURL.path, contents: nil)
        let handle = try FileHandle(forWritingTo: bodyURL)
        defer { try? handle.close() }

        func write(_ s: String) throws {
            guard let d = s.data(using: .utf8) else { throw CocoaError(.fileWriteUnknown) }
            try handle.write(contentsOf: d)
        }

        try write("--\(boundary)\r\n")
        try write("Content-Disposition: form-data; name=\"video\"; filename=\"video.mp4\"\r\n")
        try write("Content-Type: video/mp4\r\n\r\n")
        try handle.write(contentsOf: videoData)
        try write("\r\n--\(boundary)--\r\n")
        return "multipart/form-data; boundary=\(boundary)"
    }

    static func makeUploadRequest(
        url: URL,
        contentType: String,
        authorizationBearer: String? = nil
    ) -> URLRequest {
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.cachePolicy = .reloadIgnoringLocalCacheData
        request.timeoutInterval = Timeouts.resourceSeconds()
        request.setValue(contentType, forHTTPHeaderField: "Content-Type")
        // Nest `/api/v1/process/video` requires JWT; direct UVM :8010 does not.
        if let token = authorizationBearer?.trimmingCharacters(in: .whitespacesAndNewlines),
           !token.isEmpty {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        return request
    }

    /// Bearer for Nest-proxied UVM only (skip when talking to Python on :8010).
    static func nestProxyAuthorizationBearer(
        baseURLString: String,
        accessToken: String?
    ) -> String? {
        guard !isDirectUnderwaterVisionHost(baseURLString) else { return nil }
        let token = accessToken?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return token.isEmpty ? nil : token
    }

    /// Same ftyp sniff as `UnderwaterVideoProcessing.isMP4`.
    static func isMP4(_ data: Data) -> Bool {
        guard data.count >= 12 else { return false }
        let tag = data.subdata(in: 4..<8)
        return String(data: tag, encoding: .ascii) == "ftyp"
    }

    static func isMP4File(at url: URL) -> Bool {
        guard let handle = try? FileHandle(forReadingFrom: url) else { return false }
        defer { try? handle.close() }
        guard let head = try? handle.read(upToCount: 12), head.count >= 12 else { return false }
        return isMP4(head)
    }
}
