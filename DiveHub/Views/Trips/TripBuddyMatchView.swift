//
//  TripBuddyMatchView.swift
//  DiveHub
//

import SwiftUI

struct FindBuddyTabView: View {
    @StateObject private var socialViewModel = SocialViewModel()
    var body: some View {
        BuddyFindView()
            .environmentObject(socialViewModel)
    }
}

struct TripBuddyMatchBlock: View {
    var body: some View {
        TripBuddySectionView()
    }
}

struct TripBuddySectionView: View {
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var authService = AuthenticationService.shared
    @State private var mine: TripBuddyMatch?
    @State private var matches: [TripBuddyMatch] = []
    @State private var loading = false
    @State private var showForm = false
    @State private var errorMessage: String?

    private var isLoggedIn: Bool { authService.currentUser != nil }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(tripsString("buddySection"))
                .font(.headline)
            Text(tripsString("buddySectionSubtitle"))
                .font(.subheadline)
                .foregroundColor(.secondary)

            if !isLoggedIn {
                Text(tripsString("buddyLoginHint"))
                    .font(.caption)
                    .foregroundColor(.secondary)
            } else {
                if mine != nil {
                    Text(tripsString("buddyPublished"))
                        .font(.caption)
                        .foregroundColor(.secondary)
                }

                Button {
                    showForm = true
                } label: {
                    Text(mine == nil ? tripsString("buddyFillForm") : tripsString("buddyEditForm"))
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)

                if loading && matches.isEmpty && mine == nil {
                    ProgressView()
                        .padding(.vertical, 8)
                } else if let errorMessage {
                    Text(errorMessage)
                        .font(.caption)
                        .foregroundColor(.red)
                } else if matches.isEmpty {
                    Text(tripsString("buddyNoMatches"))
                        .font(.caption)
                        .foregroundColor(.secondary)
                } else {
                    Text(tripsString("buddyMatches"))
                        .font(.subheadline)
                        .fontWeight(.semibold)
                    ForEach(matches) { match in
                        NavigationLink(destination: UserProfileView(userId: match.userId)) {
                            TripBuddyMatchRow(match: match)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
        .task {
            await reload()
        }
        .sheet(isPresented: $showForm) {
            NavigationStack {
                TripBuddyFormView(
                    existing: mine,
                    onSaved: { response in
                        apply(response)
                        showForm = false
                    },
                    onRemoved: {
                        mine = nil
                        showForm = false
                        Task { await reload() }
                    }
                )
            }
        }
    }

    private func tripsString(_ key: String) -> String {
        localizationService.localizedString(key, table: "trips")
    }

    private func apply(_ response: TripBuddyListResponse) {
        mine = response.mine
        matches = response.matches
    }

    private func reload() async {
        guard isLoggedIn else { return }
        loading = true
        defer { if !Task.isCancelled { loading = false } }
        do {
            let response = try await NetworkService.shared.getBuddySearch()
            guard !Task.isCancelled else { return }
            apply(response)
            errorMessage = nil
        } catch {
            guard !Task.isCancelled, !NetworkError.isCancellation(error) else { return }
            if Self.isNotFound(error) {
                apply(TripBuddyListResponse())
                errorMessage = nil
                return
            }
            errorMessage = localizationService.localizedString("error", table: "common")
        }
    }

    private static func isNotFound(_ error: Error) -> Bool {
        guard let networkError = error as? NetworkError else { return false }
        switch networkError {
        case .serverError(404), .serverErrorWithDetail(404, _):
            return true
        default:
            return false
        }
    }
}

private struct TripBuddyMatchRow: View {
    let match: TripBuddyMatch
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var countryHelper = CountryLocalizationHelper.shared

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            DiveHubUserAvatarView(avatarURL: match.avatarUrl, size: 48)
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text(match.displayName)
                        .font(.subheadline)
                        .fontWeight(.semibold)
                        .foregroundColor(.primary)
                    Spacer()
                    if let percent = match.matchPercent {
                        Text(
                            String(
                                format: localizationService.localizedString("buddyMatchPercent", table: "trips"),
                                percent
                            )
                        )
                        .font(.caption)
                        .fontWeight(.semibold)
                        .foregroundColor(.divePrimary)
                    }
                }
                if let destination = TripBuddyCatalog.displayDestination(match.destination, helper: countryHelper) {
                    Text(destination)
                        .font(.caption)
                        .foregroundColor(.primary)
                }
                if let when = TripBuddyCatalog.displayDayRange(from: match.dateFrom, to: match.dateTo) {
                    Text(when)
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
                let meta = [certLabel, divesLabel].compactMap { $0 }.joined(separator: " · ")
                if !meta.isEmpty {
                    Text(meta)
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
                if let about = match.about, !about.isEmpty {
                    Text(about)
                        .font(.caption)
                        .foregroundColor(.secondary)
                        .lineLimit(2)
                }
                if match.shareRoom {
                    Text(localizationService.localizedString("buddyShareRoomBadge", table: "trips"))
                        .font(.caption2)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 2)
                        .background(Color.divePrimary.opacity(0.15))
                        .foregroundColor(.divePrimary)
                        .cornerRadius(4)
                }
            }
        }
        .padding(.vertical, 6)
    }

    private var certLabel: String? {
        guard let code = match.certificationLevel, !code.isEmpty else { return nil }
        return DiverProfileCatalogLabels.certificationLevelLabel(for: code)
    }

    private var divesLabel: String? {
        guard let code = match.totalDivesRange, !code.isEmpty else { return nil }
        return DiverProfileCatalogLabels.diveCountRangeLabel(for: code)
    }
}

struct TripBuddyFormView: View {
    let existing: TripBuddyMatch?
    var onSaved: (TripBuddyListResponse) -> Void
    var onRemoved: () -> Void

    @Environment(\.dismiss) private var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var authService = AuthenticationService.shared
    @StateObject private var countryHelper = CountryLocalizationHelper.shared

    @State private var country = ""
    @State private var region = ""
    @State private var countries: [String] = []
    @State private var regions: [String] = []
    @State private var isLoadingCountries = false
    @State private var isLoadingRegions = false
    @State private var regionsLoadError: String?
    @State private var showCountryPicker = false
    @State private var showRegionPicker = false
    @State private var countryQuery = ""
    @State private var regionQuery = ""
    @State private var pendingDestination = ""
    @State private var dateFrom: Date?
    @State private var dateTo: Date?
    @State private var certificationLevel = ""
    @State private var totalDivesRange = ""
    @State private var selectedLanguages: Set<String> = []
    @State private var selectedInterests: Set<String> = []
    @State private var about = ""
    @State private var shareRoom = false
    @State private var saving = false
    @State private var errorMessage: String?

    var body: some View {
        Form {
            Section(localizationService.localizedString("buddyWhere", table: "trips")) {
                Button {
                    countryQuery = ""
                    showCountryPicker = true
                } label: {
                    HStack {
                        Text(localizationService.localizedString("country", table: "trips"))
                        Spacer()
                        if isLoadingCountries {
                            ProgressView()
                        } else {
                            Text(
                                country.isEmpty
                                    ? "—"
                                    : countryHelper.getLocalizedCountryName(country)
                            )
                            .foregroundColor(country.isEmpty ? .secondary : .accentColor)
                            Image(systemName: "chevron.up.chevron.down")
                                .font(.caption2)
                                .foregroundColor(.secondary)
                        }
                    }
                }
                .foregroundColor(.primary)

                Button {
                    regionQuery = ""
                    showRegionPicker = true
                } label: {
                    HStack {
                        Text(localizationService.localizedString("region", table: "trips"))
                        Spacer()
                        if isLoadingRegions {
                            ProgressView()
                        } else {
                            Text(region.isEmpty ? "—" : region)
                                .foregroundColor(region.isEmpty ? .secondary : .accentColor)
                            Image(systemName: "chevron.up.chevron.down")
                                .font(.caption2)
                                .foregroundColor(.secondary)
                        }
                    }
                }
                .foregroundColor(.primary)
                .disabled(country.isEmpty && regions.isEmpty)
                if let regionsLoadError, !regionsLoadError.isEmpty {
                    Text(regionsLoadError)
                        .font(.caption)
                        .foregroundColor(.red)
                }
            }

            Section(localizationService.localizedString("buddyWhen", table: "trips")) {
                optionalDayPicker(
                    title: localizationService.localizedString("buddyDateFrom", table: "trips"),
                    date: $dateFrom
                )
                optionalDayPicker(
                    title: localizationService.localizedString("buddyDateTo", table: "trips"),
                    date: $dateTo
                )
            }

            Section(localizationService.localizedString("buddyInterests", table: "trips")) {
                ForEach(DiverProfileCatalog.diveInterests, id: \.self) { key in
                    Toggle(
                        DiverProfileCatalogLabels.diveInterestLabel(for: key),
                        isOn: binding(key, in: $selectedInterests)
                    )
                }
            }

            Section(localizationService.localizedString("buddyLanguages", table: "trips")) {
                ForEach(TripBuddyCatalog.languageCodes, id: \.self) { code in
                    Toggle(TripBuddyCatalog.languageLabel(code), isOn: binding(code, in: $selectedLanguages))
                }
            }

            Section(localizationService.localizedString("certificationLevel", table: "trips")) {
                Picker(
                    localizationService.localizedString("certificationLevel", table: "trips"),
                    selection: $certificationLevel
                ) {
                    Text("—").tag("")
                    ForEach(
                        DiverProfileCatalogLabels.certificationLevelsForPicker(
                            currentSelection: certificationLevel
                        ),
                        id: \.self
                    ) { code in
                        Text(DiverProfileCatalogLabels.certificationLevelLabel(for: code)).tag(code)
                    }
                }
                Picker(
                    localizationService.localizedString("numberOfDives", table: "trips"),
                    selection: $totalDivesRange
                ) {
                    Text("—").tag("")
                    ForEach(DiverProfileCatalog.diveCountRanges, id: \.self) { code in
                        Text(DiverProfileCatalogLabels.diveCountRangeLabel(for: code)).tag(code)
                    }
                }
            }

            Section(localizationService.localizedString("buddyAbout", table: "trips")) {
                TextField(
                    localizationService.localizedString("buddyAboutPlaceholder", table: "trips"),
                    text: $about,
                    axis: .vertical
                )
                .lineLimit(3...6)
                Toggle(localizationService.localizedString("buddyShareRoom", table: "trips"), isOn: $shareRoom)
            }

            if let errorMessage {
                Section {
                    Text(errorMessage).foregroundColor(.red).font(.caption)
                }
            }

            Section {
                Button {
                    Task { await save() }
                } label: {
                    if saving {
                        ProgressView()
                    } else {
                        Text(localizationService.localizedString("buddySave", table: "trips"))
                    }
                }
                .disabled(saving)

                if existing != nil {
                    Button(role: .destructive) {
                        Task { await remove() }
                    } label: {
                        Text(localizationService.localizedString("buddyRemove", table: "trips"))
                    }
                    .disabled(saving)
                }
            }
        }
        .navigationTitle(localizationService.localizedString("buddyFillForm", table: "trips"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) {
                Button(localizationService.localizedString("cancel", table: "common")) {
                    dismiss()
                }
            }
        }
        .task {
            prefill()
            await loadCountries()
            applyPendingDestination()
        }
        .sheet(isPresented: $showCountryPicker) {
            BuddySearchableListSheet(
                title: localizationService.localizedString("country", table: "trips"),
                searchPrompt: localizationService.localizedString("search", table: "common"),
                query: $countryQuery,
                items: filteredCountries,
                selected: country,
                display: { countryHelper.getLocalizedCountryName($0) },
                emptyLabel: "—",
                onSelect: { name in
                    selectCountry(name)
                    showCountryPicker = false
                },
                onClear: {
                    selectCountry("")
                    showCountryPicker = false
                }
            )
        }
        .sheet(isPresented: $showRegionPicker) {
            BuddySearchableListSheet(
                title: localizationService.localizedString("region", table: "trips"),
                searchPrompt: localizationService.localizedString("search", table: "common"),
                query: $regionQuery,
                items: filteredRegions,
                selected: region,
                display: { $0 },
                emptyLabel: "—",
                onSelect: { name in
                    region = name
                    showRegionPicker = false
                },
                onClear: {
                    region = ""
                    showRegionPicker = false
                }
            )
        }
    }

    @ViewBuilder
    private func optionalDayPicker(title: String, date: Binding<Date?>) -> some View {
        if let current = date.wrappedValue {
            DatePicker(
                title,
                selection: Binding(
                    get: { current },
                    set: { date.wrappedValue = $0 }
                ),
                displayedComponents: .date
            )
            Button(localizationService.localizedString("buddyAnytime", table: "trips")) {
                date.wrappedValue = nil
            }
            .font(.caption)
        } else {
            Button {
                date.wrappedValue = Date()
            } label: {
                HStack {
                    Text(title)
                    Spacer()
                    Text(localizationService.localizedString("buddyAnytime", table: "trips"))
                        .foregroundColor(.secondary)
                }
            }
            .foregroundColor(.primary)
        }
    }

    private func binding(_ value: String, in set: Binding<Set<String>>) -> Binding<Bool> {
        Binding(
            get: { set.wrappedValue.contains(value) },
            set: { on in
                if on { set.wrappedValue.insert(value) } else { set.wrappedValue.remove(value) }
            }
        )
    }

    private func prefill() {
        let user = authService.currentUser
        let profile = user?.diverProfile
        let profileCert = firstNonEmpty(profile?.certificationLevel, user?.certificationLevel)
        let profileDives = profile?.totalDivesRange ?? ""
        let catalogInterests = Set(DiverProfileCatalog.diveInterests)
        let profileInterests = Set((profile?.diveInterests ?? []) + (profile?.preferredDiveTypes ?? []))
            .intersection(catalogInterests)
        let profileAbout = user?.bio?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let profileLanguages = mappedLanguages(from: profile?.languagesSpoken ?? [], userLanguage: user?.language)
        let profileWhere = firstNonEmpty(existing?.destination, profile?.city, user?.countryCode)
        pendingDestination = profileWhere

        if let existing {
            dateFrom = TripBuddyCatalog.parseDay(existing.dateFrom)
            dateTo = TripBuddyCatalog.parseDay(existing.dateTo)
            certificationLevel = firstNonEmpty(existing.certificationLevel, profileCert)
            totalDivesRange = firstNonEmpty(existing.totalDivesRange, profileDives)
            selectedLanguages = existing.languages.isEmpty ? profileLanguages : Set(existing.languages)
            selectedInterests = existing.interests.isEmpty ? profileInterests : Set(existing.interests)
            about = firstNonEmpty(existing.about, profileAbout)
            shareRoom = existing.shareRoom
            return
        }

        dateFrom = nil
        dateTo = nil
        certificationLevel = profileCert
        totalDivesRange = profileDives
        selectedLanguages = profileLanguages
        selectedInterests = profileInterests
        about = profileAbout
        shareRoom = false
    }

    private func firstNonEmpty(_ values: String?...) -> String {
        for value in values {
            let trimmed = value?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            if !trimmed.isEmpty { return trimmed }
        }
        return ""
    }

    private func mappedLanguages(from spoken: [String], userLanguage: String?) -> Set<String> {
        let mapped = spoken.compactMap { raw -> String? in
            let lower = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            if lower.isEmpty { return nil }
            if TripBuddyCatalog.languageCodes.contains(lower) { return lower }
            return TripBuddyCatalog.languageCodes.first {
                TripBuddyCatalog.languageLabel($0).lowercased() == lower
            }
        }
        if !mapped.isEmpty { return Set(mapped) }
        if let lang = userLanguage {
            let code = String(lang.prefix(2)).lowercased()
            if TripBuddyCatalog.languageCodes.contains(code) {
                return [code]
            }
        }
        return []
    }

    private var filteredCountries: [String] {
        let q = countryQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        let sorted = countries.sorted {
            countryHelper.getLocalizedCountryName($0)
                .localizedCaseInsensitiveCompare(countryHelper.getLocalizedCountryName($1)) == .orderedAscending
        }
        if q.isEmpty { return sorted }
        return sorted.filter { countryHelper.matchesLocationQuery(q, storedName: $0) }
    }

    private var filteredRegions: [String] {
        let q = regionQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        var items = regions
        if !region.isEmpty && !items.contains(where: { $0.caseInsensitiveCompare(region) == .orderedSame }) {
            items.insert(region, at: 0)
        }
        let sorted = items.sorted { $0.localizedCaseInsensitiveCompare($1) == .orderedAscending }
        if q.isEmpty { return sorted }
        return sorted.filter { countryHelper.matchesLocationQuery(q, storedName: $0, displayName: $0) }
    }

    private func selectCountry(_ name: String) {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard country != trimmed else { return }
        country = trimmed
        region = ""
        regions = []
        regionsLoadError = nil
        guard !trimmed.isEmpty else { return }
        Task { await loadRegions(for: trimmed) }
    }

    private func applyPendingDestination() {
        let parsed = TripBuddyCatalog.parseDestination(
            pendingDestination,
            countries: countries,
            helper: countryHelper
        )
        if country.isEmpty {
            country = parsed.country
        }
        if region.isEmpty {
            region = parsed.region
        }
        if !country.isEmpty && regions.isEmpty {
            Task { await loadRegions(for: country) }
        }
    }

    private func loadCountries() async {
        isLoadingCountries = true
        defer { isLoadingCountries = false }
        await countryHelper.loadCountries()
        countryHelper.applyFallbackCountriesIfNeeded()
        countries = Array(
            Set(
                countryHelper.countryNames
                    + countryHelper.diveCenterCountryNames
                    + CountryLocalizationHelper.fallbackCountryNames()
            )
        )
        .filter { !$0.isEmpty }
    }

    private func loadRegions(for countryName: String) async {
        isLoadingRegions = true
        regionsLoadError = nil
        defer { isLoadingRegions = false }
        // Do not swallow catalog failures with try? (empty list looks like “no regions”).
        do {
            let apiNames = try await NetworkService.shared.getRegionsFromDiveSites(country: countryName)
            if !apiNames.isEmpty {
                regions = apiNames
                return
            }
        } catch {
            regionsLoadError = NetworkError.userFacingMessage(error)
        }
        do {
            let apiNames = try await NetworkService.shared.getRegions(country: countryName)
            regions = apiNames
            regionsLoadError = nil
        } catch {
            regions = []
            if regionsLoadError == nil {
                regionsLoadError = NetworkError.userFacingMessage(error)
            }
        }
    }

    private func save() async {
        saving = true
        defer { saving = false }
        let body = TripBuddyUpsertBody(
            destination: TripBuddyCatalog.formatDestination(country: country, region: region),
            dateFrom: dateFrom.map(TripBuddyCatalog.formatDay),
            dateTo: dateTo.map(TripBuddyCatalog.formatDay),
            certificationLevel: certificationLevel.isEmpty ? nil : certificationLevel,
            totalDivesRange: totalDivesRange.isEmpty ? nil : totalDivesRange,
            languages: Array(selectedLanguages).sorted(),
            interests: Array(selectedInterests).sorted(),
            about: about.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                ? nil
                : String(about.prefix(280)),
            shareRoom: shareRoom
        )
        do {
            let response = try await NetworkService.shared.upsertBuddySearch(body: body)
            guard !Task.isCancelled else { return }
            onSaved(response)
        } catch {
            guard !Task.isCancelled, !NetworkError.isCancellation(error) else { return }
            errorMessage = localizationService.localizedString("error", table: "common")
        }
    }

    private func remove() async {
        saving = true
        defer { saving = false }
        do {
            try await NetworkService.shared.deleteBuddySearch()
            guard !Task.isCancelled else { return }
            onRemoved()
        } catch {
            guard !Task.isCancelled, !NetworkError.isCancellation(error) else { return }
            errorMessage = localizationService.localizedString("error", table: "common")
        }
    }
}

struct BuddySearchableListSheet: View {
    let title: String
    let searchPrompt: String
    @Binding var query: String
    let items: [String]
    let selected: String
    let display: (String) -> String
    let emptyLabel: String
    let onSelect: (String) -> Void
    let onClear: () -> Void

    @Environment(\.dismiss) private var dismiss
    @StateObject private var localizationService = LocalizationService.shared

    var body: some View {
        NavigationStack {
            List {
                Section {
                    TextField(searchPrompt, text: $query)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                }
                Section {
                    Button {
                        onClear()
                    } label: {
                        HStack {
                            Text(emptyLabel)
                                .foregroundColor(.secondary)
                            Spacer()
                            if selected.isEmpty {
                                Image(systemName: "checkmark")
                                    .foregroundColor(.accentColor)
                            }
                        }
                    }
                    ForEach(items, id: \.self) { item in
                        Button {
                            onSelect(item)
                        } label: {
                            HStack {
                                Text(display(item))
                                    .foregroundColor(.primary)
                                Spacer()
                                if selected.caseInsensitiveCompare(item) == .orderedSame {
                                    Image(systemName: "checkmark")
                                        .foregroundColor(.accentColor)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(localizationService.localizedString("cancel", table: "common")) {
                        dismiss()
                    }
                }
            }
        }
    }
}
