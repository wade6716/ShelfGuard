package com.shelfguard.app.data.remote

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.shelfguard.app.core.config.SupabaseConfig
import com.shelfguard.app.data.local.entity.ProductEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

sealed interface ProductLookupResult {
    data class FullProduct(val product: ProductEntity) : ProductLookupResult
    data class NameOnly(val name: String) : ProductLookupResult
    data object NotFound : ProductLookupResult
}

@Singleton
class BarcodeLookupApi @Inject constructor(
    @Named("fastLookup") private val okHttpClient: OkHttpClient,
    private val gson: Gson
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    /**
     * Looks up unknown barcode within a strict 1200ms budget:
     * 1. Query Supabase `rpc_lookup_product` (current store first, then DEFAULT_STORE seed catalog).
     * 2. Fallback to OpenFoodFacts for international products.
     */
    suspend fun lookupProduct(
        barcode: String,
        storeId: String = "DEFAULT_STORE",
        sessionToken: String = "",
        supabaseUrl: String = SupabaseConfig.DEFAULT_URL,
        supabaseKey: String = SupabaseConfig.DEFAULT_KEY
    ): ProductLookupResult = withContext(Dispatchers.IO) {
        withTimeoutOrNull(1200) {
            val supabaseDto = tryLookupSupabaseRpc(barcode, sessionToken, supabaseUrl, supabaseKey)
            if (supabaseDto != null) {
                val product = supabaseDto.toProductEntity(
                    existingImagePath = null,
                    overrideStoreId = storeId,
                    syncStatus = 0
                )
                return@withTimeoutOrNull ProductLookupResult.FullProduct(product)
            }

            val productName = tryLookupOpenFoodFacts(barcode)
            if (!productName.isNullOrBlank()) {
                ProductLookupResult.NameOnly(productName)
            } else {
                ProductLookupResult.NotFound
            }
        } ?: ProductLookupResult.NotFound
    }

    private fun tryLookupSupabaseRpc(
        barcode: String,
        sessionToken: String,
        supabaseUrl: String,
        supabaseKey: String
    ): CloudProductDto? {
        if (supabaseUrl.isBlank() || supabaseKey.isBlank()) return null
        return try {
            val url = "$supabaseUrl/rest/v1/rpc/rpc_lookup_product"
            val payload = mapOf(
                "p_barcode" to barcode,
                "p_session_token" to sessionToken.ifBlank { null }
            )
            val body = gson.toJson(payload).toRequestBody(jsonMediaType)
            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", supabaseKey)
                .addHeader("Authorization", "Bearer $supabaseKey")
                .post(body)
                .build()

            val response = okHttpClient.newCall(request).execute()
            if (!response.isSuccessful) return null
            val responseBody = response.body?.string() ?: return null
            val type = object : TypeToken<List<CloudProductDto>>() {}.type
            val list = gson.fromJson<List<CloudProductDto>>(responseBody, type)
            list?.firstOrNull()
        } catch (_: Exception) {
            null
        }
    }

    private fun tryLookupOpenFoodFacts(barcode: String): String? {
        return try {
            val url = "https://world.openfoodfacts.org/api/v2/product/$barcode.json"
            val request = Request.Builder().url(url).build()
            val response = okHttpClient.newCall(request).execute()
            if (!response.isSuccessful) return null
            val body = response.body?.string() ?: return null
            val json = JSONObject(body)
            if (json.optInt("status") == 1) {
                val product = json.optJSONObject("product")
                product?.optString("product_name")?.takeIf { it.isNotBlank() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }
}
