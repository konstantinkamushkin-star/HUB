//
//  SocialTabView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import CoreLocation
import MapKit

struct SocialTabView: View {
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var socialViewModel = SocialViewModel()
    @State private var mainTab = 2

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker("", selection: $mainTab) {
                    Text(localizationService.localizedString("friends", table: "social")).tag(0)
                    Text(localizationService.localizedString("tracking", table: "social")).tag(1)
                    Text(localizationService.localizedString("findBuddyTab", table: "social")).tag(2)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.vertical, 8)

                switch mainTab {
                case 0:
                    FriendsView()
                case 1:
                    SocialFriendsTrackingView()
                default:
                    BuddyFindView(showsOwnNavigation: false)
                }
            }
            .navigationTitle(localizationService.localizedString("buddiesTitle", table: "social"))
            .navigationBarTitleDisplayMode(.large)
            .diveHubNavigationChrome()
        }
        .environmentObject(socialViewModel)
        .id(localizationService.currentLanguage)
    }
}

struct FriendsView: View {
    @EnvironmentObject private var viewModel: SocialViewModel
    @StateObject private var localizationService = LocalizationService.shared
    @State private var showAddFriend = false
    @State private var showFriendRequests = false
    @State private var searchText = ""
    @State private var unfriendErrorMessage: String?
    
    var body: some View {
        List {
            Section {
                Button(action: { showAddFriend = true }) {
                    HStack {
                        Image(systemName: "person.badge.plus")
                        Text(localizationService.localizedString("addFriend", table: "social"))
                    }
                }
                Button(action: { showFriendRequests = true }) {
                    HStack {
                        Image(systemName: "person.2.fill")
                        Text(localizationService.localizedString("friendRequests", table: "social"))
                    }
                }
            }
            
            Section(localizationService.localizedString("friends", table: "social")) {
                if viewModel.isLoading {
                    ProgressView()
                } else if let error = viewModel.error {
                    Text(NetworkError.userFacingMessage(error))
                        .foregroundColor(.red)
                } else if viewModel.friends.isEmpty {
                    Text(localizationService.localizedString("noFriends", table: "social"))
                        .foregroundColor(.secondary)
                        .font(.caption)
                } else {
                    ForEach(viewModel.friends) { friend in
                        NavigationLink(destination: UserProfileView(userId: friend.id)) {
                            FriendRow(friend: friend)
                        }
                        .swipeActions(edge: .trailing, allowsFullSwipe: false) {
                            Button(role: .destructive) {
                                Task {
                                    do {
                                        try await viewModel.unfriend(userId: friend.id)
                                    } catch {
                                        unfriendErrorMessage = NetworkError.userFacingMessage(error)
                                    }
                                }
                            } label: {
                                Label(
                                    localizationService.localizedString("unfriend", table: "social"),
                                    systemImage: "person.badge.minus"
                                )
                            }
                        }
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .searchable(text: $searchText, prompt: localizationService.localizedString("search", table: "common"))
        .alert(
            localizationService.localizedString("error", table: "common"),
            isPresented: Binding(
                get: { unfriendErrorMessage != nil },
                set: { if !$0 { unfriendErrorMessage = nil } }
            )
        ) {
            Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                unfriendErrorMessage = nil
            }
        } message: {
            Text(unfriendErrorMessage ?? "")
        }
        .task {
            await viewModel.loadFriends()
        }
        .sheet(isPresented: $showAddFriend) {
            AddFriendView()
                .environmentObject(viewModel)
                .onDisappear {
                    Task {
                        await viewModel.loadFriends()
                    }
                }
        }
        .sheet(isPresented: $showFriendRequests) {
            FriendRequestsView()
                .environmentObject(viewModel)
                .onDisappear {
                    Task {
                        await viewModel.loadFriends()
                    }
                }
        }
        .refreshable {
            await viewModel.loadFriends()
        }
    }
}

struct FriendRow: View {
    let friend: User
    
    var body: some View {
        HStack {
            AsyncImage(url: URL(string: NetworkService.shared.fullImageURL(from: friend.avatarURL) ?? "")) { image in
                image
                    .resizable()
                    .aspectRatio(contentMode: .fill)
            } placeholder: {
                Image(systemName: "person.circle.fill")
                    .foregroundColor(.secondary)
            }
            .frame(width: 50, height: 50)
            .clipShape(Circle())
            
            VStack(alignment: .leading) {
                Text(friend.displayName)
                    .font(.headline)
                Text(friend.role.displayName)
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
            
            Spacer()
        }
    }
}

struct GroupTripsView: View {
    var focusGroupTripId: String? = nil
    @StateObject private var viewModel = SocialViewModel()
    @StateObject private var localizationService = LocalizationService.shared
    @State private var showCreateTrip = false

    private var orderedTrips: [GroupTrip] {
        guard let focus = focusGroupTripId?.trimmingCharacters(in: .whitespacesAndNewlines),
              !focus.isEmpty else {
            return viewModel.groupTrips
        }
        return viewModel.groupTrips.sorted { a, b in
            (a.id == focus ? 0 : 1) < (b.id == focus ? 0 : 1)
        }
    }
    
    var body: some View {
        List {
            Section {
                Button(action: { showCreateTrip = true }) {
                    HStack {
                        Image(systemName: "plus.circle.fill")
                        Text(localizationService.localizedString("createTrip", table: "social"))
                    }
                }
            }
            
            Section(localizationService.localizedString("groupTrips", table: "social")) {
                if viewModel.isLoading && viewModel.groupTrips.isEmpty {
                    ProgressView()
                        .frame(maxWidth: .infinity)
                } else if let error = viewModel.error, viewModel.groupTrips.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(localizationService.localizedString("errorLoadingData", table: "errors"))
                            .font(.subheadline.weight(.semibold))
                        Text(NetworkError.userFacingMessage(error))
                            .font(.caption)
                            .foregroundColor(.secondary)
                        Button(localizationService.localizedString("retry")) {
                            Task { await viewModel.loadGroupTrips() }
                        }
                        .buttonStyle(.bordered)
                    }
                    .padding(.vertical, 4)
                } else if viewModel.groupTrips.isEmpty {
                    Text(localizationService.localizedString("noTrips", table: "social"))
                        .foregroundColor(.secondary)
                        .font(.caption)
                } else {
                    ForEach(orderedTrips) { trip in
                        GroupTripRow(trip: trip, viewModel: viewModel)
                            .listRowBackground(
                                focusGroupTripId == trip.id
                                    ? Color.accentColor.opacity(0.12)
                                    : Color(.secondarySystemGroupedBackground)
                            )
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .task {
            await viewModel.loadFriends()
            await viewModel.loadGroupTrips()
        }
        .onChange(of: focusGroupTripId) { _ in
            Task { await viewModel.loadGroupTrips() }
        }
        .sheet(isPresented: $showCreateTrip) {
            CreateGroupTripView()
                .environmentObject(viewModel)
        }
    }
}

struct GroupTripRow: View {
    let trip: GroupTrip
    @ObservedObject var viewModel: SocialViewModel
    @StateObject private var localizationService = LocalizationService.shared
    @State private var inviteBusy = false
    @State private var memberBusy = false
    @State private var inviteErrorMessage: String?
    @State private var memberErrorMessage: String?

    private var myUserId: String {
        AuthenticationService.shared.currentUser?.id ?? ""
    }

    private var isOrganizer: Bool {
        !myUserId.isEmpty && myUserId == trip.organizerId
    }

    private var canLeave: Bool {
        !myUserId.isEmpty && myUserId != trip.organizerId && trip.participants.contains(myUserId)
    }

    private func memberLabel(_ userId: String) -> String {
        if let friend = viewModel.friends.first(where: { $0.id == userId }) {
            return friend.displayName
        }
        if userId == myUserId {
            return localizationService.localizedString("you", table: "social")
        }
        return localizationService.localizedString("memberUnknown", table: "social")
    }
    
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(trip.name)
                .font(.headline)
            Text(trip.description ?? "")
                .font(.caption)
                .foregroundColor(.secondary)
            if trip.isPendingInvite {
                Text(localizationService.localizedString("invitePendingHint", table: "social"))
                    .font(.caption)
                    .foregroundColor(.secondary)
                HStack {
                    Button(localizationService.localizedString("acceptInvite", table: "social")) {
                        Task {
                            inviteBusy = true
                            inviteErrorMessage = nil
                            do {
                                try await viewModel.acceptGroupTripInvite(tripId: trip.id)
                            } catch {
                                inviteErrorMessage = NetworkError.userFacingMessage(error)
                            }
                            inviteBusy = false
                        }
                    }
                    .buttonStyle(.borderedProminent)
                    .disabled(inviteBusy)
                    Button(localizationService.localizedString("declineInvite", table: "social")) {
                        Task {
                            inviteBusy = true
                            inviteErrorMessage = nil
                            do {
                                try await viewModel.declineGroupTripInvite(tripId: trip.id)
                            } catch {
                                inviteErrorMessage = NetworkError.userFacingMessage(error)
                            }
                            inviteBusy = false
                        }
                    }
                    .buttonStyle(.bordered)
                    .disabled(inviteBusy)
                }
                if let inviteErrorMessage {
                    Text(inviteErrorMessage)
                        .font(.caption)
                        .foregroundColor(.red)
                }
            } else {
                HStack {
                    Label(
                        String(format: localizationService.localizedString("groupMembers", table: "social"), trip.participants.count),
                        systemImage: "person.2"
                    )
                    if !trip.pendingInvites.isEmpty {
                        Text("· \(String(format: localizationService.localizedString("groupPending", table: "social"), trip.pendingInvites.count))")
                    }
                    Spacer()
                    Text(trip.startDate, style: .date)
                }
                .font(.caption)
                .foregroundColor(.secondary)

                if canLeave {
                    Button(role: .destructive) {
                        Task {
                            memberBusy = true
                            memberErrorMessage = nil
                            do {
                                try await viewModel.leaveGroupTrip(tripId: trip.id)
                            } catch {
                                memberErrorMessage = NetworkError.userFacingMessage(error)
                            }
                            memberBusy = false
                        }
                    } label: {
                        Text(localizationService.localizedString("leaveTrip", table: "social"))
                    }
                    .buttonStyle(.bordered)
                    .disabled(memberBusy)
                }

                if isOrganizer {
                    ForEach(trip.participants.filter { $0 != trip.organizerId }, id: \.self) { userId in
                        HStack {
                            Text(memberLabel(userId))
                                .font(.caption)
                            Spacer()
                            Button(role: .destructive) {
                                Task {
                                    memberBusy = true
                                    memberErrorMessage = nil
                                    do {
                                        try await viewModel.removeGroupTripMember(
                                            tripId: trip.id,
                                            userId: userId
                                        )
                                    } catch {
                                        memberErrorMessage = NetworkError.userFacingMessage(error)
                                    }
                                    memberBusy = false
                                }
                            } label: {
                                Text(localizationService.localizedString("removeMember", table: "social"))
                            }
                            .buttonStyle(.bordered)
                            .disabled(memberBusy)
                        }
                    }
                }

                if let memberErrorMessage {
                    Text(memberErrorMessage)
                        .font(.caption)
                        .foregroundColor(.red)
                }
            }
        }
    }
}

struct SocialFriendsTrackingView: View {
    @EnvironmentObject private var viewModel: SocialViewModel
    @StateObject private var localizationService = LocalizationService.shared
    @ObservedObject private var locationSharing = LocationSharingService.shared
    @ObservedObject private var settingsService = SettingsService.shared

    @State private var mapRegion = MapRegion(
        center: CLLocationCoordinate2D(latitude: 20, longitude: 0),
        zoom: 3
    )
    @State private var cameraRevision = 0
    @State private var pins: [SocialMapPin] = []
    @State private var selectedPin: SocialMapPin?
    @State private var loadError: String?
    @State private var didCenterOnUser = false

    var body: some View {
        ZStack {
            SocialTrackingMapView(
                region: $mapRegion,
                cameraRevision: cameraRevision,
                pins: pins,
                showsUserLocation: locationSharing.lastFix != nil,
                autoFitToPins: true,
                onPinSelected: { selectedPin = $0 }
            )
            .ignoresSafeArea(edges: .bottom)

            VStack {
                if !settingsService.privacySettings.shareLocation {
                    sharingHintBanner
                        .padding(.horizontal, 12)
                        .padding(.top, 8)
                }
                Spacer()
                HStack {
                    Spacer()
                    VStack(spacing: 10) {
                        MapChromeZoomCluster(onZoomIn: zoomIn, onZoomOut: zoomOut)
                        MapChromeLocateButton(action: centerOnUser)
                    }
                    .padding(.trailing, 16)
                    .padding(.bottom, 24)
                }
            }

            VStack {
                Spacer()
                bottomCard
                    .padding(.horizontal, 12)
                    .padding(.bottom, 16)
            }
        }
        .task {
            locationSharing.ensureMapLocation()
            await viewModel.loadFriends()
            await refreshPins()
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 30_000_000_000)
                guard !Task.isCancelled else { break }
                await refreshPins()
            }
        }
        .onValueChange(of: locationSharing.lastFix?.coordinate.latitude) { _, _ in
            if !didCenterOnUser { centerOnUser() }
        }
    }

    private var sharingHintBanner: some View {
        NavigationLink(destination: PrivacySettingsView()) {
            HStack {
                Text(socialString("locationSharingHint"))
                    .font(.caption)
                    .foregroundColor(.secondary)
                    .multilineTextAlignment(.leading)
                Spacer()
                Text(socialString("openPrivacySettings"))
                    .font(.caption.weight(.semibold))
                    .foregroundColor(.accentColor)
            }
            .padding(12)
            .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    @ViewBuilder
    private var bottomCard: some View {
        if let pin = selectedPin {
            HStack(spacing: 12) {
                DiveHubUserAvatarView(avatarURL: pin.avatarUrl, size: 48)
                VStack(alignment: .leading, spacing: 4) {
                    Text(pin.displayName)
                        .font(.headline)
                    let subtitle = RelativeLocationAge.subtitle(distanceKm: pin.distanceKm, updatedAt: pin.updatedAt)
                    if !subtitle.isEmpty {
                        Text(subtitle)
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                }
                Spacer()
                NavigationLink(destination: UserProfileView(userId: pin.userId)) {
                    Text(socialString("viewProfile"))
                        .font(.subheadline.weight(.semibold))
                }
            }
            .padding(14)
            .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        } else if let loadError {
            Text(loadError)
                .font(.caption)
                .foregroundColor(.red)
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .onTapGesture { Task { await refreshPins() } }
        } else if locationSharing.lastFix == nil {
            Text(socialString("locationPermissionForMap"))
                .font(.caption)
                .foregroundColor(.secondary)
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .onTapGesture { locationSharing.ensureMapLocation() }
        } else if pins.isEmpty {
            Text(emptyTrackingText)
                .font(.caption)
                .foregroundColor(.secondary)
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
    }

    private var emptyTrackingText: String {
        let anyShares = viewModel.friends.contains { $0.shareLocation == true }
        if viewModel.friends.isEmpty || anyShares {
            return socialString("noFriendLocations")
        }
        return socialString("friendsLocationOffHint")
    }

    private func socialString(_ key: String) -> String {
        localizationService.localizedString(key, table: "social")
    }

    private func refreshPins() async {
        let fix = locationSharing.lastFix
        do {
            let locations = try await NetworkService.shared.getFriendLocations(
                lat: fix?.coordinate.latitude,
                lng: fix?.coordinate.longitude
            )
            pins = locations.map { pin in
                SocialMapPin(
                    id: pin.userId,
                    userId: pin.userId,
                    coordinate: CLLocationCoordinate2D(latitude: pin.latitude, longitude: pin.longitude),
                    displayName: pin.displayName,
                    avatarUrl: pin.avatarUrl,
                    kind: .friend,
                    distanceKm: pin.distanceKm,
                    updatedAt: pin.updatedAt
                )
            }
            loadError = nil
        } catch {
            if !NetworkError.isCancellation(error) {
                loadError = socialString("noFriendLocations")
            }
        }
    }

    private func centerOnUser() {
        guard let fix = locationSharing.lastFix else {
            locationSharing.ensureMapLocation()
            return
        }
        didCenterOnUser = true
        mapRegion = MapRegion(center: fix.coordinate, zoom: 10)
        cameraRevision += 1
    }

    private func zoomIn() {
        mapRegion = MapRegion(center: mapRegion.center, zoom: min(mapRegion.zoom + 1, 18))
        cameraRevision += 1
    }

    private func zoomOut() {
        mapRegion = MapRegion(center: mapRegion.center, zoom: max(mapRegion.zoom - 1, 2))
        cameraRevision += 1
    }
}

struct SocialDiscoverListSections: View {
    @EnvironmentObject private var viewModel: SocialViewModel
    @StateObject private var localizationService = LocalizationService.shared
    @ObservedObject private var locationSharing = LocationSharingService.shared

    @State private var mapRegion = MapRegion(
        center: CLLocationCoordinate2D(latitude: 20, longitude: 0),
        zoom: 3
    )
    @State private var cameraRevision = 0
    @State private var nearby: [DiscoverNearbyUser] = []
    @State private var discoverError: String?
    @State private var pendingIds: Set<String> = []
    @State private var didCenterOnUser = false
    @State private var openProfileUserId: String?

    var body: some View {
        Group {
            Section {
                NavigationLink(destination: AddFriendView().environmentObject(viewModel)) {
                    Label(
                        localizationService.localizedString("addFriend", table: "social"),
                        systemImage: "person.badge.plus"
                    )
                }
            }

            Section(localizationService.localizedString("diversNearby", table: "social")) {
                SocialTrackingMapView(
                    region: $mapRegion,
                    cameraRevision: cameraRevision,
                    pins: nearbyPins,
                    showsUserLocation: locationSharing.lastFix != nil,
                    autoFitToPins: false,
                    onPinSelected: { pin in
                        openProfileUserId = pin.userId
                    },
                    onRegionSettled: { region in
                        Task { await loadNearby(around: region) }
                    }
                )
                .frame(height: 220)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16))

                Text(localizationService.localizedString("mapExploreHint", table: "social"))
                    .font(.caption)
                    .foregroundColor(.secondary)

                if let discoverError {
                    Text(discoverError)
                        .font(.caption)
                        .foregroundColor(.red)
                } else if nearby.isEmpty {
                    Text(emptyDiscoverText)
                        .font(.caption)
                        .foregroundColor(.secondary)
                } else {
                    ForEach(nearby) { user in
                        discoverRow(user)
                    }
                }
            }
        }
        .diveHubNavigationDestination(item: $openProfileUserId) { id in
            UserProfileView(userId: id)
        }
        .task {
            locationSharing.ensureMapLocation()
            if let fix = await locationSharing.awaitMapLocationFix() {
                if !didCenterOnUser {
                    didCenterOnUser = true
                    mapRegion = MapRegion(center: fix.coordinate, zoom: 10)
                    cameraRevision += 1
                }
            }
            await loadNearby(around: mapRegion)
        }
        .onValueChange(of: locationSharing.lastFix?.coordinate.latitude) { _, _ in
            guard !didCenterOnUser, let fix = locationSharing.lastFix else { return }
            didCenterOnUser = true
            mapRegion = MapRegion(center: fix.coordinate, zoom: 10)
            cameraRevision += 1
        }
    }

    private var nearbyPins: [SocialMapPin] {
        nearby.map { user in
            SocialMapPin(
                id: user.userId,
                userId: user.userId,
                coordinate: CLLocationCoordinate2D(latitude: user.latitude, longitude: user.longitude),
                displayName: user.displayName,
                avatarUrl: user.avatarUrl,
                kind: .discover,
                distanceKm: user.distanceKm,
                updatedAt: user.updatedAt
            )
        }
    }

    private var emptyDiscoverText: String {
        if viewModel.friends.isEmpty {
            return localizationService.localizedString("discoverEmptyHint", table: "social")
        }
        return localizationService.localizedString("discoverEmptyWithFriendsHint", table: "social")
    }

    private func discoverRow(_ user: DiscoverNearbyUser) -> some View {
        HStack(spacing: 12) {
            NavigationLink(destination: UserProfileView(userId: user.userId)) {
                HStack(spacing: 12) {
                    DiveHubUserAvatarView(avatarURL: user.avatarUrl, size: 44)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(user.displayName)
                            .font(.headline)
                            .foregroundColor(.primary)
                        Text(RelativeLocationAge.subtitle(distanceKm: user.distanceKm, updatedAt: user.updatedAt))
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                }
            }
            Spacer()
            if pendingIds.contains(user.userId) {
                Text(localizationService.localizedString("pending", table: "social"))
                    .font(.caption)
                    .foregroundColor(.orange)
            } else {
                Button(localizationService.localizedString("addShort", table: "social")) {
                    Task {
                        do {
                            try await viewModel.sendFriendRequest(userId: user.userId)
                            pendingIds.insert(user.userId)
                        } catch {
                            pendingIds.insert(user.userId)
                        }
                    }
                }
                .buttonStyle(.bordered)
                .controlSize(.small)
            }
        }
    }

    private func loadNearby(around region: MapRegion) async {
        let radius = radiusKm(for: region)
        let from = locationSharing.lastFix
        do {
            let users = try await NetworkService.shared.discoverNearbyUsers(
                lat: region.center.latitude,
                lng: region.center.longitude,
                radiusKm: radius,
                fromLat: from?.coordinate.latitude,
                fromLng: from?.coordinate.longitude
            )
            let friendIds = Set(viewModel.friends.map(\.id))
            let myId = AuthenticationService.shared.currentUser?.id
            nearby = users.filter { $0.userId != myId && !friendIds.contains($0.userId) }
            discoverError = nil
        } catch {
            if !NetworkError.isCancellation(error) {
                // Keep last good pins; surface failure instead of fake “nobody nearby”.
                discoverError = NetworkError.userFacingMessage(error)
            }
        }
    }

    private func radiusKm(for region: MapRegion) -> Double {
        let halfSpanKm = (region.span.latitudeDelta / 2.0) * 111.32
        return min(max(halfSpanKm, 5), 20_015)
    }
}

struct AddFriendView: View {
    @Environment(\.dismiss) var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @EnvironmentObject private var viewModel: SocialViewModel
    @State private var searchText = ""
    @State private var searchResults: [User] = []
    @State private var isSearching = false
    @State private var errorMessage: String?
    
    var body: some View {
        NavigationStack {
            List {
                Section {
                    HStack {
                        TextField(localizationService.localizedString("searchByNameOrEmail", table: "social"), text: $searchText)
                            .onSubmit {
                                Task {
                                    await searchUsers()
                                }
                            }
                            .onValueChange(of: searchText) { oldValue, newValue in
                                // Auto-search when user types (debounced)
                                if !newValue.isEmpty && newValue.count >= 2 {
                                    Task {
                                        try? await Task.sleep(nanoseconds: 500_000_000) // 0.5 second delay
                                        if searchText == newValue { // Only search if text hasn't changed
                                            await searchUsers()
                                        }
                                    }
                                } else if newValue.isEmpty {
                                    searchResults = []
                                }
                            }
                        if isSearching {
                            ProgressView()
                                .padding(.leading, 8)
                        }
                        if !searchText.isEmpty && !isSearching {
                            Button(action: {
                                Task {
                                    await searchUsers()
                                }
                            }) {
                                Image(systemName: "magnifyingglass")
                            }
                        }
                    }
                }
                
                if let error = errorMessage {
                    Section {
                        Text(error)
                            .foregroundColor(.red)
                            .font(.caption)
                    }
                }
                
                Section(localizationService.localizedString("results", table: "social")) {
                    if searchResults.isEmpty && !searchText.isEmpty && !isSearching {
                        Text(localizationService.localizedString("noResults", table: "common"))
                            .foregroundColor(.secondary)
                            .font(.caption)
                    } else {
                        ForEach(searchResults, id: \.id) { user in
                            HStack {
                                AsyncImage(url: URL(string: NetworkService.shared.fullImageURL(from: user.avatarURL) ?? "")) { image in
                                    image.resizable().aspectRatio(contentMode: .fill)
                                } placeholder: {
                                    Image(systemName: "person.circle.fill")
                                }
                                .frame(width: 40, height: 40)
                                .clipShape(Circle())
                                
                                VStack(alignment: .leading) {
                                    Text(user.displayName)
                                        .font(.headline)
                                    Text(user.email)
                                        .font(.caption)
                                        .foregroundColor(.secondary)
                                }
                                
                                Spacer()
                                
                                Button(localizationService.localizedString("add")) {
                                    Task {
                                        await sendFriendRequest(userId: user.id)
                                    }
                                }
                                .buttonStyle(.bordered)
                            }
                            .id(user.id) // Explicit ID for SwiftUI updates
                        }
                    }
                }
            }
            .navigationTitle(localizationService.localizedString("addFriend", table: "social"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(localizationService.localizedString("done", table: "common")) {
                        dismiss()
                    }
                }
            }
        }
    }
    
    private func searchUsers() async {
        
        guard !searchText.isEmpty else {
            searchResults = []
            return
        }
        
        isSearching = true
        errorMessage = nil
        
        do {
            let results = try await NetworkService.shared.searchUsers(query: searchText)
            // Filter out current user on client side as well (double check)
            if let currentUserId = AuthenticationService.shared.currentUser?.id {
                searchResults = results.filter { $0.id != currentUserId }
            } else {
                searchResults = results
            }
        } catch let error as NetworkError {
            
            if case .serverError(404) = error {
                errorMessage = LocalizationService.shared.localizedString("noUsersMatched", table: "errors")
            } else {
                errorMessage = NetworkError.userFacingMessage(error)
            }
            searchResults = []
        } catch {
            errorMessage = NetworkError.userFacingMessage(error)
            searchResults = []
        }
        
        isSearching = false
    }
    
    private func sendFriendRequest(userId: String) async {
        do {
            try await viewModel.sendFriendRequest(userId: userId)
            // Remove from search results after sending request
            searchResults = searchResults.filter { $0.id != userId }
            errorMessage = nil
        } catch let error as FriendRequestError {
            // Even if request already exists, remove from search results
            searchResults = searchResults.filter { $0.id != userId }
            errorMessage = NetworkError.userFacingMessage(error)
        } catch let error as NetworkError {
            // If it's a 400 error (already exists), remove from results
            if case .serverError(400) = error {
                searchResults = searchResults.filter { $0.id != userId }
            }
            errorMessage = NetworkError.userFacingMessage(error)
        } catch {
            errorMessage = NetworkError.userFacingMessage(error)
        }
    }
}

struct CreateGroupTripView: View {
    @Environment(\.dismiss) var dismiss
    @EnvironmentObject private var viewModel: SocialViewModel
    @StateObject private var localizationService = LocalizationService.shared
    @State private var tripName = ""
    @State private var tripDescription = ""
    @State private var destination = ""
    @State private var startDate = Date()
    @State private var isSaving = false
    @State private var errorMessage: String?
    
    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField(localizationService.localizedString("tripName", table: "social"), text: $tripName)
                    TextField(localizationService.localizedString("description", table: "settings"), text: $tripDescription, axis: .vertical)
                        .lineLimit(3...6)
                    TextField(localizationService.localizedString("destination", table: "settings"), text: $destination)
                    DatePicker(localizationService.localizedString("startDate", table: "settings"), selection: $startDate, displayedComponents: .date)
                }
                if let errorMessage {
                    Section {
                        Text(errorMessage)
                            .foregroundStyle(.red)
                            .font(.subheadline)
                    }
                }
            }
            .navigationTitle(localizationService.localizedString("createTrip", table: "social"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(localizationService.localizedString("cancel", table: "common")) {
                        dismiss()
                    }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    if isSaving {
                        ProgressView()
                    } else {
                        Button(localizationService.localizedString("save", table: "common")) {
                            Task { await saveTrip() }
                        }
                        .disabled(tripName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }
                }
            }
        }
    }

    private func saveTrip() async {
        let name = tripName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty else { return }
        isSaving = true
        errorMessage = nil
        do {
            _ = try await viewModel.createGroupTrip(
                name: name,
                description: tripDescription,
                startDate: startDate,
                destination: destination
            )
            dismiss()
        } catch {
            errorMessage = NetworkError.userFacingMessage(error)
        }
        isSaving = false
    }
}

struct FriendRequestsView: View {
    @EnvironmentObject private var viewModel: SocialViewModel
    @StateObject private var localizationService = LocalizationService.shared
    @Environment(\.dismiss) var dismiss
    @State private var selectedTab = 0
    @State private var actionError: String?
    
    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker("", selection: $selectedTab) {
                    Text(localizationService.localizedString("received", table: "social")).tag(0)
                    Text(localizationService.localizedString("sent", table: "social")).tag(1)
                }
                .pickerStyle(.segmented)
                .padding()
                
                if selectedTab == 0 {
                    receivedRequestsView
                } else {
                    sentRequestsView
                }
            }
            .navigationTitle(localizationService.localizedString("friendRequests", table: "social"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(localizationService.localizedString("done", table: "common")) {
                        dismiss()
                    }
                }
            }
            .alert(
                localizationService.localizedString("error", table: "common"),
                isPresented: Binding(
                    get: { actionError != nil },
                    set: { if !$0 { actionError = nil } }
                )
            ) {
                Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                    actionError = nil
                }
            } message: {
                Text(actionError ?? "")
            }
            .task {
                await viewModel.loadReceivedFriendRequests()
                await viewModel.loadSentFriendRequests()
            }
        }
    }
    
    private var receivedRequestsView: some View {
        List {
            if viewModel.isLoading {
                ProgressView()
            } else if let error = viewModel.error {
                Text(NetworkError.userFacingMessage(error))
                    .foregroundColor(.red)
            } else if viewModel.receivedFriendRequests.isEmpty {
                Text(localizationService.localizedString("noPendingRequests", table: "social"))
                    .foregroundColor(.secondary)
                    .font(.caption)
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding()
            } else {
                ForEach(viewModel.receivedFriendRequests) { request in
                    FriendRequestRow(
                        user: request.user,
                        createdAt: request.createdAt,
                        onAccept: {
                            Task {
                                do {
                                    try await viewModel.acceptFriendRequest(userId: request.user.id)
                                    await viewModel.loadReceivedFriendRequests()
                                    await viewModel.loadFriends()
                                } catch {
                                    actionError = NetworkError.userFacingMessage(error)
                                }
                            }
                        },
                        onDecline: {
                            Task {
                                do {
                                    try await viewModel.declineFriendRequest(friendshipId: request.id)
                                    await viewModel.loadReceivedFriendRequests()
                                } catch {
                                    actionError = NetworkError.userFacingMessage(error)
                                }
                            }
                        },
                        showActions: true
                    )
                }
            }
        }
        .listStyle(.insetGrouped)
        .refreshable {
            await viewModel.loadReceivedFriendRequests()
        }
    }
    
    private var sentRequestsView: some View {
        List {
            if viewModel.isLoading {
                ProgressView()
            } else if let error = viewModel.error {
                Text(NetworkError.userFacingMessage(error))
                    .foregroundColor(.red)
            } else if viewModel.sentFriendRequests.isEmpty {
                Text(localizationService.localizedString("noSentRequests", table: "social"))
                    .foregroundColor(.secondary)
                    .font(.caption)
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding()
            } else {
                ForEach(viewModel.sentFriendRequests) { request in
                    FriendRequestRow(
                        user: request.user,
                        createdAt: request.createdAt,
                        onAccept: nil,
                        onDecline: nil,
                        showActions: false
                    )
                }
            }
        }
        .listStyle(.insetGrouped)
        .refreshable {
            await viewModel.loadSentFriendRequests()
        }
    }
}

struct FriendRequestRow: View {
    let user: User
    let createdAt: Date
    let onAccept: (() -> Void)?
    let onDecline: (() -> Void)?
    let showActions: Bool
    @StateObject private var localizationService = LocalizationService.shared
    
    var body: some View {
        HStack {
            AsyncImage(url: URL(string: NetworkService.shared.fullImageURL(from: user.avatarURL) ?? "")) { image in
                image
                    .resizable()
                    .aspectRatio(contentMode: .fill)
            } placeholder: {
                Image(systemName: "person.circle.fill")
                    .foregroundColor(.secondary)
            }
            .frame(width: 50, height: 50)
            .clipShape(Circle())
            
            VStack(alignment: .leading, spacing: 4) {
                Text(user.displayName)
                    .font(.headline)
                Text(user.email)
                    .font(.caption)
                    .foregroundColor(.secondary)
                Text(createdAt.formatted(date: .abbreviated, time: .omitted))
                    .font(.caption2)
                    .foregroundColor(.secondary)
            }
            
            Spacer()
            
            if showActions, let onAccept = onAccept, let onDecline = onDecline {
                HStack(spacing: 8) {
                    Button(action: onAccept) {
                        Image(systemName: "checkmark.circle.fill")
                            .foregroundColor(.green)
                            .font(.title2)
                    }
                    Button(action: onDecline) {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundColor(.red)
                            .font(.title2)
                    }
                }
            } else {
                Text(localizationService.localizedString("pending", table: "social"))
                    .font(.caption)
                    .foregroundColor(.orange)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(Color.orange.opacity(0.1))
                    .cornerRadius(8)
            }
        }
    }
}

#Preview {
    SocialTabView()
}
