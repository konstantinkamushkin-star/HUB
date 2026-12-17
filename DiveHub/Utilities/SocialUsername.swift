//
//  SocialUsername.swift
//  DiveHub
//

import Foundation

enum SocialUsername {
    /// 3–30 символов: `a-z`, цифры, `_` (как в onboarding).
    static func normalized(from raw: String) -> String? {
        let s = raw
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "@", with: "")
            .lowercased()
        guard (3 ... 30).contains(s.count) else { return nil }
        let allowed = CharacterSet(charactersIn: "abcdefghijklmnopqrstuvwxyz0123456789_")
        guard s.unicodeScalars.allSatisfy({ allowed.contains($0) }) else { return nil }
        return s
    }
}
