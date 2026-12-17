//
//  DiveLog.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation
import CoreLocation

struct DiveLog: Identifiable, Codable {
    let id: String
    var userId: String
    var diveNumber: Int
    var date: Date
    var time: String // Entry time
    var location: Location
    var diveSiteId: String?
    var diveCenterId: String?
    var instructorId: String?
    var buddy: String? // Buddy name
    var maxDepth: Double // in meters
    var averageDepth: Double // in meters
    var bottomTime: Int // in minutes
    var surfaceInterval: Int? // in minutes (for repetitive dives)
    var waterTemperature: Double? // in Celsius
    var visibility: Double? // in meters
    var current: String? // e.g., "None", "Moderate", "Strong"
    var conditions: String? // General conditions description
    var gearUsed: [GearItem]
    var notes: String
    var photos: [String] // URLs (PRO only)
    var videos: [String] // URLs (PRO only)
    var fishSpecies: [String] // List of fish species seen
    var sensorData: SensorData? // PRO only
    var isPublished: Bool? // Whether this dive is published to feed
    /// When set, dive already exists on the server; pending queue row is feed-publish retry only.
    var syncedServerDiveLogId: String?
    /// Optional custom title; when nil/empty UI uses reef/site + date.
    var title: String?
    /// Free-text place label from API (may differ from dive site catalog name).
    var locationName: String?
    /// Country name/code from API or linked dive site (for achievements).
    var country: String?
    var createdAt: Date
    var updatedAt: Date
    
    // Custom decoding to handle backend response structure
    enum CodingKeys: String, CodingKey {
        case id, userId, diveSiteId, diveCenterId, buddy, country, date, startTime, endTime, duration, maxDepth, averageDepth
        case waterTemperature, visibility, current, diveType, notes, gearUsed
        case photoUrls, videoUrls, diveComputerData, createdAt, updatedAt
        case title, locationName
        // Frontend-only fields (not always in backend response)
        case diveNumber, time, location, instructorId
        case bottomTime, surfaceInterval, conditions, photos, videos, sensorData, fishSpecies, isPublished
        case syncedServerDiveLogId
    }
    
    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        
        // Backend fields
        id = try container.decode(String.self, forKey: .id)
        userId = try container.decode(String.self, forKey: .userId)
        diveSiteId = try container.decodeIfPresent(String.self, forKey: .diveSiteId)
        
        // Date handling
        date = try container.decode(Date.self, forKey: .date)
        
        // Time handling - convert startTime DateTime to time String
        if let startTime = try? container.decodeIfPresent(Date.self, forKey: .startTime) {
            let formatter = DateFormatter()
            formatter.dateFormat = "HH:mm"
            time = formatter.string(from: startTime)
        } else {
            time = ""
        }
        
        // Location - prefer API locationName / title for display name
        let decodedLocationName = try container.decodeIfPresent(String.self, forKey: .locationName)
        let decodedTitle = try container.decodeIfPresent(String.self, forKey: .title)
        title = decodedTitle
        locationName = decodedLocationName
        location = Location(
            latitude: 0,
            longitude: 0,
            name: decodedLocationName ?? decodedTitle ?? ""
        )
        
        // Frontend-only / optional synced fields
        diveNumber = 0
        diveCenterId = try container.decodeIfPresent(String.self, forKey: .diveCenterId)
        instructorId = nil
        buddy = try container.decodeIfPresent(String.self, forKey: .buddy)
        country = try container.decodeIfPresent(String.self, forKey: .country)
        surfaceInterval = nil
        conditions = nil
        
        // Depth and time
        maxDepth = try container.decode(Double.self, forKey: .maxDepth)
        averageDepth = try container.decodeIfPresent(Double.self, forKey: .averageDepth) ?? 0
        bottomTime = try container.decode(Int.self, forKey: .duration) // Backend uses "duration"
        
        // Optional fields
        waterTemperature = try container.decodeIfPresent(Double.self, forKey: .waterTemperature)
        visibility = try container.decodeIfPresent(Double.self, forKey: .visibility)
        current = try container.decodeIfPresent(String.self, forKey: .current)
        notes = try container.decodeIfPresent(String.self, forKey: .notes) ?? ""
        
        // Arrays
        photos = try container.decodeIfPresent([String].self, forKey: .photoUrls) ?? []
        videos = try container.decodeIfPresent([String].self, forKey: .videoUrls) ?? []
        fishSpecies = try container.decodeIfPresent([String].self, forKey: .fishSpecies) ?? []
        
        // Gear - backend uses Json, we'll decode as empty array for now
        gearUsed = []
        
        // Published flag
        isPublished = try container.decodeIfPresent(Bool.self, forKey: .isPublished)
        syncedServerDiveLogId = try container.decodeIfPresent(String.self, forKey: .syncedServerDiveLogId)
        
        // Sensor data - not in backend response
        sensorData = nil
        
        // Timestamps
        createdAt = try container.decode(Date.self, forKey: .createdAt)
        updatedAt = try container.decode(Date.self, forKey: .updatedAt)
    }
    
    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        
        // Backend fields
        try container.encode(id, forKey: .id)
        try container.encode(userId, forKey: .userId)
        try container.encodeIfPresent(diveSiteId, forKey: .diveSiteId)
        try container.encodeIfPresent(diveCenterId, forKey: .diveCenterId)
        try container.encodeIfPresent(buddy, forKey: .buddy)
        try container.encodeIfPresent(country, forKey: .country)
        try container.encode(date, forKey: .date)
        
        // Convert time string to startTime Date
        if !time.isEmpty {
            let formatter = DateFormatter()
            formatter.dateFormat = "HH:mm"
            if let timeDate = formatter.date(from: time) {
                let calendar = Calendar.current
                let components = calendar.dateComponents([.hour, .minute], from: timeDate)
                if let combinedDate = calendar.date(bySettingHour: components.hour ?? 0, minute: components.minute ?? 0, second: 0, of: date) {
                    try container.encode(combinedDate, forKey: .startTime)
                }
            }
        }
        
        // Depth and time
        try container.encode(maxDepth, forKey: .maxDepth)
        try container.encodeIfPresent(averageDepth, forKey: .averageDepth)
        try container.encode(bottomTime, forKey: .duration)
        
        // Optional fields
        try container.encodeIfPresent(waterTemperature, forKey: .waterTemperature)
        try container.encodeIfPresent(visibility, forKey: .visibility)
        try container.encodeIfPresent(current, forKey: .current)
        try container.encodeIfPresent(notes.isEmpty ? nil : notes, forKey: .notes)
        
        // Arrays - backend uses photoUrls and videoUrls
        try container.encodeIfPresent(photos.isEmpty ? nil : photos, forKey: .photoUrls)
        try container.encodeIfPresent(videos.isEmpty ? nil : videos, forKey: .videoUrls)
        try container.encodeIfPresent(fishSpecies.isEmpty ? nil : fishSpecies, forKey: .fishSpecies)
        
        // Gear - encode as empty JSON array for now (backend expects Json type)
        try container.encode([String: String](), forKey: .gearUsed)
        
        // Published flag
        try container.encodeIfPresent(isPublished, forKey: .isPublished)
        try container.encodeIfPresent(syncedServerDiveLogId, forKey: .syncedServerDiveLogId)
        
        // Timestamps
        try container.encode(createdAt, forKey: .createdAt)
        try container.encode(updatedAt, forKey: .updatedAt)
    }
    
    // Default initializer for creating new logs
    init(id: String = UUID().uuidString, userId: String, diveNumber: Int = 0, date: Date, time: String = "", location: Location, diveSiteId: String? = nil, diveCenterId: String? = nil, instructorId: String? = nil, buddy: String? = nil, maxDepth: Double, averageDepth: Double = 0, bottomTime: Int, surfaceInterval: Int? = nil, waterTemperature: Double? = nil, visibility: Double? = nil, current: String? = nil, conditions: String? = nil, gearUsed: [GearItem] = [], notes: String = "", photos: [String] = [], videos: [String] = [], fishSpecies: [String] = [], sensorData: SensorData? = nil, isPublished: Bool? = nil, syncedServerDiveLogId: String? = nil, title: String? = nil, locationName: String? = nil, country: String? = nil, createdAt: Date = Date(), updatedAt: Date = Date()) {
        self.id = id
        self.userId = userId
        self.diveNumber = diveNumber
        self.date = date
        self.time = time
        self.location = location
        self.diveSiteId = diveSiteId
        self.diveCenterId = diveCenterId
        self.instructorId = instructorId
        self.buddy = buddy
        self.maxDepth = maxDepth
        self.averageDepth = averageDepth
        self.bottomTime = bottomTime
        self.surfaceInterval = surfaceInterval
        self.waterTemperature = waterTemperature
        self.visibility = visibility
        self.current = current
        self.conditions = conditions
        self.gearUsed = gearUsed
        self.notes = notes
        self.photos = photos
        self.videos = videos
        self.fishSpecies = fishSpecies
        self.sensorData = sensorData
        self.isPublished = isPublished
        self.syncedServerDiveLogId = syncedServerDiveLogId
        self.title = title
        self.locationName = locationName
        self.country = country
        self.createdAt = createdAt
        self.updatedAt = updatedAt
    }
    
    struct Location: Codable {
        var latitude: Double
        var longitude: Double
        var name: String
        var coordinate: CLLocationCoordinate2D {
            CLLocationCoordinate2D(latitude: latitude, longitude: longitude)
        }
    }
    
    struct GearItem: Identifiable, Codable {
        let id: String
        var name: String
        var type: GearType
        var manufacturer: String?
        var model: String?
        
        enum GearType: String, Codable {
            case wetsuit = "wetsuit"
            case bcd = "bcd"
            case regulator = "regulator"
            case fins = "fins"
            case mask = "mask"
            case computer = "computer"
            case other = "other"
        }
    }
    
    struct SensorData: Codable {
        var depthProfile: [DepthPoint]? // Time series data
        var temperatureProfile: [TemperaturePoint]?
        var airConsumption: Double? // Bar/min
        
        struct DepthPoint: Codable {
            var time: Int // seconds from start
            var depth: Double // meters
        }
        
        struct TemperaturePoint: Codable {
            var time: Int // seconds from start
            var temperature: Double // Celsius
        }
    }
}

struct DiveStatistics: Codable {
    var totalDives: Int
    var totalBottomTime: Int // minutes
    var deepestDive: Double // meters
    var longestDive: Int // minutes
    var averageDepth: Double // meters
    var averageWaterTemperature: Double?
    var averageVisibility: Double?
    var uniqueDiveSitesCount: Int
    var uniqueDiveCentersCount: Int
    var favoriteSites: [String] // Site IDs
    var diveByMonth: [String: Int] // "2026-01": 5
    var diveByType: [String: Int] // "wreck": 10, "reef": 25
    var milestones: [Milestone]
    
    struct Milestone: Identifiable, Codable {
        let id: String
        var title: String
        var description: String
        var achievedAt: Date
    }

    static var empty: DiveStatistics {
        DiveStatistics(
            totalDives: 0,
            totalBottomTime: 0,
            deepestDive: 0,
            longestDive: 0,
            averageDepth: 0,
            averageWaterTemperature: nil,
            averageVisibility: nil,
            uniqueDiveSitesCount: 0,
            uniqueDiveCentersCount: 0,
            favoriteSites: [],
            diveByMonth: [:],
            diveByType: [:],
            milestones: []
        )
    }

    /// Aggregate stats from dive logs (logbook + statistics screen).
    static func computed(from diveLogs: [DiveLog]) -> DiveStatistics {
        guard !diveLogs.isEmpty else { return .empty }

        let totalDives = diveLogs.count
        let totalBottomTime = diveLogs.reduce(0) { $0 + $1.bottomTime }
        let deepestDive = diveLogs.map(\.maxDepth).max() ?? 0
        let longestDive = diveLogs.map(\.bottomTime).max() ?? 0
        let averageDepth =
            diveLogs.map(\.averageDepth).reduce(0, +) / Double(diveLogs.count)
        let waterTemps = diveLogs.compactMap(\.waterTemperature)
        let visibilities = diveLogs.compactMap(\.visibility)
        let averageWaterTemperature =
            waterTemps.isEmpty ? nil : waterTemps.reduce(0, +) / Double(waterTemps.count)
        let averageVisibility =
            visibilities.isEmpty ? nil : visibilities.reduce(0, +) / Double(visibilities.count)
        let uniqueDiveSitesCount = Set(diveLogs.compactMap(\.diveSiteId)).count
        let uniqueDiveCentersCount = Set(diveLogs.compactMap(\.diveCenterId)).count

        let formatter = DateFormatter()
        formatter.dateFormat = "yyyy-MM"
        var diveByMonth: [String: Int] = [:]
        var diveByType: [String: Int] = [:]
        for log in diveLogs {
            diveByMonth[formatter.string(from: log.date), default: 0] += 1
            let typeKey: String = {
                guard let raw = log.conditions?.trimmingCharacters(in: .whitespacesAndNewlines),
                      !raw.isEmpty
                else { return "other" }
                return raw
            }()
            diveByType[typeKey, default: 0] += 1
        }

        var milestones: [Milestone] = []
        if let first = diveLogs.min(by: { $0.date < $1.date }) {
            milestones.append(
                Milestone(
                    id: "first",
                    title: "First Dive",
                    description: "Logged your first dive",
                    achievedAt: first.date
                )
            )
        }
        if diveLogs.count >= 10,
           let tenth = diveLogs.sorted(by: { $0.date < $1.date }).dropFirst(9).first
        {
            milestones.append(
                Milestone(
                    id: "ten",
                    title: "10 Dives",
                    description: "Logged 10 dives",
                    achievedAt: tenth.date
                )
            )
        }
        if let deepest = diveLogs.max(by: { $0.maxDepth < $1.maxDepth }), deepest.maxDepth > 0 {
            milestones.append(
                Milestone(
                    id: "depth",
                    title: "Deepest Dive",
                    description: String(format: "%.0f m", deepest.maxDepth),
                    achievedAt: deepest.date
                )
            )
        }

        return DiveStatistics(
            totalDives: totalDives,
            totalBottomTime: totalBottomTime,
            deepestDive: deepestDive,
            longestDive: longestDive,
            averageDepth: averageDepth,
            averageWaterTemperature: averageWaterTemperature,
            averageVisibility: averageVisibility,
            uniqueDiveSitesCount: uniqueDiveSitesCount,
            uniqueDiveCentersCount: uniqueDiveCentersCount,
            favoriteSites: [],
            diveByMonth: diveByMonth,
            diveByType: diveByType,
            milestones: milestones
        )
    }
}
