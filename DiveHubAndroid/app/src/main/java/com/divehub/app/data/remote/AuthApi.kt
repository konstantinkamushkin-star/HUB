package com.divehub.app.data.remote

import com.divehub.app.data.remote.dto.AuthSessionResponse
import com.divehub.app.data.remote.dto.LoginRequest
import com.divehub.app.data.remote.dto.LogoutRequest
import com.divehub.app.data.remote.dto.RefreshRequest
import com.divehub.app.data.remote.dto.RegisterRequest
import com.divehub.app.data.remote.dto.ChangePasswordBody
import com.divehub.app.data.remote.dto.ChangePasswordResponse
import com.divehub.app.data.remote.dto.AppleAuthRequest
import com.divehub.app.data.remote.dto.GoogleAuthRequest
import com.divehub.app.data.remote.dto.ForgotPasswordRequest
import com.divehub.app.data.remote.dto.GenericMessageResponse
import com.divehub.app.data.remote.dto.ResetPasswordRequest
import com.divehub.app.data.remote.dto.ConfirmEmailChangeRequest
import com.divehub.app.data.remote.dto.OAuthCompleteSignupRequest
import com.divehub.app.data.remote.dto.OAuthLinkConfirmRequest
import com.divehub.app.data.remote.dto.OAuthLinkSendCodeRequest
import com.divehub.app.data.remote.dto.OAuthUnlinkRequest
import com.divehub.app.data.remote.dto.UpdateProfileRequest
import com.divehub.app.data.remote.dto.UserDto
import com.divehub.app.data.remote.dto.VerifyResetCodeRequest
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST

interface AuthApi {
    @POST("auth/login")
    suspend fun login(@Body body: LoginRequest): AuthSessionResponse

    @POST("auth/google")
    suspend fun google(@Body body: GoogleAuthRequest): AuthSessionResponse

    @POST("auth/apple")
    suspend fun apple(@Body body: AppleAuthRequest): AuthSessionResponse

    @POST("auth/oauth/complete-signup")
    suspend fun oauthCompleteSignup(@Body body: OAuthCompleteSignupRequest): AuthSessionResponse

    @POST("auth/oauth/link/send-code")
    suspend fun oauthLinkSendCode(@Body body: OAuthLinkSendCodeRequest): GenericMessageResponse

    @POST("auth/oauth/link")
    suspend fun oauthLink(@Body body: OAuthLinkConfirmRequest): AuthSessionResponse

    @POST("auth/oauth/unlink")
    suspend fun oauthUnlink(@Body body: OAuthUnlinkRequest): AuthSessionResponse

    @POST("auth/register")
    suspend fun register(@Body body: RegisterRequest): AuthSessionResponse

    @POST("auth/refresh")
    suspend fun refresh(@Body body: RefreshRequest): AuthSessionResponse

    @POST("auth/logout")
    suspend fun logout(@Body body: LogoutRequest): GenericMessageResponse

    @GET("auth/me")
    suspend fun me(): UserDto

    @PATCH("auth/me")
    suspend fun patchMe(@Body body: UpdateProfileRequest): UserDto

    @POST("auth/email/confirm")
    suspend fun confirmEmailChange(@Body body: ConfirmEmailChangeRequest): AuthSessionResponse

    @PATCH("auth/password")
    suspend fun changePassword(@Body body: ChangePasswordBody): ChangePasswordResponse

    @POST("auth/forgot-password")
    suspend fun forgotPassword(@Body body: ForgotPasswordRequest): GenericMessageResponse

    @POST("auth/verify-reset-code")
    suspend fun verifyResetCode(@Body body: VerifyResetCodeRequest): GenericMessageResponse

    @POST("auth/reset-password")
    suspend fun resetPassword(@Body body: ResetPasswordRequest): GenericMessageResponse
}
