package com.divehub.app.data

import com.divehub.app.AppGraph
import com.divehub.app.data.remote.dto.GearProfileStored
import com.divehub.app.util.userFacingErrorMessage
import com.google.gson.reflect.TypeToken
import retrofit2.HttpException

/**
 * Gear size kits: local cache + sync into `diverProfile.savedGearProfiles` via PATCH /auth/me
 * (same key as iOS). Uses `expectedSavedGearProfilesRev` so stale clients get HTTP 409 and rebase.
 */
class GearProfilesRepository(private val graph: AppGraph) {

    private val gson get() = graph.gson
    private val auth get() = AuthRepository(graph)

    suspend fun loadAll(): List<GearProfileStored> = loadAllWithFallback().first

    /**
     * Loads remote profiles when possible; on failure returns local cache plus a user-facing error
     * so the UI does not pretend a failed sync fully loaded.
     */
    suspend fun loadAllWithFallback(): Pair<List<GearProfileStored>, String?> {
        val local = loadLocal()
        return try {
            val user = graph.authApi().me()
            graph.tokenStore.updateUserJson(gson.toJson(user))
            val remote = parseFromDiverProfile(user.diverProfile)
                ?: return Pair(
                    local,
                    graph.application.getString(
                        com.divehub.app.R.string.gear_profiles_parse_failed,
                    ),
                )
            // Remote is source of truth. Never auto-PATCH local cache when remote is empty —
            // that resurrected deleted kits and could migrate another account's leftover cache.
            // Parse failure returns null above — do not saveLocal([]) and wipe kits.
            saveLocal(remote)
            Pair(remote, null)
        } catch (e: Exception) {
            Pair(local, graph.application.userFacingErrorMessage(e))
        }
    }

    suspend fun saveAll(profiles: List<GearProfileStored>) {
        val previous = loadLocal()
        saveLocal(profiles)
        try {
            val user = auth.cachedUser()
            val dp = LinkedHashMap<String, Any?>()
            user?.diverProfile?.let { dp.putAll(it) }
            val expectedRev = readSavedGearProfilesRev(user?.diverProfile)
            // Gson turns data classes into JSON maps Nest can store under diver_profile.
            val asMaps: List<Map<String, Any?>> = profiles.map { profile ->
                @Suppress("UNCHECKED_CAST")
                gson.fromJson(gson.toJson(profile), Map::class.java) as Map<String, Any?>
            }
            dp["savedGearProfiles"] = asMaps
            dp["expectedSavedGearProfilesRev"] = expectedRev
            // Server-owned concurrency fields — never forge them from the client.
            dp.remove("savedGearProfilesRev")
            dp.remove("savedGearProfilesUpdatedAt")
            auth.updateProfile(diverProfile = dp)
        } catch (e: Exception) {
            if (e is HttpException && e.code() == 409) {
                // Stale rev: reload server kits into local cache (rebase).
                loadAllWithFallback()
                throw e
            }
            // Do not leave a local-only write that looks like a successful cloud save.
            saveLocal(previous)
            throw e
        }
    }

    private fun readSavedGearProfilesRev(diverProfile: Map<String, Any?>?): Int {
        val raw = diverProfile?.get("savedGearProfilesRev") ?: return 0
        return when (raw) {
            is Number -> raw.toInt().coerceAtLeast(0)
            is String -> raw.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
            else -> 0
        }
    }

    private suspend fun loadLocal(): List<GearProfileStored> {
        val raw = graph.tokenStore.getGearProfilesJson() ?: return emptyList()
        return try {
            val type = object : TypeToken<List<GearProfileStored>>() {}.type
            gson.fromJson<List<GearProfileStored>>(raw, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun saveLocal(profiles: List<GearProfileStored>) {
        graph.tokenStore.setGearProfilesJson(gson.toJson(profiles))
    }

    /**
     * @return parsed list (possibly empty when the key is absent), or null when the
     * payload is present but corrupt — callers must not treat null as "no kits".
     */
    private fun parseFromDiverProfile(diverProfile: Map<String, Any?>?): List<GearProfileStored>? {
        if (diverProfile == null || !diverProfile.containsKey("savedGearProfiles")) {
            return emptyList()
        }
        val raw = diverProfile["savedGearProfiles"] ?: return emptyList()
        return try {
            val json = gson.toJsonTree(raw)
            val type = object : TypeToken<List<GearProfileStored>>() {}.type
            gson.fromJson<List<GearProfileStored>>(json, type) ?: emptyList()
        } catch (_: Exception) {
            null
        }
    }
}
