package com.divehub.app.data.remote

import com.divehub.app.data.remote.dto.AchievementsSyncResponse
import com.divehub.app.data.remote.dto.AbortIncompleteSignupResponse
import com.divehub.app.data.remote.dto.CertificationDto
import com.divehub.app.data.remote.dto.CreateCertificationRequest
import com.divehub.app.data.remote.dto.DeleteMyAccountRequest
import com.divehub.app.data.remote.dto.GenericMessageResponse
import com.divehub.app.data.remote.dto.NotificationSettingsPatch
import com.divehub.app.data.remote.dto.NotificationSettingsPatchResponse
import com.divehub.app.data.remote.dto.PrivacySettingsPatch
import com.divehub.app.data.remote.dto.PrivacySettingsPatchResponse
import com.divehub.app.data.remote.dto.RegisterPushTokenRequest
import com.divehub.app.data.remote.dto.SyncAchievementsRequest
import com.divehub.app.data.remote.dto.UpdateCertificationRequest
import com.divehub.app.data.remote.dto.UserDto
import com.divehub.app.data.remote.dto.UserProfileSummaryDto
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.POST

interface UsersApi {
    @GET("users/{id}")
    suspend fun getUser(@Path("id") id: String): UserDto

    @GET("users/{id}/summary")
    suspend fun getUserSummary(@Path("id") id: String): UserProfileSummaryDto

    @POST("users/me/push-token")
    suspend fun registerPushToken(@Body body: RegisterPushTokenRequest): Map<String, Boolean>

    @PATCH("users/me/settings/notifications")
    suspend fun patchNotificationSettings(@Body body: NotificationSettingsPatch): NotificationSettingsPatchResponse

    @PATCH("users/me/settings/privacy")
    suspend fun patchPrivacySettings(@Body body: PrivacySettingsPatch): PrivacySettingsPatchResponse

    @GET("users/{userId}/certifications")
    suspend fun listCertifications(@Path("userId") userId: String): List<CertificationDto>

    @POST("users/{userId}/certifications")
    suspend fun createCertification(
        @Path("userId") userId: String,
        @Body body: CreateCertificationRequest,
    ): CertificationDto

    @DELETE("users/certifications/{certificationId}")
    suspend fun deleteCertification(@Path("certificationId") certificationId: String): ResponseBody

    @PATCH("users/certifications/{certificationId}")
    suspend fun updateCertification(
        @Path("certificationId") certificationId: String,
        @Body body: UpdateCertificationRequest,
    ): CertificationDto

    @POST("users/me/delete/send-code")
    suspend fun sendAccountDeleteCode(): GenericMessageResponse

    @GET("users/me/export")
    suspend fun exportMyData(): ResponseBody

    @HTTP(method = "DELETE", path = "users/me", hasBody = true)
    suspend fun deleteMyAccount(
        @Header("X-Account-Delete-Confirm") confirmHeader: String = "true",
        @Body body: DeleteMyAccountRequest,
    ): ResponseBody

    @POST("users/me/abort-incomplete-signup")
    suspend fun abortIncompleteSignup(): AbortIncompleteSignupResponse

    @GET("users/me/achievements")
    suspend fun getMyAchievements(): AchievementsSyncResponse

    @PUT("users/me/achievements")
    suspend fun syncMyAchievements(@Body body: SyncAchievementsRequest): AchievementsSyncResponse
}
