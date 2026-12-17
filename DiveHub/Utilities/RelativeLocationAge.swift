//
//  RelativeLocationAge.swift
//  DiveHub
//
//  Coarse “last updated” labels for friend / discover map pins.
//

import Foundation

enum RelativeLocationAge {
    /// Rounded buckets: just now → ~30 min → hours → days → weeks → months.
    static func phrase(since date: Date, now: Date = Date()) -> String {
        let seconds = max(0, now.timeIntervalSince(date))
        let minutes = Int((seconds / 60.0).rounded())

        if minutes < 20 {
            return L.string("locationUpdatedJustNow")
        }
        if minutes < 45 {
            return L.string("locationUpdatedAbout30Min")
        }

        let hours = Int((seconds / 3600.0).rounded())
        if hours < 2 {
            return L.string("locationUpdatedAbout1Hour")
        }
        if hours < 20 {
            return String(format: L.string("locationUpdatedAboutHours"), hours)
        }

        let days = Int((seconds / 86_400.0).rounded())
        if days < 2 {
            return L.string("locationUpdatedAbout1Day")
        }
        if days < 11 {
            return String(format: L.string("locationUpdatedAboutDays"), days)
        }

        let weeks = max(1, Int((Double(days) / 7.0).rounded()))
        if weeks < 5 {
            return String(format: L.string("locationUpdatedAboutWeeks"), weeks)
        }

        let months = max(1, Int((Double(days) / 30.0).rounded()))
        return String(format: L.string("locationUpdatedAboutMonths"), months)
    }

    static func subtitle(distanceKm: Double?, updatedAt: Date?) -> String {
        var parts: [String] = []
        if let km = distanceKm {
            parts.append(String(format: "%.1f km", km))
        }
        if let updatedAt {
            let age = phrase(since: updatedAt)
            let prefix = L.string("updated")
            parts.append("\(prefix) \(age)")
        }
        return parts.joined(separator: " · ")
    }

    private enum L {
        static func string(_ key: String) -> String {
            LocalizationService.shared.localizedString(key, table: "social")
        }
    }
}
