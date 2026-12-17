//
//  ExploreView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import MapKit

struct ExploreView: View {
    @StateObject private var viewModel = GenericExploreViewModel()
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var authService = AuthenticationService.shared
    @State private var showFilters = false
    @State private var selectedItem: (any ExploreItem)?
    @State private var mapRegion = MapRegion(
        center: CLLocationCoordinate2D(latitude: 25.7617, longitude: -80.1918),
        span: MKCoordinateSpan(latitudeDelta: 0.5, longitudeDelta: 0.5)
    )
    /// Bump when we intentionally move the Explore map camera (locate / ± / initial GPS).
    @State private var mapCameraRevision = 0
    @State private var didCenterExploreMapOnUser = false
    /// Пока `Date() < значения`, баннер «завершите профиль» скрыт (см. `UserDefaults`).
    @State private var completeProfileBannerHiddenUntil: Date?
    @State private var showSuggestNewDiveSite = false
    @FocusState private var isSearchFieldFocused: Bool
    @State private var addToTripTarget: AddToGroupTripTarget?
    
    var body: some View {
        exploreWithLifecycle
    }

    private var exploreWithSheets: some View {
        exploreNavigationShell
            .sheet(isPresented: $showFilters) {
                filterSheet
            }
            .sheet(isPresented: $showSuggestNewDiveSite) {
                DiveSiteContributionSheet(mode: .newSite)
            }
            .sheet(item: diveSiteDetailBinding) { site in
                NavigationStack {
                    DiveSiteDetailView(site: site)
                }
            }
            .sheet(item: diveCenterDetailBinding) { center in
                NavigationStack {
                    DiveCenterPublicView(center: center)
                }
            }
            .sheet(item: shopDetailBinding) { shop in
                NavigationStack {
                    ShopDetailView(shop: shop)
                }
            }
            .sheet(item: $addToTripTarget) { target in
                AddToGroupTripSheet(target: target)
            }
    }

    private var exploreWithLifecycle: some View {
        exploreWithSheets
            .onValueChange(of: viewModel.userLocation) { _, location in
                applyInitialMapRegionIfNeeded(location: location)
            }
            .task {
                viewModel.scheduleLoadData()
            }
            .onAppear {
                refreshCompleteProfileBannerSuppressionState()
                #if DEBUG
                if AppStoreScreenshot.openExploreMap {
                    applyDeepLinkExploreDiveSitesMap()
                }
                #endif
            }
            .onValueChange(of: authService.currentUser?.id) { _, _ in
                refreshCompleteProfileBannerSuppressionState()
            }
            .onReceive(NotificationCenter.default.publisher(for: .diveHubExploreApplyDiveSitesMap)) { _ in
                applyDeepLinkExploreDiveSitesMap()
            }
            .onValueChange(of: viewModel.currentViewMode) { _, mode in
                isSearchFieldFocused = false
                if mode == .map {
                    viewModel.loadMapSites(for: mapRegion)
                }
            }
            .onValueChange(of: mapRegion) { _, newRegion in
                if viewModel.currentViewMode == .map {
                    viewModel.loadMapSites(for: newRegion)
                }
            }
    }

    private var exploreNavigationShell: some View {
        NavigationStack {
            Group {
                if viewModel.currentViewMode == .map {
                    mapExploreLayout
                } else {
                    listExploreLayout
                }
            }
            .navigationTitle(localizationService.localizedString("explore"))
            .diveHubNavigationChrome()
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    exploreToolbarActions
                }
                ToolbarItemGroup(placement: .keyboard) {
                    Spacer()
                    Button(localizationService.localizedString("done")) {
                        isSearchFieldFocused = false
                    }
                }
            }
        }
    }

    private var diveSiteDetailBinding: Binding<DiveSite?> {
        Binding(
            get: { selectedItem as? DiveSite },
            set: { selectedItem = $0 }
        )
    }

    private var diveCenterDetailBinding: Binding<DiveCenter?> {
        Binding(
            get: { selectedItem as? DiveCenter },
            set: { selectedItem = $0 }
        )
    }

    private var shopDetailBinding: Binding<Shop?> {
        Binding(
            get: { selectedItem as? Shop },
            set: { selectedItem = $0 }
        )
    }

    /// Открыть категорию «Дайв-сайты» и режим карты (из рекомендаций в ленте и т.п.).
    private func applyDeepLinkExploreDiveSitesMap() {
        viewModel.selectedCategory = .diveSites
        viewModel.currentViewMode = .map
        didCenterExploreMapOnUser = false
        if let loc = viewModel.userLocation {
            mapRegion = MapRegion(
                center: loc.coordinate,
                span: MKCoordinateSpan(latitudeDelta: 0.35, longitudeDelta: 0.35)
            )
            mapCameraRevision += 1
            didCenterExploreMapOnUser = true
        }
    }
    
    private var isCompleteProfileBannerCurrentlySuppressed: Bool {
        guard let until = completeProfileBannerHiddenUntil else { return false }
        return Date() < until
    }
    
    private static let completeProfileBannerSuppressionSeconds: TimeInterval = 2 * 24 * 60 * 60
    
    private func completeProfileBannerUserDefaultsKey(userId: String) -> String {
        "explore_complete_profile_banner_hidden_until_\(userId)"
    }
    
    private func refreshCompleteProfileBannerSuppressionState() {
        guard let id = authService.currentUser?.id else {
            completeProfileBannerHiddenUntil = nil
            return
        }
        let raw = UserDefaults.standard.double(forKey: completeProfileBannerUserDefaultsKey(userId: id))
        guard raw > 0 else {
            completeProfileBannerHiddenUntil = nil
            return
        }
        let until = Date(timeIntervalSince1970: raw)
        if Date() >= until {
            UserDefaults.standard.removeObject(forKey: completeProfileBannerUserDefaultsKey(userId: id))
            completeProfileBannerHiddenUntil = nil
        } else {
            completeProfileBannerHiddenUntil = until
        }
    }
    
    private func suppressCompleteProfileBanner(forUserId userId: String) {
        let until = Date().addingTimeInterval(Self.completeProfileBannerSuppressionSeconds)
        UserDefaults.standard.set(until.timeIntervalSince1970, forKey: completeProfileBannerUserDefaultsKey(userId: userId))
        completeProfileBannerHiddenUntil = until
    }

    /// Карта на весь экран; поиск и фильтры — поверх. Клавиатура не сжимает шапку (иначе поле уезжает за navigation bar).
    private var mapExploreLayout: some View {
        ZStack(alignment: .top) {
            mapBody
                .ignoresSafeArea(.keyboard, edges: .bottom)

            VStack(spacing: 0) {
                exploreTopChrome
                    .background(.ultraThinMaterial)
                Spacer(minLength: 0)
            }
        }
    }

    private var listExploreLayout: some View {
        VStack(spacing: 0) {
            exploreTopChrome
            listOrLoadingContent
        }
    }

    @ViewBuilder
    private var exploreTopChrome: some View {
        #if DEBUG
        if !AppStoreScreenshot.isActive,
           let u = authService.currentUser,
           u.profileCompletionFraction() < 0.7,
           !isCompleteProfileBannerCurrentlySuppressed
        {
            completeProfileBanner(user: u)
        }
        #else
        if let u = authService.currentUser,
           u.profileCompletionFraction() < 0.7,
           !isCompleteProfileBannerCurrentlySuppressed
        {
            completeProfileBanner(user: u)
        }
        #endif

        categoryAndViewModeRow

        searchBar
            .padding(.horizontal)
            .padding(.bottom, showsQuickFilterChips ? 6 : 8)

        if showsQuickFilterChips {
            quickFilterChips
                .padding(.bottom, 6)
                .transition(.opacity.combined(with: .move(edge: .top)))
        }
    }

    private var showsQuickFilterChips: Bool {
        !isSearchFieldFocused
            && viewModel.currentViewMode == .list
            && viewModel.selectedCategory != .shops
    }

    private var categoryAndViewModeRow: some View {
        HStack(spacing: 8) {
            categorySegmentedControl
                .layoutPriority(1)
            compactViewModeToggle
        }
        .padding(.horizontal)
        .padding(.top, 4)
        .padding(.bottom, 4)
    }

    private var compactViewModeToggle: some View {
        HStack(spacing: 0) {
            compactViewModeButton(
                mode: .list,
                systemImage: "list.bullet",
                label: localizationService.localizedString("list")
            )
            compactViewModeButton(
                mode: .map,
                systemImage: "map",
                label: localizationService.localizedString("map")
            )
        }
        .padding(2)
        .background(Color(.tertiarySystemFill))
        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
    }

    private func compactViewModeButton(
        mode: ExploreViewMode,
        systemImage: String,
        label: String
    ) -> some View {
        let isSelected = viewModel.currentViewMode == mode
        return Button {
            viewModel.currentViewMode = mode
        } label: {
            Image(systemName: systemImage)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(isSelected ? Color.primary : Color.secondary)
                .frame(width: 32, height: 28)
                .background(
                    RoundedRectangle(cornerRadius: 6, style: .continuous)
                        .fill(isSelected ? Color(.secondarySystemBackground) : Color.clear)
                )
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }

    private func completeProfileBanner(user: User) -> some View {
        HStack(alignment: .top, spacing: 10) {
            NavigationLink {
                EditProfileView()
            } label: {
                VStack(alignment: .leading, spacing: 4) {
                    Text(localizationService.localizedString("completeProfileBannerTitle", table: "onboarding"))
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.primary)
                    Text(localizationService.localizedString("completeProfileBannerBody", table: "onboarding"))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isButton)

            Button {
                suppressCompleteProfileBanner(forUserId: user.id)
            } label: {
                Image(systemName: "xmark.circle.fill")
                    .font(.title3)
                    .symbolRenderingMode(.hierarchical)
                    .foregroundStyle(.secondary)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(localizationService.localizedString("completeProfileBannerDismiss", table: "onboarding"))
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.divePrimary.opacity(0.12))
        .clipShape(RoundedRectangle(cornerRadius: 10))
        .padding(.horizontal)
        .padding(.top, 4)
    }

    private func applyInitialMapRegionIfNeeded(location: CLLocation?) {
        guard !didCenterExploreMapOnUser, viewModel.currentViewMode == .map, let location else { return }
        didCenterExploreMapOnUser = true
        mapRegion = MapRegion(
            center: location.coordinate,
            span: MKCoordinateSpan(latitudeDelta: 0.35, longitudeDelta: 0.35)
        )
        mapCameraRevision += 1
    }
    
    private var categorySegmentedControl: some View {
        Picker("ui_profile_category".localized, selection: $viewModel.selectedCategory) {
            ForEach(ExploreCategory.allCases) { category in
                Text(localizationService.localizedString(category.tabNameKey, table: "explore"))
                    .tag(category)
            }
        }
        .pickerStyle(.segmented)
        .onValueChange(of: viewModel.selectedCategory) { oldValue, newValue in
            viewModel.switchCategory(newValue)
            if viewModel.currentViewMode == .map {
                viewModel.loadMapSites(for: mapRegion)
            }
        }
    }
    
    private var searchBar: some View {
        HStack {
            Image(systemName: "magnifyingglass")
                .foregroundColor(.secondary)
            TextField(
                localizationService.localizedString(
                    viewModel.selectedCategory.searchPlaceholderKey,
                    table: "explore"
                ),
                text: Binding(
                    get: { viewModel.currentSearchQuery },
                    set: { viewModel.search(query: $0) }
                )
            )
            .textFieldStyle(.plain)
            .focused($isSearchFieldFocused)
            .submitLabel(.search)
            .onSubmit {
                viewModel.scheduleLoadData(refresh: true)
            }
            
            if !viewModel.currentSearchQuery.isEmpty {
                Button(action: {
                    viewModel.search(query: "")
                }) {
                    Image(systemName: "xmark.circle.fill")
                        .foregroundColor(.secondary)
                }
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, viewModel.currentViewMode == .map ? 7 : 8)
        .background(Color(.secondarySystemBackground))
        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
        .animation(.easeInOut(duration: 0.2), value: isSearchFieldFocused)
    }
    
    private var quickFilterChips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                ForEach(quickFilters, id: \.self) { filter in
                    QuickFilterChip(
                        title: filter.title,
                        isActive: filter.isActive,
                        action: filter.action
                    )
                }
            }
            .padding(.horizontal)
        }
    }
    
    private var quickFilters: [QuickFilter] {
        switch viewModel.selectedCategory {
        case .diveSites:
            return [
                QuickFilter(
                    title: localizationService.localizedString("beginner", table: "explore"),
                    isActive: viewModel.diveSiteFilters.difficulty == .beginner,
                    action: {
                        if viewModel.diveSiteFilters.difficulty == .beginner {
                            viewModel.diveSiteFilters.difficulty = nil
                        } else {
                            viewModel.diveSiteFilters.difficulty = .beginner
                        }
                        viewModel.scheduleLoadData(refresh: true)
                    }
                ),
                QuickFilter(
                    title: localizationService.localizedString("reef", table: "explore"),
                    isActive: viewModel.diveSiteFilters.siteType == .reef,
                    action: {
                        if viewModel.diveSiteFilters.siteType == .reef {
                            viewModel.diveSiteFilters.siteType = nil
                        } else {
                            viewModel.diveSiteFilters.siteType = .reef
                        }
                        viewModel.scheduleLoadData(refresh: true)
                    }
                ),
                QuickFilter(
                    title: localizationService.localizedString("wreck", table: "explore"),
                    isActive: viewModel.diveSiteFilters.siteType == .wreck,
                    action: {
                        if viewModel.diveSiteFilters.siteType == .wreck {
                            viewModel.diveSiteFilters.siteType = nil
                        } else {
                            viewModel.diveSiteFilters.siteType = .wreck
                        }
                        viewModel.scheduleLoadData(refresh: true)
                    }
                )
            ]
        case .diveCenters:
            return [
                QuickFilter(
                    title: "PADI",
                    isActive: viewModel.diveCenterFilters.certificationAgency == "PADI",
                    action: {
                        if viewModel.diveCenterFilters.certificationAgency == "PADI" {
                            viewModel.diveCenterFilters.certificationAgency = nil
                        } else {
                            viewModel.diveCenterFilters.certificationAgency = "PADI"
                        }
                        viewModel.scheduleLoadData(refresh: true)
                    }
                ),
                QuickFilter(
                    title: "SSI",
                    isActive: viewModel.diveCenterFilters.certificationAgency == "SSI",
                    action: {
                        if viewModel.diveCenterFilters.certificationAgency == "SSI" {
                            viewModel.diveCenterFilters.certificationAgency = nil
                        } else {
                            viewModel.diveCenterFilters.certificationAgency = "SSI"
                        }
                        viewModel.scheduleLoadData(refresh: true)
                    }
                ),
                QuickFilter(
                    title: "CMAS",
                    isActive: viewModel.diveCenterFilters.certificationAgency == "CMAS",
                    action: {
                        if viewModel.diveCenterFilters.certificationAgency == "CMAS" {
                            viewModel.diveCenterFilters.certificationAgency = nil
                        } else {
                            viewModel.diveCenterFilters.certificationAgency = "CMAS"
                        }
                        viewModel.scheduleLoadData(refresh: true)
                    }
                )
            ]
        case .shops:
            return []
        }
    }
    
    private var exploreToolbarActions: some View {
        HStack(spacing: 2) {
            if authService.isAuthenticated {
                exploreToolbarIconButton(
                    systemImage: "plus.rectangle.on.folder",
                    label: localizationService.localizedString("toolbarSuggest", table: "explore"),
                    badge: nil,
                    action: { showSuggestNewDiveSite = true }
                )
            }
            exploreToolbarSortMenu
            exploreToolbarIconButton(
                systemImage: "slider.horizontal.3",
                label: localizationService.localizedString("toolbarFilter", table: "explore"),
                badge: viewModel.activeFilterCount > 0 ? viewModel.activeFilterCount : nil,
                action: { showFilters = true }
            )
        }
        .padding(.horizontal, 6)
        .padding(.vertical, 4)
        .background(.ultraThinMaterial, in: Capsule())
        .overlay(
            Capsule(style: .continuous)
                .strokeBorder(Color.primary.opacity(0.08), lineWidth: 0.5)
        )
    }

    private var exploreToolbarSortMenu: some View {
        Menu {
            ForEach(ExploreSortOption.allCases) { option in
                Button(action: {
                    viewModel.changeSortOption(option)
                }) {
                    HStack {
                        Label(option.displayName, systemImage: option.iconName)
                        if viewModel.currentSortOption == option {
                            Image(systemName: "checkmark")
                        }
                    }
                }
            }
        } label: {
            exploreToolbarIconLabel(
                systemImage: "arrow.up.arrow.down",
                badge: nil
            )
        }
        .accessibilityLabel(localizationService.localizedString("toolbarSort", table: "explore"))
    }

    private func exploreToolbarIconButton(
        systemImage: String,
        label: String,
        badge: Int?,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            exploreToolbarIconLabel(systemImage: systemImage, badge: badge)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }

    private func exploreToolbarIconLabel(systemImage: String, badge: Int?) -> some View {
        ZStack(alignment: .topTrailing) {
            Image(systemName: systemImage)
                .font(.system(size: 15, weight: .medium))
                .foregroundStyle(Color.divePrimary)
                .frame(width: 32, height: 28)

            if let badge, badge > 0 {
                Text("\(badge)")
                    .font(.system(size: 9, weight: .bold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 4)
                    .padding(.vertical, 1)
                    .background(Color.red)
                    .clipShape(Capsule())
                    .offset(x: 6, y: -4)
            }
        }
    }

    @ViewBuilder
    private var filterSheet: some View {
        switch viewModel.selectedCategory {
        case .diveSites:
            FilterView(filters: $viewModel.diveSiteFilters, diveSites: viewModel.diveSites)
                .onDisappear {
                    viewModel.scheduleLoadData(refresh: true)
                    if viewModel.currentViewMode == .map {
                        viewModel.loadMapSites(for: mapRegion)
                    }
                }
        case .diveCenters:
            DiveCenterFilterView(filters: $viewModel.diveCenterFilters, diveCenters: viewModel.diveCenters)
                .onDisappear {
                    viewModel.scheduleLoadData(refresh: true)
                    if viewModel.currentViewMode == .map {
                        viewModel.loadMapSites(for: mapRegion)
                    }
                }
        case .shops:
            ShopFilterView(filters: $viewModel.shopFilters, shops: viewModel.shops)
                .onDisappear {
                    viewModel.scheduleLoadData(refresh: true)
                    if viewModel.currentViewMode == .map {
                        viewModel.loadMapSites(for: mapRegion)
                    }
                }
        }
    }
    
    @ViewBuilder
    private var listOrLoadingContent: some View {
        if viewModel.isLoading && viewModel.diveSites.isEmpty && viewModel.diveCenters.isEmpty && viewModel.shops.isEmpty {
            ProgressView()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if let error = viewModel.error {
            errorView(error)
        } else if isCurrentCategoryEmpty && !viewModel.isLoading {
            exploreEmptyState
        } else {
            listView
        }
    }

    private var isCurrentCategoryEmpty: Bool {
        switch viewModel.selectedCategory {
        case .diveSites: return viewModel.diveSites.isEmpty
        case .diveCenters: return viewModel.diveCenters.isEmpty
        case .shops: return viewModel.shops.isEmpty
        }
    }

    private var isCurrentMapEmpty: Bool {
        switch viewModel.selectedCategory {
        case .diveSites: return viewModel.mapDiveSites.isEmpty
        case .diveCenters: return viewModel.mapDiveCenters.isEmpty
        case .shops: return viewModel.mapShops.isEmpty
        }
    }

    private var showsFilteredEmptyState: Bool {
        viewModel.activeFilterCount > 0 || !viewModel.currentSearchQuery.isEmpty
    }

    private var exploreEmptyState: some View {
        VStack(spacing: 16) {
            Image(systemName: "binoculars.fill")
                .font(.system(size: 48))
                .foregroundStyle(Color.divePrimary.opacity(0.85))
            Text(
                localizationService.localizedString(
                    showsFilteredEmptyState ? "emptyFiltersTitle" : emptyStateTitleKey,
                    table: "explore"
                )
            )
            .font(.headline)
            .multilineTextAlignment(.center)
            Text(
                localizationService.localizedString(
                    showsFilteredEmptyState ? "emptyFiltersBody" : emptyStateBodyKey,
                    table: "explore"
                )
            )
            .font(.subheadline)
            .foregroundStyle(.secondary)
            .multilineTextAlignment(.center)
            if showsFilteredEmptyState {
                Button(localizationService.localizedString("reset")) {
                    resetCurrentCategoryFilters()
                }
                .buttonStyle(.borderedProminent)
            }
        }
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var emptyStateTitleKey: String {
        switch viewModel.selectedCategory {
        case .diveSites: return "noDiveSitesFound"
        case .diveCenters: return "noDiveCentersFound"
        case .shops: return "noShopsFound"
        }
    }

    private var emptyStateBodyKey: String {
        switch viewModel.selectedCategory {
        case .diveSites: return "emptyCategoryBodySites"
        case .diveCenters: return "emptyCategoryBodyCenters"
        case .shops: return "emptyCategoryBodyShops"
        }
    }

    private func resetCurrentCategoryFilters() {
        switch viewModel.selectedCategory {
        case .diveSites:
            viewModel.diveSiteFilters = DiveSiteFilters()
        case .diveCenters:
            var filters = DiveCenterFilters()
            if let location = viewModel.userLocation {
                filters.centerLatitude = location.coordinate.latitude
                filters.centerLongitude = location.coordinate.longitude
                filters.maxDistance = 50
            }
            viewModel.diveCenterFilters = filters
        case .shops:
            var filters = ShopFilters()
            if let location = viewModel.userLocation {
                filters.centerLatitude = location.coordinate.latitude
                filters.centerLongitude = location.coordinate.longitude
            }
            viewModel.shopFilters = filters
        }
        viewModel.search(query: "")
        viewModel.scheduleLoadData(refresh: true)
        if viewModel.currentViewMode == .map {
            viewModel.loadMapSites(for: mapRegion)
        }
    }

    private var mapBody: some View {
        Group {
            if viewModel.isLoading && viewModel.mapDiveSites.isEmpty && viewModel.mapDiveCenters.isEmpty && viewModel.mapShops.isEmpty && viewModel.diveSites.isEmpty && viewModel.diveCenters.isEmpty && viewModel.shops.isEmpty {
                ProgressView()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if let error = viewModel.error, viewModel.mapDiveSites.isEmpty && viewModel.mapDiveCenters.isEmpty && viewModel.mapShops.isEmpty && viewModel.diveSites.isEmpty && viewModel.diveCenters.isEmpty && viewModel.shops.isEmpty {
                errorView(error)
            } else {
                ZStack {
                    mapView
                    if isCurrentMapEmpty && !viewModel.isLoading {
                        exploreEmptyState
                            .background(.ultraThinMaterial)
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var listView: some View {
        ScrollView {
            LazyVStack(spacing: 12) {
                switch viewModel.selectedCategory {
                case .diveSites:
                    ForEach(viewModel.diveSites, id: \.id) { site in
                        ListCard(
                            item: site,
                            category: .diveSites,
                            onTap: {
                                selectedItem = site
                            },
                            onAddToTrip: {
                                addToTripTarget = AddToGroupTripTarget(
                                    id: site.id,
                                    kind: .diveSite,
                                    title: site.exploreName
                                )
                            },
                            friendsVisited: friendsVisitedCount(for: site),
                            isRecommended: isRecommended(item: site),
                            distanceInMeters: distanceToItem(site)
                        )
                        .padding(.horizontal)
                        .onAppear {
                            if shouldLoadMore(for: site) {
                                Task {
                                    await viewModel.loadMore()
                                }
                            }
                        }
                    }
                case .diveCenters:
                    ForEach(viewModel.diveCenters, id: \.id) { center in
                        ListCard(
                            item: center,
                            category: .diveCenters,
                            onTap: {
                                selectedItem = center
                            },
                            onAddToTrip: nil,
                            friendsVisited: friendsVisitedCount(for: center),
                            isRecommended: isRecommended(item: center),
                            distanceInMeters: distanceToItem(center)
                        )
                        .padding(.horizontal)
                        .onAppear {
                            if shouldLoadMore(for: center) {
                                Task {
                                    await viewModel.loadMore()
                                }
                            }
                        }
                    }
                case .shops:
                    ForEach(viewModel.shops, id: \.id) { shop in
                        ListCard(
                            item: shop,
                            category: .shops,
                            onTap: {
                                selectedItem = shop
                            },
                            onAddToTrip: nil,
                            friendsVisited: nil,
                            isRecommended: false,
                            distanceInMeters: shopDistanceMeters(shop)
                        )
                        .padding(.horizontal)
                        .onAppear {
                            if shouldLoadMore(for: shop) {
                                Task {
                                    await viewModel.loadMore()
                                }
                            }
                        }
                    }
                }
                
                if viewModel.isLoading {
                    ProgressView()
                        .padding()
                }
            }
            .padding(.vertical)
        }
        .refreshable {
            await viewModel.loadData(refresh: true)
        }
        .scrollDismissesKeyboard(.interactively)
    }
    
    private var mapView: some View {
        GeometryReader { geo in
            // `geo.safeAreaInsets` учитывает системный таб-бар; запас — над картой с `ignoresSafeArea`.
            let mapChromeBottom = max(geo.safeAreaInsets.bottom + 12, 64)
            ZStack {
                ExploreMapView(
                    category: viewModel.selectedCategory,
                    diveSites: viewModel.mapDiveSites,
                    diveCenters: viewModel.mapDiveCenters,
                    shops: viewModel.mapShops,
                    onItemTapped: { item in
                        selectedItem = item
                    },
                    region: $mapRegion,
                    showsUserLocation: .constant(viewModel.userLocation != nil),
                    cameraRevision: mapCameraRevision
                )

                VStack {
                    Spacer()
                    HStack {
                        Spacer()
                        VStack(spacing: 10) {
                            MapChromeZoomCluster(onZoomIn: zoomIn, onZoomOut: zoomOut)
                            MapChromeLocateButton(action: centerOnUserLocation)
                        }
                        .padding(.trailing, 16)
                        .padding(.bottom, mapChromeBottom)
                    }
                }
                .onAppear {
                    applyInitialMapRegionIfNeeded(location: viewModel.userLocation)
                    viewModel.loadMapSites(for: mapRegion)
                }
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
    }
    
    private func zoomIn() {
        let currentSpan = mapRegion.span
        let newSpan = MKCoordinateSpan(
            latitudeDelta: currentSpan.latitudeDelta * 0.5,
            longitudeDelta: currentSpan.longitudeDelta * 0.5
        )
        mapRegion = MapRegion(
            center: mapRegion.center,
            span: newSpan
        )
        mapCameraRevision += 1
    }
    
    private func zoomOut() {
        let currentSpan = mapRegion.span
        let newSpan = MKCoordinateSpan(
            latitudeDelta: min(currentSpan.latitudeDelta * 2.0, 180.0),
            longitudeDelta: min(currentSpan.longitudeDelta * 2.0, 360.0)
        )
        mapRegion = MapRegion(
            center: mapRegion.center,
            span: newSpan
        )
        mapCameraRevision += 1
    }
    
    private func centerOnUserLocation() {
        guard let location = viewModel.userLocation else {
            return
        }
        mapRegion = MapRegion(
            center: location.coordinate,
            span: MKCoordinateSpan(latitudeDelta: 0.1, longitudeDelta: 0.1)
        )
        mapCameraRevision += 1
    }
    
    private func shouldLoadMore(for item: any ExploreItem) -> Bool {
        guard viewModel.hasMorePages[viewModel.selectedCategory] == true, !viewModel.isLoading else {
            return false
        }
        
        switch viewModel.selectedCategory {
        case .diveSites:
            guard let site = item as? DiveSite,
                  let index = viewModel.diveSites.firstIndex(where: { $0.id == site.id }) else {
                return false
            }
            return index >= viewModel.diveSites.count - 3
        case .diveCenters:
            guard let center = item as? DiveCenter,
                  let index = viewModel.diveCenters.firstIndex(where: { $0.id == center.id }) else {
                return false
            }
            return index >= viewModel.diveCenters.count - 3
        case .shops:
            guard let shop = item as? Shop,
                  let index = viewModel.shops.firstIndex(where: { $0.id == shop.id }) else {
                return false
            }
            return index >= viewModel.shops.count - 3
        }
    }
    
    private func friendsVisitedCount(for item: any ExploreItem) -> Int? {
        // Friends visit graph is not exposed by the API yet — hide the badge.
        _ = item
        return nil
    }
    
    private func isRecommended(item: any ExploreItem) -> Bool {
        // Heuristic until a dedicated recommendation endpoint exists:
        // well-rated places with enough reviews.
        item.reviewCount >= 3 && item.rating >= 4.5
    }
    
    private func distanceToItem(_ item: any ExploreItem) -> Double? {
        guard let userLocation = viewModel.userLocation else { return nil }
        let itemLocation = CLLocation(
            latitude: item.exploreLocation.latitude,
            longitude: item.exploreLocation.longitude
        )
        return userLocation.distance(from: itemLocation)
    }

    /// Hide absurd distances for online shops / missing coordinates.
    private func shopDistanceMeters(_ shop: Shop) -> Double? {
        if shop.type == .online { return nil }
        let lat = shop.location.latitude
        let lng = shop.location.longitude
        guard abs(lat) > 0.0001 || abs(lng) > 0.0001 else { return nil }
        return distanceToItem(shop)
    }
    
    private func errorView(_ error: Error) -> some View {
        VStack(spacing: 16) {
            Image(systemName: "exclamationmark.triangle")
                .font(.system(size: 50))
                .foregroundColor(.orange)
            Text(localizationService.localizedString("errorLoadingData"))
                .font(.headline)
            Text(NetworkError.userFacingMessage(error))
                .font(.caption)
                .foregroundColor(.secondary)
                .multilineTextAlignment(.center)
                .padding(.horizontal)
            Button(localizationService.localizedString("retry")) {
                viewModel.scheduleLoadData(refresh: true)
            }
            .buttonStyle(.borderedProminent)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

struct QuickFilter: Hashable {
    let title: String
    let isActive: Bool
    let action: () -> Void
    
    // Hashable conformance - use title as the hash value
    func hash(into hasher: inout Hasher) {
        hasher.combine(title)
        hasher.combine(isActive)
    }
    
    static func == (lhs: QuickFilter, rhs: QuickFilter) -> Bool {
        lhs.title == rhs.title && lhs.isActive == rhs.isActive
    }
}

struct QuickFilterChip: View {
    let title: String
    let isActive: Bool
    let action: () -> Void
    
    var body: some View {
        Button(action: action) {
            Text(title)
                .font(.caption2)
                .fontWeight(.medium)
                .padding(.horizontal, 10)
                .padding(.vertical, 5)
                .background(isActive ? Color.divePrimary : Color(.tertiarySystemFill))
                .foregroundColor(isActive ? .white : .primary)
                .clipShape(Capsule())
        }
    }
}

// Placeholder views for filters and detail
struct DiveCenterFilterView: View {
    @Binding var filters: DiveCenterFilters
    let diveCenters: [DiveCenter]
    @Environment(\.dismiss) var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var countryHelper = CountryLocalizationHelper.shared
    
    private var availableCountries: [String] {
        countryHelper.countriesForDiveCenterFilter(fallbackFrom: diveCenters.map(\.location.country))
    }

    private var availableTrainingSystems: [String] {
        var seen = Set<String>()
        var fromData: [String] = []
        for center in diveCenters {
            for token in CatalogContactFormatting.trainingSystemTokens(from: center.certificationAgency) {
                let key = token.lowercased()
                guard !seen.contains(key) else { continue }
                seen.insert(key)
                fromData.append(token)
            }
        }
        if !fromData.isEmpty {
            return fromData.sorted()
        }
        return CatalogContactFormatting.knownTrainingSystems
    }
    
    private var minRatingBinding: Binding<Double?> {
        Binding(
            get: { filters.minRating },
            set: { newValue in
                if let newValue, newValue > 0 {
                    filters.minRating = newValue
                } else {
                    filters.minRating = nil
                }
            }
        )
    }
    
    var body: some View {
        NavigationView {
            Form {
                Section(localizationService.localizedString("country", table: "explore")) {
                    if availableCountries.isEmpty {
                        Text(localizationService.localizedString("noOptionsAvailable", table: "common"))
                            .foregroundColor(.secondary)
                    } else {
                        Picker(localizationService.localizedString("country", table: "explore"), selection: Binding<String?>(
                            get: { filters.country },
                            set: { filters.country = $0 }
                        )) {
                            Text(localizationService.localizedString("all")).tag(String?.none)
                            ForEach(availableCountries, id: \.self) { country in
                                Text(countryHelper.getLocalizedCountryName(country)).tag(String?.some(country))
                            }
                        }
                    }
                }
                
                Section(localizationService.localizedString("rating", table: "explore")) {
                    HStack {
                        Text(localizationService.localizedString("minimumRating", table: "explore"))
                        Spacer()
                        TextField("0", value: minRatingBinding, format: .number)
                            .keyboardType(.decimalPad)
                            .multilineTextAlignment(.trailing)
                            .frame(width: 80)
                    }
                }

                Section(localizationService.localizedString("trainingSystems", table: "courses")) {
                    if availableTrainingSystems.isEmpty {
                        Text(localizationService.localizedString("noOptionsAvailable", table: "common"))
                            .foregroundColor(.secondary)
                    } else {
                        Picker(
                            localizationService.localizedString("trainingSystems", table: "courses"),
                            selection: Binding<String?>(
                                get: { filters.certificationAgency },
                                set: { filters.certificationAgency = $0 }
                            )
                        ) {
                            Text(localizationService.localizedString("all")).tag(String?.none)
                            ForEach(availableTrainingSystems, id: \.self) { agency in
                                Text(agency).tag(String?.some(agency))
                            }
                        }
                    }
                }
            }
            .onAppear {
                countryHelper.ensureLoaded()
                // Services (e.g. Nitrox) hidden until catalog centers expose reliable service data.
                filters.nitroxAvailable = nil
                filters.serviceType = nil
            }
            .navigationTitle(localizationService.localizedString("filters", table: "explore"))
            .diveHubNavigationChrome()
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(localizationService.localizedString("reset")) {
                        filters = DiveCenterFilters()
                    }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(localizationService.localizedString("apply")) {
                        dismiss()
                    }
                }
            }
        }
    }
}

struct ShopFilterView: View {
    @Binding var filters: ShopFilters
    let shops: [Shop]
    @Environment(\.dismiss) var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var countryHelper = CountryLocalizationHelper.shared
    @State private var availableRegions: [String] = []
    @State private var regionsLoadError: String?

    private var availableCountries: [String] {
        countryHelper.countriesForShopFilter(
            fallbackFrom: shops.compactMap(\.location.country)
        )
    }

    var body: some View {
        NavigationView {
            Form {
                Section(localizationService.localizedString("country", table: "explore")) {
                    if availableCountries.isEmpty {
                        Text(localizationService.localizedString("noOptionsAvailable", table: "common"))
                            .foregroundColor(.secondary)
                    } else {
                        Picker(
                            localizationService.localizedString("country", table: "explore"),
                            selection: Binding<String?>(
                                get: { filters.country },
                                set: { newValue in
                                    filters.country = newValue
                                    filters.region = nil
                                }
                            )
                        ) {
                            Text(localizationService.localizedString("all")).tag(String?.none)
                            ForEach(availableCountries, id: \.self) { country in
                                Text(countryHelper.getLocalizedCountryName(country)).tag(String?.some(country))
                            }
                        }
                    }
                }

                if filters.country != nil {
                    Section(localizationService.localizedString("region", table: "explore")) {
                        if let regionsLoadError, !regionsLoadError.isEmpty {
                            Text(regionsLoadError)
                                .font(.caption)
                                .foregroundColor(.red)
                        } else if availableRegions.isEmpty {
                            Text(localizationService.localizedString("noOptionsAvailable", table: "common"))
                                .foregroundColor(.secondary)
                        } else {
                            Picker(
                                localizationService.localizedString("region", table: "explore"),
                                selection: Binding<String?>(
                                    get: { filters.region },
                                    set: { filters.region = $0 }
                                )
                            ) {
                                Text(localizationService.localizedString("all")).tag(String?.none)
                                ForEach(availableRegions, id: \.self) { region in
                                    Text(countryHelper.getLocalizedRegionName(region, countryName: filters.country ?? ""))
                                        .tag(String?.some(region))
                                }
                            }
                        }
                    }
                }

                Section(localizationService.localizedString("type")) {
                    Picker("ui_explore_shop_type".localized, selection: Binding(
                        get: { filters.shopType },
                        set: { filters.shopType = $0 }
                    )) {
                        Text(localizationService.localizedString("all")).tag(ShopType?.none)
                        ForEach(ShopType.allCases, id: \.self) { type in
                            Text(type.displayName).tag(ShopType?.some(type))
                        }
                    }
                }

                Section(localizationService.localizedString("services")) {
                    Toggle(localizationService.localizedString("serviceAvailable", table: "explore"), isOn: Binding(
                        get: { filters.serviceAvailable ?? false },
                        set: { filters.serviceAvailable = $0 }
                    ))
                }
            }
            .onAppear {
                countryHelper.ensureLoaded()
            }
            .task(id: filters.country) {
                await loadRegions()
            }
            .navigationTitle(localizationService.localizedString("filters", table: "explore"))
            .diveHubNavigationChrome()
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(localizationService.localizedString("reset")) {
                        let lat = filters.centerLatitude
                        let lng = filters.centerLongitude
                        let maxDistance = filters.maxDistance
                        filters = ShopFilters()
                        filters.centerLatitude = lat
                        filters.centerLongitude = lng
                        filters.maxDistance = maxDistance
                    }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(localizationService.localizedString("apply")) {
                        dismiss()
                    }
                }
            }
        }
    }

    private func loadRegions() async {
        guard let country = filters.country?.trimmingCharacters(in: .whitespacesAndNewlines),
              !country.isEmpty else {
            availableRegions = []
            regionsLoadError = nil
            return
        }
        regionsLoadError = nil
        // Soft-fallback to in-memory shops only after a real empty catalog — not after try?-swallowed errors.
        do {
            let fromApi = try await NetworkService.shared.getRegionsFromShops(country: country)
            if !fromApi.isEmpty {
                availableRegions = fromApi
                return
            }
        } catch {
            regionsLoadError = NetworkError.userFacingMessage(error)
        }
        let fromShops = Array(
            Set(
                shops.compactMap { shop -> String? in
                    guard shop.location.country?.caseInsensitiveCompare(country) == .orderedSame else {
                        return nil
                    }
                    let city = shop.location.city?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                    return city.isEmpty ? nil : city
                }
            )
        ).sorted()
        if !fromShops.isEmpty {
            availableRegions = fromShops
            regionsLoadError = nil
        } else {
            availableRegions = []
            // Keep API error if set; otherwise empty is a true empty catalog.
        }
    }
}

struct ShopDetailView: View {
    let shop: Shop
    @StateObject private var localizationService = LocalizationService.shared
    @State private var showMessage = false
    @State private var displayShop: Shop
    @State private var claimPrefill: CatalogClaimPrefill?
    
    init(shop: Shop) {
        self.shop = shop
        _displayShop = State(initialValue: shop)
    }

    private var isCatalogListing: Bool {
        CatalogListingClaimSupport.shouldShowOwnerClaim(
            listingOnly: displayShop.listingOnly,
            isPartner: displayShop.isPartner,
            dataSource: displayShop.dataSource
        )
    }
    
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                CatalogListingLogoView(
                    name: displayShop.displayName,
                    photos: displayShop.photos,
                    website: displayShop.contactInfo?.website
                )

                // Title and rating — shop entity only (no courses / instructors / trips).
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(displayShop.displayName)
                            .font(.largeTitle)
                            .fontWeight(.bold)
                        if let city = displayShop.location.city, let country = displayShop.location.country, !city.isEmpty || !country.isEmpty {
                            Text([city, country].filter { !$0.isEmpty }.joined(separator: ", "))
                                .font(.subheadline)
                                .foregroundColor(.secondary)
                        }
                    }
                    Spacer()
                    VStack(alignment: .trailing, spacing: 2) {
                        HStack(spacing: 4) {
                            Image(systemName: "star.fill")
                                .foregroundColor(.yellow)
                            Text(String(format: "%.1f", displayShop.averageRating))
                                .fontWeight(.semibold)
                        }
                        Text("(\(displayShop.reviewCount) \(localizationService.localizedString("reviews", table: "common")))")
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                }

                if let address = displayShop.location.address, !address.isEmpty {
                    let cleaned = CatalogContactFormatting.cleanedAddress(address)
                    if !cleaned.isEmpty {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(localizationService.localizedString("location", table: "common"))
                                .font(.subheadline)
                                .fontWeight(.semibold)
                            Text(cleaned)
                                .font(.body)
                        }
                    }
                }

                if displayShop.branchLocations.count > 1 {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(localizationService.localizedString("addresses", table: "common"))
                            .font(.subheadline)
                            .fontWeight(.semibold)
                        ForEach(displayShop.branchLocations) { branch in
                            let line = CatalogContactFormatting.branchDisplayLine(
                                city: branch.city,
                                address: branch.address
                            )
                            if !line.isEmpty {
                                HStack(alignment: .top, spacing: 8) {
                                    Image(systemName: "mappin.circle.fill")
                                        .foregroundColor(.divePrimary)
                                        .font(.footnote)
                                        .padding(.top, 2)
                                    Text(line)
                                        .font(.body)
                                        .fixedSize(horizontal: false, vertical: true)
                                }
                            }
                        }
                    }
                }
                
                if let contact = displayShop.contactInfo {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(localizationService.localizedString("contacts", table: "common"))
                            .font(.subheadline)
                            .fontWeight(.semibold)
                        ForEach(DiveCenterPublicView.splitContactValues(contact.phone ?? ""), id: \.self) { phone in
                            if let url = CatalogContactFormatting.telURL(for: phone) {
                                Link(destination: url) {
                                    HStack(spacing: 4) {
                                        Image(systemName: "phone.fill")
                                        Text(phone)
                                    }
                                    .foregroundColor(.divePrimary)
                                }
                            }
                        }
                        if let email = contact.email, !email.isEmpty, let url = URL(string: "mailto:\(email)") {
                            Link(destination: url) {
                                HStack(spacing: 4) {
                                    Image(systemName: "envelope.fill")
                                    Text(email)
                                }
                                .foregroundColor(.divePrimary)
                            }
                        }
                        if let website = contact.website, !website.isEmpty,
                           let url = URL(string: website.hasPrefix("http") ? website : "https://\(website)") {
                            Link(destination: url) {
                                HStack(spacing: 4) {
                                    Image(systemName: "globe")
                                    Text(website)
                                }
                                .foregroundColor(.divePrimary)
                            }
                        }
                    }
                }

                // Partner shops may have a real description; never show dive-center booking copy.
                if !displayShop.listingOnly {
                    let cleaned = ShopDetailView.cleanedShopDescription(displayShop.displayDescription)
                    if !cleaned.isEmpty {
                        Text(cleaned)
                            .foregroundColor(.secondary)
                    }
                }
                
                if !displayShop.brands.isEmpty {
                    Text("\(localizationService.localizedString("shopBrands", table: "explore")): \(displayShop.brands.joined(separator: ", "))")
                        .font(.subheadline)
                }
                
                // Reviews only — shops never show dive-center partner sections.
                ReviewsSection(reviewableType: .shop, reviewableId: displayShop.id)

                if isCatalogListing {
                    CatalogListingClaimFooter(language: localizationService.currentLanguage) {
                        claimPrefill = CatalogClaimPrefill.from(shop: displayShop)
                    }
                }
            }
            .padding()
        }
        .navigationTitle(displayShop.displayName)
        .diveHubNavigationChrome()
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                if !isCatalogListing {
                    Button(action: { showMessage = true }) {
                        Image(systemName: "message.fill")
                    }
                }
            }
        }
        .task {
            // Always refresh full shop profile (contacts) from shops API — not dive-centers.
            if let fresh = try? await NetworkService.shared.getShop(id: shop.id) {
                displayShop = fresh
            }
        }
        .sheet(isPresented: $showMessage) {
            NavigationStack {
                BusinessChatLaunchView(
                    peerType: "shop",
                    peerId: displayShop.id,
                    title: displayShop.displayName
                )
            }
        }
        .sheet(item: $claimPrefill) { prefill in
            CatalogPartnerContactSheet(prefill: prefill)
        }
    }

    /// Strip dive-center booking boilerplate that catalog import used to paste onto shops.
    static func cleanedShopDescription(_ raw: String) -> String {
        var s = raw
        let patterns = [
            #"(?i)\s*Бронирование недоступно\.?"#,
            #"(?i)\s*Booking (is )?unavailable\.?"#,
            #"(?i)Данные взяты из открытых источников\.?\s*"#,
            #"(?i)Data from open sources\.?\s*"#,
        ]
        for p in patterns {
            if let re = try? NSRegularExpression(pattern: p) {
                s = re.stringByReplacingMatches(
                    in: s,
                    range: NSRange(s.startIndex..., in: s),
                    withTemplate: ""
                )
            }
        }
        return s.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

#Preview {
    ExploreView()
}
