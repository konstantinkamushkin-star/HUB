//
//  AppStoreScreenshot.swift
//  DiveHub
//
//  DEBUG-only hooks for automated App Store screenshots (simctl + generate_appstore_screenshots.py).
//

import CoreLocation
import Foundation
import UIKit

#if DEBUG
enum AppStoreScreenshot {
    static let demoUserId = "appstore-screenshot-user"

    static var isActive: Bool {
        ProcessInfo.processInfo.environment["DH_APPSTORE_SCREENSHOTS"] == "1"
    }

    static var freezeSplash: Bool {
        ProcessInfo.processInfo.environment["DH_APPSTORE_FREEZE_SPLASH"] == "1"
    }

    static var initialTab: Int? {
        guard let raw = ProcessInfo.processInfo.environment["DH_APPSTORE_INITIAL_TAB"],
              let value = Int(raw)
        else { return nil }
        return value
    }

    static var openExploreMap: Bool {
        ProcessInfo.processInfo.environment["DH_APPSTORE_EXPLORE_MAP"] == "1"
    }

    static var openDiveEditor: Bool {
        ProcessInfo.processInfo.environment["DH_APPSTORE_OPEN_DIVE_EDITOR"] == "1"
    }

    /// Fixed map center (Red Sea) for consistent marketing captures.
    static var exploreMapLocation: CLLocation {
        CLLocation(latitude: 27.25, longitude: 33.85)
    }

    static func bootstrap(auth: AuthenticationService) {
        guard isActive else { return }
        auth.currentUser = AppStoreFixtures.demoUser
        auth.isAuthenticated = true
        auth.requiresPasswordReset = false
        auth.showPostRegistrationProWelcome = false
        auth.isLoading = false
        auth.error = nil
    }

    static func sampleUnderwaterImage() -> UIImage? {
        if let img = UIImage(named: "AppStoreSamplePhoto") {
            return img
        }
        if let url = Bundle.main.url(forResource: "AppStoreSamplePhoto", withExtension: "jpg"),
           let data = try? Data(contentsOf: url),
           let img = UIImage(data: data)
        {
            return img
        }
        return nil
    }
}
#endif
