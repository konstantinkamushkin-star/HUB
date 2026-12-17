package com.divehub.app.data

import com.divehub.app.AppGraph
import com.divehub.app.data.remote.dto.DiveCenterInstructorDto
import com.divehub.app.data.remote.dto.DiveCenterItemDto
import com.divehub.app.data.remote.dto.DiveSiteContributionMineDto
import com.divehub.app.data.remote.dto.ExploreDiveSite
import com.divehub.app.data.remote.dto.toExploreDiveSite
import com.google.gson.JsonObject
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import retrofit2.HttpException

data class ExplorePageResult(
    val items: List<ExploreDiveSite>,
    val total: Int,
    val page: Int,
    val limit: Int,
) {
    val hasMore: Boolean get() = page * limit < total
}

/** Result of POST v1/dive-sites/contributions (contribution saved even if chat fails). */
data class DiveSiteContributionSubmitResult(
    val chatConversationId: String? = null,
    val chatWarning: String? = null,
)

class ExploreRepository(private val graph: AppGraph) {

    /** Session cache — ghost countries (e.g. Belarus with no listable sites) drop after verify. */
    @Volatile
    private var cachedDiveSiteCountries: List<String>? = null

    suspend fun getDiveSites(language: String, page: Int = 1, limit: Int = 80): List<ExploreDiveSite> {
        val api = graph.exploreApi()
        return api.diveSites(language = language, page = page, limit = limit)
            .map { it.toExploreDiveSite() }
    }

    suspend fun getDiveSitesExplore(
        language: String,
        page: Int = 1,
        limit: Int = 80,
        q: String? = null,
        sort: String? = null,
        country: String? = null,
        userLat: Double? = null,
        userLng: Double? = null,
        difficultyLevel: Int? = null,
        diveTypes: String? = null,
        minDepth: Double? = null,
        maxDepth: Double? = null,
        minRating: Double? = null,
    ): ExplorePageResult {
        val api = graph.exploreApi()
        val envelope = api.diveSitesExplore(
            language = language,
            page = page,
            limit = limit,
            q = q?.trim()?.takeIf { it.isNotEmpty() },
            sort = sort,
            country = country?.trim()?.takeIf { it.isNotEmpty() },
            userLat = userLat,
            userLng = userLng,
            difficultyLevel = difficultyLevel,
            diveTypes = diveTypes?.trim()?.takeIf { it.isNotEmpty() },
            minDepth = minDepth,
            maxDepth = maxDepth,
            minRating = minRating,
        )
        return ExplorePageResult(
            items = envelope.data.map { it.toExploreDiveSite() },
            total = envelope.total,
            page = envelope.page,
            limit = envelope.limit.takeIf { it > 0 } ?: limit,
        )
    }

    /** iOS `NetworkService.searchDiveSitesInBounds` → `GET v1/dive-sites/map`. */
    suspend fun searchDiveSitesInBounds(
        north: Double,
        south: Double,
        east: Double,
        west: Double,
        limit: Int = 500,
        difficulty: Int? = null,
        siteTypes: String? = null,
        minRating: Double? = null,
        country: String? = null,
        minDepth: Double? = null,
        maxDepth: Double? = null,
    ): List<ExploreDiveSite> {
        val envelope = graph.exploreApi().diveSitesMap(
            north = north,
            south = south,
            east = east,
            west = west,
            limit = limit.coerceAtMost(500),
            difficulty = difficulty,
            siteTypes = siteTypes?.trim()?.takeIf { it.isNotEmpty() },
            minRating = minRating,
            country = country?.trim()?.takeIf { it.isNotEmpty() },
            minDepth = minDepth,
            maxDepth = maxDepth,
        )
        return envelope.data.map { it.toExploreDiveSite() }
    }

    suspend fun getDiveCentersExplore(
        page: Int = 1,
        limit: Int = 80,
        q: String? = null,
        sort: String? = null,
        country: String? = null,
        city: String? = null,
        userLat: Double? = null,
        userLng: Double? = null,
        minRating: Double? = null,
        certificationAgency: String? = null,
    ): ExplorePageResult {
        return try {
            val envelope = graph.exploreApi().diveCentersExplore(
                page = page,
                limit = limit,
                q = q?.trim()?.takeIf { it.isNotEmpty() },
                sort = sort,
                country = country?.trim()?.takeIf { it.isNotEmpty() },
                city = city?.trim()?.takeIf { it.isNotEmpty() },
                userLat = userLat,
                userLng = userLng,
                minRating = minRating,
                certificationAgency = certificationAgency?.trim()?.takeIf { it.isNotEmpty() },
            )
            ExplorePageResult(
                items = envelope.data.map { it.toExploreDiveSite() },
                total = envelope.total,
                page = envelope.page,
                limit = envelope.limit.takeIf { it > 0 } ?: limit,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // iOS parity: only fall back when /explore is unavailable (UUID-route 400/404/500).
            // Other failures must surface — never return an unfiltered catalog as success.
            if (!isCatalogExploreUnavailable(e)) throw e
            val fallback = graph.exploreApi().diveCenters(
                limit = 100,
                country = country?.trim()?.takeIf { it.isNotEmpty() },
            )
            var items = fallback.data.map { it.toExploreDiveSite() }
            city?.trim()?.takeIf { it.isNotEmpty() }?.let { c ->
                items = items.filter { it.region.contains(c, ignoreCase = true) }
            }
            minRating?.takeIf { it > 0 }?.let { min ->
                items = items.filter { it.rating >= min }
            }
            certificationAgency?.trim()?.takeIf { it.isNotEmpty() }?.let { agency ->
                items = items.filter {
                    it.certificationAgency?.contains(agency, ignoreCase = true) == true
                }
            }
            q?.trim()?.takeIf { it.isNotEmpty() }?.let { query ->
                items = items.filter { site ->
                    site.name.contains(query, ignoreCase = true) ||
                        site.description.contains(query, ignoreCase = true) ||
                        site.region.contains(query, ignoreCase = true) ||
                        site.country.contains(query, ignoreCase = true)
                }
            }
            items = sortExploreFallback(items, sort, userLat, userLng)
            paginateExploreFallback(items, page, limit)
        }
    }

    /** iOS `NetworkService.searchDiveCentersInBounds` → `GET v1/dive-centers/map`. */
    suspend fun searchDiveCentersInBounds(
        north: Double,
        south: Double,
        east: Double,
        west: Double,
        limit: Int = 500,
        minRating: Double? = null,
        country: String? = null,
    ): List<ExploreDiveSite> {
        val envelope = graph.exploreApi().diveCentersMap(
            north = north,
            south = south,
            east = east,
            west = west,
            limit = limit.coerceAtMost(500),
            minRating = minRating,
            country = country?.trim()?.takeIf { it.isNotEmpty() },
        )
        return envelope.data
            .filter {
                kotlin.math.abs(it.latitude) > 0.0001 || kotlin.math.abs(it.longitude) > 0.0001
            }
            .map { it.toExploreDiveSite() }
    }

    suspend fun getShopsExplore(
        page: Int = 1,
        limit: Int = 80,
        q: String? = null,
        sort: String? = null,
        country: String? = null,
        city: String? = null,
        type: String? = null,
        serviceAvailable: Boolean? = null,
        userLat: Double? = null,
        userLng: Double? = null,
        minRating: Double? = null,
    ): ExplorePageResult {
        return try {
            val envelope = graph.exploreApi().shopsExplore(
                page = page,
                limit = limit,
                q = q?.trim()?.takeIf { it.isNotEmpty() },
                sort = sort,
                country = country?.trim()?.takeIf { it.isNotEmpty() },
                city = city?.trim()?.takeIf { it.isNotEmpty() },
                region = city?.trim()?.takeIf { it.isNotEmpty() },
                type = type?.trim()?.takeIf { it.isNotEmpty() },
                serviceAvailable = serviceAvailable,
                userLat = userLat,
                userLng = userLng,
                minRating = minRating,
            )
            ExplorePageResult(
                items = envelope.data.map { it.toExploreDiveSite() },
                total = envelope.total,
                page = envelope.page,
                limit = envelope.limit.takeIf { it > 0 } ?: limit,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isCatalogExploreUnavailable(e)) throw e
            val fallback = graph.exploreApi().shops(
                limit = 100,
                country = country?.trim()?.takeIf { it.isNotEmpty() },
                city = city?.trim()?.takeIf { it.isNotEmpty() },
            )
            var items = fallback.data.map { it.toExploreDiveSite() }
            type?.trim()?.takeIf { it.isNotEmpty() }?.let { t ->
                items = items.filter { it.diveType.equals(t, ignoreCase = true) }
            }
            serviceAvailable?.let { want ->
                items = items.filter { (it.difficulty == "service") == want }
            }
            minRating?.takeIf { it > 0 }?.let { min ->
                items = items.filter { it.rating >= min }
            }
            q?.trim()?.takeIf { it.isNotEmpty() }?.let { query ->
                items = items.filter { site ->
                    site.name.contains(query, ignoreCase = true) ||
                        site.description.contains(query, ignoreCase = true) ||
                        site.region.contains(query, ignoreCase = true) ||
                        site.country.contains(query, ignoreCase = true)
                }
            }
            items = sortExploreFallback(items, sort, userLat, userLng)
            paginateExploreFallback(items, page, limit)
        }
    }

    /** iOS `NetworkService.searchShopsInBounds` → `GET v1/shops/map`. */
    suspend fun searchShopsInBounds(
        north: Double,
        south: Double,
        east: Double,
        west: Double,
        limit: Int = 500,
        type: String? = null,
        country: String? = null,
        city: String? = null,
    ): List<ExploreDiveSite> {
        val envelope = graph.exploreApi().shopsMap(
            north = north,
            south = south,
            east = east,
            west = west,
            limit = limit.coerceAtMost(500),
            type = type?.trim()?.takeIf { it.isNotEmpty() },
            country = country?.trim()?.takeIf { it.isNotEmpty() },
            city = city?.trim()?.takeIf { it.isNotEmpty() },
            region = city?.trim()?.takeIf { it.isNotEmpty() },
        )
        return envelope.data
            .filter { dto ->
                val lat = dto.latitude ?: 0.0
                val lng = dto.longitude ?: 0.0
                kotlin.math.abs(lat) > 0.0001 || kotlin.math.abs(lng) > 0.0001
            }
            .map { it.toExploreDiveSite() }
    }

    suspend fun findNearestDiveSiteToCoordinates(lat: Double, lng: Double): ExploreDiveSite? {
        val api = graph.exploreApi()
        return api.diveSitesSearch(lat = lat, lng = lng, limit = 1)
            .firstOrNull()
            ?.toExploreDiveSite()
    }

    /** Full site payload (photos) for detail screen. */
    suspend fun getDiveSiteById(id: String, language: String = "en"): ExploreDiveSite {
        val api = graph.exploreApi()
        val json = runCatching { api.getDiveSite(id = id, language = language) }
            .recoverCatching { api.getDiveSiteLegacy(id = id, language = language) }
            .getOrThrow()
        val dto = parseDiveSiteDto(json) ?: error("Dive site not found")
        return dto.toExploreDiveSite()
    }

    private fun parseDiveSiteDto(json: JsonObject): com.divehub.app.data.remote.dto.DiveSiteDto? {
        val dataEl = json.get("data")
        val siteJson = if (dataEl != null && dataEl.isJsonObject) {
            dataEl.asJsonObject
        } else if (json.has("id") && json.has("name")) {
            json
        } else {
            null
        } ?: return null
        return runCatching {
            graph.gson.fromJson(siteJson, com.divehub.app.data.remote.dto.DiveSiteDto::class.java)
        }.getOrNull()?.takeIf { it.id.isNotBlank() }
    }

    suspend fun getDiveCenters(limit: Int = 80): List<ExploreDiveSite> {
        val api = graph.exploreApi()
        return api.diveCenters(limit = limit).data.map { it.toExploreDiveSite() }
    }

    suspend fun getDiveCenterById(id: String): DiveCenterItemDto? {
        val env = graph.exploreApi().getDiveCenter(id)
        return env.data?.takeIf { env.success }
    }

    suspend fun listDiveCenterInstructors(centerId: String): List<DiveCenterInstructorDto> =
        graph.exploreApi().listDiveCenterInstructors(centerId)

    suspend fun getShops(
        limit: Int = 80,
        country: String? = null,
        city: String? = null,
    ): List<ExploreDiveSite> {
        val api = graph.exploreApi()
        return api.shops(
            limit = limit,
            country = country?.trim()?.takeIf { it.isNotEmpty() },
            city = city?.trim()?.takeIf { it.isNotEmpty() },
        ).data.map { it.toExploreDiveSite() }
    }

    suspend fun getShopCountries(): List<String> {
        val res = graph.exploreApi().shopCountries()
        if (!res.success) {
            throw IllegalStateException("Shop countries unavailable")
        }
        return res.data.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
    }

    suspend fun getShopRegions(country: String): List<String> {
        val trimmed = country.trim()
        if (trimmed.isEmpty()) return emptyList()
        val result = runCatching { graph.exploreApi().shopRegions(trimmed) }
        val res = result.getOrNull()
        if (res?.success != true) {
            throw result.exceptionOrNull()
                ?: IllegalStateException("Shop regions unavailable")
        }
        return res.data.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
    }

    suspend fun getDiveSiteTypes(): List<String> {
        val result = runCatching { graph.exploreApi().siteTypes() }
        val res = result.getOrNull()
        if (res?.success != true) {
            throw result.exceptionOrNull()
                ?: IllegalStateException("Dive site types unavailable")
        }
        return res.data.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().sorted()
    }

    suspend fun getDiveSiteCountries(): List<String> {
        cachedDiveSiteCountries?.let { return it }
        val result = runCatching { graph.exploreApi().countries() }
        val res = result.getOrNull()
        if (res?.success != true) {
            throw result.exceptionOrNull()
                ?: IllegalStateException("Dive site countries unavailable")
        }
        val raw = res.data.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (raw.isEmpty()) return emptyList()
        val filtered = retainCountriesWithListableDiveSites(raw)
        cachedDiveSiteCountries = filtered
        return filtered
    }

    /**
     * Backend `/countries` can include countries with no coordinates (visible in filter, empty in Explore).
     * Keep only countries where explore returns at least one site.
     */
    private suspend fun retainCountriesWithListableDiveSites(countries: List<String>): List<String> =
        coroutineScope {
            val gate = Semaphore(3)
            countries.map { country ->
                async {
                    gate.withPermit {
                        val hasSites = exploreHasSitesForCountry(country)
                        country.takeIf { hasSites }
                    }
                }
            }.awaitAll().filterNotNull().sorted()
        }

    /**
     * Probe whether explore returns ≥1 site for [country].
     * Hard failures must not look like "country has zero sites" (that silently
     * stripped countries from the filter list). Rate-limit: retry; else rethrow.
     */
    private suspend fun exploreHasSitesForCountry(country: String): Boolean {
        var lastError: Throwable? = null
        repeat(4) { attempt ->
            val result = runCatching {
                graph.exploreApi()
                    .diveSitesExplore(country = country, limit = 1, page = 1)
                    .total > 0
            }
            result.onSuccess { return it }
            val err = result.exceptionOrNull()
            lastError = err
            val msg = err?.message.orEmpty()
            if ("429" in msg || "Too Many Requests" in msg) {
                kotlinx.coroutines.delay(400L * (attempt + 1))
            } else {
                throw err ?: IllegalStateException("Dive sites explore failed for $country")
            }
        }
        throw lastError
            ?: IllegalStateException("Dive sites explore rate-limited for $country")
    }

    suspend fun getDiveCenterCountries(): List<String> {
        val result = runCatching { graph.exploreApi().diveCenterCountries() }
        val res = result.getOrNull()
        if (res?.success != true) {
            throw result.exceptionOrNull()
                ?: IllegalStateException("Dive center countries unavailable")
        }
        return res.data.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
    }

    suspend fun getCountries(): List<String> {
        val api = graph.exploreApi()
        val sitesResult = runCatching { api.countries() }
        val centersResult = runCatching { api.diveCenterCountries() }
        val fromSites = sitesResult.getOrNull()?.takeIf { it.success }?.data.orEmpty()
        val fromCenters = centersResult.getOrNull()?.takeIf { it.success }?.data.orEmpty()
        val sitesOk = sitesResult.getOrNull()?.success == true
        val centersOk = centersResult.getOrNull()?.success == true
        if (!sitesOk && !centersOk) {
            throw sitesResult.exceptionOrNull()
                ?: centersResult.exceptionOrNull()
                ?: IllegalStateException("Countries catalog unavailable")
        }
        return (fromSites + fromCenters)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
    }

    suspend fun getRegions(country: String): List<String> {
        val trimmed = country.trim()
        if (trimmed.isEmpty()) return emptyList()
        val apiResult = runCatching { graph.exploreApi().regions(trimmed) }
        val apiRes = apiResult.getOrNull()
        if (apiRes?.success == true) {
            val fromApi = apiRes.data.map { it.trim() }.filter { it.isNotEmpty() }
            if (fromApi.isNotEmpty()) return fromApi.sorted()
        }
        // Catalog empty or soft-fail → derive from dive sites; hard failure must surface.
        val exploreResult = runCatching {
            graph.exploreApi()
                .diveSitesExplore(country = trimmed, limit = 400)
                .data
                .mapNotNull { it.region?.trim()?.takeIf { r -> r.isNotEmpty() } }
                .distinct()
                .sorted()
        }
        exploreResult.getOrNull()?.let { return it }
        throw exploreResult.exceptionOrNull()
            ?: apiResult.exceptionOrNull()
            ?: IllegalStateException("Regions unavailable")
    }

    suspend fun listMyDiveSiteContributions(limit: Int = 30): List<DiveSiteContributionMineDto> {
        val res = graph.exploreApi().listMyDiveSiteContributions(limit)
        if (!res.success) {
            throw IllegalStateException("Dive site contributions unavailable")
        }
        return res.data
    }

    suspend fun submitDiveSiteCorrection(
        diveSiteId: String,
        message: String,
        photoUrls: List<String> = emptyList(),
    ): DiveSiteContributionSubmitResult {
        val proposed = JsonObject()
        if (photoUrls.isNotEmpty()) {
            val arr = com.google.gson.JsonArray()
            photoUrls.forEach { arr.add(it) }
            proposed.add("photo_urls", arr)
        }
        val body = JsonObject().apply {
            addProperty("type", "correction")
            addProperty("diveSiteId", diveSiteId)
            val m = message.trim()
            if (m.isNotEmpty()) addProperty("message", m)
            add("proposedData", proposed)
        }
        val res = graph.exploreApi().submitDiveSiteContribution(body)
        if (res.get("success")?.asBoolean != true) {
            throw IllegalStateException("Contribution rejected")
        }
        return parseContributionSubmitResult(res)
    }

    suspend fun submitNewDiveSite(
        name: String,
        latitude: Double,
        longitude: Double,
        description: String?,
        message: String?,
        photoUrls: List<String> = emptyList(),
    ): DiveSiteContributionSubmitResult {
        val proposed = JsonObject().apply {
            addProperty("name", name)
            addProperty("latitude", latitude)
            addProperty("longitude", longitude)
            if (!description.isNullOrBlank()) addProperty("description", description.trim())
            if (photoUrls.isNotEmpty()) {
                val arr = com.google.gson.JsonArray()
                photoUrls.forEach { arr.add(it) }
                add("photo_urls", arr)
            }
        }
        val body = JsonObject().apply {
            addProperty("type", "new_site")
            add("proposedData", proposed)
            val m = message?.trim()
            if (!m.isNullOrEmpty()) addProperty("message", m)
        }
        val res = graph.exploreApi().submitDiveSiteContribution(body)
        if (res.get("success")?.asBoolean != true) {
            throw IllegalStateException("Contribution rejected")
        }
        return parseContributionSubmitResult(res)
    }

    private fun parseContributionSubmitResult(res: JsonObject): DiveSiteContributionSubmitResult {
        val data = res.getAsJsonObject("data") ?: return DiveSiteContributionSubmitResult()
        val chatId = data.get("chatConversationId")
            ?.takeUnless { it.isJsonNull }
            ?.asString
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val warning = data.get("chatWarning")
            ?.takeUnless { it.isJsonNull }
            ?.asString
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        return DiveSiteContributionSubmitResult(
            chatConversationId = chatId,
            chatWarning = warning,
        )
    }

    /** iOS `NetworkService.isCatalogExploreUnavailable` — prod may route `/explore` as invalid UUID. */
    private fun isCatalogExploreUnavailable(error: Throwable): Boolean {
        val http = error as? HttpException ?: return false
        return http.code() == 400 || http.code() == 404 || http.code() == 500
    }

    private fun sortExploreFallback(
        items: List<ExploreDiveSite>,
        sort: String?,
        userLat: Double?,
        userLng: Double?,
    ): List<ExploreDiveSite> {
        return when (sort?.trim()?.lowercase()) {
            "distance" -> {
                if (userLat == null || userLng == null) {
                    items.sortedByDescending { it.rating }
                } else {
                    items.sortedBy { haversineKm(userLat, userLng, it.latitude, it.longitude) }
                }
            }
            "name" -> items.sortedBy { it.name.lowercase() }
            "reviewcount", "review_count" -> items.sortedByDescending { it.reviewCount }
            else -> items.sortedByDescending { it.rating }
        }
    }

    private fun paginateExploreFallback(
        items: List<ExploreDiveSite>,
        page: Int,
        limit: Int,
    ): ExplorePageResult {
        val safeLimit = limit.coerceIn(1, 100)
        val safePage = page.coerceAtLeast(1)
        val start = (safePage - 1) * safeLimit
        val pageItems = if (start >= items.size) {
            emptyList()
        } else {
            items.subList(start, minOf(start + safeLimit, items.size))
        }
        return ExplorePageResult(
            items = pageItems,
            total = items.size,
            page = safePage,
            limit = safeLimit,
        )
    }

    private fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLng / 2) * sin(dLng / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }
}
