package com.divehub.app.data.remote.dto

import java.time.Instant
import java.util.Locale

fun UserDto.hasActiveProSubscription(): Boolean {
    val r = role?.uppercase(Locale.ROOT).orEmpty()
    if (r != "DIVER_PRO") return false
    val tier = subscriptionTier?.lowercase(Locale.ROOT)
        ?: subscriptionStatus?.lowercase(Locale.ROOT)
        ?: return false
    if (tier != "active") return false
    val raw = subscriptionExpiresAt?.trim().orEmpty()
    if (raw.isEmpty()) return true
    val expires = runCatching { Instant.parse(raw) }.getOrNull() ?: return true
    return expires.isAfter(Instant.now())
}

fun UserDto.canCreateCatalogTrip(): Boolean {
    val r = role?.uppercase(Locale.ROOT).orEmpty()
    if (r in setOf("DIVE_CENTER_ADMIN", "INSTRUCTOR", "SUPER_ADMIN")) return true
    return hasActiveProSubscription()
}

/** Heuristic 0…1 for Explore complete-profile banner (iOS parity). */
fun UserDto.profileCompletionFraction(): Double {
    val dp = diverProfile ?: return 0.0
    fun bool(key: String): Boolean = when (val v = dp[key]) {
        is Boolean -> v
        is Number -> v.toInt() != 0
        else -> false
    }
    fun str(key: String): String = dp[key]?.toString()?.trim().orEmpty()
    val parts = listOf(
        bool("onboardingCompleted"),
        displayName().isNotBlank() || !firstName.isNullOrBlank() || !lastName.isNullOrBlank(),
        !countryCode.isNullOrBlank(),
        str("certificationLevel").isNotBlank() || bool("noCertYet"),
        str("totalDivesRange").isNotBlank(),
        str("certifyingAgency").isNotBlank() || (dp["certifyingAgencies"] as? List<*>)?.isNotEmpty() == true,
        dp["privacy"] != null,
        !avatarUrl.isNullOrBlank(),
        str("city").isNotBlank(),
        (dp["diveInterests"] as? List<*>)?.isNotEmpty() == true,
    )
    return parts.count { it }.toDouble() / parts.size.coerceAtLeast(1)
}

fun UserDto.diverProfileString(key: String): String =
    diverProfile?.get(key)?.toString()?.trim().orEmpty()

fun UserDto.diverProfileStringList(key: String): List<String> {
    val raw = diverProfile?.get(key) ?: return emptyList()
    val items = when (raw) {
        is List<*> -> raw
        else -> return emptyList()
    }
    return items.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
}
