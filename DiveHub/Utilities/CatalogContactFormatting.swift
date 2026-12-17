//
//  CatalogContactFormatting.swift
//  DiveHub
//

import Foundation

nonisolated enum CatalogContactFormatting {
    /// Split and clean messy phone fields from open-source imports.
    static func phones(from raw: String?) -> [String] {
        guard var s = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !s.isEmpty else {
            return []
        }
        // Drop trailing junk like "( 1 )" / "(1)"
        if let re = try? NSRegularExpression(pattern: #"\(\s*\d+\s*\)\s*$"#) {
            s = re.stringByReplacingMatches(
                in: s,
                range: NSRange(s.startIndex..., in: s),
                withTemplate: ""
            ).trimmingCharacters(in: .whitespacesAndNewlines)
        }

        var parts = s
            .components(separatedBy: CharacterSet(charactersIn: ",;|\n/"))
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }

        // "7 499 … 8 800 …" without separators
        if parts.count == 1, let re = try? NSRegularExpression(
            pattern: #"(?:\+?7|8)[\s\-()]*(?:\d[\s\-()]*){9,}"#,
            options: []
        ) {
            let ns = parts[0] as NSString
            let matches = re.matches(in: parts[0], range: NSRange(location: 0, length: ns.length))
            if matches.count > 1 {
                parts = matches.map { ns.substring(with: $0.range).trimmingCharacters(in: .whitespacesAndNewlines) }
            }
        }

        return parts.filter { phone in
            phone.filter { $0.isNumber }.count >= 7
        }
    }

    static func telURL(for phone: String) -> URL? {
        let digits = phone.filter { $0.isNumber || $0 == "+" }
        guard !digits.isEmpty else { return nil }
        return URL(string: "tel:\(digits)")
    }

    static func isLikelySVG(_ url: String) -> Bool {
        let lower = url.lowercased()
        return lower.contains(".svg") || lower.contains("image/svg")
    }

    static func galleryPhotos(from urls: [String]) -> [String] {
        urls.filter { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !isLikelySVG($0) }
    }

    /// Collapse repeated address fragments ("Name, street, Name" → "Name, street").
    static func cleanedAddress(_ raw: String?) -> String {
        guard let raw = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return ""
        }
        var parts = raw
            .components(separatedBy: CharacterSet(charactersIn: ",·|"))
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        var seen = Set<String>()
        parts = parts.filter { part in
            let key = part.lowercased()
            guard !seen.contains(key) else { return false }
            seen.insert(key)
            return true
        }
        return parts.joined(separator: ", ")
    }

    /// Branch row text: avoid `City · City, street` when address already includes the city.
    static func branchDisplayLine(city: String?, address: String?) -> String {
        let cityTrim = city?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let addressTrim = cleanedAddress(address)
        if addressTrim.isEmpty {
            return cityTrim
        }
        if cityTrim.isEmpty {
            return addressTrim
        }
        if addressTrim.range(of: cityTrim, options: [.caseInsensitive, .diacriticInsensitive]) != nil {
            return addressTrim
        }
        return "\(cityTrim) · \(addressTrim)"
    }

    static func phoneDigits(_ raw: String?) -> String {
        (raw ?? "").filter { $0.isNumber }
    }

    static func isSamePhone(_ lhs: String?, _ rhs: String?) -> Bool {
        let a = phoneDigits(lhs)
        let b = phoneDigits(rhs)
        guard a.count >= 7, b.count >= 7 else { return false }
        return a == b || a.hasSuffix(b) || b.hasSuffix(a)
    }

    static let knownTrainingSystems = [
        "PADI", "SSI", "NAUI", "CMAS", "BSAC", "SDI", "TDI",
        "RAID", "GUE", "IANTD", "ANDI", "NDL", "ISO", "WRSTC", "PSA"
    ]

    /// Splits values like `"ISO PADI"`, `"PADI/SSI"`, `"PADI, SSI"` into agency tokens.
    static func trainingSystemTokens(from raw: String?) -> [String] {
        guard let raw = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return []
        }
        let knownMap = Dictionary(uniqueKeysWithValues: knownTrainingSystems.map { ($0.lowercased(), $0) })
        let chunks = raw
            .split(whereSeparator: { ",;/|".contains($0) })
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        var tokens: [String] = []
        for chunk in chunks {
            if let exact = knownMap[chunk.lowercased()] {
                tokens.append(exact)
                continue
            }
            let words = chunk
                .split(whereSeparator: \.isWhitespace)
                .map(String.init)
                .filter { !$0.isEmpty }
            if words.count > 1, words.allSatisfy({ knownMap[$0.lowercased()] != nil }) {
                tokens.append(contentsOf: words.compactMap { knownMap[$0.lowercased()] })
            } else {
                tokens.append(chunk)
            }
        }
        return tokens
    }
}
