//
//  UserTripsHubView.swift
//  DiveHub
//

import SwiftUI

/// Diver-facing trips hub: dive-center catalog + user group trips with chat.
struct UserTripsHubView: View {
    @StateObject private var localizationService = LocalizationService.shared
    @State private var selectedTab = 0
    @State private var focusGroupTripId: String?

    var body: some View {
        VStack(spacing: 0) {
            Picker("", selection: $selectedTab) {
                Text(localizationService.localizedString("tripsCatalog", table: "trips")).tag(0)
                Text(localizationService.localizedString("groupTrips", table: "social")).tag(1)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal)
            .padding(.vertical, 8)

            TabView(selection: $selectedTab) {
                TripsListView(embeddedInNavigationStack: true)
                    .tag(0)

                GroupTripsView(focusGroupTripId: focusGroupTripId)
                    .tag(1)
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
        }
        .navigationTitle(localizationService.localizedString("trips", table: "trips"))
        .diveHubNavigationChrome()
        .onAppear {
            applyPendingGroupTripDeepLink()
        }
        .onReceive(NotificationCenter.default.publisher(for: .diveHubOpenGroupTrip)) { note in
            if let id = note.object as? String, !id.isEmpty {
                _ = DiveHubDeepLinkBus.consumePendingGroupTripId()
                focusGroupTripId = id
                selectedTab = 1
            } else {
                applyPendingGroupTripDeepLink()
            }
        }
    }

    private func applyPendingGroupTripDeepLink() {
        guard let id = DiveHubDeepLinkBus.consumePendingGroupTripId(), !id.isEmpty else { return }
        focusGroupTripId = id
        selectedTab = 1
    }
}
