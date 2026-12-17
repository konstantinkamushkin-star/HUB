//
//  CreateTripView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import PhotosUI

struct CreateTripView: View {
    var trip: Trip? // For editing
    var onTripSaved: ((Trip) -> Void)? = nil // Optional callback when trip is saved
    
    @StateObject private var viewModel = TripViewModel()
    var sharedViewModel: TripViewModel? = nil // Optional shared view model from parent
    @Environment(\.dismiss) var dismiss
    @EnvironmentObject var authService: AuthenticationService
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var countryHelper = CountryLocalizationHelper.shared
    
    // Use shared view model if provided, otherwise use local one
    private var activeViewModel: TripViewModel {
        if let shared = sharedViewModel {
            return shared
        }
        return viewModel
    }
    
    @State private var tripType: Trip.TripType = .daily
    @State private var tripName: String = ""
    @State private var hotelName: String = ""
    @State private var hotelUrl: String = ""
    @State private var yachtName: String = ""
    @State private var yachtUrl: String = ""
    @State private var country: String = ""
    @State private var countries: [Country] = []
    @State private var isLoadingCountries = false
    
    @State private var region: String = ""
    @State private var regions: [Country.Region] = []
    @State private var isLoadingRegions = false
    @State private var regionsLoadError: String? = nil
    @State private var countrySearchText: String = ""
    @State private var regionSearchText: String = ""
    @State private var showCountrySuggestions = false
    @State private var showRegionSuggestions = false
    @FocusState private var isCountryFieldFocused: Bool
    @FocusState private var isRegionFieldFocused: Bool
    
    @State private var startDate = Date()
    @State private var endDate = Date()
    @State private var minimumCertificationLevel: String = "Open Water"
    @State private var minimumDives: Int = 0
    @State private var description: String = ""
    @State private var totalSpots: Int = 10
    @State private var nitroxAvailable: Bool = false
    @State private var equipmentRentalAvailable: Bool = false
    @State private var selectedCourses: Set<String> = []
    @State private var selectedGroupLeaderId: String?
    @State private var selectedPhotos: [PhotosPickerItem] = []
    /// Newly picked images only — never re-upload existing remote URLs on edit.
    @State private var photoImages: [UIImage] = []
    /// Remote photo URLs retained from the trip being edited (or prior save).
    @State private var retainedPhotoUrls: [String] = []
    @State private var programDays: [TripProgramDay] = []
    @State private var additionalExpenses: [Trip.AdditionalExpense] = []
    @State private var priceDetails = Trip.PriceDetails(currency: "USD")
    @State private var participants: [Trip.TripParticipant] = []
    @State private var showRoomPriceForm = false
    @State private var showCabinPriceForm = false
    @State private var showExpenseForm = false
    @State private var showParticipantPicker = false
    @State private var editingRoomPrice: Trip.PriceDetails.RoomPrice?
    @State private var editingCabinPrice: Trip.PriceDetails.YachtPrice?
    @State private var editingExpense: Trip.AdditionalExpense?
    // Flag to prevent reloading data on every view appearance
    // Store in UserDefaults with trip ID as key to persist across view recreations
    private func getHasLoadedInitialData(for tripId: String) -> Bool {
        return UserDefaults.standard.bool(forKey: "hasLoadedInitialData_\(tripId)")
    }
    
    private func setHasLoadedInitialData(_ value: Bool, for tripId: String) {
        UserDefaults.standard.set(value, forKey: "hasLoadedInitialData_\(tripId)")
    }
    @State private var existingRoomsSnapshot: [Trip.PriceDetails.RoomPrice] = []
    @State private var existingCabinsSnapshot: [Trip.PriceDetails.YachtPrice] = []
    @State private var currencySnapshot: String = "USD"
    @State private var totalSpotsSnapshot: Int = 10
    
    @State private var isLoading = false
    @State private var errorMessage: String?
    /// Edit mode: full trip fetch failed — do not load incomplete list stub (would wipe program/expenses on save).
    @State private var tripLoadError: String?
    @State private var isLoadingFullTrip = false
    @State private var managedCenters: [NetworkService.ManagedDiveCenterBrief] = []
    @State private var selectedCenterId: String?
    @State private var isLoadingCenters = true
    @State private var centersError: String?
    @State private var usesPersonalOrganizer = false
    
    var body: some View {
        NavigationStack {
            configuredForm
        }
    }
    
    private var configuredForm: some View {
        let navigationTitle = trip == nil 
            ? localizationService.localizedString("createTrip", table: "trips") 
            : localizationService.localizedString("editTrip", table: "trips")
        
        return formWithBasicModifiers(navigationTitle: navigationTitle)
            .sheet(isPresented: $showRoomPriceForm) {
                RoomPriceFormView(
                    roomPrice: editingRoomPrice, // Pass value instead of binding
                    currency: currencySnapshot, // Use snapshot to prevent view recreation
                    totalSpots: totalSpotsSnapshot, // Use snapshot to prevent view recreation
                    existingRooms: existingRoomsSnapshot,
                    onSave: { newRoomPrice in// Use DispatchQueue to ensure state updates happen after form dismisses
                        DispatchQueue.main.async {
                            if let index = priceDetails.roomPrices?.firstIndex(where: { $0.id == newRoomPrice.id }) {
                                priceDetails.roomPrices?[index] = newRoomPrice} else {
                                if priceDetails.roomPrices == nil {
                                    priceDetails.roomPrices = []
                                }
                                priceDetails.roomPrices?.append(newRoomPrice)}
                            editingRoomPrice = nil
                        }
                    },
                    onCancel: {editingRoomPrice = nil
                        // Don't set showRoomPriceForm = false here, let dismiss() handle it
                    }
                )
                .onDisappear {}
            }
            .onValueChange(of: showRoomPriceForm) { oldValue, newValue in}
            .sheet(isPresented: $showCabinPriceForm) {
                CabinPriceFormView(
                    cabinPrice: editingCabinPrice, // Pass value instead of binding
                    currency: currencySnapshot, // Use snapshot to prevent view recreation
                    totalSpots: totalSpotsSnapshot, // Use snapshot to prevent view recreation
                    existingCabins: existingCabinsSnapshot,
                    onSave: { newCabinPrice in
                        // Use DispatchQueue to ensure state updates happen after form dismisses
                        DispatchQueue.main.async {
                            if let index = priceDetails.yachtPrices?.firstIndex(where: { $0.id == newCabinPrice.id }) {
                                priceDetails.yachtPrices?[index] = newCabinPrice
                            } else {
                                if priceDetails.yachtPrices == nil {
                                    priceDetails.yachtPrices = []
                                }
                                priceDetails.yachtPrices?.append(newCabinPrice)
                            }
                            editingCabinPrice = nil
                        }
                    },
                    onCancel: {
                        editingCabinPrice = nil
                        // Don't set showCabinPriceForm = false here, let dismiss() handle it
                    }
                )
                .onDisappear {}
            }
            .sheet(isPresented: $showExpenseForm) {
                ExpenseFormView(
                    expense: editingExpense,
                    currency: priceDetails.currency,
                    onSave: { newExpense in
                        DispatchQueue.main.async {
                            if let index = additionalExpenses.firstIndex(where: { $0.id == newExpense.id }) {
                                additionalExpenses[index] = newExpense
                            } else {
                                additionalExpenses.append(newExpense)}
                            editingExpense = nil
                        }
                    },
                    onCancel: {
                        editingExpense = nil
                    }
                )
            }
            .sheet(isPresented: $showParticipantPicker) {
                ParticipantPickerView(
                    onSelect: { participant in
                        participants.append(participant)
                    }
                )
            }
            .onValueChange(of: showExpenseForm) { oldValue, newValue in}
            .onValueChange(of: showParticipantPicker) { oldValue, newValue in}
            .onValueChange(of: showCabinPriceForm) { oldValue, newValue in}
    }
    
    private func formWithBasicModifiers(navigationTitle: String) -> some View {
        return mainForm
            .navigationTitle(navigationTitle)
            .scrollDismissesKeyboard(.interactively)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(localizationService.localizedString("cancel", table: "common")) {
                        dismiss()
                    }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(localizationService.localizedString("save", table: "common")) {Task {
                            await saveTrip()
                        }
                    }
                    .disabled(!isFormValid || isLoading || tripLoadError != nil || isLoadingFullTrip)
                }
            }
            .onValueChange(of: localizationService.currentLanguage) { oldValue, newValue in
                Task {
                    if !countries.isEmpty {
                        await loadCountries()
                    }
                    if !country.isEmpty {
                        countrySearchText = countryHelper.getLocalizedCountryName(country)
                        await loadRegions(for: country)
                    }
                }
            }
            .task {
                await loadData()
                await loadFullTripForEditIfNeeded()
            }
            .onDisappear {
                // Clear the flag when view disappears to ensure data is loaded on next open
                if let trip = trip {
                    setHasLoadedInitialData(false, for: trip.id)}
            }
    }
    
    @ViewBuilder
    private var mainForm: some View {
        if let loadErr = tripLoadError, !loadErr.isEmpty {
            VStack(spacing: 16) {
                Text(loadErr)
                    .font(.body)
                    .foregroundColor(.red)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal)
                Button(localizationService.localizedString("retry", table: "common")) {
                    Task { await loadFullTripForEditIfNeeded(force: true) }
                }
                .buttonStyle(.borderedProminent)
                Button(localizationService.localizedString("cancel", table: "common")) {
                    dismiss()
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if isLoadingFullTrip {
            ProgressView()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            Form {
                if let err = errorMessage, !err.isEmpty {
                    Section {
                        Text(err)
                            .font(.caption)
                            .foregroundColor(.red)
                        if err == localizationService.localizedString("pleaseSignIn", table: "errors") {
                            Button(localizationService.localizedString("signIn", table: "auth")) {
                                AuthenticationService.shared.signOut()
                            }
                        }
                    }
                }
                basicInformationSection
                requirementsSection
                descriptionSection
                photosSection
                capacitySection
                coursesSection
                optionsSection
                groupLeaderSection
                priceDetailsSection
                programSection
                additionalExpensesSection
            }
        }
    }

    /// List payload lacks program / expenses / participants — never fall back to it on fetch failure.
    private func loadFullTripForEditIfNeeded(force: Bool = false) async {
        guard let trip = trip else { return }
        if !force && getHasLoadedInitialData(for: trip.id) { return }
        isLoadingFullTrip = true
        tripLoadError = nil
        defer { isLoadingFullTrip = false }
        do {
            let fullTrip = try await NetworkService.shared.getTrip(id: trip.id)
            loadTripData(fullTrip)
            setHasLoadedInitialData(true, for: trip.id)
        } catch {
            tripLoadError = NetworkError.userFacingMessage(error)
            setHasLoadedInitialData(false, for: trip.id)
        }
    }

    private var sortedCountries: [Country] {
        countries.sorted {
            countryHelper.getLocalizedCountryName($0.name)
                .localizedCaseInsensitiveCompare(countryHelper.getLocalizedCountryName($1.name)) == .orderedAscending
        }
    }
    
    private var filteredCountries: [Country] {
        let query = countrySearchText.trimmingCharacters(in: .whitespacesAndNewlines)
        if query.isEmpty { return sortedCountries }
        return sortedCountries.filter { countryObj in
            let localized = countryHelper.getLocalizedCountryName(countryObj.name)
            return localized.localizedCaseInsensitiveContains(query)
                || countryObj.name.localizedCaseInsensitiveContains(query)
        }
    }
    
    private var filteredRegions: [Country.Region] {
        let sorted = regions.sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
        let query = regionSearchText.trimmingCharacters(in: .whitespacesAndNewlines)
        if query.isEmpty { return sorted }
        return sorted.filter { $0.name.localizedCaseInsensitiveContains(query) }
    }
    
    private func selectCountry(_ countryObj: Country) {
        country = countryObj.name
        countrySearchText = countryHelper.getLocalizedCountryName(countryObj.name)
        showCountrySuggestions = false
        isCountryFieldFocused = false
        region = ""
        regionSearchText = ""
        Task { await loadRegions(for: countryObj.name) }
    }
    
    private func commitCountryFromSearch() {
        let query = countrySearchText.trimmingCharacters(in: .whitespacesAndNewlines)
        if query.isEmpty {
            country = ""
            region = ""
            regionSearchText = ""
            regions = []
            regionsLoadError = nil
            return
        }
        if let exact = sortedCountries.first(where: {
            countryHelper.getLocalizedCountryName($0.name).caseInsensitiveCompare(query) == .orderedSame
                || $0.name.caseInsensitiveCompare(query) == .orderedSame
        }) {
            if country != exact.name {
                selectCountry(exact)
            } else {
                countrySearchText = countryHelper.getLocalizedCountryName(exact.name)
            }
            return
        }
        if !country.isEmpty,
           query == countryHelper.getLocalizedCountryName(country) || query.caseInsensitiveCompare(country) == .orderedSame {
            return
        }
        let resolved = countryHelper.resolveStoredCountryName(from: query)
        guard resolved.count >= 2 else {
            country = ""
            region = ""
            regionSearchText = ""
            regions = []
            regionsLoadError = nil
            return
        }
        country = resolved
        countrySearchText = countryHelper.getLocalizedCountryName(resolved)
        Task { await loadRegions(for: resolved) }
    }
    
    private func commitRegionFromSearch() {
        region = regionSearchText.trimmingCharacters(in: .whitespacesAndNewlines)
        showRegionSuggestions = false
    }

    @ViewBuilder
    private var diveCenterPicker: some View {
        if usesPersonalOrganizer {
            EmptyView()
        } else if isLoadingCenters {
            HStack {
                Text(localizationService.localizedString("selectCenter", table: "booking"))
                Spacer()
                ProgressView()
            }
        } else if let centersError, !centersError.isEmpty {
            Text(centersError)
                .font(.caption)
                .foregroundColor(.red)
        } else if managedCenters.isEmpty {
            Text(localizationService.localizedString("noManagedCenters", table: "trips"))
                .foregroundColor(.secondary)
        } else if managedCenters.count == 1, let center = managedCenters.first {
            HStack {
                Text(localizationService.localizedString("selectCenter", table: "booking"))
                Spacer()
                Text(center.name)
                    .foregroundColor(.secondary)
            }
            .onAppear {
                if selectedCenterId == nil {
                    selectedCenterId = center.id
                }
            }
        } else {
            Picker(
                localizationService.localizedString("selectCenter", table: "booking"),
                selection: $selectedCenterId
            ) {
                Text(localizationService.localizedString("none", table: "trips")).tag(Optional<String>.none)
                ForEach(managedCenters) { center in
                    Text(center.name).tag(Optional(center.id))
                }
            }
            .onValueChange(of: selectedCenterId) { _, newValue in
                guard let centerId = newValue else { return }
                Task { await activeViewModel.loadInstructors(diveCenterId: centerId) }
            }
        }
    }
    
    private var basicInformationSection: some View {
        Section(localizationService.localizedString("basicInformation", table: "trips")) {
            diveCenterPicker

            Picker(localizationService.localizedString("tripType", table: "trips"), selection: $tripType) {
                Text(localizationService.localizedString("daily", table: "trips")).tag(Trip.TripType.daily)
                Text(localizationService.localizedString("safari", table: "trips")).tag(Trip.TripType.safari)
            }
            .onValueChange(of: tripType) { oldValue, newValue in
                // Clear hotel/yacht data when trip type changes
                if oldValue != newValue {
                    if newValue == .daily {
                        yachtName = ""
                        yachtUrl = ""
                    } else {
                        hotelName = ""
                        hotelUrl = ""
                    }
                }
            }
            
            TextField(
                localizationService.localizedString("tripName", table: "trips"),
                text: $tripName,
                prompt: Text(localizationService.localizedString("tripNamePlaceholder", table: "trips"))
            )
            
            if isLoadingCountries {
                HStack {
                    Text(localizationService.localizedString("country", table: "trips"))
                    Spacer()
                    ProgressView()
                }
            } else {
                VStack(alignment: .leading, spacing: 4) {
                    TextField(
                        localizationService.localizedString("country", table: "trips"),
                        text: $countrySearchText
                    )
                    .textFieldStyle(.roundedBorder)
                    .focused($isCountryFieldFocused)
                    .onValueChange(of: countrySearchText) { _, newValue in
                        showCountrySuggestions = isCountryFieldFocused
                            && !filteredCountries.isEmpty
                            && !newValue.isEmpty
                    }
                    .onValueChange(of: isCountryFieldFocused) { _, focused in
                        if focused {
                            showCountrySuggestions = !countrySearchText.isEmpty && !filteredCountries.isEmpty
                        } else {
                            commitCountryFromSearch()
                            showCountrySuggestions = false
                        }
                    }
                    .onSubmit {
                        commitCountryFromSearch()
                        showCountrySuggestions = false
                        isCountryFieldFocused = false
                    }
                    
                    if showCountrySuggestions && !filteredCountries.isEmpty {
                        ScrollView {
                            VStack(alignment: .leading, spacing: 0) {
                                ForEach(filteredCountries.prefix(12), id: \.name) { countryObj in
                                    Button {
                                        selectCountry(countryObj)
                                    } label: {
                                        HStack {
                                            Text(countryHelper.getLocalizedCountryName(countryObj.name))
                                                .foregroundColor(.primary)
                                            Spacer()
                                        }
                                        .padding(.vertical, 8)
                                        .padding(.horizontal, 12)
                                    }
                                    .buttonStyle(.plain)
                                    if countryObj.name != filteredCountries.prefix(12).last?.name {
                                        Divider()
                                    }
                                }
                            }
                        }
                        .frame(maxHeight: 220)
                        .background(Color(.systemBackground))
                        .cornerRadius(8)
                        .overlay(
                            RoundedRectangle(cornerRadius: 8)
                                .stroke(Color(.separator), lineWidth: 1)
                        )
                    }
                }
            }
            
            VStack(alignment: .leading, spacing: 4) {
                    TextField(
                        localizationService.localizedString("region", table: "trips"),
                        text: $regionSearchText
                    )
                    .textFieldStyle(.roundedBorder)
                    .focused($isRegionFieldFocused)
                    .onValueChange(of: regionSearchText) { _, newValue in
                        region = newValue.trimmingCharacters(in: .whitespacesAndNewlines)
                        showRegionSuggestions = isRegionFieldFocused
                            && !newValue.isEmpty
                            && !filteredRegions.isEmpty
                    }
                    .onValueChange(of: isRegionFieldFocused) { _, focused in
                        if !focused {
                            commitRegionFromSearch()
                            showRegionSuggestions = false
                        }
                    }
                    .onSubmit {
                        commitRegionFromSearch()
                        showRegionSuggestions = false
                        isRegionFieldFocused = false
                    }
                    
                    if isLoadingRegions {
                        ProgressView()
                            .frame(maxWidth: .infinity)
                    } else if let regionsLoadError, !regionsLoadError.isEmpty {
                        Text(regionsLoadError)
                            .font(.caption)
                            .foregroundColor(.red)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    
                    if showRegionSuggestions && !filteredRegions.isEmpty {
                        ScrollView {
                            VStack(alignment: .leading, spacing: 0) {
                                ForEach(filteredRegions.prefix(12), id: \.name) { regionObj in
                                    Button {
                                        region = regionObj.name
                                        regionSearchText = regionObj.name
                                        showRegionSuggestions = false
                                        isRegionFieldFocused = false
                                    } label: {
                                        HStack {
                                            Text(countryHelper.getLocalizedRegionName(regionObj.name, countryName: country))
                                                .foregroundColor(.primary)
                                            Spacer()
                                        }
                                        .padding(.vertical, 8)
                                        .padding(.horizontal, 12)
                                    }
                                    .buttonStyle(.plain)
                                    if regionObj.name != filteredRegions.prefix(12).last?.name {
                                        Divider()
                                    }
                                }
                            }
                        }
                        .frame(maxHeight: 180)
                        .background(Color(.systemBackground))
                        .cornerRadius(8)
                        .overlay(
                            RoundedRectangle(cornerRadius: 8)
                                .stroke(Color(.separator), lineWidth: 1)
                        )
                    }
                    
                    Text(localizationService.localizedString("regionCustomHint", table: "trips"))
                        .font(.caption)
                        .foregroundColor(.secondary)
            }
            
            DatePicker(localizationService.localizedString("startDate", table: "trips"), selection: $startDate, displayedComponents: .date)
            DatePicker(localizationService.localizedString("endDate", table: "trips"), selection: $endDate, displayedComponents: .date)
            
            if tripType == .daily {
                if let err = activeViewModel.hotelsLoadError, !err.isEmpty {
                    Text(err)
                        .foregroundColor(.red)
                        .font(.footnote)
                }
                TextField(
                    usesPersonalOrganizer ? localizationService.localizedString("hotel", table: "trips") : "ui_trips_hotel_name_required".localized,
                    text: $hotelName
                )
                TextField("ui_trips_hotel_link_optional".localized, text: $hotelUrl)
                    .keyboardType(.URL)
                    .autocapitalization(.none)
            } else {
                if let err = activeViewModel.yachtsLoadError, !err.isEmpty {
                    Text(err)
                        .foregroundColor(.red)
                        .font(.footnote)
                }
                TextField(
                    usesPersonalOrganizer ? localizationService.localizedString("yacht", table: "trips") : "ui_trips_yacht_name_required".localized,
                    text: $yachtName
                )
                TextField("ui_trips_yacht_link_optional".localized, text: $yachtUrl)
                    .keyboardType(.URL)
                    .autocapitalization(.none)
            }
        }
    }
    
    private var certificationChoices: [String] {
        let known = ["Open Water", "Advanced Open Water", "Rescue Diver", "Divemaster"]
        let current = minimumCertificationLevel.trimmingCharacters(in: .whitespacesAndNewlines)
        if current.isEmpty || known.contains(current) { return known }
        return known + [current]
    }

    private var requirementsSection: some View {
        Section(localizationService.localizedString("requirements", table: "trips")) {
            Picker(localizationService.localizedString("minimumCertification", table: "trips"), selection: $minimumCertificationLevel) {
                ForEach(certificationChoices, id: \.self) { level in
                    Text(DiverProfileCatalogLabels.certificationLevelLabel(for: level)).tag(level)
                }
            }
            Stepper("\(localizationService.localizedString("minimumDives", table: "trips")): \(minimumDives)", value: $minimumDives, in: 0...1000)
        }
    }
    
    private var descriptionSection: some View {
        Section(localizationService.localizedString("description", table: "trips")) {
            TextEditor(text: $description)
                .frame(height: 100)
        }
    }
    
    private var photosSection: some View {
        Section(localizationService.localizedString("photos", table: "trips")) {
            PhotosPicker(selection: $selectedPhotos, maxSelectionCount: 10, matching: .images) {
                Label(localizationService.localizedString("addPhotos", table: "trips"), systemImage: "photo")
            }
            .buttonStyle(.plain)
            .onValueChange(of: selectedPhotos) { oldValue, newItems in
                Task {
                    // Picker only contributes *new* uploads; keep retainedPhotoUrls intact.
                    var loaded: [UIImage] = []
                    for item in newItems {
                        if let data = try? await item.loadTransferable(type: Data.self),
                           let image = UIImage(data: data) {
                            loaded.append(image)
                        }
                    }
                    await MainActor.run { photoImages = loaded }
                }
            }

            if !retainedPhotoUrls.isEmpty || !photoImages.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack {
                        ForEach(Array(retainedPhotoUrls.enumerated()), id: \.offset) { index, urlString in
                            ZStack(alignment: .topTrailing) {
                                AsyncImage(url: URL(string: NetworkService.shared.fullImageURL(from: urlString) ?? urlString)) { phase in
                                    switch phase {
                                    case .success(let image):
                                        image.resizable().aspectRatio(contentMode: .fill)
                                    default:
                                        Color.gray.opacity(0.2)
                                    }
                                }
                                .frame(width: 100, height: 100)
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                                Button {
                                    retainedPhotoUrls.remove(at: index)
                                } label: {
                                    Image(systemName: "xmark.circle.fill")
                                        .symbolRenderingMode(.palette)
                                        .foregroundStyle(.white, Color.black.opacity(0.55))
                                }
                                .offset(x: 4, y: -4)
                            }
                        }
                        ForEach(Array(photoImages.enumerated()), id: \.offset) { index, image in
                            ZStack(alignment: .topTrailing) {
                                Image(uiImage: image)
                                    .resizable()
                                    .aspectRatio(contentMode: .fill)
                                    .frame(width: 100, height: 100)
                                    .clipShape(RoundedRectangle(cornerRadius: 8))
                                Button {
                                    photoImages.remove(at: index)
                                } label: {
                                    Image(systemName: "xmark.circle.fill")
                                        .symbolRenderingMode(.palette)
                                        .foregroundStyle(.white, Color.black.opacity(0.55))
                                }
                                .offset(x: 4, y: -4)
                            }
                        }
                    }
                }
            }
        }
    }
    
    private var capacitySection: some View {
        Section(localizationService.localizedString("capacity", table: "trips")) {
            Stepper("\(localizationService.localizedString("totalSpots", table: "trips")): \(totalSpots)", value: $totalSpots, in: 1...100)
            
            if !participants.isEmpty {
                ForEach(participants) { participant in
                    HStack {
                        Text(participant.name)
                        Spacer()
                        Text(participant.isDiving ? localizationService.localizedString("diving", table: "trips") : localizationService.localizedString("nonDiving", table: "trips"))
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                }
            }
            
            Button(localizationService.localizedString("addKnownParticipant", table: "trips")) {showParticipantPicker = true}
            .buttonStyle(.plain)
        }
    }
    
    private var coursesSection: some View {
        Section(localizationService.localizedString("courses", table: "trips")) {
            if let err = activeViewModel.coursesLoadError, !err.isEmpty {
                Text(err)
                    .foregroundColor(.red)
                    .font(.footnote)
            } else if activeViewModel.courses.isEmpty {
                Text(localizationService.localizedString("noCoursesAvailable", table: "trips"))
                    .foregroundColor(.secondary)
            } else {
                ForEach(activeViewModel.courses) { course in
                    Toggle(course.name, isOn: Binding(
                        get: { selectedCourses.contains(course.id) },
                        set: { isOn in
                            if isOn {
                                selectedCourses.insert(course.id)
                            } else {
                                selectedCourses.remove(course.id)
                            }
                        }
                    ))
                }
            }
        }
    }
    
    private var optionsSection: some View {
        Section(localizationService.localizedString("options", table: "trips")) {
            Toggle(localizationService.localizedString("nitroxAvailable", table: "trips"), isOn: $nitroxAvailable)
            Toggle(localizationService.localizedString("equipmentRentalAvailable", table: "trips"), isOn: $equipmentRentalAvailable)
        }
    }
    
    @ViewBuilder
    private var groupLeaderSection: some View {
        if let user = authService.currentUser, user.role == .diveCenterAdmin {
            Section(localizationService.localizedString("groupLeader", table: "trips")) {
                if let err = activeViewModel.instructorsLoadError, !err.isEmpty {
                    Text(err)
                        .foregroundColor(.red)
                        .font(.footnote)
                } else if activeViewModel.instructors.isEmpty {
                    Text(localizationService.localizedString("noInstructorsAvailable", table: "trips"))
                        .foregroundColor(.secondary)
                } else {
                    Picker(localizationService.localizedString("groupLeader", table: "trips"), selection: $selectedGroupLeaderId) {
                        Text(localizationService.localizedString("none", table: "trips")).tag(nil as String?)
                        ForEach(activeViewModel.instructors) { instructor in
                            Text(instructor.name).tag(instructor.id as String?)
                        }
                    }
                }
            }
        }
    }
    
    private var currencyChoices: [String] {
        let known = ["USD", "EUR", "RUB"]
        let current = priceDetails.currency.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        if current.isEmpty || known.contains(current) { return known }
        return known + [current]
    }

    private var priceDetailsSection: some View {
        Section(localizationService.localizedString("priceDetails", table: "trips")) {
            Picker(localizationService.localizedString("currency", table: "trips"), selection: Binding(
                get: { priceDetails.currency.trimmingCharacters(in: .whitespacesAndNewlines).uppercased() },
                set: { priceDetails.currency = $0 }
            )) {
                ForEach(currencyChoices, id: \.self) { code in
                    Text(code).tag(code)
                }
            }
            if tripType == .daily {
                // Room prices section
                if let roomPrices = priceDetails.roomPrices, !roomPrices.isEmpty {
                    ForEach(roomPrices) { roomPrice in
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                Text(roomPrice.roomType)
                                    .font(.headline)
                                Spacer()
                                Button(action: {
                                    editingRoomPrice = roomPrice
                                    existingRoomsSnapshot = priceDetails.roomPrices ?? []
                                    currencySnapshot = priceDetails.currency
                                    totalSpotsSnapshot = totalSpots
                                    showRoomPriceForm = true
                                }) {
                                    Image(systemName: "pencil")
                                }
                                Button(action: {
                                    if let index = priceDetails.roomPrices?.firstIndex(where: { $0.id == roomPrice.id }) {
                                        priceDetails.roomPrices?.remove(at: index)
                                    }
                                }) {
                                    Image(systemName: "trash")
                                        .foregroundColor(.red)
                                }
                            }
                            Text("\(localizationService.localizedString("quantity", table: "trips")): \(roomPrice.roomCount)")
                            Text("\(localizationService.localizedString("divingPrice", table: "trips")): \(roomPrice.divingPrice, format: .currency(code: priceDetails.currency))")
                            Text("\(localizationService.localizedString("nonDivingPrice", table: "trips")): \(roomPrice.nonDivingPrice, format: .currency(code: priceDetails.currency))")
                        }
                        .padding(.vertical, 4)
                    }
                }
                
                Button(action: {editingRoomPrice = nil
                    existingRoomsSnapshot = priceDetails.roomPrices ?? []
                    currencySnapshot = priceDetails.currency
                    totalSpotsSnapshot = totalSpots
                    showRoomPriceForm = true}) {
                    HStack {
                        Image(systemName: "plus.circle.fill")
                        Text(localizationService.localizedString("addRoomPrice", table: "trips"))
                    }
                }
                .buttonStyle(.plain)
                
                // Validation message
                if let totalRooms = priceDetails.roomPrices?.reduce(0, { $0 + $1.roomCount }), totalRooms > totalSpots {
                    Text("⚠️ \(localizationService.localizedString("totalRoomsExceedSpots", table: "trips")): \(totalRooms) > \(totalSpots)")
                        .font(.caption)
                        .foregroundColor(.red)
                }
            } else {
                // Yacht prices section
                if let yachtPrices = priceDetails.yachtPrices, !yachtPrices.isEmpty {
                    ForEach(yachtPrices) { yachtPrice in
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                Text(yachtPrice.cabinType)
                                    .font(.headline)
                                Spacer()
                                Button(action: {
                                    editingCabinPrice = yachtPrice
                                    existingCabinsSnapshot = priceDetails.yachtPrices ?? []
                                    currencySnapshot = priceDetails.currency
                                    totalSpotsSnapshot = totalSpots
                                    showCabinPriceForm = true
                                }) {
                                    Image(systemName: "pencil")
                                }
                                Button(action: {
                                    if let index = priceDetails.yachtPrices?.firstIndex(where: { $0.id == yachtPrice.id }) {
                                        priceDetails.yachtPrices?.remove(at: index)
                                    }
                                }) {
                                    Image(systemName: "trash")
                                        .foregroundColor(.red)
                                }
                            }
                            Text("\(localizationService.localizedString("quantity", table: "trips")): \(yachtPrice.cabinCount)")
                            Text("\(localizationService.localizedString("divingPrice", table: "trips")): \(yachtPrice.divingPrice, format: .currency(code: priceDetails.currency))")
                            Text("\(localizationService.localizedString("nonDivingPrice", table: "trips")): \(yachtPrice.nonDivingPrice, format: .currency(code: priceDetails.currency))")
                        }
                        .padding(.vertical, 4)
                    }
                }
                
                Button(action: {
                    editingCabinPrice = nil
                    existingCabinsSnapshot = priceDetails.yachtPrices ?? []
                    currencySnapshot = priceDetails.currency
                    totalSpotsSnapshot = totalSpots
                    showCabinPriceForm = true
                }) {
                    HStack {
                        Image(systemName: "plus.circle.fill")
                        Text(localizationService.localizedString("addCabinPrice", table: "trips"))
                    }
                }
                
                // Validation message
                if let totalCabins = priceDetails.yachtPrices?.reduce(0, { $0 + $1.cabinCount }), totalCabins > totalSpots {
                    Text("⚠️ \(localizationService.localizedString("totalCabinsExceedSpots", table: "trips")): \(totalCabins) > \(totalSpots)")
                        .font(.caption)
                        .foregroundColor(.red)
                }
            }
        }
    }
    
    @State private var showDayForm = false
    @State private var editingDay: TripProgramDay?
    
    private var programSection: some View {
        Section(localizationService.localizedString("program", table: "trips")) {
            ForEach(programDays) { day in
                Button(action: {
                    editingDay = day
                    showDayForm = true
                }) {
                    VStack(alignment: .leading) {
                        Text(day.date, style: .date)
                            .font(.headline)
                            .foregroundColor(.primary)
                        if let description = day.description, !description.isEmpty {
                            Text(description)
                                .font(.caption)
                                .foregroundColor(.secondary)
                                .lineLimit(2)
                        } else if day.activities.isEmpty {
                            Text("1 \(localizationService.localizedString("day", table: "common"))")
                                .font(.caption)
                                .foregroundColor(.secondary)
                        } else {
                            Text("\(day.activities.count) \(localizationService.localizedString("activities", table: "trips"))")
                                .font(.caption)
                                .foregroundColor(.secondary)
                        }
                    }
                }
                .buttonStyle(.plain)
            }
            
            Button(localizationService.localizedString("addDay", table: "trips")) {
                // Create new empty day
                let newDay = TripProgramDay(
                    id: UUID().uuidString,
                    date: programDays.isEmpty ? startDate : (programDays.last?.date.addingTimeInterval(86400) ?? startDate),
                    activities: [],
                    description: nil
                )
                editingDay = newDay
                showDayForm = true
            }
            .buttonStyle(.plain)
        }
        .sheet(isPresented: $showDayForm) {
            if let day = editingDay {
                NavigationView {
                    TripProgramDayFormView(
                        day: Binding(
                            get: { day },
                            set: { updatedDay in
                                editingDay = updatedDay
                            }
                        ),
                        onSave: { savedDay in
                            if let index = programDays.firstIndex(where: { $0.id == savedDay.id }) {
                                programDays[index] = savedDay
                            } else {
                                programDays.append(savedDay)
                            }
                            editingDay = nil
                            showDayForm = false
                        },
                        onCancel: {
                            editingDay = nil
                            showDayForm = false
                        }
                    )
                }
            }
        }
    }
    
    private var additionalExpensesSection: some View {
        Section(localizationService.localizedString("additionalExpenses", table: "trips")) {
            ForEach(additionalExpenses) { expense in
                HStack {
                    VStack(alignment: .leading) {
                        Text(expense.expenseType.displayName)
                            .font(.headline)
                        Text(expense.description)
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                    Spacer()
                    Text("\(expense.cost, format: .currency(code: expense.currency)) / person")
                }
                .onTapGesture {
                    editingExpense = expense
                    showExpenseForm = true
                }
            }
            .onDelete { indexSet in
                additionalExpenses.remove(atOffsets: indexSet)
            }
            
            Button(localizationService.localizedString("addExpense", table: "trips")) {editingExpense = nil
                showExpenseForm = true}
            .buttonStyle(.plain)
        }
    }
    
    private var isFormValid: Bool {
        let regionValue = regionSearchText.trimmingCharacters(in: .whitespacesAndNewlines)
        let countryValue = country.isEmpty
            ? countryHelper.resolveStoredCountryName(from: countrySearchText)
            : country
        let hasOrganizer = usesPersonalOrganizer || selectedCenterId != nil
        let nameValue = tripName.trimmingCharacters(in: .whitespacesAndNewlines)
        return hasOrganizer
            && nameValue.count >= 2
            && countryValue.count >= 2
            && regionValue.count >= 2
            && endDate >= startDate
    }
    
    private func loadData() async {
        if authService.currentUser?.hasActiveProSubscription == true {
            usesPersonalOrganizer = true
        }
        await loadManagedCenters()
        await activeViewModel.loadHotels()
        await activeViewModel.loadYachts()
        await activeViewModel.loadCourses()

        if let centerId = selectedCenterId {
            await activeViewModel.loadInstructors(diveCenterId: centerId)
        }

        await loadCountries()

        if !country.isEmpty {
            await loadRegions(for: country)
        }
    }

    private func loadManagedCenters() async {
        isLoadingCenters = true
        centersError = nil
        defer { isLoadingCenters = false }

        do {
            let centers = try await NetworkService.shared.listManagedDiveCenters()
            managedCenters = centers
            if let user = authService.currentUser,
               user.hasActiveProSubscription,
               centers.isEmpty {
                usesPersonalOrganizer = true
                centersError = nil
            } else if centers.isEmpty {
                usesPersonalOrganizer = false
                centersError = localizationService.localizedString("noManagedCenters", table: "trips")
                selectedCenterId = nil
            } else {
                usesPersonalOrganizer = false
                centersError = nil
                if selectedCenterId == nil {
                    if let existingTrip = trip {
                        selectedCenterId = centers.first(where: { $0.id == existingTrip.organizerId })?.id
                            ?? centers.first?.id
                    } else if let currentUser = authService.currentUser {
                        selectedCenterId = currentUser.diveCenterId.flatMap { userCenterId in
                            centers.first(where: { $0.id == userCenterId })?.id
                        } ?? centers.first?.id
                    } else {
                        selectedCenterId = centers.first?.id
                    }
                }
            }
            if let centerId = selectedCenterId, !usesPersonalOrganizer {
                await activeViewModel.loadInstructors(diveCenterId: centerId)
            }
        } catch {
            if let user = authService.currentUser,
               user.hasActiveProSubscription {
                usesPersonalOrganizer = true
                managedCenters = []
                centersError = nil
                selectedCenterId = nil
            } else {
                usesPersonalOrganizer = false
                centersError = NetworkError.userFacingMessage(error)
                managedCenters = []
                selectedCenterId = nil
            }
        }
    }
    
    private func loadCountries() async {
        isLoadingCountries = true
        await countryHelper.loadCountries()
        let names = Array(
            Set(
                countryHelper.countryNames
                    + countryHelper.diveCenterCountryNames
                    + CountryLocalizationHelper.fallbackCountryNames()
            )
        )
        .filter { !$0.isEmpty }
        .sorted()
        countries = names.map { Country(id: $0, name: $0) }
        isLoadingCountries = false
    }
    
    private func loadRegions(for countryName: String) async {
        isLoadingRegions = true
        regionsLoadError = nil
        defer { isLoadingRegions = false }
        
        do {
            let apiNames = try await NetworkService.shared.getRegionsFromDiveSites(country: countryName)
            if !apiNames.isEmpty {
                regions = apiNames.map { Country.Region(name: $0, localizedNames: [:]) }
                return
            }
        } catch {
            // Fall through to dive-sites list; surface only if that also fails.
            regionsLoadError = NetworkError.userFacingMessage(error)
        }
        
        do {
            regions = try await loadRegionsFromDiveSitesList(countryName: countryName)
            regionsLoadError = nil
        } catch {
            regions = []
            regionsLoadError = NetworkError.userFacingMessage(error)
        }
    }
    
    private func regionName(from site: DiveSite) -> String? {
        guard let address = site.location.address else { return nil }
        let parts = address
            .split(separator: ",")
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        guard parts.count >= 2 else { return nil }
        let regionName = parts[0]
        return regionName.isEmpty ? nil : regionName
    }
    
    private func loadRegionsFromDiveSitesList(countryName: String) async throws -> [Country.Region] {
        do {
            var filters = DiveSiteFilters()
            filters.country = countryName
            let sites = try await NetworkService.shared.getDiveSites(filters: filters, page: 1, limit: 400)
            let names = Array(Set(sites.compactMap { regionName(from: $0) })).sorted()
            if !names.isEmpty {
                return names.map { Country.Region(name: $0, localizedNames: [:]) }
            }
        } catch {
            // Try popular sites next; rethrow only if that path also fails.
        }
        
        let sites = try await NetworkService.shared.getPopularDiveSites(country: countryName, limit: 400)
        let names = Array(Set(sites.compactMap { regionName(from: $0) })).sorted()
        return names.map { Country.Region(name: $0, localizedNames: [:]) }
    }
    
    private func loadTripData(_ trip: Trip) {
        tripType = trip.tripType
        tripName = trip.name
        // Prefer free-text labels (server source of truth); fall back to legacy ids.
        if tripType == .daily {
            if let label = trip.hotelLabel?.trimmingCharacters(in: .whitespacesAndNewlines),
               !label.isEmpty {
                hotelName = label
            } else if let hotelId = trip.hotelId {
                if let hotel = activeViewModel.hotels.first(where: { $0.id == hotelId }) {
                    hotelName = hotel.name
                } else {
                    hotelName = hotelId
                }
            }
        } else {
            if let label = trip.yachtLabel?.trimmingCharacters(in: .whitespacesAndNewlines),
               !label.isEmpty {
                yachtName = label
            } else if let yachtId = trip.yachtId {
                if let yacht = activeViewModel.yachts.first(where: { $0.id == yachtId }) {
                    yachtName = yacht.name
                } else {
                    yachtName = yachtId
                }
            }
        }
        country = trip.country
        countrySearchText = countryHelper.getLocalizedCountryName(trip.country)
        region = trip.region ?? ""
        regionSearchText = trip.region ?? ""
        Task {
            await loadRegions(for: trip.country)
        }
        startDate = trip.startDate
        endDate = trip.endDate
        minimumCertificationLevel = trip.minimumCertificationLevel ?? "Open Water"
        minimumDives = trip.minimumDives ?? 0
        description = trip.description
        totalSpots = trip.totalSpots
        nitroxAvailable = trip.nitroxAvailable
        equipmentRentalAvailable = trip.equipmentRentalAvailable
        selectedCourses = Set(trip.availableCourses)
        selectedGroupLeaderId = trip.groupLeaderId
        
        // Only overwrite if we haven't loaded initial data yet
        // This prevents losing user's edits when view reloads
        // IMPORTANT: Always check hasLoadedInitialData first - if it's true, never overwrite
        // This prevents losing user's edits when view is recreated
        let hasLoaded = getHasLoadedInitialData(for: trip.id)
        if !hasLoaded {
            participants = trip.participants
            priceDetails = trip.priceDetails
            additionalExpenses = trip.additionalExpenses
            programDays = trip.program.map { day in
                TripProgramDay(
                    id: day.id,
                    date: day.date,
                    activities: day.activities.map { activity in
                        TripProgramDay.ProgramActivity(
                            id: activity.id,
                            time: activity.time,
                            activity: activity.activity,
                            diveSiteId: activity.diveSiteId,
                            diveCenterId: activity.diveCenterId,
                            notes: activity.notes
                        )
                    },
                    description: day.description
                )
            }
            // Keep existing remote URLs; only newly picked images go into photoImages.
            retainedPhotoUrls = trip.photos
            photoImages = []
            selectedPhotos = []
        }
    }
    
    private func saveTrip() async {
        guard let user = authService.currentUser else {
            errorMessage = localizationService.localizedString("pleaseSignIn", table: "errors")
            return
        }
        
        commitCountryFromSearch()
        commitRegionFromSearch()

        let organizerType: Trip.OrganizerType
        let organizerId: String

        if usesPersonalOrganizer {
            organizerType = .user
            organizerId = user.id
        } else {
            guard let centerId = selectedCenterId else {
                errorMessage = localizationService.localizedString("selectCenterRequired", table: "trips")
                return
            }
            organizerType = .diveCenter
            organizerId = centerId
        }

        let savedCountry = country.isEmpty
            ? countryHelper.resolveStoredCountryName(from: countrySearchText)
            : country
        let savedRegion = regionSearchText.trimmingCharacters(in: .whitespacesAndNewlines)
        
        isLoading = true
        errorMessage = nil
        
        // Determine hotelId/yachtId - will be resolved in updateTrip based on tripType
        // For editing, pass hotelName/yachtName as hotelId/yachtId, updateTrip will resolve to actual IDs
        // IMPORTANT: When tripType changes, we must clear the opposite type's ID
        let finalHotelId: String?
        let finalYachtId: String?
        
        if tripType == .daily {
            finalHotelId = !hotelName.isEmpty ? hotelName : nil
            finalYachtId = nil // Clear yachtId when type is daily
        } else {
            finalHotelId = nil // Clear hotelId when type is safari
            finalYachtId = !yachtName.isEmpty ? yachtName : nil
        }
        
        let finalRegion = savedRegion
        let finalBookedSpots: Int
        if let existingTrip = trip {
            // When editing, preserve existing booked spots (they come from actual bookings)
            // But if we have new participants added, we might want to add them
            // For now, keep existing booked spots
            finalBookedSpots = existingTrip.bookedSpots
        } else {
            // New trip: count participants
            finalBookedSpots = participants.count
        }
        
        // Retained remote URLs + uploads of newly picked images only (no re-upload/append of existing).
        var finalPhotos: [String] = retainedPhotoUrls
        
        if !photoImages.isEmpty {
            var uploadedPhotoUrls: [String] = []
            for image in photoImages {
                guard let imageData = image.jpegData(compressionQuality: 0.8), !imageData.isEmpty else {
                    errorMessage = localizationService.localizedString("tripPhotoUploadFailed", table: "trips")
                    isLoading = false
                    return
                }
                do {
                    let photoUrl = try await NetworkService.shared.uploadImage(imageData: imageData)
                    uploadedPhotoUrls.append(photoUrl)
                } catch {
                    errorMessage = NetworkError.userFacingMessage(error)
                    isLoading = false
                    return
                }
            }
            finalPhotos = finalPhotos + uploadedPhotoUrls
        }
        let tripToSave = Trip(
            id: trip?.id ?? UUID().uuidString,
            organizerId: organizerId,
            organizerType: organizerType,
            tripType: tripType,
            name: tripName.trimmingCharacters(in: .whitespacesAndNewlines),
            hotelId: finalHotelId,
            yachtId: finalYachtId,
            country: savedCountry,
            region: finalRegion,
            startDate: startDate,
            endDate: endDate,
            minimumCertificationLevel: minimumCertificationLevel.isEmpty ? nil : minimumCertificationLevel,
            minimumDives: minimumDives == 0 ? nil : minimumDives,
            description: description,
            photos: finalPhotos,
            totalSpots: totalSpots,
            bookedSpots: finalBookedSpots,
            participants: participants, // Always use current participants, not old ones
            availableCourses: Array(selectedCourses),
            nitroxAvailable: nitroxAvailable,
            groupLeaderId: selectedGroupLeaderId,
            program: programDays.map { day in
                Trip.TripProgramDay(
                    id: day.id,
                    date: day.date,
                    activities: day.activities.map { activity in
                        Trip.TripProgramDay.ProgramActivity(
                            id: activity.id,
                            time: activity.time,
                            activity: activity.activity,
                            diveSiteId: activity.diveSiteId,
                            diveCenterId: activity.diveCenterId,
                            notes: activity.notes
                        )
                    },
                    description: day.description
                )
            },
            additionalExpenses: additionalExpenses, // Always use current expenses
            equipmentRentalAvailable: equipmentRentalAvailable,
            priceDetails: priceDetails, // Always use current price details
            createdAt: trip?.createdAt ?? Date(),
            updatedAt: Date()
        )
        do {
            let savedTrip: Trip
            if trip == nil {
                savedTrip = try await activeViewModel.createTrip(
                    tripToSave,
                    hotelName: tripType == .daily ? hotelName : nil,
                    hotelUrl: tripType == .daily ? (hotelUrl.isEmpty ? nil : hotelUrl) : nil,
                    yachtName: tripType == .safari ? yachtName : nil,
                    yachtUrl: tripType == .safari ? (yachtUrl.isEmpty ? nil : yachtUrl) : nil
                )} else {savedTrip = try await activeViewModel.updateTrip(
                    tripToSave,
                    hotelName: tripType == .daily ? hotelName : nil,
                    hotelUrl: tripType == .daily ? (hotelUrl.isEmpty ? nil : hotelUrl) : nil,
                    yachtName: tripType == .safari ? yachtName : nil,
                    yachtUrl: tripType == .safari ? (yachtUrl.isEmpty ? nil : yachtUrl) : nil
                )}
            
            // Call callback if provided
            onTripSaved?(savedTrip)
            
            dismiss()
        } catch {
            let detail = error.localizedDescription.lowercased()
            let L = LocalizationService.shared
            if detail.contains("hotelname is required") || detail.contains("hotelid is required") {
                errorMessage = L.localizedString("tripHotelNameRequired", table: "trips")
            } else if detail.contains("yachtname is required") || detail.contains("yachtid is required") {
                errorMessage = L.localizedString("tripYachtNameRequired", table: "trips")
            } else if detail.contains("hotel not found") {
                errorMessage = L.localizedString("tripHotelNotFound", table: "trips")
            } else if detail.contains("yacht not found") {
                errorMessage = L.localizedString("tripYachtNotFound", table: "trips")
            } else {
                errorMessage = NetworkError.userFacingMessage(error)
            }
        }
        
        isLoading = false}
}

// Helper struct for program day editing
struct TripProgramDay: Identifiable {
    let id: String
    var date: Date
    var activities: [ProgramActivity]
    var description: String?
    
    struct ProgramActivity: Identifiable {
        let id: String
        var time: String
        var activity: String
        var diveSiteId: String?
        var diveCenterId: String?
        var notes: String?
    }
}

struct TripProgramDayFormView: View {
    @Binding var day: TripProgramDay
    let onSave: (TripProgramDay) -> Void
    let onCancel: () -> Void
    @Environment(\.dismiss) var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @State private var editedDay: TripProgramDay
    
    init(day: Binding<TripProgramDay>, onSave: @escaping (TripProgramDay) -> Void, onCancel: @escaping () -> Void) {
        self._day = day
        self.onSave = onSave
        self.onCancel = onCancel
        _editedDay = State(initialValue: day.wrappedValue)
    }
    
    var body: some View {
        Form {
            Section(localizationService.localizedString("date", table: "trips")) {
                DatePicker(localizationService.localizedString("date", table: "trips"), selection: $editedDay.date, displayedComponents: .date)
            }
            
            Section(localizationService.localizedString("description", table: "trips")) {
                TextEditor(text: Binding(
                    get: { editedDay.description ?? "" },
                    set: { editedDay.description = $0.isEmpty ? nil : $0 }
                ))
                .frame(height: 100)
            }
            
            Section(localizationService.localizedString("activities", table: "trips")) {
                ForEach(editedDay.activities.indices, id: \.self) { index in
                    VStack(alignment: .leading, spacing: 8) {
                        TextField(
                            localizationService.localizedString("time", table: "trips"),
                            text: Binding(
                                get: { editedDay.activities[index].time },
                                set: { newValue in
                                    var next = editedDay
                                    next.activities[index].time = newValue
                                    editedDay = next
                                }
                            )
                        )
                        TextField(
                            localizationService.localizedString("activity", table: "trips"),
                            text: Binding(
                                get: { editedDay.activities[index].activity },
                                set: { newValue in
                                    var next = editedDay
                                    next.activities[index].activity = newValue
                                    editedDay = next
                                }
                            )
                        )
                        TextField(
                            localizationService.localizedString("notes", table: "trips"),
                            text: Binding(
                                get: { editedDay.activities[index].notes ?? "" },
                                set: { newValue in
                                    var next = editedDay
                                    next.activities[index].notes = newValue.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : newValue
                                    editedDay = next
                                }
                            )
                        )
                        Button(localizationService.localizedString("delete", table: "common"), role: .destructive) {
                            editedDay.activities.remove(at: index)
                        }
                        .buttonStyle(.plain)
                    }
                }
                
                Button(localizationService.localizedString("addActivity", table: "trips")) {
                    let newActivity = TripProgramDay.ProgramActivity(
                        id: UUID().uuidString,
                        time: "09:00",
                        activity: "",
                        diveSiteId: nil,
                        diveCenterId: nil,
                        notes: nil
                    )
                    editedDay.activities.append(newActivity)
                }
                .buttonStyle(.plain)
            }
        }
        .navigationTitle(localizationService.localizedString("programDay", table: "trips"))
        .toolbar {
            ToolbarItem(placement: .navigationBarLeading) {
                Button(localizationService.localizedString("cancel", table: "common")) {
                    onCancel()
                }
            }
            ToolbarItem(placement: .navigationBarTrailing) {
                Button(localizationService.localizedString("save", table: "common")) {
                    editedDay.activities.removeAll { activity in
                        activity.activity.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                            && (activity.notes ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                    }
                    day = editedDay
                    onSave(editedDay)
                }
            }
        }
    }
}

// Keep old view for backward compatibility if needed
struct TripProgramDayView: View {
    @Binding var day: TripProgramDay
    @Environment(\.dismiss) var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    
    var body: some View {
        Form {
            Section(localizationService.localizedString("date", table: "trips")) {
                DatePicker(localizationService.localizedString("date", table: "trips"), selection: $day.date, displayedComponents: .date)
            }
            
            Section(localizationService.localizedString("description", table: "trips")) {
                TextEditor(text: Binding(
                    get: { day.description ?? "" },
                    set: { day.description = $0.isEmpty ? nil : $0 }
                ))
                .frame(height: 100)
            }
            
            Section(localizationService.localizedString("activities", table: "trips")) {
                ForEach(day.activities.indices, id: \.self) { index in
                    VStack(alignment: .leading, spacing: 8) {
                        TextField(
                            localizationService.localizedString("time", table: "trips"),
                            text: Binding(
                                get: { day.activities[index].time },
                                set: { newValue in
                                    var next = day
                                    next.activities[index].time = newValue
                                    day = next
                                }
                            )
                        )
                        TextField(
                            localizationService.localizedString("activity", table: "trips"),
                            text: Binding(
                                get: { day.activities[index].activity },
                                set: { newValue in
                                    var next = day
                                    next.activities[index].activity = newValue
                                    day = next
                                }
                            )
                        )
                        TextField(
                            localizationService.localizedString("notes", table: "trips"),
                            text: Binding(
                                get: { day.activities[index].notes ?? "" },
                                set: { newValue in
                                    var next = day
                                    next.activities[index].notes = newValue.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : newValue
                                    day = next
                                }
                            )
                        )
                        Button(localizationService.localizedString("delete", table: "common"), role: .destructive) {
                            day.activities.remove(at: index)
                        }
                        .buttonStyle(.plain)
                    }
                }
                
                Button(localizationService.localizedString("addActivity", table: "trips")) {
                    let newActivity = TripProgramDay.ProgramActivity(
                        id: UUID().uuidString,
                        time: "09:00",
                        activity: "",
                        diveSiteId: nil,
                        diveCenterId: nil,
                        notes: nil
                    )
                    day.activities.append(newActivity)
                }
                .buttonStyle(.plain)
            }
        }
        .navigationTitle(localizationService.localizedString("programDay", table: "trips"))
    }
}

// MARK: - Room Price Form
struct RoomPriceFormView: View {
    let roomPrice: Trip.PriceDetails.RoomPrice? // Changed from @Binding to let to prevent view recreation
    let currency: String
    let totalSpots: Int
    let existingRooms: [Trip.PriceDetails.RoomPrice]
    let onSave: (Trip.PriceDetails.RoomPrice) -> Void
    let onCancel: () -> Void
    
    @Environment(\.dismiss) var dismiss
    @State private var roomType: String = ""
    @State private var roomCount: Int = 1
    @State private var divingPrice: Double = 0
    @State private var nonDivingPrice: Double = 0
    @StateObject private var localizationService = LocalizationService.shared
    
    var body: some View {
        NavigationView {
            Form {
                Section(localizationService.localizedString("roomType", table: "trips")) {
                    TextField(localizationService.localizedString("roomType", table: "trips"), text: $roomType)
                }
                
                Section(localizationService.localizedString("quantity", table: "trips")) {
                    Stepper("\(roomCount)", value: $roomCount, in: 1...totalSpots)
                    
                    let otherRoomsCount = existingRooms.filter { $0.id != roomPrice?.id }.reduce(0) { $0 + $1.roomCount }
                    let availableSpots = totalSpots - otherRoomsCount
                    
                    if roomCount > availableSpots {
                        Text("⚠️ \(localizationService.localizedString("exceedsAvailableSpots", table: "trips")): \(availableSpots)")
                            .font(.caption)
                            .foregroundColor(.red)
                    }
                }
                
                Section(localizationService.localizedString("prices", table: "trips")) {
                    HStack {
                        Text(localizationService.localizedString("divingPrice", table: "trips"))
                        Spacer()
                        TextField("0", value: $divingPrice, format: .number)
                            .keyboardType(.decimalPad)
                            .frame(width: 100)
                        Text(currency)
                    }
                    
                    HStack {
                        Text(localizationService.localizedString("nonDivingPrice", table: "trips"))
                        Spacer()
                        TextField("0", value: $nonDivingPrice, format: .number)
                            .keyboardType(.decimalPad)
                            .frame(width: 100)
                        Text(currency)
                    }
                }
            }
            .navigationTitle(roomPrice == nil ? localizationService.localizedString("addRoomPrice", table: "trips") : localizationService.localizedString("editRoomPrice", table: "trips"))
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(localizationService.localizedString("cancel", table: "common")) {onCancel()
                        dismiss()
                    }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(localizationService.localizedString("save", table: "common")) {let newRoomPrice = Trip.PriceDetails.RoomPrice(
                            id: roomPrice?.id ?? UUID().uuidString,
                            roomType: roomType,
                            roomCount: roomCount,
                            divingPrice: divingPrice,
                            nonDivingPrice: nonDivingPrice
                        )
                        onSave(newRoomPrice)
                        dismiss()
                    }
                    .disabled(roomType.isEmpty || divingPrice < 0 || nonDivingPrice < 0)
                }
            }
            .onAppear {if let existing = roomPrice {
                    roomType = existing.roomType
                    roomCount = existing.roomCount
                    divingPrice = existing.divingPrice
                    nonDivingPrice = existing.nonDivingPrice} else {
                    // Reset fields for new room price
                    roomType = ""
                    roomCount = 1
                    divingPrice = 0
                    nonDivingPrice = 0}
            }
        }
    }
}

// MARK: - Cabin Price Form
struct CabinPriceFormView: View {
    let cabinPrice: Trip.PriceDetails.YachtPrice? // Changed from @Binding to let to prevent view recreation
    let currency: String
    let totalSpots: Int
    let existingCabins: [Trip.PriceDetails.YachtPrice]
    let onSave: (Trip.PriceDetails.YachtPrice) -> Void
    let onCancel: () -> Void
    
    @Environment(\.dismiss) var dismiss
    @State private var cabinType: String = ""
    @State private var cabinCount: Int = 1
    @State private var divingPrice: Double = 0
    @State private var nonDivingPrice: Double = 0
    @StateObject private var localizationService = LocalizationService.shared
    
    var body: some View {
        NavigationView {
            Form {
                Section(localizationService.localizedString("cabinType", table: "trips")) {
                    TextField(localizationService.localizedString("cabinType", table: "trips"), text: $cabinType)
                }
                
                Section(localizationService.localizedString("quantity", table: "trips")) {
                    Stepper("\(cabinCount)", value: $cabinCount, in: 1...totalSpots)
                    
                    let otherCabinsCount = existingCabins.filter { $0.id != cabinPrice?.id ?? "" }.reduce(0) { $0 + $1.cabinCount }
                    let availableSpots = totalSpots - otherCabinsCount
                    
                    if cabinCount > availableSpots {
                        Text("⚠️ \(localizationService.localizedString("exceedsAvailableSpots", table: "trips")): \(availableSpots)")
                            .font(.caption)
                            .foregroundColor(.red)
                    }
                }
                
                Section(localizationService.localizedString("prices", table: "trips")) {
                    HStack {
                        Text(localizationService.localizedString("divingPrice", table: "trips"))
                        Spacer()
                        TextField("0", value: $divingPrice, format: .number)
                            .keyboardType(.decimalPad)
                            .frame(width: 100)
                        Text(currency)
                    }
                    
                    HStack {
                        Text(localizationService.localizedString("nonDivingPrice", table: "trips"))
                        Spacer()
                        TextField("0", value: $nonDivingPrice, format: .number)
                            .keyboardType(.decimalPad)
                            .frame(width: 100)
                        Text(currency)
                    }
                }
            }
            .navigationTitle(cabinPrice == nil ? localizationService.localizedString("addCabinPrice", table: "trips") : localizationService.localizedString("editCabinPrice", table: "trips"))
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(localizationService.localizedString("cancel", table: "common")) {
                        onCancel()
                        dismiss()
                    }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(localizationService.localizedString("save", table: "common")) {
                        let newCabinPrice = Trip.PriceDetails.YachtPrice(
                            id: cabinPrice?.id ?? UUID().uuidString,
                            cabinType: cabinType,
                            cabinCount: cabinCount,
                            divingPrice: divingPrice,
                            nonDivingPrice: nonDivingPrice
                        )
                        onSave(newCabinPrice)
                        dismiss()
                    }
                    .disabled(cabinType.isEmpty || divingPrice < 0 || nonDivingPrice < 0)
                }
            }
            .onAppear {
                if let existing = cabinPrice {
                    cabinType = existing.cabinType
                    cabinCount = existing.cabinCount
                    divingPrice = existing.divingPrice
                    nonDivingPrice = existing.nonDivingPrice
                }
            }
        }
    }
}

// MARK: - ExpenseFormView
struct ExpenseFormView: View {
    let expense: Trip.AdditionalExpense?
    let currency: String
    let onSave: (Trip.AdditionalExpense) -> Void
    let onCancel: () -> Void
    
    @Environment(\.dismiss) var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @State private var expenseType: Trip.AdditionalExpense.ExpenseType = .other
    @State private var description: String = ""
    @State private var cost: Double = 0
    
    var body: some View {
        NavigationView {
            Form {
                Section(localizationService.localizedString("expenseType", table: "trips")) {
                    Picker(localizationService.localizedString("expenseType", table: "trips"), selection: $expenseType) {
                        ForEach([Trip.AdditionalExpense.ExpenseType.flight, .transfer, .nutrition, .reserve, .other], id: \.self) { type in
                            Text(type.displayName).tag(type)
                        }
                    }
                }
                
                Section(localizationService.localizedString("description", table: "trips")) {
                    TextField(localizationService.localizedString("description", table: "trips"), text: $description)
                }
                
                Section(localizationService.localizedString("cost", table: "trips")) {
                    HStack {
                        Text(currency)
                        Spacer()
                        TextField("0", value: $cost, format: .number)
                            .keyboardType(.decimalPad)
                            .frame(width: 100)
                    }
                }
            }
            .navigationTitle(expense == nil ? localizationService.localizedString("addExpense", table: "trips") : localizationService.localizedString("editExpense", table: "trips"))
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(localizationService.localizedString("cancel", table: "common")) {
                        onCancel()
                        dismiss()
                    }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(localizationService.localizedString("save", table: "common")) {
                        let newExpense = Trip.AdditionalExpense(
                            id: expense?.id ?? UUID().uuidString,
                            expenseType: expenseType,
                            description: description,
                            cost: cost,
                            currency: currency
                        )
                        onSave(newExpense)
                        dismiss()
                    }
                    .disabled(description.isEmpty || cost < 0)
                }
            }
            .onAppear {
                if let existing = expense {
                    expenseType = existing.expenseType
                    description = existing.description
                    cost = existing.cost
                }
            }
        }
    }
}

// MARK: - ParticipantPickerView
struct ParticipantPickerView: View {
    let onSelect: (Trip.TripParticipant) -> Void
    
    @Environment(\.dismiss) var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @State private var mode: AddMode = .friend
    @State private var friends: [User] = []
    @State private var loadingFriends = false
    @State private var selectedParticipant: User?
    @State private var guestName: String = ""
    @State private var guestEmail: String = ""
    @State private var isDiving: Bool = true

    private enum AddMode: String, CaseIterable, Identifiable {
        case friend
        case email
        var id: String { rawValue }
    }
    
    var body: some View {
        NavigationView {
            Form {
                Section {
                    Picker("", selection: $mode) {
                        Text(localizationService.localizedString("addFriendParticipant", table: "trips")).tag(AddMode.friend)
                        Text(localizationService.localizedString("addByEmail", table: "trips")).tag(AddMode.email)
                    }
                    .pickerStyle(.segmented)
                }

                if mode == .friend {
                    Section(localizationService.localizedString("selectParticipant", table: "trips")) {
                        if loadingFriends {
                            ProgressView()
                        } else if friends.isEmpty {
                            Text(localizationService.localizedString("noParticipantsAvailable", table: "trips"))
                                .foregroundColor(.secondary)
                        } else {
                            Picker(localizationService.localizedString("participant", table: "trips"), selection: $selectedParticipant) {
                                Text(localizationService.localizedString("select", table: "logbook")).tag(Optional<User>.none)
                                ForEach(friends) { friend in
                                    Text(friend.displayName).tag(Optional<User>.some(friend))
                                }
                            }
                        }
                    }
                } else {
                    Section(localizationService.localizedString("addByEmail", table: "trips")) {
                        TextField(localizationService.localizedString("name", table: "trips"), text: $guestName)
                        TextField(localizationService.localizedString("email", table: "common"), text: $guestEmail)
                            .textInputAutocapitalization(.never)
                            .keyboardType(.emailAddress)
                            .autocorrectionDisabled()
                        Text(localizationService.localizedString("inviteEmailHint", table: "trips"))
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                }
                
                Section(localizationService.localizedString("participationType", table: "trips")) {
                    Toggle(localizationService.localizedString("diving", table: "trips"), isOn: $isDiving)
                }
            }
            .navigationTitle(localizationService.localizedString("addKnownParticipantShort", table: "trips"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                toolbarContent
            }
            .task {
                await loadFriends()
            }
        }
    }
    
    @ToolbarContentBuilder
    private var toolbarContent: some ToolbarContent {
        ToolbarItem(placement: .navigationBarLeading) {
            Button(localizationService.localizedString("cancel", table: "common")) {
                dismiss()
            }
        }
        ToolbarItem(placement: .navigationBarTrailing) {
            Button(localizationService.localizedString("add", table: "common")) {
                submit()
            }
            .disabled(!canSubmit)
        }
    }

    private var canSubmit: Bool {
        if mode == .friend {
            return selectedParticipant != nil
        }
        let nameOk = !guestName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        let emailOk = isValidEmail(guestEmail)
        return nameOk && emailOk
    }

    private func submit() {
        if mode == .friend, let user = selectedParticipant {
            let participant = Trip.TripParticipant(
                id: UUID().uuidString,
                userId: user.id,
                name: user.displayName,
                email: user.email,
                phoneNumber: user.phoneNumber,
                certificationLevel: user.certificationLevel,
                isDiving: isDiving,
                bookedAt: Date()
            )
            onSelect(participant)
            dismiss()
            return
        }
        if mode == .email {
            let name = guestName.trimmingCharacters(in: .whitespacesAndNewlines)
            let email = guestEmail.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            guard !name.isEmpty, isValidEmail(email) else { return }
            // Guest: userId empty until book resolves / booker owns slot
            let participant = Trip.TripParticipant(
                id: UUID().uuidString,
                userId: "",
                name: name,
                email: email,
                phoneNumber: nil,
                certificationLevel: nil,
                isDiving: isDiving,
                bookedAt: Date()
            )
            onSelect(participant)
            dismiss()
        }
    }

    private func isValidEmail(_ raw: String) -> Bool {
        let s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard s.contains("@"), let at = s.firstIndex(of: "@") else { return false }
        let domain = s[s.index(after: at)...]
        return domain.contains(".")
    }

    private func loadFriends() async {
        loadingFriends = true
        defer { loadingFriends = false }
        do {
            friends = try await NetworkService.shared.getFriends()
        } catch {
            friends = []
        }
    }
}
