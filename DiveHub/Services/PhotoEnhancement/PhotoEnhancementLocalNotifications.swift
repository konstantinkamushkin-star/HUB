//
//  PhotoEnhancementLocalNotifications.swift
//  DiveHub
//

import UserNotifications

enum PhotoEnhancementLocalNotifications {
    private static let categoryId = "photo_enhancement"

    static func requestAuthorizationIfNeeded() {
        UNUserNotificationCenter.current().getNotificationSettings { settings in
            guard settings.authorizationStatus == .notDetermined else { return }
            UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
        }
    }

    static func notifyReady(jobId: String) {
        let L = LocalizationService.shared
        let content = UNMutableNotificationContent()
        content.title = L.localizedString("photoEnhancementReadyTitle", table: "imageEditing")
        content.body = L.localizedString("photoEnhancementReadyBody", table: "imageEditing")
        content.sound = .default
        content.userInfo = ["photoEnhancementJobId": jobId]
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: 0.5, repeats: false)
        let req = UNNotificationRequest(identifier: "photo_enhance_ok_\(jobId)", content: content, trigger: trigger)
        UNUserNotificationCenter.current().add(req)
    }

    static func notifyFailed(jobId: String) {
        let L = LocalizationService.shared
        let content = UNMutableNotificationContent()
        content.title = L.localizedString("photoEnhancementFailedTitle", table: "imageEditing")
        content.body = L.localizedString("photoEnhancementFailedBody", table: "imageEditing")
        content.sound = .default
        content.userInfo = ["photoEnhancementJobId": jobId]
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: 0.5, repeats: false)
        let req = UNNotificationRequest(identifier: "photo_enhance_fail_\(jobId)", content: content, trigger: trigger)
        UNUserNotificationCenter.current().add(req)
    }

    static func notifyVideoReady(jobId: String = UUID().uuidString) {
        requestAuthorizationIfNeeded()
        let L = LocalizationService.shared
        let content = UNMutableNotificationContent()
        content.title = L.localizedString("videoEnhancementReadyTitle", table: "imageEditing")
        content.body = L.localizedString("videoEnhancementReadyBody", table: "imageEditing")
        content.sound = .default
        content.userInfo = ["videoEnhancementJobId": jobId]
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: 0.4, repeats: false)
        let req = UNNotificationRequest(identifier: "video_enhance_ok_\(jobId)", content: content, trigger: trigger)
        UNUserNotificationCenter.current().add(req)
    }

    static func notifyVideoFailed(jobId: String = UUID().uuidString) {
        requestAuthorizationIfNeeded()
        let L = LocalizationService.shared
        let content = UNMutableNotificationContent()
        content.title = L.localizedString("videoEnhancementFailedTitle", table: "imageEditing")
        content.body = L.localizedString("videoEnhancementFailedBody", table: "imageEditing")
        content.sound = .default
        content.userInfo = ["videoEnhancementJobId": jobId]
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: 0.4, repeats: false)
        let req = UNNotificationRequest(identifier: "video_enhance_fail_\(jobId)", content: content, trigger: trigger)
        UNUserNotificationCenter.current().add(req)
    }
}
