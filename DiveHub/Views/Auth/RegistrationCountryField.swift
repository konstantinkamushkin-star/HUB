//
//  RegistrationCountryField.swift
//  DiveHub
//
//  Required country on sign-up. The code decides whether the account's personal data
//  is stored on the Russian server.
//

import SwiftUI

struct RegistrationCountryField: View {
    @Binding var countryCode: String
    var disabled = false

    @StateObject private var localizationService = LocalizationService.shared
    @State private var showSheet = false
    @State private var query = ""

    var body: some View {
        Button {
            showSheet = true
        } label: {
            HStack {
                Text(localizationService.localizedString("profileOnboardingCountry", table: "onboarding"))
                    .foregroundStyle(.primary)
                Spacer()
                Text(label)
                    .foregroundStyle(countryCode.isEmpty ? Color.secondary : Color.primary)
                    .lineLimit(1)
            }
            .padding(12)
            .background(RoundedRectangle(cornerRadius: 10).stroke(Color.gray.opacity(0.35)))
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .sheet(isPresented: $showSheet) {
            NavigationStack {
                List(filtered, id: \.code) { row in
                    Button {
                        countryCode = row.code
                        showSheet = false
                    } label: {
                        HStack {
                            Text(row.name)
                            Spacer()
                            Text(row.code).foregroundStyle(.secondary)
                        }
                    }
                }
                .searchable(
                    text: $query,
                    prompt: localizationService.localizedString("profileOnboardingCountry", table: "onboarding")
                )
                .navigationTitle(localizationService.localizedString("profileOnboardingCountry", table: "onboarding"))
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button(localizationService.localizedString("cancel", table: "common")) {
                            showSheet = false
                        }
                    }
                }
            }
        }
    }

    private var label: String {
        guard !countryCode.isEmpty else { return "—" }
        let name = displayLocale.localizedString(forRegionCode: countryCode) ?? countryCode
        return name
    }

    private var displayLocale: Locale {
        Locale(identifier: localizationService.currentLanguage.rawValue)
    }

    private var countries: [(code: String, name: String)] {
        // `isoRegions` also contains groupings (EZ еврозона, EU, UN). Countries only.
        NSLocale.isoCountryCodes
            .map { ($0.uppercased(), displayLocale.localizedString(forRegionCode: $0) ?? $0.uppercased()) }
            .sorted { $0.1.localizedCaseInsensitiveCompare($1.1) == .orderedAscending }
    }

    private var filtered: [(code: String, name: String)] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        if q.isEmpty { return countries }
        let prefix = q.uppercased()
        return countries.filter { row in
            row.name.range(of: q, options: [.caseInsensitive, .diacriticInsensitive], locale: displayLocale) != nil
                || row.code.uppercased().hasPrefix(prefix)
        }
    }
}
