package com.divehub.app.ui.components

import androidx.annotation.DrawableRes
import com.divehub.app.R

/**
 * Bundled diving-themed avatar presets.
 * Stored on the user as `avatarUrl = "preset:<id>"`.
 */
object ProfileAvatarPresets {
    const val URL_PREFIX = "preset:"

    data class Item(
        val id: String,
        @DrawableRes val drawableRes: Int,
    ) {
        val avatarUrlValue: String get() = "$URL_PREFIX$id"
    }

    val all: List<Item> = listOf(
        Item("scuba", R.drawable.avatar_preset_scuba),
        Item("reef", R.drawable.avatar_preset_reef),
        Item("mask", R.drawable.avatar_preset_mask),
        Item("turtle", R.drawable.avatar_preset_turtle),
        Item("boat", R.drawable.avatar_preset_boat),
        Item("whale", R.drawable.avatar_preset_whale),
    )

    fun itemForAvatarUrl(url: String?): Item? {
        val raw = url?.trim().orEmpty()
        if (!raw.startsWith(URL_PREFIX)) return null
        val id = raw.removePrefix(URL_PREFIX)
        return all.firstOrNull { it.id == id }
    }

    fun isPresetUrl(url: String?): Boolean = itemForAvatarUrl(url) != null
}
