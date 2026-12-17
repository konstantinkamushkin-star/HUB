package com.divehub.app.data

import com.divehub.app.AppGraph
import com.divehub.app.data.remote.dto.AdminShopDraftLocal
import com.divehub.app.data.remote.dto.CreateShopRequestDto
import com.divehub.app.data.remote.dto.ShopV1DetailDto
import com.divehub.app.data.remote.dto.UpdateShopRequestDto
import com.google.gson.JsonSyntaxException
import com.google.gson.reflect.TypeToken

/**
 * Admin shops: real CRUD via `ShopsApi`, plus TokenStore drafts as offline leftovers only.
 */
class AdminShopsDraftsRepository(private val graph: AppGraph) {

    private val gson get() = graph.gson
    private val listType = object : TypeToken<List<AdminShopDraftLocal>>() {}.type

    /**
     * Missing / blank → empty. Corrupt JSON → throw so [upsertDraft]/[deleteDraft]
     * cannot read-modify-write `[]` over a full draft list.
     */
    suspend fun loadDrafts(): List<AdminShopDraftLocal> {
        val raw = graph.tokenStore.getAdminShopDraftsJson() ?: return emptyList()
        return parseOrThrow(raw)
    }

    suspend fun upsertDraft(draft: AdminShopDraftLocal) {
        val list = loadDrafts().toMutableList()
        val idx = list.indexOfFirst { it.id == draft.id }
        if (idx >= 0) list[idx] = draft else list.add(draft)
        graph.tokenStore.setAdminShopDraftsJson(gson.toJson(list))
    }

    suspend fun deleteDraft(id: String) {
        val next = loadDrafts().filterNot { it.id == id }
        graph.tokenStore.setAdminShopDraftsJson(if (next.isEmpty()) null else gson.toJson(next))
    }

    private fun parseOrThrow(raw: String): List<AdminShopDraftLocal> {
        return try {
            gson.fromJson<List<AdminShopDraftLocal>>(raw, listType) ?: emptyList()
        } catch (e: JsonSyntaxException) {
            throw IllegalStateException("Corrupt admin shop drafts cache", e)
        } catch (e: Exception) {
            throw IllegalStateException("Corrupt admin shop drafts cache", e)
        }
    }

    /** `POST /api/v1/shops` — same contract as iOS `createShop`. */
    suspend fun createShop(
        name: String,
        country: String,
        city: String,
        type: String = "offline",
        description: String = "",
        serviceAvailable: Boolean = false,
    ): ShopV1DetailDto {
        val api = graph.shopsApi()
        val res = api.createShop(
            CreateShopRequestDto(
                name = name.trim(),
                description = description,
                type = type.ifBlank { "offline" },
                brands = emptyList(),
                serviceAvailable = serviceAvailable,
                country = country.trim().takeIf { it.isNotEmpty() },
                city = city.trim().takeIf { it.isNotEmpty() },
                photoUrls = emptyList(),
            ),
        )
        val data = res.data
        if (!res.success || data == null || data.id.isBlank()) {
            error("Shop create response invalid")
        }
        return data
    }

    /** `PUT /api/v1/shops/:id` — same contract as iOS `updateShop`. */
    suspend fun updateShop(
        id: String,
        name: String,
        country: String,
        city: String,
        type: String? = "offline",
        description: String? = null,
        serviceAvailable: Boolean? = null,
    ): ShopV1DetailDto {
        val api = graph.shopsApi()
        val res = api.updateShop(
            id,
            UpdateShopRequestDto(
                name = name.trim(),
                description = description,
                type = type,
                country = country.trim().takeIf { it.isNotEmpty() },
                city = city.trim().takeIf { it.isNotEmpty() },
                serviceAvailable = serviceAvailable,
            ),
        )
        val data = res.data
        if (!res.success || data == null || data.id.isBlank()) {
            error("Shop update response invalid")
        }
        return data
    }

    /** `DELETE /api/v1/shops/:id` — same as iOS `deleteShop` (backend soft-deletes). */
    suspend fun deleteShop(id: String) {
        val api = graph.shopsApi()
        val res = api.deleteShop(id)
        if (!res.success) {
            error(res.message?.takeIf { it.isNotBlank() } ?: "Shop delete failed")
        }
    }
}
