//
//  AppIconBadgeSync.swift
//  DiveHub — keep the home-screen icon badge in sync with unread chat + notifications.
//

import UIKit
import UserNotifications

enum AppIconBadgeSync {
    /// Sum of unread chat threads + unread in-app notifications; clears when zero.
    /// Also refreshes [InboxUnreadBadgeStore] for the diver Messages tab badge.
    static func syncFromServer() {
        Task { await syncFromServerAsync() }
    }

    static func syncFromServerAsync() async {
        guard AuthenticationService.shared.isAuthenticated else {
            await MainActor.run { InboxUnreadBadgeStore.shared.clear() }
            await setBadge(0)
            return
        }
        do {
            async let conversations = NetworkService.shared.getChatConversations()
            async let notificationsPage = NetworkService.shared.getNotificationsPage()
            let chatUnread = try await conversations.reduce(0) { $0 + max(0, $1.unreadCount) }
            let notifUnread = try await max(0, notificationsPage.unreadTotal)
            await MainActor.run {
                InboxUnreadBadgeStore.shared.apply(
                    chatUnread: chatUnread,
                    notificationUnread: notifUnread
                )
            }
            await setBadge(chatUnread + notifUnread)
        } catch {
            // Leave existing badge; next foreground / read path will retry.
            #if DEBUG
            print("AppIconBadgeSync failed: \(error.localizedDescription)")
            #endif
        }
    }

    /// After mark-read / open chat — recompute from server (preferred over local decrement races).
    static func refreshAfterRead() {
        syncFromServer()
    }

    static func clear() {
        Task {
            await MainActor.run { InboxUnreadBadgeStore.shared.clear() }
            await setBadge(0)
        }
    }

    @MainActor
    private static func setBadge(_ count: Int) async {
        let value = max(0, count)
        UIApplication.shared.applicationIconBadgeNumber = value
        if #available(iOS 16.0, *) {
            try? await UNUserNotificationCenter.current().setBadgeCount(value)
        }
    }
}
