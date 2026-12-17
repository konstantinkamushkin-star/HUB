package com.divehub.app.data.remote.dto

import com.google.gson.annotations.SerializedName

data class AchievementUnlockDto(
    @SerializedName("id") val id: String,
    @SerializedName("unlockedAt") val unlockedAt: String,
)

data class AchievementsSyncResponse(
    @SerializedName("items") val items: List<AchievementUnlockDto> = emptyList(),
)

data class SyncAchievementsRequest(
    @SerializedName("items") val items: List<AchievementUnlockDto>,
)
