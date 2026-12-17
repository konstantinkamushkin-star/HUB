package com.divehub.app.data

import com.divehub.app.AppGraph
import com.divehub.app.data.remote.dto.AdminAffiliatedSitesLocal
import com.divehub.app.data.remote.dto.AffiliatedSitesWriteDto
import com.divehub.app.util.userFacingErrorMessage
import com.google.gson.reflect.TypeToken

class AdminAffiliatedSitesRepository(private val graph: AppGraph) {

    private val gson get() = graph.gson

    suspend fun loadAll(): List<AdminAffiliatedSitesLocal> {
        val raw = graph.tokenStore.getAdminAffiliatedSitesJson() ?: return emptyList()
        return try {
            val type = object : TypeToken<List<AdminAffiliatedSitesLocal>>() {}.type
            gson.fromJson<List<AdminAffiliatedSitesLocal>>(raw, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * `GET /admin/centers/:id/affiliated-sites`; on failure returns last cached
     * [getCenterSites] plus a user-facing message so callers do not treat stale
     * cache as a successful refresh.
     */
    suspend fun loadRemoteWithFallback(centerId: String): Pair<List<String>, String?> {
        return try {
            val ids = graph.partnerAdminApi().getAffiliatedSites(centerId).siteIds
            persistCenterSites(centerId, ids)
            Pair(ids, null)
        } catch (e: Exception) {
            Pair(getCenterSites(centerId), graph.application.userFacingErrorMessage(e))
        }
    }

    @Deprecated("Use loadRemoteWithFallback so callers can surface sync errors")
    suspend fun loadRemoteOrCache(centerId: String): List<String> =
        loadRemoteWithFallback(centerId).first

    /**
     * `PATCH /admin/centers/:id/affiliated-sites`; mirrors to TokenStore only after
     * the API succeeds — never leave a local-only write that looks synced.
     */
    suspend fun saveCenterSites(centerId: String, siteIds: List<String>) {
        val sorted = siteIds.distinct().sorted()
        val res = graph.partnerAdminApi().patchAffiliatedSites(
            centerId,
            AffiliatedSitesWriteDto(siteIds = sorted),
        )
        persistCenterSites(centerId, res.siteIds)
    }

    private suspend fun persistCenterSites(centerId: String, siteIds: List<String>) {
        val current = loadAll().toMutableList()
        val idx = current.indexOfFirst { it.centerId == centerId }
        val next = AdminAffiliatedSitesLocal(centerId = centerId, siteIds = siteIds.distinct().sorted())
        if (idx >= 0) current[idx] = next else current.add(next)
        graph.tokenStore.setAdminAffiliatedSitesJson(gson.toJson(current))
    }

    suspend fun getCenterSites(centerId: String): List<String> =
        loadAll().firstOrNull { it.centerId == centerId }?.siteIds ?: emptyList()
}

