package com.divehub.app.data

import com.divehub.app.AppGraph
import com.divehub.app.data.remote.dto.AdminCourseLocal
import com.divehub.app.data.remote.dto.CourseListItemDto
import com.google.gson.JsonSyntaxException
import com.google.gson.reflect.TypeToken
import java.time.Instant

class PartnerCoursesRepository(private val graph: AppGraph) {
    private val gson get() = graph.gson
    private val listType = object : TypeToken<List<AdminCourseLocal>>() {}.type

    suspend fun loadLocal(centerId: String): List<AdminCourseLocal> {
        val raw = graph.tokenStore.getPartnerCoursesJson().orEmpty()
        if (raw.isBlank()) return emptyList()
        return parseOrThrow(raw).filter { it.diveCenterId == centerId }
    }

    /**
     * Remote is source of truth for server UUIDs. Local overlays only keep true drafts
     * (`local_*`); deleted remote courses must not resurrect from cache.
     */
    suspend fun mergeWithRemote(
        centerId: String,
        remoteCourses: List<CourseListItemDto>,
    ): List<AdminCourseLocal> {
        val local = loadLocal(centerId)
        val remoteIds = remoteCourses.map { it.id }.toSet()
        val now = nowIso()
        val merged = remoteCourses.map { remote ->
            AdminCourseLocal(
                id = remote.id,
                diveCenterId = centerId,
                name = remote.name,
                level = remote.level,
                description = remote.description,
                status = "active",
                updatedAt = now,
                durationMinutes = remote.duration,
            )
        }.toMutableList()

        local.filter { it.id.startsWith("local_") && it.id !in remoteIds }
            .forEach { merged.add(it) }

        // Drop stale server-id cache rows (including remotely deleted) for this center.
        replaceCenterCourses(centerId, merged)
        return merged.sortedByDescending { it.updatedAt }
    }

    suspend fun upsert(course: AdminCourseLocal) {
        val all = loadAllMutable()
        val idx = all.indexOfFirst { it.id == course.id && it.diveCenterId == course.diveCenterId }
        if (idx >= 0) {
            all[idx] = course.copy(updatedAt = nowIso())
        } else {
            all.add(course.copy(updatedAt = nowIso()))
        }
        saveAll(all)
    }

    suspend fun removeCourse(courseId: String, centerId: String) {
        val all = loadAllMutable()
        all.removeAll { it.id == courseId && it.diveCenterId == centerId }
        saveAll(all)
    }

    private suspend fun replaceCenterCourses(centerId: String, courses: List<AdminCourseLocal>) {
        val all = loadAllMutable()
        all.removeAll { it.diveCenterId == centerId }
        all.addAll(courses)
        saveAll(all)
    }

    private suspend fun loadAllMutable(): MutableList<AdminCourseLocal> {
        val raw = graph.tokenStore.getPartnerCoursesJson().orEmpty()
        if (raw.isBlank()) return mutableListOf()
        return parseOrThrow(raw).toMutableList()
    }

    private suspend fun saveAll(items: List<AdminCourseLocal>) {
        graph.tokenStore.setPartnerCoursesJson(gson.toJson(items))
    }

    /**
     * Missing / blank → empty. Corrupt JSON → throw so callers cannot
     * read-modify-write `[]` over a full local cache.
     */
    private fun parseOrThrow(raw: String): List<AdminCourseLocal> {
        return try {
            gson.fromJson<List<AdminCourseLocal>>(raw, listType) ?: emptyList()
        } catch (e: JsonSyntaxException) {
            throw IllegalStateException("Corrupt partner courses cache", e)
        } catch (e: Exception) {
            throw IllegalStateException("Corrupt partner courses cache", e)
        }
    }

    private fun nowIso(): String = Instant.now().toString()
}
