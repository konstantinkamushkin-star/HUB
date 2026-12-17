//
//  TranslationService.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation

/// Explicit outcome so UI never treats a failed translate as success.
enum TranslationOutcome: Equatable {
    case translated(String)
    case sameLanguage(String)
    case failed(original: String, message: String)

    var text: String {
        switch self {
        case .translated(let s), .sameLanguage(let s), .failed(original: let s, message: _):
            return s
        }
    }

    var didTranslate: Bool {
        if case .translated = self { return true }
        return false
    }

    var failureMessage: String? {
        if case .failed(_, let message) = self { return message }
        return nil
    }
}

/// Service for automatic translation of text content.
/// Failures throw or return `.failed` — callers must not imply the text was translated.
class TranslationService {
    static let shared = TranslationService()

    private let cache = NSCache<NSString, NSString>()
    private let maxCacheSize = 1000

    private init() {
        cache.countLimit = maxCacheSize
    }

    /// Translates text from source language to target language.
    /// - Throws: on network/API failure (does **not** return the original as a fake success).
    func translate(
        text: String,
        from sourceLanguage: String,
        to targetLanguage: String
    ) async throws -> String {
        if sourceLanguage == targetLanguage {
            return text
        }

        let cacheKey = "\(sourceLanguage)-\(targetLanguage):\(text)" as NSString
        if let cached = cache.object(forKey: cacheKey) {
            return cached as String
        }

        let translated = try await NetworkService.shared.translateText(
            text: text,
            from: sourceLanguage,
            to: targetLanguage
        )
        cache.setObject(translated as NSString, forKey: cacheKey)
        return translated
    }

    /// Same as `translate`, but never pretends failure is success — use for UI bindings.
    func translateOutcome(
        text: String,
        from sourceLanguage: String,
        to targetLanguage: String
    ) async -> TranslationOutcome {
        if sourceLanguage == targetLanguage {
            return .sameLanguage(text)
        }
        do {
            let translated = try await translate(text: text, from: sourceLanguage, to: targetLanguage)
            return .translated(translated)
        } catch {
            return .failed(original: text, message: NetworkError.userFacingMessage(error))
        }
    }

    /// Translates text to user's current language.
    /// - Throws: when translation is required and the API fails (original is not returned as success).
    func translateToUserLanguage(
        text: String,
        from sourceLanguage: String = "en"
    ) async throws -> String {
        let targetLanguage = LocalizationService.shared.currentLanguage.rawValue
        if sourceLanguage == targetLanguage {
            return text
        }
        return try await translate(
            text: text,
            from: sourceLanguage,
            to: targetLanguage
        )
    }

    /// Outcome variant for callers that prefer not to catch.
    func translateToUserLanguageOutcome(
        text: String,
        from sourceLanguage: String = "en"
    ) async -> TranslationOutcome {
        let targetLanguage = LocalizationService.shared.currentLanguage.rawValue
        return await translateOutcome(text: text, from: sourceLanguage, to: targetLanguage)
    }

    /// Batch translates multiple texts. Throws if the batch call fails and any individual item also fails.
    func translateBatch(
        texts: [String],
        from sourceLanguage: String,
        to targetLanguage: String
    ) async throws -> [String] {
        if sourceLanguage == targetLanguage {
            return texts
        }

        do {
            return try await NetworkService.shared.translateTextBatch(
                texts: texts,
                from: sourceLanguage,
                to: targetLanguage
            )
        } catch {
            var results: [String] = []
            var firstFailure: Error?
            for text in texts {
                do {
                    results.append(try await translate(
                        text: text,
                        from: sourceLanguage,
                        to: targetLanguage
                    ))
                } catch {
                    firstFailure = firstFailure ?? error
                    // Do not append original as a silent "translation".
                    throw error
                }
            }
            if let firstFailure { throw firstFailure }
            return results
        }
    }

    /// Per-item outcomes so UI can mark which rows failed without implying success.
    func translateBatchOutcomes(
        texts: [String],
        from sourceLanguage: String,
        to targetLanguage: String
    ) async -> [TranslationOutcome] {
        if sourceLanguage == targetLanguage {
            return texts.map { .sameLanguage($0) }
        }
        do {
            let batch = try await NetworkService.shared.translateTextBatch(
                texts: texts,
                from: sourceLanguage,
                to: targetLanguage
            )
            return zip(texts, batch).map { original, translated in
                original == translated ? .sameLanguage(original) : .translated(translated)
            }
        } catch {
            var out: [TranslationOutcome] = []
            for text in texts {
                out.append(await translateOutcome(text: text, from: sourceLanguage, to: targetLanguage))
            }
            return out
        }
    }

    func clearCache() {
        cache.removeAllObjects()
    }
}
