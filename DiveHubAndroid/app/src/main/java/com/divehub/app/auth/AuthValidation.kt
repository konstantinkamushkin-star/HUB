package com.divehub.app.auth

/**
 * Pure auth validation shared by UI + unit tests (Android ↔ iOS parity).
 */
object AuthValidation {
    private val emailRegex =
        Regex("[A-Z0-9a-z._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,64}")

    fun normalizedEmail(raw: String): String =
        raw.trim().lowercase()

    fun isValidEmail(raw: String): Boolean {
        val email = normalizedEmail(raw)
        if (!email.contains("@")) return false
        return emailRegex.matches(email)
    }

    /** Strip spaces / thin spaces from OTP pasted from email HTML. */
    fun normalizedVerificationCode(raw: String): String =
        raw.filterNot { it.isWhitespace() }

    fun isValidVerificationCode(raw: String): Boolean {
        val code = normalizedVerificationCode(raw)
        return code.length == 6 && code.all { it.isDigit() }
    }

    /** Latin letter + digit, min 8 — matches iOS / backend change-password. */
    fun passwordMeetsPolicy(password: String): Boolean {
        if (password.length < 8) return false
        val hasLetter = password.any { it in 'a'..'z' || it in 'A'..'Z' }
        val hasDigit = password.any { it.isDigit() }
        return hasLetter && hasDigit
    }

    fun isPrivateRelayEmail(email: String): Boolean =
        email.lowercase().contains("privaterelay.appleid.com")

    fun otpErrorKey(fromApiMessage: String, statusCode: Int): String {
        val lower = fromApiMessage.lowercase()
        if (statusCode == 410 || (lower.contains("verification code") && lower.contains("expired"))) {
            return "verificationCodeExpired"
        }
        if (statusCode == 404 ||
            (lower.contains("verification code") && lower.contains("not found")) ||
            lower.contains("user not found")
        ) {
            return "verificationCodeNotFound"
        }
        if (lower.contains("invalid verification code")) {
            return "invalidVerificationCode"
        }
        return "serverError"
    }
}
