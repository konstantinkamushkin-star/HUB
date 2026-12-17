//
//  SocialViewModel.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation
import Combine

struct FriendRequest: Identifiable {
    let id: String
    let user: User
    let createdAt: Date
}

@MainActor
class SocialViewModel: ObservableObject {
    @Published var friends: [User] = []
    @Published var groupTrips: [GroupTrip] = []
    @Published var friendRequests: [User] = []
    @Published var sentFriendRequests: [FriendRequest] = []
    @Published var receivedFriendRequests: [FriendRequest] = []
    @Published var isLoading = false
    @Published var error: Error?
    
    func loadFriends() async {
        #if DEBUG
        if AppStoreScreenshot.isActive {
            friends = AppStoreFixtures.friendUsers
            isLoading = false
            error = nil
            return
        }
        #endif
        // Validate authentication state first
        AuthenticationService.shared.validateAuthentication()
        
        // Check if user is authenticated AND has valid tokens
        let isAuth = AuthenticationService.shared.isAuthenticated
        let hasUser = AuthenticationService.shared.currentUser != nil
        let hasAccessToken = KeychainService.shared.getAccessToken() != nil
        let hasRefreshToken = KeychainService.shared.getRefreshToken() != nil
        let hasValidTokens = hasAccessToken || hasRefreshToken
        guard isAuth, hasUser, hasValidTokens else {
            let msg = LocalizationService.shared.localizedString("pleaseSignIn", table: "errors")
            error = NSError(domain: "AuthError", code: 401, userInfo: [NSLocalizedDescriptionKey: msg])
            isLoading = false
            return
        }
        
        isLoading = true
        error = nil
        
        do {
            friends = try await NetworkService.shared.getFriends()
            isLoading = false
        } catch {
            self.error = error
            isLoading = false
        }
    }
    
    func loadGroupTrips() async {
        isLoading = true
        error = nil
        do {
            let apiTrips = try await NetworkService.shared.getGroupTrips()
            groupTrips = apiTrips.map { Self.mapGroupTrip($0) }
        } catch {
            self.error = error
            groupTrips = []
        }
        isLoading = false
    }
    
    func sendFriendRequest(userId: String) async throws {
        try await NetworkService.shared.sendFriendRequest(userId: userId)
        // Reload friends to update the list
        await loadFriends()
    }
    
    func acceptFriendRequest(userId: String) async throws {
        try await NetworkService.shared.acceptFriendRequest(userId: userId)
        // Reload friends to update the list
        await loadFriends()
        // Also reload received requests to remove the accepted one
        await loadReceivedFriendRequests()
        Task { await AchievementRefreshService.shared.reevaluate(showPopups: true) }
    }
    
    func createGroupTrip(
        name: String,
        description: String,
        startDate: Date,
        destination: String,
        memberUserIds: [String] = []
    ) async throws -> GroupTrip {
        let api = try await NetworkService.shared.createGroupTrip(
            name: name,
            description: description.isEmpty ? nil : description,
            destination: destination.isEmpty ? nil : destination,
            startDate: startDate,
            endDate: nil,
            memberUserIds: memberUserIds
        )
        let trip = Self.mapGroupTrip(api, fallbackStart: startDate, fallbackDestination: destination)
        groupTrips.insert(trip, at: 0)
        return trip
    }

    func acceptGroupTripInvite(tripId: String) async throws {
        let api = try await NetworkService.shared.acceptGroupTripInvite(tripId: tripId)
        let trip = Self.mapGroupTrip(api)
        if let idx = groupTrips.firstIndex(where: { $0.id == tripId }) {
            groupTrips[idx] = trip
        } else {
            groupTrips.insert(trip, at: 0)
        }
    }

    func declineGroupTripInvite(tripId: String) async throws {
        try await NetworkService.shared.declineGroupTripInvite(tripId: tripId)
        groupTrips.removeAll { $0.id == tripId }
    }

    func leaveGroupTrip(tripId: String) async throws {
        try await NetworkService.shared.leaveGroupTrip(tripId: tripId)
        groupTrips.removeAll { $0.id == tripId }
    }

    func removeGroupTripMember(tripId: String, userId: String) async throws {
        let api = try await NetworkService.shared.removeGroupTripMember(tripId: tripId, userId: userId)
        let trip = Self.mapGroupTrip(api)
        if let idx = groupTrips.firstIndex(where: { $0.id == tripId }) {
            groupTrips[idx] = trip
        }
    }

    private static func mapGroupTrip(
        _ api: GroupTripAPI,
        fallbackStart: Date? = nil,
        fallbackDestination: String = ""
    ) -> GroupTrip {
        GroupTrip(
            id: api.id,
            name: api.name,
            description: api.description,
            organizerId: api.organizerId,
            participants: api.participants,
            pendingInvites: api.pendingInvites ?? [],
            myStatus: api.myStatus ?? "accepted",
            itinerary: (api.itinerary ?? []).map { item in
                GroupTrip.ItineraryItem(
                    id: item.id,
                    date: ISO8601DateFormatter().date(from: item.date + "T00:00:00Z") ?? Date(),
                    time: item.time,
                    activity: item.activity,
                    diveSiteId: item.diveSiteId,
                    diveCenterId: item.diveCenterId,
                    bookingId: nil
                )
            },
            chatId: api.chatId,
            startDate: api.startDate.flatMap { ISO8601DateFormatter().date(from: $0 + "T00:00:00Z") }
                ?? fallbackStart
                ?? api.createdAt,
            endDate: api.endDate.flatMap { ISO8601DateFormatter().date(from: $0 + "T00:00:00Z") }
                ?? fallbackStart
                ?? api.createdAt,
            destination: api.destination ?? fallbackDestination,
            createdAt: api.createdAt,
            updatedAt: api.updatedAt
        )
    }
    
    func loadSentFriendRequests() async {
        isLoading = true
        error = nil
        
        do {
            let responses = try await NetworkService.shared.getSentFriendRequests()
            sentFriendRequests = responses.map { FriendRequest(id: $0.id, user: $0.user, createdAt: $0.createdAt) }
            isLoading = false
        } catch {
            self.error = error
            isLoading = false
        }
    }
    
    func loadReceivedFriendRequests() async {
        isLoading = true
        error = nil
        
        do {
            let responses = try await NetworkService.shared.getReceivedFriendRequests()
            receivedFriendRequests = responses.map { FriendRequest(id: $0.id, user: $0.user, createdAt: $0.createdAt) }
            isLoading = false
        } catch {
            self.error = error
            isLoading = false
        }
    }
    
    func declineFriendRequest(friendshipId: String) async throws {
        try await NetworkService.shared.declineFriendRequest(friendshipId: friendshipId)
        await loadReceivedFriendRequests()
    }

    func unfriend(userId: String) async throws {
        try await NetworkService.shared.unfriend(userId: userId)
        friends.removeAll { $0.id == userId }
        await loadFriends()
    }
    
    func shareDiveToFeed(diveLog: DiveLog, message: String) async throws {
        _ = try await NetworkService.shared.createFeedPost(
            type: .dive,
            content: message.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : message,
            diveLogId: diveLog.id,
            photos: []
        )
    }
}
