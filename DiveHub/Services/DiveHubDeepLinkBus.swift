//
//  DiveHubDeepLinkBus.swift
//  DiveHub — cold-start-safe divehub:// routing (APNs tap / onOpenURL).
//

import Foundation

/// Buffers a `divehub://` URL until a shell observer is mounted (cold start),
/// and posts `.diveHubOpenURL` for warm listeners.
enum DiveHubDeepLinkBus {
    private static let lock = NSLock()
    private static var pending: URL?
    /// `divehub://social?groupTripId=` / `trips?groupTripId=` — Trips hub Group Trips segment.
    private static var pendingGroupTripId: String?

    /// Store + broadcast. Shells should `acknowledge` on handle and `consumePending` on appear.
    static func open(_ url: URL) {
        guard (url.scheme ?? "").lowercased() == "divehub" else { return }
        lock.lock()
        pending = url
        lock.unlock()
        DispatchQueue.main.async {
            NotificationCenter.default.post(name: .diveHubOpenURL, object: url)
        }
    }

    static func setPendingGroupTripId(_ id: String?) {
        let trimmed = id?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        lock.lock()
        pendingGroupTripId = trimmed.isEmpty ? nil : trimmed
        lock.unlock()
        if !trimmed.isEmpty {
            DispatchQueue.main.async {
                NotificationCenter.default.post(
                    name: .diveHubOpenGroupTrip,
                    object: trimmed
                )
            }
        }
    }

    static func peekPendingGroupTripId() -> String? {
        lock.lock()
        defer { lock.unlock() }
        return pendingGroupTripId
    }

    static func consumePendingGroupTripId() -> String? {
        lock.lock()
        defer { lock.unlock() }
        let id = pendingGroupTripId
        pendingGroupTripId = nil
        return id
    }

    /// Clears pending after a live observer handled the notification.
    static func acknowledge(_ url: URL) {
        lock.lock()
        if pending == url {
            pending = nil
        }
        lock.unlock()
    }

    /// Cold start: inspect buffered URL without clearing (shells ack only when handled).
    static func peekPending() -> URL? {
        lock.lock()
        defer { lock.unlock() }
        return pending
    }

    /// Cold start: take buffered URL once the shell is ready.
    static func consumePending() -> URL? {
        lock.lock()
        defer { lock.unlock() }
        let url = pending
        pending = nil
        return url
    }
}

/// Resolve push `userInfo` → `divehub://…` (Android FCM parity).
enum DiveHubPushDeepLink {
    static func url(fromUserInfo userInfo: [AnyHashable: Any]) -> URL? {
        let type = string(userInfo, "type")
        let bookingId = string(userInfo, "bookingId")
        let conversationId = string(userInfo, "conversationId")
        let rawAction = string(userInfo, "actionUrl")

        let resolved: String
        if !rawAction.isEmpty {
            resolved = resolveBookingActionURL(rawAction, typeKey: type)
        } else {
            switch true {
            case type == "friend_request":
                resolved = "divehub://social"
            case type == "group_trip_invite":
                let groupTripId = string(userInfo, "groupTripId")
                resolved = groupTripId.isEmpty
                    ? "divehub://social"
                    : "divehub://social?groupTripId=\(groupTripId)"
            case !conversationId.isEmpty:
                resolved = "divehub://chat?conversationId=\(conversationId)"
            case type == "message":
                resolved = "divehub://chat"
            case type == "center_booking" || type == "booking_payment_review":
                resolved = bookingId.isEmpty
                    ? "divehub://admin_bookings"
                    : "divehub://admin_bookings?bookingId=\(bookingId)"
            case type == "booking" || type == "booking_reminder":
                resolved = bookingId.isEmpty
                    ? "divehub://bookings"
                    : "divehub://bookings?bookingId=\(bookingId)"
            default:
                return nil
            }
        }
        guard let url = URL(string: resolved), (url.scheme ?? "").lowercased() == "divehub" else {
            return nil
        }
        return url
    }

    /// Legacy staff alerts used `divehub://bookings` (diver surface). Rewrite by typeKey.
    static func resolveBookingActionURL(_ raw: String, typeKey: String) -> String {
        let key = typeKey.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard key == "center_booking" || key == "booking_payment_review" else { return raw }
        guard let url = URL(string: raw), (url.scheme ?? "").lowercased() == "divehub",
              (url.host ?? "").lowercased() == "bookings" else { return raw }
        let bookingId = URLComponents(url: url, resolvingAgainstBaseURL: false)?
            .queryItems?
            .first(where: { $0.name.lowercased() == "bookingid" })?
            .value?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if bookingId.isEmpty {
            return "divehub://admin_bookings"
        }
        return "divehub://admin_bookings?bookingId=\(bookingId)"
    }

    private static func string(_ userInfo: [AnyHashable: Any], _ key: String) -> String {
        if let s = userInfo[key] as? String {
            return s.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        if let n = userInfo[key] as? NSNumber {
            return n.stringValue
        }
        return ""
    }
}
