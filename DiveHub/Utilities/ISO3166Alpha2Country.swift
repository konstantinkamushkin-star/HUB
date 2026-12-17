//
//  ISO3166Alpha2Country.swift
//  DiveHub
//

import Foundation

enum ISO3166Alpha2Country {
    static var sortedRegionIdentifiers: [String] {
        Locale.Region.isoRegions.map(\.identifier).sorted()
    }
}
