package com.divehub.app.data.local

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.divehub.app.BuildConfig
import com.divehub.app.util.mediaOriginBaseUrl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "divehub_session")

class TokenStore(private val context: Context) {

    private val store get() = context.dataStore

    private object Keys {
        // Legacy plaintext keys in DataStore — migrated once into EncryptedSharedPreferences.
        val ACCESS = stringPreferencesKey("access_token")
        val REFRESH = stringPreferencesKey("refresh_token")
        val USER_JSON = stringPreferencesKey("user_json")
        val API_BASE_OVERRIDE = stringPreferencesKey("api_base_url_override")
        val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")
        val DIVE_EDITOR_ENABLED = booleanPreferencesKey("dive_editor_enabled")
        /** BCP-47 tag: "en", "ru", or unset = follow system */
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        /** "light", "dark", or unset = follow system (iOS Appearance). */
        val APP_THEME = stringPreferencesKey("app_theme")
        /** Last FCM token successfully sent to `POST users/me/push-token` for current session */
        val LAST_REGISTERED_FCM_TOKEN = stringPreferencesKey("last_registered_fcm_token")
        /** FCM token that still needs a successful POST (retry after failure / offline). */
        val PENDING_FCM_TOKEN = stringPreferencesKey("pending_fcm_token")
        /** Last user-facing / debug reason the FCM register POST failed. */
        val FCM_REGISTER_LAST_ERROR = stringPreferencesKey("fcm_register_last_error")
        /** INSTRUCTOR: use diver shell (map, logs, social) instead of partner portal */
        val PREFER_DIVER_SHELL = booleanPreferencesKey("prefer_diver_shell")
        val NOTIFICATION_PREFS_JSON = stringPreferencesKey("notification_prefs_json")
        val PRIVACY_PREFS_JSON = stringPreferencesKey("privacy_prefs_json")
        val MEASUREMENT_PREFS_JSON = stringPreferencesKey("measurement_prefs_json")
        val GEAR_PROFILES_JSON = stringPreferencesKey("gear_profiles_json")
        val ADMIN_GEAR_ITEMS_JSON = stringPreferencesKey("admin_gear_items_json")
        val ADMIN_BOOKINGS_JSON = stringPreferencesKey("admin_bookings_json")
        val ADMIN_AFFILIATED_SITES_JSON = stringPreferencesKey("admin_affiliated_sites_json")
        val INVENTORY_ITEMS_JSON = stringPreferencesKey("inventory_items_json")
        val INVENTORY_TICKETS_JSON = stringPreferencesKey("inventory_tickets_json")
        val PARTNER_COURSES_JSON = stringPreferencesKey("partner_courses_json")
        val SHOP_PRODUCTS_JSON = stringPreferencesKey("shop_products_json")
        val SHOP_ORDERS_JSON = stringPreferencesKey("shop_orders_json")
        val ADMIN_SHOP_DRAFTS_JSON = stringPreferencesKey("admin_shop_drafts_json")
        val ADD_DIVE_LOG_DRAFT_JSON = stringPreferencesKey("add_dive_log_draft_json")
        val ADMIN_CENTER_INSTRUCTORS_JSON = stringPreferencesKey("admin_center_instructors_json")
        val PENDING_POST_REG_PRO_WELCOME = booleanPreferencesKey("pending_post_reg_pro_welcome")
        val POST_REG_PRO_DISMISSED_PREFIX = "post_reg_pro_dismissed_"
        val INTERFACE_SCALE = stringPreferencesKey("interface_scale")
        val SERVER_LOCALIZATION_JSON = stringPreferencesKey("server_localization_json")
    }

    private object SecureKeys {
        const val PREFS_NAME = "divehub_secure_tokens"
        const val ACCESS = "access_token"
        const val REFRESH = "refresh_token"
    }

    private val tokenMutex = Mutex()
    private val _accessToken = MutableStateFlow<String?>(null)
    private val _refreshToken = MutableStateFlow<String?>(null)
    @Volatile private var tokensHydrated = false
    /**
     * Bumped on every sync session write/clear so fire-and-forget DataStore edits from
     * [applyRefreshedSession] / [clearSessionSync] ignore stale work after a newer login/logout.
     */
    private val sessionEpoch = AtomicLong(0L)
    /** Serializes encrypted token writes vs logout/clear (OkHttp + coroutine paths). */
    private val sessionLock = Any()
    /** Last resolved API root — for OkHttp authenticator (no DataStore / runBlocking). */
    @Volatile private var cachedRootBaseUrl: String? = null
    /** Background DataStore writes after sync token updates (never block OkHttp threads). */
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val encryptedPrefs: SharedPreferences by lazy { createEncryptedPrefs() }

    val accessToken: Flow<String?> = flow {
        ensureTokensHydrated()
        emitAll(_accessToken)
    }
    val refreshToken: Flow<String?> = flow {
        ensureTokensHydrated()
        emitAll(_refreshToken)
    }
    val userJson: Flow<String?> = store.data.map { it[Keys.USER_JSON] }

    private fun createEncryptedPrefs(): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return try {
            EncryptedSharedPreferences.create(
                context,
                SecureKeys.PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        } catch (_: Exception) {
            // Corrupt keyset / prefs — wipe and recreate so login still works.
            context.deleteSharedPreferences(SecureKeys.PREFS_NAME)
            EncryptedSharedPreferences.create(
                context,
                SecureKeys.PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }
    }

    private fun readEncryptedToken(key: String): String? =
        encryptedPrefs.getString(key, null)?.trim()?.takeIf { it.isNotEmpty() }

    private fun writeEncryptedTokens(
        access: String?,
        refresh: String?,
        /** Logout / clear must fsync so a kill mid-apply cannot revive tokens on disk. */
        syncCommit: Boolean = false,
    ) {
        val editor = encryptedPrefs.edit().apply {
            if (access.isNullOrBlank()) remove(SecureKeys.ACCESS) else putString(SecureKeys.ACCESS, access)
            if (refresh.isNullOrBlank()) remove(SecureKeys.REFRESH) else putString(SecureKeys.REFRESH, refresh)
        }
        if (syncCommit) {
            editor.commit()
        } else {
            editor.apply()
        }
        _accessToken.value = access?.trim()?.takeIf { it.isNotEmpty() }
        _refreshToken.value = refresh?.trim()?.takeIf { it.isNotEmpty() }
    }

    /** One-shot: load encrypted tokens, or migrate plaintext DataStore tokens then clear them. */
    private suspend fun ensureTokensHydrated() {
        if (tokensHydrated) return
        tokenMutex.withLock {
            if (tokensHydrated) return
            var access = readEncryptedToken(SecureKeys.ACCESS)
            var refresh = readEncryptedToken(SecureKeys.REFRESH)
            if (access.isNullOrBlank() && refresh.isNullOrBlank()) {
                val prefs = store.data.first()
                val legacyAccess = prefs[Keys.ACCESS]?.trim()?.takeIf { it.isNotEmpty() }
                val legacyRefresh = prefs[Keys.REFRESH]?.trim()?.takeIf { it.isNotEmpty() }
                if (!legacyAccess.isNullOrBlank() || !legacyRefresh.isNullOrBlank()) {
                    writeEncryptedTokens(legacyAccess, legacyRefresh)
                    store.edit { ds ->
                        ds.remove(Keys.ACCESS)
                        ds.remove(Keys.REFRESH)
                    }
                    access = legacyAccess
                    refresh = legacyRefresh
                }
            } else {
                // Encrypted copy wins; drop any leftover plaintext keys.
                store.edit { ds ->
                    if (ds.contains(Keys.ACCESS) || ds.contains(Keys.REFRESH)) {
                        ds.remove(Keys.ACCESS)
                        ds.remove(Keys.REFRESH)
                    }
                }
            }
            _accessToken.value = access
            _refreshToken.value = refresh
            tokensHydrated = true
        }
    }

    suspend fun getRootBaseUrl(): String {
        migrateStaleLocalApiOverride()
        val override = store.data.map { it[Keys.API_BASE_OVERRIDE] }.first()?.trim().orEmpty()
        if (override.isNotEmpty()) {
            val host = Uri.parse(mediaOriginBaseUrl(override)).host?.lowercase()
            if (host != null && isDevOnlyApiHost(host) && !isEmulator()) {
                clearApiBaseOverride()
                val def = defaultApiBaseUrl()
                cachedRootBaseUrl = def
                return def
            }
            val resolved = mediaOriginBaseUrl(override)
            cachedRootBaseUrl = resolved
            return resolved
        }
        val def = defaultApiBaseUrl()
        cachedRootBaseUrl = def
        return def
    }

    /**
     * Non-suspend API root for OkHttp [Authenticator]. Prefer [cachedRootBaseUrl] from a prior
     * [getRootBaseUrl]; otherwise BuildConfig default (never DataStore / runBlocking).
     */
    fun peekRootBaseUrl(): String =
        cachedRootBaseUrl?.takeIf { it.isNotBlank() } ?: defaultApiBaseUrl()

    /** Prod in debug and release (same as iOS). */
    private fun defaultApiBaseUrl(): String {
        val raw = if (BuildConfig.DEBUG) {
            BuildConfig.API_BASE_URL_DEBUG
        } else {
            BuildConfig.API_BASE_URL_RELEASE
        }
        return mediaOriginBaseUrl(raw)
    }

    suspend fun migrateStaleLocalApiOverrideForStartup() {
        migrateStaleLocalApiOverride()
    }

    /** Remove accidental local-only override left from a dev-default build. */
    private suspend fun migrateStaleLocalApiOverride() {
        val override = store.data.map { it[Keys.API_BASE_OVERRIDE] }.first()?.trim().orEmpty()
        if (override.isEmpty()) return
        val normalized = mediaOriginBaseUrl(override).trimEnd('/').lowercase(Locale.ROOT)
        val stale = setOf(
            "http://10.0.2.2:3000",
            "http://127.0.0.1:3000",
            "http://localhost:3000",
        )
        if (normalized in stale) {
            clearApiBaseOverride()
        }
    }

    suspend fun clearApiBaseOverride() {
        store.edit { prefs -> prefs.remove(Keys.API_BASE_OVERRIDE) }
        cachedRootBaseUrl = defaultApiBaseUrl()
    }

    private fun isDevOnlyApiHost(host: String): Boolean {
        val h = host.lowercase(Locale.ROOT)
        return h in setOf("127.0.0.1", "localhost", "10.0.2.2", "::1")
    }

    private fun isEmulator(): Boolean =
        Build.FINGERPRINT.startsWith("generic") ||
            Build.FINGERPRINT.startsWith("unknown") ||
            Build.MODEL.contains("google_sdk", ignoreCase = true) ||
            Build.MODEL.contains("Emulator", ignoreCase = true) ||
            Build.MODEL.contains("Android SDK built for x86", ignoreCase = true) ||
            Build.MANUFACTURER.contains("Genymotion", ignoreCase = true) ||
            (Build.BRAND.startsWith("generic") && Build.DEVICE.startsWith("generic")) ||
            Build.PRODUCT.contains("sdk_gphone", ignoreCase = true)

    suspend fun setApiBaseOverride(url: String?) {
        store.edit { prefs ->
            if (url.isNullOrBlank()) {
                prefs.remove(Keys.API_BASE_OVERRIDE)
                cachedRootBaseUrl = defaultApiBaseUrl()
            } else {
                val resolved = mediaOriginBaseUrl(url.trim())
                prefs[Keys.API_BASE_OVERRIDE] = resolved
                cachedRootBaseUrl = resolved
            }
        }
    }

    suspend fun saveSession(access: String, refresh: String, userJson: String) {
        ensureTokensHydrated()
        tokenMutex.withLock {
            synchronized(sessionLock) {
                writeEncryptedTokens(access, refresh)
                sessionEpoch.incrementAndGet()
                tokensHydrated = true
            }
            // Clear any leftover plaintext token keys from older builds.
            store.edit { prefs ->
                prefs.remove(Keys.ACCESS)
                prefs.remove(Keys.REFRESH)
                prefs[Keys.USER_JSON] = userJson
            }
        }
    }

    /** Non-suspend epoch for OkHttp authenticator (logout/clear races). */
    fun peekSessionEpoch(): Long = sessionEpoch.get()

    /**
     * OkHttp authenticator hot path: persist tokens synchronously (EncryptedSharedPreferences),
     * never [runBlocking] DataStore. User JSON is written on [persistScope] afterward.
     *
     * @param expectedEpoch epoch captured before the refresh HTTP call; if logout/clear
     *   advanced the epoch since then, refuse to write (prevents token resurrection).
     * @return false when the session was cleared/replaced mid-refresh.
     */
    fun applyRefreshedSession(
        access: String,
        refresh: String,
        userJson: String?,
        expectedEpoch: Long,
    ): Boolean {
        val epoch: Long
        synchronized(sessionLock) {
            if (sessionEpoch.get() != expectedEpoch) return false
            writeEncryptedTokens(access, refresh)
            tokensHydrated = true
            epoch = sessionEpoch.incrementAndGet()
        }
        val json = userJson?.trim()?.takeIf { it.isNotEmpty() }
        persistScope.launch {
            runCatching {
                if (sessionEpoch.get() != epoch) return@runCatching
                store.edit { prefs ->
                    if (sessionEpoch.get() != epoch) return@edit
                    prefs.remove(Keys.ACCESS)
                    prefs.remove(Keys.REFRESH)
                    if (json != null) prefs[Keys.USER_JSON] = json
                }
            }
        }
        return true
    }

    suspend fun updateTokens(access: String, refresh: String) {
        ensureTokensHydrated()
        tokenMutex.withLock {
            synchronized(sessionLock) {
                writeEncryptedTokens(access, refresh)
                sessionEpoch.incrementAndGet()
                tokensHydrated = true
            }
            store.edit { prefs ->
                prefs.remove(Keys.ACCESS)
                prefs.remove(Keys.REFRESH)
            }
        }
    }

    suspend fun clearSession() {
        ensureTokensHydrated()
        tokenMutex.withLock {
            // Bump epoch before wipe so in-flight refresh applyRefreshedSession bails.
            synchronized(sessionLock) {
                sessionEpoch.incrementAndGet()
                writeEncryptedTokens(null, null, syncCommit = true)
                tokensHydrated = true
            }
            store.edit { prefs ->
                prefs.remove(Keys.ACCESS)
                prefs.remove(Keys.REFRESH)
                prefs.remove(Keys.USER_JSON)
                prefs.remove(Keys.LAST_REGISTERED_FCM_TOKEN)
                prefs.remove(Keys.PENDING_FCM_TOKEN)
                prefs.remove(Keys.FCM_REGISTER_LAST_ERROR)
                clearUserScopedPreferenceKeys(prefs)
            }
        }
    }

    /**
     * OkHttp authenticator: wipe tokens immediately on definitive 401/403 refresh rejection.
     * DataStore user/session keys cleared asynchronously (no runBlocking on OkHttp threads).
     */
    fun clearSessionSync() {
        val epoch: Long
        synchronized(sessionLock) {
            epoch = sessionEpoch.incrementAndGet()
            writeEncryptedTokens(null, null, syncCommit = true)
            tokensHydrated = true
        }
        persistScope.launch {
            runCatching {
                if (sessionEpoch.get() != epoch) return@runCatching
                store.edit { prefs ->
                    if (sessionEpoch.get() != epoch) return@edit
                    prefs.remove(Keys.ACCESS)
                    prefs.remove(Keys.REFRESH)
                    prefs.remove(Keys.USER_JSON)
                    prefs.remove(Keys.LAST_REGISTERED_FCM_TOKEN)
                    prefs.remove(Keys.PENDING_FCM_TOKEN)
                    prefs.remove(Keys.FCM_REGISTER_LAST_ERROR)
                    clearUserScopedPreferenceKeys(prefs)
                }
            }
        }
    }

    /**
     * Drop account-bound local caches so the next login cannot migrate another user's
     * gear / admin / inventory / drafts onto the new session.
     */
    private fun clearUserScopedPreferenceKeys(prefs: MutablePreferences) {
        prefs.remove(Keys.GEAR_PROFILES_JSON)
        prefs.remove(Keys.ADMIN_GEAR_ITEMS_JSON)
        prefs.remove(Keys.ADMIN_BOOKINGS_JSON)
        prefs.remove(Keys.ADMIN_AFFILIATED_SITES_JSON)
        prefs.remove(Keys.INVENTORY_ITEMS_JSON)
        prefs.remove(Keys.INVENTORY_TICKETS_JSON)
        prefs.remove(Keys.PARTNER_COURSES_JSON)
        prefs.remove(Keys.SHOP_PRODUCTS_JSON)
        prefs.remove(Keys.SHOP_ORDERS_JSON)
        prefs.remove(Keys.ADMIN_SHOP_DRAFTS_JSON)
        prefs.remove(Keys.ADD_DIVE_LOG_DRAFT_JSON)
        prefs.remove(Keys.ADMIN_CENTER_INSTRUCTORS_JSON)
        prefs.remove(Keys.PENDING_POST_REG_PRO_WELCOME)
        prefs.remove(Keys.NOTIFICATION_PREFS_JSON)
        prefs.remove(Keys.PRIVACY_PREFS_JSON)
        prefs.remove(Keys.PREFER_DIVER_SHELL)
    }

    /** Clear account-bound caches without wiping tokens (account switch / login hygiene). */
    suspend fun clearUserScopedCaches() {
        store.edit { prefs -> clearUserScopedPreferenceKeys(prefs) }
    }

    suspend fun updateUserJson(json: String) {
        store.edit { prefs -> prefs[Keys.USER_JSON] = json }
    }

    suspend fun getAccessToken(): String? {
        ensureTokensHydrated()
        return _accessToken.value
    }

    suspend fun getRefreshToken(): String? {
        ensureTokensHydrated()
        return _refreshToken.value
    }

    /** Migrate/load tokens off the main thread at startup so OkHttp can [peekAccessToken] without runBlocking. */
    suspend fun hydrateTokensForStartup() {
        ensureTokensHydrated()
    }

    /**
     * Non-suspend read for OkHttp interceptors. Prefer in-memory / encrypted prefs so the
     * auth interceptor does not `runBlocking` DataStore on every API call (ANR / thread-starvation risk).
     * Does not mark tokens fully hydrated — [ensureTokensHydrated] still migrates legacy DataStore keys.
     */
    fun peekAccessToken(): String? {
        if (tokensHydrated) return _accessToken.value
        val access = readEncryptedToken(SecureKeys.ACCESS) ?: return null
        _accessToken.value = access
        if (_refreshToken.value == null) {
            _refreshToken.value = readEncryptedToken(SecureKeys.REFRESH)
        }
        return access
    }

    /** Same as [peekAccessToken] for the refresh token (Authenticator hot path). */
    fun peekRefreshToken(): String? {
        if (tokensHydrated) return _refreshToken.value
        val refresh = readEncryptedToken(SecureKeys.REFRESH) ?: return null
        _refreshToken.value = refresh
        if (_accessToken.value == null) {
            _accessToken.value = readEncryptedToken(SecureKeys.ACCESS)
        }
        return refresh
    }

    suspend fun getUserJson(): String? = userJson.first()

    suspend fun getApiBaseOverride(): String? =
        store.data.map { it[Keys.API_BASE_OVERRIDE] }.first()?.trim()?.takeIf { it.isNotEmpty() }

    suspend fun hasCompletedOnboarding(): Boolean =
        store.data.map { it[Keys.HAS_COMPLETED_ONBOARDING] ?: false }.first()

    suspend fun setHasCompletedOnboarding(value: Boolean) {
        store.edit { prefs -> prefs[Keys.HAS_COMPLETED_ONBOARDING] = value }
    }

    suspend fun isDiveEditorEnabled(): Boolean =
        store.data.map { it[Keys.DIVE_EDITOR_ENABLED] ?: true }.first()

    suspend fun setDiveEditorEnabled(value: Boolean) {
        store.edit { prefs -> prefs[Keys.DIVE_EDITOR_ENABLED] = value }
    }

    suspend fun getAppLanguageTag(): String =
        store.data.map { it[Keys.APP_LANGUAGE]?.trim().orEmpty() }.first()

    /** Emits BCP-47 tag or empty when user clears app language (follow system). */
    val appLanguageTagFlow: Flow<String> = store.data.map { prefs ->
        prefs[Keys.APP_LANGUAGE]?.trim().orEmpty()
    }

    suspend fun setAppLanguageTag(tag: String?) {
        store.edit { prefs ->
            if (tag.isNullOrBlank()) {
                prefs.remove(Keys.APP_LANGUAGE)
            } else {
                prefs[Keys.APP_LANGUAGE] = tag.trim().lowercase()
            }
        }
    }

    /** Emits "", "light", or "dark" (empty = match system). */
    val appThemeFlow: Flow<String> = store.data.map { prefs ->
        (prefs[Keys.APP_THEME]?.trim()?.lowercase(Locale.ROOT)).orEmpty()
    }

    /** `compact` | `standard` | `comfortable` | `large` — iOS interface scale presets. */
    val interfaceScaleFlow: Flow<String> = store.data.map { prefs ->
        prefs[Keys.INTERFACE_SCALE]?.trim()?.lowercase(Locale.ROOT) ?: "standard"
    }

    /** `true` = metric (m, °C); `false` = imperial (ft, °F). */
    val measurementMetricFlow: Flow<Boolean> = store.data.map { prefs ->
        parseMeasurementMetric(prefs[Keys.MEASUREMENT_PREFS_JSON])
    }

    suspend fun setAppTheme(mode: String?) {
        store.edit { prefs ->
            when {
                mode.isNullOrBlank() -> prefs.remove(Keys.APP_THEME)
                mode.equals("system", ignoreCase = true) -> prefs.remove(Keys.APP_THEME)
                mode.equals("light", ignoreCase = true) -> prefs[Keys.APP_THEME] = "light"
                mode.equals("dark", ignoreCase = true) -> prefs[Keys.APP_THEME] = "dark"
                else -> prefs.remove(Keys.APP_THEME)
            }
        }
    }

    suspend fun getLastRegisteredFcmToken(): String? =
        store.data.map { it[Keys.LAST_REGISTERED_FCM_TOKEN] }.first()

    suspend fun setLastRegisteredFcmToken(token: String?) {
        store.edit { prefs ->
            if (token.isNullOrBlank()) {
                prefs.remove(Keys.LAST_REGISTERED_FCM_TOKEN)
            } else {
                prefs[Keys.LAST_REGISTERED_FCM_TOKEN] = token
                prefs.remove(Keys.PENDING_FCM_TOKEN)
                prefs.remove(Keys.FCM_REGISTER_LAST_ERROR)
            }
        }
    }

    suspend fun getPendingFcmToken(): String? =
        store.data.map { it[Keys.PENDING_FCM_TOKEN] }.first()

    suspend fun getFcmRegisterLastError(): String? =
        store.data.map { it[Keys.FCM_REGISTER_LAST_ERROR] }.first()

    /** Persist token + error so registration is retried (not silently abandoned). */
    suspend fun markFcmRegistrationPending(token: String, error: String?) {
        store.edit { prefs ->
            if (token.isBlank()) {
                prefs.remove(Keys.PENDING_FCM_TOKEN)
            } else {
                prefs[Keys.PENDING_FCM_TOKEN] = token
            }
            val msg = error?.trim()?.takeIf { it.isNotEmpty() }
            if (msg == null) prefs.remove(Keys.FCM_REGISTER_LAST_ERROR)
            else prefs[Keys.FCM_REGISTER_LAST_ERROR] = msg.take(500)
        }
    }

    suspend fun getPreferDiverShell(): Boolean =
        store.data.map { it[Keys.PREFER_DIVER_SHELL] ?: false }.first()

    suspend fun setPreferDiverShell(value: Boolean) {
        store.edit { prefs -> prefs[Keys.PREFER_DIVER_SHELL] = value }
    }

    suspend fun getNotificationPrefsJson(): String? =
        store.data.map { it[Keys.NOTIFICATION_PREFS_JSON] }.first()

    suspend fun setNotificationPrefsJson(json: String?) {
        store.edit { prefs ->
            if (json.isNullOrBlank()) prefs.remove(Keys.NOTIFICATION_PREFS_JSON)
            else prefs[Keys.NOTIFICATION_PREFS_JSON] = json
        }
    }

    suspend fun getPrivacyPrefsJson(): String? =
        store.data.map { it[Keys.PRIVACY_PREFS_JSON] }.first()

    suspend fun setPrivacyPrefsJson(json: String?) {
        store.edit { prefs ->
            if (json.isNullOrBlank()) prefs.remove(Keys.PRIVACY_PREFS_JSON)
            else prefs[Keys.PRIVACY_PREFS_JSON] = json
        }
    }

    suspend fun getMeasurementPrefsJson(): String? =
        store.data.map { it[Keys.MEASUREMENT_PREFS_JSON] }.first()

    suspend fun setMeasurementPrefsJson(json: String?) {
        store.edit { prefs ->
            if (json.isNullOrBlank()) prefs.remove(Keys.MEASUREMENT_PREFS_JSON)
            else prefs[Keys.MEASUREMENT_PREFS_JSON] = json
        }
    }

    suspend fun getGearProfilesJson(): String? =
        store.data.map { it[Keys.GEAR_PROFILES_JSON] }.first()

    suspend fun setGearProfilesJson(json: String?) {
        store.edit { prefs ->
            if (json.isNullOrBlank()) prefs.remove(Keys.GEAR_PROFILES_JSON)
            else prefs[Keys.GEAR_PROFILES_JSON] = json
        }
    }

    suspend fun getAdminGearItemsJson(): String? =
        store.data.map { it[Keys.ADMIN_GEAR_ITEMS_JSON] }.first()

    suspend fun setAdminGearItemsJson(json: String?) {
        store.edit { prefs ->
            if (json.isNullOrBlank()) prefs.remove(Keys.ADMIN_GEAR_ITEMS_JSON)
            else prefs[Keys.ADMIN_GEAR_ITEMS_JSON] = json
        }
    }

    suspend fun getAdminBookingsJson(): String? =
        store.data.map { it[Keys.ADMIN_BOOKINGS_JSON] }.first()

    suspend fun setAdminBookingsJson(json: String?) {
        store.edit { prefs ->
            if (json.isNullOrBlank()) prefs.remove(Keys.ADMIN_BOOKINGS_JSON)
            else prefs[Keys.ADMIN_BOOKINGS_JSON] = json
        }
    }

    suspend fun getAdminAffiliatedSitesJson(): String? =
        store.data.map { it[Keys.ADMIN_AFFILIATED_SITES_JSON] }.first()

    suspend fun setAdminAffiliatedSitesJson(json: String?) {
        store.edit { prefs ->
            if (json.isNullOrBlank()) prefs.remove(Keys.ADMIN_AFFILIATED_SITES_JSON)
            else prefs[Keys.ADMIN_AFFILIATED_SITES_JSON] = json
        }
    }

    suspend fun getInventoryItemsJson(): String? =
        store.data.map { it[Keys.INVENTORY_ITEMS_JSON] }.first()

    suspend fun setInventoryItemsJson(json: String?) {
        store.edit { prefs ->
            if (json.isNullOrBlank()) prefs.remove(Keys.INVENTORY_ITEMS_JSON)
            else prefs[Keys.INVENTORY_ITEMS_JSON] = json
        }
    }

    suspend fun getInventoryTicketsJson(): String? =
        store.data.map { it[Keys.INVENTORY_TICKETS_JSON] }.first()

    suspend fun setInventoryTicketsJson(json: String?) {
        store.edit { prefs ->
            if (json.isNullOrBlank()) prefs.remove(Keys.INVENTORY_TICKETS_JSON)
            else prefs[Keys.INVENTORY_TICKETS_JSON] = json
        }
    }

    suspend fun getPartnerCoursesJson(): String? =
        store.data.map { it[Keys.PARTNER_COURSES_JSON] }.first()

    suspend fun setPartnerCoursesJson(json: String?) {
        store.edit { prefs ->
            if (json.isNullOrBlank()) prefs.remove(Keys.PARTNER_COURSES_JSON)
            else prefs[Keys.PARTNER_COURSES_JSON] = json
        }
    }

    suspend fun getShopProductsJson(): String? =
        store.data.map { it[Keys.SHOP_PRODUCTS_JSON] }.first()

    suspend fun setShopProductsJson(json: String?) {
        store.edit { prefs ->
            if (json.isNullOrBlank()) prefs.remove(Keys.SHOP_PRODUCTS_JSON)
            else prefs[Keys.SHOP_PRODUCTS_JSON] = json
        }
    }

    suspend fun getShopOrdersJson(): String? =
        store.data.map { it[Keys.SHOP_ORDERS_JSON] }.first()

    suspend fun setShopOrdersJson(json: String?) {
        store.edit { prefs ->
            if (json.isNullOrBlank()) prefs.remove(Keys.SHOP_ORDERS_JSON)
            else prefs[Keys.SHOP_ORDERS_JSON] = json
        }
    }

    suspend fun getAdminShopDraftsJson(): String? =
        store.data.map { it[Keys.ADMIN_SHOP_DRAFTS_JSON] }.first()

    suspend fun setAdminShopDraftsJson(json: String?) {
        store.edit { prefs ->
            if (json.isNullOrBlank()) prefs.remove(Keys.ADMIN_SHOP_DRAFTS_JSON)
            else prefs[Keys.ADMIN_SHOP_DRAFTS_JSON] = json
        }
    }

    suspend fun getAddDiveLogDraftJson(): String? =
        store.data.map { it[Keys.ADD_DIVE_LOG_DRAFT_JSON] }.first()

    suspend fun setAddDiveLogDraftJson(json: String?) {
        store.edit { prefs ->
            if (json.isNullOrBlank()) prefs.remove(Keys.ADD_DIVE_LOG_DRAFT_JSON)
            else prefs[Keys.ADD_DIVE_LOG_DRAFT_JSON] = json
        }
    }

    suspend fun getAdminCenterInstructorsJson(): String? =
        store.data.map { it[Keys.ADMIN_CENTER_INSTRUCTORS_JSON] }.first()

    suspend fun setAdminCenterInstructorsJson(json: String?) {
        store.edit { prefs ->
            if (json.isNullOrBlank()) prefs.remove(Keys.ADMIN_CENTER_INSTRUCTORS_JSON)
            else prefs[Keys.ADMIN_CENTER_INSTRUCTORS_JSON] = json
        }
    }

    suspend fun getPendingPostRegistrationProWelcome(): Boolean =
        store.data.map { it[Keys.PENDING_POST_REG_PRO_WELCOME] ?: false }.first()

    suspend fun setPendingPostRegistrationProWelcome(value: Boolean) {
        store.edit { prefs ->
            if (value) prefs[Keys.PENDING_POST_REG_PRO_WELCOME] = true
            else prefs.remove(Keys.PENDING_POST_REG_PRO_WELCOME)
        }
    }

    suspend fun isPostRegistrationProWelcomeDismissedForUser(userId: String): Boolean {
        val key = stringPreferencesKey("${Keys.POST_REG_PRO_DISMISSED_PREFIX}$userId")
        return store.data.map { it[key] == "1" }.first()
    }

    suspend fun recordPostRegistrationProWelcomeDismissed(userId: String) {
        val key = stringPreferencesKey("${Keys.POST_REG_PRO_DISMISSED_PREFIX}$userId")
        store.edit { prefs -> prefs[key] = "1" }
    }

    suspend fun getInterfaceScalePreset(): String =
        store.data.map { it[Keys.INTERFACE_SCALE] ?: "standard" }.first()

    suspend fun setInterfaceScalePreset(preset: String) {
        store.edit { prefs -> prefs[Keys.INTERFACE_SCALE] = preset }
    }

    suspend fun getServerLocalizationJson(): String? =
        store.data.map { it[Keys.SERVER_LOCALIZATION_JSON] }.first()

    suspend fun setServerLocalizationJson(json: String?) {
        store.edit { prefs ->
            if (json.isNullOrBlank()) prefs.remove(Keys.SERVER_LOCALIZATION_JSON)
            else prefs[Keys.SERVER_LOCALIZATION_JSON] = json
        }
    }

    /** Default RU on first launch — iOS parity. */
    suspend fun ensureDefaultLanguageRuIfUnset() {
        val current = store.data.map { it[Keys.APP_LANGUAGE] }.first()
        if (current.isNullOrBlank()) {
            store.edit { prefs -> prefs[Keys.APP_LANGUAGE] = "ru" }
        }
    }

    private fun parseMeasurementMetric(json: String?): Boolean {
        if (json.isNullOrBlank()) return true
        return !Regex(""""metric"\s*:\s*false""").containsMatchIn(json)
    }
}
