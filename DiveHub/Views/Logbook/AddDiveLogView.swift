//
//  AddDiveLogView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import Combine
import PhotosUI
import MapKit
import CoreLocation

struct AddDiveLogView: View {
    @Environment(\.dismiss) var dismiss
    @StateObject private var viewModel = AddDiveLogViewModel()
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var locationAutofill = AddDiveLogLocationAutofill()
    @State private var currentStep = 0
    @State private var showError = false
    @State private var errorMessage = ""
    @State private var dismissAfterPublishWarning = false
    @State private var showDiveCenterPicker = false
    @State private var showDiveSitePicker = false
    @State private var diveCenters: [DiveCenter] = []
    @State private var diveSites: [DiveSite] = []
    @State private var isLoadingCenters = false
    @State private var isLoadingSites = false
    @State private var selectedPhotos: [PhotosPickerItem] = []
    @State private var selectedPhotoImages: [UIImage] = []
    @State private var showFishPicker = false
    @State private var isPublished = false
    @State private var mapRegion = MKCoordinateRegion(
        center: CLLocationCoordinate2D(latitude: 25.0, longitude: 55.0),
        span: MKCoordinateSpan(latitudeDelta: 8, longitudeDelta: 8)
    )
    @State private var pickedCoordinate: CLLocationCoordinate2D?
    private let currentOptions = ["None", "Mild", "Moderate", "Strong", "Very strong"]

    private func currentLabel(_ option: String) -> String {
        let key: String
        switch option {
        case "None": key = "currentNone"
        case "Mild": key = "currentMild"
        case "Moderate": key = "currentModerate"
        case "Strong": key = "currentStrong"
        case "Very strong": key = "currentVeryStrong"
        default: return option
        }
        return localizationService.localizedString(key, table: "logbook")
    }
    
    var body: some View {
        NavigationView {
            Form {
                Section(localizationService.localizedString("basicInfo", table: "logbook")) {
                    DatePicker(localizationService.localizedString("date", table: "logbook"), selection: $viewModel.date, displayedComponents: .date)
                    Button("ui_today".localized) {
                        viewModel.date = Date()
                    }
                    TextField(localizationService.localizedString("time", table: "logbook"), text: $viewModel.time)
                        .keyboardType(.numbersAndPunctuation)
                    Button("ui_use_current_time".localized) {
                        let formatter = DateFormatter()
                        formatter.dateFormat = "HH:mm"
                        viewModel.time = formatter.string(from: Date())
                    }
                    TextField(
                        localizationService.localizedString("diveTitleOptional", table: "logbook"),
                        text: $viewModel.customTitle
                    )
                    Text(viewModel.titlePreview)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    TextField(localizationService.localizedString("location", table: "logbook"), text: $viewModel.locationName)

                    Button {
                        locationAutofill.autofillDivePlaceName { name in
                            viewModel.locationName = name
                        }
                    } label: {
                        HStack {
                            if locationAutofill.isResolving {
                                ProgressView()
                            }
                            Text(localizationService.localizedString("useCurrentLocation", table: "logbook"))
                        }
                    }
                    .disabled(locationAutofill.isResolving)

                    if let gpsKey = locationAutofill.lastErrorKey {
                        Text(localizationService.localizedString(gpsKey, table: "logbook"))
                            .font(.caption)
                            .foregroundStyle(.red)
                    }
                    
                    Button(action: {
                        showDiveCenterPicker = true
                    }) {
                        HStack {
                            Text(localizationService.localizedString("diveCenter", table: "logbook"))
                            Spacer()
                            if let selectedCenter = viewModel.selectedDiveCenter {
                                Text(selectedCenter.name)
                                    .foregroundColor(.secondary)
                            } else {
                                Text(localizationService.localizedString("select", table: "logbook"))
                                    .foregroundColor(.secondary)
                            }
                            Image(systemName: "chevron.right")
                                .foregroundColor(.secondary)
                                .font(.caption)
                        }
                    }
                    
                    Button(action: {
                        showDiveSitePicker = true
                    }) {
                        HStack {
                            Text(localizationService.localizedString("diveSite", table: "logbook"))
                            Spacer()
                            if let selectedSite = viewModel.selectedDiveSite {
                                Text(selectedSite.name)
                                    .foregroundColor(.secondary)
                            } else {
                                Text(localizationService.localizedString("select", table: "logbook"))
                                    .foregroundColor(.secondary)
                            }
                            Image(systemName: "chevron.right")
                                .foregroundColor(.secondary)
                                .font(.caption)
                        }
                    }
                }

                Section(
                    header: Text(localizationService.localizedString("mapPickSection", table: "logbook")),
                    footer: Text(localizationService.localizedString("mapPickHint", table: "logbook"))
                ) {
                    CoordinatePickerMapView(
                        region: $mapRegion,
                        pickedCoordinate: $pickedCoordinate,
                        height: 220,
                        onPick: { coord in
                            viewModel.manualLatitude = coord.latitude
                            viewModel.manualLongitude = coord.longitude
                        }
                    )
                    .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16))

                    if pickedCoordinate != nil || viewModel.selectedDiveSite != nil {
                        Text(localizationService.localizedString("mapLocationSelected", table: "logbook"))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
                
                Section(localizationService.localizedString("diveDetails", table: "logbook")) {
                    HStack {
                        Text(localizationService.localizedString("maxDepth", table: "logbook"))
                        Spacer()
                        TextField("0", value: $viewModel.maxDepth, format: .number)
                            .keyboardType(.decimalPad)
                            .frame(width: 80)
                        Text(localizationService.localizedString("meters", table: "logbook"))
                    }
                    
                    HStack {
                        Text(localizationService.localizedString("avgDepth", table: "logbook"))
                        Spacer()
                        TextField("0", value: $viewModel.averageDepth, format: .number)
                            .keyboardType(.decimalPad)
                            .frame(width: 80)
                        Text(localizationService.localizedString("meters", table: "logbook"))
                    }
                    
                    HStack {
                        Text(localizationService.localizedString("bottomTime", table: "logbook"))
                        Spacer()
                        TextField("0", value: $viewModel.bottomTime, format: .number)
                            .keyboardType(.numberPad)
                            .frame(width: 80)
                        Text(localizationService.localizedString("min", table: "logbook"))
                    }
                }
                
                Section(localizationService.localizedString("conditions", table: "logbook")) {
                    HStack {
                        Text(localizationService.localizedString("waterTemp", table: "logbook"))
                        Spacer()
                        TextField("0", value: $viewModel.waterTemperature, format: .number)
                            .keyboardType(.decimalPad)
                            .frame(width: 80)
                        Text(localizationService.localizedString("celsius", table: "logbook"))
                    }
                    
                    HStack {
                        Text(localizationService.localizedString("visibility", table: "logbook"))
                        Spacer()
                        TextField("0", value: $viewModel.visibility, format: .number)
                            .keyboardType(.decimalPad)
                            .frame(width: 80)
                        Text(localizationService.localizedString("meters", table: "logbook"))
                    }

                    Picker(localizationService.localizedString("current", table: "logbook"), selection: $viewModel.current) {
                        Text(localizationService.localizedString("currentNone", table: "logbook")).tag("")
                        ForEach(currentOptions, id: \.self) { option in
                            Text(currentLabel(option)).tag(option)
                        }
                    }
                }
                
                Section(localizationService.localizedString("photos", table: "logbook")) {
                    PhotosPicker(selection: $selectedPhotos, maxSelectionCount: 10, matching: .images) {
                        Label(localizationService.localizedString("addPhotos", table: "logbook"), systemImage: "photo.on.rectangle")
                    }
                    .onValueChange(of: selectedPhotos) { oldValue, newItems in
                        Task {
                            selectedPhotoImages = []
                            for item in newItems {
                                if let data = try? await item.loadTransferable(type: Data.self),
                                   let image = UIImage(data: data) {
                                    selectedPhotoImages.append(image)
                                }
                            }
                        }
                    }
                    
                    if !selectedPhotoImages.isEmpty {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 12) {
                                ForEach(Array(selectedPhotoImages.enumerated()), id: \.offset) { index, image in
                                    Image(uiImage: image)
                                        .resizable()
                                        .aspectRatio(contentMode: .fill)
                                        .frame(width: 100, height: 100)
                                        .clipShape(RoundedRectangle(cornerRadius: 8))
                                        .overlay(alignment: .topTrailing) {
                                            Button(action: {
                                                selectedPhotoImages.remove(at: index)
                                                if index < selectedPhotos.count {
                                                    selectedPhotos.remove(at: index)
                                                }
                                            }) {
                                                Image(systemName: "xmark.circle.fill")
                                                    .foregroundColor(.white)
                                                    .background(Color.black.opacity(0.6))
                                                    .clipShape(Circle())
                                            }
                                            .padding(4)
                                        }
                                }
                            }
                            .padding(.horizontal)
                        }
                    }
                }
                
                Section(localizationService.localizedString("marineLife", table: "logbook")) {
                    Button(action: {
                        showFishPicker = true
                    }) {
                        HStack {
                            Text(localizationService.localizedString("selectFishSpecies", table: "logbook"))
                            Spacer()
                            if !viewModel.selectedFishSpecies.isEmpty {
                                Text("\(viewModel.selectedFishSpecies.count) \(localizationService.localizedString("selected", table: "logbook"))")
                                    .foregroundColor(.secondary)
                            }
                            Image(systemName: "chevron.right")
                                .foregroundColor(.secondary)
                                .font(.caption)
                        }
                    }
                    
                    if !viewModel.selectedFishSpecies.isEmpty {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(viewModel.selectedFishSpecies, id: \.self) { fish in
                                    HStack(spacing: 4) {
                                        Text(localizedFishSpeciesName(fish))
                                            .font(.caption)
                                        Button(action: {
                                            viewModel.selectedFishSpecies.removeAll { $0 == fish }
                                        }) {
                                            Image(systemName: "xmark.circle.fill")
                                                .foregroundColor(.secondary)
                                                .font(.caption2)
                                        }
                                    }
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 4)
                                    .background(Color.diveBackground)
                                    .cornerRadius(12)
                                }
                            }
                            .padding(.horizontal)
                        }
                    }
                }
                
                Section(localizationService.localizedString("notes", table: "logbook")) {
                    TextEditor(text: $viewModel.notes)
                        .frame(height: 100)
                }
                
                Section(localizationService.localizedString("publishing", table: "logbook")) {
                    Toggle(localizationService.localizedString("publishToFeed", table: "feed"), isOn: $isPublished)
                }
            }
            .navigationTitle(localizationService.localizedString("addDive", table: "logbook"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(localizationService.localizedString("cancel")) {
                        dismiss()
                    }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(localizationService.localizedString("save")) {
                        Task {
                            if let validationError = viewModel.validate(photoCount: selectedPhotoImages.count) {
                                errorMessage = validationError
                                showError = true
                                return
                            }

                            // Upload photos first if any; network failure → queue with local JPEG copies (not empty URLs).
                            var photoURLs: [String] = []
                            var photoUploadWentOffline = false
                            var offlineJpegData: [Data] = []
                            do {
                                viewModel.isLoading = true
                                var urls: [String] = []
                                for (index, image) in selectedPhotoImages.enumerated() {
                                    guard let data = image.jpegData(compressionQuality: 0.85) else { continue }
                                    let url = try await NetworkService.shared.uploadMediaImage(
                                        data,
                                        fileName: "dive_log_\(index).jpg"
                                    )
                                    urls.append(url)
                                }
                                photoURLs = urls
                            } catch {
                                let networkish = {
                                    if case NetworkError.networkUnavailable = error { return true }
                                    return NetworkError.isTransportLikelyNoInternet(error)
                                }()
                                if networkish {
                                    photoUploadWentOffline = true
                                    offlineJpegData = selectedPhotoImages.compactMap {
                                        $0.jpegData(compressionQuality: 0.85)
                                    }
                                    photoURLs = []
                                } else {
                                    viewModel.isLoading = false
                                    errorMessage = NetworkError.userFacingMessage(error)
                                    showError = true
                                    return
                                }
                            }
                            
                            viewModel.photos = photoURLs
                            viewModel.isPublished = isPublished
                            let success = await viewModel.save(
                                forceOffline: photoUploadWentOffline,
                                offlineJpegData: offlineJpegData
                            )
                            if success {
                                if let warning = viewModel.errorMessage, !warning.isEmpty {
                                    // Dive saved (or saved offline) / publish warning — show then dismiss on OK.
                                    errorMessage = warning
                                    dismissAfterPublishWarning = true
                                    showError = true
                                } else {
                                    dismiss()
                                }
                            } else {
                                errorMessage = viewModel.errorMessage ?? localizationService.localizedString("failedToSaveDiveLog", table: "logbook")
                                showError = true
                            }
                        }
                    }
                    .disabled(viewModel.isLoading)
                }
            }
            .alert(localizationService.localizedString("error"), isPresented: $showError) {
                let notLoggedIn = localizationService.localizedString("userNotLoggedIn", table: "logbook")
                if errorMessage == notLoggedIn {
                    Button(localizationService.localizedString("signIn", table: "auth")) {
                        AuthenticationService.shared.signOut()
                    }
                }
                Button(localizationService.localizedString("ok"), role: .cancel) {
                    if dismissAfterPublishWarning {
                        dismissAfterPublishWarning = false
                        dismiss()
                    }
                }
            } message: {
                Text(errorMessage)
            }
            .sheet(isPresented: $showDiveCenterPicker) {
                DiveCenterPickerView(
                    diveCenters: diveCenters,
                    selectedCenter: $viewModel.selectedDiveCenter,
                    isLoading: isLoadingCenters
                )
            }
            .sheet(isPresented: $showDiveSitePicker) {
                DiveSitePickerView(
                    diveSites: diveSites,
                    selectedSite: $viewModel.selectedDiveSite,
                    isLoading: isLoadingSites
                )
            }
            .sheet(isPresented: $showFishPicker) {
                FishSpeciesPickerView(selectedSpecies: $viewModel.selectedFishSpecies)
            }
            .task {
                await loadDiveCenters()
                await loadDiveSites()
                viewModel.restoreDraft()
                isPublished = viewModel.isPublished
                let draftImages = StorageService.shared.loadAddDiveLogDraftPhotoFileURLs().compactMap {
                    UIImage(contentsOfFile: $0.path)
                }
                if !draftImages.isEmpty {
                    selectedPhotoImages = draftImages
                }
                if !viewModel.hasDraft && selectedPhotoImages.isEmpty {
                    viewModel.applyAutofillDefaults()
                }
            }
            .onDisappear {
                if viewModel.hasMeaningfulInput || !selectedPhotoImages.isEmpty {
                    viewModel.saveDraft(photoImages: selectedPhotoImages)
                } else {
                    viewModel.clearDraft()
                }
            }
            .onValueChange(of: isPublished) { _, newValue in
                viewModel.isPublished = newValue
                viewModel.saveDraft(photoImages: selectedPhotoImages)
            }
            .onValueChange(of: selectedPhotoImages.count) { _, _ in
                viewModel.saveDraft(photoImages: selectedPhotoImages)
            }
            .autosavesDiveLogDraft(viewModel) {
                viewModel.saveDraft(photoImages: selectedPhotoImages)
            }
            .onValueChange(of: viewModel.selectedDiveSite) { _, site in
                guard let site else { return }
                let coord = CLLocationCoordinate2D(
                    latitude: site.location.latitude,
                    longitude: site.location.longitude
                )
                guard coord.latitude != 0 || coord.longitude != 0 else { return }
                pickedCoordinate = coord
                viewModel.manualLatitude = coord.latitude
                viewModel.manualLongitude = coord.longitude
                mapRegion = MKCoordinateRegion(
                    center: coord,
                    span: MKCoordinateSpan(latitudeDelta: 0.35, longitudeDelta: 0.35)
                )
            }
            .onValueChange(of: viewModel.draftPersistError) { _, newValue in
                guard let newValue, !newValue.isEmpty else { return }
                errorMessage = newValue
                showError = true
                viewModel.draftPersistError = nil
            }
        }
    }
    
    private func loadDiveCenters() async {
        isLoadingCenters = true
        do {
            diveCenters = try await NetworkService.shared.getDiveCenters()
        } catch {
            errorMessage = "\(localizationService.localizedString("failedToLoadDiveCenters", table: "logbook")): \(NetworkError.userFacingMessage(error))"
        }
        isLoadingCenters = false
    }
    
    private func loadDiveSites() async {
        isLoadingSites = true
        do {
            // Picker search works on locally loaded items — legacy API is paged (500/response).
            diveSites = try await NetworkService.shared.getAllDiveSitesLegacy(filters: DiveSiteFilters())
        } catch {
            errorMessage = "\(localizationService.localizedString("failedToLoadDiveSites", table: "logbook")): \(NetworkError.userFacingMessage(error))"
        }
        isLoadingSites = false
    }
}

struct DiveSitePickerView: View {
    let diveSites: [DiveSite]
    @Binding var selectedSite: DiveSite?
    let isLoading: Bool
    @Environment(\.dismiss) var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @State private var searchText = ""
    
    var filteredSites: [DiveSite] {
        if searchText.isEmpty {
            return diveSites
        }
        return diveSites.filter { site in
            site.displayName.localizedCaseInsensitiveContains(searchText) ||
            (site.location.address?.localizedCaseInsensitiveContains(searchText) ?? false)
        }
    }
    
    var body: some View {
        NavigationView {
            List {
                if isLoading {
                    ProgressView()
                } else if filteredSites.isEmpty {
                    Text(localizationService.localizedString("noDiveSitesFound", table: "logbook"))
                        .foregroundColor(.secondary)
                } else {
                    ForEach(filteredSites) { site in
                        Button(action: {
                            selectedSite = site
                            dismiss()
                        }) {
                            HStack {
                                VStack(alignment: .leading) {
                                    Text(site.displayName)
                                        .font(.headline)
                                        .foregroundColor(.primary)
                                    Text(site.siteType.displayName)
                                        .font(.caption)
                                        .foregroundColor(.secondary)
                                }
                                Spacer()
                                if selectedSite?.id == site.id {
                                    Image(systemName: "checkmark")
                                        .foregroundColor(.divePrimary)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle(localizationService.localizedString("selectDiveSite", table: "logbook"))
            .navigationBarTitleDisplayMode(.inline)
            .searchable(text: $searchText, prompt: localizationService.localizedString("searchDiveSites", table: "logbook"))
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(localizationService.localizedString("clear", table: "logbook")) {
                        selectedSite = nil
                        dismiss()
                    }
                }
            }
        }
    }
}

struct DiveCenterPickerView: View {
    let diveCenters: [DiveCenter]
    @Binding var selectedCenter: DiveCenter?
    let isLoading: Bool
    @Environment(\.dismiss) var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @State private var searchText = ""
    
    var filteredCenters: [DiveCenter] {
        if searchText.isEmpty {
            return diveCenters
        }
        return diveCenters.filter { center in
            center.name.localizedCaseInsensitiveContains(searchText) ||
            center.location.city.localizedCaseInsensitiveContains(searchText) ||
            center.location.country.localizedCaseInsensitiveContains(searchText)
        }
    }
    
    var body: some View {
        NavigationView {
            List {
                if isLoading {
                    ProgressView()
                } else if filteredCenters.isEmpty {
                    Text(localizationService.localizedString("noDiveCentersFound", table: "logbook"))
                        .foregroundColor(.secondary)
                } else {
                    ForEach(filteredCenters) { center in
                        Button(action: {
                            selectedCenter = center
                            dismiss()
                        }) {
                            HStack {
                                VStack(alignment: .leading) {
                                    Text(center.name)
                                        .font(.headline)
                                        .foregroundColor(.primary)
                                    Text("\(center.location.city), \(center.location.country)")
                                        .font(.caption)
                                        .foregroundColor(.secondary)
                                }
                                Spacer()
                                if selectedCenter?.id == center.id {
                                    Image(systemName: "checkmark")
                                        .foregroundColor(.divePrimary)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle(localizationService.localizedString("selectDiveCenter", table: "logbook"))
            .navigationBarTitleDisplayMode(.inline)
            .searchable(text: $searchText, prompt: localizationService.localizedString("searchDiveCenters", table: "logbook"))
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(localizationService.localizedString("clear", table: "logbook")) {
                        selectedCenter = nil
                        dismiss()
                    }
                }
            }
        }
    }
    }


@MainActor
class AddDiveLogViewModel: ObservableObject {
    private struct DiveLogDraft: Codable {
        var date: Date
        var time: String
        var customTitle: String?
        var locationName: String
        var maxDepth: Double
        var averageDepth: Double
        var bottomTime: Int
        var waterTemperature: Double?
        var visibility: Double?
        var current: String
        var notes: String
        var selectedFishSpecies: [String]
        var isPublished: Bool
    }

    private struct DiveLogAutofill: Codable {
        var locationName: String
        var waterTemperature: Double?
        var visibility: Double?
        var current: String
    }

    private let draftKey = "add_dive_log_draft_v2"
    private let autofillKey = "add_dive_log_autofill_v1"

    @Published var date = Date()
    @Published var time = ""
    @Published var customTitle = ""
    @Published var locationName = ""
    @Published var maxDepth: Double = 0
    @Published var averageDepth: Double = 0
    @Published var bottomTime: Int = 0
    @Published var waterTemperature: Double?
    @Published var visibility: Double?
    @Published var current: String = ""
    @Published var notes: String = ""
    @Published var selectedDiveCenter: DiveCenter?
    @Published var selectedDiveSite: DiveSite?
    @Published var selectedFishSpecies: [String] = []
    @Published var photos: [String] = []
    @Published var isPublished: Bool = false
    @Published var isLoading = false
    @Published var hasDraft = false
    /// Surfaced when draft metadata/photos fail to persist (not silent).
    @Published var draftPersistError: String?
    /// Manual map pin when no dive site is selected (avoids saving 0,0).
    var manualLatitude: Double?
    var manualLongitude: Double?
    var errorMessage: String?
    
    private let authService = AuthenticationService.shared

    var reefLabel: String {
        let site = selectedDiveSite?.name.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !site.isEmpty { return site }
        return locationName.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    var titlePreview: String {
        let resolved = DiveLogTitle.resolve(
            customTitle: customTitle,
            reefOrSite: reefLabel,
            date: date
        )
        let prefix = LocalizationService.shared.localizedString("diveTitleWillBe", table: "logbook")
        return "\(prefix) \(resolved)"
    }

    private var resolvedCoordinates: (lat: Double, lng: Double)? {
        if let site = selectedDiveSite {
            let lat = site.location.latitude
            let lng = site.location.longitude
            if lat != 0 || lng != 0 {
                return (lat, lng)
            }
        }
        if let lat = manualLatitude, let lng = manualLongitude {
            return (lat, lng)
        }
        return nil
    }
    
    func save(forceOffline: Bool = false, offlineJpegData: [Data] = []) async -> Bool {
        
        guard let userId = authService.currentUser?.id else {
            errorMessage = LocalizationService.shared.localizedString("userNotLoggedIn", table: "logbook")
            isLoading = false
            return false
        }
        
        isLoading = true
        
        let reef = reefLabel
        let coords = resolvedCoordinates
        let localId = UUID().uuidString
        var log = DiveLog(
            id: localId,
            userId: userId,
            diveNumber: 0, // Will be calculated on backend
            date: date,
            time: time,
            location: DiveLog.Location(
                latitude: coords?.lat ?? 0,
                longitude: coords?.lng ?? 0,
                name: reef
            ),
            diveSiteId: selectedDiveSite?.id,
            diveCenterId: selectedDiveCenter?.id,
            instructorId: nil,
            buddy: nil,
            maxDepth: maxDepth,
            averageDepth: averageDepth,
            bottomTime: bottomTime,
            surfaceInterval: nil,
            waterTemperature: waterTemperature,
            visibility: visibility,
            current: current.isEmpty ? nil : current,
            conditions: nil,
            gearUsed: [],
            notes: notes,
            photos: photos,
            videos: [],
            fishSpecies: selectedFishSpecies,
            sensorData: nil,
            isPublished: isPublished,
            title: {
                let t = customTitle.trimmingCharacters(in: .whitespacesAndNewlines)
                return t.isEmpty ? nil : t
            }(),
            locationName: reef.isEmpty ? nil : reef,
            createdAt: Date(),
            updatedAt: Date()
        )
        
        
        func persistPendingOffline(jpegData: [Data] = []) -> Bool {
            do {
                // Persist local JPEGs when online upload never completed — avoid silent photo loss.
                if !jpegData.isEmpty {
                    let localURLs = try StorageService.shared.persistOfflineDiveLogPhotos(
                        id: log.id,
                        jpegDataList: jpegData
                    )
                    log.photos = localURLs
                }
                try StorageService.shared.upsertPendingOfflineDiveLog(log)
                saveAutofillDefaults()
                clearDraft()
                errorMessage = LocalizationService.shared.localizedString("savedOffline", table: "logbook")
                isLoading = false
                return true
            } catch {
                StorageService.shared.removeOfflineDiveLogPhotoDir(id: log.id)
                errorMessage = NetworkError.userFacingMessage(error)
                isLoading = false
                return false
            }
        }

        if forceOffline {
            return persistPendingOffline(jpegData: offlineJpegData)
        }

        do {
            let savedLog = try await NetworkService.shared.createDiveLog(log)
            
            // If dive is published, create a feed post — surface failure (dive itself already saved).
            var publishWarning: String?
            if isPublished {
                do {
                    _ = try await NetworkService.shared.createFeedPost(
                        type: .dive,
                        content: notes.isEmpty ? nil : notes,
                        diveLogId: savedLog.id,
                        photos: photos
                    )
                    try? StorageService.shared.removePendingOfflineDiveLog(id: log.id)
                } catch {
                    publishWarning = LocalizationService.shared.localizedString("feedPublishFailed", table: "logbook")
                    // Keep a feed-only pending row so publish can retry on next flush.
                    var feedRetry = log
                    feedRetry.syncedServerDiveLogId = savedLog.id
                    feedRetry.photos = savedLog.photos.isEmpty ? photos : savedLog.photos
                    feedRetry.isPublished = true
                    try? StorageService.shared.upsertPendingOfflineDiveLog(feedRetry)
                }
            } else {
                try? StorageService.shared.removePendingOfflineDiveLog(id: log.id)
            }

            Task { await AchievementRefreshService.shared.reevaluate(showPopups: true) }
            
            // Merge into offline cache — never wipe the queue with a single-element array.
            try? StorageService.shared.upsertOfflineDiveLog(savedLog)
            saveAutofillDefaults()
            clearDraft()
            errorMessage = publishWarning
            isLoading = false
            return true
        } catch {
            let networkish = {
                if case NetworkError.networkUnavailable = error { return true }
                return NetworkError.isTransportLikelyNoInternet(error)
            }()
            // Network failed — pending offline persist must succeed or we report failure honestly.
            // Photos already uploaded keep remote URLs; otherwise caller passed empty offlineJpegData.
            if networkish {
                return persistPendingOffline(jpegData: [])
            }
            errorMessage = NetworkError.userFacingMessage(error)
            isLoading = false
            return false
        }
    }

    var hasMeaningfulInput: Bool {
        return !customTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
        !locationName.isEmpty ||
        selectedDiveSite != nil ||
        maxDepth > 0 ||
        averageDepth > 0 ||
        bottomTime > 0 ||
        waterTemperature != nil ||
        visibility != nil ||
        !current.isEmpty ||
        !notes.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
        !selectedFishSpecies.isEmpty ||
        !StorageService.shared.loadAddDiveLogDraftPhotoFileURLs().isEmpty
    }

    func validate(photoCount: Int) -> String? {
        let L = LocalizationService.shared
        if bottomTime <= 0 {
            return L.localizedString("errBottomTimeMin", table: "logbook")
        }
        if maxDepth <= 0 {
            return L.localizedString("errMaxDepthMin", table: "logbook")
        }
        if averageDepth > maxDepth {
            return L.localizedString("errAvgDepthOverMax", table: "logbook")
        }
        if photoCount > 10 {
            return L.localizedString("errMaxPhotos", table: "logbook")
        }
        if !time.isEmpty {
            let regex = try? NSRegularExpression(pattern: #"^([0-1]?[0-9]|2[0-3]):[0-5][0-9]$"#)
            let range = NSRange(location: 0, length: time.utf16.count)
            if regex?.firstMatch(in: time, range: range) == nil {
                return L.localizedString("errTimeFormat", table: "logbook")
            }
        }
        let hasPlaceName = !reefLabel.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        if resolvedCoordinates == nil && !hasPlaceName {
            return L.localizedString("errLocationRequired", table: "logbook")
        }
        return nil
    }

    func saveDraft(photoImages: [UIImage] = []) {
        let draft = DiveLogDraft(
            date: date,
            time: time,
            customTitle: customTitle,
            locationName: locationName,
            maxDepth: maxDepth,
            averageDepth: averageDepth,
            bottomTime: bottomTime,
            waterTemperature: waterTemperature,
            visibility: visibility,
            current: current,
            notes: notes,
            selectedFishSpecies: selectedFishSpecies,
            isPublished: isPublished
        )
        do {
            let data = try JSONEncoder().encode(draft)
            UserDefaults.standard.set(data, forKey: draftKey)
            hasDraft = true
        } catch {
            draftPersistError = NetworkError.userFacingMessage(error)
            return
        }
        let jpegs = photoImages.compactMap { $0.jpegData(compressionQuality: 0.85) }
        if jpegs.isEmpty {
            StorageService.shared.removeAddDiveLogDraftPhotos()
        } else {
            do {
                _ = try StorageService.shared.persistAddDiveLogDraftPhotos(jpegDataList: jpegs)
            } catch {
                // Do not pretend draft photos survived process death.
                draftPersistError = NetworkError.userFacingMessage(error)
            }
        }
    }

    func restoreDraft() {
        guard let data = UserDefaults.standard.data(forKey: draftKey),
              let draft = try? JSONDecoder().decode(DiveLogDraft.self, from: data) else {
            hasDraft = !StorageService.shared.loadAddDiveLogDraftPhotoFileURLs().isEmpty
            return
        }
        date = draft.date
        time = draft.time
        customTitle = draft.customTitle ?? ""
        locationName = draft.locationName
        maxDepth = draft.maxDepth
        averageDepth = draft.averageDepth
        bottomTime = draft.bottomTime
        waterTemperature = draft.waterTemperature
        visibility = draft.visibility
        current = draft.current
        notes = draft.notes
        selectedFishSpecies = draft.selectedFishSpecies
        isPublished = draft.isPublished
        hasDraft = true
    }

    func clearDraft() {
        UserDefaults.standard.removeObject(forKey: draftKey)
        StorageService.shared.removeAddDiveLogDraftPhotos()
        hasDraft = false
    }

    func applyAutofillDefaults() {
        guard let data = UserDefaults.standard.data(forKey: autofillKey),
              let autofill = try? JSONDecoder().decode(DiveLogAutofill.self, from: data) else {
            return
        }
        if locationName.isEmpty { locationName = autofill.locationName }
        if waterTemperature == nil { waterTemperature = autofill.waterTemperature }
        if visibility == nil { visibility = autofill.visibility }
        if current.isEmpty { current = autofill.current }
    }

    private func saveAutofillDefaults() {
        let payload = DiveLogAutofill(
            locationName: locationName,
            waterTemperature: waterTemperature,
            visibility: visibility,
            current: current
        )
        if let data = try? JSONEncoder().encode(payload) {
            UserDefaults.standard.set(data, forKey: autofillKey)
        }
    }
}

private extension View {
    /// Kept out of `AddDiveLogView.body` so the long modifier chain type-checks in reasonable time.
    func autosavesDiveLogDraft(_ viewModel: AddDiveLogViewModel, save: @escaping () -> Void) -> some View {
        self
            .onValueChange(of: viewModel.date) { _ in save() }
            .onValueChange(of: viewModel.time) { _ in save() }
            .onValueChange(of: viewModel.customTitle) { _ in save() }
            .onValueChange(of: viewModel.locationName) { _ in save() }
            .onValueChange(of: viewModel.maxDepth) { _ in save() }
            .onValueChange(of: viewModel.averageDepth) { _ in save() }
            .onValueChange(of: viewModel.bottomTime) { _ in save() }
            .onValueChange(of: viewModel.waterTemperature) { _ in save() }
            .onValueChange(of: viewModel.visibility) { _ in save() }
            .onValueChange(of: viewModel.current) { _ in save() }
            .onValueChange(of: viewModel.notes) { _ in save() }
            .onValueChange(of: viewModel.selectedFishSpecies) { _ in save() }
    }
}

#Preview {
    AddDiveLogView()
}
