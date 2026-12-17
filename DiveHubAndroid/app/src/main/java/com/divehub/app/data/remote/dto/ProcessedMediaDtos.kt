package com.divehub.app.data.remote.dto

import com.google.gson.annotations.SerializedName

data class ProcessedMediaDto(
    @SerializedName("id") val id: String,
    @SerializedName("clientId") val clientId: String,
    @SerializedName("kind") val kind: String,
    @SerializedName("source") val source: String,
    @SerializedName("engine") val engine: String? = null,
    @SerializedName("mediaPath") val mediaPath: String,
    @SerializedName("thumbnailPath") val thumbnailPath: String? = null,
    @SerializedName("createdAt") val createdAt: String? = null,
)

data class RegisterProcessedMediaRequest(
    @SerializedName("clientId") val clientId: String,
    @SerializedName("kind") val kind: String,
    @SerializedName("source") val source: String,
    @SerializedName("engine") val engine: String? = null,
    @SerializedName("mediaPath") val mediaPath: String,
    @SerializedName("thumbnailPath") val thumbnailPath: String? = null,
)
