//
//  InstructorTabView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI

struct InstructorTabView: View {
    @StateObject private var localizationService = LocalizationService.shared
    @State private var selectedTab = 0
    @State private var deepLinkAdminBookings: DeepLinkBookingNav?
    @State private var deepLinkMyBookings: DeepLinkBookingNav?
    @State private var deepLinkChatConversation: ChatConversation?
    @State private var deepLinkChatPeer: DeepLinkChatPeer?

    private struct DeepLinkBookingNav: Identifiable {
        let id = UUID()
        let bookingId: String?
    }

    private struct DeepLinkChatPeer: Identifiable {
        let id = UUID()
        let peerType: String
        let peerId: String
    }
    
    var body: some View {
        TabView(selection: $selectedTab) {
            InstructorDashboardView()
                .tabItem {
                    Label(localizationService.localizedString("dashboard", table: "instructor"), systemImage: "house.fill")
                }
                .tag(0)
            
            InstructorScheduleView()
                .tabItem {
                    Label(localizationService.localizedString("schedule", table: "instructor"), systemImage: "calendar")
                }
                .tag(1)
            
            PhotoProcessingView()
                .tabItem {
                    Label(localizationService.localizedString("photoProcessing"), systemImage: "wand.and.stars")
                }
                .tag(2)
            
            ProfileTabView()
                .tabItem {
                    Label(localizationService.localizedString("profile"), systemImage: "person.circle")
                }
                .tag(3)
        }
        .accentColor(.divePrimary)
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
            // Assigned instructors get center_booking / payment_review alerts.
            selectedTab = 1
            deepLinkAdminBookings = DeepLinkBookingNav(bookingId: bookingIdQuery(url))
            return true
        case "bookings":
            selectedTab = 3
            deepLinkMyBookings = DeepLinkBookingNav(bookingId: bookingIdQuery(url))
            return true
        case "chat":
            selectedTab = 3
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
        default:
            return false
        }
    }
}

#Preview {
    InstructorTabView()
}
