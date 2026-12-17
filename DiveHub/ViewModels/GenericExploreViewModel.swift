//
//  GenericExploreViewModel.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation
import Combine
import CoreLocation
import MapKit

@MainActor
class GenericExploreViewModel: ObservableObject {
    // Category state
    @Published var selectedCategory: ExploreCategory = .diveSites
    
    // View mode state (per category)
    @Published var viewModes: [ExploreCategory: ExploreViewMode] = [
        .diveSites: .list,
        .diveCenters: .list,
        .shops: .list
    ]
    
    // Search state (per category)
    @Published var searchQueries: [ExploreCategory: String] = [
        .diveSites: "",
        .diveCenters: "",
        .shops: ""
    ]
    
    // Sort state (per category)
    @Published var sortOptions: [ExploreCategory: ExploreSortOption] = [
        .diveSites: .distance,
        .diveCenters: .distance,
        .shops: .distance
    ]
    
    // Filter state (per category)
    @Published var diveSiteFilters = DiveSiteFilters()
    @Published var diveCenterFilters = DiveCenterFilters()
    @Published var shopFilters = ShopFilters()
    
    // Data state
    @Published var diveSites: [DiveSite] = []
    @Published var diveCenters: [DiveCenter] = []
    @Published var shops: [Shop] = []
    /// Sites loaded for the visible map region (Explore map mode).
    @Published var mapDiveSites: [DiveSite] = []
    @Published var mapDiveCenters: [DiveCenter] = []
    @Published var mapShops: [Shop] = []
    
    private var mapLoadTask: Task<Void, Never>?
    /// Coalesce list loads so category/search churn doesn't cancel into popular fallback spam.
    private var listLoadTask: Task<Void, Never>?
    private var listLoadGeneration = 0
    private var searchDebounceTask: Task<Void, Never>?
    // User location
    @Published var userLocation: CLLocation?
    
    // Loading and error state
    @Published var isLoading = false
    @Published var error: Error?
    
    // Pagination state
    @Published var currentPage: [ExploreCategory: Int] = [
        .diveSites: 1,
        .diveCenters: 1,
        .shops: 1
    ]
    @Published var hasMorePages: [ExploreCategory: Bool] = [
        .diveSites: true,
        .diveCenters: true,
        .shops: true
    ]
    // Store total count for pagination
    private var totalCounts: [ExploreCategory: Int] = [:]
    
    // Location manager
    private let locationManager = CLLocationManager()
    private let locationDelegate = ExploreLocationManagerDelegate()
    private var cancellables = Set<AnyCancellable>()
    
    var currentSortOption: ExploreSortOption {
        get { sortOptions[selectedCategory] ?? .distance }
        set { sortOptions[selectedCategory] = newValue }
    }
    
    init() {
        setupLocationManager()
        observeLocationUpdates()
    }
    
    private func setupLocationManager() {
        locationManager.delegate = locationDelegate
        locationManager.desiredAccuracy = kCLLocationAccuracyBest
        locationManager.distanceFilter = 100 // Update every 100 meters
        
        let status = locationManager.authorizationStatus
        
        if status == .notDetermined {
            locationManager.requestWhenInUseAuthorization()
        } else if status == .authorizedWhenInUse || status == .authorizedAlways {
            locationManager.startUpdatingLocation()
        }
    }
    
    private func observeLocationUpdates() {
        locationDelegate.lastLocationSubject
            .compactMap { $0 }
            .sink { [weak self] (location: CLLocation) in
                guard let self = self else { return }
                let hadLocation = self.userLocation != nil
                self.userLocation = location
                LocationSharingService.shared.ingest(location)

                self.diveCenterFilters.centerLatitude = location.coordinate.latitude
                self.diveCenterFilters.centerLongitude = location.coordinate.longitude
                if self.diveCenterFilters.maxDistance == nil {
                    self.diveCenterFilters.maxDistance = 500 // catalog browse — not only 50km
                }
                self.shopFilters.centerLatitude = location.coordinate.latitude
                self.shopFilters.centerLongitude = location.coordinate.longitude
                if self.shopFilters.maxDistance == nil {
                    self.shopFilters.maxDistance = 500
                }
                
                
                // If we just got location and current sort is by distance, re-sort
                if !hadLocation && self.currentSortOption == .distance {
                    Task {
                        await self.applySorting()
                    }
                }
            }
            .store(in: &cancellables)
        
        locationDelegate.authorizationStatusSubject
            .sink { [weak self] (status: CLAuthorizationStatus) in
                guard let self = self else { return }
                if status == .authorizedWhenInUse || status == .authorizedAlways {
                    self.locationManager.startUpdatingLocation()
                } else {
                    self.locationManager.stopUpdatingLocation()
                }
            }
            .store(in: &cancellables)
    }
    
    // Active filter counts
    var activeFilterCount: Int {
        switch selectedCategory {
        case .diveSites:
            return diveSiteFilters.activeCount
        case .diveCenters:
            return diveCenterFilters.activeCount
        case .shops:
            return shopFilters.activeCount
        }
    }
    
    var currentViewMode: ExploreViewMode {
        get { viewModes[selectedCategory] ?? .list }
        set { viewModes[selectedCategory] = newValue }
    }
    
    var currentSearchQuery: String {
        get { searchQueries[selectedCategory] ?? "" }
        set { searchQueries[selectedCategory] = newValue }
    }
    
    #if DEBUG
    func applyScreenshotFixturesIfNeeded() {
        guard AppStoreScreenshot.isActive else { return }
        let location = AppStoreScreenshot.exploreMapLocation
        userLocation = location
        diveCenterFilters.centerLatitude = location.coordinate.latitude
        diveCenterFilters.centerLongitude = location.coordinate.longitude
        diveSites = MockExploreData.diveSites
        diveCenters = MockExploreData.diveCenters
        shops = MockExploreData.shops
        mapDiveSites = MockExploreData.diveSites
        mapDiveCenters = MockExploreData.diveCenters
        mapShops = MockExploreData.shops
        isLoading = false
        error = nil
        hasMorePages[selectedCategory] = false
    }
    #endif

    // Load data for current category
    func loadData(refresh: Bool = false) async {
        #if DEBUG
        if AppStoreScreenshot.isActive {
            applyScreenshotFixturesIfNeeded()
            return
        }
        #endif
        if refresh {
            currentPage[selectedCategory] = 1
            hasMorePages[selectedCategory] = true
            totalCounts[selectedCategory] = nil // Reset total count on refresh
        }
        
        let generation = listLoadGeneration
        isLoading = true
        error = nil
        defer {
            // Only the latest scheduled load may clear the spinner (avoid races with cancel→reload).
            if generation == listLoadGeneration {
                isLoading = false
            }
        }
        
        do {
            switch selectedCategory {
            case .diveSites:
                try await loadDiveSites(page: currentPage[selectedCategory] ?? 1)
            case .diveCenters:
                try await loadDiveCenters(page: currentPage[selectedCategory] ?? 1)
            case .shops:
                try await loadShops(page: currentPage[selectedCategory] ?? 1)
            }
            guard !Task.isCancelled else { return }
        } catch {
            guard !Task.isCancelled, !Self.isCancellation(error) else { return }
            self.error = error
        }
    }

    /// Cancel any in-flight list fetch, then load (used by category/search/filter UI).
    func scheduleLoadData(refresh: Bool = false) {
        listLoadTask?.cancel()
        listLoadGeneration += 1
        listLoadTask = Task {
            await loadData(refresh: refresh)
        }
    }
    
    func loadMore() async {
        guard hasMorePages[selectedCategory] == true, !isLoading else {
            return
        }

        // Share listLoadTask with search/category so a filter change cancels in-flight append.
        listLoadTask?.cancel()
        listLoadGeneration += 1
        let generation = listLoadGeneration
        let category = selectedCategory
        let search = currentSearchQuery
        let nextPage = (currentPage[selectedCategory] ?? 1) + 1
        currentPage[selectedCategory] = nextPage

        let task = Task {
            do {
                switch category {
                case .diveSites:
                    try await loadDiveSites(
                        page: nextPage,
                        append: true,
                        expectedCategory: category,
                        expectedSearch: search,
                        generation: generation
                    )
                case .diveCenters:
                    try await loadDiveCenters(
                        page: nextPage,
                        append: true,
                        expectedCategory: category,
                        expectedSearch: search,
                        generation: generation
                    )
                case .shops:
                    try await loadShops(
                        page: nextPage,
                        append: true,
                        expectedCategory: category,
                        expectedSearch: search,
                        generation: generation
                    )
                }
            } catch {
                guard !Task.isCancelled, !Self.isCancellation(error) else { return }
                guard generation == listLoadGeneration else { return }
                self.error = error
            }
        }
        listLoadTask = task
        await task.value
    }
    
    private static let explorePageSize = 20

    private func isStaleListLoad(
        expectedCategory: ExploreCategory,
        expectedSearch: String,
        generation: Int
    ) -> Bool {
        Task.isCancelled
            || generation != listLoadGeneration
            || selectedCategory != expectedCategory
            || currentSearchQuery != expectedSearch
    }

    private func loadDiveSites(
        page: Int,
        append: Bool = false,
        expectedCategory: ExploreCategory? = nil,
        expectedSearch: String? = nil,
        generation: Int? = nil
    ) async throws {
        let itemsPerPage = Self.explorePageSize
        let category = expectedCategory ?? selectedCategory
        let search = expectedSearch ?? currentSearchQuery
        let (sites, total) = try await ExploreDataService.shared.getDiveSitesPage(
            filters: diveSiteFilters,
            searchQuery: search,
            page: page,
            limit: itemsPerPage,
            sortOption: currentSortOption,
            userLocation: userLocation
        )

        if let generation, isStaleListLoad(expectedCategory: category, expectedSearch: search, generation: generation) {
            if append, currentPage[category] == page {
                currentPage[category] = max(1, page - 1)
            }
            return
        }

        if append {
            diveSites.append(contentsOf: sites)
        } else {
            diveSites = sites
        }

        totalCounts[category] = total
        hasMorePages[category] = page * itemsPerPage < total
    }
    
    private func loadDiveCenters(
        page: Int,
        append: Bool = false,
        expectedCategory: ExploreCategory? = nil,
        expectedSearch: String? = nil,
        generation: Int? = nil
    ) async throws {
        let itemsPerPage = Self.explorePageSize
        let category = expectedCategory ?? selectedCategory
        let search = expectedSearch ?? currentSearchQuery
        let (centers, total) = try await ExploreDataService.shared.getDiveCentersPage(
            filters: diveCenterFilters,
            searchQuery: search,
            page: page,
            limit: itemsPerPage,
            sortOption: currentSortOption,
            userLocation: userLocation
        )

        if let generation, isStaleListLoad(expectedCategory: category, expectedSearch: search, generation: generation) {
            if append, currentPage[category] == page {
                currentPage[category] = max(1, page - 1)
            }
            return
        }

        if append {
            diveCenters.append(contentsOf: centers)
        } else {
            diveCenters = centers
        }

        totalCounts[category] = total
        hasMorePages[category] = page * itemsPerPage < total
    }
    
    private func loadShops(
        page: Int,
        append: Bool = false,
        expectedCategory: ExploreCategory? = nil,
        expectedSearch: String? = nil,
        generation: Int? = nil
    ) async throws {
        let itemsPerPage = Self.explorePageSize
        let category = expectedCategory ?? selectedCategory
        let search = expectedSearch ?? currentSearchQuery
        let (loadedShops, total) = try await ExploreDataService.shared.getShopsPage(
            filters: shopFilters,
            searchQuery: search,
            page: page,
            limit: itemsPerPage,
            sortOption: currentSortOption,
            userLocation: userLocation
        )

        if let generation, isStaleListLoad(expectedCategory: category, expectedSearch: search, generation: generation) {
            if append, currentPage[category] == page {
                currentPage[category] = max(1, page - 1)
            }
            return
        }

        if append {
            shops.append(contentsOf: loadedShops)
        } else {
            shops = loadedShops
        }

        totalCounts[category] = total
        hasMorePages[category] = page * itemsPerPage < total
    }
    
    func search(query: String) {
        currentSearchQuery = query
        searchDebounceTask?.cancel()
        searchDebounceTask = Task {
            try? await Task.sleep(nanoseconds: 350_000_000)
            guard !Task.isCancelled else { return }
            scheduleLoadData(refresh: true)
        }
    }
    
    func switchCategory(_ category: ExploreCategory) {
        selectedCategory = category
        scheduleLoadData()
    }
    
    func changeSortOption(_ option: ExploreSortOption) {
        currentSortOption = option
        Task {
            await applySorting()
        }
    }

    private static func isCancellation(_ error: Error) -> Bool {
        if error is CancellationError { return true }
        let ns = error as NSError
        return ns.domain == NSURLErrorDomain && ns.code == NSURLErrorCancelled
    }

    private static func hasMapCoordinate(latitude: Double, longitude: Double) -> Bool {
        abs(latitude) > 0.0001 || abs(longitude) > 0.0001
    }

    /// Load pins for the visible map bounds (debounced). Same viewport pipeline for all categories.
    func loadMapSites(for region: MapRegion) {
        mapLoadTask?.cancel()
        mapLoadTask = Task {
            try? await Task.sleep(nanoseconds: 350_000_000)
            guard !Task.isCancelled else { return }

            let center = region.center
            let span = region.span
            let north = center.latitude + span.latitudeDelta / 2
            let south = center.latitude - span.latitudeDelta / 2
            let east = center.longitude + span.longitudeDelta / 2
            let west = center.longitude - span.longitudeDelta / 2

            isLoading = true
            error = nil
            defer { isLoading = false }

            do {
                switch selectedCategory {
                case .diveSites:
                    let sites = try await NetworkService.shared.searchDiveSitesInBounds(
                        north: north,
                        south: south,
                        east: east,
                        west: west,
                        filters: diveSiteFilters,
                        limit: 500
                    )
                    guard !Task.isCancelled else { return }
                    mapDiveSites = sites
                case .diveCenters:
                    let centers = try await NetworkService.shared.searchDiveCentersInBounds(
                        north: north,
                        south: south,
                        east: east,
                        west: west,
                        filters: diveCenterFilters,
                        limit: 500
                    )
                    guard !Task.isCancelled else { return }
                    mapDiveCenters = centers.filter {
                        Self.hasMapCoordinate(latitude: $0.location.latitude, longitude: $0.location.longitude)
                    }
                case .shops:
                    let loaded = try await NetworkService.shared.searchShopsInBounds(
                        north: north,
                        south: south,
                        east: east,
                        west: west,
                        filters: shopFilters,
                        limit: 500
                    )
                    guard !Task.isCancelled else { return }
                    mapShops = loaded.filter {
                        $0.type != .online &&
                        Self.hasMapCoordinate(latitude: $0.location.latitude, longitude: $0.location.longitude)
                    }
                }
            } catch {
                guard !Task.isCancelled else { return }
                self.error = error
            }
        }
    }
    
    private func applySorting() async {
        await loadData(refresh: true)
    }
}

// LocationManagerDelegate for GenericExploreViewModel
private class ExploreLocationManagerDelegate: NSObject, CLLocationManagerDelegate {
    let lastLocationSubject = PassthroughSubject<CLLocation?, Never>()
    let authorizationStatusSubject = CurrentValueSubject<CLAuthorizationStatus, Never>(.notDetermined)
    
    var lastLocation: CLLocation? {
        didSet {
            lastLocationSubject.send(lastLocation)
        }
    }
    
    var authorizationStatus: CLAuthorizationStatus = .notDetermined {
        didSet {
            authorizationStatusSubject.send(authorizationStatus)
        }
    }
    
    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        lastLocation = locations.last
    }
    
    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        // Handle location errors if needed
    }
    
    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        authorizationStatus = manager.authorizationStatus
    }
}

enum ExploreViewMode {
    case list
    case map
}

// Extensions for filter active count
extension DiveSiteFilters {
    var activeCount: Int {
        var count = 0
        if siteType != nil { count += 1 }
        if difficulty != nil { count += 1 }
        if let minDepth, minDepth > 0 { count += 1 }
        if maxDepth != nil { count += 1 }
        if let minRating, minRating > 0 { count += 1 }
        if country != nil { count += 1 }
        return count
    }
}

extension DiveCenterFilters {
    var activeCount: Int {
        var count = 0
        if city != nil { count += 1 }
        if country != nil { count += 1 }
        if let minRating, minRating > 0 { count += 1 }
        // serviceType / nitroxAvailable intentionally omitted until services data is reliable.
        if certificationAgency != nil { count += 1 }
        if languages != nil && !(languages?.isEmpty ?? true) { count += 1 }
        if maxPrice != nil { count += 1 }
        return count
    }
}

extension ShopFilters {
    var activeCount: Int {
        var count = 0
        if shopType != nil { count += 1 }
        if brands != nil && !(brands?.isEmpty ?? true) { count += 1 }
        if serviceAvailable == true { count += 1 }
        if let minRating, minRating > 0 { count += 1 }
        if country != nil { count += 1 }
        if region != nil { count += 1 }
        return count
    }
}
