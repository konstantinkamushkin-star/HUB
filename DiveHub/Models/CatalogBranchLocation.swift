//
//  CatalogBranchLocation.swift
//  DiveHub
//

import Foundation

/// Branch / multi-site row from API `locations[]` (open-catalog).
struct CatalogBranchLocation: Identifiable, Codable, Equatable, Hashable {
    var id: String { "\(address ?? "")|\(city ?? "")|\(latitude ?? 0)|\(longitude ?? 0)" }
    var city: String?
    var country: String?
    var address: String?
    var phone: String?
    var email: String?
    var website: String?
    var latitude: Double?
    var longitude: Double?

    enum CodingKeys: String, CodingKey {
        case city, country, address, phone, email, website
        case latitude, longitude
        case photoUrls, photo_urls
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        city = try c.decodeIfPresent(String.self, forKey: .city)
        country = try c.decodeIfPresent(String.self, forKey: .country)
        address = try c.decodeIfPresent(String.self, forKey: .address)
        phone = try c.decodeIfPresent(String.self, forKey: .phone)
        email = try c.decodeIfPresent(String.self, forKey: .email)
        website = try c.decodeIfPresent(String.self, forKey: .website)
        latitude = try c.decodeIfPresent(Double.self, forKey: .latitude)
        longitude = try c.decodeIfPresent(Double.self, forKey: .longitude)
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encodeIfPresent(city, forKey: .city)
        try c.encodeIfPresent(country, forKey: .country)
        try c.encodeIfPresent(address, forKey: .address)
        try c.encodeIfPresent(phone, forKey: .phone)
        try c.encodeIfPresent(email, forKey: .email)
        try c.encodeIfPresent(website, forKey: .website)
        try c.encodeIfPresent(latitude, forKey: .latitude)
        try c.encodeIfPresent(longitude, forKey: .longitude)
    }
}
