package com.divehub.app.data.remote.dto

data class AdminBookingLocal(
    val id: String,
    val diveCenterId: String,
    val serviceId: String,
    val serviceName: String? = null,
    val diveCenterName: String? = null,
    val diveSiteName: String? = null,
    val instructorName: String? = null,
    val date: String,
    val startTime: String,
    val participantsCount: Int,
    val amount: Double,
    /** Payment currency from booking row (instructor override must not hardcode USD). */
    val currency: String = "USD",
    val status: String,
    val createdAt: String,
    /** Comma-separated rented gear names from `gearRental`, when the booking asked for any. */
    val gearSummary: String? = null,
    /** Guest notes with center price and verification lines removed. */
    val guestNotes: String? = null,
    val dateEnd: String? = null,
    val participantNames: String? = null,
    val equipmentRentalRequired: Boolean? = null,
    val instructorLanguage: String? = null,
    val instructorPreferenceNotes: String? = null,
    val privateInstructor: Boolean? = null,
)

data class AdminAffiliatedSitesLocal(
    val centerId: String,
    val siteIds: List<String>,
)

/** Offline leftover drafts; new shops go through `POST /api/v1/shops`. */
data class AdminShopDraftLocal(
    val id: String,
    val name: String,
    val country: String = "",
    val region: String = "",
)

data class AdminInstructorLocal(
    val id: String,
    val email: String,
    val firstName: String? = null,
    val lastName: String? = null,
    val role: String? = null,
)

data class AdminCenterInstructorsLocal(
    val centerId: String,
    val added: List<AdminInstructorLocal> = emptyList(),
    val removedIds: List<String> = emptyList(),
)

