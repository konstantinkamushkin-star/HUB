package com.divehub.app.data

import com.divehub.app.AppGraph
import com.divehub.app.data.remote.dto.MeasurementPrefs
import com.divehub.app.data.remote.dto.NotificationPrefs
import com.divehub.app.data.remote.dto.NotificationSettingsPatch
import com.divehub.app.data.remote.dto.PrivacyPrefs
import com.divehub.app.data.remote.dto.PrivacySettingsPatch
import com.divehub.app.data.remote.dto.UserDto
import retrofit2.HttpException

class ProfilePreferencesRepository(private val graph: AppGraph) {

    private val gson get() = graph.gson

    suspend fun loadNotificationPrefs(): NotificationPrefs {
        val raw = graph.tokenStore.getNotificationPrefsJson() ?: return NotificationPrefs()
        return try {
            gson.fromJson(raw, NotificationPrefs::class.java) ?: NotificationPrefs()
        } catch (_: Exception) {
            NotificationPrefs()
        }
    }

    suspend fun saveNotificationPrefs(p: NotificationPrefs) {
        val previous = loadNotificationPrefs()
        graph.tokenStore.setNotificationPrefsJson(gson.toJson(p))
        try {
            val res = graph.usersApi().patchNotificationSettings(
                NotificationSettingsPatch(
                    pushNotifications = p.pushNotifications,
                    bookingReminders = p.bookingReminders,
                    friendActivity = p.friendActivity,
                    newMessages = p.newMessages,
                    expectedNotificationSettingsRev = p.notificationSettingsRev,
                ),
            )
            val nextRev = res.notificationSettingsRev ?: (p.notificationSettingsRev + 1)
            graph.tokenStore.setNotificationPrefsJson(
                gson.toJson(p.copy(notificationSettingsRev = nextRev)),
            )
        } catch (e: Exception) {
            if (e is HttpException && e.code() == 409) {
                rebaseNotificationPrefsFromServer()
            } else {
                graph.tokenStore.setNotificationPrefsJson(gson.toJson(previous))
            }
            throw e
        }
    }

    suspend fun loadPrivacyPrefs(): PrivacyPrefs {
        val raw = graph.tokenStore.getPrivacyPrefsJson() ?: return PrivacyPrefs()
        return try {
            gson.fromJson(raw, PrivacyPrefs::class.java) ?: PrivacyPrefs()
        } catch (_: Exception) {
            PrivacyPrefs()
        }
    }

    /**
     * Merge privacy flags from /auth/me (parity with iOS `applyPrivacyFromServerUser`).
     * Local-only write — does not PATCH the server.
     */
    suspend fun applyPrivacyFromServerUser(user: UserDto): PrivacyPrefs {
        val current = loadPrivacyPrefs()
        var next = current
        user.shareLocation?.let { if (next.shareLocation != it) next = next.copy(shareLocation = it) }
        user.showInFriendSearch?.let {
            if (next.showInFriendSearch != it) next = next.copy(showInFriendSearch = it)
        }
        user.publicProfile?.let { if (next.publicProfile != it) next = next.copy(publicProfile = it) }
        user.shareLogbook?.let { if (next.shareLogbook != it) next = next.copy(shareLogbook = it) }
        user.privacySettingsRev?.let {
            if (next.privacySettingsRev != it) next = next.copy(privacySettingsRev = it)
        }
        applyNotificationPrefsFromDiverProfile(user.diverProfile)
        if (next != current) {
            graph.tokenStore.setPrivacyPrefsJson(gson.toJson(next))
        }
        if (next.shareLocation) {
            // Best-effort after login merge — do not fail applying server privacy flags.
            runCatching { graph.locationSharingSync.syncIfEnabled() }
        }
        return next
    }

    /**
     * Persist `diverProfile.privacy` show* flags via the dedicated privacy endpoint
     * (PATCH /auth/me strips nested `privacy`).
     */
    suspend fun saveProfilePrivacyFlags(
        profilePrivacy: Map<String, Boolean>,
        expectedRev: Int,
    ) {
        if (profilePrivacy.isEmpty()) return
        val res = graph.usersApi().patchPrivacySettings(
            PrivacySettingsPatch(
                profilePrivacy = profilePrivacy,
                expectedPrivacySettingsRev = expectedRev,
            ),
        )
        val nextRev = res.privacySettingsRev ?: (expectedRev + 1)
        val current = loadPrivacyPrefs()
        if (current.privacySettingsRev != nextRev) {
            graph.tokenStore.setPrivacyPrefsJson(
                gson.toJson(current.copy(privacySettingsRev = nextRev)),
            )
        }
    }

    suspend fun savePrivacyPrefs(p: PrivacyPrefs) {
        val previous = loadPrivacyPrefs()
        val enablingShare = p.shareLocation && !previous.shareLocation
        graph.tokenStore.setPrivacyPrefsJson(gson.toJson(p))
        try {
            val res = graph.usersApi().patchPrivacySettings(
                PrivacySettingsPatch(
                    shareLocation = p.shareLocation,
                    publicProfile = p.publicProfile,
                    showInFriendSearch = p.showInFriendSearch,
                    shareLogbook = p.shareLogbook,
                    expectedPrivacySettingsRev = p.privacySettingsRev,
                ),
            )
            val nextRev = res.privacySettingsRev ?: (p.privacySettingsRev + 1)
            graph.tokenStore.setPrivacyPrefsJson(
                gson.toJson(p.copy(privacySettingsRev = nextRev)),
            )
        } catch (e: Exception) {
            if (e is HttpException && e.code() == 409) {
                rebasePrivacyPrefsFromServer()
            } else {
                graph.tokenStore.setPrivacyPrefsJson(gson.toJson(previous))
            }
            throw e
        }
        if (!p.shareLocation) return
        try {
            graph.locationSharingSync.syncIfEnabled(force = true)
        } catch (e: Exception) {
            // Keep shareLocation ON (already patched) — never roll local prefs back
            // while the server still has sharing enabled (fake "off" / silent diverge).
            // Surface honesty: location points may not reach friends yet.
            if (enablingShare) {
                throw IllegalStateException(
                    graph.application.getString(
                        com.divehub.app.R.string.settings_location_upload_failed,
                    ),
                    e,
                )
            }
            // Already sharing: keep prefs; background GPS will retry.
        }
    }

    suspend fun loadMeasurementPrefs(): MeasurementPrefs {
        val raw = graph.tokenStore.getMeasurementPrefsJson() ?: return MeasurementPrefs()
        return try {
            gson.fromJson(raw, MeasurementPrefs::class.java) ?: MeasurementPrefs()
        } catch (_: Exception) {
            MeasurementPrefs()
        }
    }

    suspend fun saveMeasurementPrefs(p: MeasurementPrefs) {
        graph.tokenStore.setMeasurementPrefsJson(gson.toJson(p))
    }

    private suspend fun rebasePrivacyPrefsFromServer() {
        runCatching {
            val me = graph.authApi().me()
            applyPrivacyFromServerUser(me)
        }
    }

    private suspend fun rebaseNotificationPrefsFromServer() {
        runCatching {
            val me = graph.authApi().me()
            applyNotificationPrefsFromDiverProfile(me.diverProfile)
        }
    }

    private suspend fun applyNotificationPrefsFromDiverProfile(
        diverProfile: Map<String, Any?>?,
    ) {
        if (diverProfile == null) return
        val rev = when (val v = diverProfile["notificationSettingsRev"]) {
            is Number -> v.toInt()
            is String -> v.toIntOrNull()
            else -> null
        } ?: return
        val raw = diverProfile["notificationSettings"]
        val map = raw as? Map<*, *> ?: return
        fun flag(key: String, default: Boolean): Boolean =
            when (val v = map[key]) {
                is Boolean -> v
                else -> default
            }
        val next = NotificationPrefs(
            pushNotifications = flag("pushNotifications", true),
            bookingReminders = flag("bookingReminders", true),
            friendActivity = flag("friendActivity", true),
            newMessages = flag("newMessages", true),
            notificationSettingsRev = rev,
        )
        graph.tokenStore.setNotificationPrefsJson(gson.toJson(next))
    }
}
