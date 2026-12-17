package com.divehub.app.localization

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Per-app locale without replacing Compose [LocalContext] (which breaks ActivityResultRegistry).
 * Applied via [android.app.Activity.attachBaseContext].
 *
 * Uses [languageTag] set in [com.divehub.app.DiveHubApp] — no DataStore/runBlocking on the
 * main thread (that caused startup ANRs).
 */
object AppLocale {
    @Volatile
    var languageTag: String = "ru"

    /** Locale for date/number formatting — follows in-app language, not device default. */
    fun locale(): Locale {
        val tag = languageTag.trim().ifBlank { "ru" }
        return Locale.forLanguageTag(tag)
    }

    /** Updates [languageTag] and JVM default so `java.time` formatters match UI language. */
    fun apply(tag: String) {
        languageTag = tag.trim().ifBlank { "ru" }
        Locale.setDefault(locale())
    }

    fun wrap(context: Context): Context {
        val locale = locale()
        val config = Configuration(context.resources.configuration)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocales(LocaleList(locale))
        } else {
            @Suppress("DEPRECATION")
            config.locale = locale
        }
        return context.createConfigurationContext(config)
    }
}
