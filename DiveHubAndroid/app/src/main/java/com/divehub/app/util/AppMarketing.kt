package com.divehub.app.util

/**
 * Store / marketing URLs — iOS [AppMarketing].
 * Android share promo uses the Play listing for this build's [applicationId].
 */
object AppMarketing {
    const val APP_STORE_URL = "https://apps.apple.com/app/id6762673768"

    fun playStoreUrl(packageName: String): String =
        "https://play.google.com/store/apps/details?id=$packageName"
}
