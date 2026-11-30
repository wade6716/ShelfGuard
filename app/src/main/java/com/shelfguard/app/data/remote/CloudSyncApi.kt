package com.shelfguard.app.data.remote

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CloudSyncApi @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val gson: Gson
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun pushProducts(
        supabaseUrl: String,
        supabaseKey: String,
        sessionToken: String,
        products: List<CloudProductDto>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (products.isEmpty()) return@withContext Result.success(Unit)
        if (supabaseUrl.isBlank() || supabaseKey.isBlank() || sessionToken.isBlank()) {
            return@withContext Result.failure(Exception("请先登录账号"))
        }
        try {
            val url = "$supabaseUrl/rest/v1/rpc/rpc_upsert_products"
            val payload = mapOf(
                "p_session_token" to sessionToken,
                "p_products" to products
            )
            val body = gson.toJson(payload).toRequestBody(jsonMediaType)
            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", supabaseKey)
                .addHeader("Authorization", "Bearer $supabaseKey")
                .post(body)
                .build()

            val response = okHttpClient.newCall(request).execute()
            val responseBody = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                return@withContext Result.failure(Exception("云端同步失败，请稍后重试"))
            }
            val jsonObj = try { gson.fromJson(responseBody, JsonObject::class.java) } catch (_: Exception) { null }
            val success = jsonObj?.get("success")?.asBoolean ?: true
            if (success) {
                Result.success(Unit)
            } else {
                Result.failure(Exception(jsonObj?.get("message")?.asString ?: "上传商品失败"))
            }
        } catch (_: Exception) {
            Result.failure(Exception("网络连接失败，请检查网络后重试"))
        }
    }

    suspend fun deleteProduct(
        supabaseUrl: String,
        supabaseKey: String,
        sessionToken: String,
        barcode: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (supabaseUrl.isBlank() || supabaseKey.isBlank() || sessionToken.isBlank()) {
            return@withContext Result.failure(Exception("请先登录账号"))
        }
        try {
            val url = "$supabaseUrl/rest/v1/rpc/rpc_delete_product"
            val payload = mapOf(
                "p_session_token" to sessionToken,
                "p_barcode" to barcode
            )
            val body = gson.toJson(payload).toRequestBody(jsonMediaType)
            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", supabaseKey)
                .addHeader("Authorization", "Bearer $supabaseKey")
                .post(body)
                .build()

            val response = okHttpClient.newCall(request).execute()
            response.use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(Exception("云端同步失败，请稍后重试"))
                }
            }
            Result.success(Unit)
        } catch (_: Exception) {
            Result.failure(Exception("网络连接失败，请检查网络后重试"))
        }
    }

    suspend fun pullProducts(
        supabaseUrl: String,
        supabaseKey: String,
        sessionToken: String,
        sinceTimestamp: Long
    ): Result<List<CloudProductDto>> = withContext(Dispatchers.IO) {
        if (supabaseUrl.isBlank() || supabaseKey.isBlank() || sessionToken.isBlank()) {
            return@withContext Result.success(emptyList())
        }
        try {
            val url = "$supabaseUrl/rest/v1/rpc/rpc_pull_products"
            val payload = mapOf(
                "p_session_token" to sessionToken,
                "p_since_timestamp" to sinceTimestamp
            )
            val body = gson.toJson(payload).toRequestBody(jsonMediaType)
            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", supabaseKey)
                .addHeader("Authorization", "Bearer $supabaseKey")
                .post(body)
                .build()

            val response = okHttpClient.newCall(request).execute()
            val responseBody = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                return@withContext Result.failure(Exception("云端同步失败，请稍后重试"))
            }
            val type = object : TypeToken<List<CloudProductDto>>() {}.type
            val list: List<CloudProductDto> = gson.fromJson(responseBody, type) ?: emptyList()
            Result.success(list)
        } catch (_: Exception) {
            Result.failure(Exception("网络连接失败，请检查网络后重试"))
        }
    }
}
