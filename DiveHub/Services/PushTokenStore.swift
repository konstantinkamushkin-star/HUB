//
//  PushTokenStore.swift
//  DiveHub
//
//  Persist APNs token registration failures so we retry instead of silent forever.
//

import Foundation

enum PushTokenStore {
    private static let pendingKey = "divehub.pending_apns_token"
    private static let lastRegisteredKey = "divehub.last_registered_apns_token"
    private static let lastErrorKey = "divehub.apns_register_last_error"

    static var pendingToken: String? {
        get { UserDefaults.standard.string(forKey: pendingKey) }
        set {
            if let newValue, !newValue.isEmpty {
                UserDefaults.standard.set(newValue, forKey: pendingKey)
            } else {
                UserDefaults.standard.removeObject(forKey: pendingKey)
            }
        }
    }

    static var lastRegisteredToken: String? {
        get { UserDefaults.standard.string(forKey: lastRegisteredKey) }
        set {
            if let newValue, !newValue.isEmpty {
                UserDefaults.standard.set(newValue, forKey: lastRegisteredKey)
                UserDefaults.standard.removeObject(forKey: pendingKey)
                UserDefaults.standard.removeObject(forKey: lastErrorKey)
            } else {
                UserDefaults.standard.removeObject(forKey: lastRegisteredKey)
            }
        }
    }

    static var lastError: String? {
        get { UserDefaults.standard.string(forKey: lastErrorKey) }
        set {
            if let newValue, !newValue.isEmpty {
                UserDefaults.standard.set(String(newValue.prefix(500)), forKey: lastErrorKey)
            } else {
                UserDefaults.standard.removeObject(forKey: lastErrorKey)
            }
        }
    }

    static func markPending(token: String, error: String?) {
        pendingToken = token
        lastError = error
    }

    static func clearSessionTokens() {
        UserDefaults.standard.removeObject(forKey: pendingKey)
        UserDefaults.standard.removeObject(forKey: lastRegisteredKey)
        UserDefaults.standard.removeObject(forKey: lastErrorKey)
    }
}
