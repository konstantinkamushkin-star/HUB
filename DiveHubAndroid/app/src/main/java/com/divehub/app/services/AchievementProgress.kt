package com.divehub.app.services

import com.divehub.app.data.remote.dto.DiveLogDto
import com.divehub.app.data.remote.dto.UserDto
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min

/**
 * Parity with iOS [AchievementEngine.progressInfo]: progress bar + caption for locked achievements.
 */
object AchievementProgress {
    fun progressFor(rule: AchievementRule, context: AchievementContext): Pair<Double?, String?> {
        fun cap(key: String, vararg args: Any) =
            AchievementProgressPhrases.format(context.languageTag, key, *args)
        if (!context.diveLogsReliable && rule.kind.requiresDiveLogs()) {
            return Pair(
                null,
                cap("logs_unavailable"),
            )
        }
        val logs = context.logs.sortedBy { logSortKey(it.date) }
        val u = context.user
        val clamp: (Double) -> Double = { v -> min(1.0, max(0.0, v)) }
        val den: (Int) -> Double = { n -> n.toDouble().coerceAtLeast(1.0) }

        when (rule.kind) {
            AchievementRuleKind.MIN_TOTAL_DIVES -> {
                val n = rule.valueInt ?: 1
                val c = logs.size
                return Pair(clamp(c.toDouble() / den(n)), cap("dives", c, n))
            }
            AchievementRuleKind.MIN_MAX_DEPTH -> {
                val d = rule.valueDouble ?: 0.0
                val best = logs.maxOfOrNull { it.maxDepth } ?: 0.0
                if (logs.isEmpty()) {
                    return Pair(0.0, cap("depth_empty", d.toInt()))
                }
                return Pair(clamp(best / d), cap("depth_max", best.toInt(), d.toInt()))
            }
            AchievementRuleKind.MIN_SINGLE_BOTTOM_MIN -> {
                val m = rule.valueInt ?: 1
                val best = logs.maxOfOrNull { it.duration } ?: 0
                return Pair(clamp(best / den(m)), cap("bottom_one", best, m))
            }
            AchievementRuleKind.MIN_TOTAL_BOTTOM_MIN -> {
                val target = rule.valueInt ?: 1
                val sum = logs.sumOf { it.duration }
                return Pair(clamp(sum / den(target)), cap("bottom_total", sum, target))
            }
            AchievementRuleKind.MIN_UNIQUE_DIVE_SITES -> {
                val n = rule.valueInt ?: 1
                val ids = logs.mapNotNull { it.diveSiteId?.trim() }.filter { it.isNotEmpty() }.toSet()
                val c = ids.size
                if (c == 0 && logs.isEmpty()) {
                    return Pair(0.0, cap("sites_empty", n))
                }
                if (c == 0) {
                    return Pair(0.0, cap("sites_unset", n))
                }
                return Pair(clamp(c / den(n)), cap("sites_count", c, n))
            }
            AchievementRuleKind.MIN_UNIQUE_DIVE_CENTERS -> {
                val n = rule.valueInt ?: 1
                val ids = logs.mapNotNull { it.diveCenterId?.trim() }.filter { it.isNotEmpty() }.toSet()
                val c = ids.size
                if (c == 0 && logs.isNotEmpty()) {
                    return Pair(0.0, cap("centers_unset", n))
                }
                return Pair(clamp(c / den(n)), cap("centers_count", c, n))
            }
            AchievementRuleKind.MIN_DIVES_WITH_PHOTO -> {
                val n = rule.valueInt ?: 1
                val c = logs.count { !it.photoUrls.isNullOrEmpty() }
                return Pair(clamp(c / den(n)), cap("photos", c, n))
            }
            AchievementRuleKind.MIN_PUBLISHED_DIVES -> {
                val n = rule.valueInt ?: 1
                val c = logs.count { it.isPublished == true }
                return Pair(clamp(c / den(n)), cap("published", c, n))
            }
            AchievementRuleKind.MIN_DIVES_WITH_VIDEO -> {
                val n = rule.valueInt ?: 1
                val c = logs.count { !it.videoUrls.isNullOrEmpty() }
                return Pair(clamp(c / den(n)), cap("video", c, n))
            }
            AchievementRuleKind.MIN_DISTINCT_FISH -> {
                val n = rule.valueInt ?: 1
                val set = linkedSetOf<String>()
                logs.forEach { log ->
                    (log.fishSpecies ?: emptyList()).forEach { s ->
                        val x = s.trim().lowercase()
                        if (x.isNotEmpty()) set.add(x)
                    }
                }
                val c = set.size
                return Pair(clamp(c / den(n)), cap("species", c, n))
            }
            AchievementRuleKind.MIN_FISH_IN_SINGLE_DIVE -> {
                val n = rule.valueInt ?: 1
                val best = logs.maxOfOrNull { it.fishSpecies?.size ?: 0 } ?: 0
                return Pair(clamp(best / den(n)), cap("species_one", best, n))
            }
            AchievementRuleKind.ANY_VISIBILITY_AT_LEAST -> {
                val v = rule.valueDouble ?: 0.0
                val withV = logs.mapNotNull { it.visibility }
                if (withV.isEmpty()) {
                    return Pair(null, cap("vis_missing"))
                }
                val best = withV.maxOrNull() ?: 0.0
                if (best >= v) {
                    return Pair(1.0, cap("vis_ok", best.toInt()))
                }
                return Pair(clamp(best / v), cap("depth_max", best.toInt(), v.toInt()))
            }
            AchievementRuleKind.ANY_WATER_TEMP_AT_MOST -> {
                val tcel = rule.valueDouble ?: 0.0
                val temps = logs.mapNotNull { it.waterTemperature }
                if (temps.isEmpty()) {
                    return Pair(null, cap("temp_missing"))
                }
                val coldest = temps.minOrNull() ?: return Pair(null, cap("temp_missing"))
                if (coldest <= tcel) {
                    return Pair(1.0, cap("temp_cold_ok", coldest.toInt()))
                }
                return Pair(null, cap("temp_cold_need", coldest.toInt(), tcel.toInt()))
            }
            AchievementRuleKind.ANY_WATER_TEMP_AT_LEAST -> {
                val tcel = rule.valueDouble ?: 0.0
                val temps = logs.mapNotNull { it.waterTemperature }
                if (temps.isEmpty()) {
                    return Pair(null, cap("temp_missing"))
                }
                val w = temps.maxOrNull() ?: 0.0
                if (w >= tcel) {
                    return Pair(1.0, cap("temp_warm_ok", w.toInt()))
                }
                return Pair(clamp(w / tcel), cap("temp_warm_need", w.toInt(), tcel.toInt()))
            }
            AchievementRuleKind.PROFILE_USERNAME_SET -> {
                val ok = usernameSet(u)
                return Pair(if (ok) 1.0 else 0.0, if (ok) cap("username_ok") else cap("username_need"))
            }
            AchievementRuleKind.PROFILE_ONBOARDING_COMPLETE -> {
                val done = (u?.diverProfile?.get("onboardingCompleted") as? Boolean) == true
                return Pair(if (done) 1.0 else 0.0, if (done) cap("onboarding_ok") else cap("onboarding_need"))
            }
            AchievementRuleKind.PROFILE_BIO_MIN_CHARS -> {
                val c = rule.valueInt ?: 1
                val len = u?.bio?.trim().orEmpty().length
                return Pair(clamp(len / den(c)), cap("bio", min(len, c), c))
            }
            AchievementRuleKind.MAX_DIVES_IN_SINGLE_MONTH -> {
                val need = rule.valueInt ?: 1
                val groups = linkedMapOf<String, MutableList<DiveLogDto>>()
                logs.forEach { log ->
                    val k = yearMonthKey(log.date) ?: return@forEach
                    groups.getOrPut(k) { mutableListOf() }.add(log)
                }
                val m = groups.values.maxOfOrNull { it.size } ?: 0
                return Pair(clamp(m.toDouble() / den(need)), cap("month", m, need))
            }
            AchievementRuleKind.DEEP_DIVE_COUNT -> {
                val minD = rule.valueDouble ?: 0.0
                val count = rule.valueInt ?: 1
                val deep = logs.filter { it.maxDepth >= minD }
                return Pair(
                    clamp(deep.size / den(count)),
                    cap("deep_count", deep.size, count, minD.toInt()),
                )
            }
            AchievementRuleKind.AVERAGE_MAX_DEPTH_WITH_MIN_DIVES -> {
                val minAvg = rule.valueDouble ?: 0.0
                val minLogCount = rule.valueInt ?: 1
                val n = logs.size
                if (n == 0) {
                    return Pair(0.0, cap("avg_none", minLogCount))
                }
                if (n < minLogCount) {
                    return Pair(
                        clamp(n / den(minLogCount)),
                        cap("avg_need_logs", n, minLogCount, minAvg.toInt()),
                    )
                }
                val sum = logs.sumOf { it.maxDepth }
                val avg = sum / n
                val avgLabel = "%.1f".format(avg)
                if (avg >= minAvg) {
                    return Pair(1.0, cap("avg_ok", avgLabel, minAvg.toInt()))
                }
                return Pair(clamp(avg / minAvg), cap("avg_need", avgLabel, minAvg.toInt()))
            }
            AchievementRuleKind.NIGHT_DIVE_HEURISTIC_COUNT -> {
                val need = rule.valueInt ?: 1
                val n = logs.count { isNightDiveHeuristic(it) }
                return Pair(
                    clamp(n.toDouble() / den(need)),
                    cap("night", n, need),
                )
            }
            AchievementRuleKind.NOTES_CONTAINS_WRECK -> {
                val hit = logs.any { containsWreckHeuristic(it) }
                if (hit) {
                    return Pair(1.0, cap("wreck_ok"))
                }
                return Pair(0.0, cap("wreck_need"))
            }
            AchievementRuleKind.MIN_DIVES_WITH_CURRENT -> {
                val n = rule.valueInt ?: 1
                val c = logs.count { !it.current.isNullOrBlank() }
                return Pair(clamp(c / den(n)), cap("current", c, n))
            }
            AchievementRuleKind.MIN_DIVES_WITH_BUDDY -> {
                val n = rule.valueInt ?: 1
                val c = logs.count { !it.buddy.isNullOrBlank() }
                return Pair(clamp(c / den(n)), cap("buddy", c, n))
            }
            AchievementRuleKind.MIN_SAME_DIVE_SITE_VISITS -> {
                val need = rule.valueInt ?: 1
                val by = hashMapOf<String, Int>()
                var m = 0
                for (log in logs) {
                    val id = log.diveSiteId?.trim().orEmpty()
                    if (id.isEmpty()) continue
                    val c = (by[id] ?: 0) + 1
                    by[id] = c
                    if (c > m) m = c
                }
                if (m == 0 && logs.isNotEmpty()) {
                    return Pair(0.0, cap("same_site_none"))
                }
                return Pair(clamp(m / den(need)), cap("same_site", m, need))
            }
            AchievementRuleKind.SHORT_DIVE_MAX_MIN -> {
                val maxMin = rule.valueInt ?: 0
                val ok = logs.any { it.duration in 1..maxMin }
                return Pair(
                    if (ok) 1.0 else 0.0,
                    if (ok) cap("short_ok", maxMin) else cap("short_need", maxMin),
                )
            }
            AchievementRuleKind.WINTER_HEMISPHERE_DIVE -> {
                val ok = logs.any { log ->
                    val mo = monthOfLog(log.date) ?: return@any false
                    mo == 12 || mo == 1 || mo == 2
                }
                return Pair(
                    if (ok) 1.0 else 0.0,
                    if (ok) cap("winter_ok") else cap("winter_need"),
                )
            }
            AchievementRuleKind.MIN_PHOTOS_IN_SINGLE_DIVE -> {
                val n = rule.valueInt ?: 1
                val best = logs.maxOfOrNull { it.photoUrls?.size ?: 0 } ?: 0
                return Pair(
                    clamp(best / den(n)),
                    cap("photos_one", best, n),
                )
            }
            AchievementRuleKind.NOTES_MAX_LEN_IN_ONE_DIVE -> {
                val n = rule.valueInt ?: 1
                val best = logs.maxOfOrNull { (it.notes?.length) ?: 0 } ?: 0
                return Pair(
                    clamp(best / den(n)),
                    cap("notes_len", min(best, n), n),
                )
            }
            AchievementRuleKind.YEAR_WITH_MIN_DIVE_COUNT -> {
                val need = rule.valueInt ?: 1
                val by = hashMapOf<Int, MutableList<DiveLogDto>>()
                logs.forEach { log ->
                    val y = yearOfLog(log.date) ?: return@forEach
                    by.getOrPut(y) { mutableListOf() }.add(log)
                }
                val m = by.values.maxOfOrNull { it.size } ?: 0
                return Pair(
                    clamp(m.toDouble() / need.toDouble().coerceAtLeast(1.0)),
                    cap("year", m, need),
                )
            }
            AchievementRuleKind.MIN_FRIENDS -> {
                if (!context.friendsCountReliable) {
                    return Pair(
                        null,
                        cap("friends_unavailable"),
                    )
                }
                val n = rule.valueInt ?: 1
                val c = context.friendsCount
                return Pair(
                    clamp(c / den(n)),
                    cap("friends", c, n),
                )
            }
            AchievementRuleKind.HAS_ANY_DIVE_WITH_NOTES -> {
                val hit = logs.any { !it.notes.isNullOrBlank() }
                return Pair(
                    if (hit) 1.0 else 0.0,
                    if (hit) cap("notes_ok") else cap("notes_need"),
                )
            }
            AchievementRuleKind.ALL_DIVES_SHALLOW_MAX_DEPTH -> {
                val maxD = rule.valueDouble ?: 12.0
                val deep = logs.filter { it.maxDepth > maxD }
                if (deep.isNotEmpty()) {
                    return Pair(0.0, cap("shallow_over", maxD.toInt()))
                }
                if (logs.isEmpty()) {
                    return Pair(0.0, cap("shallow_empty", maxD.toInt()))
                }
                if (logs.size < 10) {
                    return Pair(
                        clamp(logs.size / 10.0),
                        cap("shallow_count", logs.size, maxD.toInt()),
                    )
                }
                return Pair(1.0, cap("shallow_ok", maxD.toInt()))
            }
            AchievementRuleKind.MIN_UNIQUE_COUNTRIES -> {
                val n = rule.valueInt ?: 1
                val ids = logs.mapNotNull { it.country?.trim()?.lowercase() }.filter { it.isNotEmpty() }.toSet()
                val c = ids.size
                if (c == 0 && logs.isNotEmpty()) {
                    return Pair(0.0, cap("country_missing", n))
                }
                return Pair(clamp(c / den(n)), cap("countries", c, n))
            }
        }
    }

    private fun usernameSet(u: UserDto?): Boolean {
        if (u == null) return false
        if (!u.username.isNullOrBlank()) return true
        val m = u.diverProfile?.get("username") as? String
        return !m.isNullOrBlank()
    }

    private fun logSortKey(raw: String?): Long = when {
        raw.isNullOrBlank() -> Long.MAX_VALUE
        else -> runCatching { Instant.parse(raw).toEpochMilli() }
            .getOrElse {
                runCatching { LocalDate.parse(raw).toEpochDay() * 86400000 }.getOrNull() ?: Long.MAX_VALUE
            }
    }

    private fun yearMonthKey(raw: String?): String? = when {
        raw.isNullOrBlank() -> null
        else -> runCatching {
            val i = Instant.parse(raw)
            val z = i.atZone(ZoneId.systemDefault())
            "${z.year}-${z.monthValue}"
        }.getOrElse {
            runCatching { LocalDate.parse(raw) }.getOrNull()?.let { "${it.year}-${it.monthValue}" }
        }
    }

    private fun yearOfLog(raw: String?): Int? = when {
        raw.isNullOrBlank() -> null
        else -> runCatching { Instant.parse(raw).atZone(ZoneId.systemDefault()).year }
            .getOrElse { runCatching { LocalDate.parse(raw).year }.getOrNull() }
    }

    private fun monthOfLog(raw: String?): Int? = when {
        raw.isNullOrBlank() -> null
        else -> runCatching { Instant.parse(raw).atZone(ZoneId.systemDefault()).monthValue }
            .getOrElse { runCatching { LocalDate.parse(raw).monthValue }.getOrNull() }
    }

    private fun isNightDiveHeuristic(log: DiveLogDto): Boolean {
        val text = "${log.diveType.orEmpty()} ${log.notes.orEmpty()}".lowercase()
        if ("night" in text || "ноч" in text) return true
        val timeRaw = log.startTime ?: return false
        val hour = runCatching { LocalDateTime.parse(timeRaw).hour }.getOrElse {
            runCatching { Instant.parse(timeRaw).atZone(ZoneId.systemDefault()).hour }.getOrNull()
        } ?: return false
        return hour >= 21 || hour <= 5
    }

    private fun containsWreckHeuristic(log: DiveLogDto): Boolean {
        val blob = "${log.notes.orEmpty()} ${log.conditions.orEmpty()} ${log.diveType.orEmpty()} ${log.locationName.orEmpty()}".lowercase()
        return "wreck" in blob || "врейк" in blob || "пароход" in blob
    }
}
