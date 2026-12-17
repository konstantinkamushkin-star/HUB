package com.divehub.app.localization

/** Shown when a profile has no name. Follows the in-app language. */
fun diverFallbackLabel(): String {
    val tag = AppLocale.languageTag.lowercase()
    return when {
        tag.startsWith("ru") -> "Дайвер"
        tag.startsWith("es") -> "Buceador"
        tag.startsWith("de") -> "Taucher"
        tag.startsWith("fr") -> "Plongeur"
        tag.startsWith("zh") -> "潜水员"
        tag.startsWith("ar") -> "غواص"
        else -> "Diver"
    }
}
