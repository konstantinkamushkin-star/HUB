package com.divehub.app

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.divehub.app.localization.AppLocale
import com.divehub.app.push.DiveHubNotificationChannels
import com.divehub.app.ui.main.DiverTabIndices
import com.divehub.app.ui.navigation.InnerRoutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import java.util.Locale

class DiveHubApp : Application(), ImageLoaderFactory {
    lateinit var graph: AppGraph
        private set

    private val appJob = SupervisorJob()
    private val appScope = CoroutineScope(appJob + Dispatchers.Main.immediate)

    /** FCM token upload, IO work off the main thread */
    private val workJob = SupervisorJob()
    val applicationWorkScope = CoroutineScope(workJob + Dispatchers.IO)

    private val _diverTabEvents = MutableSharedFlow<Int>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val diverTabEvents = _diverTabEvents.asSharedFlow()

    fun emitDiverTab(tabIndex: Int) {
        _diverTabEvents.tryEmit(tabIndex)
    }

    /**
     * After opening a conversation from an overlay route (My bookings / confirmation),
     * switch the visible shell to Messages — works for diver + partner center admin.
     */
    private val _partnerShellTabRequests = MutableSharedFlow<String>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val partnerShellTabRequests = _partnerShellTabRequests.asSharedFlow()

    fun switchToMessagesTab() {
        emitDiverTab(com.divehub.app.ui.main.DiverTabIndices.CHAT)
        _partnerShellTabRequests.tryEmit(com.divehub.app.ui.main.PartnerShellTab.CHATS)
    }

    /** `divehub://chat?peerType=dive_center&peerId=…` — open business/user chat (iOS parity). */
    private val _businessChatOpenRequests = MutableSharedFlow<Pair<String, String>>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val businessChatOpenRequests = _businessChatOpenRequests.asSharedFlow()

    fun requestBusinessChatOpen(peerType: String, peerId: String) {
        _businessChatOpenRequests.tryEmit(peerType to peerId)
    }

    /** Full `InnerRoutes.*` destination for [MainShell] / diver + partner `innerNav`. */
    private val _innerNavDeepLinkRequests = MutableSharedFlow<String>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val innerNavDeepLinkRequests = _innerNavDeepLinkRequests.asSharedFlow()

    private fun requestInnerNavRoute(route: String) {
        if (route.isNotBlank()) {
            _innerNavDeepLinkRequests.tryEmit(route)
        }
    }

    /** Focus a group trip invite/row on Trips hub (warm + cold). */
    private val _groupTripFocusRequests = MutableSharedFlow<String>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val groupTripFocusRequests = _groupTripFocusRequests.asSharedFlow()

    fun requestGroupTripFocus(groupTripId: String) {
        val id = groupTripId.trim()
        if (id.isEmpty()) return
        graph.setPendingDeepLinkGroupTripId(id)
        _groupTripFocusRequests.tryEmit(id)
    }

    private fun firstPathOrQueryId(uri: Uri): String? {
        val q = uri.getQueryParameter("id")?.trim().orEmpty().takeIf { it.isNotEmpty() }
        if (q != null) return q
        val seg = uri.pathSegments.firstOrNull()?.trim().orEmpty().takeIf { it.isNotEmpty() }
        return seg
    }

    override fun newImageLoader(): ImageLoader {
        val app = applicationContext as DiveHubApp
        val client =
            if (app::graph.isInitialized) {
                app.graph.imageHttpClient
            } else {
                okhttp3.OkHttpClient.Builder()
                    .dns(com.divehub.app.data.remote.DiveHubDns)
                    .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                    .addInterceptor { chain ->
                        val incoming = chain.request()
                        val req = if (incoming.header("User-Agent").isNullOrBlank()) {
                            incoming.newBuilder()
                                .header(
                                    "User-Agent",
                                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36 DiveHub/1.0",
                                )
                                .build()
                        } else {
                            incoming
                        }
                        chain.proceed(req)
                    }
                    .build()
            }
        return ImageLoader.Builder(this)
            .okHttpClient(client)
            .components {
                add(coil.decode.SvgDecoder.Factory())
            }
            // Hardware bitmaps often never present on Pixel emulators — spinner forever.
            .allowHardware(false)
            .crossfade(true)
            .build()
    }

    override fun onCreate() {
        graph = AppGraph(this)
        super.onCreate()
        Configuration.getInstance().apply {
            userAgentValue = "DiveHubAndroid/${packageName}"
            // Same OSM hosts as iOS DiveHubRasterTileOverlay — identify the client.
            osmdroidTileCache = getExternalFilesDir(null)?.resolve("osmdroid")
                ?: filesDir.resolve("osmdroid")
        }
        // Local DataStore hydrate off the main thread — never runBlocking here
        // (ANR: "failed to complete startup"). Default AppLocale is already "ru"
        // (same as ensureDefaultLanguageRuIfUnset); setApplicationLocales applies
        // the stored tag when ready and may recreate activities. Remote
        // localization syncs in ProvideLocalization / preference screens.
        applicationWorkScope.launch {
            // Hydrate auth tokens before any OkHttp call relies on peek-only interceptor.
            graph.tokenStore.hydrateTokensForStartup()
            graph.tokenStore.ensureDefaultLanguageRuIfUnset()
            graph.tokenStore.migrateStaleLocalApiOverrideForStartup()
            graph.resetApiClient()
            val lang = graph.tokenStore.getAppLanguageTag().ifBlank { "ru" }
            AppLocale.apply(lang)
            withContext(Dispatchers.Main.immediate) {
                if (lang.isNotBlank()) {
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lang))
                }
            }
            graph.localizationRepository.loadStored(lang)
        }
        applicationWorkScope.launch {
            com.divehub.app.services.PhotoEnhancementQueue.resumeIncompleteJobs(
                this@DiveHubApp,
                graph.photoEnhancementJobStore,
            )
        }
        DiveHubNotificationChannels.ensure(this)
    }

    /**
     * In-app `divehub://` links (notifications, share).
     * Tabs: `social`, `chat`, `explore`/`home`, `map` (opens Explore + fullscreen map), `feed`, `logbook`, `profile`.
     * Routes (first path segment or `?id=`): `trip`/`trips`, `dive_center`/`center`, `shop`/`shops`, `user`.
     * Bookings: `bookings?bookingId=` → My Bookings; `admin_bookings?bookingId=` → Admin Booking Management.
     * Search: `search?q=…` sets [AppGraph.setPendingGlobalSearchQuery] then opens Search.
     */
    fun handleDeepLink(uri: Uri?) {
        if (uri == null || uri.scheme?.lowercase(Locale.ROOT) != "divehub") return
        val host = uri.host?.lowercase(Locale.ROOT) ?: return
        appScope.launch {
            val editorOn = graph.tokenStore.isDiveEditorEnabled()
            when (host) {
                "social" -> {
                    val groupTripId = uri.getQueryParameter("groupTripId")?.trim().orEmpty()
                    if (groupTripId.isNotEmpty()) {
                        // Group trips live on Trips hub (parity with iOS UserTripsHubView).
                        requestGroupTripFocus(groupTripId)
                        emitDiverTab(DiverTabIndices.TRIPS)
                    } else {
                        emitDiverTab(DiverTabIndices.SOCIAL)
                    }
                }
                "chat" -> {
                    val peerId = uri.getQueryParameter("peerId")
                    val peerType = uri.getQueryParameter("peerType") ?: "user"
                    val conversationId = uri.getQueryParameter("conversationId")?.trim().orEmpty()
                    if (conversationId.isNotEmpty()) {
                        // Open by id via innerNav (Shop/Instructor have no Chats tab — iOS sheet parity).
                        // Do not also set pending ChatRoute JSON — that would double-open under the overlay.
                        requestInnerNavRoute(InnerRoutes.conversationDeepLinkOpen(conversationId))
                    } else if (!peerId.isNullOrBlank()) {
                        requestBusinessChatOpen(peerType, peerId)
                    }
                    // Diver Messages + dive-center Chats tab after overlay dismiss (Shop/Instructor ignore).
                    switchToMessagesTab()
                }
                "explore", "home" -> emitDiverTab(DiverTabIndices.EXPLORE)
                "map" -> {
                    emitDiverTab(DiverTabIndices.EXPLORE)
                    requestInnerNavRoute(InnerRoutes.MapFullscreen)
                }
                "feed" -> emitDiverTab(DiverTabIndices.FEED)
                "logbook" -> emitDiverTab(DiverTabIndices.LOGBOOK)
                "profile" -> emitDiverTab(DiverTabIndices.profileTab(editorOn))
                "bookings" -> {
                    val bookingId = uri.getQueryParameter("bookingId")?.trim().orEmpty()
                    if (bookingId.isNotEmpty()) {
                        graph.setPendingDeepLinkBookingId(bookingId)
                    }
                    emitDiverTab(DiverTabIndices.profileTab(editorOn))
                    requestInnerNavRoute(InnerRoutes.MyBookings)
                }
                "admin_bookings" -> {
                    val bookingId = uri.getQueryParameter("bookingId")?.trim().orEmpty()
                    if (bookingId.isNotEmpty()) {
                        graph.setPendingDeepLinkBookingId(bookingId)
                    }
                    requestInnerNavRoute(InnerRoutes.AdminBookingManagement)
                }
                "trip", "trips" -> {
                    val groupTripId = uri.getQueryParameter("groupTripId")?.trim().orEmpty()
                    if (groupTripId.isNotEmpty()) {
                        requestGroupTripFocus(groupTripId)
                        emitDiverTab(DiverTabIndices.TRIPS)
                    } else {
                        val id = firstPathOrQueryId(uri)
                        if (id != null) {
                            emitDiverTab(DiverTabIndices.TRIPS)
                            requestInnerNavRoute(InnerRoutes.tripDetail(id))
                        } else {
                            emitDiverTab(DiverTabIndices.TRIPS)
                        }
                    }
                }
                "dive_center", "center" -> firstPathOrQueryId(uri)?.let { id ->
                    requestInnerNavRoute(InnerRoutes.diveCenterPublic(id))
                }
                "shop", "shops" -> firstPathOrQueryId(uri)?.let { id ->
                    requestInnerNavRoute(InnerRoutes.shopPublic(id))
                }
                "user" -> firstPathOrQueryId(uri)?.let { id ->
                    requestInnerNavRoute(InnerRoutes.userProfile(id))
                }
                "instructor" -> firstPathOrQueryId(uri)?.let { id ->
                    requestInnerNavRoute(InnerRoutes.instructorPublic(id, null))
                }
                "search" -> {
                    val q = uri.getQueryParameter("q")?.trim()?.takeIf { it.isNotEmpty() }
                    if (q != null) {
                        graph.setPendingGlobalSearchQuery(q)
                    }
                    requestInnerNavRoute(InnerRoutes.Search)
                }
                "hashtag" -> {
                    val tag = uri.pathSegments.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
                        ?: uri.lastPathSegment?.trim()?.takeIf { it.isNotEmpty() }
                    if (tag != null) {
                        emitDiverTab(DiverTabIndices.FEED)
                        requestInnerNavRoute(InnerRoutes.hashtagFeed(tag))
                    }
                }
                // Unknown hosts: do not jump to Messages (footgun for future routes).
                else -> Unit
            }
        }
    }
}

fun android.content.Context.diveHubApp(): DiveHubApp = applicationContext as DiveHubApp

/** In-app `divehub://` links from notifications (http/https rejected — phishing). */
fun Context.handleAppActionUrl(url: String?, notificationType: String? = null) {
    if (url.isNullOrBlank()) return
    val resolved = resolveBookingNotificationActionUrl(url.trim(), notificationType)
    val uri = Uri.parse(resolved)
    if (uri.scheme?.lowercase(Locale.ROOT) == "divehub") {
        diveHubApp().handleDeepLink(uri)
    }
}

/**
 * Legacy center staff pushes used `divehub://bookings` (diver My Bookings).
 * Rewrite to `admin_bookings` when type is center_booking / booking_payment_review.
 */
fun resolveBookingNotificationActionUrl(url: String, notificationType: String?): String {
    val type = notificationType?.trim()?.lowercase(Locale.ROOT).orEmpty()
    if (type != "center_booking" && type != "booking_payment_review") return url
    val uri = Uri.parse(url)
    if (uri.scheme?.lowercase(Locale.ROOT) != "divehub") return url
    if (uri.host?.lowercase(Locale.ROOT) != "bookings") return url
    val bookingId = uri.getQueryParameter("bookingId")?.trim().orEmpty()
    return if (bookingId.isNotEmpty()) {
        "divehub://admin_bookings?bookingId=$bookingId"
    } else {
        "divehub://admin_bookings"
    }
}
