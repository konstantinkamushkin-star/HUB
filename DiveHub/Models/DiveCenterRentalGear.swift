//
//  DiveCenterRentalGear.swift
//  DiveHub
//
//  Public rental catalog row from `GET /api/v1/dive-centers/:id/rental-gear`.
//

import Foundation

struct DiveCenterRentalGear: Identifiable, Codable, Hashable {
    let id: String
    let name: String
    let category: String?
    let size: String?
    /// Positive quoted rental rate; null/≤0 = on request.
    let price: Double?
    let currency: String?
    let status: String?

    var displaySize: String {
        let s = size?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !s.isEmpty { return s }
        let c = category?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return c.isEmpty ? "—" : c
    }

    var pricedAmount: Double? {
        guard let price, price > 0 else { return nil }
        return price
    }
}
