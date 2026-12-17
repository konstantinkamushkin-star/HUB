//
//  ExploreDataService.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation
import CoreLocation

actor ExploreDataService {
    static let shared = ExploreDataService()
    
    private init() {}
    
    /// Server-side filters, sort, pagination, and total count (`GET /api/dive-sites/explore`).
    func getDiveSitesPage(
        filters: DiveSiteFilters,
        searchQuery: String,
        page: Int,
        limit: Int,
        sortOption: ExploreSortOption,
        userLocation: CLLocation?
    ) async throws -> (sites: [DiveSite], total: Int) {
        try await NetworkService.shared.getDiveSitesExplorePage(
            filters: filters,
            searchQuery: searchQuery,
            page: page,
            limit: limit,
            sortOption: sortOption,
            userLocation: userLocation
        )
    }

    /// Server-side filters, sort, pagination (`GET /api/v1/dive-centers/explore`).
    func getDiveCentersPage(
        filters: DiveCenterFilters,
        searchQuery: String,
        page: Int,
        limit: Int,
        sortOption: ExploreSortOption,
        userLocation: CLLocation?
    ) async throws -> (centers: [DiveCenter], total: Int) {
        try await NetworkService.shared.getDiveCentersExplorePage(
            filters: filters,
            searchQuery: searchQuery,
            page: page,
            limit: limit,
            sortOption: sortOption,
            userLocation: userLocation
        )
    }

    /// Server-side filters, sort, pagination (`GET /api/v1/shops/explore`).
    func getShopsPage(
        filters: ShopFilters,
        searchQuery: String,
        page: Int,
        limit: Int,
        sortOption: ExploreSortOption,
        userLocation: CLLocation?
    ) async throws -> (shops: [Shop], total: Int) {
        try await NetworkService.shared.getShopsExplorePage(
            filters: filters,
            searchQuery: searchQuery,
            page: page,
            limit: limit,
            sortOption: sortOption,
            userLocation: userLocation
        )
    }
}
