//
//  CertificationSubmitAPI.swift
//  DiveHub
//
//  Background-safe certification create/upload (no NetworkService.shared / MainActor).
//

import Foundation

nonisolated enum CertificationSubmitAPI {
    private static let productionAPIBaseURL = "https://api.dive-hub.ru"
    private static let apiBaseURLUserDefaultsKey = "networkServiceAPIBaseURL"

    /// Release ignores UserDefaults override (same policy as NetworkService.baseURL).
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

    nonisolated static func create(bundle: CertSubmitBundle) async throws -> Certification {
        var cardImageUrl: String?
        if let imageData = bundle.cardImageData {
            cardImageUrl = try await uploadImage(
                imageData: imageData,
                accessToken: bundle.accessToken,
                apiBase: bundle.apiBase
            )
        }

        do {
            let jsonBody = try makeCreateCertificationPayload(
                bundle: bundle,
                cardImageUrl: cardImageUrl,
                includeCertificateNumber: true
            )
            let created = try await postCertification(
                endpoint: bundle.createEndpoint,
                jsonBody: jsonBody,
                accessToken: bundle.accessToken
            )
            return try await finalizeCreatedCertification(created, bundle: bundle)
        } catch let error as NetworkError {
            guard shouldRetryWithoutCertificateNumber(error) else { throw error }
            let fallbackBody = try makeCreateCertificationPayload(
                bundle: bundle,
                cardImageUrl: cardImageUrl,
                includeCertificateNumber: false
            )
            let created = try await postCertification(
                endpoint: bundle.createEndpoint,
                jsonBody: fallbackBody,
                accessToken: bundle.accessToken
            )
            return try await finalizeCreatedCertification(created, bundle: bundle)
        }
    }

    /// Persist certificate number via PATCH when create omitted it; never paint a local-only number.
    nonisolated private static func finalizeCreatedCertification(
        _ created: Certification,
        bundle: CertSubmitBundle
    ) async throws -> Certification {
        let wantedNumber = bundle.certificateNumber?
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let wanted = (wantedNumber?.isEmpty == false) ? wantedNumber : nil
        let serverHasNumber = !(created.certificateNumber?
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .isEmpty ?? true)

        var result = created
        // Gate on *server* response — merging form fields first used to skip PATCH and fake success.
        if let wanted, !serverHasNumber {
            result = try await patchCertificateNumber(
                certificationId: result.id,
                certificateNumber: wanted,
                accessToken: bundle.accessToken,
                apiBase: bundle.apiBase
            )
        }

        // Merge instructor / other form fields; certificate number only if already persisted.
        return result.mergingFormFields(from: CertFormSnapshot(
            agency: bundle.agency,
            level: bundle.level,
            issueDate: bundle.issueDate,
            instructorNumber: bundle.instructorNumber,
            certificateNumber: result.certificateNumber,
            verificationStatus: bundle.verificationStatus
        ))
    }

    nonisolated private static func patchCertificateNumber(
        certificationId: String,
        certificateNumber: String,
        accessToken: String,
        apiBase: String
    ) async throws -> Certification {
        guard let url = URL(string: "\(apiBase)/api/users/certifications/\(certificationId)") else {
            throw NetworkError.invalidURL
        }
        let payload: [String: Any] = ["certificateNumber": certificateNumber]
        let body = try encodeJSONObject(payload)

        var request = URLRequest(url: url)
        request.httpMethod = "PATCH"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization")
        request.httpBody = body

        let (data, response) = try await URLSession.shared.data(for: request)
        guard let http = response as? HTTPURLResponse else {
            throw NetworkError.unknown(NSError(domain: "CertificationSubmitAPI", code: -1))
        }
        guard (200...299).contains(http.statusCode) else {
            if let msg = extractAPIErrorMessage(from: data), !msg.isEmpty {
                throw NetworkError.serverErrorWithDetail(http.statusCode, msg)
            }
            throw NetworkError.serverError(http.statusCode)
        }

        let wire = try NetworkService.apiJSONDecoder().decode(CertificationWireResponse.self, from: data)
        return wire.toCertification()
    }

    nonisolated private static func shouldRetryWithoutCertificateNumber(_ error: NetworkError) -> Bool {
        guard case .serverErrorWithDetail(let code, let message) = error, code == 400 else {
            return false
        }
        let lower = message.lowercased()
        return lower.contains("certificatenumber") && lower.contains("should not exist")
    }

    /// Legacy entry — copies into a stable bundle before network I/O.
    nonisolated static func create(
        userId: String,
        draft: CreateCertificationDraft,
        cardImageData: Data?,
        accessToken: String
    ) async throws -> Certification {
        let bundle = CertSubmitBundle(
            draft: draft,
            userId: userId,
            accessToken: accessToken,
            apiBase: resolvedAPIBaseURL(),
            cardImageData: cardImageData
        )
        return try await create(bundle: bundle)
    }

    nonisolated private static func makeCreateCertificationPayload(
        bundle: CertSubmitBundle,
        cardImageUrl: String?,
        includeCertificateNumber: Bool = true
    ) throws -> Data {
        guard !bundle.agency.isEmpty, !bundle.level.isEmpty else {
            throw NetworkError.unknown(NSError(domain: "CertificationSubmitAPI", code: -4, userInfo: [
                NSLocalizedDescriptionKey: "Organization and level are required",
            ]))
        }

        var payload: [String: Any] = [
            "agency": bundle.agency,
            "level": bundle.level,
            "issueDate": issueDateString(from: bundle.issueDate),
            "verificationStatus": bundle.verificationStatus,
        ]
        if let instructorNumber = bundle.instructorNumber, !instructorNumber.isEmpty {
            payload["instructorNumber"] = instructorNumber
        }
        if includeCertificateNumber,
           let certificateNumber = bundle.certificateNumber,
           !certificateNumber.isEmpty {
            payload["certificateNumber"] = certificateNumber
        }
        if let cardImageUrl = cardImageUrl?.trimmingCharacters(in: .whitespacesAndNewlines), !cardImageUrl.isEmpty {
            payload["cardImageUrl"] = cardImageUrl
        }

        return try encodeJSONObject(payload)
    }

    nonisolated private static func issueDateString(from date: Date) -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(secondsFromGMT: 0)
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.string(from: date)
    }

    nonisolated private static func encodeJSONObject(_ object: [String: Any]) throws -> Data {
        guard JSONSerialization.isValidJSONObject(object) else {
            throw NetworkError.unknown(NSError(domain: "CertificationSubmitAPI", code: -2))
        }
        return try JSONSerialization.data(withJSONObject: object, options: [])
    }

    nonisolated private static func buildMultipartBody(imageData: Data, boundary: String) -> Data {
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

    nonisolated private static func uploadImage(
        imageData: Data,
        accessToken: String,
        apiBase: String
    ) async throws -> String {
        guard let url = URL(string: "\(apiBase)/api/media/upload") else {
            throw NetworkError.invalidURL
        }

        let boundary = UUID().uuidString
        let body = buildMultipartBody(imageData: imageData, boundary: boundary)

        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        request.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization")
        request.httpBody = body

        let (data, response) = try await URLSession.shared.data(for: request)
        guard let http = response as? HTTPURLResponse else {
            throw NetworkError.unknown(NSError(domain: "CertificationSubmitAPI", code: -1))
        }
        guard (200...299).contains(http.statusCode) else {
            if let msg = extractAPIErrorMessage(from: data), !msg.isEmpty {
                throw NetworkError.serverErrorWithDetail(http.statusCode, msg)
            }
            throw NetworkError.serverError(http.statusCode)
        }

        struct UploadResponse: Codable, Sendable { let url: String }
        let uploadResponse = try JSONDecoder().decode(UploadResponse.self, from: data)
        var imageUrl = uploadResponse.url
        if imageUrl.hasPrefix("/"), !imageUrl.hasPrefix("http") {
            imageUrl = apiBase + imageUrl
        }
        return SafeString.bounded(imageUrl, maxUTF16Units: 2048)
    }

    nonisolated private static func postCertification(
        endpoint: String,
        jsonBody: Data,
        accessToken: String
    ) async throws -> Certification {
        guard let url = URL(string: endpoint) else { throw NetworkError.invalidURL }

        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization")
        request.httpBody = jsonBody

        let (data, response) = try await URLSession.shared.data(for: request)
        guard let http = response as? HTTPURLResponse else {
            throw NetworkError.unknown(NSError(domain: "CertificationSubmitAPI", code: -1))
        }
        guard (200...299).contains(http.statusCode) else {
            if let msg = extractAPIErrorMessage(from: data), !msg.isEmpty {
                throw NetworkError.serverErrorWithDetail(http.statusCode, msg)
            }
            throw NetworkError.serverError(http.statusCode)
        }

        let wire = try NetworkService.apiJSONDecoder().decode(CertificationWireResponse.self, from: data)
        return wire.toCertification()
    }

    nonisolated private static func extractAPIErrorMessage(from data: Data) -> String? {
        guard let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            return nil
        }
        if let m = obj["message"] as? String, !m.isEmpty { return m }
        if let arr = obj["message"] as? [String], !arr.isEmpty {
            return arr.joined(separator: "; ")
        }
        if let detail = obj["detail"] as? String, !detail.isEmpty { return detail }
        return nil
    }
}

private nonisolated struct CertificationWireResponse: Codable, Sendable {
    let id: String
    let agency: String
    let level: String
    let cardImageUrl: String?
    let issueDate: Date?
    let verificationStatus: String?
    let instructorNumber: String?
    let certificateNumber: String?

    nonisolated func toCertification() -> Certification {
        let statusRaw = (verificationStatus ?? "PENDING").uppercased()
        let status = Certification.VerificationStatus(rawValue: statusRaw) ?? .pending
        return Certification(
            id: SafeString.bounded(id, maxUTF16Units: 64),
            organization: SafeString.bounded(agency, maxUTF16Units: 128),
            level: SafeString.bounded(level, maxUTF16Units: 256),
            cardImageURL: SafeString.optionalBounded(cardImageUrl, maxUTF16Units: 2048),
            issueDate: issueDate,
            verificationStatus: status,
            instructorNumber: SafeString.optionalBounded(instructorNumber, maxUTF16Units: 512),
            certificateNumber: SafeString.optionalBounded(certificateNumber, maxUTF16Units: 128)
        )
    }
}
