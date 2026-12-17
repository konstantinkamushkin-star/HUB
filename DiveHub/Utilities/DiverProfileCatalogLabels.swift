//
//  DiverProfileCatalogLabels.swift
//  DiveHub
//

import Foundation

/// Human-readable labels for diver profile catalog codes (and legacy underscore codes).
enum DiverProfileCatalogLabels {
    static func certificationLevelLabel(for code: String) -> String {
        let trimmed = code.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return trimmed }

        let normalized = trimmed
            .uppercased()
            .replacingOccurrences(of: "-", with: "_")
            .replacingOccurrences(of: " ", with: "_")
            .replacingOccurrences(of: "__+", with: "_", options: .regularExpression)

        if let key = certLocalizationKey(normalized),
           let label = localizedOnboarding(key) {
            return label
        }

        switch normalized {
        case "TRY_SCUBA", "DISCOVER_SCUBA", "DISCOVER_SCUBA_DIVING":
            return "Discover Scuba / Try Scuba"
        case "OPEN_WATER", "OPEN_WATER_DIVER", "OW", "OWD":
            return "Open Water Diver"
        case "ADVANCED_OPEN_WATER", "ADVANCED_OPEN_WATER_DIVER", "AOW", "AOWD":
            return "Advanced Open Water Diver"
        case "RESCUE", "RESCUE_DIVER":
            return "Rescue Diver"
        case "DIVEMASTER", "DIVE_MASTER":
            return "Divemaster"
        case "INSTRUCTOR", "ASSISTANT_INSTRUCTOR", "MASTER_INSTRUCTOR":
            return titlecaseUnderscoreCode(normalized)
        case "NITROX", "NITROX_DIVER":
            return "Nitrox Diver"
        case "ADVANCED_NITROX", "ADVANCED_NITROX_DIVER":
            return "Advanced Nitrox"
        case "DECO_PROCEDURES", "DECOMPRESSION_PROCEDURES":
            return "Decompression Procedures"
        case "EXTENDED_RANGE":
            return "Extended Range"
        case "TRIMIX", "TRIMIX_DIVER":
            return "Trimix Diver"
        case "ADVANCED_TRIMIX":
            return "Advanced Trimix"
        case "DEEP_TRIMIX":
            return "Deep Trimix"
        case "DEEP_DIVER":
            return "Deep Diver"
        case "TECHNICAL", "TECHNICAL_DIVER":
            return "Technical Diver"
        case "FREEDIVER", "FREE_DIVER":
            return "Freediver"
        case "OTHER":
            return "Other"
        default:
            // Already a readable phrase from OCR / free text.
            if trimmed.contains(where: { $0.isLowercase }) || !trimmed.contains("_") {
                return trimmed
            }
            return titlecaseUnderscoreCode(normalized)
        }
    }

    static func diveCountRangeLabel(for code: String) -> String {
        let trimmed = code.trimmingCharacters(in: .whitespacesAndNewlines)
        if let label = localizedOnboarding("diverRange_\(trimmed)") {
            return label
        }
        switch trimmed {
        case "0": return "0"
        case "1_10": return "1–10"
        case "11_25": return "11–25"
        case "26_50": return "26–50"
        case "51_100": return "51–100"
        case "100_PLUS": return "100+"
        default: return code
        }
    }

    static func diveInterestLabel(for code: String) -> String {
        let normalized = code.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        if let label = localizedOnboarding("diverInterest_\(normalized)") {
            return label
        }
        switch normalized {
        case "WRECK": return "Wreck"
        case "DRIFT": return "Drift"
        case "NIGHT": return "Night"
        case "CAVE": return "Cave"
        case "PHOTOGRAPHY": return "Photography"
        case "VIDEOGRAPHY": return "Videography"
        case "MACRO": return "Macro"
        case "BIG_ANIMALS": return "Big animals"
        case "TECHNICAL": return "Technical"
        case "FREEDIVING": return "Freediving"
        case "COLD_WATER": return "Cold water"
        case "CORAL_REEFS": return "Coral reefs"
        default: return titlecaseUnderscoreCode(code.uppercased())
        }
    }

    /// Includes legacy stored values not present in the current catalog.
    static func certificationLevelsForPicker(currentSelection: String) -> [String] {
        var levels = DiverProfileCatalog.certificationLevels
        let current = currentSelection.trimmingCharacters(in: .whitespacesAndNewlines)
        if !current.isEmpty, !levels.contains(current) {
            levels.append(current)
        }
        return levels
    }

    private static func localizedOnboarding(_ key: String) -> String? {
        let value = LocalizationService.shared.localizedString(key, table: "onboarding")
        return value == key ? nil : value
    }

    private static func certLocalizationKey(_ normalized: String) -> String? {
        switch normalized {
        case "TRY_SCUBA", "DISCOVER_SCUBA", "DISCOVER_SCUBA_DIVING":
            return "diverCert_TRY_SCUBA"
        case "OPEN_WATER", "OPEN_WATER_DIVER", "OW", "OWD":
            return "diverCert_OPEN_WATER"
        case "ADVANCED_OPEN_WATER", "ADVANCED_OPEN_WATER_DIVER", "AOW", "AOWD":
            return "diverCert_ADVANCED_OPEN_WATER"
        case "RESCUE", "RESCUE_DIVER":
            return "diverCert_RESCUE"
        case "DIVEMASTER", "DIVE_MASTER":
            return "diverCert_DIVEMASTER"
        case "INSTRUCTOR", "ASSISTANT_INSTRUCTOR", "MASTER_INSTRUCTOR":
            return "diverCert_INSTRUCTOR"
        case "NITROX", "NITROX_DIVER":
            return "diverCert_NITROX"
        case "ADVANCED_NITROX", "ADVANCED_NITROX_DIVER":
            return "diverCert_ADVANCED_NITROX"
        case "DECO_PROCEDURES", "DECOMPRESSION_PROCEDURES":
            return "diverCert_DECO_PROCEDURES"
        case "EXTENDED_RANGE":
            return "diverCert_EXTENDED_RANGE"
        case "TRIMIX", "TRIMIX_DIVER":
            return "diverCert_TRIMIX"
        case "ADVANCED_TRIMIX":
            return "diverCert_ADVANCED_TRIMIX"
        case "DEEP_TRIMIX":
            return "diverCert_DEEP_TRIMIX"
        case "TECHNICAL", "TECHNICAL_DIVER":
            return "diverCert_TECHNICAL"
        case "FREEDIVER", "FREE_DIVER":
            return "diverCert_FREEDIVER"
        case "OTHER":
            return "diverCert_OTHER"
        default:
            return nil
        }
    }

    private static func titlecaseUnderscoreCode(_ raw: String) -> String {
        raw.split(separator: "_")
            .filter { !$0.isEmpty }
            .map { part in
                let lower = part.lowercased()
                return lower.prefix(1).uppercased() + lower.dropFirst()
            }
            .joined(separator: " ")
    }
}
