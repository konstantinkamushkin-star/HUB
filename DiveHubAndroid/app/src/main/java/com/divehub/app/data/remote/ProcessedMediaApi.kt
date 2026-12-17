package com.divehub.app.data.remote

import com.divehub.app.data.remote.dto.ProcessedMediaDto
import com.divehub.app.data.remote.dto.RegisterProcessedMediaRequest
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface ProcessedMediaApi {
    @GET("processed-media")
    suspend fun list(@Query("limit") limit: Int = 60): List<ProcessedMediaDto>

    @POST("processed-media")
    suspend fun register(@Body body: RegisterProcessedMediaRequest): ProcessedMediaDto

    @DELETE("processed-media/{id}")
    suspend fun delete(@Path("id") id: String): ResponseBody
}
