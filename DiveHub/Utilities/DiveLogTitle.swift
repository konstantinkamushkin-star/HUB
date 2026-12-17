//
//  DiveLogTitle.swift
//  DiveHub
//
//  Resolve dive display titles: custom title, else reef/site + date.
//

import Foundation

enum DiveLogTitle {
    static func resolve(
        customTitle: String?,
        reefOrSite: String?,
        date: Date,
        diveNumber: Int = 1,
        locale: Locale = .current
    ) -> String {
        let custom = customTitle?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !custom.isEmpty { return custom }

        let reef = reefOrSite?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let dateText = Self.shortDate(date, locale: locale)
        if !reef.isEmpty {
            return "\(reef) · \(dateText)"
        }

        let fallback = LocalizationService.shared.localizedString("diveFallbackTitle", table: "logbook")
        return String(format: fallback, max(diveNumber, 1))
    }

    static func shortDate(_ date: Date, locale: Locale = .current) -> String {
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.dateStyle = .medium
        formatter.timeStyle = .none
        return formatter.string(from: date)
    }
}
