//
//  ExploreSearchMatching.swift
//  DiveHub
//

import Foundation

/// Shared explore text matching — avoids short queries matching country substrings
/// (e.g. "du" → Honduras) or long description noise ("underwater").
enum ExploreSearchMatching {
    static func matches(
        name: String,
        description: String? = nil,
        city: String? = nil,
        country: String? = nil,
        query: String
    ) -> Bool {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return true }

        let nameLower = name.lowercased()
        let qLower = q.lowercased()

        if nameLower.contains(qLower) {
            return true
        }

        // Short queries: name prefix / word start only.
        if q.count < 3 {
            return nameLower.hasPrefix(qLower)
                || nameLower.contains(" \(qLower)")
                || nameLower.contains("-\(qLower)")
        }

        if let description, description.localizedCaseInsensitiveContains(q) {
            return true
        }
        if let city, city.localizedCaseInsensitiveContains(q) {
            return true
        }
        if let country {
            let c = country.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            if c == qLower || c.hasPrefix(qLower) {
                return true
            }
        }
        return false
    }
}
