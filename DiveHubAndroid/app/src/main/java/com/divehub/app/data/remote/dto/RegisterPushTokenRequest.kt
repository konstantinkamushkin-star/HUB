package com.divehub.app.data.remote.dto

data class RegisterPushTokenRequest(
    val token: String,
    val platform: String = "android",
    /** Required after 409 push_token_in_use (account switch / reclaim). */
    val confirmReplace: Boolean? = null,
)
