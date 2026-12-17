package com.divehub.app.data.remote.dto

import com.google.gson.annotations.SerializedName

data class SubmitPartnerRegistrationRequestDto(
    @SerializedName("kind") val kind: String,
    @SerializedName("name") val name: String,
    @SerializedName("description") val description: String? = null,
    @SerializedName("contactEmail") val contactEmail: String,
    @SerializedName("contactPhone") val contactPhone: String,
    @SerializedName("country") val country: String,
    @SerializedName("city") val city: String,
    @SerializedName("address") val address: String? = null,
    @SerializedName("website") val website: String? = null,
    @SerializedName("shopType") val shopType: String? = null,
    @SerializedName("latitude") val latitude: Double? = null,
    @SerializedName("longitude") val longitude: Double? = null,
    @SerializedName("personalDataConsent") val personalDataConsent: Boolean,
    @SerializedName("personalDataConsentText") val personalDataConsentText: String,
    @SerializedName("claimShopId") val claimShopId: String? = null,
    @SerializedName("claimDiveCenterId") val claimDiveCenterId: String? = null,
    @SerializedName("proofDocumentUrl") val proofDocumentUrl: String? = null,
    @SerializedName("registrationSessionToken") val registrationSessionToken: String,
)

data class CreatePartnerRegistrationSessionRequestDto(
    @SerializedName("email") val email: String? = null,
)

data class PartnerRegistrationSessionDto(
    @SerializedName("sessionToken") val sessionToken: String,
    @SerializedName("expiresAt") val expiresAt: String? = null,
    @SerializedName("expiresInSec") val expiresInSec: Int? = null,
    @SerializedName("emailBound") val emailBound: Boolean? = null,
    @SerializedName("otpRequired") val otpRequired: Boolean? = null,
    @SerializedName("otpSent") val otpSent: Boolean? = null,
    /** Dev-only when SMTP is off. */
    @SerializedName("otpCode") val otpCode: String? = null,
)

data class VerifyPartnerRegistrationOtpRequestDto(
    @SerializedName("sessionToken") val sessionToken: String,
    @SerializedName("code") val code: String,
)

data class VerifyPartnerRegistrationOtpResponseDto(
    @SerializedName("verified") val verified: Boolean = false,
)

data class PartnerRegistrationResponseDto(
    @SerializedName("message") val message: String = "",
    @SerializedName("diveCenterId") val diveCenterId: String? = null,
    @SerializedName("shopId") val shopId: String? = null,
    @SerializedName("verificationRequestId") val verificationRequestId: String? = null,
)
