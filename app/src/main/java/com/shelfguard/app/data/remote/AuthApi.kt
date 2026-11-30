package com.shelfguard.app.data.remote

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

data class AuthResponse(
    @SerializedName("success") val success: Boolean,
    @SerializedName("message") val message: String? = null,
    @SerializedName("store_id") val storeId: String? = null,
    @SerializedName("store_code") val storeCode: String? = null,
    @SerializedName("store_name") val storeName: String? = null,
    @SerializedName("user_id") val userId: String? = null,
    @SerializedName("username") val username: String? = null,
    @SerializedName("display_name") val displayName: String? = null,
    @SerializedName("role") val role: String? = null,
    @SerializedName("session_token") val sessionToken: String? = null
)

@Singleton
class AuthApi @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val gson: Gson
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun registerStore(
        supabaseUrl: String,
        supabaseKey: String,
        storeCode: String,
        storeName: String,
        username: String,
        password: String,
        displayName: String
    ): Result<AuthResponse> = withContext(Dispatchers.IO) {
        postAuthRpc(
            url = "$supabaseUrl/rest/v1/rpc/app_register_store",
            supabaseKey = supabaseKey,
            payload = mapOf(
                "p_store_code" to storeCode.trim().uppercase(),
                "p_store_name" to storeName.trim(),
                "p_username" to username.trim(),
                "p_password" to password,
                "p_display_name" to displayName.trim()
            ),
            defaultError = "创建门店失败"
        )
    }

    suspend fun joinStore(
        supabaseUrl: String,
        supabaseKey: String,
        storeCode: String,
        username: String,
        password: String,
        displayName: String
    ): Result<AuthResponse> = withContext(Dispatchers.IO) {
        postAuthRpc(
            url = "$supabaseUrl/rest/v1/rpc/app_join_store",
            supabaseKey = supabaseKey,
            payload = mapOf(
                "p_store_code" to storeCode.trim().uppercase(),
                "p_username" to username.trim(),
                "p_password" to password,
                "p_display_name" to displayName.trim()
            ),
            defaultError = "加入门店失败"
        )
    }

    suspend fun login(
        supabaseUrl: String,
        supabaseKey: String,
        storeCode: String,
        username: String,
        password: String
    ): Result<AuthResponse> = withContext(Dispatchers.IO) {
        postAuthRpc(
            url = "$supabaseUrl/rest/v1/rpc/app_login",
            supabaseKey = supabaseKey,
            payload = mapOf(
                "p_store_code" to storeCode.trim().uppercase(),
                "p_username" to username.trim(),
                "p_password" to password
            ),
            defaultError = "登录验证失败"
        )
    }

    private fun postAuthRpc(
        url: String,
        supabaseKey: String,
        payload: Map<String, String>,
        defaultError: String
    ): Result<AuthResponse> {
        return try {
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
                return Result.failure(Exception("$defaultError (HTTP ${response.code}): $responseBody"))
            }

            val authResp = gson.fromJson(responseBody, AuthResponse::class.java)
            if (authResp != null && authResp.success) {
                Result.success(authResp)
            } else {
                Result.failure(Exception(authResp?.message ?: defaultError))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
