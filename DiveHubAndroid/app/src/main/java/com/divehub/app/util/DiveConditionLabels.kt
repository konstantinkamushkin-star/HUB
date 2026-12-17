package com.divehub.app.util

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.divehub.app.R

/**
 * Localizes stored dive-log condition enums (API keeps English keys like iOS).
 */
@Composable
fun localizedDiveCurrentLabel(raw: String?): String? {
    val key = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val res = when (key.lowercase()) {
        "none", "—" -> R.string.logbook_current_none
        "mild", "light", "weak" -> R.string.logbook_current_mild
        "moderate" -> R.string.logbook_current_moderate
        "strong" -> R.string.logbook_current_strong
        "very strong", "verystrong", "very_strong" -> R.string.logbook_current_very_strong
        else -> null
    }
    return if (res != null) stringResource(res) else key
}
