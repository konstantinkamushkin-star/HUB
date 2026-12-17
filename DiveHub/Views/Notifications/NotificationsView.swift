//
//  NotificationsView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import Combine

struct NotificationsView: View {
    @StateObject private var viewModel = NotificationsViewModel()
    @StateObject private var localizationService = LocalizationService.shared
    
    var body: some View {
        Group {
            if viewModel.isLoading && viewModel.notifications.isEmpty {
                ProgressView()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if let error = viewModel.error, viewModel.notifications.isEmpty {
                VStack(spacing: 16) {
                    Image(systemName: "exclamationmark.triangle")
                        .font(.system(size: 44))
                        .foregroundColor(.orange)
                    Text(localizationService.localizedString("errorLoadingData", table: "errors"))
                        .font(.headline)
                    Text(NetworkError.userFacingMessage(error))
                        .font(.subheadline)
                        .foregroundColor(.secondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal)
                    Button(localizationService.localizedString("retry")) {
                        Task { await viewModel.loadNotifications() }
                    }
                    .buttonStyle(.borderedProminent)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                List {
                    if viewModel.notifications.isEmpty {
                        Text(localizationService.localizedString("noResults", table: "common"))
                            .foregroundColor(.secondary)
                            .frame(maxWidth: .infinity, alignment: .center)
                            .listRowBackground(Color.clear)
                    }
                    ForEach(viewModel.notifications) { notification in
                        NotificationRow(notification: notification) { notification in
                            viewModel.handleNotificationTap(notification)
                        }
                        .swipeActions(edge: .trailing, allowsFullSwipe: false) {
                            Button(role: .destructive, action: {
                                Task {
                                    await viewModel.deleteNotification(notification.id)
                                }
                            }) {
                                Label("ui_inventory_delete".localized, systemImage: "trash")
                            }
                        }
                    }
                }
                .listStyle(.insetGrouped)
            }
        }
        .navigationTitle("ui_notifications_notifications".localized)
        .diveHubNavigationChrome()
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button("ui_mark_all_read".localized) {
                    Task {
                        await viewModel.markAllAsRead()
                    }
                }
                .disabled(viewModel.notifications.isEmpty)
            }
        }
        .refreshable {
            await viewModel.loadNotifications()
        }
        .task {
            await viewModel.loadNotifications()
        }
        .alert(
            localizationService.localizedString("error", table: "common"),
            isPresented: Binding(
                get: { viewModel.error != nil && !viewModel.notifications.isEmpty },
                set: { if !$0 { viewModel.error = nil } }
            )
        ) {
            Button(localizationService.localizedString("ok"), role: .cancel) {
                viewModel.error = nil
            }
        } message: {
            if let error = viewModel.error {
                Text(NetworkError.userFacingMessage(error))
            }
        }
    }
}

struct NotificationRow: View {
    let notification: AppNotification
    var onTap: (AppNotification) -> Void = { _ in }
    @StateObject private var localizationService = LocalizationService.shared

    private var copy: (String, String) {
        BookingNotificationCopy.display(
            title: notification.title,
            message: notification.message,
            language: localizationService.currentLanguage
        )
    }
    
    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: notification.icon)
                .foregroundColor(notification.isRead ? .secondary : .divePrimary)
                .font(.title3)
                .frame(width: 40)
            
            VStack(alignment: .leading, spacing: 4) {
                Text(copy.0)
                    .font(.headline)
                    .foregroundColor(notification.isRead ? .secondary : .primary)
                
                Text(copy.1)
                    .font(.subheadline)
                    .foregroundColor(.secondary)
                    .lineLimit(2)
                
                Text(notification.createdAt.formatted(date: .medium, time: .short))
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
            
            Spacer()
            
            if !notification.isRead {
                Circle()
                    .fill(Color.divePrimary)
                    .frame(width: 8, height: 8)
            }
        }
        .padding(.vertical, 4)
        .contentShape(Rectangle())
        .onTapGesture {
            onTap(notification)
        }
    }
}

struct AppNotification: Identifiable {
    let id: String
    let type: NotificationType
    /// Wire type string from API (e.g. `center_booking`) — used for deep-link rewrite.
    let typeKey: String
    let title: String
    let message: String
    let icon: String
    let isRead: Bool
    let createdAt: Date
    let actionURL: String?
    
    enum NotificationType {
        case booking
        case message
        case review
        case achievement
        case system
    }
}

@MainActor
class NotificationsViewModel: ObservableObject {
    @Published var notifications: [AppNotification] = []
    @Published var isLoading = false
    @Published var error: Error?
    
    func loadNotifications() async {
        isLoading = true
        error = nil
        
        do {
            struct NotificationsResponse: Codable {
                let notifications: [AppNotification]
            }
            
            let response: NotificationsResponse = try await NetworkService.shared.request(
                endpoint: "/api/notifications",
                method: .get
            )
            
            notifications = response.notifications
            AppIconBadgeSync.refreshAfterRead()
        } catch {
            self.error = error
        }
        
        isLoading = false
    }
    
    func deleteNotification(_ id: String) async {
        do {
            _ = try await NetworkService.shared.request(
                endpoint: "/api/notifications/\(id)",
                method: .delete,
                body: Optional<String>.none
            ) as EmptyResponse
            
            notifications.removeAll { $0.id == id }
        } catch {
            self.error = error
        }
    }
    
    func markAllAsRead() async {
        do {
            _ = try await NetworkService.shared.request(
                endpoint: "/api/notifications/read-all",
                method: .post,
                body: Optional<String>.none
            ) as EmptyResponse
            
            notifications = notifications.map { notification in
                AppNotification(
                    id: notification.id,
                    type: notification.type,
                    typeKey: notification.typeKey,
                    title: notification.title,
                    message: notification.message,
                    icon: notification.icon,
                    isRead: true,
                    createdAt: notification.createdAt,
                    actionURL: notification.actionURL
                )
            }
            AppIconBadgeSync.refreshAfterRead()
        } catch {
            self.error = error
        }
    }
    
    func handleNotificationTap(_ notification: AppNotification) {
        if !notification.isRead {
            Task { await markSingleRead(notification.id) }
        }
        guard let raw = notification.actionURL?.trimmingCharacters(in: .whitespacesAndNewlines),
              !raw.isEmpty else { return }
        // Legacy staff alerts used divehub://bookings (diver surface). Rewrite by typeKey.
        let resolved = DiveHubPushDeepLink.resolveBookingActionURL(raw, typeKey: notification.typeKey)
        guard let url = URL(string: resolved) else { return }

        // In-app only — never open http(s)/custom schemes from inbox taps
        // (server also strips non-divehub actionURLs; defense in depth).
        let scheme = (url.scheme ?? "").lowercased()
        guard scheme == "divehub" else { return }
        openDiveHubDeepLink(url)
    }

    private func markSingleRead(_ id: String) async {
        do {
            _ = try await NetworkService.shared.request(
                endpoint: "/api/notifications/\(id)/read",
                method: .post,
                body: Optional<String>.none
            ) as EmptyResponse
            if let idx = notifications.firstIndex(where: { $0.id == id }) {
                let n = notifications[idx]
                notifications[idx] = AppNotification(
                    id: n.id,
                    type: n.type,
                    typeKey: n.typeKey,
                    title: n.title,
                    message: n.message,
                    icon: n.icon,
                    isRead: true,
                    createdAt: n.createdAt,
                    actionURL: n.actionURL
                )
            }
            AppIconBadgeSync.refreshAfterRead()
        } catch {
            // Keep unread indicator; surface so mark-read failures are not silent (Android parity).
            self.error = error
        }
    }

    private func openDiveHubDeepLink(_ url: URL) {
        let host = (url.host ?? "").lowercased()
        switch host {
        case "social":
            NotificationCenter.default.post(name: .diveHubNavigateToSocial, object: nil)
        case "explore", "home", "map":
            NotificationCenter.default.post(name: .diveHubNavigateToExploreDiveSitesMap, object: nil)
        case "chat", "feed", "logbook", "profile", "trip", "trips",
             "dive_center", "center", "shop", "shops", "user", "instructor", "search", "hashtag",
             "bookings", "admin_bookings":
            DiveHubDeepLinkBus.open(url)
        default:
            DiveHubDeepLinkBus.open(url)
        }
    }
}

extension AppNotification: Codable {
    enum CodingKeys: String, CodingKey {
        case id
        case type
        case title
        case message
        case icon
        case isRead
        case createdAt
        case actionURL
    }
    
    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(String.self, forKey: .id)
        let typeString = try container.decode(String.self, forKey: .type)
        typeKey = typeString
        type = NotificationType(rawValue: typeString) ?? .system
        title = try container.decode(String.self, forKey: .title)
        message = try container.decode(String.self, forKey: .message)
        icon = try container.decode(String.self, forKey: .icon)
        isRead = try container.decode(Bool.self, forKey: .isRead)
        createdAt = try container.decode(Date.self, forKey: .createdAt)
        actionURL = try container.decodeIfPresent(String.self, forKey: .actionURL)
    }
    
    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(id, forKey: .id)
        try container.encode(typeKey.isEmpty ? type.rawValue : typeKey, forKey: .type)
        try container.encode(title, forKey: .title)
        try container.encode(message, forKey: .message)
        try container.encode(icon, forKey: .icon)
        try container.encode(isRead, forKey: .isRead)
        try container.encode(createdAt, forKey: .createdAt)
        try container.encodeIfPresent(actionURL, forKey: .actionURL)
    }
}

extension AppNotification.NotificationType: Codable {
    var rawValue: String {
        switch self {
        case .booking: return "booking"
        case .message: return "message"
        case .review: return "review"
        case .achievement: return "achievement"
        case .system: return "system"
        }
    }
    
    init?(rawValue: String) {
        switch rawValue {
        // Booking family (diver + center staff) — do not collapse to .system.
        case "booking", "booking_reminder", "center_booking", "booking_payment_review":
            self = .booking
        case "message": self = .message
        case "review": self = .review
        case "achievement": self = .achievement
        case "system": self = .system
        default: return nil
        }
    }
}

#Preview {
    NotificationsView()
}
