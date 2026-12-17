//
//  TripBuddy.swift
//  DiveHub
//

import Foundation

struct TripBuddyMatch: Identifiable, Codable, Equatable {
    var id: String { userId }
    let userId: String
    let displayName: String
    let avatarUrl: String?
    let username: String?
    let destination: String?
    let dateFrom: String?
    let dateTo: String?
    let certificationLevel: String?
    let totalDivesRange: String?
    let languages: [String]
    let interests: [String]
    let about: String?
    let shareRoom: Bool
    let matchPercent: Int?
    let overlappingLanguages: [String]
    let overlappingInterests: [String]

    enum CodingKeys: String, CodingKey {
        case userId, displayName, avatarUrl, username
        case destination, dateFrom, dateTo
        case certificationLevel, totalDivesRange, languages, interests
        case about, shareRoom, matchPercent
        case overlappingLanguages, overlappingInterests
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        userId = try c.decode(String.self, forKey: .userId)
        displayName = try c.decodeIfPresent(String.self, forKey: .displayName) ?? LocalizationService.shared.localizedString("diverFallback", table: "social")
        avatarUrl = try c.decodeIfPresent(String.self, forKey: .avatarUrl)
        username = try c.decodeIfPresent(String.self, forKey: .username)
        destination = try c.decodeIfPresent(String.self, forKey: .destination)
        dateFrom = try c.decodeIfPresent(String.self, forKey: .dateFrom)
        dateTo = try c.decodeIfPresent(String.self, forKey: .dateTo)
        certificationLevel = try c.decodeIfPresent(String.self, forKey: .certificationLevel)
        totalDivesRange = try c.decodeIfPresent(String.self, forKey: .totalDivesRange)
        languages = try c.decodeIfPresent([String].self, forKey: .languages) ?? []
        interests = try c.decodeIfPresent([String].self, forKey: .interests) ?? []
        about = try c.decodeIfPresent(String.self, forKey: .about)
        shareRoom = try c.decodeIfPresent(Bool.self, forKey: .shareRoom) ?? false
        matchPercent = try c.decodeIfPresent(Int.self, forKey: .matchPercent)
        overlappingLanguages = try c.decodeIfPresent([String].self, forKey: .overlappingLanguages) ?? []
        overlappingInterests = try c.decodeIfPresent([String].self, forKey: .overlappingInterests) ?? []
    }
}

struct TripBuddyListResponse: Codable, Equatable {
    let mine: TripBuddyMatch?
    let matches: [TripBuddyMatch]

    init(mine: TripBuddyMatch? = nil, matches: [TripBuddyMatch] = []) {
        self.mine = mine
        self.matches = matches
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        mine = try c.decodeIfPresent(TripBuddyMatch.self, forKey: .mine)
        matches = try c.decodeIfPresent([TripBuddyMatch].self, forKey: .matches) ?? []
    }

    enum CodingKeys: String, CodingKey {
        case mine, matches
    }
}

struct TripBuddyUpsertBody: Encodable {
    let destination: String?
    let dateFrom: String?
    let dateTo: String?
    let certificationLevel: String?
    let totalDivesRange: String?
    let languages: [String]
    let interests: [String]
    let about: String?
    let shareRoom: Bool
}

enum TripBuddyCatalog {
    static let languageCodes = ["en", "ru", "es", "fr", "de", "zh", "ar", "it", "th", "id"]

    static func formatDestination(country: String, region: String) -> String? {
        let countryName = country.trimmingCharacters(in: .whitespacesAndNewlines)
        let regionName = region.trimmingCharacters(in: .whitespacesAndNewlines)
        let value: String
        if !regionName.isEmpty && !countryName.isEmpty {
            value = "\(regionName), \(countryName)"
        } else if !countryName.isEmpty {
            value = countryName
        } else {
            value = regionName
        }
        let trimmed = String(value.prefix(120)).trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed
    }

    static func parseDestination(
        _ raw: String?,
        countries: [String],
        helper: CountryLocalizationHelper
    ) -> (country: String, region: String) {
        let trimmed = raw?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        guard !trimmed.isEmpty else { return ("", "") }
        if let country = helper.resolveCountryFromInput(trimmed, knownCountries: countries) {
            return (country, "")
        }
        let parts = trimmed
            .split(separator: ",")
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        if parts.count >= 2 {
            if let country = helper.resolveCountryFromInput(parts.last!, knownCountries: countries) {
                return (country, parts.dropLast().joined(separator: ", "))
            }
            if let country = helper.resolveCountryFromInput(parts.first!, knownCountries: countries) {
                return (country, parts.dropFirst().joined(separator: ", "))
            }
        }
        return ("", trimmed)
    }

    static func displayDestination(
        _ raw: String?,
        helper: CountryLocalizationHelper
    ) -> String? {
        let trimmed = raw?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        guard !trimmed.isEmpty else { return nil }
        let pool = helper.countryNames.isEmpty
            ? CountryLocalizationHelper.fallbackCountryNames()
            : helper.countryNames
        let parsed = parseDestination(trimmed, countries: pool, helper: helper)
        if parsed.country.isEmpty { return trimmed }
        let countryLabel = helper.getLocalizedCountryName(parsed.country)
        if parsed.region.isEmpty { return countryLabel }
        return "\(parsed.region), \(countryLabel)"
    }

    static func languageLabel(_ code: String) -> String {
        Locale.current.localizedString(forLanguageCode: code) ?? code.uppercased()
    }

    static func parseDay(_ raw: String?) -> Date? {
        guard let raw else { return nil }
        let day = String(raw.prefix(10))
        guard day.count == 10 else { return nil }
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(secondsFromGMT: 0)
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.date(from: day)
    }

    static func formatDay(_ date: Date) -> String {
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(secondsFromGMT: 0)
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.string(from: date)
    }

    static func displayDayRange(from: String?, to: String?) -> String? {
        let start = parseDay(from)
        let end = parseDay(to)
        guard start != nil || end != nil else { return nil }
        let display = DateFormatter()
        display.dateStyle = .medium
        display.timeStyle = .none
        if let start, let end {
            if Calendar.current.isDate(start, inSameDayAs: end) {
                return display.string(from: start)
            }
            return "\(display.string(from: start)) – \(display.string(from: end))"
        }
        if let start { return display.string(from: start) }
        if let end { return display.string(from: end) }
        return nil
    }
}
