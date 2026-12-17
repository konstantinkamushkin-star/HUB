//
//  OCRService.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation
import UIKit
import Vision

nonisolated struct CertificateData: Sendable {
    var organization: String?
    var level: String?
    var issueDate: Date?
    var instructorName: String?
    var instructorNumber: String?
    var certificateNumber: String?

    var hasAnyField: Bool { fillScore > 0 }

    var fillScore: Int {
        var score = 0
        if organization != nil { score += 1 }
        if level != nil { score += 1 }
        if issueDate != nil { score += 1 }
        if instructorName != nil { score += 1 }
        if instructorNumber != nil { score += 1 }
        if certificateNumber != nil { score += 1 }
        return score
    }
}

nonisolated final class OCRService {
    nonisolated static let shared = OCRService()
    
    nonisolated private init() {}
    
    nonisolated func extractCertificateData(fromJPEG jpegData: Data, alreadyPrepared: Bool = false) async -> CertificateData {
        guard let image = UIImage(data: jpegData), !jpegData.isEmpty else {
            return CertificateData()
        }
        return await extractCertificateData(from: image, alreadyPrepared: alreadyPrepared)
    }

    /// OCR on auto-cropped card; falls back to full photo when crop misses fields (level, instructor).
    nonisolated func extractAfterCardProcessing(croppedJPEG: Data, originalJPEG: Data) async -> CertificateData {
        let cropped = await extractCertificateData(fromJPEG: croppedJPEG, alreadyPrepared: true)
        guard !originalJPEG.isEmpty, let original = UIImage(data: originalJPEG) else {
            return cropped
        }
        if cropped.fillScore >= 5,
           cropped.level != nil,
           cropped.organization != nil {
            return cropped
        }
        if cropped.fillScore >= 4,
           cropped.level != nil,
           cropped.certificateNumber != nil {
            return cropped
        }

        let normalized = CertificateCardImageProcessor.normalizeOrientation(original)
        let supplemental = await extractBestFromOrientations(base: normalized, maxCandidates: 2)
        return mergeCertificateData(primary: cropped, supplemental: supplemental)
    }

    nonisolated private func mergeCertificateData(
        primary: CertificateData,
        supplemental: CertificateData
    ) -> CertificateData {
        var merged = primary
        if merged.organization == nil { merged.organization = supplemental.organization }
        if merged.level == nil {
            merged.level = supplemental.level
        } else if let supplementalLevel = supplemental.level,
                  levelQualityScore(supplementalLevel) > levelQualityScore(merged.level ?? "") {
            merged.level = supplementalLevel
        }
        if merged.issueDate == nil { merged.issueDate = supplemental.issueDate }
        if merged.instructorName == nil { merged.instructorName = supplemental.instructorName }
        if merged.instructorNumber == nil { merged.instructorNumber = supplemental.instructorNumber }
        if merged.certificateNumber == nil { merged.certificateNumber = supplemental.certificateNumber }
        merged.sanitizeParsedFields()
        return merged
    }

    /// Prefer catalog-clean titles over longer OCR lines that include card boilerplate.
    nonisolated private func levelQualityScore(_ level: String) -> Int {
        let upper = level.uppercased()
        var score = 40
        if upper.contains("FOR THE RATING") || upper.contains("THIS CERTIFIES") || upper.contains("QUALIFIED TO") {
            score -= 50
        }
        let known = [
            "ADVANCED NITROX DIVER", "ADVANCED NITROX", "NITROX DIVER", "DEEP DIVER",
            "OPEN WATER", "ADVANCED OPEN WATER", "RESCUE DIVER", "DIVEMASTER",
            "MASTER DIVER", "TRIMIX DIVER", "EXTENDED RANGE",
        ]
        if known.contains(where: { upper == $0 || upper.hasPrefix($0) }) {
            score += 60
        }
        // Prefer concise titles once boilerplate is gone.
        score += max(0, 40 - level.count)
        return score
    }

    nonisolated func extractCertificateData(from image: UIImage, alreadyPrepared: Bool = false) async -> CertificateData {
        if alreadyPrepared {
            return await extractFromPreparedCard(image)
        }

        let processed = CertificateCardImageProcessor.processCard(from: image)
        guard let prepared = UIImage(data: processed.jpegData) else {
            return CertificateData()
        }
        let data = await extractBestFromOrientations(base: prepared)
        if data.hasAnyField {
            return data
        }

        let normalized = CertificateCardImageProcessor.normalizeOrientation(image)
        return await extractBestFromOrientations(base: normalized)
    }

    nonisolated private func extractFromPreparedCard(_ image: UIImage) async -> CertificateData {
        var best = parseCertificateText(await recognizeTextLines(from: image))
        guard best.fillScore < 5 else {
            return best
        }

        for candidate in CertificateCardImageProcessor.ocrOrientationCandidates(for: image).dropFirst() {
            let parsed = parseCertificateText(await recognizeTextLines(from: candidate))
            if parsed.fillScore > best.fillScore {
                best = parsed
            }
            if best.fillScore >= 5 { break }
        }

        return best
    }

    nonisolated private func extractBestFromOrientations(
        base: UIImage,
        maxCandidates: Int = 2
    ) async -> CertificateData {
        let candidates = CertificateCardImageProcessor.ocrOrientationCandidates(for: base)
            .prefix(max(1, maxCandidates))
        var best = CertificateData()
        var bestScore = 0

        for candidate in candidates {
            let lines = await recognizeTextLines(from: candidate)
            guard !lines.isEmpty else { continue }
            let parsed = parseCertificateText(lines)
            let score = parsed.fillScore
            if score > bestScore {
                best = parsed
                bestScore = score
            }
            if score >= 5 { break }
        }
        return best
    }

    nonisolated private func cgImageForOCR(from image: UIImage) -> CGImage? {
        guard let cg = image.cgImage else { return nil }
        let longEdge = max(CGFloat(cg.width), CGFloat(cg.height))
        let maxEdge: CGFloat = 1600
        guard longEdge > maxEdge else { return cg }
        let scale = maxEdge / longEdge
        let target = CGSize(width: floor(CGFloat(cg.width) * scale), height: floor(CGFloat(cg.height) * scale))
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        let resized = UIGraphicsImageRenderer(size: target, format: format).image { _ in
            image.draw(in: CGRect(origin: .zero, size: target))
        }
        return resized.cgImage
    }

    nonisolated private func recognizeTextLines(from image: UIImage) async -> [String] {
        guard let cgImage = cgImageForOCR(from: image) else { return [] }

        return await withCheckedContinuation { continuation in
            let request = VNRecognizeTextRequest { request, error in
                if error != nil {
                    continuation.resume(returning: [])
                    return
                }

                guard let observations = request.results as? [VNRecognizedTextObservation] else {
                    continuation.resume(returning: [])
                    return
                }

                let lines = observations.compactMap { $0.topCandidates(1).first?.string }
                    .map { SafeString.bounded($0, maxUTF16Units: 512) }
                    .filter { !$0.isEmpty }
                continuation.resume(returning: lines)
            }

            request.recognitionLevel = .accurate
            request.usesLanguageCorrection = true
            request.recognitionLanguages = ["en-US", "ru-RU"]
            if #available(iOS 16.0, *) {
                request.automaticallyDetectsLanguage = true
            }

            let handler = VNImageRequestHandler(cgImage: cgImage, options: [:])
            do {
                try handler.perform([request])
            } catch {
                continuation.resume(returning: [])
            }
        }
    }
    
    nonisolated private func parseCertificateText(_ textLines: [String]) -> CertificateData {
        var data = CertificateData()
        let fullText = textLines.joined(separator: " ").uppercased()
        
        // Extract organization (PADI, SSI, NAUI, etc.)
        // Check for full organization names FIRST (more specific), then abbreviations
        // Order matters - more specific patterns should be checked first
        let organizationPatterns: [(pattern: String, name: String, isFullName: Bool)] = [
            // Full names first (most specific)
            ("AUSTRALIAN DIVER ACCREDITATION SCHEME", "ADAS", true),
            ("SCUBA SCHOOLS INTERNATIONAL", "SSI", true),
            ("PROFESSIONAL ASSOCIATION OF DIVING INSTRUCTORS", "PADI", true),
            ("NATIONAL ASSOCIATION OF UNDERWATER INSTRUCTORS", "NAUI", true),
            ("CONFEDERATION MONDIALE DES ACTIVITES SUBAQUATIQUES", "CMAS", true),
            ("BRITISH SUB AQUA CLUB", "BSAC", true),
            ("SCUBA DIVING INTERNATIONAL", "SDI", true),
            ("TECHNICAL DIVING INTERNATIONAL", "TDI", true),
            ("GLOBAL UNDERWATER EXPLORERS", "GUE", true),
            // Abbreviations (less specific, checked after full names)
            ("ADAS", "ADAS", false),
            ("SSI", "SSI", false),
            ("PADI", "PADI", false),
            ("NAUI", "NAUI", false),
            ("CMAS", "CMAS", false),
            ("BSAC", "BSAC", false),
            ("SDI", "SDI", false),
            ("TDISDI", "TDI", false),
            ("TDI", "TDI", false),
            ("GUE", "GUE", false)
        ]
        
        // First pass: check full names only
        // Use flexible matching that allows words to appear in order with optional words between
        for (pattern, name, isFullName) in organizationPatterns where isFullName {
            // Create regex pattern that allows optional words between pattern words
            let patternWords = pattern.components(separatedBy: " ").filter { !$0.isEmpty }
            if patternWords.count > 0 {
                // Build regex: word1 (optional words) word2 (optional words) word3...
                let regexPattern = patternWords.map { NSRegularExpression.escapedPattern(for: $0) }.joined(separator: "\\s+[^\\s]*\\s*")
                
                if let regex = try? NSRegularExpression(pattern: regexPattern, options: [.caseInsensitive]),
                   regex.firstMatch(in: fullText, options: [], range: NSRange(location: 0, length: fullText.utf16.count)) != nil {
                    data.organization = name
                    break
                }
            }
            
            // Fallback: simple contains check after normalization
            let normalizedPattern = pattern.replacingOccurrences(of: "[^A-Z0-9\\s]", with: " ", options: .regularExpression)
                .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
                .trimmingCharacters(in: .whitespaces)
            let normalizedText = fullText.replacingOccurrences(of: "[^A-Z0-9\\s]", with: " ", options: .regularExpression)
                .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
                .trimmingCharacters(in: .whitespaces)
            
            if normalizedText.contains(normalizedPattern) {
                data.organization = name
                break
            }
        }
        
        // Second pass: check abbreviations only if no full name found
        if data.organization == nil {
            for (pattern, name, isFullName) in organizationPatterns where !isFullName {
                // For abbreviations, check if they appear as whole words (not part of other words)
                // Use word boundaries or check that pattern is surrounded by non-letter characters
                let wordBoundaryPattern = "(?:^|[^A-Z0-9])\(pattern)(?:[^A-Z0-9]|$)"
                if let regex = try? NSRegularExpression(pattern: wordBoundaryPattern, options: []),
                   let match = regex.firstMatch(in: fullText, options: [], range: NSRange(location: 0, length: fullText.utf16.count)) {
                    // Get context around the match to verify it's not part of another word
                    let matchRange = match.range
                    _ = max(0, matchRange.location - 10)
                    _ = min(fullText.utf16.count, matchRange.location + matchRange.length + 10)
                    data.organization = name
                    break
                }
            }
        }
        
        // Уровень: сначала каталог (чистые названия), затем строка-заголовок с карточки.
        let levelPatterns: [(patterns: [String], display: String)] = [
            (["ADVANCED\\s+NITROX\\s+DIVER", "ADVANCED.*NITROX.*DIVER"], "Advanced Nitrox Diver"),
            (["NITROX\\s+DIVER", "NITROX.*DIVER"], "Nitrox Diver"),
            (["ADVANCED\\s+NITROX", "ADVANCED.*NITROX"], "Advanced Nitrox"),
            (["EXTENDED\\s+RANGE", "EXTENDED.*RANGE.*DIVER"], "Extended Range Diver"),
            (["DEEP\\s+DIVER", "DEEP.*DIVER"], "Deep Diver"),
            (["TRIMIX\\s+DIVER", "TRIMIX.*DIVER"], "Trimix Diver"),
            (["DECO\\s+PROCEDURES", "DECO.*DIVER"], "Decompression Procedures Diver"),
            (["ADVANCED.*OPEN.*WATER", "ADVANCED.*OUE.*WATER"], "Advanced Open Water"),
            (["OPEN.*WATER", "OUE.*WATER", "OPEN.*WAT[R|E]", "PRO.*OPEN.*WATER", "PRO.*OUE.*WATER"], "Open Water"),
            (["RESCUE.*DIVER"], "Rescue Diver"),
            (["DIVE.*MASTER", "DIVEMASTER"], "Divemaster"),
            (["MASTER.*INSTRUCTOR"], "Master Instructor"),
            (["ASSISTANT.*INSTRUCTOR"], "Assistant Instructor"),
            (["COURSE.*DIRECTOR"], "Course Director"),
            (["MASTER.*DIVER"], "Master Diver"),
            (["ADVANCED.*DIVER"], "Advanced Diver"),
            (["INSTRUCTOR", "INSTRUCT[R|O]R"], "Instructor")
        ]

        if fullText.contains("ADVANCED"),
           fullText.contains("NITROX") {
            data.level = fullText.contains("DIVER") ? "Advanced Nitrox Diver" : "Advanced Nitrox"
        }

        if data.level == nil {
            for (patterns, display) in levelPatterns {
                for pattern in patterns {
                    if let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]),
                       regex.firstMatch(in: fullText, options: [], range: NSRange(location: 0, length: fullText.utf16.count)) != nil {
                        data.level = display
                        break
                    }
                }
                if data.level != nil {
                    break
                }
            }
        }

        if data.level == nil, let lineLevel = extractCertificationLevelFromLines(textLines) {
            data.level = lineLevel
        }

        if data.level == nil && !fullText.isEmpty {
            let fuzzyLevels: [(keywords: [String], display: String)] = [
                (["ADVANCED", "NITROX", "DIVER"], "Advanced Nitrox Diver"),
                (["NITROX", "DIVER"], "Nitrox Diver"),
                (["OPEN", "WATER"], "Open Water"),
                (["ADVANCED", "OPEN", "WATER"], "Advanced Open Water"),
                (["RESCUE", "DIVER"], "Rescue Diver"),
                (["DIVE", "MASTER"], "Divemaster"),
                (["MASTER", "DIVER"], "Master Diver"),
                (["ADVANCED", "DIVER"], "Advanced Diver"),
                (["INSTRUCTOR"], "Instructor")
            ]
            
            let words = fullText.components(separatedBy: CharacterSet.whitespacesAndNewlines).filter { !$0.isEmpty }
            
            for (keywords, display) in fuzzyLevels {
                // For single keyword levels (like "Instructor"), require exact word match (not fuzzy)
                // This prevents false positives where fuzzy matching finds the keyword in unrelated text
                if keywords.count == 1 {
                    let keyword = keywords[0]
                    // Check if keyword appears as a whole word (not part of another word)
                    let wordBoundaryPattern = "(?:^|[^A-Z0-9])\(keyword)(?:[^A-Z0-9]|$)"
                    if let regex = try? NSRegularExpression(pattern: wordBoundaryPattern, options: []),
                       regex.firstMatch(in: fullText, options: [], range: NSRange(fullText.startIndex..., in: fullText)) != nil {
                        data.level = display
                        break
                    }
                } else {
                    // For multi-keyword levels, require keywords to be close together (within 15 words)
                    var keywordPositions: [Int] = []
                    for keyword in keywords {
                        for (index, word) in words.enumerated() {
                            if word.contains(keyword) || fuzzyMatch(word, pattern: keyword) {
                                keywordPositions.append(index)
                                break
                            }
                        }
                    }
                    
                    // Check if we found all keywords and they are close together
                    if keywordPositions.count == keywords.count {
                        let minPos = keywordPositions.min() ?? 0
                        let maxPos = keywordPositions.max() ?? 0
                        let distance = maxPos - minPos
                        
                        // Require keywords to be within 15 words of each other
                        if distance <= 15 {
                            data.level = display
                            break
                        }
                    }
                }
            }
        }
        
        data.issueDate = extractIssueDate(from: textLines, fullText: fullText)

        if let inst = extractSDIInstructor(from: textLines)
            ?? extractPhysicalCardInstructor(from: textLines) {
            if let name = inst.name, !name.isEmpty {
                data.instructorName = name
            }
            if let number = inst.number, !number.isEmpty {
                data.instructorNumber = number
            }
        }
        if data.instructorName == nil || data.instructorNumber == nil {
            extractLegacyInstructor(from: fullText, into: &data)
        }

        data.certificateNumber = extractCertificateNumber(from: textLines, fullText: fullText)

        data.sanitizeParsedFields()
        return data
    }

    nonisolated private func extractCertificateNumber(from lines: [String], fullText: String) -> String? {
        let patterns = [
            #"CERT(?:IFICATION)?\.?\s*#?\s*:?\s*#?\s*([0-9]{4,12})"#,
            #"CERT(?:IFICATION)?\.?\s*NO\.?\s*[:#]?\s*([A-Z0-9][A-Z0-9\-/]{2,32})"#,
            #"C[-\s]?NUMBER\s*[:#]?\s*([A-Z0-9][A-Z0-9\-/]{2,32})"#,
        ]

        for line in lines {
            let upper = line.uppercased()
            if upper.contains("INST:") || (upper.contains("INST ") && upper.contains("MEMBER")) {
                continue
            }
            for pattern in patterns {
                guard let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]),
                      let match = regex.firstMatch(in: line, range: NSRange(line.startIndex..., in: line)),
                      match.numberOfRanges > 1,
                      let range = Range(match.range(at: 1), in: line) else { continue }
                let value = String(line[range]).trimmingCharacters(in: .whitespacesAndNewlines)
                if value.count >= 3 {
                    return value.replacingOccurrences(of: "#", with: "")
                }
            }
        }

        for pattern in patterns {
            guard let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]),
                  let match = regex.firstMatch(in: fullText, range: NSRange(fullText.startIndex..., in: fullText)),
                  match.numberOfRanges > 1,
                  let range = Range(match.range(at: 1), in: fullText) else { continue }
            let value = String(fullText[range]).trimmingCharacters(in: .whitespacesAndNewlines)
            if value.count >= 3 {
                return value.replacingOccurrences(of: "#", with: "")
            }
        }

        return nil
    }

    /// Строка с названием курса на TDI/SDI (крупный текст между именем и Cert #).
    nonisolated private func extractCertificationLevelFromLines(_ lines: [String]) -> String? {
        let skipSubstrings = [
            "QUALIFIED", "USE OF", "OXYGEN", "MEMBER", "CERT #", "CERT#", "INST:",
            "DATE", "LOCATION", "CERTIFICATION", "WWW.", "HTTP", "TDISDI",
            "FOR THE RATING", "THIS CERTIFIES", "RATING OF", "SCUBA DIVING INTERNATIONAL",
        ]

        var best: (text: String, score: Int)?

        for index in lines.indices {
            var trimmed = lines[index].trimmingCharacters(in: .whitespacesAndNewlines)
            trimmed = stripLevelBoilerplate(trimmed)
            if index + 1 < lines.count {
                let next = stripLevelBoilerplate(lines[index + 1].trimmingCharacters(in: .whitespacesAndNewlines))
                if next.uppercased() == "DIVER" || next.hasSuffix(" Diver") || next.uppercased().hasSuffix(" DIVER") {
                    trimmed = "\(trimmed) \(next)"
                }
            }
            guard trimmed.count >= 4, trimmed.count <= 80 else { continue }
            let upper = trimmed.uppercased()

            if skipSubstrings.contains(where: { upper.contains($0) }) { continue }
            if upper.contains("ADVANCED") && upper.contains("NITROX") {
                let title = upper.contains("DIVER") ? "Advanced Nitrox Diver" : "Advanced Nitrox"
                let score = 90 + trimmed.count
                if let current = best {
                    if score > current.score { best = (title, score) }
                } else {
                    best = (title, score)
                }
                continue
            }

            guard upper.contains("DIVER") || upper.contains("DIVEMASTER")
                || (upper.contains("INSTRUCTOR") && !upper.contains("ASSISTANT")) else { continue }

            var score = trimmed.count
            if upper.contains("NITROX") { score += 40 }
            if upper.contains("ADVANCED") { score += 25 }
            if upper.contains("OPEN") && upper.contains("WATER") { score += 25 }
            if upper.contains("DEEP") { score += 20 }
            if upper.contains("RESCUE") { score += 15 }
            if upper.contains("TRIMIX") || upper.contains("DECO") { score += 20 }
            if upper.range(of: #"\bDIVER\b"#, options: .regularExpression) != nil { score += 10 }

            if let current = best {
                if score > current.score {
                    best = (normalizeLevelTitle(trimmed), score)
                }
            } else {
                best = (normalizeLevelTitle(trimmed), score)
            }
        }

        return best?.text
    }

    nonisolated private func stripLevelBoilerplate(_ raw: String) -> String {
        var text = raw
        let prefixes = [
            #"^FOR\s+THE\s+RATING\s+OF\s*:?\s*"#,
            #"^THE\s+RATING\s+OF\s*:?\s*"#,
            #"^RATING\s+OF\s*:?\s*"#,
            #"^THIS\s+CERTIFIES\s+THAT\s*"#,
            #"^HAS\s+SUCCESSFULLY\s+COMPLETED\s*"#,
        ]
        for pattern in prefixes {
            if let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]) {
                text = regex.stringByReplacingMatches(
                    in: text,
                    options: [],
                    range: NSRange(text.startIndex..., in: text),
                    withTemplate: ""
                )
            }
        }
        return text.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    nonisolated private func normalizeLevelTitle(_ raw: String) -> String {
        let cleaned = stripLevelBoilerplate(raw)
            .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return cleaned.split(separator: " ").map { word in
            let w = String(word)
            if w.count <= 3 && w.uppercased() == w {
                return w.uppercased()
            }
            return w.prefix(1).uppercased() + w.dropFirst().lowercased()
        }.joined(separator: " ")
    }

    private struct InstructorExtract {
        let name: String?
        let number: String?
    }

    /// Physical TDI/SDI card: `Inst: Evgeny Lukoyanov` on one line, `Member: #16243` / `Member #:16401` on another.
    nonisolated private func extractPhysicalCardInstructor(from lines: [String]) -> InstructorExtract? {
        var name: String?
        var number: String?

        // Unicode letters so Cyrillic instructor names on regional SDI/TDI cards match.
        let instPattern = #"INST[R]?\.?\s*:?\s*([\p{L}][\p{L}\s.'\-]{2,50})"#
        // Accept `Member: 16401`, `Member #16401`, `Member #:16401`, `Member# :16401`.
        let memberPattern = #"MEMBER\s*[:#№.\s]*(\d{4,8})"#

        for line in lines {
            let trimmed = line.trimmingCharacters(in: .whitespacesAndNewlines)
            if name == nil,
               let regex = try? NSRegularExpression(pattern: instPattern, options: [.caseInsensitive]),
               let match = regex.firstMatch(in: trimmed, range: NSRange(trimmed.startIndex..., in: trimmed)),
               match.numberOfRanges > 1,
               let range = Range(match.range(at: 1), in: trimmed) {
                var candidate = String(trimmed[range])
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                    .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
                // Stop before trailing Member / # fragments if OCR glued them on one line.
                if let cut = candidate.range(of: #"\s+MEMBER\b"#, options: [.regularExpression, .caseInsensitive]) {
                    candidate = String(candidate[..<cut.lowerBound])
                        .trimmingCharacters(in: .whitespacesAndNewlines)
                }
                if candidate.count >= 3, candidate.split(separator: " ").count >= 2 {
                    name = titleCaseName(candidate)
                }
            }

            if number == nil,
               let regex = try? NSRegularExpression(pattern: memberPattern, options: [.caseInsensitive]),
               let match = regex.firstMatch(in: trimmed, range: NSRange(trimmed.startIndex..., in: trimmed)),
               match.numberOfRanges > 1,
               let range = Range(match.range(at: 1), in: trimmed) {
                number = String(trimmed[range]).trimmingCharacters(in: .whitespacesAndNewlines)
            }
        }

        if name != nil || number != nil {
            return InstructorExtract(name: name, number: number)
        }
        return nil
    }

    /// SDI/TDI/PADI digital: `Inst: Dina Lukoyanova Member #:16401`
    nonisolated private func extractSDIInstructor(from lines: [String]) -> InstructorExtract? {
        let joined = lines.joined(separator: " ")
        let patterns = [
            #"INST[R]?\.?\s*:?\s*([\p{L}][\p{L}\s.'\-]{2,50}?)\s+MEMBER\s*[:#№.\s]*(\d{4,8})"#,
            #"INSTRUCTOR\s*:?\s*([\p{L}][\p{L}\s.'\-]{2,50}?)\s+MEMBER\s*[:#№.\s]*(\d{4,8})"#,
        ]
        for raw in [joined] + lines {
            for pattern in patterns {
                guard let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]),
                      let match = regex.firstMatch(in: raw, range: NSRange(raw.startIndex..., in: raw)),
                      match.numberOfRanges >= 3,
                      let nameRange = Range(match.range(at: 1), in: raw),
                      let numRange = Range(match.range(at: 2), in: raw) else { continue }
                let name = String(raw[nameRange])
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                    .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
                let number = String(raw[numRange]).trimmingCharacters(in: .whitespacesAndNewlines)
                if name.count >= 3, !number.isEmpty {
                    return InstructorExtract(name: titleCaseName(name), number: number)
                }
            }
        }
        return nil
    }

    nonisolated private func extractLegacyInstructor(from fullText: String, into data: inout CertificateData) {
        if data.instructorNumber == nil {
            let instructorPatterns = [
                #"MEMBER\s*[:#№.\s]*(\d{4,8})"#,
                #"INSTR\.?NO[>.:]?\s*([A-Z0-9-]+)"#,
                #"INSTRUCTOR\s+NO[>.:]?\s*([A-Z0-9-]+)"#,
                #"INSTRUCTOR\s+NUMBER[>.:]?\s*([A-Z0-9-]+)"#,
                #"INSTRUCTOR.*?\s+([A-Z]{2,4}-?\d+)"#,
            ]
            for pattern in instructorPatterns {
                if let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]),
                   let match = regex.firstMatch(in: fullText, options: [], range: NSRange(fullText.startIndex..., in: fullText)),
                   match.numberOfRanges > 1,
                   let range = Range(match.range(at: 1), in: fullText) {
                    let instructorNum = String(fullText[range]).trimmingCharacters(in: .whitespaces)
                    if !instructorNum.isEmpty {
                        data.instructorNumber = instructorNum
                        break
                    }
                }
            }
        }

        if data.instructorName == nil {
            let namePatterns = [
                #"INST[R]?\.?\s*:?\s*([\p{L}][\p{L}\s.'\-]{2,50}?)(?:\s+MEMBER\b|$)"#,
                #"INSTRUCTOR\s*:?\s*([\p{L}][\p{L}\s.'\-]{2,50}?)(?:\s+MEMBER\b|$)"#,
            ]
            for pattern in namePatterns {
                guard let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]),
                      let match = regex.firstMatch(in: fullText, range: NSRange(fullText.startIndex..., in: fullText)),
                      match.numberOfRanges > 1,
                      let range = Range(match.range(at: 1), in: fullText) else { continue }
                let candidate = String(fullText[range])
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                    .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
                if candidate.count >= 3, candidate.split(separator: " ").count >= 2 {
                    data.instructorName = titleCaseName(candidate)
                    break
                }
            }
        }
    }

    nonisolated private func titleCaseName(_ raw: String) -> String {
        raw.split(separator: " ").map { part in
            part.prefix(1).uppercased() + part.dropFirst().lowercased()
        }.joined(separator: " ")
    }

    nonisolated private func extractIssueDate(from lines: [String], fullText: String) -> Date? {
        let issueDateKeywords = ["CERT\\.?DATE", "CERT DATE", "ISSUE DATE", "ISSUED", "CERTIFICATION DATE", "COMPLETED", "DATE OF CERTIFICATION"]
        let datePatterns = [
            "\\d{1,2}\\s+[A-Z]{3}\\s+\\d{2,4}",
            "\\d{4}-\\d{1,2}-\\d{1,2}",
            "\\d{1,2}-\\d{1,2}-\\d{2,4}",
            "\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4}",
            "\\d{4}[/-]\\d{1,2}[/-]\\d{1,2}",
            "\\d{1,2}-[A-Z]{3}-\\d{4}",
            "[A-Z]{3}\\s+\\d{1,2},?\\s+\\d{4}"
        ]

        for keyword in issueDateKeywords {
            if let keywordRange = fullText.range(of: keyword, options: .regularExpression) {
                let ctxStart = fullText.index(keywordRange.lowerBound, offsetBy: -25, limitedBy: fullText.startIndex) ?? fullText.startIndex
                let ctxEnd = fullText.index(keywordRange.upperBound, offsetBy: 60, limitedBy: fullText.endIndex) ?? fullText.endIndex
                let context = String(fullText[ctxStart..<ctxEnd]).uppercased()
                if context.contains("BIRTH") || context.contains("D.O.B") { continue }
                let searchText = String(fullText[keywordRange.upperBound...])
                if let date = firstParsedDate(in: searchText, patterns: datePatterns) {
                    return date
                }
            }
        }

        var scored: [(date: Date, score: Int)] = []
        for line in lines {
            let upper = line.uppercased()
            if upper.contains("D.O.B") || upper.contains("BIRTH") || upper.contains("BORN") { continue }
            if upper.contains("EXPIR") || upper.contains("VALID UNTIL") { continue }
            if upper.contains("INST:") || upper.contains("INST ") && upper.contains("MEMBER") { continue }

            var lineScore = 0
            if upper.hasPrefix("DATE") || upper.contains("DATE:") || upper.contains("DATE ") {
                lineScore += 14
            }
            if upper.contains("CERT") || upper.contains("ISSUE") || upper.contains("COMPLETED") || upper.contains("RATING") {
                lineScore += 8
            }
            if upper.range(of: #"\d{4}-\d{1,2}-\d{1,2}"#, options: .regularExpression) != nil {
                lineScore += 12
            }
            if upper.contains("DIVEMASTER") || upper.contains("OPEN WATER") || upper.contains("ADVANCED") {
                lineScore += 4
            }
            if upper.contains("MEMBER") && !upper.contains("INST") {
                lineScore += 2
            }

            for pattern in datePatterns {
                guard let regex = try? NSRegularExpression(pattern: pattern, options: []) else { continue }
                let ns = line as NSString
                let matches = regex.matches(in: line, options: [], range: NSRange(location: 0, length: ns.length))
                for match in matches {
                    guard let range = Range(match.range, in: line) else { continue }
                    let token = String(line[range])
                    guard let date = parseDate(token), isPlausibleCertIssueDate(date) else { continue }
                    scored.append((date: date, score: lineScore + dateFormatBonus(token)))
                }
            }
        }

        if let best = scored.max(by: { $0.score < $1.score }) {
            return best.date
        }

        return nil
    }

    nonisolated private func dateFormatBonus(_ token: String) -> Int {
        let u = token.uppercased()
        if u.range(of: #"[A-Z]{3}"#, options: .regularExpression) != nil { return 6 }
        if u.contains("-") && u.count >= 8 { return 5 }
        return 0
    }

    nonisolated private func isPlausibleCertIssueDate(_ date: Date) -> Bool {
        let year = Calendar.current.component(.year, from: date)
        return (1980...2038).contains(year)
    }

    nonisolated private func firstParsedDate(in text: String, patterns: [String]) -> Date? {
        for pattern in patterns {
            guard let regex = try? NSRegularExpression(pattern: pattern, options: []) else { continue }
            let ns = text as NSString
            if let match = regex.firstMatch(in: text, options: [], range: NSRange(location: 0, length: ns.length)),
               let range = Range(match.range, in: text),
               let date = parseDate(String(text[range])),
               isPlausibleCertIssueDate(date) {
                return date
            }
        }
        return nil
    }
    
    nonisolated private func parseDate(_ dateString: String) -> Date? {
        let normalized = dateString
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .uppercased()
            .replacingOccurrences(of: ",", with: "")

        let formats = [
            "dd MMM yy",
            "d MMM yy",
            "dd MMM yyyy",
            "d MMM yyyy",
            "yyyy-MM-dd",
            "dd-MM-yyyy",
            "dd-MM-yy",
            "dd-MMM-yyyy",
            "dd MMM yyyy",
            "MMM dd yyyy",
            "MMMM dd yyyy",
            "dd MMMM yyyy",
            "dd/MM/yyyy",
            "MM/dd/yyyy",
            "dd-MM-yyyy",
            "MM-dd-yyyy",
            "yyyy/MM/dd"
        ]

        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")

        for format in formats {
            formatter.dateFormat = format
            if let date = formatter.date(from: normalized) {
                return normalizeTwoDigitYearIfNeeded(date, token: normalized, format: format)
            }
        }

        if let iso = parseISODate(normalized) {
            return iso
        }

        return nil
    }

    nonisolated private func parseISODate(_ text: String) -> Date? {
        let pattern = #"^(\d{4})-(\d{1,2})-(\d{1,2})$"#
        guard let regex = try? NSRegularExpression(pattern: pattern),
              let match = regex.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
              match.numberOfRanges == 4,
              let yR = Range(match.range(at: 1), in: text),
              let mR = Range(match.range(at: 2), in: text),
              let dR = Range(match.range(at: 3), in: text),
              let y = Int(text[yR]), let m = Int(text[mR]), let d = Int(text[dR]) else { return nil }
        var c = DateComponents()
        c.year = y
        c.month = m
        c.day = d
        return Calendar.current.date(from: c)
    }

    nonisolated private func normalizeTwoDigitYearIfNeeded(_ date: Date, token: String, format: String) -> Date {
        guard format.contains("yy"), !format.contains("yyyy") else { return date }
        let year = Calendar.current.component(.year, from: date)
        if year >= 1980 { return date }
        guard let fixed = Calendar.current.date(byAdding: .year, value: 2000, to: date) else { return date }
        return fixed
    }
    
    // Fuzzy matching helper for OCR errors
    nonisolated private func fuzzyMatch(_ text: String, pattern: String) -> Bool {
        // Check if pattern characters appear in order in text (allowing for OCR errors)
        var patternIndex = pattern.startIndex
        for char in text {
            if patternIndex < pattern.endIndex && char == pattern[patternIndex] {
                patternIndex = pattern.index(after: patternIndex)
            }
        }
        // If we matched at least 70% of the pattern, consider it a match
        let matchedRatio = Double(pattern.distance(from: pattern.startIndex, to: patternIndex)) / Double(pattern.count)
        return matchedRatio >= 0.7
    }
}

extension CertificateData {
    nonisolated mutating func sanitizeParsedFields() {
        organization = SafeString.optionalBounded(organization, maxUTF16Units: 128)
        level = SafeString.optionalBounded(level, maxUTF16Units: 256)
        instructorName = SafeString.optionalBounded(instructorName, maxUTF16Units: 256)
        instructorNumber = SafeString.optionalBounded(instructorNumber, maxUTF16Units: 64)
        certificateNumber = SafeString.optionalBounded(certificateNumber, maxUTF16Units: 128)
    }
}
