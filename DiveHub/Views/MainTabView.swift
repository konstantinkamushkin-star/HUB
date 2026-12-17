//
//  MainTabView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI

struct MainTabView: View {
    @StateObject private var authService = AuthenticationService.shared
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var offlineDiveSync = OfflineDiveLogSyncMonitor.shared
    @StateObject private var locationSharing = LocationSharingService.shared
    @State private var selectedTab = 0
    @AppStorage("instructorModeEnabled") private var instructorModeEnabled = true
    @Environment(\.scenePhase) private var scenePhase

    private func shouldUseShopInterface(for user: User) -> Bool {
        if let dc = user.diveCenterId, !dc.isEmpty {
            return false
        }
        if user.role == .shopAdmin {
            return true
        }
        if let sid = user.shopId, !sid.isEmpty {
            return true
        }
        return false
    }

    var body: some View {
        Group {
            if let user = authService.currentUser {
                if shouldUseShopInterface(for: user) {
                    ShopTabView()
                } else if user.role.canManageCenter {
                    AdminTabView()
                } else if user.role == .instructor && instructorModeEnabled {
                    InstructorTabView()
                } else {
                    DiverTabView()
                }
            } else {
                DiverTabView()
            }
        }
        .task {
            PushNotificationBootstrap.requestAndRegister()
            if authService.isAuthenticated {
                offlineDiveSync.start()
            }
        }
        .onValueChange(of: authService.isAuthenticated) { authenticated in
            if authenticated {
                offlineDiveSync.start()
            } else {
                offlineDiveSync.stop()
            }
        }
        .onValueChange(of: scenePhase) { phase in
            if phase == .active, authService.isAuthenticated {
                offlineDiveSync.scheduleFlushOnForeground()
                AppDelegate.retryPendingPushTokenIfNeeded()
                let achScope = AchievementPersistence.scopeKey(
                    userId: authService.currentUser?.id
                )
                if AchievementPersistence.isServerSyncPending(scopeKey: achScope) {
                    Task { await AchievementRefreshService.shared.retryServerSync() }
                }
            }
        }
        .alert(
            localizationService.localizedString("error", table: "common"),
            isPresented: Binding(
                get: { offlineDiveSync.syncErrorMessage != nil },
                set: { if !$0 { offlineDiveSync.syncErrorMessage = nil } }
            )
        ) {
            let syncMessage = offlineDiveSync.syncErrorMessage ?? ""
            let ownerless = localizationService.localizedString("offlineOwnerless", table: "logbook")
            let wrongOwner = localizationService.localizedString("offlineWrongOwner", table: "logbook")
            if syncMessage == ownerless || syncMessage == wrongOwner
                || syncMessage.hasPrefix(ownerless) || syncMessage.hasPrefix(wrongOwner) {
                Button(localizationService.localizedString("signIn", table: "auth")) {
                    offlineDiveSync.syncErrorMessage = nil
                    authService.signOut()
                }
            }
            Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                offlineDiveSync.syncErrorMessage = nil
            }
        } message: {
            Text(offlineDiveSync.syncErrorMessage ?? "")
        }
        .alert(
            localizationService.localizedString("error", table: "common"),
            isPresented: Binding(
                get: { offlineDiveSync.feedPublishWarningMessage != nil },
                set: { if !$0 { offlineDiveSync.feedPublishWarningMessage = nil } }
            )
        ) {
            Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                offlineDiveSync.feedPublishWarningMessage = nil
            }
        } message: {
            Text(offlineDiveSync.feedPublishWarningMessage ?? "")
        }
        .alert(
            localizationService.localizedString("error", table: "common"),
            isPresented: Binding(
                get: { locationSharing.uploadErrorMessage != nil },
                set: { if !$0 { locationSharing.uploadErrorMessage = nil } }
            )
        ) {
            Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                locationSharing.uploadErrorMessage = nil
            }
        } message: {
            Text(locationSharing.uploadErrorMessage ?? "")
        }
        .onReceive(NotificationCenter.default.publisher(for: .instructorModeChanged)) { _ in
            // Force view refresh when instructor mode changes
        }
    }
}

// MARK: - Diver tabs (carousel, full-width bar)
// IA matches shipping diver shell: Explore · Feed · Logbook · Trips · Buddies
// Buddies = Friends + tracking map + find-by-place (old Social / Друзья).

struct DiverTabView: View {
    @StateObject private var localizationService = LocalizationService.shared
    @ObservedObject private var inboxUnread = InboxUnreadBadgeStore.shared
    @AppStorage(FeatureFlags.underwaterEditorKey) private var diveEditorEnabled = true
    @State private var selectedTab = 0 // default: Explore
    @Environment(\.displayScale) private var displayScale
    @Environment(\.scenePhase) private var scenePhase

    /// Entity deep-link destinations (`divehub://center/…`, shop, user, trip, …) — Android parity.
    @State private var deepLinkCenter: DiveCenter?
    @State private var deepLinkShop: Shop?
    @State private var deepLinkUserId: DeepLinkStringId?
    @State private var deepLinkInstructor: Instructor?
    @State private var deepLinkTrip: Trip?
    @State private var deepLinkTripShowBooking = false
    @State private var deepLinkHashtag: DeepLinkStringId?
    @State private var deepLinkSearchQuery: DeepLinkStringId?
    @State private var deepLinkChatPeer: DeepLinkChatPeer?
    @State private var deepLinkChatConversation: ChatConversation?
    @State private var deepLinkMyBookings: DeepLinkBookingNav?
    @State private var deepLinkAdminBookings: DeepLinkBookingNav?
    @State private var deepLinkError: String?

    private struct DeepLinkStringId: Identifiable {
        let id: String
    }

    private struct DeepLinkChatPeer: Identifiable {
        let id = UUID()
        let peerType: String
        let peerId: String
    }

    private struct DeepLinkBookingNav: Identifiable {
        let id = UUID()
        let bookingId: String?
    }

    private var tabContentBottomPad: CGFloat {
        DiveHubCarouselTabBar.contentBottomInset(displayScale: displayScale)
    }

    private func carouselItems() -> [CarouselTabItem] {
        var items: [CarouselTabItem] = [
            CarouselTabItem(
                id: 0,
                title: localizationService.localizedString("explore", table: "common"),
                systemImage: "magnifyingglass",
                accessibilityLabel: nil
            ),
            CarouselTabItem(
                id: 1,
                title: localizationService.localizedString("feed", table: "feed"),
                systemImage: "newspaper",
                accessibilityLabel: nil
            ),
            CarouselTabItem(
                id: 2,
                title: localizationService.localizedString("logbook", table: "common"),
                systemImage: "book",
                accessibilityLabel: nil
            ),
            CarouselTabItem(
                id: 3,
                title: localizationService.localizedString("trips", table: "common"),
                systemImage: "airplane",
                accessibilityLabel: nil
            ),
            CarouselTabItem(
                id: 4,
                title: localizationService.localizedString("buddiesTitle", table: "social"),
                systemImage: "person.2",
                accessibilityLabel: nil
            ),
        ]
        let messagesBadge = inboxUnread.messagesTabBadge
        if diveEditorEnabled {
            items.append(
                CarouselTabItem(
                    id: 5,
                    title: localizationService.localizedString("messages", table: "common"),
                    systemImage: "message",
                    accessibilityLabel: nil,
                    badgeCount: messagesBadge > 0 ? messagesBadge : nil
                )
            )
            items.append(
                CarouselTabItem(
                    id: 6,
                    title: localizationService.localizedString("diveEditorTabShort", table: "imageEditing"),
                    systemImage: "camera.filters",
                    accessibilityLabel: localizationService.localizedString("diveEditorTabTitle", table: "imageEditing")
                )
            )
            items.append(
                CarouselTabItem(
                    id: 7,
                    title: localizationService.localizedString("profile", table: "common"),
                    systemImage: "person.circle",
                    accessibilityLabel: nil
                )
            )
        } else {
            items.append(
                CarouselTabItem(
                    id: 5,
                    title: localizationService.localizedString("messages", table: "common"),
                    systemImage: "message",
                    accessibilityLabel: nil,
                    badgeCount: messagesBadge > 0 ? messagesBadge : nil
                )
            )
            items.append(
                CarouselTabItem(
                    id: 6,
                    title: localizationService.localizedString("profile", table: "common"),
                    systemImage: "person.circle",
                    accessibilityLabel: nil
                )
            )
        }
        return items
    }

    var body: some View {
        ZStack(alignment: .bottom) {
            tabContent
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .padding(.bottom, tabContentBottomPad)

            DiveHubCarouselTabBar(
                items: carouselItems(),
                selectedTab: $selectedTab,
                visibleColumnBasis: 5,
                scrollAnchorNonce: carouselItems().count + (diveEditorEnabled ? 1 : 0)
            )
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .ignoresSafeArea(edges: .bottom)
        .tint(.divePrimary)
        .diveHubSelectionHaptic(trigger: selectedTab)
        .id(localizationService.currentLanguage)
        .onValueChange(of: diveEditorEnabled) { on in
            if on {
                if selectedTab == 6 { selectedTab = 7 }
            } else {
                if selectedTab == 7 { selectedTab = 6 }
                else if selectedTab == 6 { selectedTab = 4 }
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: .diveHubNavigateToExploreDiveSitesMap)) { _ in
            selectedTab = 0
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.05) {
                NotificationCenter.default.post(name: .diveHubExploreApplyDiveSitesMap, object: nil)
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: .diveHubNavigateToSocial)) { _ in
            selectedTab = 4
        }
        .onReceive(NotificationCenter.default.publisher(for: .diveHubOpenURL)) { note in
            guard let url = note.object as? URL else { return }
            if handleDiveHubDeepLink(url) {
                DiveHubDeepLinkBus.acknowledge(url)
            }
        }
        .onAppear {
            AppIconBadgeSync.syncFromServer()
            if let url = DiveHubDeepLinkBus.peekPending(), handleDiveHubDeepLink(url) {
                DiveHubDeepLinkBus.acknowledge(url)
            }
        }
        .onValueChange(of: scenePhase) { phase in
            if phase == .active {
                AppIconBadgeSync.syncFromServer()
            }
        }
        .onValueChange(of: selectedTab) { newTab in
            // Leaving Messages after reading — refresh tab badge from server.
            if newTab != 5 {
                AppIconBadgeSync.syncFromServer()
            }
        }
        .task {
            // Lightweight poll so the Messages tab badge stays fresh while idle.
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 45_000_000_000)
                guard !Task.isCancelled else { break }
                AppIconBadgeSync.syncFromServer()
            }
        }
        .sheet(item: $deepLinkCenter) { center in
            NavigationStack {
                DiveCenterPublicView(center: center)
            }
        }
        .sheet(item: $deepLinkShop) { shop in
            NavigationStack {
                ShopDetailView(shop: shop)
            }
        }
        .sheet(item: $deepLinkUserId) { wrapped in
            NavigationStack {
                UserProfileView(userId: wrapped.id)
            }
        }
        .sheet(item: $deepLinkInstructor) { instructor in
            NavigationStack {
                InstructorDetailView(instructor: instructor)
            }
        }
        .sheet(item: $deepLinkTrip) { trip in
            NavigationStack {
                TripDetailView(trip: trip, showBooking: $deepLinkTripShowBooking)
            }
        }
        .sheet(item: $deepLinkHashtag) { wrapped in
            NavigationStack {
                HashtagFeedView(hashtag: wrapped.id)
            }
        }
        .sheet(item: $deepLinkSearchQuery) { wrapped in
            SearchView(initialQuery: wrapped.id)
        }
        .sheet(item: $deepLinkChatPeer) { peer in
            NavigationStack {
                BusinessChatLaunchView(
                    peerType: peer.peerType,
                    peerId: peer.peerId,
                    title: localizationService.localizedString("messages", table: "common")
                )
            }
        }
        .sheet(item: $deepLinkChatConversation) { conversation in
            NavigationStack {
                ChatDetailView(conversation: conversation)
            }
        }
        .sheet(item: $deepLinkMyBookings) { nav in
            NavigationStack {
                MyBookingsView(initialBookingId: nav.bookingId)
            }
        }
        .sheet(item: $deepLinkAdminBookings) { nav in
            NavigationStack {
                BookingManagementView(initialBookingId: nav.bookingId)
            }
        }
        .alert(
            localizationService.localizedString("error", table: "common"),
            isPresented: Binding(
                get: { deepLinkError != nil },
                set: { if !$0 { deepLinkError = nil } }
            )
        ) {
            Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                deepLinkError = nil
            }
        } message: {
            Text(deepLinkError ?? "")
        }
    }

    private func bookingIdQuery(_ url: URL) -> String? {
        guard let raw = URLComponents(url: url, resolvingAgainstBaseURL: false)?
            .queryItems?
            .first(where: { $0.name.lowercased() == "bookingid" })?
            .value?
            .trimmingCharacters(in: .whitespacesAndNewlines),
              !raw.isEmpty else { return nil }
        return raw
    }

    private func firstPathOrQueryId(_ url: URL) -> String? {
        if let q = URLComponents(url: url, resolvingAgainstBaseURL: false)?
            .queryItems?
            .first(where: { $0.name.lowercased() == "id" })?
            .value?
            .trimmingCharacters(in: .whitespacesAndNewlines),
           !q.isEmpty {
            return q
        }
        let segments = url.pathComponents.filter { $0 != "/" }
        guard let raw = segments.first else { return nil }
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed
    }

    @discardableResult
    private func handleDiveHubDeepLink(_ url: URL) -> Bool {
        let host = (url.host ?? "").lowercased()
        switch host {
        case "feed":
            selectedTab = 1
            return true
        case "logbook":
            selectedTab = 2
            return true
        case "social":
            let groupTripId = URLComponents(url: url, resolvingAgainstBaseURL: false)?
                .queryItems?
                .first(where: { $0.name.lowercased() == "grouptripid" })?
                .value?
                .trimmingCharacters(in: .whitespacesAndNewlines)
            if let groupTripId, !groupTripId.isEmpty {
                // Group trips live on Trips hub (UserTripsHubView), not Social.
                DiveHubDeepLinkBus.setPendingGroupTripId(groupTripId)
                selectedTab = 3
            } else {
                selectedTab = 4
            }
            return true
        case "profile":
            selectedTab = diveEditorEnabled ? 7 : 6
            return true
        case "explore", "home":
            selectedTab = 0
            return true
        case "map":
            selectedTab = 0
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.05) {
                NotificationCenter.default.post(name: .diveHubExploreApplyDiveSitesMap, object: nil)
            }
            return true
        case "chat":
            selectedTab = 5
            let comps = URLComponents(url: url, resolvingAgainstBaseURL: false)
            let conversationId = comps?.queryItems?.first(where: { $0.name.lowercased() == "conversationid" })?.value?
                .trimmingCharacters(in: .whitespacesAndNewlines)
            let peerId = comps?.queryItems?.first(where: { $0.name == "peerId" })?.value?
                .trimmingCharacters(in: .whitespacesAndNewlines)
            let peerType = comps?.queryItems?.first(where: { $0.name == "peerType" })?.value?
                .trimmingCharacters(in: .whitespacesAndNewlines) ?? "user"
            if let conversationId, !conversationId.isEmpty {
                deepLinkChatConversation = ChatConversation.deepLinkStub(id: conversationId)
            } else if let peerId, !peerId.isEmpty {
                deepLinkChatPeer = DeepLinkChatPeer(peerType: peerType.isEmpty ? "user" : peerType, peerId: peerId)
            }
            return true
        case "trip", "trips":
            selectedTab = 3
            let groupTripId = URLComponents(url: url, resolvingAgainstBaseURL: false)?
                .queryItems?
                .first(where: { $0.name.lowercased() == "grouptripid" })?
                .value?
                .trimmingCharacters(in: .whitespacesAndNewlines)
            if let groupTripId, !groupTripId.isEmpty {
                DiveHubDeepLinkBus.setPendingGroupTripId(groupTripId)
            } else if let id = firstPathOrQueryId(url) {
                Task { await openDeepLinkTrip(id: id) }
            }
            return true
        case "dive_center", "center":
            if let id = firstPathOrQueryId(url) {
                Task { await openDeepLinkCenter(id: id) }
            }
            return true
        case "shop", "shops":
            if let id = firstPathOrQueryId(url) {
                Task { await openDeepLinkShop(id: id) }
            }
            return true
        case "user":
            if let id = firstPathOrQueryId(url) {
                deepLinkUserId = DeepLinkStringId(id: id)
            }
            return true
        case "instructor":
            if let id = firstPathOrQueryId(url) {
                Task { await openDeepLinkInstructor(id: id) }
            }
            return true
        case "search":
            selectedTab = 0
            let q = URLComponents(url: url, resolvingAgainstBaseURL: false)?
                .queryItems?
                .first(where: { $0.name.lowercased() == "q" })?
                .value?
                .trimmingCharacters(in: .whitespacesAndNewlines)
            if let q, !q.isEmpty {
                deepLinkSearchQuery = DeepLinkStringId(id: q)
            }
            return true
        case "hashtag":
            selectedTab = 1
            let rawTag = (firstPathOrQueryId(url) ?? url.lastPathComponent)
                .trimmingCharacters(in: .whitespacesAndNewlines)
            if !rawTag.isEmpty, rawTag != "/" {
                deepLinkHashtag = DeepLinkStringId(id: rawTag)
            }
            return true
        case "bookings":
            selectedTab = diveEditorEnabled ? 7 : 6
            deepLinkMyBookings = DeepLinkBookingNav(bookingId: bookingIdQuery(url))
            return true
        case "admin_bookings":
            // Partner surface; diver shell still opens management (API enforces access).
            deepLinkAdminBookings = DeepLinkBookingNav(bookingId: bookingIdQuery(url))
            return true
        default:
            selectedTab = 5
            return true
        }
    }

    private func openDeepLinkCenter(id: String) async {
        do {
            let center = try await NetworkService.shared.getDiveCenter(id: id)
            await MainActor.run { deepLinkCenter = center }
        } catch {
            await MainActor.run { deepLinkError = NetworkError.userFacingMessage(error) }
        }
    }

    private func openDeepLinkShop(id: String) async {
        do {
            let shop = try await NetworkService.shared.getShop(id: id)
            await MainActor.run { deepLinkShop = shop }
        } catch {
            await MainActor.run { deepLinkError = NetworkError.userFacingMessage(error) }
        }
    }

    private func openDeepLinkTrip(id: String) async {
        do {
            let trip = try await NetworkService.shared.getTrip(id: id)
            await MainActor.run {
                deepLinkTripShowBooking = false
                deepLinkTrip = trip
            }
        } catch {
            await MainActor.run { deepLinkError = NetworkError.userFacingMessage(error) }
        }
    }

    private func openDeepLinkInstructor(id: String) async {
        do {
            let user = try await NetworkService.shared.getUser(userId: id)
            let instructor = Instructor(
                id: id,
                userId: id,
                name: user.displayName,
                avatarURL: user.avatarURL,
                certifications: user.certificationLevel.map { [$0] } ?? [],
                languages: user.diverProfile?.languagesSpoken ?? [],
                bio: user.bio
            )
            await MainActor.run { deepLinkInstructor = instructor }
        } catch {
            await MainActor.run { deepLinkError = NetworkError.userFacingMessage(error) }
        }
    }

    @ViewBuilder
    private var tabContent: some View {
        switch selectedTab {
        case 0:
            ExploreView()
        case 1:
            FeedView()
        case 2:
            LogbookTabView()
        case 3:
            NavigationStack {
                UserTripsHubView()
            }
        case 4:
            SocialTabView()
        case 5:
            NavigationStack {
                ChatHubView()
            }
        case 6:
            if diveEditorEnabled {
                NavigationStack {
                    DiveEditorTabView()
                }
            } else {
                ProfileTabView()
            }
        case 7:
            ProfileTabView()
        default:
            SocialTabView()
        }
    }
}

#Preview {
    MainTabView()
}
