package com.divehub.app.data

import com.divehub.app.AppGraph
import com.divehub.app.data.remote.dto.FriendRequestDto
import com.divehub.app.data.remote.dto.SendFriendRequestBody
import com.divehub.app.data.remote.dto.AddGroupTripItineraryBody
import com.divehub.app.data.remote.dto.CreateGroupTripBody
import com.divehub.app.data.remote.dto.DiscoverNearbyDto
import com.divehub.app.data.remote.dto.FriendLocationDto
import com.divehub.app.data.remote.dto.GroupTripDto
import com.divehub.app.data.remote.dto.ReportLocationBody
import com.divehub.app.data.remote.dto.UserDto

class SocialRepository(private val graph: AppGraph) {
    suspend fun searchUsers(query: String): List<UserDto> = graph.socialApi().searchUsers(query)

    suspend fun friends(): List<UserDto> = graph.socialApi().friends()

    suspend fun receivedRequests(): List<FriendRequestDto> = graph.socialApi().receivedRequests()

    suspend fun sentRequests(): List<FriendRequestDto> = graph.socialApi().sentRequests()

    suspend fun sendRequest(userId: String) {
        graph.socialApi().sendRequest(SendFriendRequestBody(userId = userId))
    }

    suspend fun acceptRequest(userId: String) {
        graph.socialApi().acceptRequest(userId)
    }

    suspend fun declineRequest(friendshipId: String) {
        graph.socialApi().declineRequest(friendshipId)
    }

    suspend fun unfriend(userId: String) {
        graph.socialApi().unfriend(userId)
    }

    suspend fun friendLocations(lat: Double?, lng: Double?): List<FriendLocationDto> =
        graph.socialApi().friendLocations(lat, lng)

    suspend fun discoverNearby(
        lat: Double,
        lng: Double,
        radiusKm: Double = 100.0,
        fromLat: Double? = null,
        fromLng: Double? = null,
    ): List<DiscoverNearbyDto> =
        graph.locationApi().discoverNearby(lat, lng, radiusKm, fromLat, fromLng)

    suspend fun reportLocation(
        lat: Double,
        lng: Double,
        accuracy: Double?,
        source: String = "last_known",
        shareLocation: Boolean? = null,
    ) {
        graph.locationApi().reportLocation(
            ReportLocationBody(
                latitude = lat,
                longitude = lng,
                accuracyMeters = accuracy,
                source = source,
                shareLocation = shareLocation,
            ),
        )
    }

    suspend fun groupTrips(): List<GroupTripDto> = graph.groupTripsApi().list()

    suspend fun createGroupTrip(body: CreateGroupTripBody): GroupTripDto =
        graph.groupTripsApi().create(body)

    suspend fun acceptGroupTripInvite(tripId: String): GroupTripDto =
        graph.groupTripsApi().acceptInvite(tripId)

    suspend fun declineGroupTripInvite(tripId: String) {
        graph.groupTripsApi().declineInvite(tripId)
    }

    suspend fun leaveGroupTrip(tripId: String) {
        graph.groupTripsApi().leave(tripId)
    }

    suspend fun removeGroupTripMember(tripId: String, userId: String): GroupTripDto =
        graph.groupTripsApi().removeMember(tripId, userId)

    suspend fun addGroupTripItinerary(tripId: String, body: AddGroupTripItineraryBody): GroupTripDto =
        graph.groupTripsApi().addItinerary(tripId, body)
}
