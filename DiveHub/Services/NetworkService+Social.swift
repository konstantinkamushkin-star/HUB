//
//  NetworkService+Social.swift
//  DiveHub
//

import Foundation
import CoreLocation

extension NetworkService {
    func reportUserLocation(
        latitude: Double,
        longitude: Double,
        accuracyMeters: Double?,
        source: String = "last_known",
        shareLocation: Bool? = nil
    ) async throws {
        struct Body: Codable {
            let latitude: Double
            let longitude: Double
            let accuracyMeters: Double?
            let source: String
            let shareLocation: Bool?
        }
        struct Resp: Codable {
            let ok: Bool
            let updatedAt: String
        }
        _ = try await request(
            endpoint: "/api/users/me/location",
            method: .post,
            body: Body(
                latitude: latitude,
                longitude: longitude,
                accuracyMeters: accuracyMeters,
                source: source,
                shareLocation: shareLocation
            )
        ) as Resp
    }

    func getFriendLocations(lat: Double?, lng: Double?) async throws -> [FriendLocationPin] {
        var endpoint = "/api/friends/locations"
        var parts: [String] = []
        if let lat, let lng {
            parts.append("lat=\(lat)")
            parts.append("lng=\(lng)")
        }
        if !parts.isEmpty {
            endpoint += "?" + parts.joined(separator: "&")
        }
        #if DEBUG
        print("🌐 [NetworkService] GET friend locations")
        #endif
        return try await request(endpoint: endpoint)
    }

    func discoverNearbyUsers(
        lat: Double,
        lng: Double,
        radiusKm: Double = 100,
        fromLat: Double? = nil,
        fromLng: Double? = nil
    ) async throws -> [DiscoverNearbyUser] {
        var endpoint =
            "/api/users/discover/nearby?lat=\(lat)&lng=\(lng)&radiusKm=\(radiusKm)"
        if let fromLat, let fromLng {
            endpoint += "&fromLat=\(fromLat)&fromLng=\(fromLng)"
        }
        #if DEBUG
        print("🌐 [NetworkService] discover nearby at \(lat), \(lng)")
        #endif
        return try await request(endpoint: endpoint)
    }

    func getUserProfileSummary(userId: String) async throws -> UserProfileSummary {
        try await request(endpoint: "/api/users/\(userId)/summary")
    }

    func getGroupTrips() async throws -> [GroupTripAPI] {
        try await request(endpoint: "/api/group-trips")
    }

    func createGroupTrip(
        name: String,
        description: String?,
        destination: String?,
        startDate: Date,
        endDate: Date?,
        memberUserIds: [String]
    ) async throws -> GroupTripAPI {
        struct Body: Codable {
            let name: String
            let description: String?
            let destination: String?
            let startDate: String
            let endDate: String?
            let memberUserIds: [String]
        }
        let fmt = ISO8601DateFormatter()
        fmt.formatOptions = [.withFullDate]
        return try await request(
            endpoint: "/api/group-trips",
            method: .post,
            body: Body(
                name: name,
                description: description,
                destination: destination,
                startDate: fmt.string(from: startDate),
                endDate: endDate.map { fmt.string(from: $0) },
                memberUserIds: memberUserIds
            )
        )
    }

    func addGroupTripMember(tripId: String, userId: String) async throws -> GroupTripAPI {
        struct Body: Codable { let userId: String }
        return try await request(
            endpoint: "/api/group-trips/\(tripId)/members",
            method: .post,
            body: Body(userId: userId)
        )
    }

    func acceptGroupTripInvite(tripId: String) async throws -> GroupTripAPI {
        try await request(
            endpoint: "/api/group-trips/\(tripId)/invites/accept",
            method: .post
        )
    }

    func declineGroupTripInvite(tripId: String) async throws {
        struct Ok: Codable { let ok: Bool? }
        let _: Ok = try await request(
            endpoint: "/api/group-trips/\(tripId)/invites/decline",
            method: .post
        )
    }

    func leaveGroupTrip(tripId: String) async throws {
        struct Ok: Codable { let ok: Bool? }
        let _: Ok = try await request(
            endpoint: "/api/group-trips/\(tripId)/leave",
            method: .post
        )
    }

    func removeGroupTripMember(tripId: String, userId: String) async throws -> GroupTripAPI {
        try await request(
            endpoint: "/api/group-trips/\(tripId)/members/\(userId)",
            method: .delete
        )
    }

    func addGroupTripItineraryItem(
        tripId: String,
        activity: String,
        date: Date,
        time: String = "09:00",
        diveSiteId: String? = nil,
        diveCenterId: String? = nil,
        notes: String? = nil
    ) async throws -> GroupTripAPI {
        struct Body: Codable {
            let date: String
            let time: String
            let activity: String
            let diveSiteId: String?
            let diveCenterId: String?
            let notes: String?
        }
        let fmt = ISO8601DateFormatter()
        fmt.formatOptions = [.withFullDate]
        return try await request(
            endpoint: "/api/group-trips/\(tripId)/itinerary",
            method: .post,
            body: Body(
                date: fmt.string(from: date),
                time: time,
                activity: activity,
                diveSiteId: diveSiteId,
                diveCenterId: diveCenterId,
                notes: notes
            )
        )
    }

    func getCertificationsForUser(userId: String) async throws -> [Certification] {
        try await request(endpoint: "/api/users/\(userId)/certifications")
    }
}
