package com.divehub.app.ui.navigation

object InnerRoutes {
    const val Home = "home"
    const val EditProfile = "edit_profile"
    const val Search = "search"
    const val Trips = "trips"
    const val TripCreate = "trip_create"
    const val TripEdit = "trip_edit/{tripId}"

    fun tripEdit(tripId: String) = "trip_edit/$tripId"

    const val TripDetail = "trip_detail/{tripId}"

    fun tripDetail(tripId: String) = "trip_detail/$tripId"

    /** iOS `TripBookingView` — book spots on a catalog trip. */
    const val TripBook = "trip_book/{tripId}"

    fun tripBook(tripId: String) = "trip_book/$tripId"

    const val CenterInstructors = "center_instructors/{centerId}"

    fun centerInstructors(centerId: String) = "center_instructors/$centerId"

    const val CenterTrips = "center_trips/{centerId}"

    fun centerTrips(centerId: String) = "center_trips/$centerId"

    /** Diver-facing public dive center profile (iOS `DiveCenterPublicView`). */
    const val DiveCenterPublic = "dive_center_public/{centerId}"

    fun diveCenterPublic(centerId: String) = "dive_center_public/$centerId"

    /** Public shop profile (`GET v1/shops/:id`). */
    const val ShopPublic = "shop_public/{shopId}"

    fun shopPublic(shopId: String) = "shop_public/$shopId"

    const val UserProfile = "user_profile/{userId}"
    fun userProfile(userId: String) = "user_profile/$userId"

    /** Diver-facing instructor profile (iOS `InstructorDetailView`). Optional `centerId` for booking context (`-` = none). */
    const val InstructorPublic = "instructor_public/{userId}/{centerId}"

    fun instructorPublic(userId: String, centerId: String? = null) =
        "instructor_public/$userId/${centerId?.takeIf { it.isNotBlank() } ?: "-"}"
    const val DiveCenterAdminProfile = "dive_center_admin_profile"

    const val Help = "help"
    const val Notifications = "notifications"
    const val Settings = "settings"
    const val Statistics = "statistics"
    const val Achievements = "achievements"
    const val AdminGearManagement = "admin_gear_management"
    const val AdminShopsManagement = "admin_shops_management"
    const val AdminBookingManagement = "admin_booking_management"
    const val AdminBookingCalendar = "admin_booking_calendar"
    const val AdminAffiliatedSites = "admin_affiliated_sites"
    const val AdminWebPanel = "admin_web_panel"
    const val Inventory = "inventory"
    const val InventoryItemDetail = "inventory_item_detail/{itemId}"
    const val InventoryTicketDetail = "inventory_ticket_detail/{ticketId}"

    fun inventoryItemDetail(itemId: String) = "inventory_item_detail/$itemId"
    fun inventoryTicketDetail(ticketId: String) = "inventory_ticket_detail/$ticketId"

    const val Subscription = "subscription"
    const val Certifications = "certifications"
    const val CertificationDetail = "certification_detail/{certificationId}"

    fun certificationDetail(certificationId: String) = "certification_detail/$certificationId"

    const val GearProfiles = "gear_profiles"
    const val PrivacySettings = "privacy_settings"
    const val NotificationSettings = "notification_settings"
    const val MeasurementUnits = "measurement_units"
    const val LanguageSettings = "language_settings"
    const val AppearanceSettings = "appearance_settings"

    /** User's submitted dive site corrections / new sites (`GET v1/dive-sites/contributions/mine`). */
    const val MyDiveSiteContributions = "my_dive_site_contributions"

    /** Diver booking history (`GET /api/bookings`), iOS `MyBookingsView`. */
    const val MyBookings = "my_bookings"

    /** Full-screen underwater / dive editor (parity with iOS Photo processing tab). */
    const val DiveEditor = "dive_editor"

    /** Full-screen OSM map (iOS `MapTabView`-style; opened from Explore). */
    const val MapFullscreen = "map_fullscreen"

    /** Full-screen dive site detail (iOS `DiveSiteDetailView`). */
    const val ExploreDiveSiteDetail = "explore_dive_site/{siteId}"

    fun exploreDiveSiteDetail(siteId: String) = "explore_dive_site/$siteId"

    /**
     * Multi-step booking wizard (iOS `BookingWizardView` + optional course like `CourseBookingView`).
     * Use "-" for unused path segments (NavHost path args).
     */
    const val BookingWizard = "booking_wizard/{centerId}/{siteId}/{instructorId}/{courseId}"

    fun bookingWizard(
        centerId: String? = null,
        siteId: String? = null,
        instructorId: String? = null,
        courseId: String? = null,
    ): String {
        fun seg(s: String?) = if (s.isNullOrBlank()) "-" else s
        return "booking_wizard/${seg(centerId)}/${seg(siteId)}/${seg(instructorId)}/${seg(courseId)}"
    }

    /** iOS `CourseBookingView` — single-form course enrollment (not the open-water wizard). */
    const val CourseBooking = "course_booking/{centerId}/{courseId}"

    fun courseBooking(centerId: String, courseId: String): String =
        "course_booking/$centerId/$courseId"

    /** iOS `BusinessChatLaunchView` — opens peer chat then returns to diver chat tab. */
    const val BusinessChatOpen = "business_chat/{peerType}/{peerId}"

    fun businessChatOpen(peerType: String, peerId: String): String {
        val type = android.net.Uri.encode(peerType.trim())
        val id = android.net.Uri.encode(peerId.trim())
        return "business_chat/$type/$id"
    }

    const val TripGroupChatOpen = "trip_group_chat/{conversationId}"

    fun tripGroupChatOpen(conversationId: String) = "trip_group_chat/$conversationId"

    /**
     * iOS Shop/Instructor/Admin chat deep-link sheet parity —
     * `divehub://chat?conversationId=` opens conversation by id (any shell).
     */
    const val ConversationDeepLinkOpen = "conversation_open/{conversationId}"

    fun conversationDeepLinkOpen(conversationId: String) =
        "conversation_open/${conversationId.trim()}"

    /** New app support topic → opens Messages tab on the new thread. */
    const val AppSupportNewTopic = "help_app_support_new_topic"

    /** iOS `SupportThreadsListView` — all `APP_SUPPORT_TOPIC` threads from the chat hub row. */
    const val SupportThreads = "support_threads"

    /** Feedback / bug report forms → `POST support/tickets`. Category: `feedback`, `bug`, or `other`. */
    const val SupportTicketForm = "support_ticket_form/{category}"

    fun supportTicketForm(category: String) = "support_ticket_form/$category"

    /** Hashtag-filtered feed (iOS `HashtagFeedView`). */
    const val HashtagFeed = "hashtag_feed/{tag}"

    fun hashtagFeed(tag: String) = "hashtag_feed/${tag.trim().removePrefix("#").lowercase()}"

    /** Full-screen dive log detail (iOS `DiveLogDetailView`). */
    const val DiveLogDetail = "dive_log_detail/{logId}"

    fun diveLogDetail(logId: String) = "dive_log_detail/$logId"

    /** Post-booking confirmation (iOS `BookingConfirmationView`). */
    const val BookingConfirmation = "booking_confirmation"

    /** Full course + modules editor (iOS `CoursesManagementView`). */
    const val PartnerCourseEditor = "partner_course_editor/{courseId}"

    fun partnerCourseEditor(courseId: String? = null) =
        "partner_course_editor/${courseId?.takeIf { it.isNotBlank() } ?: "-"}"
}
