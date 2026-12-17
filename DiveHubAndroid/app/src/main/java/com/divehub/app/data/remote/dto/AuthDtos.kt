package com.divehub.app.data.remote.dto

import com.google.gson.annotations.SerializedName

data class LoginRequest(
    val email: String,
    val password: String,
)

data class RegisterRequest(
    val email: String,
    val password: String,
    val username: String,
    val countryCode: String,
    val firstName: String? = null,
    val lastName: String? = null,
    val phone: String? = null,
    val personalDataConsent: Boolean,
    val personalDataConsentText: String,
)

data class RefreshRequest(
    @SerializedName("refreshToken") val refreshToken: String,
)

/** `POST auth/logout` — revoke current refresh/access (or all sessions). */
data class LogoutRequest(
    @SerializedName("refreshToken") val refreshToken: String? = null,
    /** Denylist this access JWT jti so it cannot be reused after logout. */
    @SerializedName("accessToken") val accessToken: String? = null,
    @SerializedName("allSessions") val allSessions: Boolean? = null,
    /** This device's FCM token only — server must not wipe other devices' push bindings. */
    @SerializedName("pushToken") val pushToken: String? = null,
)

/** `POST auth/apple` — matches `AppleAuthDto` on the backend. */
data class AppleAuthRequest(
    @SerializedName("idToken") val idToken: String,
    @SerializedName("email") val email: String? = null,
    @SerializedName("firstName") val firstName: String? = null,
    @SerializedName("lastName") val lastName: String? = null,
    @SerializedName("personalDataConsent") val personalDataConsent: Boolean,
    @SerializedName("personalDataConsentText") val personalDataConsentText: String,
    /** New accounts are not created; the server returns a signup token for `auth/oauth/complete-signup`. */
    @SerializedName("deferNewAccount") val deferNewAccount: Boolean? = null,
)

/** `POST auth/google` — matches `GoogleAuthDto` on the backend. */
data class GoogleAuthRequest(
    @SerializedName("idToken") val idToken: String,
    @SerializedName("accessToken") val accessToken: String? = null,
    @SerializedName("email") val email: String? = null,
    @SerializedName("firstName") val firstName: String? = null,
    @SerializedName("lastName") val lastName: String? = null,
    @SerializedName("personalDataConsent") val personalDataConsent: Boolean,
    @SerializedName("personalDataConsentText") val personalDataConsentText: String,
    @SerializedName("deferNewAccount") val deferNewAccount: Boolean? = null,
)

/** `POST auth/oauth/complete-signup` — creates the deferred Apple/Google account. */
data class OAuthCompleteSignupRequest(
    @SerializedName("signupToken") val signupToken: String,
    @SerializedName("username") val username: String,
    @SerializedName("countryCode") val countryCode: String,
    @SerializedName("firstName") val firstName: String? = null,
    @SerializedName("lastName") val lastName: String? = null,
    /** `preset:<id>` only; photos are uploaded once the session exists. */
    @SerializedName("avatarUrl") val avatarUrl: String? = null,
)

data class AuthSessionResponse(
    @SerializedName("accessToken") val accessToken: String? = null,
    @SerializedName("refreshToken") val refreshToken: String? = null,
    @SerializedName("user") val user: UserDto,
    @SerializedName("mustChangePassword") val mustChangePassword: Boolean? = null,
    @SerializedName("isNewUser") val isNewUser: Boolean? = null,
    /** Admin TOTP step-up — no session tokens until `/auth/admin/2fa/verify`. */
    @SerializedName("requiresTwoFactor") val requiresTwoFactor: Boolean? = null,
    @SerializedName("preAuthToken") val preAuthToken: String? = null,
    /** Deferred Apple/Google signup: no account and no `user` until `auth/oauth/complete-signup`. */
    @SerializedName("requiresSignupCompletion") val requiresSignupCompletion: Boolean? = null,
    @SerializedName("signupToken") val signupToken: String? = null,
    @SerializedName("provider") val provider: String? = null,
    @SerializedName("email") val email: String? = null,
    @SerializedName("suggestedUsername") val suggestedUsername: String? = null,
    @SerializedName("firstName") val firstName: String? = null,
    @SerializedName("lastName") val lastName: String? = null,
)

data class ChangePasswordBody(
    @SerializedName("currentPassword") val currentPassword: String,
    @SerializedName("newPassword") val newPassword: String,
)

data class ChangePasswordResponse(
    @SerializedName("ok") val ok: Boolean? = null,
    @SerializedName("user") val user: UserDto,
)

data class ForgotPasswordRequest(
    @SerializedName("email") val email: String,
)

data class VerifyResetCodeRequest(
    @SerializedName("email") val email: String,
    @SerializedName("code") val code: String,
)

data class ResetPasswordRequest(
    @SerializedName("email") val email: String,
    @SerializedName("code") val code: String,
    @SerializedName("newPassword") val newPassword: String,
)

data class GenericMessageResponse(
    @SerializedName("message") val message: String? = null,
)

data class UpdateProfileRequest(
    @SerializedName("email") val email: String? = null,
    @SerializedName("firstName") val firstName: String? = null,
    @SerializedName("lastName") val lastName: String? = null,
    @SerializedName("phone") val phone: String? = null,
    @SerializedName("bio") val bio: String? = null,
    @SerializedName("language") val language: String? = null,
    @SerializedName("avatarUrl") val avatarUrl: String? = null,
    @SerializedName("countryCode") val countryCode: String? = null,
    @SerializedName("diverProfile") val diverProfile: Map<String, Any?>? = null,
)

data class ConfirmEmailChangeRequest(
    @SerializedName("code") val code: String,
)

data class OAuthLinkSendCodeRequest(
    @SerializedName("idToken") val idToken: String,
    @SerializedName("provider") val provider: String,
    @SerializedName("personalDataConsent") val personalDataConsent: Boolean = true,
    @SerializedName("personalDataConsentText") val personalDataConsentText: String,
)

data class OAuthUnlinkRequest(
    @SerializedName("provider") val provider: String,
    @SerializedName("password") val password: String,
)

data class OAuthLinkConfirmRequest(
    @SerializedName("idToken") val idToken: String,
    @SerializedName("provider") val provider: String,
    @SerializedName("password") val password: String? = null,
    @SerializedName("emailCode") val emailCode: String? = null,
    @SerializedName("personalDataConsent") val personalDataConsent: Boolean = true,
    @SerializedName("personalDataConsentText") val personalDataConsentText: String,
)

data class DeleteMyAccountRequest(
    @SerializedName("confirmation") val confirmation: String = "DELETE",
    @SerializedName("currentPassword") val currentPassword: String? = null,
    @SerializedName("emailCode") val emailCode: String? = null,
)

data class AbortIncompleteSignupResponse(
    @SerializedName("ok") val ok: Boolean? = null,
    @SerializedName("deleted") val deleted: Boolean? = null,
)

data class UserDto(
    @SerializedName("id") val id: String,
    @SerializedName("email") val email: String,
    @SerializedName("username") val username: String? = null,
    @SerializedName("phone") val phone: String? = null,
    @SerializedName("firstName") val firstName: String? = null,
    @SerializedName("lastName") val lastName: String? = null,
    @SerializedName("avatarUrl") val avatarUrl: String? = null,
    @SerializedName("role") val role: String? = null,
    @SerializedName("subscriptionTier") val subscriptionTier: String? = null,
    @SerializedName("subscriptionExpiresAt") val subscriptionExpiresAt: String? = null,
    /** Client-side mirror of iOS `subscriptionStatus` when server omits it. */
    @SerializedName("subscriptionStatus") val subscriptionStatus: String? = null,
    @SerializedName("certificationLevel") val certificationLevel: String? = null,
    @SerializedName("bio") val bio: String? = null,
    @SerializedName("diveCenterId") val diveCenterId: String? = null,
    @SerializedName("shopId") val shopId: String? = null,
    @SerializedName("language") val language: String? = null,
    @SerializedName("countryCode") val countryCode: String? = null,
    @SerializedName("diverProfile") val diverProfile: Map<String, Any?>? = null,
    @SerializedName("totalDives") val totalDives: Int? = null,
    @SerializedName("mustChangePassword") val mustChangePassword: Boolean? = null,
    /** Linked IdP flags from /auth/me (for unlink UI). */
    @SerializedName("appleLinked") val appleLinked: Boolean? = null,
    @SerializedName("googleLinked") val googleLinked: Boolean? = null,
    @SerializedName("hasPassword") val hasPassword: Boolean? = null,
    /** New email awaiting OTP confirmation (POST /auth/email/confirm). */
    @SerializedName("pendingEmail") val pendingEmail: String? = null,
    /** Privacy flags from /auth/me (server source of truth for location sharing). */
    @SerializedName("shareLocation") val shareLocation: Boolean? = null,
    @SerializedName("showInFriendSearch") val showInFriendSearch: Boolean? = null,
    @SerializedName("publicProfile") val publicProfile: Boolean? = null,
    @SerializedName("shareLogbook") val shareLogbook: Boolean? = null,
    /** Optimistic concurrency for privacy column patches. */
    @SerializedName("privacySettingsRev") val privacySettingsRev: Int? = null,
    @SerializedName("createdAt") val createdAt: String? = null,
    @SerializedName("updatedAt") val updatedAt: String? = null,
) {
    fun displayName(): String {
        val fn = firstName?.trim().orEmpty()
        val ln = lastName?.trim().orEmpty()
        return when {
            fn.isNotEmpty() && ln.isNotEmpty() -> "$fn $ln"
            fn.isNotEmpty() -> fn
            ln.isNotEmpty() -> ln
            else -> email.substringBefore('@')
        }
    }
}

fun UserDto.isPostRegistrationProWelcomeEligible(): Boolean {
    val tier = subscriptionTier?.lowercase().orEmpty()
    val status = subscriptionStatus?.lowercase().orEmpty()
    return tier.contains("pro") || status.contains("trial") || status.contains("pro")
}
