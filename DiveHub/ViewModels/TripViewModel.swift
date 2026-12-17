//
//  TripViewModel.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation
import Combine

@MainActor
class TripViewModel: ObservableObject {
    @Published var trips: [Trip] = []
    @Published var allTrips: [Trip] = [] // All trips without filters, for filter options
    @Published var isLoading = false
    @Published var errorMessage: String?
    @Published var filters = TripFilters()
    
    // For trip creation/editing
    @Published var hotels: [Hotel] = []
    /// Set when hotel catalog fails so create-trip UI does not pretend an empty hotel list.
    @Published var hotelsLoadError: String?
    @Published var yachts: [Yacht] = []
    /// Set when yacht catalog fails so create-trip UI does not pretend an empty yacht list.
    @Published var yachtsLoadError: String?
    @Published var courses: [Course] = []
    /// Set when `loadCourses` fails so booking UI can distinguish empty vs error (parity with Android `courseLabelsError`).
    @Published var coursesLoadError: String?
    @Published var instructors: [Instructor] = []
    /// Set when instructor catalog fails so create-trip UI does not pretend “no instructors”.
    @Published var instructorsLoadError: String?
    /// Set when unfiltered trip catalog for filter pickers fails (empty `allTrips` is not “no trips”).
    @Published var allTripsLoadError: String?
    
    private var cancellables = Set<AnyCancellable>()
    private var newlyCreatedTripIds: Set<String> = []
    
    struct TripFilters {
        var tripType: Trip.TripType?
        var country: String?
        var startDate: Date?
        var endDate: Date?
        var minCertificationLevel: String?
        var nitroxAvailable: Bool?
        var equipmentRentalAvailable: Bool?
        var availableSpots: Bool? // Only trips with available spots
    }
    
    func loadTrips() async {
        isLoading = true
        errorMessage = nil
        
        do {
            trips = try await NetworkService.shared.getTrips(filters: filters)
            
            if allTrips.isEmpty {
                let emptyFilters = TripFilters()
                allTrips = try await NetworkService.shared.getTrips(filters: emptyFilters)
            }
            
            isLoading = false
        } catch {
            let tripsToPreserve = trips.filter { newlyCreatedTripIds.contains($0.id) }
            trips = tripsToPreserve
            allTrips = allTrips.filter { newlyCreatedTripIds.contains($0.id) }
            if allTrips.isEmpty, !tripsToPreserve.isEmpty {
                allTrips = tripsToPreserve
            }
            errorMessage = error.localizedDescription
            isLoading = false
        }
    }
    
    func loadAllTripsForFilters() async {
        allTripsLoadError = nil
        do {
            let emptyFilters = TripFilters()
            allTrips = try await NetworkService.shared.getTrips(filters: emptyFilters)
        } catch {
            allTripsLoadError = NetworkError.userFacingMessage(error)
        }
    }
    
    func loadHotels() async {
        // Hotels catalog API is not shipped — trips use hotelLabel free text.
        hotelsLoadError = nil
        hotels = []
    }
    
    func loadYachts() async {
        // Yachts catalog API is not shipped — trips use yachtLabel free text.
        yachtsLoadError = nil
        yachts = []
    }
    
    func loadCourses() async {
        coursesLoadError = nil
        do {
            courses = try await NetworkService.shared.getCourses()
        } catch {
            coursesLoadError = NetworkError.userFacingMessage(error)
        }
    }

    /// Fill titles for trip course ids that the catalog list did not include.
    func ensureCourseNames(for ids: [String]) async {
        let missing = ids
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { id in !id.isEmpty && !courses.contains(where: { $0.id == id }) }
        guard !missing.isEmpty else { return }
        var loaded = courses
        for id in missing {
            guard let course = try? await NetworkService.shared.getCourse(id: id) else { continue }
            let title = course.name.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !title.isEmpty else { continue }
            loaded.removeAll { $0.id == course.id }
            loaded.append(course)
        }
        courses = loaded
    }
    
    func loadInstructors(diveCenterId: String) async {
        instructorsLoadError = nil
        do {
            instructors = try await NetworkService.shared.getDiveCenterInstructors(diveCenterId: diveCenterId)
        } catch {
            instructors = []
            instructorsLoadError = NetworkError.userFacingMessage(error)
        }
    }
    
    func createTrip(_ trip: Trip, hotelName: String? = nil, hotelUrl: String? = nil, yachtName: String? = nil, yachtUrl: String? = nil) async throws -> Trip {
        let createdTrip = try await NetworkService.shared.createTrip(trip, hotelName: hotelName, hotelUrl: hotelUrl, yachtName: yachtName, yachtUrl: yachtUrl)
        // Reload trips to get the latest data from server
        await loadTrips()
        // Ensure the newly created trip is in the array (in case loadTrips failed and replaced with test data)
        if !trips.contains(where: { $0.id == createdTrip.id }) {
            trips.append(createdTrip)
        }
        // Track this trip as newly created so it's preserved if loadTrips() fails
        newlyCreatedTripIds.insert(createdTrip.id)
        return createdTrip
    }
    
    func updateTrip(_ trip: Trip, hotelName: String? = nil, hotelUrl: String? = nil, yachtName: String? = nil, yachtUrl: String? = nil) async throws -> Trip {
        do {
            let updatedTrip = try await NetworkService.shared.updateTrip(trip, hotelName: hotelName, hotelUrl: hotelUrl, yachtName: yachtName, yachtUrl: yachtUrl)
            await loadTrips()
            return updatedTrip
        } catch let error as NetworkError {
            if case .serverError(404) = error {
                return try await createTrip(trip, hotelName: hotelName, hotelUrl: hotelUrl, yachtName: yachtName, yachtUrl: yachtUrl)
            }
            throw error
        }
    }
    
    func deleteTrip(tripId: String) async throws {
        try await NetworkService.shared.deleteTrip(tripId: tripId)
    }
    
    func joinTrip(tripId: String) async throws -> NetworkService.JoinTripResult {
        try await NetworkService.shared.joinTrip(tripId: tripId)
    }

    func bookTrip(
        tripId: String,
        participants: [Trip.TripParticipant],
        payment: Booking.Payment? = nil,
        notes: String? = nil,
        clientRequestId: String? = nil,
        priceOptionId: String? = nil,
        gearRental: [Booking.GearRental]? = nil,
        requestedCourses: [Trip.RequestedCourse]? = nil
    ) async throws -> NetworkService.BookTripResult {
        return try await NetworkService.shared.bookTrip(
            tripId: tripId,
            participants: participants,
            payment: payment,
            notes: notes,
            clientRequestId: clientRequestId,
            priceOptionId: priceOptionId,
            gearRental: gearRental,
            requestedCourses: requestedCourses
        )
    }
    
    func canCreateTrip(user: User) -> Bool {
        if user.role == .diveCenterAdmin || user.role == .instructor || user.role == .superAdmin {
            return true
        }
        return user.hasActiveProSubscription
    }
}
