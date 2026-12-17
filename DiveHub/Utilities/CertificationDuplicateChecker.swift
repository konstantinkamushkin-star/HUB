//
//  CertificationDuplicateChecker.swift
//  DiveHub
//

import Foundation

enum CertificationDuplicateChecker {
    struct Candidate {
        let organization: String
        let level: String
        let issueDate: Date?
        let certificateNumber: String?

        init(organization: String, level: String, issueDate: Date?, certificateNumber: String?) {
            self.organization = SafeString.boundedTrimmed(organization, maxUTF16Units: 128)
            self.level = SafeString.boundedTrimmed(level, maxUTF16Units: 256)
            self.issueDate = issueDate
            self.certificateNumber = SafeString.optionalBounded(certificateNumber, maxUTF16Units: 128)
        }

        init(certification: Certification) {
            self.organization = certification.organization
            self.level = certification.level
            self.issueDate = certification.issueDate
            self.certificateNumber = certification.certificateNumber
        }
    }

    static func findDuplicate(candidate: Candidate, in existing: [Certification]) -> Certification? {
        let normalizedNumber = normalizeCertificateNumber(candidate.certificateNumber)
        if !normalizedNumber.isEmpty {
            return existing.first {
                normalizeCertificateNumber($0.certificateNumber) == normalizedNumber
            }
        }

        let org = candidate.organization
        let level = candidate.level
        guard !org.isEmpty, !level.isEmpty, let issueDate = candidate.issueDate else {
            return nil
        }

        return existing.first { cert in
            cert.organization.caseInsensitiveCompare(org) == .orderedSame
                && cert.level.caseInsensitiveCompare(level) == .orderedSame
                && sameCalendarDay(cert.issueDate, issueDate)
        }
    }

    static func normalizeCertificateNumber(_ raw: String?) -> String {
        guard let raw else { return "" }
        return SafeString.boundedTrimmed(raw, maxUTF16Units: 128)
            .replacingOccurrences(of: "#", with: "")
            .uppercased()
    }

    private static func sameCalendarDay(_ lhs: Date?, _ rhs: Date) -> Bool {
        guard let lhs else { return false }
        return Calendar.current.isDate(lhs, inSameDayAs: rhs)
    }
}
