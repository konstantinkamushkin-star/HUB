//
//  CertSubmitBundle.swift
//  DiveHub
//

import Foundation

/// Immutable snapshot for background certification create/upload.
nonisolated struct CertSubmitBundle: Sendable {
    let apiBase: String
    let userId: String
    let accessToken: String
    let agency: String
    let level: String
    let issueDate: Date
    let instructorNumber: String?
    let certificateNumber: String?
    let verificationStatus: String
    let cardImageData: Data?

    var createEndpoint: String {
        "\(apiBase)/api/users/\(userId)/certifications"
    }

    init(
        form: CertFormSnapshot,
        userId: String,
        accessToken: String,
        apiBase: String,
        cardImageData: Data?
    ) {
        self.apiBase = SafeString.boundedTrimmed(apiBase, maxUTF16Units: 256)
        self.userId = SafeString.boundedTrimmed(userId, maxUTF16Units: 64)
        self.accessToken = SafeString.boundedTrimmed(accessToken, maxUTF16Units: 4096)
        self.agency = form.agency
        self.level = form.level
        self.issueDate = form.issueDate
        self.instructorNumber = form.instructorNumber
        self.certificateNumber = form.certificateNumber
        self.verificationStatus = form.verificationStatus
        self.cardImageData = cardImageData.map { Data($0) }
    }

    /// Legacy — copies through sanitized form snapshot.
    nonisolated init(
        draft: CreateCertificationDraft,
        userId: String,
        accessToken: String,
        apiBase: String,
        cardImageData: Data?
    ) {
        self.init(
            form: CertFormSnapshot(
                agency: draft.agency,
                level: draft.level,
                issueDate: draft.issueDate,
                instructorNumber: draft.instructorNumber,
                certificateNumber: draft.certificateNumber,
                verificationStatus: draft.verificationStatus
            ),
            userId: userId,
            accessToken: accessToken,
            apiBase: apiBase,
            cardImageData: cardImageData
        )
    }
}
