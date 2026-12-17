//
//  FeedHashtagParser.swift
//  DiveHub
//

import Foundation
import SwiftUI

enum FeedHashtagParser {
    /// `#wreck`, `#nightdive` — латиница/цифры/подчёркивание после `#`.
    private static let hashtagPattern = #"#([A-Za-z][A-Za-z0-9_]*)"#

    struct Segment: Identifiable {
        let id = UUID()
        let text: String
        /// Нормализованный тег без `#`, lowercased.
        let hashtag: String?
    }

    static func normalize(_ raw: String) -> String {
        var t = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if t.hasPrefix("#") {
            t = String(t.dropFirst())
        }
        return t.lowercased()
    }

    static func segments(in content: String) -> [Segment] {
        guard let regex = try? NSRegularExpression(pattern: hashtagPattern) else {
            return [Segment(text: content, hashtag: nil)]
        }
        let ns = content as NSString
        let fullRange = NSRange(location: 0, length: ns.length)
        let matches = regex.matches(in: content, range: fullRange)
        guard !matches.isEmpty else {
            return [Segment(text: content, hashtag: nil)]
        }

        var result: [Segment] = []
        var cursor = 0
        for match in matches {
            let range = match.range
            if range.location > cursor {
                let plain = ns.substring(with: NSRange(location: cursor, length: range.location - cursor))
                if !plain.isEmpty {
                    result.append(Segment(text: plain, hashtag: nil))
                }
            }
            let token = ns.substring(with: range)
            let normalized = normalize(token)
            result.append(Segment(text: token, hashtag: normalized))
            cursor = range.location + range.length
        }
        if cursor < ns.length {
            let tail = ns.substring(from: cursor)
            if !tail.isEmpty {
                result.append(Segment(text: tail, hashtag: nil))
            }
        }
        return result
    }

    static func linkURL(for normalizedTag: String) -> URL {
        var c = URLComponents()
        c.scheme = "divehub"
        c.host = "hashtag"
        c.path = "/\(normalizedTag)"
        return c.url ?? URL(string: "divehub://hashtag/\(normalizedTag)")!
    }

    static func attributedString(for content: String) -> AttributedString {
        var output = AttributedString()
        for segment in segments(in: content) {
            var piece = AttributedString(segment.text)
            if let tag = segment.hashtag {
                piece.foregroundColor = .divePrimary
                piece.font = .body.weight(.semibold)
                piece.link = linkURL(for: tag)
            }
            output.append(piece)
        }
        return output
    }
}
