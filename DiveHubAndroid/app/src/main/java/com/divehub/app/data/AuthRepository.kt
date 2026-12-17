package com.divehub.app.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.divehub.app.AppGraph
import com.divehub.app.data.remote.dto.AppleAuthRequest
import com.divehub.app.data.remote.dto.AuthSessionResponse
import com.divehub.app.data.remote.dto.ConfirmEmailChangeRequest
import com.divehub.app.data.remote.dto.GoogleAuthRequest
import com.divehub.app.data.remote.dto.ChangePasswordBody
import com.divehub.app.data.remote.dto.DeleteMyAccountRequest
import com.divehub.app.data.remote.dto.ForgotPasswordRequest
import com.divehub.app.data.remote.dto.LoginRequest
import com.divehub.app.data.remote.dto.OAuthCompleteSignupRequest
import com.divehub.app.data.remote.dto.OAuthLinkConfirmRequest
import com.divehub.app.data.remote.dto.OAuthLinkSendCodeRequest
import com.divehub.app.data.remote.dto.RegisterRequest
import com.divehub.app.data.remote.dto.ResetPasswordRequest
import com.divehub.app.data.remote.dto.UpdateProfileRequest
import com.divehub.app.data.remote.dto.UserDto
import com.divehub.app.data.remote.dto.VerifyResetCodeRequest
import com.divehub.app.data.local.AdminDashboardLayout
import com.divehub.app.util.ConsentTexts
import com.google.gson.JsonParser
import com.divehub.app.R
import com.divehub.app.localization.AppLocale
import com.divehub.app.ui.localization.stringForLanguageTag
import com.divehub.app.util.UserFacingError
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import retrofit2.HttpException
import java.io.File
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody

/** Thrown when Google/Apple matches an existing password account and needs step-up. */
class OAuthLinkRequiredException(
    val provider: String,
    val idToken: String,
    message: String,
) : Exception(message)

/** New Apple/Google account the server has not created yet. */
data class PendingOAuthSignup(
    val provider: String,
    val signupToken: String,
    val email: String?,
    val suggestedUsername: String?,
    val firstName: String?,
    val lastName: String?,
)

/** Thrown instead of signing in: nickname, name and avatar must be confirmed before the account exists. */
class OAuthSignupRequiredException(val pending: PendingOAuthSignup) : Exception("OAuth signup required")

class AuthRepository(private val graph: AppGraph) {

    suspend fun login(email: String, password: String) {
        val api = graph.authApi()
        val res = api.login(LoginRequest(email.trim(), password))
        requireSessionTokens(res)
        val user = res.user.copy(mustChangePassword = res.mustChangePassword ?: res.user.mustChangePassword)
        applyIncomingSession(res.accessToken!!, res.refreshToken!!, user)
        ProfilePreferencesRepository(graph).applyPrivacyFromServerUser(user)
    }

    suspend fun loginWithApple(
        idToken: String,
        email: String?,
        firstName: String?,
        lastName: String?,
    ) {
        val api = graph.authApi()
        try {
            val res = api.apple(
                AppleAuthRequest(
                    idToken = idToken,
                    email = email?.trim()?.lowercase()?.takeIf { it.isNotEmpty() },
                    firstName = firstName?.trim()?.takeIf { it.isNotEmpty() },
                    lastName = lastName?.trim()?.takeIf { it.isNotEmpty() },
                    personalDataConsent = true,
                    personalDataConsentText = ConsentTexts.appleOAuthConsentText(),
                    deferNewAccount = true,
                ),
            )
            res.pendingSignup("apple")?.let { throw OAuthSignupRequiredException(it) }
            requireSessionTokens(res)
            val user = res.user.copy(mustChangePassword = res.mustChangePassword ?: res.user.mustChangePassword)
            applyIncomingSession(res.accessToken!!, res.refreshToken!!, user)
            ProfilePreferencesRepository(graph).applyPrivacyFromServerUser(user)
            maybeSetPendingPostRegistrationProWelcome(res)
        } catch (e: HttpException) {
            rethrowOAuthOrHttp(e, provider = "apple", idToken = idToken)
        }
    }

    suspend fun loginWithGoogle(
        idToken: String,
        email: String?,
        firstName: String?,
        lastName: String?,
    ) {
        val api = graph.authApi()
        try {
            val res = api.google(
                GoogleAuthRequest(
                    idToken = idToken,
                    accessToken = null,
                    email = email?.trim()?.lowercase()?.takeIf { it.isNotEmpty() },
                    firstName = firstName?.trim()?.takeIf { it.isNotEmpty() },
                    lastName = lastName?.trim()?.takeIf { it.isNotEmpty() },
                    personalDataConsent = true,
                    personalDataConsentText = ConsentTexts.googleOAuthConsentText(),
                    deferNewAccount = true,
                ),
            )
            res.pendingSignup("google")?.let { throw OAuthSignupRequiredException(it) }
            requireSessionTokens(res)
            val user = res.user.copy(mustChangePassword = res.mustChangePassword ?: res.user.mustChangePassword)
            applyIncomingSession(res.accessToken!!, res.refreshToken!!, user)
            ProfilePreferencesRepository(graph).applyPrivacyFromServerUser(user)
            maybeSetPendingPostRegistrationProWelcome(res)
        } catch (e: HttpException) {
            rethrowOAuthOrHttp(e, provider = "google", idToken = idToken)
        }
    }

    suspend fun completeOAuthSignup(
        pending: PendingOAuthSignup,
        username: String,
        countryCode: String,
        firstName: String?,
        lastName: String?,
        avatarPresetUrl: String?,
    ) {
        val res = graph.authApi().oauthCompleteSignup(
            OAuthCompleteSignupRequest(
                signupToken = pending.signupToken,
                username = username.trim().removePrefix("@").lowercase(),
                countryCode = countryCode.trim().uppercase(),
                firstName = firstName?.trim()?.takeIf { it.isNotEmpty() },
                lastName = lastName?.trim()?.takeIf { it.isNotEmpty() },
                avatarUrl = avatarPresetUrl?.takeIf { it.startsWith("preset:") },
            ),
        )
        requireSessionTokens(res)
        val user = res.user.copy(mustChangePassword = res.mustChangePassword ?: res.user.mustChangePassword)
        applyIncomingSession(res.accessToken!!, res.refreshToken!!, user)
        ProfilePreferencesRepository(graph).applyPrivacyFromServerUser(user)
        maybeSetPendingPostRegistrationProWelcome(res)
    }

    private fun AuthSessionResponse.pendingSignup(provider: String): PendingOAuthSignup? {
        val token = signupToken?.takeIf { requiresSignupCompletion == true && it.isNotBlank() } ?: return null
        return PendingOAuthSignup(
            provider = provider,
            signupToken = token,
            email = email,
            suggestedUsername = suggestedUsername,
            firstName = firstName,
            lastName = lastName,
        )
    }

    suspend fun sendOAuthLinkCode(provider: String, idToken: String) {
        val consent = if (provider == "apple") {
            ConsentTexts.appleOAuthConsentText()
        } else {
            ConsentTexts.googleOAuthConsentText()
        }
        graph.authApi().oauthLinkSendCode(
            OAuthLinkSendCodeRequest(
                idToken = idToken,
                provider = provider,
                personalDataConsent = true,
                personalDataConsentText = consent,
            ),
        )
    }

    suspend fun confirmOAuthLink(
        provider: String,
        idToken: String,
        password: String? = null,
        emailCode: String? = null,
    ) {
        val consent = if (provider == "apple") {
            ConsentTexts.appleOAuthConsentText()
        } else {
            ConsentTexts.googleOAuthConsentText()
        }
        val res = graph.authApi().oauthLink(
            OAuthLinkConfirmRequest(
                idToken = idToken,
                provider = provider,
                password = password?.trim()?.takeIf { it.isNotEmpty() },
                emailCode = emailCode?.trim()?.takeIf { it.isNotEmpty() },
                personalDataConsent = true,
                personalDataConsentText = consent,
            ),
        )
        requireSessionTokens(res)
        val user = res.user.copy(mustChangePassword = res.mustChangePassword ?: res.user.mustChangePassword)
        applyIncomingSession(res.accessToken!!, res.refreshToken!!, user)
        ProfilePreferencesRepository(graph).applyPrivacyFromServerUser(user)
    }

    /**
     * Detach Apple/Google after password step-up. Rotates session tokens.
     */
    suspend fun unlinkOAuthProvider(provider: String, password: String): UserDto {
        val res = graph.authApi().oauthUnlink(
            com.divehub.app.data.remote.dto.OAuthUnlinkRequest(
                provider = provider.trim().lowercase(),
                password = password,
            ),
        )
        requireSessionTokens(res)
        val user = res.user.copy(mustChangePassword = res.mustChangePassword ?: res.user.mustChangePassword)
        applyIncomingSession(res.accessToken!!, res.refreshToken!!, user)
        ProfilePreferencesRepository(graph).applyPrivacyFromServerUser(user)
        return user
    }

    suspend fun confirmEmailChange(code: String): UserDto {
        val res = graph.authApi().confirmEmailChange(
            ConfirmEmailChangeRequest(code = code.trim()),
        )
        if (!res.accessToken.isNullOrBlank() && !res.refreshToken.isNullOrBlank()) {
            applyIncomingSession(res.accessToken!!, res.refreshToken!!, res.user)
        } else {
            graph.tokenStore.updateUserJson(graph.gson.toJson(res.user))
        }
        return res.user
    }

    suspend fun register(
        email: String,
        password: String,
        username: String,
        countryCode: String,
        personalDataConsent: Boolean,
    ): UserDto? {
        val api = graph.authApi()
        val res = api.register(
            RegisterRequest(
                email = email.trim().lowercase(),
                password = password,
                username = username.trim().removePrefix("@").lowercase(),
                countryCode = countryCode.trim().uppercase(),
                phone = null,
                personalDataConsent = personalDataConsent,
                personalDataConsentText = ConsentTexts.registrationConsentText(),
            ),
        )
        requireSessionTokens(res)
        applyIncomingSession(res.accessToken!!, res.refreshToken!!, res.user)
        graph.tokenStore.setPendingPostRegistrationProWelcome(true)
        ProfilePreferencesRepository(graph).applyPrivacyFromServerUser(res.user)
        return res.user
    }

    /**
     * Admin accounts with TOTP enrolled get a challenge instead of tokens.
     * Diver app has no TOTP UI — fail clearly rather than NPE on null tokens.
     */
    private fun requireSessionTokens(res: AuthSessionResponse) {
        if (res.requiresTwoFactor == true || !res.preAuthToken.isNullOrBlank()) {
            throw IOException(
                "Two-factor authentication is required for this account. Use the admin panel to sign in.",
            )
        }
        if (res.accessToken.isNullOrBlank() || res.refreshToken.isNullOrBlank()) {
            throw IOException("Login response missing session tokens")
        }
    }

    /**
     * Persist a new auth session after scrubbing prior-account local state when the
     * user id changes (or when orphan offline/gear from a wiped token still remains).
     */
    private suspend fun applyIncomingSession(
        accessToken: String,
        refreshToken: String,
        user: UserDto,
    ) {
        val priorUserId = cachedUser()?.id?.trim()?.takeIf { it.isNotEmpty() }
        val newUserId = user.id.trim()
        val switchingAccounts = priorUserId != null && priorUserId != newUserId
        if (switchingAccounts) {
            runCatching { graph.offlineDiveLogQueue.clearAll() }
            runCatching { graph.diveEditorRecentStore.clearAll() }
            runCatching {
                com.divehub.app.services.AchievementRefresh.clearSessionLocal(
                    graph.application,
                    priorUserId,
                )
            }
            runCatching { graph.tokenStore.clearUserScopedCaches() }
        } else if (priorUserId == null) {
            // Token-less login: drop offline rows that belong to someone else (or legacy
            // entries with no owner) so they cannot flush under this account.
            runCatching {
                val pending = graph.offlineDiveLogQueue.loadPending()
                val foreignOrLegacy = pending.filter { entry ->
                    val owner = entry.ownerUserId?.trim()?.takeIf { it.isNotEmpty() }
                    owner == null || owner != newUserId
                }
                if (foreignOrLegacy.isNotEmpty()) {
                    if (foreignOrLegacy.size == pending.size) {
                        graph.offlineDiveLogQueue.clearAll()
                    } else {
                        foreignOrLegacy.forEach { graph.offlineDiveLogQueue.remove(it.id) }
                    }
                }
            }
            // Gallery is device-global (no owner id) — wipe orphans so they cannot
            // sync under this fresh session.
            runCatching { graph.diveEditorRecentStore.clearAll() }
            runCatching { graph.tokenStore.clearUserScopedCaches() }
        }
        graph.tokenStore.saveSession(
            accessToken,
            refreshToken,
            graph.gson.toJson(user),
        )
        graph.resetApiClient()
    }

    private suspend fun maybeSetPendingPostRegistrationProWelcome(res: AuthSessionResponse) {
        val isNew = when (res.isNewUser) {
            true -> true
            false -> false
            null -> {
                val createdAt = res.user.createdAt ?: return
                val created = runCatching { java.time.Instant.parse(createdAt) }.getOrNull() ?: return
                val ageSeconds = java.time.Duration.between(created, java.time.Instant.now()).seconds
                ageSeconds in 0 until 5L * 60L
            }
        }
        if (!isNew) return
        graph.tokenStore.setPendingPostRegistrationProWelcome(true)
    }

    suspend fun requestPasswordReset(email: String) {
        val api = graph.authApi()
        api.forgotPassword(ForgotPasswordRequest(email = email.trim().lowercase()))
    }

    suspend fun verifyResetCode(email: String, code: String) {
        val api = graph.authApi()
        api.verifyResetCode(
            VerifyResetCodeRequest(email = email.trim().lowercase(), code = code.trim()),
        )
    }

    suspend fun resetPassword(email: String, code: String, newPassword: String) {
        val api = graph.authApi()
        api.resetPassword(
            ResetPasswordRequest(
                email = email.trim().lowercase(),
                code = code.trim(),
                newPassword = newPassword,
            ),
        )
    }

    suspend fun refreshProfile(): UserDto {
        val api = graph.authApi()
        val user = api.me()
        graph.tokenStore.updateUserJson(graph.gson.toJson(user))
        ProfilePreferencesRepository(graph).applyPrivacyFromServerUser(user)
        return user
    }

    /**
     * Persists partner admin home layout under `diverProfile.adminDashboardLayout` (server merge).
     * Sends `expectedAdminDashboardLayoutRev` for optimistic concurrency (409 → rebase).
     */
    suspend fun patchAdminDashboardLayout(layout: AdminDashboardLayout): UserDto {
        val u = cachedUser() ?: throw IllegalStateException("not_signed_in")
        @Suppress("UNCHECKED_CAST")
        val inner = u.diverProfile?.get("adminDashboardLayout") as? Map<String, Any?>
        val merged = layout.mergeIntoExisting(inner)
        val dp = LinkedHashMap<String, Any?>()
        u.diverProfile?.let { dp.putAll(it) }
        dp["adminDashboardLayout"] = merged
        attachAdminDashboardLayoutExpectedRev(dp, u.diverProfile)
        return updateProfile(diverProfile = dp)
    }

    /** Mutate raw `adminDashboardLayout` map (iOS bottom bar / quick actions). */
    suspend fun patchAdminDashboardMap(mutator: (MutableMap<String, Any?>) -> Unit): UserDto {
        val u = cachedUser() ?: throw IllegalStateException("not_signed_in")
        @Suppress("UNCHECKED_CAST")
        val inner = (u.diverProfile?.get("adminDashboardLayout") as? Map<String, Any?>)?.toMutableMap()
            ?: linkedMapOf<String, Any?>()
        mutator(inner)
        val dp = LinkedHashMap<String, Any?>()
        u.diverProfile?.let { dp.putAll(it) }
        dp["adminDashboardLayout"] = inner
        attachAdminDashboardLayoutExpectedRev(dp, u.diverProfile)
        return updateProfile(diverProfile = dp)
    }

    suspend fun resetAdminDashboardLayout(): UserDto {
        val u = cachedUser() ?: throw IllegalStateException("not_signed_in")
        val dp = LinkedHashMap<String, Any?>()
        u.diverProfile?.let { dp.putAll(it) }
        dp["adminDashboardLayout"] = AdminDashboardLayout.defaultServerMapAllPlatforms()
        attachAdminDashboardLayoutExpectedRev(dp, u.diverProfile)
        return updateProfile(diverProfile = dp)
    }

    private fun attachAdminDashboardLayoutExpectedRev(
        dp: MutableMap<String, Any?>,
        diverProfile: Map<String, Any?>?,
    ) {
        dp["expectedAdminDashboardLayoutRev"] = readAdminDashboardLayoutRev(diverProfile)
        // Server-owned concurrency fields — never forge them from the client.
        dp.remove("adminDashboardLayoutRev")
        dp.remove("adminDashboardLayoutUpdatedAt")
    }

    private fun readAdminDashboardLayoutRev(diverProfile: Map<String, Any?>?): Int {
        val raw = diverProfile?.get("adminDashboardLayoutRev") ?: return 0
        return when (raw) {
            is Number -> raw.toInt().coerceAtLeast(0)
            is String -> raw.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
            else -> 0
        }
    }

    /** Attach `expectedEmergencyRev` and strip server-owned emergency concurrency fields. */
    fun attachEmergencyExpectedRev(
        dp: MutableMap<String, Any?>,
        diverProfile: Map<String, Any?>?,
    ) {
        dp["expectedEmergencyRev"] = readEmergencyRev(diverProfile)
        dp.remove("emergencyRev")
        dp.remove("emergencyUpdatedAt")
    }

    fun readEmergencyRev(diverProfile: Map<String, Any?>?): Int {
        val raw = diverProfile?.get("emergencyRev") ?: return 0
        return when (raw) {
            is Number -> raw.toInt().coerceAtLeast(0)
            is String -> raw.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
            else -> 0
        }
    }

    /**
     * Keys that must not be echoed on a generic profile PATCH — each has its own
     * expected*Rev writer (gear kits, emergency, admin layout).
     */
    fun stripConcurrencyProtectedDiverProfileKeys(dp: MutableMap<String, Any?>) {
        listOf(
            "savedGearProfiles",
            "savedGearProfilesRev",
            "savedGearProfilesUpdatedAt",
            "expectedSavedGearProfilesRev",
            "emergency",
            "emergencyRev",
            "emergencyUpdatedAt",
            "expectedEmergencyRev",
            "adminDashboardLayout",
            "adminDashboardLayoutRev",
            "adminDashboardLayoutUpdatedAt",
            "expectedAdminDashboardLayoutRev",
            "notificationSettings",
            "notificationSettingsRev",
            "notificationSettingsUpdatedAt",
            "expectedNotificationSettingsRev",
            "privacy",
        ).forEach { dp.remove(it) }
    }

    suspend fun updateProfile(
        firstName: String? = null,
        lastName: String? = null,
        phone: String? = null,
        bio: String? = null,
        language: String? = null,
        avatarUrl: String? = null,
        countryCode: String? = null,
        diverProfile: Map<String, Any?>? = null,
        email: String? = null,
    ): UserDto {
        val api = graph.authApi()
        val user = api.patchMe(
            UpdateProfileRequest(
                email = email?.trim()?.lowercase()?.takeIf { it.isNotEmpty() },
                firstName = firstName?.trim()?.takeIf { it.isNotEmpty() },
                // Empty string clears the last name server-side.
                lastName = lastName?.trim(),
                phone = phone?.trim()?.takeIf { it.isNotEmpty() },
                bio = bio?.trim()?.takeIf { it.isNotEmpty() },
                language = language?.trim()?.lowercase()?.ifBlank { null },
                avatarUrl = avatarUrl?.trim()?.takeIf { it.isNotEmpty() },
                countryCode = countryCode?.trim()?.uppercase()?.takeIf { it.isNotEmpty() },
                diverProfile = diverProfile,
            ),
        )
        graph.tokenStore.updateUserJson(graph.gson.toJson(user))
        return user
    }

    suspend fun uploadAvatar(context: Context, uri: Uri): String {
        val input = context.contentResolver.openInputStream(uri) ?: error("Cannot read image")
        val temp = File.createTempFile("avatar_", ".jpg", context.cacheDir)
        temp.outputStream().use { out -> input.use { it.copyTo(out) } }
        val body = temp.asRequestBody("image/*".toMediaType())
        val part = MultipartBody.Part.createFormData("file", temp.name, body)
        val visibility = "private".toRequestBody("text/plain".toMediaType())
        val res = graph.feedApi().uploadMedia(part, visibility)
        temp.delete()
        // Canonical path (unsigned) for profile storage; API re-signs on read.
        return res.path ?: res.url ?: error("Upload failed")
    }

    /** Best-effort: the account already exists, so an avatar failure must not block sign-up. */
    suspend fun applyRegistrationAvatar(context: Context, presetUrl: String?, photo: Uri?): UserDto? {
        if (presetUrl.isNullOrBlank() && photo == null) return null
        return runCatching {
            val url = if (photo != null) uploadAvatar(context, photo) else presetUrl!!
            updateProfile(avatarUrl = url)
        }.onFailure { Log.w("AuthRepository", "Registration avatar save failed", it) }.getOrNull()
    }

    suspend fun changePassword(currentPassword: String, newPassword: String): UserDto {
        val api = graph.authApi()
        val res = api.changePassword(
            ChangePasswordBody(currentPassword = currentPassword, newPassword = newPassword),
        )
        graph.tokenStore.updateUserJson(graph.gson.toJson(res.user))
        return res.user
    }

    suspend fun logout() {
        // Capture tokens, then wipe local FIRST (epoch bump) so an in-flight
        // OkHttp refresh cannot resurrect tokens after UI logout. Server revoke
        // is best-effort afterward (body carries refresh + access; no Bearer required).
        val refresh = runCatching { graph.tokenStore.getRefreshToken() }.getOrNull()
        val access = runCatching { graph.tokenStore.getAccessToken() }.getOrNull()
        // Capture before clearSession wipes LAST_REGISTERED_FCM_TOKEN.
        val pushToken = runCatching { graph.tokenStore.getLastRegisteredFcmToken() }.getOrNull()
        // Clear offline creates + achievement prefs before session wipe so they
        // cannot flush / merge unlocks under the next user.
        val priorUserId = cachedUser()?.id
        runCatching { graph.offlineDiveLogQueue.clearAll() }
        // Before session wipe — stop pending ProcessingGallerySync from uploading
        // prior-user exports under the next login.
        runCatching { graph.diveEditorRecentStore.clearAll() }
        runCatching {
            com.divehub.app.services.AchievementRefresh.clearSessionLocal(
                graph.application,
                priorUserId,
            )
        }
        graph.tokenStore.clearSession()
        graph.resetApiClient()
        if (!refresh.isNullOrBlank() || !access.isNullOrBlank()) {
            runCatching {
                graph.authApi().logout(
                    com.divehub.app.data.remote.dto.LogoutRequest(
                        // Always send both — server denylists access jti; tip-stored
                        // access_jti covers refresh-only legacy clients.
                        refreshToken = refresh,
                        accessToken = access,
                        // Single-device: revoke this refresh + denylist this access jti
                        // (other devices keep their sessions).
                        allSessions = false,
                        // Only this device's FCM binding — leave other devices alone.
                        pushToken = pushToken?.takeIf { it.isNotBlank() },
                    ),
                )
            }
        }
    }

    suspend fun sendAccountDeleteCode() {
        graph.usersApi().sendAccountDeleteCode()
    }

    suspend fun deleteMyAccount(currentPassword: String?, emailCode: String? = null) {
        val api = graph.usersApi()
        val body = DeleteMyAccountRequest(
            confirmation = "DELETE",
            currentPassword = currentPassword?.trim()?.takeIf { it.isNotEmpty() },
            emailCode = emailCode?.trim()?.takeIf { it.isNotEmpty() },
        )
        api.deleteMyAccount(body = body).close()
    }

    /** Reads error body once; maps link-required 409 or rethrows with preserved message. */
    private fun rethrowOAuthOrHttp(
        e: HttpException,
        provider: String,
        idToken: String,
    ): Nothing {
        val raw = runCatching { e.response()?.errorBody()?.string().orEmpty() }.getOrDefault("")
        val reason = extractApiReason(raw)?.lowercase(Locale.ROOT).orEmpty()
        val msg = extractApiMessage(raw).orEmpty()
        val lower = msg.lowercase(Locale.ROOT)
        if (
            e.code() == 409 &&
            (
                reason.contains("oauth_link_required") ||
                    lower.contains("oauth_link_required") ||
                    lower.contains("confirm with your password") ||
                    lower.contains("email code to link")
                )
        ) {
            throw OAuthLinkRequiredException(
                provider = provider,
                idToken = idToken,
                message = msg.ifBlank { "OAuth link required" },
            )
        }
        if (msg.isNotBlank()) {
            throw Exception(msg, e)
        }
        throw e
    }

    private fun extractApiReason(raw: String): String? {
        if (raw.isBlank()) return null
        return try {
            val el = JsonParser.parseString(raw).asJsonObject
            when {
                el.has("reason") && el.get("reason").isJsonPrimitive ->
                    el.get("reason").asString
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Wipe fresh empty signup if safe; always follow with [logout]. */
    suspend fun abortIncompleteSignup(): Boolean {
        return runCatching {
            graph.usersApi().abortIncompleteSignup().deleted == true
        }.getOrDefault(false)
    }

    suspend fun cachedUser(): UserDto? {
        val json = graph.tokenStore.getUserJson() ?: return null
        return try {
            graph.gson.fromJson(json, UserDto::class.java)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun persistCachedUser(user: UserDto) {
        graph.tokenStore.updateUserJson(graph.gson.toJson(user))
    }

    private fun extractApiMessage(raw: String): String? {
        if (raw.isBlank()) return null
        return try {
            val el = JsonParser.parseString(raw).asJsonObject
            when {
                el.has("message") && el.get("message").isJsonPrimitive ->
                    el.get("message").asString
                el.has("message") && el.get("message").isJsonArray -> {
                    val arr = el.getAsJsonArray("message")
                    (0 until arr.size()).joinToString("; ") { arr[it].asString }
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun stripHttpFromMessage(message: String): String {
        return message
            .replace(Regex("\\s*\\(HTTP\\s*\\d+\\)\\s*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^HTTP\\s*\\d+\\s*[–—:\\-]\\s*", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun isOfflineLike(t: Throwable): Boolean {
        when (t) {
            is UnknownHostException -> return true
            is SocketTimeoutException -> return true
            is ConnectException -> return true
        }
        if (t is IOException) {
            val m = t.message?.lowercase(Locale.ROOT).orEmpty()
            if (m.contains("unable to resolve host")) return true
            if (m.contains("network is unreachable")) return true
            if (m.contains("failed to connect")) return true
            if (m.contains("no route to host")) return true
            if (m.contains("connection reset")) return true
            if (m.contains("broken pipe")) return true
        }
        val c = t.cause
        return c != null && isOfflineLike(c)
    }

    fun parseErrorMessage(t: Throwable): String {
        // Use in-memory locale — never runBlocking DataStore on call sites (often Main → ANR).
        val lang = AppLocale.languageTag.trim().ifBlank { "ru" }
        val app = graph.application
        fun str(@androidx.annotation.StringRes id: Int): String =
            stringForLanguageTag(app, lang, id)
        if (isOfflineLike(t)) {
            return str(R.string.api_error_no_internet)
        }
        if (t is HttpException) {
            val code = t.code()
            val raw = t.response()?.errorBody()?.string().orEmpty()
            val apiRaw = extractApiMessage(raw)?.trim().orEmpty()
            val cleaned = stripHttpFromMessage(apiRaw)
            val lower = cleaned.lowercase(Locale.ROOT)
            val reason = extractApiReason(raw)?.lowercase(Locale.ROOT).orEmpty()
            when {
                code == 401 && lower.contains("invalid google") ->
                    return str(R.string.auth_google_token_invalid)
                reason.contains("oauth_unlink_bad_password") ||
                    (code == 401 && lower.contains("invalid password") && reason.contains("oauth_unlink")) ->
                    return str(R.string.auth_oauth_unlink_bad_password)
                reason.contains("oauth_unlink_needs_password") ||
                    (code == 400 && lower.contains("set a password before unlinking")) ->
                    return str(R.string.auth_oauth_unlink_needs_password)
                code == 401 ||
                    lower.contains("invalid email") ||
                    lower.contains("invalid password") ||
                    lower.contains("invalid credentials") ->
                    return str(R.string.api_error_invalid_login)
                code == 403 -> return str(R.string.api_error_forbidden)
                code == 404 -> return str(R.string.api_error_not_found)
                code == 409 &&
                    (
                        lower.contains("oauth_link_required") ||
                            lower.contains("confirm with your password") ||
                            lower.contains("email code to link")
                        ) ->
                    return str(R.string.auth_oauth_link_required)
                code == 409 &&
                    (
                        lower.contains("emergency_stale") ||
                            lower.contains("emergency contact is stale")
                        ) ->
                    return str(R.string.profile_edit_emergency_stale)
                code == 409 && lower.contains("username already taken") ->
                    return str(R.string.api_error_username_taken)
                code == 409 -> return str(R.string.api_error_conflict)
                code == 400 &&
                    (
                        lower.contains("already exists") ||
                            lower.contains("user with this email")
                        ) ->
                    return str(R.string.api_error_email_registered)
                code == 400 && lower.contains("invalid username") ->
                    return str(R.string.api_error_invalid_username)
                code == 400 && lower.contains("username cannot be removed") ->
                    return str(R.string.api_error_username_cannot_remove)
                code == 400 &&
                    (
                        lower.contains("must be an email") ||
                            lower.contains("email must be") ||
                            (lower.contains("email") && lower.contains("valid"))
                        ) ->
                    return str(R.string.auth_err_valid_email)
                code == 400 &&
                    (
                        lower.contains("personal data") && lower.contains("consent") ||
                            lower.contains("personaldataconsent")
                        ) ->
                    return str(R.string.auth_consent_required)
                code == 400 &&
                    (
                        lower.contains("password") &&
                            (lower.contains("min") || lower.contains("longer") || lower.contains("short"))
                        ) ->
                    return str(R.string.auth_err_password_short)
                code == 400 && lower.contains("bottomtimemin") ->
                    return str(R.string.logbook_err_bottom_time_min)
                code == 400 && lower.contains("maxdepthmin") ->
                    return str(R.string.logbook_err_max_depth_min)
                code == 400 &&
                    lower.contains("starttime") &&
                    (lower.contains("iso") || lower.contains("date string")) ->
                    return str(R.string.logbook_err_start_time_invalid)
                (code == 400 || code == 410) &&
                    lower.contains("verification code") &&
                    lower.contains("expired") ->
                    return str(R.string.api_error_verification_code_expired)
                code == 400 && lower.contains("invalid verification code") ->
                    return str(R.string.api_error_invalid_verification_code)
                code == 410 ->
                    return str(R.string.api_error_verification_code_expired)
                code == 400 && isClassValidatorNoise(cleaned) ->
                    return str(R.string.api_error_generic)
                code == 429 -> return str(R.string.api_error_too_many_requests)
                code in 500..599 -> return str(R.string.api_error_server)
            }
            val hasHttpCode = Regex("HTTP\\s*\\d+", RegexOption.IGNORE_CASE).containsMatchIn(cleaned)
            if (cleaned.isNotEmpty() && !hasHttpCode && !isClassValidatorNoise(cleaned)) {
                return cleaned
            }
            return str(R.string.api_error_generic)
        }
        val msg = t.message?.trim().orEmpty()
        if (UserFacingError.isNetworkLikeMessage(msg)) {
            return str(R.string.api_error_no_internet)
        }
        val msgHasHttpCode = Regex("HTTP\\s*\\d+", RegexOption.IGNORE_CASE).containsMatchIn(msg)
        if (msg.isNotEmpty() && !msgHasHttpCode && !UserFacingError.isTechnicalNoise(msg) && !isClassValidatorNoise(msg)) {
            return msg
        }
        return str(R.string.api_error_generic)
    }

    /** Nest class-validator English defaults — never show raw to users. */
    private fun isClassValidatorNoise(raw: String): Boolean {
        val m = raw.lowercase(Locale.ROOT)
        if (m.isBlank()) return true
        return m.contains("must be a") ||
            m.contains("must be an") ||
            m.contains("must be longer") ||
            m.contains("must be shorter") ||
            m.contains("should not be empty") ||
            m.contains("should not exist") ||
            m.contains("must be a boolean") ||
            m.contains("must be a string") ||
            m.contains("must be a number") ||
            Regex("""\b[a-zA-Z]+ must be\b""").containsMatchIn(raw)
    }
}
