//
//  NetworkService.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation
import Combine
import CoreLocation

struct EmptyResponse: Codable {}

struct ProcessedMediaDTO: Codable, Identifiable {
    let id: String
    let clientId: String
    let kind: String
    let source: String
    let engine: String?
    let mediaPath: String
    let thumbnailPath: String?
    let createdAt: Date
}

enum FriendRequestError: LocalizedError {
    case alreadyExists
    
    var errorDescription: String? {
        switch self {
        case .alreadyExists:
            return LocalizationService.shared.localizedString("friendRequestExists", table: "errors")
        }
    }
}

enum NetworkError: LocalizedError {
    case invalidURL
    case noData
    case decodingError
    case serverError(Int)
    /// NestJS / Nest-подобный JSON: `{ "message": "..." }` или `[String]` — показываем в UI.
    case serverErrorWithDetail(Int, String)
    /// Ответ UVM/FastAPI с телом JSON (`detail` / `error`) — удобно диагностировать 400 на устройстве.
    case visionModuleHTTPError(statusCode: Int, message: String)
    case networkUnavailable
    case unknown(Error)
    
    var errorDescription: String? {
        let L = LocalizationService.shared
        switch self {
        case .invalidURL:
            return L.localizedString("networkInvalidURL", table: "errors")
        case .noData:
            return L.localizedString("networkNoData", table: "errors")
        case .decodingError:
            return L.localizedString("networkDecoding", table: "errors")
        case .serverError:
            return L.localizedString("serverError", table: "errors")
        case .serverErrorWithDetail(_, let message):
            return Self.userFacingAPIMessage(message)
        case .visionModuleHTTPError(_, let message):
            let trimmed = message.trimmingCharacters(in: .whitespacesAndNewlines)
            return trimmed.isEmpty ? L.localizedString("serverError", table: "errors") : trimmed
        case .networkUnavailable:
            return L.localizedString("noInternetConnection", table: "errors")
        case .unknown(let error):
            if Self.isTransportLikelyNoInternet(error) {
                return L.localizedString("noInternetConnection", table: "errors")
            }
            return error.localizedDescription
        }
    }

    /// SwiftUI `.task` cancellation and URLSession cancel — not a user-facing failure.
    static func isCancellation(_ error: Error) -> Bool {
        if error is CancellationError { return true }
        if let urlError = error as? URLError, urlError.code == .cancelled { return true }
        if case .unknown(let inner) = error as? NetworkError {
            return isCancellation(inner)
        }
        let ns = error as NSError
        return ns.domain == NSURLErrorDomain && ns.code == NSURLErrorCancelled
    }

    /// HTTP 409 Conflict (e.g. concurrent inventory checkout).
    static func isConflict(_ error: Error) -> Bool {
        switch error as? NetworkError {
        case .serverError(409), .serverErrorWithDetail(409, _):
            return true
        default:
            return false
        }
    }

    /// Типичные сбои транспорта, когда HTTP-ответа нет (офлайн, DNS, таймаут).
    static func isTransportLikelyNoInternet(_ error: Error) -> Bool {
        if let urlError = error as? URLError {
            switch urlError.code {
            case .notConnectedToInternet, .networkConnectionLost, .cannotConnectToHost,
                 .cannotFindHost, .dnsLookupFailed, .internationalRoamingOff, .dataNotAllowed,
                 .timedOut:
                return true
            default:
                break
            }
        }
        let ns = error as NSError
        if ns.domain == NSURLErrorDomain {
            switch ns.code {
            case NSURLErrorNotConnectedToInternet, NSURLErrorNetworkConnectionLost,
                 NSURLErrorCannotConnectToHost, NSURLErrorCannotFindHost, NSURLErrorDNSLookupFailed,
                 NSURLErrorInternationalRoamingOff, NSURLErrorDataNotAllowed, NSURLErrorTimedOut:
                return true
            default:
                break
            }
        }
        return false
    }

    /// Текст для алертов: `NetworkError` уже локализован; сырые `URLError` из `URLSession` иначе часто дают **английский** системный текст даже при `ru` locale.
    static func userFacingMessage(_ error: Error) -> String {
        let L = LocalizationService.shared
        if let ne = error as? NetworkError {
            return ne.errorDescription ?? L.localizedString("networkError", table: "errors")
        }
        let ns = error as NSError
        if ns.domain == NSURLErrorDomain, ns.code == NSURLErrorCancelled {
            return error.localizedDescription
        }
        if error is URLError || ns.domain == NSURLErrorDomain {
            // Таймаут ≠ «нет интернета» — иначе пользователь видит ложное сообщение при долгом UVM/Nest.
            if let u = error as? URLError, u.code == .timedOut {
                return L.localizedString("networkRequestTimedOut", table: "errors")
            }
            if ns.domain == NSURLErrorDomain, ns.code == NSURLErrorTimedOut {
                return L.localizedString("networkRequestTimedOut", table: "errors")
            }
            if isTransportLikelyNoInternet(error) {
                return L.localizedString("noInternetConnection", table: "errors")
            }
            return L.localizedString("networkError", table: "errors")
        }
        return error.localizedDescription
    }

    /// Текст из Nest/FastAPI без технических кодов HTTP — для экранов пользователя.
    private static func userFacingAPIMessage(_ raw: String) -> String {
        let L = LocalizationService.shared
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            return L.localizedString("serverError", table: "errors")
        }
        let lower = trimmed.lowercased()
        if lower.contains("oauth_unlink_bad_password") {
            return L.localizedString("oauthUnlinkBadPassword", table: "errors")
        }
        if lower.contains("oauth_unlink_needs_password")
            || lower.contains("set a password before unlinking") {
            return L.localizedString("oauthUnlinkNeedsPassword", table: "errors")
        }
        if lower.contains("invalid email") || lower.contains("invalid password")
            || lower.contains("invalid credentials") {
            return L.localizedString("invalidCredentials", table: "errors")
        }
        if lower == "unauthorized" {
            return L.localizedString("pleaseSignIn", table: "errors")
        }
        if lower.contains("too many requests") || lower.contains("throttl") {
            return L.localizedString("tooManyRequests", table: "errors")
        }
        if lower.contains("file too large") || lower.contains("too large file") {
            return L.localizedString("fileTooLarge", table: "errors")
        }
        if lower.contains("email") && (lower.contains("already") || lower.contains("exist")
            || lower.contains("taken") || lower.contains("registered") || lower.contains("duplicate")) {
            return L.localizedString("emailAlreadyExists", table: "errors")
        }
        if lower.contains("forbidden") || lower.contains("not allowed") || lower.contains("permission denied") {
            return L.localizedString("editProfileNoPermission", table: "errors")
        }
        if lower.contains("token expired") || lower.contains("invalid token") {
            return L.localizedString("pleaseSignIn", table: "errors")
        }
        if lower.contains("invalid verification code") {
            return L.localizedString("invalidVerificationCode", table: "errors")
        }
        if lower.contains("verification code") && lower.contains("expired") {
            return L.localizedString("verificationCodeExpired", table: "errors")
        }
        if lower.contains("verification code") && lower.contains("not found") {
            return L.localizedString("verificationCodeNotFound", table: "errors")
        }
        // NestJS 404: "Cannot GET /path" — сбой загрузки.
        if lower.contains("cannot get") {
            return L.localizedString("errorLoadingData", table: "errors")
        }
        // Ошибки маршрута к профилю — дружелюбный текст; «Cannot POST /api/chat/...» и т.п. сюда не попадают.
        if (lower.contains("cannot patch") || lower.contains("cannot post")
            || lower.contains("cannot put") || lower.contains("cannot delete"))
            && (lower.contains("/users/") || lower.contains("/user/") || lower.contains("profile")) {
            return L.localizedString("editProfileSaveFailed", table: "errors")
        }
        return trimmed.replacingOccurrences(
            of: #"\s*\(HTTP\s*\d+\)\s*$"#,
            with: "",
            options: .regularExpression
        )
        .replacingOccurrences(
            of: #"^HTTP\s*\d+\s*[—\-:]\s*"#,
            with: "",
            options: .regularExpression
        )
        .trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

/// Прогресс обработки видео на UVM (загрузка → сервер → скачивание); ETA — экстраполяция по текущей доле.
struct VideoUnderwaterProcessingProgress: Sendable {
    /// 0...1
    var fraction01: Double
    /// Оценка оставшегося времени, сек.
    var estimatedSecondsRemaining: TimeInterval
}

class NetworkService {
    static let shared = NetworkService()

    struct UnderwaterPhotoProfile: Sendable {
        let engine: String
        let strength: Double?
        let mode: String?
    }

    /// Production default — Bech engine alias on server (`ai2`).
    static let cardLookProfile = UnderwaterPhotoProfile(
        engine: "ai2",
        strength: nil,
        mode: nil
    )

    /// Production Nest API (TLS). WebSocket: `https` → `wss` в `chatWebSocketURL`.
    nonisolated private static let productionAPIBaseURL = "https://api.dive-hub.ru"
    
    /// Пусто → встроенный default. Без завершающего `/`. Профиль → «Сервер (разработка)» в DEBUG.
    nonisolated static let apiBaseURLUserDefaultsKey = "networkServiceAPIBaseURL"
    
    /// Базовый URL веб-админки (Next `admin-web`), без завершающего `/`. Пусто в UserDefaults → выводится из `baseURL` (`api.*` → `admin.*`).
    static let adminWebBaseURLUserDefaultsKey = "networkServiceAdminWebBaseURL"
    
    /// По умолчанию — прод `productionAPIBaseURL`. DEBUG: настройки / `UserDefaults` override (симулятор/LAN).
    /// Release: ignore UserDefaults so a poisoned `networkServiceAPIBaseURL` cannot steal tokens.
    var baseURL: String {
        #if DEBUG
        let raw = UserDefaults.standard.string(forKey: Self.apiBaseURLUserDefaultsKey)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !raw.isEmpty {
            let saved = raw.hasSuffix("/") ? String(raw.dropLast()) : raw
            #if !targetEnvironment(simulator)
            let lower = saved.lowercased()
            if lower.hasPrefix("http://127.0.0.1") || lower.hasPrefix("http://localhost") {
                // На iPhone loopback — это сам телефон; часто остаётся после симулятора / ошибки в настройках.
            } else {
                return saved
            }
            #else
            return saved
            #endif
        }
        #endif
        return Self.productionAPIBaseURL
    }
    
    /// База для `WKWebView` с админ-панелью (совпадает с деплоем `admin-web`).
    /// Release: ignore UserDefaults so a poisoned override cannot open a phishing panel.
    var adminWebBaseURL: String {
        #if DEBUG
        let raw = UserDefaults.standard.string(forKey: Self.adminWebBaseURLUserDefaultsKey)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !raw.isEmpty {
            return raw.hasSuffix("/") ? String(raw.dropLast()) : raw
        }
        #endif
        return Self.derivedAdminWebBaseURL(fromAPIBase: baseURL)
    }
    
    /// Точка входа панели: `/dashboard` (как после логина в `admin-web`).
    /// `cacheBust` — уникальный query, чтобы WKWebView не отдавал старый кэш после деплоя Next.
    func adminPanelDashboardURL(cacheBust: Int? = nil) -> URL? {
        var path = adminWebBaseURL + "/dashboard"
        if let cb = cacheBust {
            path += "?_cb=\(cb)"
        }
        return URL(string: path)
    }
    
    /// Прод: панель на корневом домене `https://dive-hub.ru` (путь `/dashboard`), не на поддомене `admin.*`.
    static func derivedAdminWebBaseURL(fromAPIBase api: String) -> String {
        let trimmed = api.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            return "https://dive-hub.ru"
        }
        let noSlash = trimmed.hasSuffix("/") ? String(trimmed.dropLast()) : trimmed
        if let range = noSlash.range(of: "://api.", options: .caseInsensitive) {
            return noSlash.replacingCharacters(in: range, with: "://")
        }
        let lower = noSlash.lowercased()
        if lower.contains("127.0.0.1") || lower.contains("localhost") {
            if noSlash.hasSuffix(":3000") {
                return String(noSlash.dropLast(5)) + ":3001"
            }
            return "http://127.0.0.1:3001"
        }
        return "https://dive-hub.ru"
    }
    
    private let session: URLSession
    private lazy var underwaterVisionPhotoSession: URLSession = {
        let configuration = URLSessionConfiguration.default
        configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
        configuration.urlCache = nil
        configuration.timeoutIntervalForRequest = 120
        configuration.timeoutIntervalForResource = 120
        configuration.httpMaximumConnectionsPerHost = 4
        configuration.waitsForConnectivity = true
        return URLSession(configuration: configuration)
    }()

    /// Coalesce concurrent token refreshes (avoids refresh storms).
    /// MainActor isolation serializes access between `await` points — no NSLock.
    private var inFlightRefresh: (id: UUID, task: Task<String, Error>)?

    /// Bumped on login / logout / clear so an in-flight refresh that started
    /// before sign-out cannot rewrite Keychain (Android `sessionEpoch` parity).
    private var sessionEpoch: UInt64 = 0
    private let sessionEpochLock = NSLock()
    
    private init() {
        let configuration = URLSessionConfiguration.default
        configuration.timeoutIntervalForRequest = 120
        configuration.timeoutIntervalForResource = 300
        configuration.httpShouldUsePipelining = false
        configuration.waitsForConnectivity = true
        self.session = URLSession(configuration: configuration)
    }

    // MARK: - URL Helper
    
    /// Converts a relative image URL path to a full URL
    /// - Parameter path: The image path (can be relative like "/uploads/..." or already a full URL)
    /// - Returns: A full URL string, or nil if the path is empty
    func fullImageURL(from path: String?) -> String? {
        guard let path = path?.trimmingCharacters(in: .whitespacesAndNewlines), !path.isEmpty else {
            return nil
        }

        // Bundled diving presets are stored as `preset:<id>` — not remote media.
        if path.hasPrefix("preset:") {
            return nil
        }

        // Local offline-queue photos (file:// or absolute path under Documents).
        if path.hasPrefix("file://") {
            return path
        }
        if path.hasPrefix("/") && !path.hasPrefix("/api/") && FileManager.default.fileExists(atPath: path) {
            return URL(fileURLWithPath: path).absoluteString
        }

        if path.hasPrefix("http://") || path.hasPrefix("https://") {
            return path
        }

        if path.hasPrefix("/") {
            return baseURL + path
        }

        return baseURL + "/" + path
    }

    /// Refresh an expired private or public media signed URL (POST /api/media/resign).
    /// Prefer `PrivateMediaResign` for image loads; exposed for callers that already hold a URL string.
    func resignPrivateMediaURL(expiredURL: String) async -> String? {
        await Task.detached {
            PrivateMediaResign.resignURL(expiredURL)
        }.value
    }

    /// Store `/api/media/files/...` in profile/feed/chat payloads instead of absolute URLs.
    /// Pass `preserveQuery: true` for private signed URLs (`?exp=&sig=&uid=`).
    func mediaRelativePath(from urlOrPath: String, preserveQuery: Bool = false) -> String {
        let trimmed = urlOrPath.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.hasPrefix("http://") || trimmed.hasPrefix("https://"),
           let url = URL(string: trimmed),
           !url.path.isEmpty {
            if preserveQuery, let query = url.query, !query.isEmpty {
                return url.path + "?" + query
            }
            return url.path
        }
        if trimmed.hasPrefix("/") {
            return trimmed
        }
        return "/" + trimmed
    }
    
    // MARK: - HTTP error body (Nest / FastAPI)
    
    nonisolated private static func extractAPIErrorMessage(from data: Data) -> String? {
        guard let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            return nil
        }
        let reason = (obj["reason"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines)
        func withReason(_ message: String) -> String {
            guard let reason, !reason.isEmpty,
                  !message.lowercased().contains(reason.lowercased()) else {
                return message
            }
            // Append machine reason so clients can detect e.g. oauth_link_required.
            return "\(message) (\(reason))"
        }
        if let m = obj["message"] as? String, !m.isEmpty { return withReason(m) }
        if let nested = obj["message"] as? [String: Any] {
            if let m = nested["message"] as? String, !m.isEmpty {
                let nestedReason = (nested["reason"] as? String) ?? reason
                if let nestedReason, !nestedReason.isEmpty,
                   !m.lowercased().contains(nestedReason.lowercased()) {
                    return "\(m) (\(nestedReason))"
                }
                return m
            }
            if let r = nested["reason"] as? String, !r.isEmpty { return r }
        }
        if let arr = obj["message"] as? [String], !arr.isEmpty {
            return withReason(arr.joined(separator: "; "))
        }
        if let detail = obj["detail"] as? String, !detail.isEmpty { return withReason(detail) }
        if let reason, !reason.isEmpty { return reason }
        return nil
    }
    
    private func httpFailureError(data: Data, statusCode: Int) -> NetworkError {
        if let msg = Self.extractAPIErrorMessage(from: data), !msg.isEmpty {
            return .serverErrorWithDetail(statusCode, msg)
        }
        return .serverError(statusCode)
    }
    
    /// Nest `ThrottlerGuard` (429). Exponential backoff so bursts from paged `getAllDiveSitesLegacy` recover instead of surfacing «Server error: 429».
    private func sessionDataWithRateLimitRetry(for request: URLRequest) async throws -> (Data, HTTPURLResponse) {
        let maxAttempts = 12
        var attempt = 0
        while true {
            attempt += 1
            let (data, response) = try await session.data(for: request)
            guard let http = response as? HTTPURLResponse else {
                throw NetworkError.unknown(NSError(domain: "NetworkService", code: -1))
            }
            if http.statusCode == 429 && attempt < maxAttempts {
                let base = min(32.0, pow(2.0, Double(attempt - 1)))
                let jitter = Double.random(in: 0...0.35)
                try await Task.sleep(nanoseconds: UInt64((base + jitter) * 1_000_000_000))
                continue
            }
            return (data, http)
        }
    }
    
    // MARK: - JSON decoding (Nest + PostgreSQL timestamp shapes)
    
    nonisolated static func apiJSONDecoder() -> JSONDecoder {
        let d = JSONDecoder()
        d.dateDecodingStrategy = .custom { decoder in
            try decodeJSONDate(from: decoder)
        }
        return d
    }
    
    private static func decodeJSONDate(from decoder: Decoder) throws -> Date {
        let c = try decoder.singleValueContainer()
        if let ms = try? c.decode(Double.self) {
            if ms > 1e15 { return Date(timeIntervalSince1970: ms / 1_000_000) }
            if ms > 1e12 { return Date(timeIntervalSince1970: ms / 1_000) }
            return Date(timeIntervalSince1970: ms)
        }
        let s = try c.decode(String.self).trimmingCharacters(in: .whitespacesAndNewlines)
        if s.isEmpty {
            throw DecodingError.dataCorruptedError(in: c, debugDescription: "Empty date string")
        }
        let isoFrac = ISO8601DateFormatter()
        isoFrac.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let d = isoFrac.date(from: s) { return d }
        let iso = ISO8601DateFormatter()
        iso.formatOptions = [.withInternetDateTime]
        if let d = iso.date(from: s) { return d }
        let df = DateFormatter()
        df.locale = Locale(identifier: "en_US_POSIX")
        df.timeZone = TimeZone(secondsFromGMT: 0)
        for format in [
            "yyyy-MM-dd",
            "yyyy-MM-dd HH:mm:ss.SSS",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm:ss.SSS",
            "yyyy-MM-dd'T'HH:mm:ss",
        ] {
            df.dateFormat = format
            if let d = df.date(from: s) { return d }
        }
        throw DecodingError.dataCorruptedError(in: c, debugDescription: "Unparseable date: \(s)")
    }
    
    // MARK: - Generic Request Method

    func request<T: Decodable>(
        endpoint: String,
        method: HTTPMethod = .get,
        headers: [String: String]? = nil,
        allowsAuthRetry: Bool = true
    ) async throws -> T {
        try await request(
            endpoint: endpoint,
            method: method,
            body: nil as String?,
            jsonBody: nil,
            headers: headers,
            allowsAuthRetry: allowsAuthRetry
        )
    }

    func request<T: Decodable, B: Encodable>(
        endpoint: String,
        method: HTTPMethod = .get,
        body: B?,
        jsonBody: Data? = nil,
        headers: [String: String]? = nil,
        allowsAuthRetry: Bool = true
    ) async throws -> T {
        let fullURL = baseURL + endpoint

        guard let url = URL(string: fullURL) else {
            throw NetworkError.invalidURL
        }

        let bodyData: Data?
        if let jsonBody {
            bodyData = jsonBody
        } else if let body {
            bodyData = try Self.encodeRequestBody(body)
        } else {
            bodyData = nil
        }

        if let bodyData, bodyData.isEmpty {
            throw NetworkError.unknown(NSError(domain: "NetworkService", code: -3, userInfo: [
                NSLocalizedDescriptionKey: "Request body is empty",
            ]))
        }

        var request = URLRequest(url: url)
        request.httpMethod = method.rawValue
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        #if DEBUG
        if fullURL.contains("127.0.0.1") || fullURL.contains("localhost") {
            request.setValue("close", forHTTPHeaderField: "Connection")
        }
        #endif

        // Add authentication token if available
        if let token = getAuthToken() {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }

        // Add custom headers
        headers?.forEach { key, value in
            request.setValue(value, forHTTPHeaderField: key)
        }

        if let bodyData {
            request.httpBody = bodyData

            #if DEBUG
            if let jsonString = String(data: bodyData, encoding: .utf8) {
                print("🌐 [NetworkService] \(method.rawValue) \(baseURL + endpoint)")
                print("📤 Request Body: \(jsonString)")
            }
            #endif
        } else {
            #if DEBUG
            print("🌐 [NetworkService] \(method.rawValue) \(baseURL + endpoint)")
            #endif
        }

        do {
            let (data, httpResponse) = try await sessionDataWithRateLimitRetry(for: request)

            #if DEBUG
            if let responseString = String(data: data, encoding: .utf8) {
                print("📥 Response [\(httpResponse.statusCode)]: \(responseString.prefix(500))")
            }
            #endif

            guard (200...299).contains(httpResponse.statusCode) else {
                // Log error response body for debugging
                if let responseString = String(data: data, encoding: .utf8) {
                    #if DEBUG
                    print("❌ [NetworkService] Error Response [\(httpResponse.statusCode)]: \(responseString)")
                    #endif
                }

                // Try to refresh token if 401 and we have a refresh token
                let isRefreshEndpoint = endpoint.contains("/auth/refresh")
                if httpResponse.statusCode == 401,
                   allowsAuthRetry,
                   !isRefreshEndpoint,
                   getAuthToken() != nil,
                   KeychainService.shared.getRefreshToken() != nil {
                    let failedAccess = getAuthToken()
                    do {
                        let newToken = try await resolveAccessTokenAfter401(failedAccessToken: failedAccess)
                        // Retry the original request with new token
                        var retryRequest = URLRequest(url: url)
                        retryRequest.httpMethod = method.rawValue
                        retryRequest.setValue("application/json", forHTTPHeaderField: "Content-Type")
                        retryRequest.setValue("Bearer \(newToken)", forHTTPHeaderField: "Authorization")
                        headers?.forEach { key, value in
                            retryRequest.setValue(value, forHTTPHeaderField: key)
                        }

                        retryRequest.httpBody = bodyData

                        let (retryData, retryHttpResponse) = try await sessionDataWithRateLimitRetry(for: retryRequest)
                        guard (200...299).contains(retryHttpResponse.statusCode) else {
                            // Post-refresh 401 may be permission/endpoint-specific — do not wipe a
                            // just-refreshed (or concurrently refreshed) valid session.
                            throw httpFailureError(data: retryData, statusCode: retryHttpResponse.statusCode)
                        }

                        let decoder = Self.apiJSONDecoder()
                        return try decoder.decode(T.self, from: retryData)
                    } catch let error as NetworkError {
                        throw error
                    } catch {
                        if NetworkError.isCancellation(error) {
                            throw CancellationError()
                        }
                        if NetworkError.isTransportLikelyNoInternet(error) {
                            throw NetworkError.networkUnavailable
                        }
                        throw error
                    }
                }

                throw httpFailureError(data: data, statusCode: httpResponse.statusCode)
            }

            let decoder = Self.apiJSONDecoder()
            do {
                let decoded = try decoder.decode(T.self, from: data)
                return decoded
            } catch let decodingError as DecodingError {
                #if DEBUG
                print("❌ [NetworkService] Decoding Error: \(decodingError)")
                #endif
                throw NetworkError.decodingError
            }
        } catch let error as NetworkError {
            throw error
        } catch {
            if NetworkError.isCancellation(error) {
                throw CancellationError()
            }
            #if DEBUG
            print("❌ [NetworkService] Unknown Error: \(error)")
            #endif
            if NetworkError.isTransportLikelyNoInternet(error) {
                throw NetworkError.networkUnavailable
            }
            throw NetworkError.unknown(error)
        }
    }

    private static func encodeRequestBody<B: Encodable>(_ body: B) throws -> Data {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        return try encoder.encode(body)
    }

    nonisolated private static func encodeJSONObject(_ object: [String: Any]) throws -> Data {
        guard JSONSerialization.isValidJSONObject(object) else {
            throw NetworkError.unknown(NSError(domain: "NetworkService", code: -2, userInfo: [
                NSLocalizedDescriptionKey: "Invalid JSON payload",
            ]))
        }
        return try JSONSerialization.data(withJSONObject: object, options: [])
    }

    func request<T: Decodable>(
        endpoint: String,
        method: HTTPMethod = .get,
        jsonBody: Data?,
        headers: [String: String]? = nil,
        allowsAuthRetry: Bool = true
    ) async throws -> T {
        try await request(
            endpoint: endpoint,
            method: method,
            body: nil as String?,
            jsonBody: jsonBody,
            headers: headers,
            allowsAuthRetry: allowsAuthRetry
        )
    }
    
    // MARK: - Helper Methods
    
    func getAuthToken() -> String? {
        return KeychainService.shared.getAccessToken()
    }
    
    func saveAuthTokens(accessToken: String, refreshToken: String) {
        sessionEpochLock.lock()
        sessionEpoch &+= 1
        sessionEpochLock.unlock()
        _ = KeychainService.shared.saveAccessToken(accessToken)
        _ = KeychainService.shared.saveRefreshToken(refreshToken)
    }

    /// Current session generation — capture before refresh HTTP; refuse apply if logout advanced it.
    func peekSessionEpoch() -> UInt64 {
        sessionEpochLock.lock()
        defer { sessionEpochLock.unlock() }
        return sessionEpoch
    }

    /// Persist rotated tokens only when `expectedEpoch` still matches (logout/login race guard).
    @discardableResult
    func applyRefreshedSession(
        accessToken: String,
        refreshToken: String,
        expectedEpoch: UInt64
    ) -> Bool {
        sessionEpochLock.lock()
        defer { sessionEpochLock.unlock() }
        guard sessionEpoch == expectedEpoch else { return false }
        _ = KeychainService.shared.saveAccessToken(accessToken)
        _ = KeychainService.shared.saveRefreshToken(refreshToken)
        sessionEpoch &+= 1
        return true
    }
    
    func clearAuthTokens() {
        // Bump epoch before wipe so in-flight refresh applyRefreshedSession bails.
        sessionEpochLock.lock()
        sessionEpoch &+= 1
        sessionEpochLock.unlock()
        KeychainService.shared.clearAllTokens()
    }

    /// Drop tokens and notify auth layer — stops infinite refresh retries on a dead session.
    private func invalidateSessionAfterFailedAuth() {
        clearAuthTokens()
        NotificationCenter.default.post(name: .diveHubSessionExpired, object: nil)
    }

    /// After HTTP 401: reuse a token already rotated by a concurrent refresh, or refresh once.
    /// Session wipe only when refresh itself returns definitive 401/403 and no newer access token appeared.
    private func resolveAccessTokenAfter401(failedAccessToken: String?) async throws -> String {
        let failed = failedAccessToken?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let current = getAuthToken()?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !failed.isEmpty, !current.isEmpty, current != failed {
            return current
        }
        guard KeychainService.shared.getRefreshToken() != nil else {
            throw NetworkError.serverError(401)
        }
        do {
            return try await refreshAccessToken()
        } catch let error as NetworkError {
            switch error {
            case .serverError(401), .serverErrorWithDetail(401, _),
                 .serverError(403), .serverErrorWithDetail(403, _):
                let after = getAuthToken()?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                if !failed.isEmpty, !after.isEmpty, after != failed {
                    return after
                }
                invalidateSessionAfterFailedAuth()
            default:
                break
            }
            throw error
        }
    }
    
    func refreshAccessToken() async throws -> String {
        if let existing = inFlightRefresh {
            return try await existing.task.value
        }

        let id = UUID()
        let task = Task<String, Error> {
            try await self.performTokenRefresh()
        }
        inFlightRefresh = (id, task)

        do {
            let token = try await task.value
            if inFlightRefresh?.id == id { inFlightRefresh = nil }
            return token
        } catch {
            if inFlightRefresh?.id == id { inFlightRefresh = nil }
            throw error
        }
    }

    /// Direct refresh call — never goes through `request`'s 401→refresh path (avoids recursion).
    private func performTokenRefresh() async throws -> String {
        // Capture epoch + refresh tip together so logout mid-flight cannot resurrect.
        let epochBeforeRefresh = peekSessionEpoch()
        guard let refreshToken = KeychainService.shared.getRefreshToken() else {
            throw NetworkError.serverError(401)
        }
        // Logout may have raced between peek and Keychain read.
        if peekSessionEpoch() != epochBeforeRefresh {
            throw NetworkError.serverError(401)
        }

        struct RefreshRequest: Codable {
            let refreshToken: String
        }

        struct RefreshResponse: Codable {
            let accessToken: String
            let refreshToken: String
        }

        let response: RefreshResponse = try await request(
            endpoint: "/api/auth/refresh",
            method: .post,
            body: RefreshRequest(refreshToken: refreshToken),
            allowsAuthRetry: false
        )
        guard applyRefreshedSession(
            accessToken: response.accessToken,
            refreshToken: response.refreshToken,
            expectedEpoch: epochBeforeRefresh
        ) else {
            // Signed out (or re-logged in) while refresh was in flight — do not resurrect tip.
            throw NetworkError.serverError(401)
        }
        return response.accessToken
    }
    
    enum HTTPMethod: String {
        case get = "GET"
        case post = "POST"
        case put = "PUT"
        case delete = "DELETE"
        case patch = "PATCH"
    }
}

// MARK: - API Endpoints

extension NetworkService {
    // Dive Sites
    func getDiveSites(filters: DiveSiteFilters? = nil, page: Int? = nil, limit: Int? = nil) async throws -> [DiveSite] {
        var endpoint = "/api/dive-sites"
        
        // Add language parameter for localization
        let language = LocalizationService.shared.currentLanguage.rawValue
        var queryItems: [URLQueryItem] = [URLQueryItem(name: "language", value: language)]
        
        // Add pagination parameters if provided
        if let page = page {
            queryItems.append(URLQueryItem(name: "page", value: String(page)))
        }
        if let limit = limit {
            queryItems.append(URLQueryItem(name: "limit", value: String(limit)))
        }
        
        if let filters = filters {
            // Only add non-nil filters
            // Backend expects diveTypes as array parameter (multiple values)
            // For arrays in query strings, NestJS expects multiple query items with the same name
            if let siteType = filters.siteType {
                // Add multiple query items with the same name for array support
                // NestJS will parse this as an array
                queryItems.append(URLQueryItem(name: "diveTypes", value: siteType.rawValue))
            }
            if let difficulty = filters.difficulty {
                // Map DifficultyLevel enum to backend expected format (1-4)
                let difficultyValue: Int
                switch difficulty {
                case .beginner: difficultyValue = 1
                case .intermediate: difficultyValue = 2
                case .advanced: difficultyValue = 3
                case .expert: difficultyValue = 4
                }
                queryItems.append(URLQueryItem(name: "difficultyLevel", value: String(difficultyValue)))
            }
            // Backend expects minDepth (not depthMin)
            if let minDepth = filters.minDepth {
                queryItems.append(URLQueryItem(name: "minDepth", value: String(minDepth)))
            }
            // Backend expects maxDepth (not depthMax)
            if let maxDepth = filters.maxDepth {
                queryItems.append(URLQueryItem(name: "maxDepth", value: String(maxDepth)))
            }
            if let minRating = filters.minRating {
                queryItems.append(URLQueryItem(name: "minRating", value: String(minRating)))
            }
            if let country = filters.country, !country.isEmpty {
                queryItems.append(URLQueryItem(name: "country", value: country))
            }
        }
            
        // Build query string manually with proper URL encoding
        // For arrays in NestJS with ParseArrayPipe, we can use comma-separated values
        // Format: diveTypes=wall,reef OR diveTypes=wall&diveTypes=reef
        // ParseArrayPipe with separator: ',' expects comma-separated values
        if !queryItems.isEmpty {
            var queryParts: [String] = []
            
            for item in queryItems {
                let name = item.name.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? item.name
                let value = (item.value ?? "").addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ""
                
                // For diveTypes array, ParseArrayPipe with separator: ',' expects comma-separated values
                // But since we only have one value, we can send it directly
                // The pipe will parse it as an array with one element
                queryParts.append("\(name)=\(value)")
            }
            
            let queryString = queryParts.joined(separator: "&")
            endpoint = "\(endpoint)?\(queryString)"
            
            #if DEBUG
            print("🔍 [NetworkService] getDiveSites with filters: endpoint=\(endpoint), filters=\(String(describing: filters)), page=\(String(describing: page)), limit=\(String(describing: limit))")
            #endif
        }
        
        let result: [DiveSite] = try await request(endpoint: endpoint)
        return result
    }

    /// Paginated explore list with filters, sort, and total (`GET /api/dive-sites/explore`).
    struct DiveSitesExploreEnvelope: Codable {
        let success: Bool
        let data: [DiveSite]
        let total: Int
        let page: Int
        let limit: Int
    }

    struct DiveCentersExploreEnvelope: Codable {
        let success: Bool
        let data: [DiveCenter]
        let total: Int
        let page: Int
        let limit: Int
    }

    struct ShopsExploreEnvelope: Codable {
        let success: Bool
        let data: [Shop]
        let total: Int
        let page: Int
        let limit: Int
    }

    private static func exploreSortParam(_ sortOption: ExploreSortOption) -> String {
        switch sortOption {
        case .distance: return "distance"
        case .rating: return "rating"
        case .name: return "name"
        case .reviewCount: return "reviews"
        }
    }

    private static func encodedQueryString(_ items: [URLQueryItem]) -> String {
        items.compactMap { item -> String? in
            guard let value = item.value else { return nil }
            let encodedName = item.name.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? item.name
            let encodedValue = value.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? value
            return "\(encodedName)=\(encodedValue)"
        }.joined(separator: "&")
    }

    func getDiveSitesExplorePage(
        filters: DiveSiteFilters,
        searchQuery: String,
        page: Int,
        limit: Int,
        sortOption: ExploreSortOption,
        userLocation: CLLocation?
    ) async throws -> (sites: [DiveSite], total: Int) {
        let language = LocalizationService.shared.currentLanguage.rawValue
        var queryItems: [URLQueryItem] = [
            URLQueryItem(name: "language", value: language),
            URLQueryItem(name: "page", value: String(max(1, page))),
            URLQueryItem(name: "limit", value: String(min(100, max(1, limit)))),
        ]

        let sortParam: String
        switch sortOption {
        case .distance: sortParam = "distance"
        case .rating: sortParam = "rating"
        case .name: sortParam = "name"
        case .reviewCount: sortParam = "reviews"
        }
        queryItems.append(URLQueryItem(name: "sort", value: sortParam))

        if sortOption == .distance, let u = userLocation {
            queryItems.append(URLQueryItem(name: "userLat", value: String(u.coordinate.latitude)))
            queryItems.append(URLQueryItem(name: "userLng", value: String(u.coordinate.longitude)))
        }

        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        if !q.isEmpty {
            queryItems.append(URLQueryItem(name: "q", value: q))
        }

        if let country = filters.country, !country.isEmpty {
            queryItems.append(URLQueryItem(name: "country", value: country))
        }
        if let siteType = filters.siteType {
            queryItems.append(URLQueryItem(name: "diveTypes", value: siteType.rawValue))
        }
        if let difficulty = filters.difficulty {
            let difficultyValue: Int
            switch difficulty {
            case .beginner: difficultyValue = 1
            case .intermediate: difficultyValue = 2
            case .advanced: difficultyValue = 3
            case .expert: difficultyValue = 4
            }
            queryItems.append(URLQueryItem(name: "difficultyLevel", value: String(difficultyValue)))
        }
        if let minDepth = filters.minDepth, minDepth > 0 {
            queryItems.append(URLQueryItem(name: "minDepth", value: String(minDepth)))
        }
        if let maxDepth = filters.maxDepth, maxDepth > 0 {
            queryItems.append(URLQueryItem(name: "maxDepth", value: String(maxDepth)))
        }
        if let minRating = filters.minRating, minRating > 0 {
            queryItems.append(URLQueryItem(name: "minRating", value: String(minRating)))
        }

        var queryParts: [String] = []
        for item in queryItems {
            let name = item.name.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? item.name
            let value = (item.value ?? "").addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ""
            queryParts.append("\(name)=\(value)")
        }
        let queryString = queryParts.joined(separator: "&")

        // v1 — основной путь; legacy `/api/dive-sites/explore` — запасной (старые прокси/сборки).
        let tryEndpoints = [
            "/api/v1/dive-sites/explore?\(queryString)",
            "/api/dive-sites/explore?\(queryString)",
        ]

        var lastError: Error?
        for ep in tryEndpoints {
            do {
                let envelope: DiveSitesExploreEnvelope = try await request(endpoint: ep)
                return (envelope.data, envelope.total)
            } catch {
                lastError = error
                if Self.isHttpNotFoundForExploreFallback(error) {
                    continue
                }
                throw error
            }
        }

        if let err = lastError, Self.isHttpNotFoundForExploreFallback(err) {
            return try await exploreFallbackDiveSitesPage(
                filters: filters,
                searchQuery: searchQuery,
                page: page,
                limit: limit,
                sortOption: sortOption,
                userLocation: userLocation
            )
        }
        throw lastError ?? NetworkError.unknown(NSError(domain: "NetworkService", code: -2))
    }

    /// When production has not deployed `GET /api/dive-sites/explore` yet, use legacy paged list + client sort.
    private func exploreFallbackDiveSitesPage(
        filters: DiveSiteFilters,
        searchQuery: String,
        page: Int,
        limit: Int,
        sortOption: ExploreSortOption,
        userLocation: CLLocation?
    ) async throws -> (sites: [DiveSite], total: Int) {
        let safeLimit = min(100, max(1, limit))
        let safePage = max(1, page)
        var batch = try await getDiveSites(filters: filters, page: safePage, limit: safeLimit)
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        if !q.isEmpty {
            batch = batch.filter { site in
                ExploreSearchMatching.matches(
                    name: site.displayName,
                    description: site.description,
                    country: site.country,
                    query: q
                )
            }
        }
        let sorted = Self.sortedDiveSitesForExploreFallback(batch, sortOption: sortOption, userLocation: userLocation)
        let total: Int
        if sorted.count < safeLimit {
            total = (safePage - 1) * safeLimit + sorted.count
        } else {
            total = safePage * safeLimit + 1
        }
        return (sorted, total)
    }

    private static func isHttpNotFoundForExploreFallback(_ error: Error) -> Bool {
        guard let ne = error as? NetworkError else { return false }
        switch ne {
        case .serverError(let code): return code == 404
        case .serverErrorWithDetail(let code, _): return code == 404
        default: return false
        }
    }

    /// `/explore` missing on prod is routed as `GET :id` → invalid UUID → 400/404/500.
    private static func isCatalogExploreUnavailable(_ error: Error) -> Bool {
        guard let ne = error as? NetworkError else { return false }
        switch ne {
        case .serverError(let code): return code == 400 || code == 404 || code == 500
        case .serverErrorWithDetail(let code, _): return code == 400 || code == 404 || code == 500
        default: return false
        }
    }

    private static func sortedCatalogItemsForExploreFallback<T>(
        _ items: [T],
        sortOption: ExploreSortOption,
        userLocation: CLLocation?,
        latitude: (T) -> Double,
        longitude: (T) -> Double,
        rating: (T) -> Double,
        name: (T) -> String,
        reviewCount: (T) -> Int
    ) -> [T] {
        switch sortOption {
        case .distance:
            guard let u = userLocation else {
                return items.sorted { rating($0) > rating($1) }
            }
            return items.sorted { a, b in
                let la = CLLocation(latitude: latitude(a), longitude: longitude(a))
                let lb = CLLocation(latitude: latitude(b), longitude: longitude(b))
                return u.distance(from: la) < u.distance(from: lb)
            }
        case .rating:
            return items.sorted { rating($0) > rating($1) }
        case .name:
            return items.sorted { name($0).localizedCaseInsensitiveCompare(name($1)) == .orderedAscending }
        case .reviewCount:
            return items.sorted { reviewCount($0) > reviewCount($1) }
        }
    }

    private static func sortedDiveSitesForExploreFallback(
        _ sites: [DiveSite],
        sortOption: ExploreSortOption,
        userLocation: CLLocation?
    ) -> [DiveSite] {
        switch sortOption {
        case .distance:
            guard let u = userLocation else {
                return sites.sorted { $0.averageRating > $1.averageRating }
            }
            return sites.sorted { a, b in
                let la = CLLocation(latitude: a.location.latitude, longitude: a.location.longitude)
                let lb = CLLocation(latitude: b.location.latitude, longitude: b.location.longitude)
                return u.distance(from: la) < u.distance(from: lb)
            }
        case .rating:
            return sites.sorted { $0.averageRating > $1.averageRating }
        case .name:
            return sites.sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
        case .reviewCount:
            return sites.sorted { $0.reviewCount > $1.reviewCount }
        }
    }

    /// Legacy `GET /api/dive-sites` is capped at 500 rows per request on the server; load the full list in pages.
    /// Spreads requests (Nest throttler) and stops if the server ignores `page`/`OFFSET` (duplicate windows).
    func getAllDiveSitesLegacy(filters: DiveSiteFilters? = nil) async throws -> [DiveSite] {
        let pageSize = 150
        var all: [DiveSite] = []
        var seen = Set<String>()
        var page = 1
        while true {
            let batch = try await getDiveSites(filters: filters, page: page, limit: pageSize)
            if batch.isEmpty { break }
            var appended = 0
            for site in batch where !seen.contains(site.id) {
                seen.insert(site.id)
                all.append(site)
                appended += 1
            }
            if appended == 0 { break }
            if batch.count < pageSize { break }
            page += 1
            if page > 200 { break }
        }
        return all
    }
    
    func getDiveSite(id: String) async throws -> DiveSite {
        let language = LocalizationService.shared.currentLanguage.rawValue
        return try await request(endpoint: "/api/dive-sites/\(id)?language=\(language)")
    }
    
    // MARK: - Geo Search API (New optimized endpoints)
    
    /// Search dive sites by geolocation with radius (optimized endpoint)
    /// - Parameters:
    ///   - latitude: User's latitude
    ///   - longitude: User's longitude
    ///   - radius: Search radius in meters (default: 50000 = 50km)
    ///   - filters: Optional filters
    ///   - sortBy: Sort option: "distance", "rating", "popularity", "newest" (default: "distance")
    ///   - limit: Number of results (default: 20, max: 100)
    ///   - cursor: Cursor for pagination (from previous response)
    /// - Returns: Search result with sites and pagination info
    func searchDiveSitesByLocation(
        latitude: Double,
        longitude: Double,
        radius: Int = 50000,
        filters: DiveSiteFilters? = nil,
        sortBy: String = "distance",
        limit: Int = 20,
        cursor: String? = nil
    ) async throws -> DiveSiteSearchResult {
        var endpoint = "/api/v1/dive-sites/search"
        var queryItems: [URLQueryItem] = []
        
        // Required parameters
        queryItems.append(URLQueryItem(name: "lat", value: String(latitude)))
        queryItems.append(URLQueryItem(name: "lng", value: String(longitude)))
        queryItems.append(URLQueryItem(name: "radius", value: String(radius)))
        queryItems.append(URLQueryItem(name: "sort", value: sortBy))
        queryItems.append(URLQueryItem(name: "limit", value: String(min(limit, 100))))
        
        // Optional cursor
        if let cursor = cursor {
            queryItems.append(URLQueryItem(name: "cursor", value: cursor))
        }
        
        // Add filters
        if let filters = filters {
            if let difficulty = filters.difficulty {
                let difficultyValue: Int
                switch difficulty {
                case .beginner: difficultyValue = 1
                case .intermediate: difficultyValue = 2
                case .advanced: difficultyValue = 3
                case .expert: difficultyValue = 4
                }
                queryItems.append(URLQueryItem(name: "difficulty", value: String(difficultyValue)))
            }
            
            if let siteType = filters.siteType {
                // Backend expects site_types as an array. NestJS ValidationPipe with transform should parse single value as array.
                // If it doesn't work, we may need to pass the parameter multiple times or use ParseArrayPipe with separator.
                queryItems.append(URLQueryItem(name: "site_types", value: siteType.rawValue))
            }
            
            if let minDepth = filters.minDepth {
                queryItems.append(URLQueryItem(name: "min_depth", value: String(minDepth)))
            }
            
            if let maxDepth = filters.maxDepth {
                queryItems.append(URLQueryItem(name: "max_depth", value: String(maxDepth)))
            }
            
            if let minRating = filters.minRating {
                queryItems.append(URLQueryItem(name: "min_rating", value: String(minRating)))
            }
            
            if let country = filters.country {
                queryItems.append(URLQueryItem(name: "country", value: country))
            }
        }
        
        // Build query string
        if !queryItems.isEmpty {
            let queryString = queryItems.compactMap { item -> String? in
                guard let value = item.value else { return nil }
                let encodedName = item.name.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? item.name
                let encodedValue = value.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? value
                return "\(encodedName)=\(encodedValue)"
            }.joined(separator: "&")
            endpoint = "\(endpoint)?\(queryString)"
        }
        
        do {
            let result: DiveSiteSearchResult = try await request(endpoint: endpoint)
            return result
        } catch {
            throw error
        }
    }
    
    /// Search dive sites within a bounding box (for map view)
    /// - Parameters:
    ///   - north: Northern boundary latitude
    ///   - south: Southern boundary latitude
    ///   - east: Eastern boundary longitude
    ///   - west: Western boundary longitude
    ///   - filters: Optional filters
    ///   - limit: Maximum number of results (default: 500)
    /// - Returns: Array of dive sites
    func searchDiveSitesInBounds(
        north: Double,
        south: Double,
        east: Double,
        west: Double,
        filters: DiveSiteFilters? = nil,
        limit: Int = 500
    ) async throws -> [DiveSite] {
        var endpoint = "/api/v1/dive-sites/map"
        var queryItems: [URLQueryItem] = []
        
        queryItems.append(URLQueryItem(name: "north", value: String(north)))
        queryItems.append(URLQueryItem(name: "south", value: String(south)))
        queryItems.append(URLQueryItem(name: "east", value: String(east)))
        queryItems.append(URLQueryItem(name: "west", value: String(west)))
        queryItems.append(URLQueryItem(name: "limit", value: String(min(limit, 500))))
        
        // Add filters
        if let filters = filters {
            if let difficulty = filters.difficulty {
                let difficultyValue: Int
                switch difficulty {
                case .beginner: difficultyValue = 1
                case .intermediate: difficultyValue = 2
                case .advanced: difficultyValue = 3
                case .expert: difficultyValue = 4
                }
                queryItems.append(URLQueryItem(name: "difficulty", value: String(difficultyValue)))
            }
            
            if let siteType = filters.siteType {
                // Backend expects site_types as an array. NestJS ValidationPipe with transform should parse single value as array.
                // If it doesn't work, we may need to pass the parameter multiple times or use ParseArrayPipe with separator.
                queryItems.append(URLQueryItem(name: "site_types", value: siteType.rawValue))
            }
            
            if let minRating = filters.minRating {
                queryItems.append(URLQueryItem(name: "min_rating", value: String(minRating)))
            }

            if let country = filters.country {
                queryItems.append(URLQueryItem(name: "country", value: country))
            }

            if let minDepth = filters.minDepth {
                queryItems.append(URLQueryItem(name: "min_depth", value: String(minDepth)))
            }

            if let maxDepth = filters.maxDepth {
                queryItems.append(URLQueryItem(name: "max_depth", value: String(maxDepth)))
            }
        }
        
        // Build query string
        if !queryItems.isEmpty {
            let queryString = queryItems.compactMap { item -> String? in
                guard let value = item.value else { return nil }
                let encodedName = item.name.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? item.name
                let encodedValue = value.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? value
                return "\(encodedName)=\(encodedValue)"
            }.joined(separator: "&")
            endpoint = "\(endpoint)?\(queryString)"
        }
        
        struct MapSearchResponse: Codable {
            let success: Bool
            let data: [DiveSite]
        }
        
        let response: MapSearchResponse = try await request(endpoint: endpoint)
        return response.data
    }
    
    /// Get popular dive sites (fallback when location is unavailable)
    /// - Parameters:
    ///   - country: Optional country filter
    ///   - limit: Number of results (default: 20, max: 100)
    /// - Returns: Array of popular dive sites
    func getPopularDiveSites(country: String? = nil, limit: Int = 20) async throws -> [DiveSite] {
        var endpoint = "/api/v1/dive-sites/popular"
        var queryItems: [URLQueryItem] = []
        
        if let country = country {
            queryItems.append(URLQueryItem(name: "country", value: country))
        }
        queryItems.append(URLQueryItem(name: "limit", value: String(min(limit, 100))))
        
        if !queryItems.isEmpty {
            let queryString = queryItems.compactMap { item -> String? in
                guard let value = item.value else { return nil }
                let encodedName = item.name.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? item.name
                let encodedValue = value.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? value
                return "\(encodedName)=\(encodedValue)"
            }.joined(separator: "&")
            endpoint = "\(endpoint)?\(queryString)"
        }
        
        struct PopularResponse: Codable {
            let success: Bool
            let data: [DiveSite]
        }
        
        let response: PopularResponse = try await request(endpoint: endpoint)
        return response.data
    }
    
    // MARK: - Response Models for Geo Search
    
    struct DiveSiteSearchResult: Codable {
        let success: Bool
        let data: [DiveSite]
        let pagination: PaginationInfo?
        let meta: SearchMeta?
    }
    
    struct PaginationInfo: Codable {
        let hasMore: Bool
        let nextCursor: String?
        let limit: Int
        
        enum CodingKeys: String, CodingKey {
            case hasMore = "has_more"
            case nextCursor = "next_cursor"
            case limit
        }
    }
    
    struct SearchMeta: Codable {
        let totalInRadius: Int?
        let queryTimeMs: Int?
        
        enum CodingKeys: String, CodingKey {
            case totalInRadius = "total_in_radius"
            case queryTimeMs = "query_time_ms"
        }
    }
    
    // Dive Centers
    func getDiveCenters(filters: DiveCenterFilters? = nil, page: Int? = nil, limit: Int? = nil) async throws -> [DiveCenter] {
        // Legacy /api/dive-centers endpoint is not present in backend.
        // Use v1 popular endpoint and apply optional filters client-side.
        let requestedLimit = max(1, min(limit ?? 100, 100))
        let countryFilter = filters?.country?.trimmingCharacters(in: .whitespacesAndNewlines)
        var centers = try await getPopularDiveCenters(
            country: (countryFilter?.isEmpty == false ? countryFilter : nil),
            limit: requestedLimit
        )
        
        if let city = filters?.city?.trimmingCharacters(in: .whitespacesAndNewlines), !city.isEmpty {
            centers = centers.filter { $0.location.city.localizedCaseInsensitiveContains(city) }
        }
        
        if let minRating = filters?.minRating {
            centers = centers.filter { $0.averageRating >= minRating }
        }
        
        if let page = page, page > 0 {
            let start = (page - 1) * requestedLimit
            guard start < centers.count else { return [] }
            let end = min(start + requestedLimit, centers.count)
            return Array(centers[start..<end])
        }
        
        return centers
    }
    
    func getDiveCenter(id: String) async throws -> DiveCenter {
        struct Envelope: Codable {
            let success: Bool
            let data: DiveCenter
        }
        let response: Envelope = try await request(endpoint: "/api/v1/dive-centers/\(id)")
        guard response.success else {
            throw NetworkError.serverError(404)
        }
        return response.data
    }

    /// Public rental catalog for booking (`GET /api/v1/dive-centers/:id/rental-gear`).
    func getDiveCenterRentalGear(centerId: String) async throws -> [DiveCenterRentalGear] {
        try await request(endpoint: "/api/v1/dive-centers/\(centerId)/rental-gear")
    }
    
    // MARK: - Geo Search API for Dive Centers (New optimized endpoints)
    
    /// Search dive centers by geolocation with radius (optimized endpoint)
    func searchDiveCentersByLocation(
        latitude: Double,
        longitude: Double,
        radius: Int = 50000,
        filters: DiveCenterFilters? = nil,
        sortBy: String = "distance",
        limit: Int = 20,
        cursor: String? = nil
    ) async throws -> DiveCenterSearchResult {
        var endpoint = "/api/v1/dive-centers/search"
        var queryItems: [URLQueryItem] = []
        
        // Required parameters
        queryItems.append(URLQueryItem(name: "lat", value: String(latitude)))
        queryItems.append(URLQueryItem(name: "lng", value: String(longitude)))
        queryItems.append(URLQueryItem(name: "radius", value: String(radius)))
        queryItems.append(URLQueryItem(name: "sort", value: sortBy))
        queryItems.append(URLQueryItem(name: "limit", value: String(min(limit, 100))))
        
        // Optional cursor
        if let cursor = cursor {
            queryItems.append(URLQueryItem(name: "cursor", value: cursor))
        }
        
        // Add filters
        if let filters = filters {
            if let minRating = filters.minRating {
                queryItems.append(URLQueryItem(name: "min_rating", value: String(minRating)))
            }
            
            if let country = filters.country {
                queryItems.append(URLQueryItem(name: "country", value: country))
            }
        }
        
        // Build query string
        if !queryItems.isEmpty {
            let queryString = queryItems.compactMap { item -> String? in
                guard let value = item.value else { return nil }
                let encodedName = item.name.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? item.name
                let encodedValue = value.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? value
                return "\(encodedName)=\(encodedValue)"
            }.joined(separator: "&")
            endpoint = "\(endpoint)?\(queryString)"
        }

        let result = try await request(endpoint: endpoint) as DiveCenterSearchResult

        return result
    }
    
    /// Search dive centers within a bounding box (for map view)
    func searchDiveCentersInBounds(
        north: Double,
        south: Double,
        east: Double,
        west: Double,
        filters: DiveCenterFilters? = nil,
        limit: Int = 500
    ) async throws -> [DiveCenter] {
        var endpoint = "/api/v1/dive-centers/map"
        var queryItems: [URLQueryItem] = []
        
        queryItems.append(URLQueryItem(name: "north", value: String(north)))
        queryItems.append(URLQueryItem(name: "south", value: String(south)))
        queryItems.append(URLQueryItem(name: "east", value: String(east)))
        queryItems.append(URLQueryItem(name: "west", value: String(west)))
        queryItems.append(URLQueryItem(name: "limit", value: String(min(limit, 500))))
        
        // Add filters
        if let filters = filters {
            if let minRating = filters.minRating {
                queryItems.append(URLQueryItem(name: "min_rating", value: String(minRating)))
            }
            if let country = filters.country, !country.isEmpty {
                queryItems.append(URLQueryItem(name: "country", value: country))
            }
        }
        
        // Build query string
        if !queryItems.isEmpty {
            let queryString = queryItems.compactMap { item -> String? in
                guard let value = item.value else { return nil }
                let encodedName = item.name.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? item.name
                let encodedValue = value.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? value
                return "\(encodedName)=\(encodedValue)"
            }.joined(separator: "&")
            endpoint = "\(endpoint)?\(queryString)"
        }
        
        struct MapSearchResponse: Codable {
            let success: Bool
            let data: [DiveCenter]
        }
        
        let response: MapSearchResponse = try await request(endpoint: endpoint)
        return response.data
    }
    
    /// Get popular dive centers (fallback when location is unavailable)
    func getPopularDiveCenters(country: String? = nil, limit: Int = 20) async throws -> [DiveCenter] {
        var endpoint = "/api/v1/dive-centers/popular"
        var queryItems: [URLQueryItem] = []
        
        if let country = country {
            queryItems.append(URLQueryItem(name: "country", value: country))
        }
        queryItems.append(URLQueryItem(name: "limit", value: String(min(limit, 100))))
        
        if !queryItems.isEmpty {
            let queryString = queryItems.compactMap { item -> String? in
                guard let value = item.value else { return nil }
                let encodedName = item.name.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? item.name
                let encodedValue = value.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? value
                return "\(encodedName)=\(encodedValue)"
            }.joined(separator: "&")
            endpoint = "\(endpoint)?\(queryString)"
        }

        struct PopularResponse: Codable {
            let success: Bool
            let data: [DiveCenter]
        }
        
        let response: PopularResponse = try await request(endpoint: endpoint)

        return response.data
    }

    /// Paginated explore list (`GET /api/v1/dive-centers/explore`).
    func getDiveCentersExplorePage(
        filters: DiveCenterFilters,
        searchQuery: String,
        page: Int,
        limit: Int,
        sortOption: ExploreSortOption,
        userLocation: CLLocation?
    ) async throws -> (centers: [DiveCenter], total: Int) {
        var queryItems: [URLQueryItem] = [
            URLQueryItem(name: "page", value: String(max(1, page))),
            URLQueryItem(name: "limit", value: String(min(100, max(1, limit)))),
            URLQueryItem(name: "sort", value: Self.exploreSortParam(sortOption)),
        ]
        if sortOption == .distance, let u = userLocation {
            queryItems.append(URLQueryItem(name: "userLat", value: String(u.coordinate.latitude)))
            queryItems.append(URLQueryItem(name: "userLng", value: String(u.coordinate.longitude)))
        }
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        if !q.isEmpty {
            queryItems.append(URLQueryItem(name: "q", value: q))
        }
        if let country = filters.country, !country.isEmpty {
            queryItems.append(URLQueryItem(name: "country", value: country))
        }
        if let city = filters.city, !city.isEmpty {
            queryItems.append(URLQueryItem(name: "city", value: city))
        }
        if let minRating = filters.minRating, minRating > 0 {
            queryItems.append(URLQueryItem(name: "minRating", value: String(minRating)))
        }
        if let agency = filters.certificationAgency, !agency.isEmpty {
            queryItems.append(URLQueryItem(name: "certificationAgency", value: agency))
        }
        do {
            let envelope: DiveCentersExploreEnvelope = try await request(
                endpoint: "/api/v1/dive-centers/explore?\(Self.encodedQueryString(queryItems))"
            )
            return (envelope.data, envelope.total)
        } catch {
            if NetworkError.isCancellation(error) { throw error }
            // Prod may not have /explore yet: GET :id?id=explore → invalid UUID → 500.
            guard Self.isCatalogExploreUnavailable(error) else { throw error }
            return try await exploreFallbackDiveCentersPage(
                filters: filters,
                searchQuery: searchQuery,
                page: page,
                limit: limit,
                sortOption: sortOption,
                userLocation: userLocation
            )
        }
    }

    private func exploreFallbackDiveCentersPage(
        filters: DiveCenterFilters,
        searchQuery: String,
        page: Int,
        limit: Int,
        sortOption: ExploreSortOption,
        userLocation: CLLocation?
    ) async throws -> (centers: [DiveCenter], total: Int) {
        let safeLimit = min(100, max(1, limit))
        let safePage = max(1, page)
        var batch = try await getPopularDiveCenters(
            country: filters.country,
            limit: 100
        )
        if let city = filters.city?.trimmingCharacters(in: .whitespacesAndNewlines), !city.isEmpty {
            batch = batch.filter { $0.location.city.localizedCaseInsensitiveContains(city) }
        }
        if let minRating = filters.minRating, minRating > 0 {
            batch = batch.filter { $0.averageRating >= minRating }
        }
        if let agency = filters.certificationAgency, !agency.isEmpty {
            batch = batch.filter {
                $0.certificationAgency?.localizedCaseInsensitiveContains(agency) == true
            }
        }
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        if !q.isEmpty {
            batch = batch.filter { center in
                ExploreSearchMatching.matches(
                    name: center.name,
                    description: center.description,
                    city: center.location.city,
                    country: center.location.country,
                    query: q
                )
            }
        }
        batch = Self.sortedCatalogItemsForExploreFallback(
            batch,
            sortOption: sortOption,
            userLocation: userLocation,
            latitude: { $0.location.latitude },
            longitude: { $0.location.longitude },
            rating: { $0.averageRating },
            name: { $0.name },
            reviewCount: { $0.reviewCount }
        )
        let start = (safePage - 1) * safeLimit
        guard start < batch.count else { return ([], batch.count) }
        let end = min(start + safeLimit, batch.count)
        return (Array(batch[start..<end]), batch.count)
    }

    // MARK: - Shops (separate entity from dive centers)

    /// Popular shops for Explore when location is unavailable.
    func getPopularShops(
        limit: Int = 20,
        country: String? = nil,
        city: String? = nil
    ) async throws -> [Shop] {
        var endpoint = "/api/v1/shops/popular"
        let lim = min(max(limit, 1), 200)
        var queryItems: [URLQueryItem] = [
            URLQueryItem(name: "limit", value: String(lim))
        ]
        if let country, !country.isEmpty {
            queryItems.append(URLQueryItem(name: "country", value: country))
        }
        if let city, !city.isEmpty {
            queryItems.append(URLQueryItem(name: "city", value: city))
        }
        let queryString = queryItems.compactMap { item -> String? in
            guard let value = item.value else { return nil }
            let encodedName = item.name.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? item.name
            let encodedValue = value.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? value
            return "\(encodedName)=\(encodedValue)"
        }.joined(separator: "&")
        endpoint = "\(endpoint)?\(queryString)"

        struct PopularResponse: Codable {
            let success: Bool
            let data: [Shop]
        }

        let response: PopularResponse = try await request(endpoint: endpoint)
        return response.data
    }

    /// Paginated explore list (`GET /api/v1/shops/explore`).
    func getShopsExplorePage(
        filters: ShopFilters,
        searchQuery: String,
        page: Int,
        limit: Int,
        sortOption: ExploreSortOption,
        userLocation: CLLocation?
    ) async throws -> (shops: [Shop], total: Int) {
        var queryItems: [URLQueryItem] = [
            URLQueryItem(name: "page", value: String(max(1, page))),
            URLQueryItem(name: "limit", value: String(min(100, max(1, limit)))),
            URLQueryItem(name: "sort", value: Self.exploreSortParam(sortOption)),
        ]
        if sortOption == .distance, let u = userLocation {
            queryItems.append(URLQueryItem(name: "userLat", value: String(u.coordinate.latitude)))
            queryItems.append(URLQueryItem(name: "userLng", value: String(u.coordinate.longitude)))
        }
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        if !q.isEmpty {
            queryItems.append(URLQueryItem(name: "q", value: q))
        }
        if let country = filters.country, !country.isEmpty {
            queryItems.append(URLQueryItem(name: "country", value: country))
        }
        if let region = filters.region, !region.isEmpty {
            queryItems.append(URLQueryItem(name: "region", value: region))
        }
        if let shopType = filters.shopType {
            queryItems.append(URLQueryItem(name: "type", value: shopType.rawValue))
        }
        if let serviceAvailable = filters.serviceAvailable {
            queryItems.append(URLQueryItem(name: "serviceAvailable", value: serviceAvailable ? "true" : "false"))
        }
        if let minRating = filters.minRating, minRating > 0 {
            queryItems.append(URLQueryItem(name: "minRating", value: String(minRating)))
        }
        do {
            let envelope: ShopsExploreEnvelope = try await request(
                endpoint: "/api/v1/shops/explore?\(Self.encodedQueryString(queryItems))"
            )
            return (envelope.data, envelope.total)
        } catch {
            if NetworkError.isCancellation(error) { throw error }
            guard Self.isCatalogExploreUnavailable(error) else { throw error }
            return try await exploreFallbackShopsPage(
                filters: filters,
                searchQuery: searchQuery,
                page: page,
                limit: limit,
                sortOption: sortOption,
                userLocation: userLocation
            )
        }
    }

    private func exploreFallbackShopsPage(
        filters: ShopFilters,
        searchQuery: String,
        page: Int,
        limit: Int,
        sortOption: ExploreSortOption,
        userLocation: CLLocation?
    ) async throws -> (shops: [Shop], total: Int) {
        let safeLimit = min(100, max(1, limit))
        let safePage = max(1, page)
        var batch = try await getPopularShops(
            limit: 100,
            country: filters.country,
            city: filters.region
        )
        if let shopType = filters.shopType {
            batch = batch.filter { $0.type == shopType }
        }
        if let serviceAvailable = filters.serviceAvailable {
            batch = batch.filter { $0.serviceAvailable == serviceAvailable }
        }
        if let minRating = filters.minRating, minRating > 0 {
            batch = batch.filter { $0.averageRating >= minRating }
        }
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        if !q.isEmpty {
            batch = batch.filter { shop in
                let brands = shop.brands.joined(separator: " ")
                return ExploreSearchMatching.matches(
                    name: shop.name,
                    description: shop.description,
                    city: shop.location.city,
                    country: shop.location.country,
                    query: q
                ) || (!brands.isEmpty && q.count >= 3 && brands.localizedCaseInsensitiveContains(q))
            }
        }
        batch = Self.sortedCatalogItemsForExploreFallback(
            batch,
            sortOption: sortOption,
            userLocation: userLocation,
            latitude: { $0.location.latitude },
            longitude: { $0.location.longitude },
            rating: { $0.averageRating },
            name: { $0.name },
            reviewCount: { $0.reviewCount }
        )
        let start = (safePage - 1) * safeLimit
        guard start < batch.count else { return ([], batch.count) }
        let end = min(start + safeLimit, batch.count)
        return (Array(batch[start..<end]), batch.count)
    }

    /// Search shops within a bounding box (for map view).
    func searchShopsInBounds(
        north: Double,
        south: Double,
        east: Double,
        west: Double,
        filters: ShopFilters? = nil,
        limit: Int = 500
    ) async throws -> [Shop] {
        var queryItems: [URLQueryItem] = [
            URLQueryItem(name: "north", value: String(north)),
            URLQueryItem(name: "south", value: String(south)),
            URLQueryItem(name: "east", value: String(east)),
            URLQueryItem(name: "west", value: String(west)),
            URLQueryItem(name: "limit", value: String(min(limit, 500))),
        ]
        if let filters {
            if let shopType = filters.shopType {
                queryItems.append(URLQueryItem(name: "type", value: shopType.rawValue))
            }
            if let country = filters.country, !country.isEmpty {
                queryItems.append(URLQueryItem(name: "country", value: country))
            }
            if let region = filters.region, !region.isEmpty {
                queryItems.append(URLQueryItem(name: "city", value: region))
            }
        }
        struct MapSearchResponse: Codable {
            let success: Bool
            let data: [Shop]
        }
        let response: MapSearchResponse = try await request(
            endpoint: "/api/v1/shops/map?\(Self.encodedQueryString(queryItems))"
        )
        return response.data
    }

    /// Geo search for shops (`GET /api/v1/shops/search`).
    func searchShopsByLocation(
        latitude: Double,
        longitude: Double,
        radius: Int = 50000,
        type: ShopType? = nil,
        serviceAvailable: Bool? = nil,
        search: String? = nil,
        country: String? = nil,
        city: String? = nil,
        limit: Int = 50,
        cursor: String? = nil
    ) async throws -> ShopSearchResult {
        var endpoint = "/api/v1/shops/search"
        var queryItems: [URLQueryItem] = [
            URLQueryItem(name: "lat", value: String(latitude)),
            URLQueryItem(name: "lng", value: String(longitude)),
            URLQueryItem(name: "radius", value: String(radius)),
            URLQueryItem(name: "limit", value: String(min(limit, 100))),
        ]
        if let cursor {
            queryItems.append(URLQueryItem(name: "cursor", value: cursor))
        }
        if let type {
            queryItems.append(URLQueryItem(name: "type", value: type.rawValue))
        }
        if let serviceAvailable {
            queryItems.append(URLQueryItem(name: "serviceAvailable", value: serviceAvailable ? "true" : "false"))
        }
        if let search, !search.isEmpty {
            queryItems.append(URLQueryItem(name: "search", value: search))
        }
        if let country, !country.isEmpty {
            queryItems.append(URLQueryItem(name: "country", value: country))
        }
        if let city, !city.isEmpty {
            queryItems.append(URLQueryItem(name: "city", value: city))
        }
        let queryString = queryItems.compactMap { item -> String? in
            guard let value = item.value else { return nil }
            let encodedName = item.name.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? item.name
            let encodedValue = value.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? value
            return "\(encodedName)=\(encodedValue)"
        }.joined(separator: "&")
        endpoint = "\(endpoint)?\(queryString)"
        return try await request(endpoint: endpoint)
    }

    func getShop(id: String) async throws -> Shop {
        struct ShopEnvelope: Codable {
            let success: Bool
            let data: Shop
        }
        let response: ShopEnvelope = try await request(endpoint: "/api/v1/shops/\(id)")
        guard response.success else {
            throw NetworkError.serverError(404)
        }
        return response.data
    }

    // MARK: - Shop commerce (products / orders)

    struct ShopProductDTO: Identifiable, Codable, Equatable {
        let id: String
        var shopId: String?
        var name: String
        var price: Double
        var stock: Int
        var status: String
        var updatedAt: Date?
    }

    struct ShopOrderDTO: Identifiable, Codable, Equatable {
        let id: String
        var shopId: String?
        var customerName: String
        var itemCount: Int
        var total: Double
        var status: String
        var createdAt: Date?
    }

    struct ShopProductUpsertBody: Codable {
        var id: String?
        var shopId: String?
        var name: String
        var price: Double
        var stock: Int
        var status: String
        var updatedAt: String?
    }

    /// `GET /api/v1/shops/:shopId/products` — shop-owner product list.
    func listShopProducts(shopId: String) async throws -> [ShopProductDTO] {
        struct Envelope: Codable {
            let success: Bool
            let data: [ShopProductDTO]
        }
        let response: Envelope = try await request(
            endpoint: "/api/v1/shops/\(shopId)/products",
            method: .get
        )
        return response.data
    }

    /// `POST /api/v1/shops/:shopId/products` — create or update a product.
    func saveShopProduct(shopId: String, body: ShopProductUpsertBody) async throws -> ShopProductDTO {
        struct Envelope: Codable {
            let success: Bool
            let data: ShopProductDTO?
        }
        let response: Envelope = try await request(
            endpoint: "/api/v1/shops/\(shopId)/products",
            method: .post,
            body: body
        )
        guard response.success, let data = response.data else {
            throw NetworkError.serverErrorWithDetail(500, "Shop product save returned no data")
        }
        return data
    }

    /// `GET /api/v1/shops/:shopId/orders` — shop-owner order list.
    func listShopOrders(shopId: String) async throws -> [ShopOrderDTO] {
        struct Envelope: Codable {
            let success: Bool
            let data: [ShopOrderDTO]
        }
        let response: Envelope = try await request(
            endpoint: "/api/v1/shops/\(shopId)/orders",
            method: .get
        )
        return response.data
    }
    
    // MARK: - Response Models for Dive Center Geo Search
    
    struct DiveCenterSearchResult: Codable {
        let success: Bool
        let data: [DiveCenter]
        let pagination: PaginationInfo?
        let meta: SearchMeta?
    }

    struct ShopSearchResult: Codable {
        let success: Bool
        let data: [Shop]
        let cursor: String?
        let total: Int?
    }
    
    // Bookings
    func createBooking(_ booking: Booking) async throws -> Booking {
        return try await request(endpoint: "/api/bookings", method: .post, body: booking)
    }

    struct ReclaimPaymentIntentBody: Codable {
        let paymentIntentId: String
    }

    /// `POST /api/bookings/reclaim-payment-intent` — after Stripe confirm, if booking create never ran.
    func reclaimPaymentIntent(_ paymentIntentId: String) async throws -> Booking {
        let pi = paymentIntentId.trimmingCharacters(in: .whitespacesAndNewlines)
        return try await request(
            endpoint: "/api/bookings/reclaim-payment-intent",
            method: .post,
            body: ReclaimPaymentIntentBody(paymentIntentId: pi)
        )
    }

    struct CancelPaymentIntentBody: Codable {
        let paymentIntentId: String
    }

    struct CancelPaymentIntentResult: Codable {
        let canceled: Bool?
        let status: String?
    }

    /// `POST /api/bookings/cancel-payment-intent` — best-effort unpaid PI cancel after PaymentSheet dismiss.
    @discardableResult
    func cancelBookingPaymentIntent(_ paymentIntentId: String) async throws -> CancelPaymentIntentResult {
        let pi = paymentIntentId.trimmingCharacters(in: .whitespacesAndNewlines)
        return try await request(
            endpoint: "/api/bookings/cancel-payment-intent",
            method: .post,
            body: CancelPaymentIntentBody(paymentIntentId: pi)
        )
    }

    struct CreateBookingPaymentIntentBody: Codable {
        let diveCenterId: String
        /// Optional client estimate — server rejects on mismatch; never charged as-is.
        let amount: Double?
        let currency: String?
        let serviceId: String?
        let courseId: String?
        let tripId: String?
        let participantsCount: Int?
        let days: Int?
        /// ISO date/datetime for orphan reclaim (avoids provisional server dates).
        let bookingDate: String?
        let bookingDateEnd: String?
        let needsEquipmentRental: Bool?
        let needsPrivateInstructor: Bool?
        let participantIsDiving: [Bool]?
        let gearItemIds: [String]?
        let priceOptionId: String?
    }

    /// `POST /api/bookings/payment-intent` — server prices from DB (`STRIPE_SECRET_KEY`).
    func createBookingPaymentIntent(
        diveCenterId: String,
        amount: Double? = nil,
        currency: String? = nil,
        serviceId: String? = nil,
        courseId: String? = nil,
        tripId: String? = nil,
        participantsCount: Int? = nil,
        days: Int? = nil,
        bookingDate: String? = nil,
        bookingDateEnd: String? = nil,
        needsEquipmentRental: Bool? = nil,
        needsPrivateInstructor: Bool? = nil,
        participantIsDiving: [Bool]? = nil,
        gearItemIds: [String]? = nil,
        priceOptionId: String? = nil
    ) async throws -> StripePaymentIntentResult {
        let body = CreateBookingPaymentIntentBody(
            diveCenterId: diveCenterId,
            amount: amount,
            currency: currency,
            serviceId: serviceId,
            courseId: courseId,
            tripId: tripId,
            participantsCount: participantsCount,
            days: days,
            bookingDate: bookingDate,
            bookingDateEnd: bookingDateEnd,
            needsEquipmentRental: needsEquipmentRental,
            needsPrivateInstructor: needsPrivateInstructor,
            participantIsDiving: participantIsDiving,
            gearItemIds: gearItemIds,
            priceOptionId: priceOptionId
        )
        return try await request(
            endpoint: "/api/bookings/payment-intent",
            method: .post,
            body: body
        )
    }
    
    func getBookings(userId: String? = nil) async throws -> [Booking] {
        var endpoint = "/api/bookings"
        if let userId = userId {
            endpoint += "?userId=\(userId)"
        }
        return try await request(endpoint: endpoint)
    }
    
    // Dive Logs
    struct CreateDiveLogRequest: Codable {
        let diveSiteId: String?
        let diveCenterId: String?
        let buddy: String?
        let country: String?
        let title: String?
        let locationName: String?
        let latitude: Double?
        let longitude: Double?
        let date: String // ISO date string
        let startTime: String?
        let endTime: String?
        let duration: Int // in minutes
        let maxDepth: Double
        let averageDepth: Double?
        let waterTemperature: Double?
        let visibility: Double?
        let current: String?
        let diveType: String?
        let notes: String?
        let photoUrls: [String]?
        let videoUrls: [String]?
        let fishSpecies: [String]?
        let isPublished: Bool?
        /// Client UUID for idempotent create (offline flush / timeout retries).
        let clientRequestId: String?
    }
    
    func createDiveLog(_ log: DiveLog) async throws -> DiveLog {// Convert DiveLog to CreateDiveLogRequest DTO
        let dateFormatter = ISO8601DateFormatter()
        dateFormatter.formatOptions = [.withFullDate]
        
        let timeFormatter = DateFormatter()
        timeFormatter.dateFormat = "HH:mm"
        
        // Parse time string to create startTime if available
        // Backend expects ISO 8601 date-time format for startTime/endTime
        var startTime: String? = nil
        var endTime: String? = nil
        if !log.time.isEmpty {
            // Try to parse time in HH:mm format
            // Validate that time string matches HH:mm format (e.g., "14:30", not "565")
            let timePattern = #"^([0-1]?[0-9]|2[0-3]):[0-5][0-9]$"#
            let regex = try? NSRegularExpression(pattern: timePattern)
            let range = NSRange(location: 0, length: log.time.utf16.count)
            
            if let regex = regex, regex.firstMatch(in: log.time, range: range) != nil,
               let timeDate = timeFormatter.date(from: log.time) {
                // Combine date and time into ISO 8601 format
                let calendar = Calendar.current
                let dateComponents = calendar.dateComponents([.year, .month, .day], from: log.date)
                let timeComponents = calendar.dateComponents([.hour, .minute], from: timeDate)
                var combinedComponents = DateComponents()
                combinedComponents.year = dateComponents.year
                combinedComponents.month = dateComponents.month
                combinedComponents.day = dateComponents.day
                combinedComponents.hour = timeComponents.hour
                combinedComponents.minute = timeComponents.minute
                
                if let combinedDate = calendar.date(from: combinedComponents) {
                    let isoFormatter = ISO8601DateFormatter()
                    isoFormatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
                    startTime = isoFormatter.string(from: combinedDate)
                    
                    // Calculate endTime based on bottomTime
                    if log.bottomTime > 0 {
                        let endDate = combinedDate.addingTimeInterval(TimeInterval(log.bottomTime * 60))
                        endTime = isoFormatter.string(from: endDate)
                    }
                }
            }
            // If time format is invalid, skip startTime/endTime (they're optional)
        }
        
        // Validate required fields
        guard log.bottomTime > 0 else {
            let msg = LocalizationService.shared.localizedString("errBottomTimeMin", table: "logbook")
            throw NetworkError.unknown(NSError(domain: "DiveLogError", code: 400, userInfo: [NSLocalizedDescriptionKey: msg]))
        }
        
        guard log.maxDepth > 0 else {
            let msg = LocalizationService.shared.localizedString("errMaxDepthMin", table: "logbook")
            throw NetworkError.unknown(NSError(domain: "DiveLogError", code: 400, userInfo: [NSLocalizedDescriptionKey: msg]))
        }

        let reef = log.location.name.trimmingCharacters(in: .whitespacesAndNewlines)
        let locationLabel = (log.locationName?.trimmingCharacters(in: .whitespacesAndNewlines)).flatMap { $0.isEmpty ? nil : $0 }
            ?? (reef.isEmpty ? nil : reef)
        let resolvedTitle = DiveLogTitle.resolve(
            customTitle: log.title,
            reefOrSite: locationLabel,
            date: log.date,
            diveNumber: max(log.diveNumber, 1)
        )
        
        let lat = log.location.latitude
        let lng = log.location.longitude
        let hasCoords = !(lat == 0 && lng == 0)
        let request = CreateDiveLogRequest(
            diveSiteId: log.diveSiteId,
            diveCenterId: log.diveCenterId,
            buddy: log.buddy.flatMap { s in
                let t = s.trimmingCharacters(in: .whitespacesAndNewlines)
                return t.isEmpty ? nil : t
            },
            country: log.country.flatMap { s in
                let t = s.trimmingCharacters(in: .whitespacesAndNewlines)
                return t.isEmpty ? nil : t
            },
            title: resolvedTitle,
            locationName: locationLabel,
            latitude: hasCoords ? lat : nil,
            longitude: hasCoords ? lng : nil,
            date: dateFormatter.string(from: log.date),
            startTime: startTime,
            endTime: endTime,
            duration: log.bottomTime, // Convert bottomTime to duration
            maxDepth: log.maxDepth,
            averageDepth: log.averageDepth > 0 ? log.averageDepth : nil,
            waterTemperature: log.waterTemperature,
            visibility: log.visibility,
            current: log.current,
            diveType: nil, // Not in our model yet
            notes: log.notes.isEmpty ? nil : log.notes,
            photoUrls: log.photos.isEmpty ? nil : log.photos,
            videoUrls: log.videos.isEmpty ? nil : log.videos,
            fishSpecies: log.fishSpecies.isEmpty ? nil : log.fishSpecies,
            isPublished: log.isPublished,
            clientRequestId: log.id
        )
        do {
            let result: DiveLog = try await self.request(endpoint: "/api/dive-logs", method: .post, body: request)
            return result
        } catch {
            throw error
        }
    }
    
    func getDiveLogs(userId: String) async throws -> [DiveLog] {
        return try await request(endpoint: "/api/dive-logs?userId=\(userId)")
    }

    func deleteDiveLog(logId: String) async throws {
        do {
            let _: EmptyResponse = try await request(
                endpoint: "/api/dive-logs/\(logId)",
                method: .delete
            )
        } catch NetworkError.decodingError {
            // Nest returns 204 No Content (empty body).
        }
    }

    func getMyAchievements() async throws -> AchievementsSyncResponse {
        try await request(endpoint: "/api/users/me/achievements")
    }

    func syncMyAchievements(_ items: [AchievementUnlockDTO]) async throws -> AchievementsSyncResponse {
        struct Body: Codable {
            let items: [AchievementUnlockDTO]
        }
        return try await request(
            endpoint: "/api/users/me/achievements",
            method: .put,
            body: Body(items: items)
        )
    }
    
    // Get public dive logs for a dive site (only from users who share their logbook)
    func getPublicDiveLogsForSite(diveSiteId: String) async throws -> [DiveLog] {
        // Properly encode the query parameter
        guard let encodedDiveSiteId = diveSiteId.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) else {
            throw NetworkError.invalidURL
        }
        
        // Use the new public endpoint
        let endpoint = "/api/dive-logs/public?diveSiteId=\(encodedDiveSiteId)"
        
        do {
            let result: [DiveLog] = try await request(endpoint: endpoint)
            return result
        } catch {
            // If 404, return empty array (no public dive logs found)
            if let networkError = error as? NetworkError,
               case .serverError(404) = networkError {
                return []
            }
            
            throw error
        }
    }
    
    // Reviews
    func createReview(_ createReviewRequest: CreateReviewRequest) async throws -> Review {
        return try await request(endpoint: "/api/reviews", method: .post, body: createReviewRequest)
    }

    func updateReview(id: String, _ body: UpdateReviewRequest) async throws -> Review {
        return try await request(endpoint: "/api/reviews/\(id)", method: .patch, body: body)
    }

    func deleteReview(id: String) async throws {
        struct Ok: Decodable { let success: Bool? }
        _ = try await request(endpoint: "/api/reviews/\(id)", method: .delete) as Ok
    }
    
    func getReviews(reviewableType: ReviewableType, reviewableId: String) async throws -> [Review] {
        return try await request(endpoint: "/api/reviews?type=\(reviewableType.rawValue)&id=\(reviewableId)")
    }
    
    // MARK: - Feed API
    
    func getFeedPosts(cursor: String? = nil, limit: Int = 20, hashtag: String? = nil) async throws -> FeedPage {
        var parts = ["limit=\(limit)"]
        if let cursor, let enc = cursor.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) {
            parts.append("cursor=\(enc)")
        }
        if let hashtag {
            let normalized = hashtag.trimmingCharacters(in: .whitespacesAndNewlines)
                .lowercased()
                .replacingOccurrences(of: "#", with: "")
            if !normalized.isEmpty,
               let enc = normalized.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) {
                parts.append("hashtag=\(enc)")
            }
        }
        let q = parts.joined(separator: "&")
        return try await request(endpoint: "/api/feed/posts?\(q)")
    }
    
    func createFeedPost(
        type: FeedPost.PostType,
        content: String?,
        diveLogId: String?,
        photos: [String] = [],
        videos: [String] = []
    ) async throws -> FeedPost {
        struct CreatePostRequest: Codable {
            let type: String
            let content: String?
            let diveLogId: String?
            let photos: [String]
            let videos: [String]
        }
        
        let request = CreatePostRequest(
            type: type.rawValue,
            content: content,
            diveLogId: diveLogId,
            photos: photos,
            videos: videos
        )
        
        return try await self.request(endpoint: "/api/feed/posts", method: .post, body: request)
    }

    func deleteFeedPost(postId: String) async throws {
        let _: EmptyResponse = try await request(endpoint: "/api/feed/posts/\(postId)", method: .delete)
    }
    
    func togglePostLike(postId: String) async throws -> FeedPost {
        return try await request(endpoint: "/api/feed/posts/\(postId)/like", method: .post)
    }
    
    func getPostComments(postId: String) async throws -> [FeedComment] {
        return try await request(endpoint: "/api/feed/posts/\(postId)/comments")
    }
    
    func addPostComment(postId: String, content: String) async throws -> FeedComment {
        struct CommentRequest: Codable {
            let content: String
        }
        
        let request = CommentRequest(content: content)
        return try await self.request(endpoint: "/api/feed/posts/\(postId)/comments", method: .post, body: request)
    }
    
    func getProfileFeedPosts(userId: String, cursor: String? = nil, limit: Int = 20) async throws -> FeedPage {
        var parts = ["limit=\(limit)"]
        if let cursor, let enc = cursor.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) {
            parts.append("cursor=\(enc)")
        }
        let q = parts.joined(separator: "&")
        return try await request(endpoint: "/api/feed/profile/\(userId)/posts?\(q)")
    }
    
    // MARK: - Notifications (inbox)

    func getNotifications() async throws -> [AppNotification] {
        let page = try await getNotificationsPage()
        return page.notifications
    }

    /// Full unread total (may exceed the returned page size of 200).
    func getNotificationsPage() async throws -> (notifications: [AppNotification], unreadTotal: Int) {
        struct NotificationsResponse: Codable {
            let notifications: [AppNotification]
            let unreadTotal: Int?
        }
        let response: NotificationsResponse = try await request(
            endpoint: "/api/notifications",
            method: .get
        )
        let total = response.unreadTotal ?? response.notifications.filter { !$0.isRead }.count
        return (response.notifications, total)
    }

    // MARK: - Chat API
    
    func getChatConversations() async throws -> [ChatConversation] {
        try await request(endpoint: "/api/chat/conversations")
    }
    
    func openChatConversation(peerType: String, peerId: String) async throws -> ChatConversation {
        struct OpenChatRequest: Codable {
            let peerType: String
            let peerId: String
        }
        return try await request(
            endpoint: "/api/chat/conversations",
            method: .post,
            body: OpenChatRequest(peerType: peerType, peerId: peerId)
        )
    }
    
    func getChatMessages(conversationId: String, before: String? = nil, limit: Int = 40) async throws -> ChatMessagesPage {
        var parts = ["limit=\(limit)"]
        if let before, let enc = before.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) {
            parts.append("before=\(enc)")
        }
        let q = parts.joined(separator: "&")
        return try await request(endpoint: "/api/chat/\(conversationId)/messages?\(q)")
    }
    
    func sendChatMessage(
        conversationId: String,
        content: String,
        messageType: String = "text",
        attachments: [ChatMessage.Attachment]? = nil
    ) async throws -> ChatMessage {
        struct AttDTO: Codable {
            let type: String
            let url: String
            let thumbnailURL: String?
        }
        struct SendChatRequest: Codable {
            let conversationId: String
            let content: String?
            let messageType: String
            let attachments: [AttDTO]?
        }
        let attDTO = attachments?.map {
            AttDTO(type: $0.type.rawValue, url: $0.url, thumbnailURL: $0.thumbnailURL)
        }
        let body = SendChatRequest(
            conversationId: conversationId,
            content: content.isEmpty ? nil : content,
            messageType: messageType,
            attachments: attDTO
        )
        return try await request(endpoint: "/api/chat/messages", method: .post, body: body)
    }
    
    /// Opens a new app support topic thread (`APP_SUPPORT_TOPIC`).
    func openAppSupportTopic(title: String? = nil, topicId: String? = nil) async throws -> ChatConversation {
        struct OpenAppSupportTopicBody: Codable {
            let title: String?
            let topicId: String?
        }
        return try await request(
            endpoint: "/api/chat/support/topics",
            method: .post,
            body: OpenAppSupportTopicBody(title: title, topicId: topicId)
        )
    }
    
    struct SupportTicketClientMetadata: Codable {
        var appVersion: String?
        var build: String?
        var os: String?
        var locale: String?
    }
    
    /// Feedback / bug report ticket (`POST /api/support/tickets`).
    func submitSupportTicket(
        subject: String,
        body: String,
        category: String,
        conversationId: String? = nil,
        metadata: SupportTicketClientMetadata? = nil
    ) async throws {
        struct Body: Codable {
            let subject: String
            let body: String
            let category: String
            let conversationId: String?
            let metadata: SupportTicketClientMetadata?
        }
        let b = Body(
            subject: subject,
            body: body,
            category: category,
            conversationId: conversationId,
            metadata: metadata
        )
        struct SupportTicketCreateResponse: Codable { let success: Bool? }
        let res: SupportTicketCreateResponse = try await request(
            endpoint: "/api/support/tickets",
            method: .post,
            body: b
        )
        // Backend returns `{ success: true, data }` — do not treat `success: false` as sent.
        if res.success == false {
            throw NetworkError.serverErrorWithDetail(500, "Support ticket was not accepted")
        }
    }
    
    /// Returns media path for posts / logbook (public) or chat (`visibility: "private"`).
    /// Pass `purpose: "chat"` + `conversationId` so chat bytes land under
    /// `user-media/chat/` immediately (cid+JWT), not flat HMAC-only until send.
    func uploadMediaImage(
        _ imageData: Data,
        fileName: String = "photo.jpg",
        visibility: String? = nil,
        purpose: String? = nil,
        conversationId: String? = nil
    ) async throws -> String {
        try await performMediaUpload(
            data: imageData,
            fileName: fileName,
            mimeType: "image/jpeg",
            allowAuthRetry: true,
            visibility: visibility,
            purpose: purpose,
            conversationId: conversationId
        )
    }

    func uploadMediaVideo(
        _ videoData: Data,
        fileName: String = "video.mp4",
        visibility: String? = nil,
        purpose: String? = nil,
        conversationId: String? = nil
    ) async throws -> String {
        let ext = (fileName as NSString).pathExtension.lowercased()
        let mimeType = ext == "mov" ? "video/quicktime" : "video/mp4"
        return try await performMediaUpload(
            data: videoData,
            fileName: fileName,
            mimeType: mimeType,
            allowAuthRetry: true,
            visibility: visibility,
            purpose: purpose,
            conversationId: conversationId
        )
    }

    /// AAC/M4A voice note upload (parity with Android chat voice multipart).
    func uploadMediaAudio(
        _ audioData: Data,
        fileName: String = "voice.m4a",
        visibility: String? = nil,
        purpose: String? = nil,
        conversationId: String? = nil
    ) async throws -> String {
        try await performMediaUpload(
            data: audioData,
            fileName: fileName,
            mimeType: "audio/mp4",
            allowAuthRetry: true,
            visibility: visibility,
            purpose: purpose,
            conversationId: conversationId
        )
    }

    func listProcessedMedia() async throws -> [ProcessedMediaDTO] {
        try await request(endpoint: "/api/processed-media", method: .get)
    }

    func registerProcessedMedia(
        clientId: String,
        kind: String,
        source: String,
        engine: String?,
        mediaPath: String,
        thumbnailPath: String?
    ) async throws -> ProcessedMediaDTO {
        struct Body: Encodable {
            let clientId: String
            let kind: String
            let source: String
            let engine: String?
            let mediaPath: String
            let thumbnailPath: String?
        }
        return try await request(
            endpoint: "/api/processed-media",
            method: .post,
            body: Body(
                clientId: clientId,
                kind: kind,
                source: source,
                engine: engine,
                mediaPath: mediaPath,
                thumbnailPath: thumbnailPath
            )
        )
    }

    func deleteProcessedMedia(id: String) async throws {
        let _: EmptyResponse = try await request(
            endpoint: "/api/processed-media/\(id)",
            method: .delete
        )
    }

    private func performMediaUpload(
        data: Data,
        fileName: String,
        mimeType: String,
        allowAuthRetry: Bool,
        visibility: String? = nil,
        purpose: String? = nil,
        conversationId: String? = nil
    ) async throws -> String {
        guard let url = URL(string: baseURL + "/api/media/upload") else {
            throw NetworkError.invalidURL
        }
        let boundary = UUID().uuidString
        var body = Data()
        body.append("--\(boundary)\r\n".data(using: .utf8)!)
        body.append("Content-Disposition: form-data; name=\"file\"; filename=\"\(fileName)\"\r\n".data(using: .utf8)!)
        body.append("Content-Type: \(mimeType)\r\n\r\n".data(using: .utf8)!)
        body.append(data)
        body.append("\r\n".data(using: .utf8)!)
        if let visibility, !visibility.isEmpty {
            body.append("--\(boundary)\r\n".data(using: .utf8)!)
            body.append("Content-Disposition: form-data; name=\"visibility\"\r\n\r\n".data(using: .utf8)!)
            body.append("\(visibility)\r\n".data(using: .utf8)!)
        }
        if let purpose, !purpose.isEmpty {
            body.append("--\(boundary)\r\n".data(using: .utf8)!)
            body.append("Content-Disposition: form-data; name=\"purpose\"\r\n\r\n".data(using: .utf8)!)
            body.append("\(purpose)\r\n".data(using: .utf8)!)
        }
        if let conversationId, !conversationId.isEmpty {
            body.append("--\(boundary)\r\n".data(using: .utf8)!)
            body.append("Content-Disposition: form-data; name=\"conversationId\"\r\n\r\n".data(using: .utf8)!)
            body.append("\(conversationId)\r\n".data(using: .utf8)!)
        }
        body.append("--\(boundary)--\r\n".data(using: .utf8)!)

        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        if let token = getAuthToken() {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        request.httpBody = body

        let (responseData, http) = try await sessionDataWithRateLimitRetry(for: request)
        if http.statusCode == 401, allowAuthRetry {
            let failedAccess = getAuthToken()
            _ = try await resolveAccessTokenAfter401(failedAccessToken: failedAccess)
            return try await performMediaUpload(
                data: data,
                fileName: fileName,
                mimeType: mimeType,
                allowAuthRetry: false,
                visibility: visibility,
                purpose: purpose,
                conversationId: conversationId
            )
        }
        guard (200...299).contains(http.statusCode) else {
            throw httpFailureError(data: responseData, statusCode: http.statusCode)
        }
        let decoded = try JSONDecoder().decode(MediaUploadResponse.self, from: responseData)
        // Private drafts (certs / contributions) must keep ?exp=&sig=&uid= so the
        // API can prove ownership on attach. Public feed stores unsigned canonical path.
        let isPrivate = visibility?.lowercased() == "private"
        if isPrivate {
            let signed = decoded.url.isEmpty ? decoded.path : decoded.url
            return mediaRelativePath(from: signed, preserveQuery: true)
        }
        let path = decoded.path.isEmpty ? decoded.url : decoded.path
        return mediaRelativePath(from: path)
    }

    private func performMediaImageUpload(
        imageData: Data,
        fileName: String,
        allowAuthRetry: Bool
    ) async throws -> String {
        try await performMediaUpload(data: imageData, fileName: fileName, mimeType: "image/jpeg", allowAuthRetry: allowAuthRetry)
    }
    
    func registerPushDeviceToken(_ token: String) async throws {
        struct Body: Codable {
            let token: String
            let platform: String
            let confirmReplace: Bool?
        }
        do {
            _ = try await request(
                endpoint: "/api/users/me/push-token",
                method: .post,
                body: Body(token: token, platform: "ios", confirmReplace: nil)
            ) as EmptyResponse
        } catch let error where NetworkError.isConflict(error) {
            // Account switch on same handset — confirm reclaim of recently-active binding.
            _ = try await request(
                endpoint: "/api/users/me/push-token",
                method: .post,
                body: Body(token: token, platform: "ios", confirmReplace: true)
            ) as EmptyResponse
        }
    }
    
    struct DiveSiteContributionSubmitResult {
        let chatConversationId: String?
        let chatWarning: String?
    }

    /// Suggest a dive site fix or a new site (pending admin approval).
    @discardableResult
    func submitDiveSiteContribution(
        type: String,
        diveSiteId: String?,
        message: String?,
        proposedData: [String: Any]
    ) async throws -> DiveSiteContributionSubmitResult {
        var body: [String: Any] = [
            "type": type,
            "proposedData": proposedData,
        ]
        if let diveSiteId {
            body["diveSiteId"] = diveSiteId
        }
        if let message, !message.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            body["message"] = message
        }
        guard let url = URL(string: baseURL + "/api/v1/dive-sites/contributions") else {
            throw NetworkError.invalidURL
        }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if let token = getAuthToken() {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        req.httpBody = try JSONSerialization.data(withJSONObject: body, options: [])
        let (data, http) = try await sessionDataWithRateLimitRetry(for: req)
        guard (200...299).contains(http.statusCode) else {
            if http.statusCode == 401, getAuthToken() != nil, KeychainService.shared.getRefreshToken() != nil {
                let failedAccess = getAuthToken()
                let newToken = try await resolveAccessTokenAfter401(failedAccessToken: failedAccess)
                var retry = URLRequest(url: url)
                retry.httpMethod = "POST"
                retry.setValue("application/json", forHTTPHeaderField: "Content-Type")
                retry.setValue("Bearer \(newToken)", forHTTPHeaderField: "Authorization")
                retry.httpBody = try JSONSerialization.data(withJSONObject: body, options: [])
                let (retryData, retryHttp) = try await sessionDataWithRateLimitRetry(for: retry)
                guard (200...299).contains(retryHttp.statusCode) else {
                    throw httpFailureError(data: retryData, statusCode: retryHttp.statusCode)
                }
                return Self.parseContributionSubmitResult(from: retryData)
            }
            throw httpFailureError(data: data, statusCode: http.statusCode)
        }
        return Self.parseContributionSubmitResult(from: data)
    }

    private static func parseContributionSubmitResult(from data: Data) -> DiveSiteContributionSubmitResult {
        guard
            let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
            let payload = json["data"] as? [String: Any]
        else {
            return DiveSiteContributionSubmitResult(chatConversationId: nil, chatWarning: nil)
        }
        let chatId = (payload["chatConversationId"] as? String)?
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let warning = (payload["chatWarning"] as? String)?
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return DiveSiteContributionSubmitResult(
            chatConversationId: (chatId?.isEmpty == false) ? chatId : nil,
            chatWarning: (warning?.isEmpty == false) ? warning : nil
        )
    }

    struct DiveSiteContributionMineItem: Identifiable, Equatable {
        let id: String
        let contributionType: String
        let diveSiteId: String?
        let diveSiteName: String?
        let message: String?
        let status: String
        let rejectionReason: String?
        let createdAt: String?
        /// Present when support thread already exists; nil → show retry.
        var chatConversationId: String?
    }

    /// `GET /api/v1/dive-sites/contributions/mine`
    func listMyDiveSiteContributions(limit: Int = 30) async throws -> [DiveSiteContributionMineItem] {
        struct Envelope: Decodable {
            let data: [Row]?
            struct Row: Decodable {
                let id: String
                let contribution_type: String?
                let dive_site_id: String?
                let diveSiteName: String?
                let message: String?
                let status: String?
                let rejection_reason: String?
                let created_at: String?
                let chatConversationId: String?
            }
        }
        let env: Envelope = try await request(
            endpoint: "/api/v1/dive-sites/contributions/mine?limit=\(limit)",
            method: .get
        )
        return (env.data ?? []).map { row in
            let chat = row.chatConversationId?.trimmingCharacters(in: .whitespacesAndNewlines)
            return DiveSiteContributionMineItem(
                id: row.id,
                contributionType: row.contribution_type ?? "",
                diveSiteId: row.dive_site_id,
                diveSiteName: row.diveSiteName,
                message: row.message,
                status: row.status ?? "",
                rejectionReason: row.rejection_reason,
                createdAt: row.created_at,
                chatConversationId: (chat?.isEmpty == false) ? chat : nil
            )
        }
    }

    /// Retry / open contribution support chat (`POST /api/chat/conversations/contribution-support`).
    func openContributionSupportChat(contributionId: String) async throws -> ChatConversation {
        struct Body: Codable {
            let contributionId: String
        }
        return try await request(
            endpoint: "/api/chat/conversations/contribution-support",
            method: .post,
            body: Body(contributionId: contributionId)
        )
    }
    
    /// Chat WebSocket path is **not** under `/api`.
    /// Prefer `chatWebSocketRequest` (Authorization Bearer) — query `?token=` is deprecated.
    func chatWebSocketURL(accessToken: String) -> URL? {
        chatWebSocketRequest(accessToken: accessToken)?.url
    }

    /// WebSocket upgrade with access JWT in `Authorization` (not query string).
    func chatWebSocketRequest(accessToken: String) -> URLRequest? {
        var host = baseURL
            .replacingOccurrences(of: "http://", with: "ws://")
            .replacingOccurrences(of: "https://", with: "wss://")
        while host.hasSuffix("/") {
            host.removeLast()
        }
        guard let url = URL(string: "\(host)/ws/chat") else { return nil }
        var request = URLRequest(url: url)
        request.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization")
        return request
    }
}

// MARK: - Filter Models

struct DiveSiteFilters: Codable, Sendable, Equatable {
    var siteType: DiveSiteType?
    var difficulty: DifficultyLevel?
    var minDepth: Double?
    var maxDepth: Double?
    var marineLife: [String]?
    var minRating: Double?
    var country: String?
    var accessTypes: [String]? // ["shore", "boat"]
}

struct DiveCenterFilters: Codable, Sendable {
    var city: String?
    var country: String?
    var minRating: Double?
    var serviceType: Service.ServiceType?
    var certificationAgency: String?
    var languages: [String]?
    var nitroxAvailable: Bool?
    var maxPrice: Double?
    var maxDistance: Double?
    var centerLatitude: Double?
    var centerLongitude: Double?
}

struct ShopFilters: Codable, Sendable {
    var shopType: ShopType?
    var brands: [String]?
    var serviceAvailable: Bool?
    var minRating: Double?
    var country: String?
    var region: String?
    var maxDistance: Double?
    var centerLatitude: Double?
    var centerLongitude: Double?
}

extension NetworkService {
    // Localization
    func getTranslations(language: String) async throws -> [String: [String: String]] {
        return try await request(endpoint: "/api/localization/\(language)")
    }
    
    // Countries
    func getCountries() async throws -> [String] {
        let countries = try await getCountriesFull()
        
        // Extract country names with localization support
        let countryNames = countries.map { $0.displayName }.sorted()
        
        return countryNames
    }
    
    func getCountriesFromDiveSites() async throws -> (success: Bool, data: [String]) {
        struct Response: Decodable {
            let success: Bool
            let data: [String]
        }
        let response: Response = try await request(endpoint: "/api/v1/dive-sites/countries")
        return (response.success, response.data)
    }

    func getSiteTypesFromDiveSites() async throws -> (success: Bool, data: [String]) {
        struct Response: Decodable {
            let success: Bool
            let data: [String]
        }
        let response: Response = try await request(endpoint: "/api/v1/dive-sites/site-types")
        return (response.success, response.data)
    }

    func getCountriesFromDiveCenters() async throws -> (success: Bool, data: [String]) {
        struct Response: Decodable {
            let success: Bool
            let data: [String]
        }
        let response: Response = try await request(endpoint: "/api/v1/dive-centers/countries")
        return (response.success, response.data)
    }

    func getCountriesFromShops() async throws -> (success: Bool, data: [String]) {
        struct Response: Decodable {
            let success: Bool
            let data: [String]
        }
        let response: Response = try await request(endpoint: "/api/v1/shops/countries")
        return (response.success, response.data)
    }

    func getRegionsFromShops(country: String) async throws -> [String] {
        struct Response: Decodable {
            let success: Bool
            let data: [String]
        }
        guard let encoded = country.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) else {
            throw NetworkError.invalidURL
        }
        let response: Response = try await request(endpoint: "/api/v1/shops/regions?country=\(encoded)")
        guard response.success else { return [] }
        return response.data
    }

    func getRegionsFromDiveSites(country: String) async throws -> [String] {
        struct Response: Decodable {
            let success: Bool
            let data: [String]
        }
        guard let encoded = country.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) else {
            throw NetworkError.invalidURL
        }
        let response: Response = try await request(endpoint: "/api/v1/dive-sites/regions?country=\(encoded)")
        guard response.success else { return [] }
        return response.data
    }

    func getCountriesFull() async throws -> [Country] {
        struct CountryResponse: Codable {
            let id: String
            let name: String
            let localizedNames: [String: String]?
            let regions: [RegionResponse]?
            
            struct RegionResponse: Codable {
                let name: String
                let localizedNames: [String: String]?
            }
        }
        
        let countriesResponse: [CountryResponse] = try await request(endpoint: "/api/countries")
        
        // Convert to Country objects
        let countries = countriesResponse.map { response -> Country in
            let regions = response.regions?.map { regionResponse -> Country.Region in
                Country.Region(
                    name: regionResponse.name,
                    localizedNames: regionResponse.localizedNames ?? [:]
                )
            }
            
            return Country(
                id: response.id,
                name: response.name,
                localizedNames: response.localizedNames ?? [:],
                regions: regions
            )
        }
        
        return countries
    }
    
    func getRegions(country: String) async throws -> [String] {
        struct RegionResponse: Codable {
            let id: String
            let name: String
            let localizedNames: [String: String]?
        }
        
        // Encode country name for URL
        guard let encodedCountry = country.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) else {
            throw NetworkError.invalidURL
        }
        
        let regionsResponse: [RegionResponse] = try await request(endpoint: "/api/regions?country=\(encodedCountry)")
        
        // Get current language from LocalizationService
        let currentLanguage = LocalizationService.shared.currentLanguage.rawValue
        
        // Extract region names with localization support
        let regionNames = regionsResponse.map { region -> String in
            // Try to get localized name first, fallback to default name
            if let localizedNames = region.localizedNames,
               let localizedName = localizedNames[currentLanguage] {
                return localizedName
            }
            return region.name
        }.sorted()
        
        return regionNames
    }
    
    // Translation
    func translateText(text: String, from sourceLanguage: String, to targetLanguage: String) async throws -> String {
        struct TranslateRequest: Codable {
            let text: String
            let sourceLanguage: String
            let targetLanguage: String
        }
        
        struct TranslateResponse: Codable {
            let translatedText: String
        }
        
        let request = TranslateRequest(text: text, sourceLanguage: sourceLanguage, targetLanguage: targetLanguage)
        let response: TranslateResponse = try await self.request(
            endpoint: "/api/translate",
            method: .post,
            body: request
        )
        return response.translatedText
    }
    
    func translateTextBatch(texts: [String], from sourceLanguage: String, to targetLanguage: String) async throws -> [String] {
        struct TranslateBatchRequest: Codable {
            let texts: [String]
            let sourceLanguage: String
            let targetLanguage: String
        }
        
        struct TranslateBatchResponse: Codable {
            let translatedTexts: [String]
        }
        
        let request = TranslateBatchRequest(texts: texts, sourceLanguage: sourceLanguage, targetLanguage: targetLanguage)
        let response: TranslateBatchResponse = try await self.request(
            endpoint: "/api/translate/batch",
            method: .post,
            body: request
        )
        return response.translatedTexts
    }
    
    // Admin API
    func getCenterBookings(centerId: String? = nil) async throws -> [Booking] {
        var endpoint = "/api/admin/bookings"
        if let centerId = centerId {
            endpoint += "?centerId=\(centerId)"
        }
        return try await request(endpoint: endpoint)
    }
    
    func updateBookingStatus(
        bookingId: String,
        status: Booking.BookingStatus,
        finalPriceAmount: Double? = nil,
        finalPriceCurrency: String? = nil,
        manualVerificationNote: String? = nil
    ) async throws -> Booking {
        struct UpdateRequest: Codable {
            let status: String
            let finalPriceAmount: Double?
            let finalPriceCurrency: String?
            let manualVerificationNote: String?
        }
        let request = UpdateRequest(
            status: status.rawValue,
            finalPriceAmount: finalPriceAmount,
            finalPriceCurrency: finalPriceCurrency,
            manualVerificationNote: manualVerificationNote
        )
        return try await self.request(
            endpoint: "/api/admin/bookings/\(bookingId)/status",
            method: .patch,
            body: request
        )
    }
    
    func getCenterGear(centerId: String) async throws -> [GearItem] {
        return try await request(endpoint: "/api/admin/centers/\(centerId)/gear")
    }

    /// `POST /api/admin/centers/:id/gear` — same body as Android `AdminGearCreateRequestDto`.
    func createCenterGear(
        centerId: String,
        name: String,
        category: String,
        manufacturer: String?
    ) async throws -> GearItem {
        struct Body: Codable {
            let name: String
            let category: String?
            let manufacturer: String?
            let status: String?
            let condition: String?
        }
        let trimmedName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        let mfg = manufacturer?.trimmingCharacters(in: .whitespacesAndNewlines)
        return try await request(
            endpoint: "/api/admin/centers/\(centerId)/gear",
            method: .post,
            body: Body(
                name: trimmedName,
                category: category.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "other" : category,
                manufacturer: (mfg?.isEmpty == false) ? mfg : nil,
                status: "available",
                condition: "good"
            )
        )
    }
    
    func updateGearStatus(gearId: String, status: GearItem.GearStatus) async throws -> GearItem {
        struct UpdateRequest: Codable {
            let status: String
        }
        let request = UpdateRequest(status: status.rawValue)
        return try await self.request(
            endpoint: "/api/admin/gear/\(gearId)/status",
            method: .patch,
            body: request
        )
    }

    // MARK: - Center inventory (admin mobile; mirrors Android PartnerAdminApi)

    struct CenterInventoryItemDTO: Codable, Identifiable {
        var id: String
        var diveCenterId: String?
        var name: String
        var category: String
        var status: String
        var condition: String
        var location: String?
        var size: String?
        var notes: String?
        var issuedToName: String?
        var dueAt: String?
        var checkoutNotes: String?
        var checkoutHandedOffBy: String?
        var checkoutHandedOffAt: Date?
        var checkoutSignatureBase64: String?
        var createdAt: Date
    }

    struct CenterInventoryTicketEventDTO: Codable {
        var type: String
        var at: Date
        var note: String?
    }

    struct CenterInventoryTicketDTO: Codable, Identifiable {
        var id: String
        var diveCenterId: String?
        var itemId: String
        var itemName: String
        var title: String
        var status: String
        var priority: String
        var description: String?
        var checklist: [String]?
        var signedBy: String?
        var signedAt: Date?
        var startedAt: Date?
        var completedAt: Date?
        var events: [CenterInventoryTicketEventDTO]?
        var createdAt: Date
    }

    func listInventoryItems(centerId: String) async throws -> [CenterInventoryItemDTO] {
        try await request(endpoint: "/api/admin/centers/\(centerId)/inventory/items")
    }

    func upsertInventoryItem(centerId: String, item: CenterInventoryItemDTO) async throws -> CenterInventoryItemDTO {
        try await request(
            endpoint: "/api/admin/centers/\(centerId)/inventory/items",
            method: .post,
            body: item
        )
    }

    func deleteInventoryItem(itemId: String) async throws {
        do {
            let _: EmptyResponse = try await request(
                endpoint: "/api/admin/inventory/items/\(itemId)",
                method: .delete
            )
        } catch NetworkError.decodingError {
            // Nest returns 204 No Content (empty body).
        }
    }

    func listInventoryTickets(centerId: String) async throws -> [CenterInventoryTicketDTO] {
        try await request(endpoint: "/api/admin/centers/\(centerId)/inventory/tickets")
    }

    func upsertInventoryTicket(centerId: String, ticket: CenterInventoryTicketDTO) async throws -> CenterInventoryTicketDTO {
        try await request(
            endpoint: "/api/admin/centers/\(centerId)/inventory/tickets",
            method: .post,
            body: ticket
        )
    }
    
    func getCenterInstructors(centerId: String) async throws -> [User] {
        return try await request(endpoint: "/api/admin/centers/\(centerId)/instructors")
    }

    struct AffiliatedSitesResponse: Codable {
        let siteIds: [String]
    }

    func getAffiliatedSites(centerId: String) async throws -> [String] {
        let res: AffiliatedSitesResponse = try await request(
            endpoint: "/api/admin/centers/\(centerId)/affiliated-sites"
        )
        return res.siteIds
    }

    func updateDiveCenterAffiliatedSites(centerId: String, siteIds: [String]) async throws -> [String] {
        struct Body: Codable {
            let siteIds: [String]
        }
        let res: AffiliatedSitesResponse = try await request(
            endpoint: "/api/admin/centers/\(centerId)/affiliated-sites",
            method: .patch,
            body: Body(siteIds: siteIds)
        )
        return res.siteIds
    }
    
    func getAdminErrorStats() async throws -> AdminViewModel.ErrorStats {
        return try await request(endpoint: "/api/admin/error-stats")
    }
    
    // Instructor API
    func getInstructorBookings(instructorId: String? = nil) async throws -> [Booking] {
        // Backend uses current user's ID from JWT token, so we don't need to pass instructorId
        let endpoint = "/api/instructor/bookings"
        return try await request(endpoint: endpoint)
    }
    
    func markDiveCompleted(
        bookingId: String,
        finalPriceAmount: Double? = nil,
        finalPriceCurrency: String? = nil,
        manualVerificationNote: String? = nil
    ) async throws -> Booking {
        struct Body: Codable {
            let finalPriceAmount: Double?
            let finalPriceCurrency: String?
            let manualVerificationNote: String?
        }
        let hasOverride =
            finalPriceAmount != nil
            || !(finalPriceCurrency?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true)
            || !(manualVerificationNote?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true)
        if hasOverride {
            return try await request(
                endpoint: "/api/instructor/bookings/\(bookingId)/complete",
                method: .post,
                body: Body(
                    finalPriceAmount: finalPriceAmount,
                    finalPriceCurrency: finalPriceCurrency,
                    manualVerificationNote: manualVerificationNote
                )
            )
        }
        return try await request(
            endpoint: "/api/instructor/bookings/\(bookingId)/complete",
            method: .post,
            body: Body(
                finalPriceAmount: nil,
                finalPriceCurrency: nil,
                manualVerificationNote: nil
            )
        )
    }
    
    /// GDPR/DSAR: download personal data JSON from `GET /api/users/me/export`.
    func downloadGDPRExportFile() async throws -> URL {
        let endpoint = "/api/users/me/export"
        guard let url = URL(string: baseURL + endpoint) else {
            throw NetworkError.invalidURL
        }
        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        if let token = getAuthToken() {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        var (data, http) = try await sessionDataWithRateLimitRetry(for: req)
        if http.statusCode == 401 {
            let token = try await resolveAccessTokenAfter401(failedAccessToken: getAuthToken())
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
            (data, http) = try await sessionDataWithRateLimitRetry(for: req)
        }
        guard (200...299).contains(http.statusCode) else {
            throw NetworkError.serverError(http.statusCode)
        }
        let pretty: Data
        if let obj = try? JSONSerialization.jsonObject(with: data),
           JSONSerialization.isValidJSONObject(obj),
           let formatted = try? JSONSerialization.data(
            withJSONObject: obj,
            options: [.prettyPrinted, .sortedKeys]
           ) {
            pretty = formatted
        } else {
            pretty = data
        }
        let fileURL = FileManager.default.temporaryDirectory
            .appendingPathComponent("divehub-gdpr-export-\(Int(Date().timeIntervalSince1970)).json")
        try pretty.write(to: fileURL, options: .atomic)
        return fileURL
    }

    // Social API
    func searchUsers(query: String) async throws -> [User] {
        let endpoint = "/api/users/search?query=\(query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? query)"
        do {
            let results: [User] = try await request(endpoint: endpoint)
            return results
        } catch {
            throw error
        }
    }
    
    func getUser(userId: String) async throws -> User {
        return try await request(endpoint: "/api/users/\(userId)")
    }
    
    static func isFriendRequestConflict(_ error: NetworkError) -> Bool {
        switch error {
        case .serverError(400):
            return true
        case .serverErrorWithDetail(400, let message):
            let lower = message.lowercased()
            return lower.contains("friend request")
                || lower.contains("already friends")
                || lower.contains("already pending")
        default:
            return false
        }
    }

    func sendFriendRequest(userId: String) async throws {struct FriendRequest: Codable {
            let userId: String
        }
        let request = FriendRequest(userId: userId)
        do {
            _ = try await self.request(
                endpoint: "/api/friends/requests",
                method: .post,
                body: request
            ) as EmptyResponse} catch let error as NetworkError {
            if Self.isFriendRequestConflict(error) {
                throw FriendRequestError.alreadyExists
            }
            throw error
        } catch {throw error
        }
    }
    
    func getFriends() async throws -> [User] {
        return try await request(endpoint: "/api/friends")
    }
    
    func acceptFriendRequest(userId: String) async throws {
        _ = try await self.request(
            endpoint: "/api/friends/requests/\(userId)/accept",
            method: .post
        ) as EmptyResponse
    }
    
    struct FriendRequestResponse: Codable {
        let id: String
        let user: User
        let createdAt: Date
    }
    
    func getSentFriendRequests() async throws -> [FriendRequestResponse] {
        return try await request(endpoint: "/api/friends/requests/sent")
    }
    
    func getReceivedFriendRequests() async throws -> [FriendRequestResponse] {
        return try await request(endpoint: "/api/friends/requests/received")
    }
    
    func declineFriendRequest(friendshipId: String) async throws {
        _ = try await self.request(
            endpoint: "/api/friends/requests/\(friendshipId)",
            method: .delete
        ) as EmptyResponse
    }

    func unfriend(userId: String) async throws {
        _ = try await self.request(
            endpoint: "/api/friends/\(userId)",
            method: .delete
        ) as EmptyResponse
    }

    // MARK: - Find buddy (place + time, not trips)

    func getMyBuddySearch() async throws -> BuddySearchIntent? {
        struct MeResponse: Codable { let search: BuddySearchIntent? }
        let res: MeResponse = try await request(endpoint: "/api/buddy-search/me")
        return res.search
    }

    func upsertBuddySearch(
        place: String,
        dateFrom: String,
        dateTo: String,
        certificationLevel: String?,
        diveCount: Int?,
        languages: [String],
        interests: [String]
    ) async throws -> BuddySearchUpsertResponse {
        let body = BuddySearchUpsertBody(
            place: place,
            dateFrom: dateFrom,
            dateTo: dateTo,
            certificationLevel: certificationLevel,
            diveCount: diveCount,
            languages: languages,
            interests: interests
        )
        return try await request(
            endpoint: "/api/buddy-search",
            method: .put,
            body: body
        )
    }

    func listBuddySearchMatches() async throws -> BuddySearchMatchesResponse {
        do {
            return try await request(endpoint: "/api/buddy-search/matches")
        } catch {
            if Self.isCatalogExploreUnavailable(error) {
                return BuddySearchMatchesResponse.empty
            }
            throw error
        }
    }

    func listBuddySearchListings(
        place: String? = nil,
        dateFrom: String? = nil,
        dateTo: String? = nil,
        certificationLevel: String? = nil,
        languages: [String] = [],
        interests: [String] = []
    ) async throws -> BuddySearchMatchesResponse {
        var items: [URLQueryItem] = []
        if let place, place.count >= 2 {
            items.append(URLQueryItem(name: "place", value: place))
        }
        if let dateFrom, !dateFrom.isEmpty {
            items.append(URLQueryItem(name: "dateFrom", value: dateFrom))
        }
        if let dateTo, !dateTo.isEmpty {
            items.append(URLQueryItem(name: "dateTo", value: dateTo))
        }
        if let certificationLevel, !certificationLevel.isEmpty {
            items.append(URLQueryItem(name: "certificationLevel", value: certificationLevel))
        }
        if !languages.isEmpty {
            items.append(URLQueryItem(name: "languages", value: languages.joined(separator: ",")))
        }
        if !interests.isEmpty {
            items.append(URLQueryItem(name: "interests", value: interests.joined(separator: ",")))
        }
        var endpoint = "/api/buddy-search/listings"
        if !items.isEmpty {
            let query = items.map { item in
                let name = item.name.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? item.name
                let value = (item.value ?? "").addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ""
                return "\(name)=\(value)"
            }.joined(separator: "&")
            endpoint += "?" + query
        }
        do {
            return try await request(endpoint: endpoint)
        } catch {
            if Self.isHttpNotFoundForExploreFallback(error) || Self.isCatalogExploreUnavailable(error) {
                return BuddySearchMatchesResponse.empty
            }
            throw error
        }
    }
    
    // Profile Image Upload — private user-media (signed GET; not world-readable UUID).
    func uploadProfileImage(imageData: Data) async throws -> String {
        try await performMediaUpload(
            data: imageData,
            fileName: "avatar.jpg",
            mimeType: "image/jpeg",
            allowAuthRetry: true,
            visibility: "private"
        )
    }
    
    // MARK: - Certifications API

    nonisolated private static func certificationIssueDateString(from date: Date) -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(secondsFromGMT: 0)
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.string(from: date)
    }

    nonisolated private static func makeCreateCertificationPayload(
        draft: CreateCertificationDraft,
        cardImageUrl: String?
    ) throws -> Data {
        let trimmedAgency = Self.stableString(draft.agency).trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedLevel = Self.stableString(draft.level).trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedAgency.isEmpty, !trimmedLevel.isEmpty else {
            throw NetworkError.unknown(NSError(domain: "NetworkService", code: -4, userInfo: [
                NSLocalizedDescriptionKey: "Organization and level are required",
            ]))
        }

        var payload: [String: Any] = [
            "agency": trimmedAgency,
            "level": trimmedLevel,
            "issueDate": certificationIssueDateString(from: draft.issueDate),
            "verificationStatus": draft.verificationStatus,
        ]
        if let instructorNumber = draft.instructorNumber.map({ Self.stableString($0).trimmingCharacters(in: .whitespacesAndNewlines) }),
           !instructorNumber.isEmpty {
            payload["instructorNumber"] = instructorNumber
        }
        if let certificateNumber = draft.certificateNumber.map({ Self.stableString($0).trimmingCharacters(in: .whitespacesAndNewlines) }),
           !certificateNumber.isEmpty {
            payload["certificateNumber"] = certificateNumber
        }
        if let cardImageUrl = cardImageUrl.map({ Self.stableString($0).trimmingCharacters(in: .whitespacesAndNewlines) }),
           !cardImageUrl.isEmpty {
            payload["cardImageUrl"] = cardImageUrl
        }

        return try encodeJSONObject(payload)
    }

    nonisolated private static func stableString(_ text: String) -> String {
        SafeString.bounded(text, maxUTF16Units: 512)
    }

    nonisolated private static func buildCertCardMultipartBody(imageData: Data, boundary: String) -> Data {
        var body = Data()
        body.append("--\(boundary)\r\n".data(using: .utf8)!)
        body.append("Content-Disposition: form-data; name=\"file\"; filename=\"image.jpg\"\r\n".data(using: .utf8)!)
        body.append("Content-Type: image/jpeg\r\n\r\n".data(using: .utf8)!)
        body.append(imageData)
        body.append("\r\n".data(using: .utf8)!)
        // Cert cards carry ID-bearing imagery — private signed user-media.
        body.append("--\(boundary)\r\n".data(using: .utf8)!)
        body.append("Content-Disposition: form-data; name=\"visibility\"\r\n\r\n".data(using: .utf8)!)
        body.append("private\r\n".data(using: .utf8)!)
        body.append("--\(boundary)--\r\n".data(using: .utf8)!)
        return body
    }

    nonisolated static func resolvedAPIBaseURL() -> String {
        #if DEBUG
        let raw = UserDefaults.standard.string(forKey: apiBaseURLUserDefaultsKey)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !raw.isEmpty {
            return raw.hasSuffix("/") ? String(raw.dropLast()) : raw
        }
        #endif
        return productionAPIBaseURL
    }

    func getCertifications(userId: String) async throws -> [Certification] {
        let endpoint = "/api/users/\(userId)/certifications"
        do {
            return try await request(endpoint: endpoint)
        } catch let error as NetworkError {
            if case .serverError(404) = error {
                throw NetworkError.serverErrorWithDetail(
                    404,
                    LocalizationService.shared.localizedString("certificationsApiUnavailable", table: "settings")
                )
            }
            if case .serverErrorWithDetail(404, _) = error {
                throw NetworkError.serverErrorWithDetail(
                    404,
                    LocalizationService.shared.localizedString("certificationsApiUnavailable", table: "settings")
                )
            }
            throw error
        }
    }
    
    nonisolated func createCertification(
        userId: String,
        draft: CreateCertificationDraft,
        cardImageData: Data?,
        accessToken: String
    ) async throws -> Certification {
        try await CertificationSubmitAPI.create(
            userId: userId,
            draft: draft,
            cardImageData: cardImageData,
            accessToken: accessToken
        )
    }

    func deleteCertification(certificationId: String) async throws {
        let endpoint = "/api/users/certifications/\(certificationId)"
        let _: EmptyResponse = try await request(endpoint: endpoint, method: .delete)
    }

    func updateCertificationCardImage(
        certificationId: String,
        cardImageData: Data
    ) async throws -> Certification {
        let cardImageUrl = try await uploadImage(imageData: cardImageData)
        return try await updateCertification(
            certificationId: certificationId,
            agency: nil,
            level: nil,
            issueDate: nil,
            instructorNumber: nil,
            certificateNumber: nil,
            cardImageUrl: cardImageUrl
        )
    }

    func updateCertification(
        certificationId: String,
        agency: String?,
        level: String?,
        issueDate: Date?,
        instructorNumber: String?,
        certificateNumber: String?,
        cardImageUrl: String? = nil
    ) async throws -> Certification {
        struct UpdateCertificationRequest: Encodable {
            let agency: String?
            let level: String?
            let issueDate: String?
            let instructorNumber: String?
            let certificateNumber: String?
            let cardImageUrl: String?

            enum CodingKeys: String, CodingKey {
                case agency, level, issueDate, instructorNumber, certificateNumber, cardImageUrl
            }

            func encode(to encoder: Encoder) throws {
                var container = encoder.container(keyedBy: CodingKeys.self)
                if let agency { try container.encode(agency, forKey: .agency) }
                if let level { try container.encode(level, forKey: .level) }
                if let issueDate { try container.encode(issueDate, forKey: .issueDate) }
                if let instructorNumber { try container.encode(instructorNumber, forKey: .instructorNumber) }
                if let certificateNumber { try container.encode(certificateNumber, forKey: .certificateNumber) }
                if let cardImageUrl { try container.encode(cardImageUrl, forKey: .cardImageUrl) }
            }
        }

        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(secondsFromGMT: 0)
        formatter.dateFormat = "yyyy-MM-dd"

        let endpoint = "/api/users/certifications/\(certificationId)"
        return try await request(
            endpoint: endpoint,
            method: .patch,
            body: UpdateCertificationRequest(
                agency: agency,
                level: level,
                issueDate: issueDate.map { formatter.string(from: $0) },
                instructorNumber: instructorNumber,
                certificateNumber: certificateNumber,
                cardImageUrl: cardImageUrl
            )
        )
    }
    
    private func uploadCertificationImage(imageData: Data) async throws -> String {
        try await uploadImage(imageData: imageData)
    }
    
    // MARK: - Media Upload
    
    func uploadImage(imageData: Data) async throws -> String {
        guard let url = URL(string: baseURL + "/api/media/upload") else {
            throw NetworkError.invalidURL
        }

        let boundary = UUID().uuidString
        let body = await Task.detached(priority: .userInitiated) {
            Self.buildCertCardMultipartBody(imageData: imageData, boundary: boundary)
        }.value

        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")

        if let token = getAuthToken() {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }

        request.httpBody = body
        let (data, response) = try await session.data(for: request)
        
        guard let httpResponse = response as? HTTPURLResponse else {
            throw NetworkError.unknown(NSError(domain: "Invalid response", code: -1))
        }
        if httpResponse.statusCode == 401 {
            let failedAccess = getAuthToken()
            let newAccessToken = try await resolveAccessTokenAfter401(failedAccessToken: failedAccess)
            request.setValue("Bearer \(newAccessToken)", forHTTPHeaderField: "Authorization")
            let (retryData, retryResponse) = try await session.data(for: request)
            guard let retryHttpResponse = retryResponse as? HTTPURLResponse else {
                throw NetworkError.unknown(NSError(domain: "Invalid response", code: -1))
            }
            guard (200...299).contains(retryHttpResponse.statusCode) else {
                throw NetworkError.serverError(retryHttpResponse.statusCode)
            }

            struct UploadResponse: Codable {
                let url: String
            }
            let decoder = JSONDecoder()
            decoder.dateDecodingStrategy = .iso8601
            let uploadResponse = try decoder.decode(UploadResponse.self, from: retryData)

            var imageUrl = uploadResponse.url
            if imageUrl.hasPrefix("/") && !imageUrl.hasPrefix("http") {
                imageUrl = baseURL + imageUrl
            }

            return imageUrl
        }
        
        guard (200...299).contains(httpResponse.statusCode) else {
            throw NetworkError.serverError(httpResponse.statusCode)
        }
        
        struct UploadResponse: Codable {
            let url: String
        }
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        let uploadResponse = try decoder.decode(UploadResponse.self, from: data)
        
        // Convert relative URL to absolute URL if needed
        var imageUrl = uploadResponse.url
        if imageUrl.hasPrefix("/") && !imageUrl.hasPrefix("http") {
            imageUrl = baseURL + imageUrl
        }
        return imageUrl
    }
    
    // MARK: - Underwater AI (backend image enhancement)
    
    /// Check if backend AI underwater service is available.
    func isUnderwaterAIAvailable() async -> Bool {
        guard let url = URL(string: baseURL + "/api/v1/underwater-ai/health") else { return false }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        if let token = getAuthToken() {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        do {
            let (data, response) = try await session.data(for: request)
            guard let http = response as? HTTPURLResponse, http.statusCode == 200 else { return false }
            struct Health: Codable { let available: Bool }
            let health = try JSONDecoder().decode(Health.self, from: data)
            return health.available
        } catch {
            return false
        }
    }
    
    /// Process underwater photo via backend AI. Returns JPEG data or throws.
    func processUnderwaterPhotoWithAI(
        imageData: Data,
        depthMeters: Double = 10,
        strength: Double = 0.7,
        useAi: Bool = true,
        pipeline: String = "default"
    ) async throws -> Data {
        try await processUnderwaterPhotoWithAI(
            imageData: imageData,
            depthMeters: depthMeters,
            strength: strength,
            useAi: useAi,
            pipeline: pipeline,
            allowAuthRetry: true
        )
    }

    private func processUnderwaterPhotoWithAI(
        imageData: Data,
        depthMeters: Double,
        strength: Double,
        useAi: Bool,
        pipeline: String,
        allowAuthRetry: Bool
    ) async throws -> Data {
        let processPath = "/api/v1/underwater-ai/process"
        let fullURLString = baseURL + processPath
        guard let url = URL(string: fullURLString) else {
            throw NetworkError.invalidURL
        }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        let boundary = UUID().uuidString
        request.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        if let token = getAuthToken() {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        var body = Data()
        body.append("--\(boundary)\r\n".data(using: .utf8)!)
        body.append("Content-Disposition: form-data; name=\"image\"; filename=\"image.jpg\"\r\n".data(using: .utf8)!)
        body.append("Content-Type: image/jpeg\r\n\r\n".data(using: .utf8)!)
        body.append(imageData)
        body.append("\r\n".data(using: .utf8)!)
        body.append("--\(boundary)\r\n".data(using: .utf8)!)
        body.append("Content-Disposition: form-data; name=\"depth_m\"\r\n\r\n".data(using: .utf8)!)
        body.append("\(depthMeters)\r\n".data(using: .utf8)!)
        body.append("--\(boundary)\r\n".data(using: .utf8)!)
        body.append("Content-Disposition: form-data; name=\"strength\"\r\n\r\n".data(using: .utf8)!)
        body.append("\(strength)\r\n".data(using: .utf8)!)
        body.append("--\(boundary)\r\n".data(using: .utf8)!)
        body.append("Content-Disposition: form-data; name=\"use_ai\"\r\n\r\n".data(using: .utf8)!)
        body.append((useAi ? "true" : "false").data(using: .utf8)!)
        body.append("\r\n".data(using: .utf8)!)
        body.append("--\(boundary)\r\n".data(using: .utf8)!)
        body.append("Content-Disposition: form-data; name=\"pipeline\"\r\n\r\n".data(using: .utf8)!)
        body.append("\(pipeline)\r\n".data(using: .utf8)!)
        body.append("--\(boundary)--\r\n".data(using: .utf8)!)
        request.httpBody = body
        let config = URLSessionConfiguration.default
        let pl = pipeline.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let heavy = (pl == "jmse1820" || pl == "article3" || pl == "gpt")
        config.timeoutIntervalForRequest = heavy ? 180 : 90
        config.timeoutIntervalForResource = heavy ? 300 : 120
        let longSession = URLSession(configuration: config)
        let (data, response) = try await longSession.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw NetworkError.noData }
        if http.statusCode == 401, allowAuthRetry,
           getAuthToken() != nil,
           KeychainService.shared.getRefreshToken() != nil {
            let failedAccess = getAuthToken()
            _ = try await resolveAccessTokenAfter401(failedAccessToken: failedAccess)
            return try await processUnderwaterPhotoWithAI(
                imageData: imageData,
                depthMeters: depthMeters,
                strength: strength,
                useAi: useAi,
                pipeline: pipeline,
                allowAuthRetry: false
            )
        }
        guard (200...299).contains(http.statusCode) else { throw NetworkError.serverError(http.statusCode) }
        return data
    }
    
    // MARK: - Underwater Vision Module (Python FastAPI, standalone)
    
    /// UserDefaults key; пусто → хост как у REST API. На **устройстве** значения `127.0.0.1` / `localhost` принудительно сбрасываются (не работают с UVM на Mac).
    static let underwaterVisionModuleBaseURLKey = "underwaterVisionModuleBaseURL"
    
    /// Base URL без завершающего `/`.
    /// По умолчанию — тот же хост, что и REST API (Nest: `/api/v1/process/photo/...` → UVM).
    /// Прямой uvicorn: в настройках `http://<LAN_IP_Мак>:8010` (на устройстве не используйте `127.0.0.1`). На симуляторе `http://127.0.0.1:8010` допустим.
    static func underwaterVisionModuleBaseURLString() -> String {
        if let override = Self.normalizedUnderwaterVisionOverrideFromUserDefaults() {
            return override
        }
        // Release: never inherit a poisoned API-base UserDefaults key.
        #if DEBUG
        let api = UserDefaults.standard.string(forKey: apiBaseURLUserDefaultsKey)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !api.isEmpty {
            return api.hasSuffix("/") ? String(api.dropLast()) : api
        }
        #endif
        return Self.productionAPIBaseURL
    }

    /// Возвращает override из UserDefaults или `nil` (тогда — API host). На физическом устройстве loopback-URL удаляются из UserDefaults и игнорируются.
    private static func normalizedUnderwaterVisionOverrideFromUserDefaults() -> String? {
        let raw = UserDefaults.standard.string(forKey: underwaterVisionModuleBaseURLKey) ?? ""
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        let normalized = trimmed.hasSuffix("/") ? String(trimmed.dropLast()) : trimmed
        #if targetEnvironment(simulator)
        return normalized
        #else
        guard let host = URL(string: normalized)?.host?.lowercased() else {
            return normalized
        }
        if Self.isLoopbackHost(host) {
            UserDefaults.standard.removeObject(forKey: underwaterVisionModuleBaseURLKey)
            return nil
        }
        return normalized
        #endif
    }

    private static func isLoopbackHost(_ host: String) -> Bool {
        let h = host.lowercased()
        if h == "127.0.0.1" || h == "localhost" { return true }
        if h == "::1" { return true }
        if h.hasPrefix("[::1]") { return true }
        return false
    }
    
    /// `true` если клиент ходит напрямую на uvicorn (порт 8010), иначе — фасад Nest `/api/v1/process/photo/...`.
    private static func isDirectUnderwaterVisionHost(_ base: String) -> Bool {
        let b = base.trimmingCharacters(in: .whitespacesAndNewlines)
        if b.hasSuffix(":8010") { return true }
        guard let u = URL(string: b) else { return b.contains(":8010") }
        if u.port == 8010 { return true }
        return false
    }
    
    private static func underwaterVisionProcessPhotoURL(base: String, engine: String, queryItems: [URLQueryItem]) -> URL? {
        let trimmed = base.trimmingCharacters(in: .whitespacesAndNewlines)
        let normalized = trimmed.hasSuffix("/") ? String(trimmed.dropLast()) : trimmed
        let pathEngine = engine.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? engine
        let fullPath: String
        if Self.isDirectUnderwaterVisionHost(normalized) {
            fullPath = "\(normalized)/v1/process/photo/\(pathEngine)"
        } else {
            let withApi = normalized.hasSuffix("/api") ? normalized : "\(normalized)/api"
            fullPath = "\(withApi)/v1/process/photo/\(pathEngine)"
        }
        var c = URLComponents(string: fullPath)
        c?.queryItems = queryItems
        return c?.url
    }
    
    /// `GET /health` (прямой UVM) или `GET /api/health` (Nest).
    func checkUnderwaterVisionModuleHealth() async -> Bool {
        let base = Self.underwaterVisionModuleBaseURLString()
        let path: String
        if Self.isDirectUnderwaterVisionHost(base) {
            path = base + "/health"
        } else {
            let withApi = base.hasSuffix("/api") ? base : base + "/api"
            path = withApi + "/health"
        }
        guard let url = URL(string: path) else { return false }
        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.timeoutInterval = 6
        do {
            let (_, response) = try await underwaterVisionPhotoSession.data(for: request)
            guard let http = response as? HTTPURLResponse, http.statusCode == 200 else { return false }
            return true
        } catch {
            return false
        }
    }
    
    /// Локаль для query (иначе на ru_RU iPhone получится `0,700000` и сервер не распарсит числа → 422/400).
    private static let underwaterVisionQueryLocale = Locale(identifier: "en_US_POSIX")
    
    /// Разбор тела ошибки `POST /v1/process/photo/...` (FastAPI `detail`, UVM `error`).
    private static func underwaterVisionErrorMessage(from data: Data) -> String? {
        guard !data.isEmpty else { return nil }
        guard let obj = try? JSONSerialization.jsonObject(with: data) else { return nil }
        if let dict = obj as? [String: Any] {
            if let s = dict["detail"] as? String, !s.isEmpty { return s }
            if let s = dict["error"] as? String, !s.isEmpty {
                if let allowed = dict["allowed"] {
                    return "\(s) (allowed: \(allowed))"
                }
                return s
            }
            if let arr = dict["detail"] as? [[String: Any]],
               let msg = arr.compactMap({ $0["msg"] as? String }).first {
                return msg
            }
            if let arr = dict["detail"] as? [String], let first = arr.first, !first.isEmpty {
                return first
            }
            if let msg = dict["message"] as? String, !msg.isEmpty { return msg }
        }
        return nil
    }
    
    /// Если JSON не разобрался — показываем сырой текст/HTML, чтобы на iPhone было видно прокси/Nest/пустой ответ.
    private static func underwaterVisionErrorFallback(data: Data) -> String {
        if data.isEmpty {
            return "empty body — check Underwater module URL (must be UVM/FastAPI with /v1/process/photo, not only Nest :3000)"
        }
        guard let raw = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines),
              !raw.isEmpty else {
            return "non‑UTF8 body (\(data.count) bytes)"
        }
        if raw.hasPrefix("<") || raw.localizedCaseInsensitiveContains("<html") {
            return "HTML error page — host may be Nest or CDN, not Python UVM on 8010"
        }
        return String(raw.prefix(400))
    }
    
    /// `POST /v1/process/photo/{engine}` — multipart `image`; optional `strength` / `depth_hint_m` в query.
    /// С `Accept: image/jpeg` сервер отдаёт сырой JPEG + `X-UVM-Report`; без — legacy JSON с hex.
    func processPhotoUnderwaterVisionModule(
        imageJPEG: Data,
        engine: String,
        strength: Double? = nil,
        depthHintMeters: Double? = nil,
        mode: String? = nil
    ) async throws -> Data {
        let base = Self.underwaterVisionModuleBaseURLString()
        var items: [URLQueryItem] = []
        if let strength {
            items.append(
                URLQueryItem(
                    name: "strength",
                    value: String(format: "%.6f", locale: Self.underwaterVisionQueryLocale, strength)
                )
            )
        }
        if let d = depthHintMeters {
            items.append(
                URLQueryItem(
                    name: "depth_hint_m",
                    value: String(format: "%.6f", locale: Self.underwaterVisionQueryLocale, d)
                )
            )
        }
        if let mode, !mode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            items.append(URLQueryItem(name: "mode", value: mode))
        }
        guard let url = Self.underwaterVisionProcessPhotoURL(base: base, engine: engine, queryItems: items) else {
            throw NetworkError.invalidURL
        }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.cachePolicy = .reloadIgnoringLocalCacheData
        request.setValue("image/jpeg", forHTTPHeaderField: "Accept")
        request.setValue("identity", forHTTPHeaderField: "Accept-Encoding")
        // Nest `/api/v1/process/photo` requires JWT; direct UVM :8010 does not.
        if let bearer = UVMVideoRequestBuilder.nestProxyAuthorizationBearer(
            baseURLString: base,
            accessToken: getAuthToken()
        ) {
            request.setValue("Bearer \(bearer)", forHTTPHeaderField: "Authorization")
        }
        let boundary = UUID().uuidString
        request.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        var body = Data(capacity: imageJPEG.count + 512)
        // Только файл — engine/strength в query (сервер надёжно различает ai1/ai2/cursor)
        body.append("--\(boundary)\r\n".data(using: .utf8)!)
        body.append("Content-Disposition: form-data; name=\"image\"; filename=\"photo.jpg\"\r\n".data(using: .utf8)!)
        body.append("Content-Type: image/jpeg\r\n\r\n".data(using: .utf8)!)
        body.append(imageJPEG)
        body.append("\r\n".data(using: .utf8)!)
        body.append("--\(boundary)--\r\n".data(using: .utf8)!)
        request.httpBody = body
        let (data, response) = try await underwaterVisionPhotoSession.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw NetworkError.noData }
        guard (200...299).contains(http.statusCode) else {
            let parsed = Self.underwaterVisionErrorMessage(from: data)
            let msg = parsed ?? Self.underwaterVisionErrorFallback(data: data)
            throw NetworkError.visionModuleHTTPError(statusCode: http.statusCode, message: msg)
        }
        var serverReportEngine = Self.underwaterVisionReportEngine(
            from: http.value(forHTTPHeaderField: "X-UVM-Report")
        )
        if serverReportEngine.isEmpty,
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
           let rep = obj["report"] as? [String: Any],
           let re = rep["engine"] as? String {
            serverReportEngine = re
        }
        if !serverReportEngine.isEmpty,
           serverReportEngine.lowercased() != engine.lowercased() {
            throw NetworkError.visionModuleHTTPError(
                statusCode: 502,
                message: "Engine mismatch: requested '\(engine)', server used '\(serverReportEngine)'. Check UVM_URL/proxy target."
            )
        }
        if let contentType = http.value(forHTTPHeaderField: "Content-Type"),
           contentType.lowercased().contains("image/jpeg") {
            return data
        }
        struct UVMEnvelope: Decodable {
            let image_jpeg_base64: String
        }
        let env = try JSONDecoder().decode(UVMEnvelope.self, from: data)
        guard let jpeg = Data(hexEncoded: env.image_jpeg_base64) else {
            throw NetworkError.decodingError
        }
        return jpeg
    }

    private static func underwaterVisionReportEngine(from reportHeader: String?) -> String {
        guard let reportHeader,
              let reportData = reportHeader.data(using: .utf8),
              let rep = try? JSONSerialization.jsonObject(with: reportData) as? [String: Any],
              let engine = rep["engine"] as? String else {
            return ""
        }
        return engine
    }

    /// `POST /v1/process/video/{engine}` — multipart `video`; returns processed mp4 bytes.
    /// With `progress`, uses background URLSession (survives minimize). Without — foreground one-shot.
    func processVideoUnderwaterVisionModule(
        videoData: Data,
        engine: String,
        sourceVideoDuration: TimeInterval? = nil,
        progress: (@MainActor (VideoUnderwaterProcessingProgress) -> Void)? = nil
    ) async throws -> Data {
        let base = Self.underwaterVisionModuleBaseURLString()
        guard let url = UVMVideoRequestBuilder.processVideoURL(baseURLString: base, engine: engine) else {
            throw NetworkError.invalidURL
        }

        if progress == nil {
            let boundary = UUID().uuidString
            let contentType = "multipart/form-data; boundary=\(boundary)"
            var body = Data()
            body.append("--\(boundary)\r\n".data(using: .utf8)!)
            body.append("Content-Disposition: form-data; name=\"video\"; filename=\"video.mp4\"\r\n".data(using: .utf8)!)
            body.append("Content-Type: video/mp4\r\n\r\n".data(using: .utf8)!)
            body.append(videoData)
            body.append("\r\n--\(boundary)--\r\n".data(using: .utf8)!)
            var request = UVMVideoRequestBuilder.makeUploadRequest(
                url: url,
                contentType: contentType,
                authorizationBearer: UVMVideoRequestBuilder.nestProxyAuthorizationBearer(
                    baseURLString: base,
                    accessToken: getAuthToken()
                )
            )
            request.httpBody = body
            let config = URLSessionConfiguration.default
            config.requestCachePolicy = .reloadIgnoringLocalCacheData
            config.urlCache = nil
            config.waitsForConnectivity = false
            config.timeoutIntervalForRequest = UVMVideoRequestBuilder.Timeouts.requestSeconds()
            config.timeoutIntervalForResource = UVMVideoRequestBuilder.Timeouts.resourceSeconds()
            let longSession = URLSession(configuration: config)
            let (data, response) = try await longSession.data(for: request)
            guard let http = response as? HTTPURLResponse else { throw NetworkError.noData }
            guard (200...299).contains(http.statusCode) else {
                let parsed = Self.underwaterVisionErrorMessage(from: data)
                let msg = parsed ?? Self.underwaterVisionErrorFallback(data: data)
                throw NetworkError.visionModuleHTTPError(statusCode: http.statusCode, message: msg)
            }
            return data
        }

        // Background session path via temporary job wait.
        let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("uvm_inline_\(UUID().uuidString).mp4")
        try videoData.write(to: tmp, options: .atomic)
        defer { try? FileManager.default.removeItem(at: tmp) }
        let result = try await VideoEnhancementBackgroundService.shared.enqueueAndWait(
            sourceURL: tmp,
            progress: progress!
        )
        return try Data(contentsOf: result.url)
    }

    struct SeaSplatUploadSceneResponse: Decodable {
        let scene_id: String
        let frame_count: Int
        let status: String
    }

    struct SeaSplatRunJobResponse: Decodable {
        let job_id: String
        let status: String
        let scene_id: String?
    }

    struct SeaSplatJobStatusResponse: Decodable {
        let job_id: String
        let scene_id: String
        let status: String
        let progress: Double?
        let error: String?
    }

    private static func underwaterVisionURL(
        base: String,
        directPath: String,
        proxiedPath: String,
        queryItems: [URLQueryItem] = []
    ) -> URL? {
        let trimmed = base.trimmingCharacters(in: .whitespacesAndNewlines)
        let normalized = trimmed.hasSuffix("/") ? String(trimmed.dropLast()) : trimmed
        let fullPath: String
        if Self.isDirectUnderwaterVisionHost(normalized) {
            fullPath = "\(normalized)\(directPath)"
        } else {
            let withApi = normalized.hasSuffix("/api") ? normalized : "\(normalized)/api"
            fullPath = "\(withApi)\(proxiedPath)"
        }
        var c = URLComponents(string: fullPath)
        c?.queryItems = queryItems.isEmpty ? nil : queryItems
        return c?.url
    }

    /// Uploads a SeaSplat scene as a set of frames.
    func uploadSeaSplatScene(imagesJPEG: [Data], posesJSON: String? = nil) async throws -> SeaSplatUploadSceneResponse {
        guard !imagesJPEG.isEmpty else { throw NetworkError.noData }
        let base = Self.underwaterVisionModuleBaseURLString()
        var q: [URLQueryItem] = []
        if let posesJSON, !posesJSON.isEmpty {
            q.append(URLQueryItem(name: "poses_json", value: posesJSON))
        }
        guard let url = Self.underwaterVisionURL(
            base: base,
            directPath: "/v1/seasplat/scenes",
            proxiedPath: "/v1/seasplat/scenes",
            queryItems: q
        ) else {
            throw NetworkError.invalidURL
        }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.cachePolicy = .reloadIgnoringLocalCacheData
        let boundary = UUID().uuidString
        request.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        var body = Data()
        for (idx, jpeg) in imagesJPEG.enumerated() {
            body.append("--\(boundary)\r\n".data(using: .utf8)!)
            body.append("Content-Disposition: form-data; name=\"images\"; filename=\"frame_\(idx).jpg\"\r\n".data(using: .utf8)!)
            body.append("Content-Type: image/jpeg\r\n\r\n".data(using: .utf8)!)
            body.append(jpeg)
            body.append("\r\n".data(using: .utf8)!)
        }
        body.append("--\(boundary)--\r\n".data(using: .utf8)!)
        request.httpBody = body
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw NetworkError.noData }
        guard (200...299).contains(http.statusCode) else {
            let parsed = Self.underwaterVisionErrorMessage(from: data) ?? Self.underwaterVisionErrorFallback(data: data)
            throw NetworkError.visionModuleHTTPError(statusCode: http.statusCode, message: parsed)
        }
        guard let decoded = try? JSONDecoder().decode(SeaSplatUploadSceneResponse.self, from: data) else {
            throw NetworkError.decodingError
        }
        return decoded
    }

    func runSeaSplatJob(sceneId: String) async throws -> SeaSplatRunJobResponse {
        struct Body: Encodable { let scene_id: String }
        let b = Body(scene_id: sceneId)
        let base = Self.underwaterVisionModuleBaseURLString()
        guard let url = Self.underwaterVisionURL(
            base: base,
            directPath: "/v1/seasplat/jobs",
            proxiedPath: "/v1/seasplat/jobs"
        ) else { throw NetworkError.invalidURL }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = try JSONEncoder().encode(b)
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw NetworkError.noData }
        guard (200...299).contains(http.statusCode) else {
            let parsed = Self.underwaterVisionErrorMessage(from: data) ?? Self.underwaterVisionErrorFallback(data: data)
            throw NetworkError.visionModuleHTTPError(statusCode: http.statusCode, message: parsed)
        }
        guard let decoded = try? JSONDecoder().decode(SeaSplatRunJobResponse.self, from: data) else {
            throw NetworkError.decodingError
        }
        return decoded
    }

    func seaSplatJobStatus(jobId: String) async throws -> SeaSplatJobStatusResponse {
        let base = Self.underwaterVisionModuleBaseURLString()
        guard let url = Self.underwaterVisionURL(
            base: base,
            directPath: "/v1/seasplat/jobs/\(jobId)",
            proxiedPath: "/v1/seasplat/jobs/\(jobId)"
        ) else { throw NetworkError.invalidURL }
        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw NetworkError.noData }
        guard (200...299).contains(http.statusCode) else {
            let parsed = Self.underwaterVisionErrorMessage(from: data) ?? Self.underwaterVisionErrorFallback(data: data)
            throw NetworkError.visionModuleHTTPError(statusCode: http.statusCode, message: parsed)
        }
        guard let decoded = try? JSONDecoder().decode(SeaSplatJobStatusResponse.self, from: data) else {
            throw NetworkError.decodingError
        }
        return decoded
    }

    func seaSplatRender(jobId: String) async throws -> Data {
        let base = Self.underwaterVisionModuleBaseURLString()
        guard let url = Self.underwaterVisionURL(
            base: base,
            directPath: "/v1/seasplat/jobs/\(jobId)/render",
            proxiedPath: "/v1/seasplat/jobs/\(jobId)/render"
        ) else { throw NetworkError.invalidURL }
        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw NetworkError.noData }
        guard (200...299).contains(http.statusCode) else {
            let parsed = Self.underwaterVisionErrorMessage(from: data) ?? Self.underwaterVisionErrorFallback(data: data)
            throw NetworkError.visionModuleHTTPError(statusCode: http.statusCode, message: parsed)
        }
        struct UVMEnvelope: Decodable { let image_jpeg_base64: String }
        let env = try JSONDecoder().decode(UVMEnvelope.self, from: data)
        guard let jpeg = Data(hexEncoded: env.image_jpeg_base64) else {
            throw NetworkError.decodingError
        }
        return jpeg
    }

    // MARK: - Trips API
    
    func getTrips(filters: TripViewModel.TripFilters? = nil) async throws -> [Trip] {
        var endpoint = "/api/trips"
        var queryItems: [URLQueryItem] = []
        
        if let filters = filters {
            if let tripType = filters.tripType {
                queryItems.append(URLQueryItem(name: "tripType", value: tripType.rawValue))
            }
            if let country = filters.country, !country.isEmpty {
                queryItems.append(URLQueryItem(name: "country", value: country))
            }
            if let startDate = filters.startDate {
                let formatter = ISO8601DateFormatter()
                formatter.formatOptions = [.withFullDate]
                queryItems.append(URLQueryItem(name: "startDate", value: formatter.string(from: startDate)))
            }
            if let endDate = filters.endDate {
                let formatter = ISO8601DateFormatter()
                formatter.formatOptions = [.withFullDate]
                queryItems.append(URLQueryItem(name: "endDate", value: formatter.string(from: endDate)))
            }
            if let minCertificationLevel = filters.minCertificationLevel {
                queryItems.append(URLQueryItem(name: "minCertificationLevel", value: minCertificationLevel))
            }
            if let nitroxAvailable = filters.nitroxAvailable {
                queryItems.append(URLQueryItem(name: "nitroxAvailable", value: String(nitroxAvailable)))
            }
            if let equipmentRentalAvailable = filters.equipmentRentalAvailable {
                queryItems.append(URLQueryItem(name: "equipmentRentalAvailable", value: String(equipmentRentalAvailable)))
            }
            if let availableSpots = filters.availableSpots, availableSpots {
                queryItems.append(URLQueryItem(name: "availableSpots", value: "true"))
            }
        }
        
        if !queryItems.isEmpty {
            let queryString = queryItems.map { "\($0.name)=\($0.value ?? "")" }.joined(separator: "&")
            endpoint = "\(endpoint)?\(queryString)"
        }

        return try await request(endpoint: endpoint)
    }
    
    func getTrip(id: String) async throws -> Trip {
        let trip: Trip = try await request(endpoint: "/api/trips/\(id)")
        return trip
    }

    func getBuddySearch() async throws -> TripBuddyListResponse {
        try await request(endpoint: "/api/buddy-search")
    }

    func upsertBuddySearch(body: TripBuddyUpsertBody) async throws -> TripBuddyListResponse {
        try await request(endpoint: "/api/buddy-search", method: .put, body: body)
    }

    func deleteBuddySearch() async throws {
        let _: EmptyResponse = try await request(
            endpoint: "/api/buddy-search",
            method: .delete
        )
    }

    func getTripBuddies(tripId: String) async throws -> TripBuddyListResponse {
        try await getBuddySearch()
    }

    func upsertTripBuddy(tripId: String, body: TripBuddyUpsertBody) async throws -> TripBuddyListResponse {
        try await upsertBuddySearch(body: body)
    }

    func deleteTripBuddy(tripId: String) async throws {
        try await deleteBuddySearch()
    }

    /// Trips the current user has booked (`GET /api/trips/mine`).
    func getMyBookedTrips() async throws -> [Trip] {
        return try await request(endpoint: "/api/trips/mine")
    }

    /// Импорт поездки по прямой ссылке сайта для текущего дайв-центра.
    struct ManagedDiveCenterBrief: Codable, Identifiable, Hashable {
        let id: String
        let name: String
    }

    private static func apiCalendarDateString(from date: Date) -> String {
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(secondsFromGMT: 0)
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.string(from: date)
    }

    func listManagedDiveCenters() async throws -> [ManagedDiveCenterBrief] {
        try await request(endpoint: "/api/admin/centers/managed", method: .get)
    }

    func importTripFromWebsite(url: String, diveCenterId: String) async throws -> Trip {
        struct ImportReq: Codable {
            let url: String
            let diveCenterId: String
        }
        struct ImportRes: Codable {
            let tripId: String
        }
        let reqBody = ImportReq(url: url, diveCenterId: diveCenterId)
        let res: ImportRes = try await request(
            endpoint: "/api/trips/import/url",
            method: .post,
            body: reqBody
        )
        return try await getTrip(id: res.tripId)
    }
    
    func createTrip(_ trip: Trip, hotelName: String? = nil, hotelUrl: String? = nil, yachtName: String? = nil, yachtUrl: String? = nil) async throws -> Trip {
        struct CreateTripDTO: Encodable {
            let diveCenterId: String?
            let tripType: String
            let name: String
            let country: String
            let region: String
            let startDate: String
            let endDate: String
            let description: String
            let totalSpots: Int
            let minimumCertificationLevel: String?
            let minimumDives: Int?
            let nitroxAvailable: Bool
            let equipmentRentalAvailable: Bool
            let hotelId: String?
            let yachtId: String?
            let hotelLabel: String?
            let yachtLabel: String?
            let groupLeaderId: String?
            let programDays: [ProgramDayDTO]
            let additionalExpenses: [ExpenseDTO]
            let priceDetails: PriceDetailsDTO
            let photoUrls: [String]
            let availableCourseIds: [String]

            struct ProgramDayDTO: Encodable {
                let id: String?
                let date: String
                let activities: [ActivityDTO]
                let description: String?

                struct ActivityDTO: Encodable {
                    let id: String?
                    let time: String
                    let activity: String
                    let diveSiteId: String?
                    let diveCenterId: String?
                    let notes: String?
                }
            }

            struct ExpenseDTO: Encodable {
                let expenseType: String
                let description: String
                let cost: Double
                let currency: String
            }

            struct PriceDetailsDTO: Encodable {
                let roomPrices: [RoomPriceDTO]?
                let yachtPrices: [YachtPriceDTO]?
                let divingPrice: Double?
                let nonDivingPrice: Double?
                let currency: String

                struct RoomPriceDTO: Encodable {
                    let roomType: String
                    let divingPrice: Double
                    let nonDivingPrice: Double
                }

                struct YachtPriceDTO: Encodable {
                    let cabinType: String
                    let divingPrice: Double
                    let nonDivingPrice: Double
                }
            }
        }

        struct TripCreatedResponse: Decodable {
            let id: String
        }

        // Hotels/yachts catalog APIs are not implemented — persist labels on the trip
        // (Android parity / migration 006). Never call createHotel/createYacht (would 404).
        let finalHotelId: String? = nil
        let finalYachtId: String? = nil

        var finalGroupLeaderId: String? = trip.groupLeaderId
        if let groupLeaderId = trip.groupLeaderId {
            // Do not swallow instructor-catalog failures — verification must succeed or create must fail.
            let instructors = try await getDiveCenterInstructors(diveCenterId: trip.organizerId)
            if !instructors.contains(where: { $0.id == groupLeaderId }) {
                finalGroupLeaderId = nil
            }
        }

        let trimmedRegion = trip.region?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let hotelLabel = trip.tripType == .daily
            ? hotelName?.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty
            : nil
        let yachtLabel = trip.tripType == .safari
            ? yachtName?.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty
            : nil

        let dto = CreateTripDTO(
            diveCenterId: trip.organizerType == .diveCenter ? trip.organizerId : nil,
            tripType: trip.tripType.rawValue,
            name: trip.name.trimmingCharacters(in: .whitespacesAndNewlines),
            country: trip.country.trimmingCharacters(in: .whitespacesAndNewlines),
            region: trimmedRegion,
            startDate: Self.apiCalendarDateString(from: trip.startDate),
            endDate: Self.apiCalendarDateString(from: trip.endDate),
            description: trip.description,
            totalSpots: trip.totalSpots,
            minimumCertificationLevel: trip.minimumCertificationLevel?.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty,
            minimumDives: trip.minimumDives,
            nitroxAvailable: trip.nitroxAvailable,
            equipmentRentalAvailable: trip.equipmentRentalAvailable,
            hotelId: trip.tripType == .daily ? finalHotelId : nil,
            yachtId: trip.tripType == .safari ? finalYachtId : nil,
            hotelLabel: hotelLabel,
            yachtLabel: yachtLabel,
            groupLeaderId: finalGroupLeaderId,
            programDays: trip.program.map { day in
                CreateTripDTO.ProgramDayDTO(
                    id: day.id,
                    date: Self.apiCalendarDateString(from: day.date),
                    activities: day.activities.map { activity in
                        CreateTripDTO.ProgramDayDTO.ActivityDTO(
                            id: activity.id,
                            time: activity.time,
                            activity: activity.activity,
                            diveSiteId: activity.diveSiteId,
                            diveCenterId: activity.diveCenterId,
                            notes: activity.notes
                        )
                    },
                    description: day.description
                )
            },
            additionalExpenses: trip.additionalExpenses.map { expense in
                CreateTripDTO.ExpenseDTO(
                    expenseType: expense.expenseType.rawValue,
                    description: expense.description,
                    cost: expense.cost,
                    currency: expense.currency
                )
            },
            priceDetails: CreateTripDTO.PriceDetailsDTO(
                roomPrices: trip.priceDetails.roomPrices?.map { roomPrice in
                    CreateTripDTO.PriceDetailsDTO.RoomPriceDTO(
                        roomType: roomPrice.roomType,
                        divingPrice: roomPrice.divingPrice,
                        nonDivingPrice: roomPrice.nonDivingPrice
                    )
                },
                yachtPrices: trip.priceDetails.yachtPrices?.map { yachtPrice in
                    CreateTripDTO.PriceDetailsDTO.YachtPriceDTO(
                        cabinType: yachtPrice.cabinType,
                        divingPrice: yachtPrice.divingPrice,
                        nonDivingPrice: yachtPrice.nonDivingPrice
                    )
                },
                divingPrice: trip.priceDetails.divingPrice,
                nonDivingPrice: trip.priceDetails.nonDivingPrice,
                currency: trip.priceDetails.currency
            ),
            photoUrls: trip.photos,
            availableCourseIds: trip.availableCourses
        )
        let created: TripCreatedResponse = try await request(endpoint: "/api/trips", method: .post, body: dto)
        return try await getTrip(id: created.id)
    }
    
    func updateTrip(_ trip: Trip, hotelName: String? = nil, hotelUrl: String? = nil, yachtName: String? = nil, yachtUrl: String? = nil) async throws -> Trip {
        
        // Create UpdateTripDTO - similar to CreateTripDTO but excludes fields that server doesn't accept
        // IMPORTANT: We need to explicitly encode nil values as null for the server to clear fields
        struct UpdateTripDTO: Encodable {
            let tripType: String
            let name: String
            let country: String
            let region: String?
            let startDate: String
            let endDate: String
            let description: String
            let totalSpots: Int
            let minimumCertificationLevel: String?
            let minimumDives: Int?
            let nitroxAvailable: Bool
            let equipmentRentalAvailable: Bool
            let hotelId: String?
            let yachtId: String?
            let hotelLabel: String?
            let yachtLabel: String?
            let groupLeaderId: String?
            let programDays: [ProgramDayDTO]
            let additionalExpenses: [ExpenseDTO]
            let priceDetails: PriceDetailsDTO
            let photoUrls: [String]
            let availableCourseIds: [String]

            struct ProgramDayDTO: Encodable {
                let id: String?
                let date: String
                let activities: [ActivityDTO]
                let description: String?

                struct ActivityDTO: Encodable {
                    let id: String?
                    let time: String
                    let activity: String
                    let diveSiteId: String?
                    let diveCenterId: String?
                    let notes: String?
                }
            }

            struct ExpenseDTO: Encodable {
                let expenseType: String
                let description: String
                let cost: Double
                let currency: String
            }

            struct PriceDetailsDTO: Encodable {
                let roomPrices: [RoomPriceDTO]?
                let yachtPrices: [YachtPriceDTO]?
                let divingPrice: Double?
                let nonDivingPrice: Double?
                let currency: String

                struct RoomPriceDTO: Encodable {
                    let roomType: String
                    let divingPrice: Double
                    let nonDivingPrice: Double
                }

                struct YachtPriceDTO: Encodable {
                    let cabinType: String
                    let divingPrice: Double
                    let nonDivingPrice: Double
                }
            }
        }

        struct TripUpdatedResponse: Decodable {
            let id: String
        }
        
        // Convert Trip to DTO
        // For daily trips, create/update hotel first if name is provided, then use its ID
        // For safari trips, create/update yacht first if name is provided, then use its ID
        // Hotels/yachts catalog APIs are not implemented — persist labels on the trip
        // (Android parity / migration 006). Never call createHotel/createYacht (would 404).
        let finalHotelId: String? = nil
        let finalYachtId: String? = nil

        // Validate groupLeaderId - if it exists, verify the instructor exists on backend
        // If not found, set to nil to avoid "Instructor not found" error
        var finalGroupLeaderId: String? = trip.groupLeaderId
        if let groupLeaderId = trip.groupLeaderId {
            // Do not swallow instructor-catalog failures — verification must succeed or update must fail.
            let instructors = try await getDiveCenterInstructors(diveCenterId: trip.organizerId)
            if !instructors.contains(where: { $0.id == groupLeaderId }) {
                finalGroupLeaderId = nil
            }
        }
        
        let hotelLabel = trip.tripType == .daily
            ? hotelName?.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty
            : nil
        let yachtLabel = trip.tripType == .safari
            ? yachtName?.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty
            : nil
        let updateDescription = trip.description.trimmingCharacters(in: .whitespacesAndNewlines)
        let finalDescription = updateDescription.count >= 5 ? updateDescription : "—"

        let dto = UpdateTripDTO(
            tripType: trip.tripType.rawValue,
            name: trip.name.trimmingCharacters(in: .whitespacesAndNewlines),
            country: trip.country.trimmingCharacters(in: .whitespacesAndNewlines),
            region: trip.region?.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty,
            startDate: Self.apiCalendarDateString(from: trip.startDate),
            endDate: Self.apiCalendarDateString(from: trip.endDate),
            description: finalDescription,
            totalSpots: trip.totalSpots,
            minimumCertificationLevel: trip.minimumCertificationLevel?.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty,
            minimumDives: trip.minimumDives,
            nitroxAvailable: trip.nitroxAvailable,
            equipmentRentalAvailable: trip.equipmentRentalAvailable,
            hotelId: trip.tripType == .daily ? finalHotelId : nil,
            yachtId: trip.tripType == .safari ? finalYachtId : nil,
            hotelLabel: hotelLabel,
            yachtLabel: yachtLabel,
            groupLeaderId: finalGroupLeaderId,
            programDays: trip.program.map { day in
                UpdateTripDTO.ProgramDayDTO(
                    id: day.id,
                    date: Self.apiCalendarDateString(from: day.date),
                    activities: day.activities.map { activity in
                        UpdateTripDTO.ProgramDayDTO.ActivityDTO(
                            id: activity.id,
                            time: activity.time,
                            activity: activity.activity,
                            diveSiteId: activity.diveSiteId,
                            diveCenterId: activity.diveCenterId,
                            notes: activity.notes
                        )
                    },
                    description: day.description
                )
            },
            additionalExpenses: trip.additionalExpenses.map { expense in
                UpdateTripDTO.ExpenseDTO(
                    expenseType: expense.expenseType.rawValue,
                    description: expense.description,
                    cost: expense.cost,
                    currency: expense.currency
                )
            },
            priceDetails: UpdateTripDTO.PriceDetailsDTO(
                roomPrices: trip.priceDetails.roomPrices?.map { roomPrice in
                    UpdateTripDTO.PriceDetailsDTO.RoomPriceDTO(
                        roomType: roomPrice.roomType,
                        divingPrice: roomPrice.divingPrice,
                        nonDivingPrice: roomPrice.nonDivingPrice
                    )
                },
                yachtPrices: trip.priceDetails.yachtPrices?.map { yachtPrice in
                    UpdateTripDTO.PriceDetailsDTO.YachtPriceDTO(
                        cabinType: yachtPrice.cabinType,
                        divingPrice: yachtPrice.divingPrice,
                        nonDivingPrice: yachtPrice.nonDivingPrice
                    )
                },
                divingPrice: trip.priceDetails.divingPrice,
                nonDivingPrice: trip.priceDetails.nonDivingPrice,
                currency: trip.priceDetails.currency
            ),
            photoUrls: trip.photos,
            availableCourseIds: trip.availableCourses
        )
        let _: TripUpdatedResponse = try await request(endpoint: "/api/trips/\(trip.id)", method: .patch, body: dto)
        return try await getTrip(id: trip.id)
    }
    
    func deleteTrip(tripId: String) async throws {
        let _: EmptyResponse = try await request(endpoint: "/api/trips/\(tripId)", method: .delete)
    }
    
    struct BookTripResult {
        let trip: Trip
        let paymentBookingId: String?
        let payment: Booking.Payment?
        let chatConversationId: String?
    }

    struct JoinTripResult {
        let ok: Bool
        let bookedSpots: Int
        let totalSpots: Int
        let chatConversationId: String?
    }

    /// Free-trip seat request (`POST /api/trips/:id/join`). Priced trips must use `bookTrip`.
    func joinTrip(tripId: String) async throws -> JoinTripResult {
        struct JoinTripServerResponse: Decodable {
            let ok: Bool?
            let bookedSpots: Int
            let totalSpots: Int
            let chatConversationId: String?
        }
        let decoded: JoinTripServerResponse = try await request(
            endpoint: "/api/trips/\(tripId)/join",
            method: .post
        )
        return JoinTripResult(
            ok: decoded.ok ?? true,
            bookedSpots: decoded.bookedSpots,
            totalSpots: decoded.totalSpots,
            chatConversationId: decoded.chatConversationId
        )
    }

    func bookTrip(
        tripId: String,
        participants: [Trip.TripParticipant],
        payment: Booking.Payment? = nil,
        notes: String? = nil,
        clientRequestId: String? = nil,
        priceOptionId: String? = nil,
        gearRental: [Booking.GearRental]? = nil,
        requestedCourses: [Trip.RequestedCourse]? = nil
    ) async throws -> BookTripResult {
        struct BookTripRequest: Codable {
            let participants: [Trip.TripParticipant]
            let payment: Booking.Payment?
            let notes: String?
            let clientRequestId: String?
            let priceOptionId: String?
            let gearRental: [Booking.GearRental]?
            let requestedCourses: [Trip.RequestedCourse]?
        }
        struct BookTripServerResponse: Decodable {
            let trip: Trip
            let paymentBookingId: String?
            let payment: Booking.Payment?
            let chatConversationId: String?

            init(from decoder: Decoder) throws {
                trip = try Trip(from: decoder)
                let meta = try Meta(from: decoder)
                paymentBookingId = meta.paymentBookingId
                payment = meta.payment
                chatConversationId = meta.chatConversationId
            }

            private struct Meta: Decodable {
                let paymentBookingId: String?
                let payment: Booking.Payment?
                let chatConversationId: String?
            }
        }
        let body = BookTripRequest(
            participants: participants,
            payment: payment,
            notes: notes,
            clientRequestId: clientRequestId,
            priceOptionId: priceOptionId,
            gearRental: gearRental,
            requestedCourses: requestedCourses
        )
        let decoded: BookTripServerResponse = try await request(
            endpoint: "/api/trips/\(tripId)/book",
            method: .post,
            body: body
        )
        return BookTripResult(
            trip: decoded.trip,
            paymentBookingId: decoded.paymentBookingId,
            payment: decoded.payment,
            chatConversationId: decoded.chatConversationId
        )
    }

    /// Marketplace trip group chat (`GET /api/trips/:id/chat`).
    func getTripChatConversationId(tripId: String) async throws -> String {
        struct TripChatResponse: Codable {
            let conversationId: String
        }
        let res: TripChatResponse = try await request(
            endpoint: "/api/trips/\(tripId)/chat",
            method: .get
        )
        return res.conversationId
    }
    
    // MARK: - Hotels API
    
    func getHotels() async throws -> [Hotel] {
        // Hotels catalog API is not shipped — trips store hotelLabel locally.
        return []
    }
    
    func getHotel(id: String) async throws -> Hotel {
        throw NetworkError.unknown(
            NSError(
                domain: "DiveHub.Hotels",
                code: 404,
                userInfo: [
                    NSLocalizedDescriptionKey: LocalizationService.shared.localizedString(
                        "tripHotelNotFound",
                        table: "trips"
                    ),
                ]
            )
        )
    }
    
    func createHotel(name: String, url: String? = nil) async throws -> Hotel {
        // Backend has no /api/hotels write API — trip create/update uses hotelLabel instead.
        throw NetworkError.unknown(
            NSError(
                domain: "DiveHub.Hotels",
                code: 501,
                userInfo: [
                    NSLocalizedDescriptionKey: LocalizationService.shared.localizedString(
                        "tripHotelNotFound",
                        table: "trips"
                    ),
                ]
            )
        )
    }
    
    func createYacht(name: String, url: String? = nil) async throws -> Yacht {
        // Backend has no /api/yachts write API — trip create/update uses yachtLabel instead.
        throw NetworkError.unknown(
            NSError(
                domain: "DiveHub.Yachts",
                code: 501,
                userInfo: [
                    NSLocalizedDescriptionKey: LocalizationService.shared.localizedString(
                        "tripYachtNotFound",
                        table: "trips"
                    ),
                ]
            )
        )
    }
    
    // MARK: - Yachts API
    
    func getYachts() async throws -> [Yacht] {
        // Yachts catalog API is not shipped — trips store yachtLabel locally.
        return []
    }
    
    func getYacht(id: String) async throws -> Yacht {
        throw NetworkError.unknown(
            NSError(
                domain: "DiveHub.Yachts",
                code: 404,
                userInfo: [
                    NSLocalizedDescriptionKey: LocalizationService.shared.localizedString(
                        "tripYachtNotFound",
                        table: "trips"
                    ),
                ]
            )
        )
    }
    
    // MARK: - Courses API

    // MARK: - Dive Center Services API

    func getCenterServices(diveCenterId: String, includeInactive: Bool = false) async throws -> [DiveCenterService] {
        var endpoint = "/api/center-services?diveCenterId=\(diveCenterId)"
        if includeInactive {
            endpoint += "&includeInactive=true"
        }

        struct ServiceDTO: Codable {
            let id: String
            let diveCenterId: String
            let name: String
            let description: String
            let type: String
            let pricingUnit: String
            let duration: Int
            let maxParticipants: Int
            let requirements: [String]
            let includedItems: [String]
            let pricingRules: [String: String]?
            let ownGearDiscountPercent: Double?
            let groupDiscountThreshold: Int?
            let groupDiscountPercent: Double?
            let nightDiveSurchargeAmount: Double?
            let privateInstructorSurchargeAmount: Double?
            let isActive: Bool
            let price: DiveCenterService.Price
            let createdAt: Date
            let updatedAt: Date
        }

        let response: [ServiceDTO] = try await request(endpoint: endpoint)
        return response.map { row in
            DiveCenterService(
                id: row.id,
                diveCenterId: row.diveCenterId,
                name: row.name,
                description: row.description,
                type: DiveCenterService.ServiceType(rawValue: row.type) ?? .other,
                price: row.price,
                pricingUnit: row.pricingUnit,
                duration: row.duration,
                maxParticipants: row.maxParticipants,
                requirements: row.requirements,
                includedItems: row.includedItems,
                pricingRules: row.pricingRules,
                ownGearDiscountPercent: row.ownGearDiscountPercent,
                groupDiscountThreshold: row.groupDiscountThreshold,
                groupDiscountPercent: row.groupDiscountPercent,
                nightDiveSurchargeAmount: row.nightDiveSurchargeAmount,
                privateInstructorSurchargeAmount: row.privateInstructorSurchargeAmount,
                isActive: row.isActive,
                createdAt: row.createdAt,
                updatedAt: row.updatedAt
            )
        }
    }

    func createCenterService(_ service: DiveCenterService) async throws -> DiveCenterService {
        struct CreateServiceBody: Codable {
            let diveCenterId: String
            let name: String
            let description: String
            let serviceType: String
            let basePriceAmount: Double
            let currency: String
            let pricingUnit: String
            let durationMinutes: Int
            let maxParticipants: Int
            let requirements: [String]
            let includedItems: [String]
            let pricingRules: [String: String]?
            let ownGearDiscountPercent: Double?
            let groupDiscountThreshold: Int?
            let groupDiscountPercent: Double?
            let nightDiveSurchargeAmount: Double?
            let privateInstructorSurchargeAmount: Double?
            let isActive: Bool
        }

        let body = CreateServiceBody(
            diveCenterId: service.diveCenterId,
            name: service.name,
            description: service.description,
            serviceType: service.type.rawValue,
            basePriceAmount: service.price.amount,
            currency: service.price.currency,
            pricingUnit: service.pricingUnit,
            durationMinutes: service.duration,
            maxParticipants: service.maxParticipants,
            requirements: service.requirements,
            includedItems: service.includedItems,
            pricingRules: service.pricingRules,
            ownGearDiscountPercent: service.ownGearDiscountPercent,
            groupDiscountThreshold: service.groupDiscountThreshold,
            groupDiscountPercent: service.groupDiscountPercent,
            nightDiveSurchargeAmount: service.nightDiveSurchargeAmount,
            privateInstructorSurchargeAmount: service.privateInstructorSurchargeAmount,
            isActive: service.isActive
        )

        struct ServiceDTO: Codable {
            let id: String
            let diveCenterId: String
            let name: String
            let description: String
            let type: String
            let pricingUnit: String
            let duration: Int
            let maxParticipants: Int
            let requirements: [String]
            let includedItems: [String]
            let pricingRules: [String: String]?
            let ownGearDiscountPercent: Double?
            let groupDiscountThreshold: Int?
            let groupDiscountPercent: Double?
            let nightDiveSurchargeAmount: Double?
            let privateInstructorSurchargeAmount: Double?
            let isActive: Bool
            let price: DiveCenterService.Price
            let createdAt: Date
            let updatedAt: Date
        }

        let row: ServiceDTO = try await request(endpoint: "/api/center-services", method: .post, body: body)
        return DiveCenterService(
            id: row.id,
            diveCenterId: row.diveCenterId,
            name: row.name,
            description: row.description,
            type: DiveCenterService.ServiceType(rawValue: row.type) ?? .other,
            price: row.price,
            pricingUnit: row.pricingUnit,
            duration: row.duration,
            maxParticipants: row.maxParticipants,
            requirements: row.requirements,
            includedItems: row.includedItems,
            pricingRules: row.pricingRules,
            ownGearDiscountPercent: row.ownGearDiscountPercent,
            groupDiscountThreshold: row.groupDiscountThreshold,
            groupDiscountPercent: row.groupDiscountPercent,
            nightDiveSurchargeAmount: row.nightDiveSurchargeAmount,
            privateInstructorSurchargeAmount: row.privateInstructorSurchargeAmount,
            isActive: row.isActive,
            createdAt: row.createdAt,
            updatedAt: row.updatedAt
        )
    }

    func updateCenterService(_ service: DiveCenterService) async throws -> DiveCenterService {
        struct UpdateServiceBody: Codable {
            let name: String
            let description: String
            let serviceType: String
            let basePriceAmount: Double
            let currency: String
            let pricingUnit: String
            let durationMinutes: Int
            let maxParticipants: Int
            let requirements: [String]
            let includedItems: [String]
            let pricingRules: [String: String]?
            let ownGearDiscountPercent: Double?
            let groupDiscountThreshold: Int?
            let groupDiscountPercent: Double?
            let nightDiveSurchargeAmount: Double?
            let privateInstructorSurchargeAmount: Double?
            let isActive: Bool
        }

        let body = UpdateServiceBody(
            name: service.name,
            description: service.description,
            serviceType: service.type.rawValue,
            basePriceAmount: service.price.amount,
            currency: service.price.currency,
            pricingUnit: service.pricingUnit,
            durationMinutes: service.duration,
            maxParticipants: service.maxParticipants,
            requirements: service.requirements,
            includedItems: service.includedItems,
            pricingRules: service.pricingRules,
            ownGearDiscountPercent: service.ownGearDiscountPercent,
            groupDiscountThreshold: service.groupDiscountThreshold,
            groupDiscountPercent: service.groupDiscountPercent,
            nightDiveSurchargeAmount: service.nightDiveSurchargeAmount,
            privateInstructorSurchargeAmount: service.privateInstructorSurchargeAmount,
            isActive: service.isActive
        )

        struct ServiceDTO: Codable {
            let id: String
            let diveCenterId: String
            let name: String
            let description: String
            let type: String
            let pricingUnit: String
            let duration: Int
            let maxParticipants: Int
            let requirements: [String]
            let includedItems: [String]
            let pricingRules: [String: String]?
            let ownGearDiscountPercent: Double?
            let groupDiscountThreshold: Int?
            let groupDiscountPercent: Double?
            let nightDiveSurchargeAmount: Double?
            let privateInstructorSurchargeAmount: Double?
            let isActive: Bool
            let price: DiveCenterService.Price
            let createdAt: Date
            let updatedAt: Date
        }

        let row: ServiceDTO = try await request(
            endpoint: "/api/center-services/\(service.id)",
            method: .patch,
            body: body
        )
        return DiveCenterService(
            id: row.id,
            diveCenterId: row.diveCenterId,
            name: row.name,
            description: row.description,
            type: DiveCenterService.ServiceType(rawValue: row.type) ?? .other,
            price: row.price,
            pricingUnit: row.pricingUnit,
            duration: row.duration,
            maxParticipants: row.maxParticipants,
            requirements: row.requirements,
            includedItems: row.includedItems,
            pricingRules: row.pricingRules,
            ownGearDiscountPercent: row.ownGearDiscountPercent,
            groupDiscountThreshold: row.groupDiscountThreshold,
            groupDiscountPercent: row.groupDiscountPercent,
            nightDiveSurchargeAmount: row.nightDiveSurchargeAmount,
            privateInstructorSurchargeAmount: row.privateInstructorSurchargeAmount,
            isActive: row.isActive,
            createdAt: row.createdAt,
            updatedAt: row.updatedAt
        )
    }

    func deleteCenterService(serviceId: String) async throws {
        let _: EmptyResponse = try await request(
            endpoint: "/api/center-services/\(serviceId)",
            method: .delete
        )
    }
    
    func getCourses(diveCenterId: String? = nil) async throws -> [Course] {
        var endpoint = "/api/courses"
        if let diveCenterId = diveCenterId {
            endpoint += "?diveCenterId=\(diveCenterId)"
        }

        return try await request(endpoint: endpoint)
    }
    
    func getCourse(id: String) async throws -> Course {
        return try await request(endpoint: "/api/courses/\(id)")
    }
    
    func createCourse(_ course: Course) async throws -> Course {
        // Create DTO for course creation (without id, createdAt, updatedAt, and module ids)
        struct CreateCourseDTO: Codable {
            let name: String
            let level: String
            let description: String
            let trainingSystems: [String]
            let modules: [CreateModuleDTO]
            let duration: Int
            let prerequisites: [String]?
            let diveCenterId: String?
            let instructorId: String?
            let instructorIds: [String]
            
            struct CreateModuleDTO: Codable {
                let title: String
                let description: String
                let duration: Int
                let moduleType: String
                let order: Int
            }
        }
        
        // Convert Course to DTO
        let modules = course.program
            .filter { !$0.description.isEmpty }
            .map { module in
                CreateCourseDTO.CreateModuleDTO(
                    title: module.title,
                    description: module.description,
                    duration: module.duration,
                    moduleType: module.moduleType.rawValue,
                    order: module.order
                )
            }
        
        let instructorIds = course.instructorIds
        let dto = CreateCourseDTO(
            name: course.name,
            level: course.level.rawValue,
            description: course.description,
            trainingSystems: course.trainingSystems,
            modules: modules,
            duration: course.duration,
            prerequisites: course.prerequisites,
            diveCenterId: course.diveCenterId,
            instructorId: instructorIds.first ?? course.instructorId,
            instructorIds: instructorIds
        )
        
        return try await request(endpoint: "/api/courses", method: .post, body: dto)
    }
    
    func updateCourse(_ course: Course) async throws -> Course {
        // Create DTO for course update (similar to creation, but may need id)
        struct UpdateCourseDTO: Codable {
            let name: String
            let level: String
            let description: String
            let trainingSystems: [String]
            let modules: [UpdateModuleDTO]
            let duration: Int
            let prerequisites: [String]?
            let diveCenterId: String?
            let instructorId: String?
            let instructorIds: [String]
            
            struct UpdateModuleDTO: Codable {
                let title: String
                let description: String
                let duration: Int
                let moduleType: String
                let order: Int
            }
        }
        
        // Convert Course to DTO - filter out modules with empty descriptions
        let cleanedModules = course.program
            .filter { !$0.description.isEmpty }
            .map { module in
                UpdateCourseDTO.UpdateModuleDTO(
                    title: module.title,
                    description: module.description,
                    duration: module.duration,
                    moduleType: module.moduleType.rawValue,
                    order: module.order
                )
            }
        
        let instructorIds = course.instructorIds
        let dto = UpdateCourseDTO(
            name: course.name,
            level: course.level.rawValue,
            description: course.description,
            trainingSystems: course.trainingSystems,
            modules: cleanedModules,
            duration: course.duration,
            prerequisites: course.prerequisites,
            diveCenterId: course.diveCenterId,
            instructorId: instructorIds.first ?? course.instructorId,
            instructorIds: instructorIds
        )
        
            let endpoint = "/api/courses/\(course.id)"
            // Try PATCH first, as some backends prefer PATCH for updates
        do {
            // Try PATCH first - let the request method handle 401 token refresh automatically
            return try await request(endpoint: endpoint, method: .patch, body: dto)
            } catch let patchError as NetworkError {
            // If PATCH fails with 404, try PUT (but let 401 pass through for token refresh)
                if case .serverError(404) = patchError {
                // Try PUT - let the request method handle 401 token refresh automatically
                return try await request(endpoint: endpoint, method: .put, body: dto)
                } else {
                // For other errors (including 401, 400), rethrow to let caller handle
                // The request method should have already tried token refresh for 401
                    throw patchError
                }
        }
    }
    
    func deleteCourse(courseId: String) async throws {
        let _: EmptyResponse = try await request(endpoint: "/api/courses/\(courseId)", method: .delete)
    }
    
    // MARK: - Dive Center Instructors API
    
    func getDiveCenterInstructors(diveCenterId: String) async throws -> [Instructor] {
        let endpoint = "/api/v1/dive-centers/\(diveCenterId)/instructors"
        return try await request(endpoint: endpoint)
    }

    // MARK: - Partner registration (public, no auth required)

    func createPartnerRegistrationSession(email: String? = nil) async throws -> PartnerRegistrationSessionResponse {
        try await request(
            endpoint: "/api/v1/partner-registrations/session",
            method: .post,
            body: PartnerRegistrationSessionRequest(email: email)
        )
    }

    func verifyPartnerRegistrationSessionOtp(
        sessionToken: String,
        code: String
    ) async throws -> PartnerRegistrationVerifyOtpResponse {
        try await request(
            endpoint: "/api/v1/partner-registrations/session/verify-otp",
            method: .post,
            body: PartnerRegistrationVerifyOtpRequest(sessionToken: sessionToken, code: code)
        )
    }

    func submitPartnerRegistration(body: PartnerRegistrationRequestBody) async throws -> PartnerRegistrationAPIResponse {
        try await request(
            endpoint: "/api/v1/partner-registrations",
            method: .post,
            body: body
        )
    }

    /// Public ownership-proof upload — requires registration session token.
    func uploadPartnerProof(
        fileData: Data,
        filename: String,
        mimeType: String,
        sessionToken: String
    ) async throws -> String {
        guard let url = URL(string: baseURL + "/api/v1/partner-registrations/proof") else {
            throw NetworkError.invalidURL
        }
        let boundary = UUID().uuidString
        let body = Self.buildGenericMultipartBody(
            fileData: fileData,
            filename: filename,
            mimeType: mimeType,
            fieldName: "file",
            boundary: boundary
        )
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        request.setValue(sessionToken, forHTTPHeaderField: "X-Registration-Session")
        request.httpBody = body
        let (data, response) = try await session.data(for: request)
        guard let httpResponse = response as? HTTPURLResponse else {
            throw NetworkError.unknown(NSError(domain: "Invalid response", code: -1))
        }
        guard (200...299).contains(httpResponse.statusCode) else {
            throw NetworkError.serverError(httpResponse.statusCode)
        }
        struct UploadResponse: Codable {
            let url: String
            let path: String?
        }
        let uploadResponse = try JSONDecoder().decode(UploadResponse.self, from: data)
        // Keep API-relative path for verification documents.
        return uploadResponse.path ?? uploadResponse.url
    }

    private static func buildGenericMultipartBody(
        fileData: Data,
        filename: String,
        mimeType: String,
        fieldName: String,
        boundary: String
    ) -> Data {
        var body = Data()
        let lineBreak = "\r\n"
        body.append("--\(boundary)\(lineBreak)".data(using: .utf8)!)
        body.append(
            "Content-Disposition: form-data; name=\"\(fieldName)\"; filename=\"\(filename)\"\(lineBreak)"
                .data(using: .utf8)!
        )
        body.append("Content-Type: \(mimeType)\(lineBreak)\(lineBreak)".data(using: .utf8)!)
        body.append(fileData)
        body.append("\(lineBreak)--\(boundary)--\(lineBreak)".data(using: .utf8)!)
        return body
    }

    func addInstructorToDiveCenter(userId: String, diveCenterId: String) async throws -> Instructor {
        struct AddInstructorBody: Codable {
            let userId: String
        }
        return try await self.request(
            endpoint: "/api/v1/dive-centers/\(diveCenterId)/instructors",
            method: .post,
            body: AddInstructorBody(userId: userId)
        )
    }
    
    func removeInstructorFromDiveCenter(instructorId: String, diveCenterId: String) async throws {
        let _: EmptyResponse = try await request(
            endpoint: "/api/v1/dive-centers/\(diveCenterId)/instructors/\(instructorId)",
            method: .delete
        )
    }

    /// Карточка инструктора: описание (bio) — правит админ центра.
    func patchInstructorProfile(diveCenterId: String, userId: String, bio: String?) async throws -> User {
        /// Явно кодируем `bio: null`, иначе JSONEncoder опускает ключ и Nest не очищает поле.
        struct PatchInstructorBody: Encodable {
            let bio: String?
            enum CodingKeys: String, CodingKey {
                case bio
            }
            func encode(to encoder: Encoder) throws {
                var c = encoder.container(keyedBy: CodingKeys.self)
                if let bio {
                    try c.encode(bio, forKey: .bio)
                } else {
                    try c.encodeNil(forKey: .bio)
                }
            }
        }
        struct PatchOk: Codable {
            let ok: Bool
        }
        do {
            let _: PatchOk = try await request(
                endpoint: "/api/v1/dive-centers/\(diveCenterId)/instructors/\(userId)",
                method: .patch,
                body: PatchInstructorBody(bio: bio)
            )
            let user = try await getUser(userId: userId)
            return user
        } catch {
            throw error
        }
    }
    
    #if DEBUG
    // MARK: - Test Data Initialization API
    
    /// Initializes test data on the backend for local development only.
    func initializeTestData() async throws {
        struct InitializeTestDataResponse: Codable {
            let message: String
            let tripsCreated: Int?
            let instructorsCreated: Int?
            let coursesCreated: Int?
        }
        let _: InitializeTestDataResponse = try await request(
            endpoint: "/api/test/initialize",
            method: .post
        )
    }
    #endif

    // MARK: - Image Processing Service (async jobs, v1)

    struct ImageUploadResponse: Codable {
        let image_id: String
    }

    struct ImageProcessJobCreateResponse: Codable {
        let job_id: String
        let status: String
    }

    struct ImageProcessStatusResponse: Codable {
        let job_id: String
        let status: String
        let progress: Int
        /// Текст ошибки от Nest/Python, если status == "failed"
        let error: String?
    }

    struct ImageProcessParamsPayload: Encodable {
        let depth: Double
        let strength: Double
        let dehaze: Double
        let clarity: Double
        let temperature: Double
        let auto_ai: Bool
        /// `default` (Lee Symmetry classical) or `jmse1820` (Li et al. JMSE 2025).
        let pipeline: String

        init(
            depth: Double,
            strength: Double,
            dehaze: Double,
            clarity: Double,
            temperature: Double,
            auto_ai: Bool,
            pipeline: String = "default"
        ) {
            self.depth = depth
            self.strength = strength
            self.dehaze = dehaze
            self.clarity = clarity
            self.temperature = temperature
            self.auto_ai = auto_ai
            self.pipeline = pipeline
        }
    }

    private struct ImageProcessRequestBody: Encodable {
        let image_id: String
        /// Дублирует `params.pipeline`: Nest читает корневое поле, если вложенный объект теряет ключ.
        let pipeline: String
        let params: ImageProcessParamsPayload
    }

    /// Multipart upload → `image_id` for `createImageProcessJob`.
    func uploadImageForProcessing(jpegData: Data, filename: String = "photo.jpg") async throws -> String {
        try await uploadImageForProcessing(jpegData: jpegData, filename: filename, allowAuthRetry: true)
    }

    private func uploadImageForProcessing(
        jpegData: Data,
        filename: String,
        allowAuthRetry: Bool
    ) async throws -> String {
        let path = "/api/v1/image/upload"
        guard let url = URL(string: baseURL + path) else { throw NetworkError.invalidURL }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        let boundary = UUID().uuidString
        request.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        if let token = getAuthToken() {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        var body = Data()
        body.append("--\(boundary)\r\n".data(using: .utf8)!)
        body.append("Content-Disposition: form-data; name=\"image\"; filename=\"\(filename)\"\r\n".data(using: .utf8)!)
        body.append("Content-Type: image/jpeg\r\n\r\n".data(using: .utf8)!)
        body.append(jpegData)
        body.append("\r\n--\(boundary)--\r\n".data(using: .utf8)!)
        request.httpBody = body
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw NetworkError.noData }
        if http.statusCode == 401, allowAuthRetry,
           getAuthToken() != nil,
           KeychainService.shared.getRefreshToken() != nil {
            let failedAccess = getAuthToken()
            _ = try await resolveAccessTokenAfter401(failedAccessToken: failedAccess)
            return try await uploadImageForProcessing(
                jpegData: jpegData,
                filename: filename,
                allowAuthRetry: false
            )
        }
        guard (200...299).contains(http.statusCode) else { throw NetworkError.serverError(http.statusCode) }
        let decoded = try JSONDecoder().decode(ImageUploadResponse.self, from: data)
        return decoded.image_id
    }

    func createImageProcessJob(imageId: String, params: ImageProcessParamsPayload) async throws -> ImageProcessJobCreateResponse {
        let body = ImageProcessRequestBody(image_id: imageId, pipeline: params.pipeline, params: params)
        let res: ImageProcessJobCreateResponse = try await request(
            endpoint: "/api/v1/image/process",
            method: .post,
            body: body
        )
        return res
    }

    func getImageProcessStatus(jobId: String) async throws -> ImageProcessStatusResponse {
        try await request(
            endpoint: "/api/v1/image/status/\(jobId)",
            method: .get
        )
    }

    /// Raw JPEG/PNG bytes when job is done.
    func downloadImageProcessResult(jobId: String) async throws -> Data {
        try await downloadImageProcessResult(jobId: jobId, allowAuthRetry: true)
    }

    private func downloadImageProcessResult(jobId: String, allowAuthRetry: Bool) async throws -> Data {
        let path = "/api/v1/image/result/\(jobId)"
        guard let url = URL(string: baseURL + path) else { throw NetworkError.invalidURL }
        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        if let token = getAuthToken() {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw NetworkError.noData }
        if http.statusCode == 401, allowAuthRetry,
           getAuthToken() != nil,
           KeychainService.shared.getRefreshToken() != nil {
            let failedAccess = getAuthToken()
            _ = try await resolveAccessTokenAfter401(failedAccessToken: failedAccess)
            return try await downloadImageProcessResult(jobId: jobId, allowAuthRetry: false)
        }
        guard (200...299).contains(http.statusCode) else { throw NetworkError.serverError(http.statusCode) }
        return data
    }

    /// Poll until `done` or `failed`, then returns image data (downloads result).
    func waitForImageProcessJob(jobId: String, pollIntervalMs: UInt64 = 400, maxWaitSeconds: TimeInterval = 120) async throws -> Data {
        let deadline = Date().addingTimeInterval(maxWaitSeconds)
        while Date() < deadline {
            let st = try await getImageProcessStatus(jobId: jobId)
            switch st.status {
            case "done":
                return try await downloadImageProcessResult(jobId: jobId)
            case "failed":
                let msg = (st.error?.isEmpty == false) ? (st.error ?? "") : "Image job failed on server (check Nest logs and ai-service)."
                throw NetworkError.unknown(
                    NSError(domain: "ImageProcessing", code: 500, userInfo: [NSLocalizedDescriptionKey: msg])
                )
            default:
                try await Task.sleep(nanoseconds: pollIntervalMs * 1_000_000)
            }
        }
        throw NetworkError.unknown(
            NSError(
                domain: "ImageProcessing",
                code: -1001,
                userInfo: [NSLocalizedDescriptionKey: "Processing timeout"]
            )
        )
    }
}

// MARK: - Hex JPEG from underwater-vision-module JSON

private extension Data {
    init?(hexEncoded string: String) {
        let hex = string.filter { !$0.isWhitespace }
        guard hex.count.isMultiple(of: 2), !hex.isEmpty else { return nil }
        var data = Data(capacity: hex.count / 2)
        var i = hex.startIndex
        while i < hex.endIndex {
            let j = hex.index(i, offsetBy: 2)
            guard let byte = UInt8(hex[i..<j], radix: 16) else { return nil }
            data.append(byte)
            i = j
        }
        self = data
    }
}

private extension String {
    var nilIfEmpty: String? {
        isEmpty ? nil : self
    }
}
