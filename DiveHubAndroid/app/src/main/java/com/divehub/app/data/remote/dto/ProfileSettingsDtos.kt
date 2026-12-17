package com.divehub.app.data.remote.dto

import com.google.gson.annotations.SerializedName

data class NotificationSettingsPatch(
    @SerializedName("pushNotifications") val pushNotifications: Boolean,
    @SerializedName("bookingReminders") val bookingReminders: Boolean,
    @SerializedName("friendActivity") val friendActivity: Boolean,
    @SerializedName("newMessages") val newMessages: Boolean,
    @SerializedName("expectedNotificationSettingsRev") val expectedNotificationSettingsRev: Int? = null,
)

data class NotificationSettingsPatchResponse(
    @SerializedName("ok") val ok: Boolean? = null,
    @SerializedName("notificationSettingsRev") val notificationSettingsRev: Int? = null,
)

data class PrivacySettingsPatch(
    @SerializedName("shareLocation") val shareLocation: Boolean? = null,
    @SerializedName("publicProfile") val publicProfile: Boolean? = null,
    @SerializedName("showInFriendSearch") val showInFriendSearch: Boolean? = null,
    @SerializedName("shareLogbook") val shareLogbook: Boolean? = null,
    /** Field-visibility flags → diverProfile.privacy (not via PATCH /auth/me). */
    @SerializedName("profilePrivacy") val profilePrivacy: Map<String, Boolean>? = null,
    @SerializedName("expectedPrivacySettingsRev") val expectedPrivacySettingsRev: Int? = null,
)

data class PrivacySettingsPatchResponse(
    @SerializedName("ok") val ok: Boolean? = null,
    @SerializedName("privacySettingsRev") val privacySettingsRev: Int? = null,
)

data class NotificationPrefs(
    val pushNotifications: Boolean = true,
    val bookingReminders: Boolean = true,
    val friendActivity: Boolean = true,
    val newMessages: Boolean = true,
    /** Server rev from `/auth/me` diverProfile / PATCH response. */
    val notificationSettingsRev: Int = 0,
)

data class PrivacyPrefs(
    val shareLocation: Boolean = false,
    val publicProfile: Boolean = false,
    val showInFriendSearch: Boolean = true,
    val shareLogbook: Boolean = false,
    /** Server rev from `/auth/me` / privacy PATCH response. */
    val privacySettingsRev: Int = 0,
)

/** Metric: meters + °C; imperial: feet + °F (matches iOS `MeasurementUnits`). */
data class MeasurementPrefs(
    val metric: Boolean = true,
)
