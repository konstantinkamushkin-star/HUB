//
//  AdminTabView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI

struct AdminTabView: View {
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var authService = AuthenticationService.shared
    @State private var selectedTab = 0
    @State private var revealedTabs: Set<String> = []
    @State private var deepLinkAdminBookings: DeepLinkBookingNav?
    @State private var deepLinkMyBookings: DeepLinkBookingNav?
    @State private var deepLinkChatConversation: ChatConversation?
    @State private var deepLinkChatPeer: DeepLinkChatPeer?
    @Environment(\.displayScale) private var displayScale

    private struct DeepLinkBookingNav: Identifiable {
        let id = UUID()
        let bookingId: String?
    }

    private struct DeepLinkChatPeer: Identifiable {
        let id = UUID()
        let peerType: String
        let peerId: String
    }

    private var isSuperAdmin: Bool {
        authService.currentUser?.role == .superAdmin
    }

    private var diveCenterLayout: AdminDashboardLayoutPayload {
        authService.currentUser?.diverProfile?.adminDashboardLayout ?? AdminDashboardLayoutPayload()
    }

    private var visibleDiveCenterTabKeys: [String] {
        PartnerShellTab.visibleKeys(from: diveCenterLayout, revealed: revealedTabs)
    }

    private var bottomBarScrollNonce: Int {
        var hasher = Hasher()
        hasher.combine(visibleDiveCenterTabKeys)
        hasher.combine(diveCenterLayout.bottomBarHiddenTabs ?? [])
        hasher.combine(diveCenterLayout.bottomBarOrder ?? [])
        return hasher.finalize()
    }

    private var tabContentBottomPad: CGFloat {
        DiveHubCarouselTabBar.contentBottomInset(displayScale: displayScale)
    }

    var body: some View {
        Group {
            if isSuperAdmin {
                superAdminShell
            } else {
                diveCenterAdminShell
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .ignoresSafeArea(edges: .bottom)
        .tint(.divePrimary)
        .diveHubSelectionHaptic(trigger: selectedTab)
        .onValueChange(of: bottomBarScrollNonce) { _ in
            if selectedTab >= visibleDiveCenterTabKeys.count {
                selectedTab = max(0, visibleDiveCenterTabKeys.count - 1)
            }
        }
        .onValueChange(of: visibleDiveCenterTabKeys.count) { newCount in
            if selectedTab >= newCount {
                selectedTab = max(0, newCount - 1)
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: .diveHubNavigateToExploreDiveSitesMap)) { _ in
            guard !isSuperAdmin else { return }
            navigateDiveCenter(to: "explore")
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.05) {
                NotificationCenter.default.post(name: .diveHubExploreApplyDiveSitesMap, object: nil)
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: .diveHubNavigateToSocial)) { _ in
            guard !isSuperAdmin else { return }
            navigateDiveCenter(to: "chats")
        }
        .onReceive(NotificationCenter.default.publisher(for: .diveHubOpenURL)) { note in
            guard let url = note.object as? URL else { return }
            if handleDiveHubDeepLink(url) {
                DiveHubDeepLinkBus.acknowledge(url)
            }
        }
        .onAppear {
            if let url = DiveHubDeepLinkBus.peekPending(), handleDiveHubDeepLink(url) {
                DiveHubDeepLinkBus.acknowledge(url)
            }
        }
        .sheet(item: $deepLinkAdminBookings) { nav in
            NavigationStack {
                BookingManagementView(initialBookingId: nav.bookingId)
            }
        }
        .sheet(item: $deepLinkMyBookings) { nav in
            NavigationStack {
                MyBookingsView(initialBookingId: nav.bookingId)
            }
        }
        .sheet(item: $deepLinkChatConversation) { conversation in
            NavigationStack {
                ChatDetailView(conversation: conversation)
            }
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

    @discardableResult
    private func handleDiveHubDeepLink(_ url: URL) -> Bool {
        let host = (url.host ?? "").lowercased()
        switch host {
        case "admin_bookings":
            deepLinkAdminBookings = DeepLinkBookingNav(bookingId: bookingIdQuery(url))
            return true
        case "bookings":
            // Diver-facing booking alerts (owner is also staff) → My Bookings.
            navigateDiveCenter(to: "profile")
            deepLinkMyBookings = DeepLinkBookingNav(bookingId: bookingIdQuery(url))
            return true
        case "chat":
            navigateDiveCenter(to: "chats")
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
        case "social":
            // Center shell has no Buddies tab — open chats hub (friend requests land in inbox).
            navigateDiveCenter(to: "chats")
            return true
        case "explore", "home", "map":
            navigateDiveCenter(to: "explore")
            return true
        case "feed":
            navigateDiveCenter(to: "feed")
            return true
        case "profile":
            navigateDiveCenter(to: "profile")
            return true
        default:
            return false
        }
    }

    private func superAdminCarouselItems() -> [CarouselTabItem] {
        [
            CarouselTabItem(
                id: 0,
                title: localizationService.localizedString("webPanel", table: "admin"),
                systemImage: "globe",
                accessibilityLabel: nil
            ),
            CarouselTabItem(
                id: 1,
                title: localizationService.localizedString("profile", table: "common"),
                systemImage: "person.circle",
                accessibilityLabel: nil
            ),
        ]
    }

    private func diveCenterCarouselItems() -> [CarouselTabItem] {
        visibleDiveCenterTabKeys.enumerated().map { idx, key in
            PartnerShellTab.carouselItem(id: idx, key: key, localization: localizationService)
        }
    }

    private func navigateDiveCenter(to target: String) {
        let t = target.lowercased()
        let tabKey = t == "instructors" ? "profile" : t
        guard PartnerShellTab.orderedKeys.contains(tabKey) else { return }
        var nextRevealed = revealedTabs
        nextRevealed.insert(tabKey)
        if nextRevealed != revealedTabs {
            revealedTabs = nextRevealed
        }
        let keys = PartnerShellTab.visibleKeys(from: diveCenterLayout, revealed: nextRevealed)
        if let idx = keys.firstIndex(of: tabKey) {
            selectedTab = idx
        }
    }

    private var superAdminShell: some View {
        ZStack(alignment: .bottom) {
            superAdminTabContent
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .padding(.bottom, tabContentBottomPad)

            DiveHubCarouselTabBar(
                items: superAdminCarouselItems(),
                selectedTab: $selectedTab,
                visibleColumnBasis: nil,
                scrollAnchorNonce: 0
            )
        }
    }

    private var diveCenterAdminShell: some View {
        ZStack(alignment: .bottom) {
            diveCenterTabContent
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .padding(.bottom, tabContentBottomPad)

            DiveHubCarouselTabBar(
                items: diveCenterCarouselItems(),
                selectedTab: $selectedTab,
                visibleColumnBasis: nil,
                scrollAnchorNonce: bottomBarScrollNonce
            )
        }
    }

    @ViewBuilder
    private var superAdminTabContent: some View {
        switch selectedTab {
        case 0:
            AdminWebPanelView()
        case 1:
            ProfileTabView()
        default:
            AdminWebPanelView()
        }
    }

    @ViewBuilder
    private var diveCenterTabContent: some View {
        let keys = visibleDiveCenterTabKeys
        if keys.isEmpty {
            AdminDashboardView(onNavigateToTabKey: { _ in })
        } else {
            let idx = min(max(0, selectedTab), keys.count - 1)
            diveCenterPage(for: keys[idx])
        }
    }

    @ViewBuilder
    private func diveCenterPage(for key: String) -> some View {
        switch key {
        case "dashboard":
            AdminDashboardView(onNavigateToTabKey: navigateDiveCenter)
        case "explore":
            ExploreView()
        case "feed":
            FeedView()
        case "courses":
            CoursesManagementView()
                .environmentObject(authService)
        case "trips":
            TripsManagementView()
                .environmentObject(authService)
        case "photo":
            PhotoProcessingView()
        case "services":
            ServicesManagementView()
                .environmentObject(authService)
        case "chats":
            NavigationStack {
                ChatHubView()
            }
        case "profile":
            ProfileTabView()
        default:
            AdminDashboardView(onNavigateToTabKey: navigateDiveCenter)
        }
    }
}

#Preview {
    AdminTabView()
}
