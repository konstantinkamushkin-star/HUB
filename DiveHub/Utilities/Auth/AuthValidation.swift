//
//  AuthValidation.swift
//  DiveHub
//
//  Pure auth validation shared by UI + unit tests (iOS ↔ Android parity).
//

import Foundation

enum AuthValidation {
    /// Same email shape used by Login / Forgot Password / Register.
    static let emailRegex = "[A-Z0-9a-z._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,64}"

    static func normalizedEmail(_ raw: String) -> String {
        raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    }

    static func isValidEmail(_ raw: String) -> Bool {
        let email = normalizedEmail(raw)
        guard email.contains("@") else { return false }
        return NSPredicate(format: "SELF MATCHES %@", emailRegex).evaluate(with: email)
    }

    /// Strip spaces / thin spaces from OTP pasted from email HTML.
    static func normalizedVerificationCode(_ raw: String) -> String {
        raw.filter { !$0.isWhitespace }
    }

    static func isValidVerificationCode(_ raw: String) -> Bool {
        let code = normalizedVerificationCode(raw)
        return code.count == 6 && code.allSatisfy(\.isNumber)
    }

    /// Latin letter + digit, min 8 — matches ForcePasswordChange / backend change-password.
    static func passwordMeetsPolicy(_ password: String) -> Bool {
        guard password.count >= 8 else { return false }
        let hasLetter = password.range(of: "[a-zA-Z]", options: .regularExpression) != nil
        let hasDigit = password.range(of: "\\d", options: .regularExpression) != nil
        return hasLetter && hasDigit
    }

    static func isPrivateRelayEmail(_ email: String) -> Bool {
        email.lowercased().contains("privaterelay.appleid.com")
    }

    /// Map Nest English OTP messages → semantic keys (for localization layer).
    static func otpErrorKey(fromAPIMessage message: String, statusCode: Int) -> String {
        let lower = message.lowercased()
        if statusCode == 410 || (lower.contains("verification code") && lower.contains("expired")) {
            return "verificationCodeExpired"
        }
        if statusCode == 404 || (lower.contains("verification code") && lower.contains("not found"))
            || lower.contains("user not found") {
            return "verificationCodeNotFound"
        }
        if lower.contains("invalid verification code") {
            return "invalidVerificationCode"
        }
        return "serverError"
    }
}
