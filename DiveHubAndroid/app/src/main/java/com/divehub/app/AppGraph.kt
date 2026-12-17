package com.divehub.app

import android.app.Application
import com.divehub.app.data.LocationSharingSync
import com.divehub.app.data.local.TokenStore
import com.divehub.app.data.remote.ApiClientFactory
import com.divehub.app.data.remote.AdminDashboardApi
import com.divehub.app.data.remote.AuthApi
import com.divehub.app.data.remote.BookingApi
import com.divehub.app.data.remote.CenterServicesApi
import com.divehub.app.data.remote.ChatApi
import com.divehub.app.data.remote.CoursesApi
import com.divehub.app.data.remote.DiveLogsApi
import com.divehub.app.data.remote.ExploreApi
import com.divehub.app.data.remote.FeedApi
import com.divehub.app.data.remote.NotificationsApi
import com.divehub.app.data.remote.PartnerAdminApi
import com.divehub.app.data.remote.PartnerRegistrationApi
import com.divehub.app.data.remote.ProcessedMediaApi
import com.divehub.app.data.remote.LocalizationApi
import com.divehub.app.data.remote.ReviewsApi
import com.divehub.app.data.remote.ShopsApi
import com.divehub.app.data.remote.GroupTripsApi
import com.divehub.app.data.remote.LocationApi
import com.divehub.app.data.remote.SocialApi
import com.divehub.app.data.remote.SupportApi
import com.divehub.app.data.remote.TripsApi
import com.divehub.app.data.remote.UsersApi
import com.divehub.app.data.remote.dto.ExploreDiveSite
import com.google.gson.Gson
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient

class AppGraph(application: Application) {
    val application: Application = application
    val tokenStore = TokenStore(application)
    val gson: Gson = Gson()
    val localizationRepository = com.divehub.app.data.LocalizationRepository(this)
    val diveEditorRecentStore = com.divehub.app.data.local.DiveEditorRecentStore(application, gson)
    val photoEnhancementJobStore = com.divehub.app.data.local.PhotoEnhancementJobStore(application, gson)
    val offlineDiveLogQueue = com.divehub.app.data.local.OfflineDiveLogQueueStore(application, gson)
    val locationSharingSync = LocationSharingSync(this)
    val offlineDiveLogConnectivityFlusher by lazy {
        val app = application as? DiveHubApp
        com.divehub.app.services.OfflineDiveLogConnectivityFlusher(
            application,
            this,
            app?.applicationWorkScope
                ?: kotlinx.coroutines.CoroutineScope(
                    kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
                ),
        )
    }

    private val factory = ApiClientFactory(tokenStore, gson)
    /** Same OkHttp as Retrofit (auth + refresh). */
    val httpClient: OkHttpClient get() = factory.sharedOkHttpClient
    val imageHttpClient: OkHttpClient get() = factory.imageOkHttpClient
    private val mutex = Mutex()
    private var cachedRoot: String? = null
    private var retrofit: retrofit2.Retrofit? = null

    suspend fun authApi(): AuthApi {
        return api(AuthApi::class.java)
    }

    suspend fun adminDashboardApi(): AdminDashboardApi {
        return api(AdminDashboardApi::class.java)
    }

    suspend fun bookingApi(): BookingApi {
        return api(BookingApi::class.java)
    }

    suspend fun exploreApi(): ExploreApi {
        return api(ExploreApi::class.java)
    }

    suspend fun feedApi(): FeedApi {
        return api(FeedApi::class.java)
    }

    suspend fun diveLogsApi(): DiveLogsApi {
        return api(DiveLogsApi::class.java)
    }

    suspend fun socialApi(): SocialApi {
        return api(SocialApi::class.java)
    }

    suspend fun groupTripsApi(): GroupTripsApi {
        return api(GroupTripsApi::class.java)
    }

    suspend fun locationApi(): LocationApi {
        return api(LocationApi::class.java)
    }

    suspend fun chatApi(): ChatApi {
        return api(ChatApi::class.java)
    }

    suspend fun supportApi(): SupportApi {
        return api(SupportApi::class.java)
    }

    suspend fun centerServicesApi(): CenterServicesApi {
        return api(CenterServicesApi::class.java)
    }

    suspend fun reviewsApi(): ReviewsApi {
        return api(ReviewsApi::class.java)
    }

    suspend fun tripsApi(): TripsApi {
        return api(TripsApi::class.java)
    }

    suspend fun coursesApi(): CoursesApi {
        return api(CoursesApi::class.java)
    }

    suspend fun notificationsApi(): NotificationsApi {
        return api(NotificationsApi::class.java)
    }

    suspend fun usersApi(): UsersApi {
        return api(UsersApi::class.java)
    }

    suspend fun partnerAdminApi(): PartnerAdminApi {
        return api(PartnerAdminApi::class.java)
    }

    suspend fun shopsApi(): ShopsApi {
        return api(ShopsApi::class.java)
    }

    suspend fun partnerRegistrationApi(): PartnerRegistrationApi {
        return api(PartnerRegistrationApi::class.java)
    }

    suspend fun localizationApi(): LocalizationApi {
        return api(LocalizationApi::class.java)
    }

    suspend fun processedMediaApi(): ProcessedMediaApi {
        return api(ProcessedMediaApi::class.java)
    }

    private suspend fun <T> api(clazz: Class<T>): T {
        val root = tokenStore.getRootBaseUrl()
        return mutex.withLock {
            val client = if (retrofit == null || cachedRoot != root) {
                factory.buildRetrofit(root).also {
                    retrofit = it
                    cachedRoot = root
                }
            } else {
                checkNotNull(retrofit)
            }
            client.create(clazz)
        }
    }

    suspend fun resetApiClient() {
        mutex.withLock {
            retrofit = null
            cachedRoot = null
        }
    }

    /** Handoff after [com.divehub.app.ui.chat.BusinessChatOpenRoute] — consumed when chat tab opens. */
    private val pendingChatLock = Any()
    private var pendingChatConversationJson: String? = null

    fun setPendingChatConversationJson(json: String?) {
        synchronized(pendingChatLock) {
            pendingChatConversationJson = json
        }
        if (!json.isNullOrBlank()) {
            _pendingChatReady.tryEmit(Unit)
        }
    }

    fun consumePendingChatConversationJson(): String? {
        synchronized(pendingChatLock) {
            val v = pendingChatConversationJson
            pendingChatConversationJson = null
            return v
        }
    }

    private val _pendingChatReady = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val pendingChatReady = _pendingChatReady.asSharedFlow()

    /** `divehub://search?q=…` — consumed when [com.divehub.app.ui.search.GlobalSearchRoute] opens. */
    private val pendingSearchLock = Any()
    private var pendingGlobalSearchQuery: String? = null

    fun setPendingGlobalSearchQuery(query: String?) {
        synchronized(pendingSearchLock) {
            pendingGlobalSearchQuery = query?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    fun consumePendingGlobalSearchQuery(): String? {
        synchronized(pendingSearchLock) {
            val v = pendingGlobalSearchQuery
            pendingGlobalSearchQuery = null
            return v
        }
    }

    /** Post-booking confirmation screen payload (iOS `BookingConfirmationView`). */
    data class PendingBookingConfirmation(
        val summary: com.divehub.app.ui.booking.BookingConfirmationSummary,
        val chatConversationId: String?,
        /** True when booking succeeded but auto chat/intro failed — show honest warning. */
        val chatIntroFailed: Boolean = false,
    )

    private val pendingBookingLock = Any()
    private var pendingBookingConfirmation: PendingBookingConfirmation? = null

    fun setPendingBookingConfirmation(
        summary: com.divehub.app.ui.booking.BookingConfirmationSummary,
        chatConversationId: String?,
        chatIntroFailed: Boolean = false,
    ) {
        synchronized(pendingBookingLock) {
            pendingBookingConfirmation = PendingBookingConfirmation(
                summary,
                chatConversationId,
                chatIntroFailed,
            )
        }
    }

    fun consumePendingBookingConfirmation(): PendingBookingConfirmation? {
        synchronized(pendingBookingLock) {
            val v = pendingBookingConfirmation
            pendingBookingConfirmation = null
            return v
        }
    }

    /** Handoff when opening full-screen dive site detail from Explore / Map. */
    private val pendingExploreSiteLock = Any()
    private var pendingExploreDiveSite: ExploreDiveSite? = null

    fun setPendingExploreDiveSite(site: ExploreDiveSite) {
        synchronized(pendingExploreSiteLock) {
            pendingExploreDiveSite = site
        }
    }

    fun consumePendingExploreDiveSite(): ExploreDiveSite? {
        synchronized(pendingExploreSiteLock) {
            val v = pendingExploreDiveSite
            pendingExploreDiveSite = null
            return v
        }
    }

    /**
     * `divehub://bookings?bookingId=` / `divehub://admin_bookings?bookingId=` —
     * consumed when My Bookings / Admin Booking Management opens.
     */
    private val pendingDeepLinkBookingLock = Any()
    private var pendingDeepLinkBookingId: String? = null

    fun setPendingDeepLinkBookingId(bookingId: String?) {
        synchronized(pendingDeepLinkBookingLock) {
            pendingDeepLinkBookingId = bookingId?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    fun peekPendingDeepLinkBookingId(): String? {
        synchronized(pendingDeepLinkBookingLock) {
            return pendingDeepLinkBookingId
        }
    }

    fun clearPendingDeepLinkBookingId() {
        synchronized(pendingDeepLinkBookingLock) {
            pendingDeepLinkBookingId = null
        }
    }

    fun consumePendingDeepLinkBookingId(): String? {
        synchronized(pendingDeepLinkBookingLock) {
            val v = pendingDeepLinkBookingId
            pendingDeepLinkBookingId = null
            return v
        }
    }

    /**
     * `divehub://social?groupTripId=` / `divehub://trips?groupTripId=` —
     * consumed when Trips hub Group Trips segment opens.
     */
    private val pendingGroupTripLock = Any()
    private var pendingDeepLinkGroupTripId: String? = null

    fun setPendingDeepLinkGroupTripId(groupTripId: String?) {
        synchronized(pendingGroupTripLock) {
            pendingDeepLinkGroupTripId = groupTripId?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    fun peekPendingDeepLinkGroupTripId(): String? {
        synchronized(pendingGroupTripLock) {
            return pendingDeepLinkGroupTripId
        }
    }

    fun consumePendingDeepLinkGroupTripId(): String? {
        synchronized(pendingGroupTripLock) {
            val v = pendingDeepLinkGroupTripId
            pendingDeepLinkGroupTripId = null
            return v
        }
    }
}
