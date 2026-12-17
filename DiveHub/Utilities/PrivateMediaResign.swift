//
//  PrivateMediaResign.swift
//  DiveHub
//
//  Coil parity: on 401/403 for `/api/media/private/…` or signed
//  `/api/media/files/…`, POST /api/media/resign once and retry.
//  Covers AsyncImage (URLProtocol) and RemoteImageView (expired 7d feed TTL).
//

import Foundation

enum PrivateMediaResign {
    static let resignAttemptHeader = "X-DiveHub-Media-Resign"

    /// Registers a URLProtocol so SwiftUI `AsyncImage` (URLSession.shared) gets
    /// the same one-shot resign behaviour as Android Coil.
    static func registerURLProtocolIfNeeded() {
        _ = installer
    }

    private static let installer: Void = {
        URLProtocol.registerClass(PrivateMediaResignURLProtocol.self)
    }()

    static func isPrivateMediaPath(_ path: String) -> Bool {
        path.contains("/media/private/")
    }

    static func isPublicMediaPath(_ path: String) -> Bool {
        path.contains("/media/files/")
    }

    static func isResignableMediaPath(_ path: String) -> Bool {
        isPrivateMediaPath(path) || isPublicMediaPath(path)
    }

    static func isPrivateMediaURL(_ url: URL) -> Bool {
        isPrivateMediaPath(url.path)
    }

    static func isResignableMediaURL(_ url: URL) -> Bool {
        isResignableMediaPath(url.path)
    }

    /// Absolute API origin (no trailing slash), matching NetworkService.baseURL.
    /// Release ignores UserDefaults override (poisoned base must not steal tokens).
    static func apiBaseURL() -> String {
        #if DEBUG
        let key = NetworkService.apiBaseURLUserDefaultsKey
        let raw = UserDefaults.standard.string(forKey: key)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !raw.isEmpty {
            let saved = raw.hasSuffix("/") ? String(raw.dropLast()) : raw
            #if !targetEnvironment(simulator)
            let lower = saved.lowercased()
            if lower.hasPrefix("http://127.0.0.1") || lower.hasPrefix("http://localhost") {
                // Device loopback is usually wrong — fall through to production.
            } else {
                return saved
            }
            #else
            return saved
            #endif
        }
        #endif
        return "https://api.dive-hub.ru"
    }

    /// POST /api/media/resign. Returns a fresh relative signed path, or nil.
    static func resignURL(_ expiredURL: String) -> String? {
        let token = KeychainService.shared.getAccessToken()?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        guard !token.isEmpty else { return nil }
        let base = apiBaseURL()
        guard let endpoint = URL(string: base + "/api/media/resign") else { return nil }

        var request = URLRequest(url: endpoint)
        request.httpMethod = "POST"
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        let body: [String: String] = ["url": expiredURL]
        request.httpBody = try? JSONSerialization.data(withJSONObject: body)

        let semaphore = DispatchSemaphore(value: 0)
        var result: String?
        // Session without our URLProtocol — avoid recursive resign intercept.
        let session = URLSession(configuration: .ephemeral)
        let task = session.dataTask(with: request) { data, response, _ in
            defer { semaphore.signal() }
            guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode),
                  let data,
                  let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let url = (obj["url"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines),
                  !url.isEmpty
            else { return }
            result = url
        }
        task.resume()
        _ = semaphore.wait(timeout: .now() + 20)
        return result
    }

    /// Absolute URL for a resign response path (relative or absolute).
    static func absoluteMediaURL(from pathOrURL: String) -> URL? {
        let trimmed = pathOrURL.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        if trimmed.hasPrefix("http://") || trimmed.hasPrefix("https://") {
            return URL(string: trimmed)
        }
        let base = apiBaseURL()
        if trimmed.hasPrefix("/") {
            return URL(string: base + trimmed)
        }
        return URL(string: base + "/" + trimmed)
    }

    /// Attach access JWT for conversation-scoped private media (`?cid=` ACL)
    /// and authenticated public-media resign when required.
    static func applyAccessToken(to request: inout URLRequest) {
        guard let url = request.url, isResignableMediaURL(url) else { return }
        if request.value(forHTTPHeaderField: "Authorization") != nil { return }
        let token = KeychainService.shared.getAccessToken()?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        guard !token.isEmpty else { return }
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
    }

    /// Load image bytes; on resignable media 401/403, resign once and retry.
    static func loadData(from url: URL) async throws -> (Data, URLResponse) {
        var first = URLRequest(url: url)
        applyAccessToken(to: &first)
        let (data, response) = try await URLSession.shared.data(for: first)
        guard let http = response as? HTTPURLResponse,
              http.statusCode == 401 || http.statusCode == 403,
              isResignableMediaURL(url)
        else {
            return (data, response)
        }
        guard let resigned = resignURL(url.absoluteString),
              let next = absoluteMediaURL(from: resigned)
        else {
            return (data, response)
        }
        var retry = URLRequest(url: next)
        retry.setValue("1", forHTTPHeaderField: resignAttemptHeader)
        applyAccessToken(to: &retry)
        return try await URLSession.shared.data(for: retry)
    }
}

// MARK: - URLProtocol (AsyncImage / URLSession.shared)

/// One-shot resign for `/media/private/` or `/media/files/` 401/403 — mirrors Android Coil.
final class PrivateMediaResignURLProtocol: URLProtocol {
    private static let handledKey = "PrivateMediaResignURLProtocol.handled"
    private var dataTask: URLSessionDataTask?

    override class func canInit(with request: URLRequest) -> Bool {
        if URLProtocol.property(forKey: handledKey, in: request) != nil {
            return false
        }
        guard let url = request.url else { return false }
        return PrivateMediaResign.isResignableMediaURL(url)
    }

    override class func canonicalRequest(for request: URLRequest) -> URLRequest {
        request
    }

    override func startLoading() {
        guard let url = request.url else {
            client?.urlProtocol(self, didFailWithError: URLError(.badURL))
            return
        }

        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = []
        let session = URLSession(configuration: config)

        var first = request
        if let mutable = (request as NSURLRequest).mutableCopy() as? NSMutableURLRequest {
            URLProtocol.setProperty(true, forKey: Self.handledKey, in: mutable)
            first = mutable as URLRequest
        }
        PrivateMediaResign.applyAccessToken(to: &first)

        dataTask = session.dataTask(with: first) { [weak self] data, response, error in
            guard let self else { return }
            if let error {
                self.client?.urlProtocol(self, didFailWithError: error)
                return
            }
            let http = response as? HTTPURLResponse
            let status = http?.statusCode ?? 0
            let alreadyResigned = self.request.value(forHTTPHeaderField: PrivateMediaResign.resignAttemptHeader) != nil
            if (status == 401 || status == 403),
               !alreadyResigned,
               PrivateMediaResign.isResignableMediaURL(url),
               let resigned = PrivateMediaResign.resignURL(url.absoluteString),
               let nextURL = PrivateMediaResign.absoluteMediaURL(from: resigned)
            {
                var retry = URLRequest(url: nextURL)
                retry.httpMethod = self.request.httpMethod
                retry.allHTTPHeaderFields = self.request.allHTTPHeaderFields
                retry.setValue("1", forHTTPHeaderField: PrivateMediaResign.resignAttemptHeader)
                PrivateMediaResign.applyAccessToken(to: &retry)
                if let mutable = (retry as NSURLRequest).mutableCopy() as? NSMutableURLRequest {
                    URLProtocol.setProperty(true, forKey: Self.handledKey, in: mutable)
                    retry = mutable as URLRequest
                }
                self.dataTask = session.dataTask(with: retry) { [weak self] data2, response2, error2 in
                    guard let self else { return }
                    self.finish(data: data2, response: response2, error: error2)
                }
                self.dataTask?.resume()
                return
            }
            self.finish(data: data, response: response, error: nil)
        }
        dataTask?.resume()
    }

    override func stopLoading() {
        dataTask?.cancel()
        dataTask = nil
    }

    private func finish(data: Data?, response: URLResponse?, error: Error?) {
        if let error {
            client?.urlProtocol(self, didFailWithError: error)
            return
        }
        if let response {
            client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .allowed)
        }
        if let data {
            client?.urlProtocol(self, didLoad: data)
        }
        client?.urlProtocolDidFinishLoading(self)
    }
}
