package com.divehub.app.data

import com.divehub.app.AppGraph
import com.divehub.app.data.remote.dto.AddDiveCenterInstructorRequestDto
import com.divehub.app.data.remote.dto.AdminCenterInstructorsLocal
import com.divehub.app.data.remote.dto.UserDto
import com.google.gson.reflect.TypeToken

class AdminCenterInstructorsRepository(private val graph: AppGraph) {

    private val gson get() = graph.gson

    /**
     * Server roster is source of truth. Legacy local add/remove overlays used to hide
     * real instructors or show fake ones after failed local-only edits — drop them.
     */
    suspend fun mergeWithLocal(centerId: String, remote: List<UserDto>): List<UserDto> {
        clearCenterOverlay(centerId)
        return remote
    }

    private suspend fun clearCenterOverlay(centerId: String) {
        val all = loadAll().toMutableList()
        val before = all.size
        all.removeAll { it.centerId == centerId }
        if (all.size != before) saveAll(all)
    }

    /** `POST /api/v1/dive-centers/{centerId}/instructors` then clears local overlay for [user]. */
    suspend fun assignRemote(centerId: String, user: UserDto) {
        graph.exploreApi().addDiveCenterInstructor(
            centerId,
            AddDiveCenterInstructorRequestDto(userId = user.id),
        )
        clearLocalOverlayForUser(centerId, user.id)
    }

    /** `DELETE /api/v1/dive-centers/{centerId}/instructors/{userId}` then clears local overlay. */
    suspend fun unassignRemote(centerId: String, userId: String) {
        graph.exploreApi().removeDiveCenterInstructor(centerId, userId)
        clearLocalOverlayForUser(centerId, userId)
    }

    private suspend fun clearLocalOverlayForUser(centerId: String, userId: String) {
        val all = loadAll().toMutableList()
        val idx = all.indexOfFirst { it.centerId == centerId }
        if (idx < 0) return
        val current = all[idx]
        val next = current.copy(
            added = current.added.filterNot { it.id == userId },
            removedIds = current.removedIds.filterNot { it == userId },
        )
        if (next.added.isEmpty() && next.removedIds.isEmpty()) {
            all.removeAt(idx)
        } else {
            all[idx] = next
        }
        saveAll(all)
    }

    private suspend fun getCenterData(centerId: String): AdminCenterInstructorsLocal =
        loadAll().firstOrNull { it.centerId == centerId } ?: AdminCenterInstructorsLocal(centerId = centerId)

    private suspend fun loadAll(): List<AdminCenterInstructorsLocal> {
        val raw = graph.tokenStore.getAdminCenterInstructorsJson() ?: return emptyList()
        return try {
            val type = object : TypeToken<List<AdminCenterInstructorsLocal>>() {}.type
            gson.fromJson<List<AdminCenterInstructorsLocal>>(raw, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun saveAll(list: List<AdminCenterInstructorsLocal>) {
        graph.tokenStore.setAdminCenterInstructorsJson(if (list.isEmpty()) null else gson.toJson(list))
    }
}
