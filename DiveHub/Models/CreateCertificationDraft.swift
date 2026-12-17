//
//  CreateCertificationDraft.swift
//  DiveHub
//

import Foundation

/// Immutable snapshot of certification form fields safe across async upload/network.
nonisolated struct CreateCertificationDraft: Sendable {
    let agency: String
    let level: String
    let issueDate: Date
    let instructorNumber: String?
    let certificateNumber: String?
    let verificationStatus: String

    nonisolated init(
        agency: String,
        level: String,
        issueDate: Date,
        instructorNumber: String?,
        certificateNumber: String?,
        verificationStatus: String = Certification.VerificationStatus.pending.rawValue
    ) {
        self.agency = SafeString.boundedTrimmed(agency, maxUTF16Units: 128)
        self.level = SafeString.boundedTrimmed(level, maxUTF16Units: 256)
        self.issueDate = issueDate
        self.instructorNumber = SafeString.optionalBounded(instructorNumber, maxUTF16Units: 512)
        self.certificateNumber = SafeString.optionalBounded(certificateNumber, maxUTF16Units: 128)
        self.verificationStatus = SafeString.boundedTrimmed(verificationStatus, maxUTF16Units: 32)
    }
}
