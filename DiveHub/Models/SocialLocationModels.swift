//
//  SocialLocationModels.swift
//  DiveHub
//

import Foundation

struct FriendLocationPin: Codable, Identifiable {
    var id: String { userId }
    let userId: String
    let firstName: String?
    let lastName: String?
    let avatarUrl: String?
    let latitude: Double
    let longitude: Double
    let accuracyMeters: Double?
    let source: String
    let updatedAt: Date
    let distanceKm: Double?

    var displayName: String {
        let fn = firstName?.trimmingCharacters(in: .whitespaces) ?? ""
        let ln = lastName?.trimmingCharacters(in: .whitespaces) ?? ""
        let full = [fn, ln].filter { !$0.isEmpty }.joined(separator: " ")
        return full.isEmpty ? LocalizationService.shared.localizedString("diverFallback", table: "social") : full
    }
}

struct DiscoverNearbyUser: Codable, Identifiable {
    var id: String { userId }
    let userId: String
    let firstName: String?
    let lastName: String?
    let avatarUrl: String?
    let latitude: Double
    let longitude: Double
    let distanceKm: Double
    let updatedAt: Date

    var displayName: String {
        let fn = firstName?.trimmingCharacters(in: .whitespaces) ?? ""
        let ln = lastName?.trimmingCharacters(in: .whitespaces) ?? ""
        let full = [fn, ln].filter { !$0.isEmpty }.joined(separator: " ")
        return full.isEmpty ? LocalizationService.shared.localizedString("diverFallback", table: "social") : full
    }
}

struct UserProfileSummary: Codable {
    let userId: String
    let isFriend: Bool
    let username: String?
    let city: String?
    let totalDives: Int?
    let certificationLevel: String?
    let certifyingAgencies: [String]?
    let countriesDived: [String]?
    let uniqueDiveSitesCount: Int?
    let deepestDiveMeters: Double?
}

struct GroupTripAPI: Codable, Identifiable {
    let id: String
    let name: String
    let description: String?
    let destination: String?
    let organizerId: String
    let chatId: String
    let participants: [String]
    /// Pending invites — not in chat until accepted.
    let pendingInvites: [String]?
    let myStatus: String?
    let itinerary: [GroupTripItineraryAPI]?
    let startDate: String?
    let endDate: String?
    let createdAt: Date
    let updatedAt: Date

    var isPendingInvite: Bool {
        (myStatus ?? "accepted").lowercased() == "pending"
    }
}

struct GroupTripItineraryAPI: Codable, Identifiable {
    let id: String
    let date: String
    let time: String
    let activity: String
    let diveSiteId: String?
    let diveCenterId: String?
    let notes: String?
}
