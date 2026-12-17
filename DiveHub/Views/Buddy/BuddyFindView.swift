//
//  BuddyFindView.swift
//  DiveHub
//
//  BUDDIES — list other questionnaires + filters; own form is a separate sheet.
//

import SwiftUI

struct BuddyListingFilters: Equatable {
    var country = ""
    var region = ""
    var filterByDates = false
    var dateFrom = Date()
    var dateTo = Calendar.current.date(byAdding: .day, value: 7, to: Date()) ?? Date()
    var certificationLevel = ""
    var languages: Set<String> = []
    var interests: Set<String> = []

    var composedPlace: String {
        TripBuddyCatalog.formatDestination(country: country, region: region) ?? ""
    }

    var isActive: Bool {
        !composedPlace.isEmpty
            || filterByDates
            || !certificationLevel.isEmpty
            || !languages.isEmpty
            || !interests.isEmpty
    }

    var activeCount: Int {
        var n = 0
        if !composedPlace.isEmpty { n += 1 }
        if filterByDates { n += 1 }
        if !certificationLevel.isEmpty { n += 1 }
        if !languages.isEmpty { n += 1 }
        if !interests.isEmpty { n += 1 }
        return n
    }
}

struct BuddyFindView: View {
    var showsOwnNavigation: Bool = true

    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var authService = AuthenticationService.shared
    @StateObject private var countryHelper = CountryLocalizationHelper.shared

    @State private var listings: [BuddySearchMatch] = []
    @State private var mine: BuddySearchIntent?
    @State private var isLoading = false
    @State private var errorText: String?
    @State private var listQuery = ""
    @State private var chatConversation: ChatConversation?

    @State private var showForm = false
    @State private var showFilters = false
    @State private var filters = BuddyListingFilters()

    private var isLoggedIn: Bool { authService.currentUser != nil }

    private var visibleListings: [BuddySearchMatch] {
        let q = listQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        if q.isEmpty { return listings }
        return listings.filter { match in
            let name = match.user?.displayName ?? ""
            let place = match.search.place
            return name.localizedCaseInsensitiveContains(q)
                || place.localizedCaseInsensitiveContains(q)
                || countryHelper.getLocalizedCountryName(place).localizedCaseInsensitiveContains(q)
        }
    }

    var body: some View {
        Group {
            if showsOwnNavigation {
                NavigationStack {
                    listingList
                        .navigationTitle(localizationService.localizedString("buddiesTitle", table: "social"))
                        .navigationBarTitleDisplayMode(.large)
                        .diveHubNavigationChrome()
                }
            } else {
                listingList
            }
        }
        .refreshable { await loadListings() }
        .task { await loadListings() }
        .sheet(isPresented: $showForm) {
            NavigationStack {
                BuddyQuestionnaireSheet(
                    existing: mine,
                    onSaved: { response in
                        mine = response.search
                        showForm = false
                        Task { await loadListings() }
                    },
                    onClosed: {
                        mine = nil
                        showForm = false
                        Task { await loadListings() }
                    }
                )
            }
        }
        .sheet(isPresented: $showFilters) {
            NavigationStack {
                BuddyListingFilterSheet(filters: $filters) {
                    showFilters = false
                    Task { await loadListings() }
                }
            }
        }
        .sheet(item: $chatConversation) { conversation in
            NavigationStack {
                ChatDetailView(conversation: conversation)
            }
        }
        .id(localizationService.currentLanguage)
    }

    private var listingList: some View {
        List {
            Section {
                if !isLoggedIn {
                    Text(tripsString("buddyLoginHint"))
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                } else {
                    Button {
                        showForm = true
                    } label: {
                        HStack {
                            Image(systemName: "doc.text.fill")
                            VStack(alignment: .leading, spacing: 2) {
                                Text(mine == nil ? tripsString("buddyFillForm") : tripsString("buddyEditForm"))
                                    .fontWeight(.semibold)
                                if mine != nil {
                                    Text(tripsString("buddyPublished"))
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                        .fixedSize(horizontal: false, vertical: true)
                                }
                            }
                            Spacer()
                            Image(systemName: "chevron.right")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(.tertiary)
                        }
                    }

                    Button {
                        showFilters = true
                    } label: {
                        HStack {
                            Image(systemName: "line.3.horizontal.decrease.circle")
                            Text(tripsString("filters"))
                            Spacer()
                            if filters.isActive {
                                Text("\(filters.activeCount)")
                                    .font(.caption.weight(.semibold))
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 2)
                                    .background(Color.accentColor.opacity(0.15), in: Capsule())
                                    .foregroundStyle(Color.accentColor)
                            }
                            Image(systemName: "chevron.right")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(.tertiary)
                        }
                    }
                }
            }

            Section {
                if isLoading && listings.isEmpty {
                    ProgressView()
                        .frame(maxWidth: .infinity)
                } else if let errorText {
                    Text(errorText)
                        .foregroundStyle(.red)
                        .font(.footnote)
                } else if listings.isEmpty {
                    Text(emptyListText)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                } else if visibleListings.isEmpty {
                    Text(tripsString("buddyNoFilterMatches"))
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                } else {
                    ForEach(visibleListings) { match in
                        BuddyMatchCard(match: match) {
                            Task { await openChat(with: match) }
                        }
                    }
                }
            } header: {
                Text(tripsString("buddyMatches"))
            }

            SocialDiscoverListSections()
        }
        .listStyle(.insetGrouped)
        .searchable(
            text: $listQuery,
            prompt: localizationService.localizedString("search", table: "common")
        )
    }

    private var emptyListText: String {
        if filters.isActive {
            return tripsString("buddyNoFilterMatches")
        }
        return tripsString("buddyNoMatches")
    }

    private func tripsString(_ key: String) -> String {
        localizationService.localizedString(key, table: "trips")
    }

    private func loadListings() async {
        guard isLoggedIn else { return }
        isLoading = true
        errorText = nil
        defer { isLoading = false }
        do {
            let response = try await NetworkService.shared.listBuddySearchListings(
                place: filters.composedPlace.count >= 2 ? filters.composedPlace : nil,
                dateFrom: filters.filterByDates
                    ? BuddyFindHelpers.iso.string(from: min(filters.dateFrom, filters.dateTo))
                    : nil,
                dateTo: filters.filterByDates
                    ? BuddyFindHelpers.iso.string(from: max(filters.dateFrom, filters.dateTo))
                    : nil,
                certificationLevel: filters.certificationLevel.isEmpty ? nil : filters.certificationLevel,
                languages: Array(filters.languages).sorted(),
                interests: Array(filters.interests).sorted()
            )
            mine = response.mine
            listings = response.matches
        } catch {
            if let net = error as? NetworkError {
                switch net {
                case .serverError(404), .serverErrorWithDetail(404, _):
                    await loadListingsFallback()
                    return
                default:
                    break
                }
            }
            errorText = BuddyFindHelpers.friendlyError(error)
        }
    }

    private func loadListingsFallback() async {
        do {
            mine = try await NetworkService.shared.getMyBuddySearch()
            let listed = try await NetworkService.shared.listBuddySearchMatches()
            listings = listed.matches
        } catch {
            if BuddyFindHelpers.isNotFound(error) {
                listings = []
                return
            }
            errorText = BuddyFindHelpers.friendlyError(error)
        }
    }

    private func openChat(with match: BuddySearchMatch) async {
        let peerId = match.user?.id ?? match.search.userId
        do {
            chatConversation = try await NetworkService.shared.openChatConversation(
                peerType: "user",
                peerId: peerId
            )
        } catch {
            errorText = BuddyFindHelpers.friendlyError(error)
        }
    }
}

struct BuddyQuestionnaireSheet: View {
    let existing: BuddySearchIntent?
    var onSaved: (BuddySearchUpsertResponse) -> Void
    var onClosed: () -> Void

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
    @State private var pendingPlace = ""

    @State private var dateFrom = Date()
    @State private var dateTo = Calendar.current.date(byAdding: .day, value: 7, to: Date()) ?? Date()
    @State private var certificationLevel = ""
    @State private var totalDivesRange = ""
    @State private var selectedLanguages: Set<String> = []
    @State private var selectedInterests: Set<String> = []

    @State private var isSaving = false
    @State private var errorText: String?

    private var composedPlace: String {
        TripBuddyCatalog.formatDestination(country: country, region: region) ?? ""
    }

    private var canSave: Bool {
        composedPlace.count >= 2 && !isSaving && authService.currentUser != nil
    }

    var body: some View {
        List {
            Section {
                Text(tripsString("buddySectionSubtitle"))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }

            Section(tripsString("buddyWhere")) {
                countryRow
                regionRow
            }

            Section(tripsString("buddyWhen")) {
                DatePicker(tripsString("buddyDateFrom"), selection: $dateFrom, displayedComponents: .date)
                DatePicker(tripsString("buddyDateTo"), selection: $dateTo, displayedComponents: .date)
            }

            Section(tripsString("buddyInterests")) {
                ForEach(DiverProfileCatalog.diveInterests, id: \.self) { key in
                    Toggle(
                        DiverProfileCatalogLabels.diveInterestLabel(for: key),
                        isOn: BuddyFindHelpers.binding(key, in: $selectedInterests)
                    )
                }
            }

            Section(tripsString("buddyLanguages")) {
                ForEach(TripBuddyCatalog.languageCodes, id: \.self) { code in
                    Toggle(
                        TripBuddyCatalog.languageLabel(code),
                        isOn: BuddyFindHelpers.binding(code, in: $selectedLanguages)
                    )
                }
            }

            Section(tripsString("certificationLevel")) {
                Picker(tripsString("certificationLevel"), selection: $certificationLevel) {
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
                Picker(tripsString("numberOfDives"), selection: $totalDivesRange) {
                    Text("—").tag("")
                    ForEach(DiverProfileCatalog.diveCountRanges, id: \.self) { code in
                        Text(DiverProfileCatalogLabels.diveCountRangeLabel(for: code)).tag(code)
                    }
                }
            }

            if let errorText {
                Section {
                    Text(errorText)
                        .foregroundStyle(.red)
                        .font(.footnote)
                }
            }

            Section {
                Button {
                    Task { await save() }
                } label: {
                    if isSaving {
                        ProgressView().frame(maxWidth: .infinity)
                    } else {
                        Text(tripsString("buddySave"))
                            .fontWeight(.semibold)
                            .frame(maxWidth: .infinity)
                    }
                }
                .disabled(!canSave)

                if existing != nil {
                    Button(role: .destructive) {
                        Task { await closeSearch() }
                    } label: {
                        Text(tripsString("buddyRemove"))
                            .frame(maxWidth: .infinity)
                    }
                    .disabled(isSaving)
                }
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle(tripsString("buddyFillForm"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) {
                Button(localizationService.localizedString("cancel", table: "common")) {
                    dismiss()
                }
            }
        }
        .task {
            prefillFromProfile()
            applyExisting()
            await loadCountries()
            applyPendingPlace()
        }
        .sheet(isPresented: $showCountryPicker) {
            BuddySearchableListSheet(
                title: tripsString("country"),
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
                title: tripsString("region"),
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

    private var countryRow: some View {
        Button {
            countryQuery = ""
            showCountryPicker = true
        } label: {
            HStack {
                Text(tripsString("country")).foregroundColor(.primary)
                Spacer()
                if isLoadingCountries {
                    ProgressView()
                } else {
                    Text(country.isEmpty ? "—" : countryHelper.getLocalizedCountryName(country))
                        .foregroundColor(country.isEmpty ? .secondary : .accentColor)
                    Image(systemName: "chevron.up.chevron.down")
                        .font(.caption2)
                        .foregroundColor(.secondary)
                }
            }
        }
    }

    private var regionRow: some View {
        VStack(alignment: .leading, spacing: 4) {
            Button {
                regionQuery = ""
                showRegionPicker = true
            } label: {
                HStack {
                    Text(tripsString("region")).foregroundColor(.primary)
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
            .disabled(country.isEmpty && regions.isEmpty)
            if let regionsLoadError, !regionsLoadError.isEmpty {
                Text(regionsLoadError)
                    .font(.caption)
                    .foregroundColor(.red)
            }
        }
    }

    private func tripsString(_ key: String) -> String {
        localizationService.localizedString(key, table: "trips")
    }

    private var filteredCountries: [String] {
        BuddyFindHelpers.filteredCountries(countries, query: countryQuery, helper: countryHelper)
    }

    private var filteredRegions: [String] {
        BuddyFindHelpers.filteredRegions(regions, query: regionQuery, selected: region, helper: countryHelper)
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

    private func applyPendingPlace() {
        let parsed = TripBuddyCatalog.parseDestination(
            pendingPlace,
            countries: countries,
            helper: countryHelper
        )
        if country.isEmpty { country = parsed.country }
        if region.isEmpty { region = parsed.region }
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

    private func applyExisting() {
        guard let mine = existing else { return }
        pendingPlace = mine.place
        if let from = BuddyFindHelpers.iso.date(from: String(mine.dateFrom.prefix(10))) { dateFrom = from }
        if let to = BuddyFindHelpers.iso.date(from: String(mine.dateTo.prefix(10))) { dateTo = to }
        if let cert = mine.certificationLevel, !cert.isEmpty {
            certificationLevel = cert
        }
        if let dives = mine.diveCount {
            totalDivesRange = BuddyFindHelpers.rangeCode(fromDiveCount: dives)
        }
        if !mine.languages.isEmpty {
            selectedLanguages = BuddyFindHelpers.mappedLanguages(from: mine.languages, userLanguage: nil)
        }
        if !mine.interests.isEmpty {
            let catalog = Set(DiverProfileCatalog.diveInterests)
            selectedInterests = Set(mine.interests.map { $0.uppercased() }).intersection(catalog)
        }
    }

    private func prefillFromProfile() {
        guard existing == nil, let user = authService.currentUser else { return }
        let profile = user.diverProfile
        if certificationLevel.isEmpty {
            certificationLevel = BuddyFindHelpers.firstNonEmpty(profile?.certificationLevel, user.certificationLevel)
        }
        if totalDivesRange.isEmpty {
            if let range = profile?.totalDivesRange, !range.isEmpty {
                totalDivesRange = range
            } else if let dives = user.totalDives {
                totalDivesRange = BuddyFindHelpers.rangeCode(fromDiveCount: dives)
            }
        }
        if selectedLanguages.isEmpty {
            selectedLanguages = BuddyFindHelpers.mappedLanguages(
                from: profile?.languagesSpoken ?? [],
                userLanguage: user.language
            )
        }
        if selectedInterests.isEmpty {
            let catalog = Set(DiverProfileCatalog.diveInterests)
            selectedInterests = Set((profile?.diveInterests ?? []) + (profile?.preferredDiveTypes ?? []))
                .intersection(catalog)
        }
        if pendingPlace.isEmpty {
            pendingPlace = BuddyFindHelpers.firstNonEmpty(profile?.city, user.countryCode)
        }
    }

    private func save() async {
        isSaving = true
        errorText = nil
        defer { isSaving = false }
        let place = composedPlace
        guard place.count >= 2 else { return }
        do {
            let response = try await NetworkService.shared.upsertBuddySearch(
                place: place,
                dateFrom: BuddyFindHelpers.iso.string(from: min(dateFrom, dateTo)),
                dateTo: BuddyFindHelpers.iso.string(from: max(dateFrom, dateTo)),
                certificationLevel: certificationLevel.isEmpty ? nil : certificationLevel,
                diveCount: BuddyFindHelpers.diveCount(fromRange: totalDivesRange),
                languages: Array(selectedLanguages).sorted(),
                interests: Array(selectedInterests).sorted()
            )
            onSaved(response)
        } catch {
            errorText = BuddyFindHelpers.friendlyError(error)
        }
    }

    private func closeSearch() async {
        isSaving = true
        defer { isSaving = false }
        do {
            try await NetworkService.shared.deleteBuddySearch()
            onClosed()
        } catch {
            errorText = BuddyFindHelpers.friendlyError(error)
        }
    }
}

struct BuddyListingFilterSheet: View {
    @Binding var filters: BuddyListingFilters
    var onApply: () -> Void

    @Environment(\.dismiss) private var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var countryHelper = CountryLocalizationHelper.shared

    @State private var draft: BuddyListingFilters
    @State private var countries: [String] = []
    @State private var regions: [String] = []
    @State private var isLoadingCountries = false
    @State private var isLoadingRegions = false
    @State private var regionsLoadError: String?
    @State private var showCountryPicker = false
    @State private var showRegionPicker = false
    @State private var countryQuery = ""
    @State private var regionQuery = ""

    init(filters: Binding<BuddyListingFilters>, onApply: @escaping () -> Void) {
        _filters = filters
        self.onApply = onApply
        _draft = State(initialValue: filters.wrappedValue)
    }

    var body: some View {
        List {
            Section(tripsString("buddyWhere")) {
                countryRow
                regionRow
            }

            Section(tripsString("buddyWhen")) {
                Toggle(tripsString("buddyFilterByDates"), isOn: $draft.filterByDates)
                if draft.filterByDates {
                    DatePicker(tripsString("buddyDateFrom"), selection: $draft.dateFrom, displayedComponents: .date)
                    DatePicker(tripsString("buddyDateTo"), selection: $draft.dateTo, displayedComponents: .date)
                }
            }

            Section(tripsString("certificationLevel")) {
                Picker(tripsString("certificationLevel"), selection: $draft.certificationLevel) {
                    Text("—").tag("")
                    ForEach(
                        DiverProfileCatalogLabels.certificationLevelsForPicker(
                            currentSelection: draft.certificationLevel
                        ),
                        id: \.self
                    ) { code in
                        Text(DiverProfileCatalogLabels.certificationLevelLabel(for: code)).tag(code)
                    }
                }
            }

            Section(tripsString("buddyLanguages")) {
                ForEach(TripBuddyCatalog.languageCodes, id: \.self) { code in
                    Toggle(
                        TripBuddyCatalog.languageLabel(code),
                        isOn: BuddyFindHelpers.binding(code, in: $draft.languages)
                    )
                }
            }

            Section(tripsString("buddyInterests")) {
                ForEach(DiverProfileCatalog.diveInterests, id: \.self) { key in
                    Toggle(
                        DiverProfileCatalogLabels.diveInterestLabel(for: key),
                        isOn: BuddyFindHelpers.binding(key, in: $draft.interests)
                    )
                }
            }

            Section {
                Button(tripsString("reset")) {
                    draft = BuddyListingFilters()
                    regions = []
                }
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle(tripsString("filters"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) {
                Button(localizationService.localizedString("cancel", table: "common")) {
                    dismiss()
                }
            }
            ToolbarItem(placement: .confirmationAction) {
                Button(tripsString("apply")) {
                    filters = draft
                    onApply()
                }
            }
        }
        .task {
            await loadCountries()
            if !draft.country.isEmpty {
                await loadRegions(for: draft.country)
            }
        }
        .sheet(isPresented: $showCountryPicker) {
            BuddySearchableListSheet(
                title: tripsString("country"),
                searchPrompt: localizationService.localizedString("search", table: "common"),
                query: $countryQuery,
                items: BuddyFindHelpers.filteredCountries(countries, query: countryQuery, helper: countryHelper),
                selected: draft.country,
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
                title: tripsString("region"),
                searchPrompt: localizationService.localizedString("search", table: "common"),
                query: $regionQuery,
                items: BuddyFindHelpers.filteredRegions(regions, query: regionQuery, selected: draft.region, helper: countryHelper),
                selected: draft.region,
                display: { $0 },
                emptyLabel: "—",
                onSelect: { name in
                    draft.region = name
                    showRegionPicker = false
                },
                onClear: {
                    draft.region = ""
                    showRegionPicker = false
                }
            )
        }
    }

    private var countryRow: some View {
        Button {
            countryQuery = ""
            showCountryPicker = true
        } label: {
            HStack {
                Text(tripsString("country")).foregroundColor(.primary)
                Spacer()
                if isLoadingCountries {
                    ProgressView()
                } else {
                    Text(draft.country.isEmpty ? "—" : countryHelper.getLocalizedCountryName(draft.country))
                        .foregroundColor(draft.country.isEmpty ? .secondary : .accentColor)
                    Image(systemName: "chevron.up.chevron.down")
                        .font(.caption2)
                        .foregroundColor(.secondary)
                }
            }
        }
    }

    private var regionRow: some View {
        VStack(alignment: .leading, spacing: 4) {
            Button {
                regionQuery = ""
                showRegionPicker = true
            } label: {
                HStack {
                    Text(tripsString("region")).foregroundColor(.primary)
                    Spacer()
                    if isLoadingRegions {
                        ProgressView()
                    } else {
                        Text(draft.region.isEmpty ? "—" : draft.region)
                            .foregroundColor(draft.region.isEmpty ? .secondary : .accentColor)
                        Image(systemName: "chevron.up.chevron.down")
                            .font(.caption2)
                            .foregroundColor(.secondary)
                    }
                }
            }
            .disabled(draft.country.isEmpty && regions.isEmpty)
            if let regionsLoadError, !regionsLoadError.isEmpty {
                Text(regionsLoadError)
                    .font(.caption)
                    .foregroundColor(.red)
            }
        }
    }

    private func tripsString(_ key: String) -> String {
        localizationService.localizedString(key, table: "trips")
    }

    private func selectCountry(_ name: String) {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard draft.country != trimmed else { return }
        draft.country = trimmed
        draft.region = ""
        regions = []
        regionsLoadError = nil
        guard !trimmed.isEmpty else { return }
        Task { await loadRegions(for: trimmed) }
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
}

private enum BuddyFindHelpers {
    static let iso: DateFormatter = {
        let f = DateFormatter()
        f.calendar = Calendar(identifier: .gregorian)
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        return f
    }()

    static func binding(_ value: String, in set: Binding<Set<String>>) -> Binding<Bool> {
        Binding(
            get: { set.wrappedValue.contains(value) },
            set: { on in
                if on { set.wrappedValue.insert(value) } else { set.wrappedValue.remove(value) }
            }
        )
    }

    static func filteredCountries(_ countries: [String], query: String, helper: CountryLocalizationHelper) -> [String] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        let sorted = countries.sorted {
            helper.getLocalizedCountryName($0)
                .localizedCaseInsensitiveCompare(helper.getLocalizedCountryName($1)) == .orderedAscending
        }
        if q.isEmpty { return sorted }
        return sorted.filter { helper.matchesLocationQuery(q, storedName: $0) }
    }

    static func filteredRegions(
        _ regions: [String],
        query: String,
        selected: String,
        helper: CountryLocalizationHelper
    ) -> [String] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        var items = regions
        if !selected.isEmpty && !items.contains(where: { $0.caseInsensitiveCompare(selected) == .orderedSame }) {
            items.insert(selected, at: 0)
        }
        let sorted = items.sorted { $0.localizedCaseInsensitiveCompare($1) == .orderedAscending }
        if q.isEmpty { return sorted }
        return sorted.filter { helper.matchesLocationQuery(q, storedName: $0, displayName: $0) }
    }

    static func firstNonEmpty(_ values: String?...) -> String {
        for value in values {
            let trimmed = value?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            if !trimmed.isEmpty { return trimmed }
        }
        return ""
    }

    static func mappedLanguages(from spoken: [String], userLanguage: String?) -> Set<String> {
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

    static func diveCount(fromRange code: String) -> Int? {
        switch code {
        case "0": return 0
        case "1_10": return 10
        case "11_25": return 25
        case "26_50": return 50
        case "51_100": return 100
        case "100_PLUS": return 120
        default: return nil
        }
    }

    static func rangeCode(fromDiveCount count: Int) -> String {
        switch count {
        case 0: return "0"
        case 1...10: return "1_10"
        case 11...25: return "11_25"
        case 26...50: return "26_50"
        case 51...100: return "51_100"
        default: return count > 100 ? "100_PLUS" : ""
        }
    }

    static func isNotFound(_ error: Error) -> Bool {
        guard let networkError = error as? NetworkError else { return false }
        switch networkError {
        case .serverError(404), .serverErrorWithDetail(404, _):
            return true
        default:
            return false
        }
    }

    static func friendlyError(_ error: Error) -> String {
        let raw = NetworkError.userFacingMessage(error)
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty || trimmed == "Ошибка" || trimmed.lowercased() == "error" {
            return LocalizationService.shared.localizedString("buddyRequestFailed", table: "social")
        }
        return trimmed
    }
}

private struct BuddyMatchCard: View {
    let match: BuddySearchMatch
    let onMessage: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top, spacing: 12) {
                DiveHubUserAvatarView(avatarURL: match.user?.avatarURL, size: 48)
                VStack(alignment: .leading, spacing: 4) {
                    Text(match.user?.displayName ?? LocalizationService.shared.localizedString("diverFallback", table: "social"))
                        .font(.headline)
                    Text(displayPlace)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(Color.accentColor)
                    Text(TripBuddyCatalog.displayDayRange(from: match.search.dateFrom, to: match.search.dateTo)
                         ?? match.search.dateRangeLabel)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Spacer()
                Button(LocalizationService.shared.localizedString("buddyMessage", table: "social"), action: onMessage)
                    .buttonStyle(.borderedProminent)
                    .controlSize(.small)
            }

            HStack(spacing: 10) {
                if let cert = match.search.certificationLevel ?? match.user?.certificationLevel, !cert.isEmpty {
                    labelChip(DiverProfileCatalogLabels.certificationLevelLabel(for: cert))
                }
                if let dives = match.search.diveCount ?? match.user?.totalDives {
                    labelChip("\(dives)+")
                }
            }

            if !match.search.languages.isEmpty {
                Text(match.search.languages.map { TripBuddyCatalog.languageLabel($0) }.joined(separator: " · "))
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            if !match.search.interests.isEmpty {
                Text(match.search.interests.map { DiverProfileCatalogLabels.diveInterestLabel(for: $0) }.joined(separator: " · "))
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }

            NavigationLink(destination: UserProfileView(userId: match.search.userId)) {
                Text(LocalizationService.shared.localizedString("buddyOpenProfile", table: "social"))
                    .font(.caption.weight(.semibold))
            }
        }
        .padding(.vertical, 4)
    }

    private var displayPlace: String {
        TripBuddyCatalog.displayDestination(match.search.place, helper: CountryLocalizationHelper.shared)
            ?? match.search.place
    }

    private func labelChip(_ text: String) -> some View {
        Text(text)
            .font(.caption2.weight(.semibold))
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .background(Color.secondary.opacity(0.15))
            .clipShape(Capsule())
    }
}
