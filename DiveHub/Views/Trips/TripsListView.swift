//
//  TripsListView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import Combine

// Helper class to cache countries from backend and provide localized names for the entire app
@MainActor
class CountryLocalizationHelper: ObservableObject {
    static let shared = CountryLocalizationHelper()
    
    /// Raw English country names from backend dive sites (used as filter values)
    @Published var countryNames: [String] = []
    /// Countries that have at least one dive center
    @Published var diveCenterCountryNames: [String] = []
    @Published var shopCountryNames: [String] = []
    @Published private(set) var isLoading = false
    /// Non-nil when one or more country catalog fetches failed (fallback ISO list is not “API empty”).
    @Published private(set) var catalogLoadError: String?
    
    /// Mapping: English name → ISO 3166-1 alpha-2 code, built once from system Locale
    private let nameToISOCode: [String: String] = {
        var map: [String: String] = [:]
        let englishLocale = Locale(identifier: "en")
        for region in Locale.Region.isoRegions {
            let code = region.identifier
            if let name = englishLocale.localizedString(forRegionCode: code) {
                map[name.lowercased()] = code
            }
        }
        // Manual overrides: native-language names and alternative spellings → ISO code
        let overrides: [String: String] = [
            // Ireland (native bilingual name)
            "éire / ireland": "IE",
            "éire/ireland": "IE",
            "eire / ireland": "IE",
            "éire": "IE",
            "eire": "IE",
            // Spain
            "españa": "ES",
            "espana": "ES",
            // Croatia
            "hrvatska": "HR",
            // Italy
            "italia": "IT",
            // New Zealand (bilingual)
            "new zealand / aotearoa": "NZ",
            "new zealand/aotearoa": "NZ",
            "aotearoa": "NZ",
            // Norway
            "norge": "NO",
            // Austria
            "österreich": "AT",
            "osterreich": "AT",
            // Papua New Guinea (Tok Pisin)
            "papua niugini": "PG",
            // Russia
            "russian federation": "RU",
            "россия": "RU",
            "russia": "RU",
            // Switzerland (quadrilingual official name)
            "schweiz/suisse/svizzera/svizra": "CH",
            "schweiz": "CH",
            "suisse": "CH",
            "svizzera": "CH",
            // Fiji (Fijian name)
            "viti": "FJ",
            // Turkey
            "türkiye": "TR",
            "turkiye": "TR",
            "turkey": "TR",
            // Other common alternatives
            "south korea": "KR",
            "north korea": "KP",
            "iran": "IR",
            "syria": "SY",
            "taiwan": "TW",
            "hong kong": "HK",
            "macau": "MO",
            "macao": "MO",
            "vietnam": "VN",
            "viet nam": "VN",
            "laos": "LA",
            "moldova": "MD",
            "czech republic": "CZ",
            "czechia": "CZ",
            "ivory coast": "CI",
            "côte d'ivoire": "CI",
            "cape verde": "CV",
            "cabo verde": "CV",
            "eswatini": "SZ",
            "swaziland": "SZ",
            "north macedonia": "MK",
            "myanmar": "MM",
            "burma": "MM",
            "timor-leste": "TL",
            "east timor": "TL",
            "micronesia": "FM",
            "united states": "US",
            "usa": "US",
            "united kingdom": "GB",
            "uk": "GB",
            "uae": "AE",
            "united arab emirates": "AE",
        ]
        for (name, code) in overrides {
            map[name] = code
        }
        return map
    }()
    
    private init() {
        Task { await loadCountries() }
        NotificationCenter.default.addObserver(forName: .languageChanged, object: nil, queue: .main) { [weak self] _ in
            // No need to reload from backend — just UI will re-render with new Locale
            self?.objectWillChange.send()
        }
    }
    
    func loadCountries() async {
        guard !isLoading else { return }
        isLoading = true
        defer { isLoading = false }
        catalogLoadError = nil
        var failures: [String] = []

        do {
            let sites = try await NetworkService.shared.getCountriesFromDiveSites().data
            if !sites.isEmpty { countryNames = sites }
        } catch {
            failures.append(NetworkError.userFacingMessage(error))
        }
        do {
            let centers = try await NetworkService.shared.getCountriesFromDiveCenters().data
            if !centers.isEmpty { diveCenterCountryNames = centers }
        } catch {
            failures.append(NetworkError.userFacingMessage(error))
        }
        do {
            let shops = try await NetworkService.shared.getCountriesFromShops().data
            if !shops.isEmpty { shopCountryNames = shops }
        } catch {
            failures.append(NetworkError.userFacingMessage(error))
        }
        if !failures.isEmpty {
            catalogLoadError = failures.first
        }
        applyFallbackCountriesIfNeeded()
    }

    /// ISO-backed English country names when API lists are empty or unreachable.
    static func fallbackCountryNames() -> [String] {
        let englishLocale = Locale(identifier: "en")
        var names = Locale.Region.isoRegions.compactMap { region -> String? in
            englishLocale.localizedString(forRegionCode: region.identifier)
        }
        names.append(contentsOf: ["United States", "United Kingdom", "Russia", "Czech Republic"])
        return Array(Set(names.filter { !$0.isEmpty })).sorted()
    }

    func applyFallbackCountriesIfNeeded() {
        if countryNames.isEmpty {
            countryNames = Self.fallbackCountryNames()
        }
    }

    /// Maps localized or English UI input to the English name stored in the API.
    func resolveStoredCountryName(from input: String) -> String {
        resolveCountryFromInput(input) ?? input.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    /// Resolves ISO code, English, or localized country input to a stored English name.
    func resolveCountryFromInput(_ input: String, knownCountries: [String] = []) -> String? {
        let query = input.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty else { return nil }
        let pool = Array(
            Set(
                (knownCountries.isEmpty
                    ? countryNames + diveCenterCountryNames + shopCountryNames + Self.fallbackCountryNames()
                    : knownCountries)
            )
        )
        if query.count == 2 {
            let code = query.uppercased()
            if let english = Locale(identifier: "en").localizedString(forRegionCode: code) {
                if let match = pool.first(where: { $0.caseInsensitiveCompare(english) == .orderedSame }) {
                    return match
                }
            }
        }
        if let exact = pool.first(where: {
            $0.caseInsensitiveCompare(query) == .orderedSame
                || getLocalizedCountryName($0).caseInsensitiveCompare(query) == .orderedSame
        }) {
            return exact
        }
        return nil
    }

    /// Search match for country/region pickers: "ин" → Indonesia, "Ба" → Bali.
    func matchesLocationQuery(_ query: String, storedName: String, displayName: String? = nil) -> Bool {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        if q.isEmpty { return true }
        let display = displayName ?? getLocalizedCountryName(storedName)
        let locale = LocalizationService.shared.currentLanguage.locale
        if display.range(of: q, options: [.caseInsensitive, .diacriticInsensitive], locale: locale) != nil {
            return true
        }
        if storedName.range(of: q, options: [.caseInsensitive, .diacriticInsensitive], locale: locale) != nil {
            return true
        }
        let latinQ = Self.latinFolded(q)
        guard !latinQ.isEmpty else { return false }
        return Self.latinFolded(display).contains(latinQ) || Self.latinFolded(storedName).contains(latinQ)
    }

    private static func latinFolded(_ value: String) -> String {
        let latin = value.applyingTransform(.toLatin, reverse: false) ?? value
        return latin
            .folding(options: [.diacriticInsensitive, .caseInsensitive], locale: .current)
            .lowercased()
    }
    
    func ensureLoaded() {
        guard (countryNames.isEmpty || diveCenterCountryNames.isEmpty || shopCountryNames.isEmpty) && !isLoading else { return }
        Task { await loadCountries() }
    }
    
    /// Countries for dive site filter pickers — full backend list when loaded.
    func countriesForFilter(fallbackFrom loadedCountryNames: [String]) -> [String] {
        if !countryNames.isEmpty {
            return countryNames
        }
        return Array(Set(loadedCountryNames.filter { !$0.isEmpty })).sorted()
    }

    /// Countries for dive center filter pickers — only countries with centers.
    func countriesForDiveCenterFilter(fallbackFrom loadedCountryNames: [String]) -> [String] {
        if !diveCenterCountryNames.isEmpty {
            return diveCenterCountryNames
        }
        return Array(Set(loadedCountryNames.filter { !$0.isEmpty })).sorted()
    }

    /// Countries for shop filter pickers — only countries with shops.
    func countriesForShopFilter(fallbackFrom loadedCountryNames: [String]) -> [String] {
        if !shopCountryNames.isEmpty {
            return shopCountryNames
        }
        return Array(Set(loadedCountryNames.filter { !$0.isEmpty })).sorted()
    }
    /// Returns the localized display name for a country stored as English name in DB
    func getLocalizedCountryName(_ storedName: String) -> String {
        let trimmed = storedName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return storedName }
        let key = trimmed.lowercased()
        
        let appLocale = LocalizationService.shared.currentLanguage.locale
        
        if key.count == 2,
           let localized = appLocale.localizedString(forRegionCode: key.uppercased()),
           !localized.isEmpty {
            return localized
        }
        
        if let isoCode = nameToISOCode[key],
           let localized = appLocale.localizedString(forRegionCode: isoCode),
           !localized.isEmpty {
            return localized
        }
        
        for region in Locale.Region.isoRegions {
            let code = region.identifier
            if let localized = appLocale.localizedString(forRegionCode: code),
               localized.lowercased() == key {
                return localized
            }
        }
        
        return trimmed
    }
    
    // Legacy: kept for backward compatibility with TripsListView
    var countries: [Country] {
        countryNames.map { Country(id: $0, name: $0) }
    }
    
    func getLocalizedRegionName(_ savedName: String, countryName: String) -> String {
        return savedName
    }
}

@MainActor
class DiveSiteFilterOptionsHelper: ObservableObject {
    static let shared = DiveSiteFilterOptionsHelper()

    @Published private(set) var siteTypeRawValues: [String] = []
    @Published private(set) var isLoading = false
    /// Non-nil when site-type catalog fetch failed (empty list is not “no types”).
    @Published private(set) var loadError: String?

    private init() {
        Task { await loadSiteTypes() }
    }

    func loadSiteTypes() async {
        guard !isLoading else { return }
        isLoading = true
        loadError = nil
        do {
            let response = try await NetworkService.shared.getSiteTypesFromDiveSites()
            siteTypeRawValues = response.data
        } catch {
            loadError = NetworkError.userFacingMessage(error)
        }
        isLoading = false
    }

    func ensureLoaded() {
        guard siteTypeRawValues.isEmpty && !isLoading else { return }
        Task { await loadSiteTypes() }
    }

    func siteTypesForFilter(fallbackFrom loaded: [DiveSiteType]) -> [DiveSiteType] {
        if !siteTypeRawValues.isEmpty {
            return siteTypeRawValues
                .compactMap { DiveSiteType(rawValue: $0) }
                .sorted { $0.rawValue < $1.rawValue }
        }
        return Array(Set(loaded)).sorted { $0.rawValue < $1.rawValue }
    }
}


struct TripsListView: View {
    /// When `true`, omits the outer `NavigationView` for use inside `NavigationStack` (e.g. `UserTripsHubView`).
    var embeddedInNavigationStack: Bool = false

    @StateObject private var viewModel = TripViewModel()
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var countryHelper = CountryLocalizationHelper.shared
    @State private var showFilters = false
    @State private var showCreateTrip = false
    @State private var selectedTrip: Trip?
    @State private var showBooking = false
    @State private var bookingTrip: Trip? // Store trip for booking sheet
    @State private var isClosingDetailForBooking = false // Flag to prevent clearing bookingTrip prematurely
    @StateObject private var authService = AuthenticationService.shared
    
    var body: some View {
        Group {
            if embeddedInNavigationStack {
                tripsListChrome
            } else {
                NavigationView {
                    tripsListChrome
                        .navigationTitle(localizationService.localizedString("trips", table: "trips"))
                }
            }
        }
    }

    @ViewBuilder
    private var tripsListChrome: some View {
        contentView
            .toolbar {
                        ToolbarItem(placement: .navigationBarLeading) {
                            Button(action: { showFilters = true }) {
                                Image(systemName: "line.3.horizontal.decrease.circle")
                            }
                        }
                        
                        ToolbarItem(placement: .navigationBarTrailing) {
                            if let user = authService.currentUser, viewModel.canCreateTrip(user: user) {
                                Button(action: { showCreateTrip = true }) {
                                    Image(systemName: "plus")
                                }
                            }
                        }
                    }
                    .sheet(isPresented: $showFilters) {
                        TripFiltersView(
                            filters: $viewModel.filters,
                            trips: viewModel.allTrips.isEmpty ? viewModel.trips : viewModel.allTrips,
                            filterCatalogError: viewModel.allTripsLoadError ?? countryHelper.catalogLoadError,
                            onApply: {
                            Task {
                                await viewModel.loadTrips()
                            }
                        })
                        .task {
                            // Load all trips for filter options if not already loaded
                            if viewModel.allTrips.isEmpty {
                                await viewModel.loadAllTripsForFilters()
                            }
                        }
                    }
                    .sheet(isPresented: $showCreateTrip) {
                        CreateTripView()
                            .environmentObject(AuthenticationService.shared)
                            .environmentObject(LocalizationService.shared)
                    }
                    .sheet(item: $selectedTrip) { trip in
                        TripDetailView(trip: trip, showBooking: $showBooking)
                            .onDisappear {
                                // If booking was requested, open booking sheet after detail view closes
                                if isClosingDetailForBooking, bookingTrip != nil {
                                    // Reset flag
                                    isClosingDetailForBooking = false
                                    // Small delay to ensure the first sheet is fully dismissed
                                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.2) {
                                        // Ensure bookingTrip is still set
                                        if bookingTrip != nil {
                                            showBooking = true
                                        }
                                    }
                                } else if !isClosingDetailForBooking {
                                    // If we're not closing for booking, reset the flag
                                    isClosingDetailForBooking = false
                                }
                            }
                    }
                    .sheet(isPresented: $showBooking) {
                        if let trip = bookingTrip {
                            TripBookingView(trip: trip)
                        }
                    }
                    .onValueChange(of: showBooking) { oldValue, newValue in
                        // Close TripDetailView sheet before opening TripBookingView sheet
                        if newValue, let trip = selectedTrip {
                            // Store trip for booking sheet BEFORE closing detail view
                            bookingTrip = trip
                            // Set flag to prevent clearing bookingTrip prematurely
                            isClosingDetailForBooking = true
                            // Close the detail view sheet first (this will trigger onDisappear)
                            selectedTrip = nil
                            // Temporarily set showBooking to false to prevent immediate sheet presentation
                            // It will be set to true in onDisappear after detail view closes
                            showBooking = false
                        } else if !newValue && !isClosingDetailForBooking {
                            // Only clear booking trip when booking sheet is dismissed AND we're not in the process of closing detail for booking
                            bookingTrip = nil
                        }
                    }
                    .task {
                        await viewModel.loadTrips()
                        // Ensure all trips are loaded for filter options
                        if viewModel.allTrips.isEmpty {
                            await viewModel.loadAllTripsForFilters()
                        }
                        // Ensure countries are loaded for localization
                        await countryHelper.loadCountries()
                    }
                    .onValueChange(of: localizationService.currentLanguage) { oldValue, newValue in
                        // Reload countries when language changes to update localized names
                        Task {
                            await countryHelper.loadCountries()
                        }
                    }
    }
    
    @ViewBuilder
    private var contentView: some View {
        VStack {
            if viewModel.isLoading {
                ProgressView()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if viewModel.trips.isEmpty {
                VStack(spacing: 16) {
                    Image(systemName: "airplane.departure")
                        .font(.system(size: 60))
                        .foregroundColor(.gray)
                    Text(localizationService.localizedString("noTripsAvailable", table: "trips"))
                        .foregroundColor(.gray)
                        .font(.headline)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                List {
                    ForEach(viewModel.trips) { trip in
                        TripRowView(trip: trip)
                            .onTapGesture {
                                selectedTrip = trip
                            }
                    }
                }
            }
        }
    }
}

struct TripRowView: View {
    let trip: Trip
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var countryHelper = CountryLocalizationHelper.shared
    
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(trip.displayName)
                    .font(.headline)
                Spacer()
                Text(trip.tripType.displayName)
                    .font(.caption)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(Color.blue.opacity(0.2))
                    .cornerRadius(8)
            }
            
            Text(countryHelper.getLocalizedCountryName(trip.country))
                .font(.subheadline)
                .foregroundColor(.secondary)
            
            if let region = trip.region, !region.isEmpty {
                Text(countryHelper.getLocalizedRegionName(region, countryName: trip.country))
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
            
            if !trip.description.isEmpty {
                Text(trip.description)
                    .font(.subheadline)
                    .foregroundColor(.secondary)
                    .lineLimit(2)
            }
            
            HStack {
                Label("\(trip.startDate.formatted(date: .abbreviated, time: .omitted)) - \(trip.endDate.formatted(date: .abbreviated, time: .omitted))", systemImage: "calendar")
                    .font(.caption)
                Spacer()
                Label("\(trip.availableSpots) \(localizationService.localizedString("spots", table: "trips"))", systemImage: "person.2")
                    .font(.caption)
                    .foregroundColor(trip.isFullyBooked ? .red : .green)
            }
            
            if trip.nitroxAvailable {
                HStack {
                    Image(systemName: "air.purifier")
                        .foregroundColor(.blue)
                    Text(localizationService.localizedString("nitroxAvailable", table: "trips"))
                        .font(.caption)
                }
            }
        }
        .padding(.vertical, 4)
        .id(localizationService.currentLanguage) // Force view update when language changes
    }
}

struct TripFiltersView: View {
    @Binding var filters: TripViewModel.TripFilters
    let trips: [Trip]
    /// Non-nil when unfiltered trips and/or country catalog failed to load.
    var filterCatalogError: String? = nil
    @Environment(\.dismiss) var dismiss
    let onApply: () -> Void
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var countryHelper = CountryLocalizationHelper.shared
    
    // Extract available options from trips — ordered by backend list if loaded
    private var availableCountries: [String] {
        countryHelper.countriesForFilter(fallbackFrom: trips.map(\.country))
    }
    
    private var resolvedCatalogError: String? {
        filterCatalogError ?? countryHelper.catalogLoadError
    }
    
    private func getLocalizedCountryName(_ countryName: String) -> String {
        countryHelper.getLocalizedCountryName(countryName)
    }
    
    private var availableTripTypes: [Trip.TripType] {
        Array(Set(trips.map { $0.tripType }))
            .sorted { $0.rawValue < $1.rawValue }
    }
    
    private var availableCertificationLevels: [String] {
        Array(Set(trips.compactMap { $0.minimumCertificationLevel }))
            .sorted()
    }
    
    private var hasNitroxAvailable: Bool {
        trips.contains { $0.nitroxAvailable }
    }
    
    private var hasEquipmentRentalAvailable: Bool {
        trips.contains { $0.equipmentRentalAvailable }
    }
    
    private var hasAvailableSpots: Bool {
        trips.contains { $0.availableSpots > 0 }
    }
    
    var body: some View {
        NavigationView {
            Form {
                if let err = resolvedCatalogError, !err.isEmpty {
                    Section {
                        Text(err)
                            .foregroundColor(.red)
                            .font(.footnote)
                    }
                }
                Section(localizationService.localizedString("tripTypeFilter", table: "trips")) {
                    if availableTripTypes.isEmpty {
                        Text(localizationService.localizedString("noOptionsAvailable", table: "common"))
                            .foregroundColor(.secondary)
                    } else {
                        Picker(localizationService.localizedString("tripType", table: "trips"), selection: Binding(
                            get: { filters.tripType },
                            set: { filters.tripType = $0 }
                        )) {
                            Text(localizationService.localizedString("all", table: "common")).tag(nil as Trip.TripType?)
                            ForEach(availableTripTypes, id: \.self) { tripType in
                                Text(tripType == .daily ? localizationService.localizedString("daily", table: "trips") : localizationService.localizedString("safari", table: "trips"))
                                    .tag(tripType as Trip.TripType?)
                            }
                        }
                    }
                }
                
                Section(localizationService.localizedString("location", table: "trips")) {
                    if availableCountries.isEmpty {
                        Text(localizationService.localizedString("noOptionsAvailable", table: "common"))
                            .foregroundColor(.secondary)
                    } else {
                        Picker(localizationService.localizedString("country", table: "trips"), selection: Binding(
                            get: { filters.country ?? "" },
                            set: { filters.country = $0.isEmpty ? nil : $0 }
                        )) {
                            Text(localizationService.localizedString("all", table: "common")).tag("" as String)
                            ForEach(availableCountries, id: \.self) { countryName in
                                Text(getLocalizedCountryName(countryName)).tag(countryName)
                            }
                        }
                    }
                }
                
                Section(localizationService.localizedString("certification", table: "trips")) {
                    if availableCertificationLevels.isEmpty {
                        Text(localizationService.localizedString("noOptionsAvailable", table: "common"))
                            .foregroundColor(.secondary)
                    } else {
                        Picker(localizationService.localizedString("minimumCertification", table: "trips"), selection: Binding(
                            get: { filters.minCertificationLevel ?? "" },
                            set: { filters.minCertificationLevel = $0.isEmpty ? nil : $0 }
                        )) {
                            Text(localizationService.localizedString("all", table: "common")).tag("" as String)
                            ForEach(availableCertificationLevels, id: \.self) { level in
                                Text(DiverProfileCatalogLabels.certificationLevelLabel(for: level)).tag(level)
                            }
                        }
                    }
                }
                
                Section(localizationService.localizedString("dates", table: "trips")) {
                    DatePicker(localizationService.localizedString("startDate", table: "trips"), selection: Binding(
                        get: { filters.startDate ?? Date() },
                        set: { filters.startDate = $0 }
                    ), displayedComponents: .date)
                    
                    DatePicker(localizationService.localizedString("endDate", table: "trips"), selection: Binding(
                        get: { filters.endDate ?? Date() },
                        set: { filters.endDate = $0 }
                    ), displayedComponents: .date)
                }
                
                Section(localizationService.localizedString("options", table: "trips")) {
                    if hasNitroxAvailable {
                        Toggle(localizationService.localizedString("nitroxAvailable", table: "trips"), isOn: Binding(
                            get: { filters.nitroxAvailable ?? false },
                            set: { filters.nitroxAvailable = $0 ? true : nil }
                        ))
                    }
                    
                    if hasEquipmentRentalAvailable {
                        Toggle(localizationService.localizedString("equipmentRentalAvailable", table: "trips"), isOn: Binding(
                            get: { filters.equipmentRentalAvailable ?? false },
                            set: { filters.equipmentRentalAvailable = $0 ? true : nil }
                        ))
                    }
                    
                    if hasAvailableSpots {
                        Toggle(localizationService.localizedString("onlyAvailableSpots", table: "trips"), isOn: Binding(
                            get: { filters.availableSpots ?? false },
                            set: { filters.availableSpots = $0 ? true : nil }
                        ))
                    }
                    
                    if !hasNitroxAvailable && !hasEquipmentRentalAvailable && !hasAvailableSpots {
                        Text(localizationService.localizedString("noOptionsAvailable", table: "common"))
                            .foregroundColor(.secondary)
                    }
                }
            }
            .navigationTitle(localizationService.localizedString("filters", table: "trips"))
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(localizationService.localizedString("reset", table: "trips")) {
                        filters = TripViewModel.TripFilters()
                    }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(localizationService.localizedString("apply", table: "trips")) {
                        onApply()
                        dismiss()
                    }
                }
            }
            .task {
                // Ensure countries are loaded for localization
                await countryHelper.loadCountries()
            }
            .onValueChange(of: localizationService.currentLanguage) { oldValue, newValue in
                // Reload countries when language changes to update localized names
                Task {
                    await countryHelper.loadCountries()
                }
            }
        }
    }
}

struct TripDetailView: View {
    let trip: Trip
    @Binding var showBooking: Bool
    @Environment(\.dismiss) var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var viewModel = TripViewModel()
    @StateObject private var countryHelper = CountryLocalizationHelper.shared
    @StateObject private var authService = AuthenticationService.shared

    @State private var managedCenterIds: Set<String> = []
    @State private var showEditTrip = false
    @State private var tripChatConversation: ChatConversation?
    @State private var tripChatError: String?
    @State private var openingTripChat = false
    @State private var displayedTrip: Trip
    @State private var showJoinConfirm = false
    @State private var joinInProgress = false
    @State private var joinSuccessRatio: String?
    @State private var joinChatWarning: String?
    @State private var joinErrorText: String?

    init(trip: Trip, showBooking: Binding<Bool>) {
        self.trip = trip
        self._showBooking = showBooking
        self._displayedTrip = State(initialValue: trip)
    }

    /// Organizer (user) or owner of managing dive center.
    private var canManageTrip: Bool {
        guard let me = authService.currentUser else { return false }
        if displayedTrip.organizerType == .user && displayedTrip.organizerId == me.id {
            return true
        }
        if displayedTrip.organizerType == .diveCenter {
            return managedCenterIds.contains(displayedTrip.organizerId)
        }
        return false
    }

    private var isTripParticipant: Bool {
        guard let me = authService.currentUser else { return false }
        return displayedTrip.participants.contains { $0.userId == me.id }
    }

    /// Logged-in non-organizer who is not already on the trip (Android CTA parity).
    private var canRequestSpot: Bool {
        authService.currentUser != nil && !canManageTrip && !isTripParticipant
    }

    private var isFreeTrip: Bool {
        !displayedTrip.requiresPayment
    }

    private var canOpenTripChat: Bool {
        canManageTrip || isTripParticipant
    }

    private func instructorLanguageLabel(_ code: String) -> String {
        let key: String
        switch code.lowercased() {
        case "ru": key = "langRussian"
        case "en": key = "langEnglish"
        case "es": key = "langSpanish"
        case "fr": key = "langFrench"
        case "de": key = "langGerman"
        case "zh": key = "langChinese"
        case "ar": key = "langArabic"
        default: return code
        }
        return localizationService.localizedString(key, table: "trips")
    }

    private func courseTitle(id: String, name: String) -> String {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty || trimmed == id || looksLikeCourseId(trimmed) { return "—" }
        return trimmed
    }

    private func looksLikeCourseId(_ value: String) -> Bool {
        value.range(
            of: "^[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}$",
            options: .regularExpression
        ) != nil
    }

    private func formattedYmd(_ raw: String) -> String {
        let prefix = String(raw.trimmingCharacters(in: .whitespacesAndNewlines).prefix(10))
        let parser = DateFormatter()
        parser.calendar = Calendar(identifier: .gregorian)
        parser.locale = Locale(identifier: "en_US_POSIX")
        parser.timeZone = .current
        parser.dateFormat = "yyyy-MM-dd"
        guard let date = parser.date(from: prefix) else { return raw }
        return date.formatted(date: .abbreviated, time: .omitted)
    }

    private func tripCertificationSummary(_ trip: Trip) -> String {
        let raw = trip.minimumCertificationLevel?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let label = raw.isEmpty ? "—" : DiverProfileCatalogLabels.certificationLevelLabel(for: raw)
        let format = localizationService.localizedString("certWithDives", table: "trips")
        return String(format: format, label, trip.minimumDives ?? 0)
    }

    private func participantFacts(_ participant: Trip.TripParticipant) -> String? {
        var parts: [String] = []
        if let dives = participant.numberOfDives {
            parts.append("\(localizationService.localizedString("numberOfDives", table: "trips")): \(dives)")
        }
        if let day = participant.lastDiveDate, !day.isEmpty {
            parts.append("\(localizationService.localizedString("lastDive", table: "trips")): \(formattedYmd(day))")
        }
        if let canSwim = participant.canSwim {
            parts.append(localizationService.localizedString(canSwim ? "canSwim" : "cannotSwim", table: "trips"))
        }
        if let height = participant.heightCm {
            parts.append("\(localizationService.localizedString("height", table: "trips")): \(height)")
        }
        if let weight = participant.weightKg {
            parts.append("\(localizationService.localizedString("weight", table: "trips")): \(weight)")
        }
        if let courses = participant.requestedCourses, !courses.isEmpty {
            let names = courses.map { courseTitle(id: $0.id, name: $0.name) }.joined(separator: ", ")
            parts.append("\(localizationService.localizedString("selectCourse", table: "trips")): \(names)")
        }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    // Photos Gallery with TabView
                    if !displayedTrip.photos.isEmpty {
                        TabView {
                            ForEach(displayedTrip.photos, id: \.self) { photoURL in
                                AsyncImage(url: URL(string: NetworkService.shared.fullImageURL(from: photoURL) ?? "")) { image in
                                    image
                                        .resizable()
                                        .aspectRatio(contentMode: .fill)
                                } placeholder: {
                                    Rectangle()
                                        .fill(Color.gray.opacity(0.3))
                                        .overlay(
                                            ProgressView()
                                        )
                                }
                                .frame(height: 300)
                                .clipped()
                            }
                        }
                        .frame(height: 300)
                        .tabViewStyle(.page)
                        .padding(.vertical, 8)
                    }
                    
                    VStack(alignment: .leading, spacing: 12) {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(displayedTrip.displayName)
                                .font(.title)
                                .bold()
                            
                            Text(countryHelper.getLocalizedCountryName(displayedTrip.country))
                                .font(.subheadline)
                                .foregroundColor(.secondary)
                            
                            if let region = displayedTrip.region, !region.isEmpty {
                                Text(countryHelper.getLocalizedRegionName(region, countryName: displayedTrip.country))
                                    .font(.subheadline)
                                    .foregroundColor(.secondary)
                            }
                        }
                        
                        Text(displayedTrip.description)
                            .font(.body)
                            .foregroundColor(.secondary)
                        
                        Divider()
                        
                        // Hotel/Yacht Info (prefer free-text labels from API)
                        if displayedTrip.tripType == .daily {
                            let label = displayedTrip.hotelLabel?
                                .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                            let hotelTitle: String? = {
                                if !label.isEmpty { return label }
                                guard let id = displayedTrip.hotelId else { return nil }
                                return viewModel.hotels.first(where: { $0.id == id })?.name ?? id
                            }()
                            if let hotelTitle, !hotelTitle.isEmpty {
                                VStack(alignment: .leading, spacing: 8) {
                                    Text(localizationService.localizedString("hotel", table: "trips"))
                                        .font(.headline)
                                    HStack {
                                        Image(systemName: "bed.double.fill")
                                            .foregroundColor(.blue)
                                        Text("\(localizationService.localizedString("hotel", table: "trips")): \(hotelTitle)")
                                            .font(.subheadline)
                                        Spacer()
                                    }
                                }
                                Divider()
                            }
                        } else if displayedTrip.tripType == .safari {
                            let label = displayedTrip.yachtLabel?
                                .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                            let yachtTitle: String? = {
                                if !label.isEmpty { return label }
                                guard let id = displayedTrip.yachtId else { return nil }
                                return viewModel.yachts.first(where: { $0.id == id })?.name ?? id
                            }()
                            if let yachtTitle, !yachtTitle.isEmpty {
                                VStack(alignment: .leading, spacing: 8) {
                                    Text(localizationService.localizedString("yacht", table: "trips"))
                                        .font(.headline)
                                    HStack {
                                        Image(systemName: "sailboat.fill")
                                            .foregroundColor(.blue)
                                        Text("\(localizationService.localizedString("yacht", table: "trips")): \(yachtTitle)")
                                            .font(.subheadline)
                                        Spacer()
                                    }
                                }
                                Divider()
                            }
                        }
                        
                        // Trip Info
                        VStack(alignment: .leading, spacing: 8) {
                            InfoRow(icon: "calendar", text: "\(displayedTrip.startDate.formatted(date: .abbreviated, time: .omitted)) - \(displayedTrip.endDate.formatted(date: .abbreviated, time: .omitted))")
                            InfoRow(icon: "person.2", text: "\(displayedTrip.availableSpots) \(localizationService.localizedString("of", table: "trips")) \(displayedTrip.totalSpots) \(localizationService.localizedString("spots", table: "trips")) \(localizationService.localizedString("available", table: "trips"))")
                            InfoRow(icon: "checkmark.seal", text: tripCertificationSummary(displayedTrip))
                            
                            if displayedTrip.nitroxAvailable {
                                InfoRow(icon: "air.purifier", text: localizationService.localizedString("nitroxAvailable", table: "trips"))
                            }
                            
                            if displayedTrip.equipmentRentalAvailable {
                                InfoRow(icon: "wrench.and.screwdriver", text: localizationService.localizedString("equipmentRentalAvailable", table: "trips"))
                            }
                        }
                        
                        Divider()
                        
                        // Program
                        if !displayedTrip.program.isEmpty {
                            VStack(alignment: .leading, spacing: 12) {
                                Text(localizationService.localizedString("program", table: "trips"))
                                    .font(.headline)
                                
                                ForEach(displayedTrip.program) { day in
                                    VStack(alignment: .leading, spacing: 8) {
                                        HStack {
                                            Text(day.date, style: .date)
                                                .font(.subheadline)
                                                .bold()
                                            Spacer()
                                        }
                                        
                                        if let description = day.description, !description.isEmpty {
                                            Text(description)
                                                .font(.body)
                                                .foregroundColor(.secondary)
                                                .padding(.bottom, 4)
                                        }
                                        
                                        if !day.activities.isEmpty {
                                            ForEach(day.activities) { activity in
                                                HStack(alignment: .top, spacing: 8) {
                                                    Text(activity.time)
                                                        .font(.caption)
                                                        .foregroundColor(.secondary)
                                                        .frame(width: 50, alignment: .leading)
                                                    VStack(alignment: .leading, spacing: 2) {
                                                        Text(activity.activity)
                                                            .font(.caption)
                                                        if let notes = activity.notes, !notes.isEmpty {
                                                            Text(notes)
                                                                .font(.caption2)
                                                                .foregroundColor(.secondary)
                                                        }
                                                    }
                                                    Spacer()
                                                }
                                                .padding(.vertical, 2)
                                            }
                                        }
                                    }
                                    .padding()
                                    .background(Color.diveBackground)
                                    .cornerRadius(8)
                                }
                            }
                        }
                        
                        Divider()
                        
                        // Price Details
                        VStack(alignment: .leading, spacing: 12) {
                            Text(localizationService.localizedString("priceDetails", table: "trips"))
                                .font(.headline)
                            
                            if displayedTrip.tripType == .daily, let roomPrices = displayedTrip.priceDetails.roomPrices, !roomPrices.isEmpty {
                                Text(localizationService.localizedString("roomPrices", table: "trips"))
                                    .font(.subheadline)
                                    .fontWeight(.semibold)
                                
                                ForEach(roomPrices) { roomPrice in
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text(roomPrice.roomType)
                                            .font(.subheadline)
                                            .fontWeight(.semibold)
                                        HStack {
                                            Text("\(localizationService.localizedString("divingPrice", table: "trips")): \(roomPrice.divingPrice, format: .currency(code: displayedTrip.priceDetails.currency))")
                                            Spacer()
                                            Text("\(localizationService.localizedString("nonDivingPrice", table: "trips")): \(roomPrice.nonDivingPrice, format: .currency(code: displayedTrip.priceDetails.currency))")
                                        }
                                        .font(.caption)
                                        .foregroundColor(.secondary)
                                    }
                                    .padding(.vertical, 4)
                                }
                            } else if displayedTrip.tripType == .safari, let yachtPrices = displayedTrip.priceDetails.yachtPrices, !yachtPrices.isEmpty {
                                Text(localizationService.localizedString("cabinPrices", table: "trips"))
                                    .font(.subheadline)
                                    .fontWeight(.semibold)
                                
                                ForEach(yachtPrices) { yachtPrice in
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text(yachtPrice.cabinType)
                                            .font(.subheadline)
                                            .fontWeight(.semibold)
                                        HStack {
                                            Text("\(localizationService.localizedString("divingPrice", table: "trips")): \(yachtPrice.divingPrice, format: .currency(code: displayedTrip.priceDetails.currency))")
                                            Spacer()
                                            Text("\(localizationService.localizedString("nonDivingPrice", table: "trips")): \(yachtPrice.nonDivingPrice, format: .currency(code: displayedTrip.priceDetails.currency))")
                                        }
                                        .font(.caption)
                                        .foregroundColor(.secondary)
                                    }
                                    .padding(.vertical, 4)
                                }
                            }
                        }
                        
                        Divider()
                        
                        // Additional Expenses
                        if !displayedTrip.additionalExpenses.isEmpty {
                            VStack(alignment: .leading, spacing: 12) {
                                Text(localizationService.localizedString("additionalExpenses", table: "trips"))
                                    .font(.headline)
                                
                                ForEach(displayedTrip.additionalExpenses) { expense in
                                    VStack(alignment: .leading, spacing: 4) {
                                        HStack {
                                            Text(expense.expenseType.displayName)
                                                .font(.subheadline)
                                                .fontWeight(.semibold)
                                            Spacer()
                                            Text("\(expense.cost, format: .currency(code: expense.currency)) / person")
                                                .font(.subheadline)
                                                .fontWeight(.semibold)
                                        }
                                        if !expense.description.isEmpty {
                                            Text(expense.description)
                                                .font(.caption)
                                                .foregroundColor(.secondary)
                                        }
                                    }
                                    .padding(.vertical, 4)
                                }
                            }
                        }
                        
                        // Participants
                        if !displayedTrip.participants.isEmpty {
                            Divider()
                            
                            VStack(alignment: .leading, spacing: 12) {
                                Text(localizationService.localizedString("participants", table: "trips"))
                                    .font(.headline)
                                
                                ForEach(displayedTrip.participants) { participant in
                                    HStack {
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(participant.name)
                                                .font(.subheadline)
                                            if let email = participant.email {
                                                Text(email)
                                                    .font(.caption)
                                                    .foregroundColor(.secondary)
                                            }
                                            if let phone = participant.phoneNumber?.trimmingCharacters(in: .whitespacesAndNewlines),
                                               !phone.isEmpty {
                                                Text(phone)
                                                    .font(.caption)
                                                    .foregroundColor(.secondary)
                                            }
                                            if let cert = participant.certificationLevel?.trimmingCharacters(in: .whitespacesAndNewlines),
                                               !cert.isEmpty {
                                                Text(DiverProfileCatalogLabels.certificationLevelLabel(for: cert))
                                                    .font(.caption)
                                                    .foregroundColor(.secondary)
                                            }
                                            if let lang = participant.instructorLanguage, !lang.isEmpty {
                                                Text(instructorLanguageLabel(lang))
                                                    .font(.caption)
                                                    .foregroundColor(.secondary)
                                            }
                                            if let facts = participantFacts(participant) {
                                                Text(facts)
                                                    .font(.caption)
                                                    .foregroundColor(.secondary)
                                            }
                                        }
                                        Spacer()
                                        if participant.isDiving {
                                            Text(localizationService.localizedString("diving", table: "trips"))
                                                .font(.caption)
                                                .padding(.horizontal, 8)
                                                .padding(.vertical, 4)
                                                .background(Color.divePrimary.opacity(0.2))
                                                .foregroundColor(.divePrimary)
                                                .cornerRadius(4)
                                        } else {
                                            Text(localizationService.localizedString("nonDiving", table: "trips"))
                                                .font(.caption)
                                                .padding(.horizontal, 8)
                                                .padding(.vertical, 4)
                                                .background(Color.gray.opacity(0.2))
                                                .foregroundColor(.secondary)
                                                .cornerRadius(4)
                                        }
                                    }
                                    .padding(.vertical, 4)
                                }
                            }
                        }
                    }
                    .padding()
                }
            }
            .navigationTitle(localizationService.localizedString("tripDetails", table: "trips"))
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    HStack(spacing: 12) {
                        if canOpenTripChat {
                            Button {
                                Task { await openTripGroupChat() }
                            } label: {
                                if openingTripChat {
                                    ProgressView()
                                } else {
                                    Text(localizationService.localizedString("tripGroupChat", table: "trips"))
                                }
                            }
                            .disabled(openingTripChat)
                        }
                        if canManageTrip {
                            Button(localizationService.localizedString("editTrip", table: "trips")) {
                                showEditTrip = true
                            }
                        } else if canRequestSpot {
                            if isFreeTrip {
                                Button(localizationService.localizedString("joinTrip", table: "trips")) {
                                    showJoinConfirm = true
                                }
                                .disabled(displayedTrip.isFullyBooked || joinInProgress)
                            } else {
                                Button(localizationService.localizedString("book", table: "trips")) {
                                    showBooking = true
                                }
                                .disabled(displayedTrip.isFullyBooked)
                            }
                        }
                    }
                }
            }
            .sheet(isPresented: $showEditTrip) {
                CreateTripView(trip: displayedTrip) { saved in
                    displayedTrip = saved
                }
                .environmentObject(AuthenticationService.shared)
                .environmentObject(LocalizationService.shared)
            }
            .sheet(item: $tripChatConversation) { conversation in
                NavigationStack {
                    ChatDetailView(conversation: conversation)
                }
            }
            .confirmationDialog(
                localizationService.localizedString("joinTripConfirmTitle", table: "trips"),
                isPresented: $showJoinConfirm,
                titleVisibility: .visible
            ) {
                Button(localizationService.localizedString("joinTrip", table: "trips")) {
                    Task { await performJoinTrip() }
                }
                Button(localizationService.localizedString("cancel", table: "common"), role: .cancel) {}
            } message: {
                Text(localizationService.localizedString("joinTripConfirmBody", table: "trips"))
            }
            .alert(
                localizationService.localizedString("joinTripSuccessTitle", table: "trips"),
                isPresented: Binding(
                    get: { joinSuccessRatio != nil },
                    set: { if !$0 { joinSuccessRatio = nil; joinChatWarning = nil } }
                )
            ) {
                Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                    joinSuccessRatio = nil
                    joinChatWarning = nil
                }
            } message: {
                Text(joinSuccessMessageBody)
            }
            .alert(
                localizationService.localizedString("joinTripErrorTitle", table: "trips"),
                isPresented: Binding(
                    get: { joinErrorText != nil },
                    set: { if !$0 { joinErrorText = nil } }
                )
            ) {
                Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                    joinErrorText = nil
                }
            } message: {
                Text(joinErrorText ?? "")
            }
            .alert(
                localizationService.localizedString("error", table: "common"),
                isPresented: Binding(
                    get: { tripChatError != nil },
                    set: { if !$0 { tripChatError = nil } }
                )
            ) {
                Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                    tripChatError = nil
                }
            } message: {
                Text(tripChatError ?? "")
            }
            .task {
                await viewModel.loadHotels()
                await viewModel.loadYachts()
                await countryHelper.loadCountries()
                await loadManagedCenters()
            }
            .onValueChange(of: localizationService.currentLanguage) { oldValue, newValue in
                // Reload countries when language changes to update localized names
                Task {
                    await countryHelper.loadCountries()
                }
            }
            .id(localizationService.currentLanguage) // Force view update when language changes
        }
    }

    private func loadManagedCenters() async {
        guard authService.currentUser != nil else { return }
        do {
            let centers = try await NetworkService.shared.listManagedDiveCenters()
            managedCenterIds = Set(centers.map(\.id))
        } catch {
            managedCenterIds = []
        }
    }

    private var joinSuccessMessageBody: String {
        let ratio = joinSuccessRatio ?? ""
        var text = String(
            format: localizationService.localizedString("joinTripSuccessBody", table: "trips"),
            ratio
        )
        if let warn = joinChatWarning, !warn.isEmpty {
            text += "\n\n" + warn
        }
        return text
    }

    private func isAlreadyOnTripConflict(_ error: Error) -> Bool {
        guard NetworkError.isConflict(error) else { return false }
        let detail: String
        if case .serverErrorWithDetail(_, let message) = error as? NetworkError {
            detail = message
        } else {
            detail = error.localizedDescription
        }
        let lower = detail.lowercased()
        return lower.contains("already joined") || lower.contains("already booked")
    }

    private func performJoinTrip() async {
        guard !joinInProgress else { return }
        joinInProgress = true
        joinErrorText = nil
        joinSuccessRatio = nil
        joinChatWarning = nil
        defer { joinInProgress = false }
        do {
            let res = try await viewModel.joinTrip(tripId: displayedTrip.id)
            await finishJoinSuccess(
                booked: res.bookedSpots,
                total: res.totalSpots,
                chatId: res.chatConversationId
            )
        } catch {
            if isAlreadyOnTripConflict(error) {
                await finishJoinAsAlreadyOnTrip()
            } else {
                joinErrorText = NetworkError.userFacingMessage(error)
            }
        }
    }

    private func finishJoinSuccess(booked: Int, total: Int, chatId: String?) async {
        if chatId == nil || chatId?.isEmpty == true {
            joinChatWarning = localizationService.localizedString("tripChatSetupWarning", table: "trips")
        }
        joinSuccessRatio = "\(booked)/\(total)"
        if let refreshed = try? await NetworkService.shared.getTrip(id: displayedTrip.id) {
            displayedTrip = refreshed
        }
    }

    private func finishJoinAsAlreadyOnTrip() async {
        if (try? await NetworkService.shared.getTripChatConversationId(tripId: displayedTrip.id)) == nil {
            joinChatWarning = localizationService.localizedString("tripChatSetupWarning", table: "trips")
        }
        if let refreshed = try? await NetworkService.shared.getTrip(id: displayedTrip.id) {
            displayedTrip = refreshed
            joinSuccessRatio = "\(refreshed.bookedSpots)/\(refreshed.totalSpots)"
        } else {
            joinSuccessRatio = "\(displayedTrip.bookedSpots)/\(displayedTrip.totalSpots)"
        }
    }

    private func openTripGroupChat() async {
        openingTripChat = true
        defer { openingTripChat = false }
        do {
            let conversationId = try await NetworkService.shared.getTripChatConversationId(
                tripId: displayedTrip.id
            )
            let list = try await NetworkService.shared.getChatConversations()
            if let existing = list.first(where: { $0.id == conversationId }) {
                tripChatConversation = existing
            } else {
                tripChatConversation = ChatConversation(
                    id: conversationId,
                    participants: [],
                    diveCenterId: nil,
                    shopId: nil,
                    bookingId: nil,
                    lastMessage: nil,
                    unreadCount: 0,
                    createdAt: Date(),
                    updatedAt: Date(),
                    peerDisplayName: displayedTrip.displayName,
                    topicId: nil,
                    kind: "TRIP_GROUP",
                    tripId: displayedTrip.id,
                    title: displayedTrip.displayName,
                    participantCount: nil
                )
            }
        } catch {
            tripChatError = NetworkError.userFacingMessage(error)
        }
    }
}

struct InfoRow: View {
    let icon: String
    let text: String
    
    var body: some View {
        HStack {
            Image(systemName: icon)
                .foregroundColor(.blue)
                .frame(width: 20)
            Text(text)
                .font(.subheadline)
        }
    }
}
