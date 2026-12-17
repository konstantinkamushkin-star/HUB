//
//  SafeString.swift
//  DiveHub
//

import Foundation

/// Bounded string copies safe across actors (never uses `Array(value.utf8)` or `NSString` on unknown strings).
nonisolated enum SafeString {
    nonisolated static func bounded(_ value: String, maxUTF16Units: Int = 512) -> String {
        if value.isEmpty { return "" }
        var units: [UInt16] = []
        units.reserveCapacity(min(maxUTF16Units, 64))
        var count = 0
        for unit in value.utf16 {
            if count >= maxUTF16Units { break }
            units.append(unit)
            count += 1
        }
        guard !units.isEmpty else { return "" }
        return String(decoding: units, as: UTF16.self)
    }

    nonisolated static func boundedTrimmed(_ value: String, maxUTF16Units: Int = 512) -> String {
        bounded(value, maxUTF16Units: maxUTF16Units)
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    nonisolated static func optionalBounded(_ value: String?, maxUTF16Units: Int = 512) -> String? {
        guard let value else { return nil }
        let trimmed = boundedTrimmed(value, maxUTF16Units: maxUTF16Units)
        return trimmed.isEmpty ? nil : trimmed
    }
}
