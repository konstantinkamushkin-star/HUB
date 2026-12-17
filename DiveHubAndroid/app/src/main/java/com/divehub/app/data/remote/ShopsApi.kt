package com.divehub.app.data.remote

import com.divehub.app.data.remote.dto.CreateShopRequestDto
import com.divehub.app.data.remote.dto.ShopCommerceListEnvelope
import com.divehub.app.data.remote.dto.ShopCommerceOneEnvelope
import com.divehub.app.data.remote.dto.ShopDeleteResponseDto
import com.divehub.app.data.remote.dto.ShopDetailResponseDto
import com.divehub.app.data.remote.dto.ShopListResponseDto
import com.divehub.app.data.remote.dto.ShopOrderRemoteDto
import com.divehub.app.data.remote.dto.ShopProductRemoteDto
import com.divehub.app.data.remote.dto.UpdateShopRequestDto
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

interface ShopsApi {
    /** Admin list — same as iOS `GET /api/v1/shops`. */
    @GET("v1/shops")
    suspend fun listShops(): ShopListResponseDto

    @GET("v1/shops/{id}")
    suspend fun getShop(@Path("id") id: String): ShopDetailResponseDto

    /** Same as iOS `POST /api/v1/shops`. */
    @POST("v1/shops")
    suspend fun createShop(@Body body: CreateShopRequestDto): ShopDetailResponseDto

    /** Same as iOS `PUT /api/v1/shops/:id`. */
    @PUT("v1/shops/{id}")
    suspend fun updateShop(
        @Path("id") id: String,
        @Body body: UpdateShopRequestDto,
    ): ShopDetailResponseDto

    /** Same as iOS `DELETE /api/v1/shops/:id` (soft-delete). */
    @DELETE("v1/shops/{id}")
    suspend fun deleteShop(@Path("id") id: String): ShopDeleteResponseDto

    @GET("v1/shops/{shopId}/products")
    suspend fun listShopProducts(@Path("shopId") shopId: String): ShopCommerceListEnvelope<ShopProductRemoteDto>

    @POST("v1/shops/{shopId}/products")
    suspend fun saveShopProduct(
        @Path("shopId") shopId: String,
        @Body body: ShopProductRemoteDto,
    ): ShopCommerceOneEnvelope<ShopProductRemoteDto>

    @GET("v1/shops/{shopId}/orders")
    suspend fun listShopOrders(@Path("shopId") shopId: String): ShopCommerceListEnvelope<ShopOrderRemoteDto>

    @POST("v1/shops/{shopId}/orders")
    suspend fun saveShopOrder(
        @Path("shopId") shopId: String,
        @Body body: ShopOrderRemoteDto,
    ): ShopCommerceOneEnvelope<ShopOrderRemoteDto>
}
