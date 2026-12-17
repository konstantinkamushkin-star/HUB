//
//  PartnerRegistrationModels.swift
//  DiveHub
//

import Foundation

/// Тело `POST /api/v1/partner-registrations`.
/// `kind`: `dive_center` → партнёр-дайв-центр; `shop` → партнёр-магазин.
struct PartnerRegistrationRequestBody: Encodable {
    let kind: String
    let name: String
    let description: String?
    let contactEmail: String
    let contactPhone: String
    let country: String
    let city: String
    let address: String?
    let website: String?
    let shopType: String?
    let latitude: Double?
    let longitude: Double?
    let personalDataConsent: Bool
    let personalDataConsentText: String
    let claimShopId: String?
    let claimDiveCenterId: String?
    let proofDocumentUrl: String?
    /// From `POST /api/v1/partner-registrations/session` — required by API.
    let registrationSessionToken: String

    enum CodingKeys: String, CodingKey {
        case kind, name, description, contactEmail, contactPhone, country, city, address, website
        case shopType, latitude, longitude, personalDataConsent, personalDataConsentText
        case claimShopId, claimDiveCenterId, proofDocumentUrl, registrationSessionToken
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(kind, forKey: .kind)
        try c.encode(name, forKey: .name)
        try c.encodeIfPresent(description, forKey: .description)
        try c.encode(contactEmail, forKey: .contactEmail)
        try c.encode(contactPhone, forKey: .contactPhone)
        try c.encode(country, forKey: .country)
        try c.encode(city, forKey: .city)
        try c.encodeIfPresent(address, forKey: .address)
        try c.encodeIfPresent(website, forKey: .website)
        try c.encodeIfPresent(shopType, forKey: .shopType)
        try c.encodeIfPresent(latitude, forKey: .latitude)
        try c.encodeIfPresent(longitude, forKey: .longitude)
        try c.encode(personalDataConsent, forKey: .personalDataConsent)
        try c.encode(personalDataConsentText, forKey: .personalDataConsentText)
        try c.encodeIfPresent(claimShopId, forKey: .claimShopId)
        try c.encodeIfPresent(claimDiveCenterId, forKey: .claimDiveCenterId)
        try c.encodeIfPresent(proofDocumentUrl, forKey: .proofDocumentUrl)
        try c.encode(registrationSessionToken, forKey: .registrationSessionToken)
    }
}

struct PartnerRegistrationSessionRequest: Encodable {
    let email: String?
}

struct PartnerRegistrationSessionResponse: Decodable {
    let sessionToken: String
    let expiresAt: String?
    let expiresInSec: Int?
    let emailBound: Bool?
    let otpRequired: Bool?
    let otpSent: Bool?
    /// Dev-only when SMTP is off.
    let otpCode: String?
}

struct PartnerRegistrationVerifyOtpRequest: Encodable {
    let sessionToken: String
    let code: String
}

struct PartnerRegistrationVerifyOtpResponse: Decodable {
    let verified: Bool?
}

struct PartnerRegistrationAPIResponse: Decodable {
    let message: String?
    let diveCenterId: String?
    let shopId: String?
    let verificationRequestId: String?
}
