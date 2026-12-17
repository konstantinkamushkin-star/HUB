package com.divehub.app.data.remote

import com.divehub.app.data.remote.dto.PartnerRegistrationResponseDto
import com.divehub.app.data.remote.dto.PartnerRegistrationSessionDto
import com.divehub.app.data.remote.dto.CreatePartnerRegistrationSessionRequestDto
import com.divehub.app.data.remote.dto.SubmitPartnerRegistrationRequestDto
import com.divehub.app.data.remote.dto.UploadMediaResponse
import com.divehub.app.data.remote.dto.VerifyPartnerRegistrationOtpRequestDto
import com.divehub.app.data.remote.dto.VerifyPartnerRegistrationOtpResponseDto
import okhttp3.MultipartBody
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

interface PartnerRegistrationApi {
    @POST("v1/partner-registrations/session")
    suspend fun createSession(
        @Body body: CreatePartnerRegistrationSessionRequestDto = CreatePartnerRegistrationSessionRequestDto(),
    ): PartnerRegistrationSessionDto

    @POST("v1/partner-registrations/session/verify-otp")
    suspend fun verifySessionOtp(
        @Body body: VerifyPartnerRegistrationOtpRequestDto,
    ): VerifyPartnerRegistrationOtpResponseDto

    @POST("v1/partner-registrations")
    suspend fun submit(@Body body: SubmitPartnerRegistrationRequestDto): PartnerRegistrationResponseDto

    @Multipart
    @POST("v1/partner-registrations/proof")
    suspend fun uploadProof(
        @Part file: MultipartBody.Part,
        @Header("X-Registration-Session") sessionToken: String,
    ): UploadMediaResponse
}
