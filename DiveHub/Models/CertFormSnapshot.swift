//
//  CertFormSnapshot.swift
//  DiveHub
//

import Foundation

/// Sanitized certification form fields captured on MainActor before save.
nonisolated struct CertFormSnapshot: Sendable {
    let agency: String
    let level: String
    let issueDate: Date
    let instructorNumber: String?
    let certificateNumber: String?
    let verificationStatus: String

    init(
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

extension Certification {
    /// Keeps form/OCR values when the API omits them (e.g. legacy production whitelist).
    nonisolated func mergingFormFields(from form: CertFormSnapshot) -> Certification {
        var merged = self
        if merged.certificateNumber == nil || merged.certificateNumber?.isEmpty == true,
           let number = form.certificateNumber, !number.isEmpty {
            merged.certificateNumber = number
        }
        if merged.instructorNumber == nil || merged.instructorNumber?.isEmpty == true,
           let instructor = form.instructorNumber, !instructor.isEmpty {
            merged.instructorNumber = instructor
        }
        return merged
    }

    var formattedCertificateNumber: String? {
        guard let raw = certificateNumber?.trimmingCharacters(in: .whitespacesAndNewlines),
              !raw.isEmpty else { return nil }
        return raw.hasPrefix("#") ? raw : "#\(raw)"
    }
}
