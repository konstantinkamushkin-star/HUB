//
//  InboxUnreadBadgeStore.swift
//  DiveHub — shared unread totals for home-screen icon + Messages tab badge.
//

import Combine
import Foundation

@MainActor
final class InboxUnreadBadgeStore: ObservableObject {
    static let shared = InboxUnreadBadgeStore()

    @Published private(set) var chatUnread: Int = 0
    @Published private(set) var notificationUnread: Int = 0

    /// Sum shown on the diver Messages tab (chat threads + in-app notifications).
    var messagesTabBadge: Int { max(0, chatUnread) + max(0, notificationUnread) }

    private init() {}

    func apply(chatUnread: Int, notificationUnread: Int) {
        self.chatUnread = max(0, chatUnread)
        self.notificationUnread = max(0, notificationUnread)
    }

    func clear() {
        chatUnread = 0
        notificationUnread = 0
    }
}
