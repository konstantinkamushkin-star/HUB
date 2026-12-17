//
//  ExploreSortOption.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation

enum ExploreSortOption: String, CaseIterable, Identifiable {
    case distance = "distance"
    case rating = "rating"
    case name = "name"
    case reviewCount = "reviewCount"
    
    var id: String { rawValue }
    
    var displayName: String {
        let key: String
        switch self {
        case .distance: key = "sortDistance"
        case .rating: key = "sortRating"
        case .name: key = "sortName"
        case .reviewCount: key = "sortReviews"
        }
        return LocalizationService.shared.localizedString(key, table: "explore")
    }
    
    var iconName: String {
        switch self {
        case .distance: return "location"
        case .rating: return "star.fill"
        case .name: return "textformat.abc"
        case .reviewCount: return "text.bubble"
        }
    }
}
