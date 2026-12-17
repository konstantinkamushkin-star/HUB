//
//  OAuthProfileSupport.swift
//  DiveHub
//

import Foundation

enum AuthSignInMethod: String, Codable {
    case email
    case apple
    case google
}

/// Apple отдаёт имя только при первом входе — сохраняем локально для онбординга.
enum AppleSignInProfileCache {
    private static let firstNameKey = "apple_sign_in_given_name"
    private static let lastNameKey = "apple_sign_in_family_name"
    private static let emailKey = "apple_sign_in_email"

    static func save(firstName: String?, lastName: String?, email: String?) {
        let defaults = UserDefaults.standard
        if let firstName, !firstName.isEmpty { defaults.set(firstName, forKey: firstNameKey) }
        if let lastName, !lastName.isEmpty { defaults.set(lastName, forKey: lastNameKey) }
        if let email, !email.isEmpty { defaults.set(email, forKey: emailKey) }
    }

    static func load() -> (firstName: String?, lastName: String?, email: String?) {
        let defaults = UserDefaults.standard
        return (
            defaults.string(forKey: firstNameKey),
            defaults.string(forKey: lastNameKey),
            defaults.string(forKey: emailKey)
        )
    }

    static func clear() {
        let defaults = UserDefaults.standard
        defaults.removeObject(forKey: firstNameKey)
        defaults.removeObject(forKey: lastNameKey)
        defaults.removeObject(forKey: emailKey)
    }
}

enum UsernameSuggestion {
    /// 3–30 символов: a-z, 0-9, _ (как на бэкенде).
    static func from(email: String, userId: String) -> String {
        let local = email.components(separatedBy: "@").first ?? ""
        var base = local.lowercased()
            .replacingOccurrences(of: "@", with: "")
            .replacingOccurrences(of: "[^a-z0-9_]", with: "", options: .regularExpression)
        if base.count < 3 {
            let idPart = userId.lowercased().replacingOccurrences(of: "[^a-z0-9]", with: "")
            base = "diver_" + String(idPart.prefix(20))
        }
        if base.count < 3 { base = "diver_user" }
        return String(base.prefix(30))
    }
}

extension AuthenticationService {
    var usedOAuthSignIn: Bool {
        lastSignInMethod == .apple || lastSignInMethod == .google
    }
}
