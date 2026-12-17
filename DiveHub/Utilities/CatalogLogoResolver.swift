//
//  CatalogLogoResolver.swift
//  DiveHub
//

import Foundation

enum CatalogLogoResolver {
    private static let hostCache = NSCache<NSString, NSString>()
    private static let connectTimeout: TimeInterval = 2.5
    private static let htmlMaxBytes = 96_000

    /// Instant, no network — use for first paint.
    static func resolveSync(photos: [String]) -> String? {
        let cleaned = photos
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        let nonSVG = CatalogContactFormatting.galleryPhotos(from: cleaned)
        if let best = pickBest(from: nonSVG), !isGeneratedLetterFaviconURL(best) {
            return preferHttps(best)
        }
        if let svg = cleaned.first(where: {
            CatalogContactFormatting.isLikelySVG($0) && !isGeneratedLetterFaviconURL($0)
        }) {
            return preferHttps(svg)
        }
        return nil
    }

    static func pickBest(from photos: [String]) -> String? {
        guard !photos.isEmpty else { return nil }
        let ranked = photos
            .map { ($0, logoScore($0)) }
            .sorted { $0.1 > $1.1 }
        if let top = ranked.first, top.1 >= 0 {
            return top.0
        }
        return photos.first
    }

    static func logoScore(_ url: String) -> Int {
        let lower = url.lowercased()
        var score = 0
        if lower.contains("encrypted-tbn") || lower.contains("googleusercontent.com") {
            score += 40
        }
        if lower.contains("logo") || lower.contains("icon") || lower.contains("brand")
            || lower.contains("emblem") || lower.contains("group_") || lower.contains("favicon") {
            score += 24
        }
        if lower.hasSuffix(".svg") { score += 30 }
        if lower.hasSuffix(".png") || lower.hasSuffix(".webp") { score += 6 }
        if lower.contains("apple-touch") { score += 20 }
        if isGeneratedLetterFaviconURL(lower) {
            score -= 100
        }
        if lower.contains("product") || lower.contains("kupit") || lower.contains("/resources/") {
            score -= 18
        }
        if lower.contains("/wp-content/uploads/") && !lower.contains("logo") { score -= 14 }
        if lower.contains("img_") || lower.contains("-300x") || lower.contains("gallery/") { score -= 10 }
        if lower.contains("pool") || lower.contains("banner") || lower.contains("hero") { score -= 8 }
        return score
    }

    static func resolve(photos: [String], website: String?) async -> String? {
        if let sync = resolveSync(photos: photos) {
            return sync
        }

        if let host = normalizedWebsiteURL(website)?.host?.lowercased(),
           let cached = hostCache.object(forKey: host as NSString) {
            return cached as String
        }

        guard let fromSite = await fetchFromWebsite(website) else { return nil }
        if let host = normalizedWebsiteURL(website)?.host?.lowercased() {
            hostCache.setObject(fromSite as NSString, forKey: host as NSString)
        }
        return fromSite
    }

    static func isGeneratedLetterFaviconURL(_ url: String) -> Bool {
        let lower = url.lowercased()
        return lower.contains("google.com/s2/favicons")
            || lower.contains("gstatic.com/faviconv2")
            || lower.contains("duckduckgo.com/ip3/")
    }

    private static func preferHttps(_ url: String) -> String {
        // Keep the original scheme — many catalog logos are http-only and fail TLS.
        url
    }

    private static func fetchFromWebsite(_ website: String?) async -> String? {
        guard let base = normalizedWebsiteURL(website), let host = base.host else { return nil }

        let fromHTML = await fetchLogoCandidatesFromHTML(from: base)
        for candidate in fromHTML.prefix(6) {
            if isGeneratedLetterFaviconURL(candidate) { continue }
            let lower = candidate.lowercased()
            if CatalogContactFormatting.isLikelySVG(candidate)
                || extensionLooksLikeImage(lower)
                || lower.contains("logo")
                || lower.contains("icon") {
                return preferHttps(candidate)
            }
        }

        let pathCandidates = [
            "https://\(host)/apple-touch-icon.png",
            "https://\(host)/apple-touch-icon-precomposed.png",
            "https://\(host)/favicon.png",
            "https://\(host)/favicon.ico",
        ]
        for candidate in pathCandidates {
            if await urlLooksLikeImageFast(candidate) {
                return candidate
            }
        }
        return nil
    }

    private static func normalizedWebsiteURL(_ raw: String?) -> URL? {
        guard var s = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !s.isEmpty else {
            return nil
        }
        if !s.lowercased().hasPrefix("http") {
            s = "https://\(s)"
        }
        return URL(string: s)
    }

    private static func fetchLogoCandidatesFromHTML(from pageURL: URL) async -> [String] {
        var request = URLRequest(url: pageURL, cachePolicy: .returnCacheDataElseLoad, timeoutInterval: connectTimeout)
        request.setValue("Mozilla/5.0 DiveHub/1.0", forHTTPHeaderField: "User-Agent")
        guard let (data, response) = try? await URLSession.shared.data(for: request),
              let http = response as? HTTPURLResponse,
              (200...299).contains(http.statusCode) else {
            return []
        }
        let prefix = data.prefix(htmlMaxBytes)
        guard let html = String(data: prefix, encoding: .utf8)
                ?? String(data: prefix, encoding: .isoLatin1) else {
            return []
        }

        var scored: [(String, Int)] = []

        if let imgTagRegex = try? NSRegularExpression(
            pattern: #"<img\b[^>]*>"#,
            options: [.caseInsensitive]
        ) {
            let range = NSRange(html.startIndex..., in: html)
            imgTagRegex.enumerateMatches(in: html, options: [], range: range) { match, _, _ in
                guard let match, let r = Range(match.range, in: html) else { return }
                let tag = String(html[r])
                let tagLower = tag.lowercased()
                guard tagLower.contains("logo") || tagLower.contains("brand") else { return }
                guard let src = firstRegexMatch(in: tag, pattern: #"src=["']([^"']+)["']"#),
                      let absolute = absoluteURL(src, base: pageURL)?.absoluteString else { return }
                scored.append((absolute, logoScore(absolute) + 50))
            }
        }

        if let linkTagRegex = try? NSRegularExpression(
            pattern: #"<link\b[^>]*>"#,
            options: [.caseInsensitive]
        ) {
            let range = NSRange(html.startIndex..., in: html)
            linkTagRegex.enumerateMatches(in: html, options: [], range: range) { match, _, _ in
                guard let match, let r = Range(match.range, in: html) else { return }
                let tag = String(html[r])
                let tagLower = tag.lowercased()
                let isIcon = tagLower.contains("rel=")
                    && (tagLower.contains("icon") || tagLower.contains("apple-touch"))
                guard isIcon else { return }
                guard let href = firstRegexMatch(in: tag, pattern: #"href=["']([^"']+)["']"#),
                      let absolute = absoluteURL(href, base: pageURL)?.absoluteString else { return }
                var score = logoScore(absolute)
                if tagLower.contains("apple-touch") { score += 16 }
                if absolute.lowercased().hasSuffix(".ico") { score += 8 }
                scored.append((absolute, score))
            }
        }

        let metaPatterns = [
            #"property=["']og:image(?::secure_url)?["'][^>]*content=["']([^"']+)["']"#,
            #"content=["']([^"']+)["'][^>]*property=["']og:image(?::secure_url)?["']"#,
        ]
        for pattern in metaPatterns {
            for raw in allRegexMatches(in: html, pattern: pattern) {
                guard let absolute = absoluteURL(raw, base: pageURL)?.absoluteString else { continue }
                scored.append((absolute, logoScore(absolute) + 18))
            }
        }

        var seen = Set<String>()
        return scored
            .sorted { $0.1 > $1.1 }
            .compactMap { item -> String? in
                guard item.1 >= 0, !isGeneratedLetterFaviconURL(item.0) else { return nil }
                if seen.contains(item.0) { return nil }
                seen.insert(item.0)
                return item.0
            }
    }

    private static func firstRegexMatch(in text: String, pattern: String) -> String? {
        allRegexMatches(in: text, pattern: pattern).first
    }

    private static func allRegexMatches(in text: String, pattern: String) -> [String] {
        guard let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]) else {
            return []
        }
        let range = NSRange(text.startIndex..., in: text)
        return regex.matches(in: text, options: [], range: range).compactMap { match in
            guard match.numberOfRanges > 1, let r = Range(match.range(at: 1), in: text) else {
                return nil
            }
            return String(text[r]).trimmingCharacters(in: .whitespacesAndNewlines)
        }
    }

    private static func absoluteURL(_ raw: String, base: URL) -> URL? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.hasPrefix("//") {
            return URL(string: "https:\(trimmed)")
        }
        if trimmed.lowercased().hasPrefix("http") {
            return URL(string: trimmed)
        }
        return URL(string: trimmed, relativeTo: base)?.absoluteURL
    }

    private static func extensionLooksLikeImage(_ lower: String) -> Bool {
        lower.hasSuffix(".ico")
            || lower.hasSuffix(".png")
            || lower.hasSuffix(".jpg")
            || lower.hasSuffix(".jpeg")
            || lower.hasSuffix(".webp")
            || lower.hasSuffix(".svg")
            || lower.hasSuffix(".gif")
    }

    private static func urlLooksLikeImageFast(_ urlString: String) async -> Bool {
        guard let url = URL(string: urlString), !isGeneratedLetterFaviconURL(urlString) else {
            return false
        }
        let lower = urlString.lowercased()
        if extensionLooksLikeImage(lower) { return true }
        var request = URLRequest(url: url, cachePolicy: .returnCacheDataElseLoad, timeoutInterval: connectTimeout)
        request.httpMethod = "HEAD"
        request.setValue("Mozilla/5.0 DiveHub/1.0", forHTTPHeaderField: "User-Agent")
        guard let (_, response) = try? await URLSession.shared.data(for: request),
              let http = response as? HTTPURLResponse,
              (200...299).contains(http.statusCode) else {
            return false
        }
        let type = http.value(forHTTPHeaderField: "Content-Type")?.lowercased() ?? ""
        return type.contains("image") || type.contains("svg")
    }
}
