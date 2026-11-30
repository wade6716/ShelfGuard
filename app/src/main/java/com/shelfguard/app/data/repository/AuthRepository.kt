package com.shelfguard.app.data.repository

import android.content.Context
import com.shelfguard.app.core.auth.UserSessionManager
import com.shelfguard.app.core.config.SupabaseConfig
import com.shelfguard.app.data.remote.AuthApi
import com.shelfguard.app.data.remote.AuthResponse
import com.shelfguard.app.data.sync.CloudSyncWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authApi: AuthApi,
    private val userSessionManager: UserSessionManager,
    private val shelfRepository: ShelfRepository
) {
    private fun getSupabaseCredentials(): Pair<String, String>? {
        if (!SupabaseConfig.isConfigured) return null
        return Pair(SupabaseConfig.DEFAULT_URL, SupabaseConfig.DEFAULT_KEY)
    }

    suspend fun registerStore(
        storeCode: String,
        storeName: String,
        username: String,
        password: String,
        displayName: String
    ): Result<AuthResponse> {
        val (url, key) = getSupabaseCredentials()
            ?: return Result.failure(Exception("当前安装包未配置云端服务，请使用单机模式或参考文档自部署 Supabase"))
        val wasGuest = !userSessionManager.isLoggedIn()
        val result = authApi.registerStore(
            supabaseUrl = url,
            supabaseKey = key,
            storeCode = storeCode,
            storeName = storeName,
            username = username,
            password = password,
            displayName = displayName
        )

        result.onSuccess { resp ->
            userSessionManager.saveSession(
                storeId = resp.storeId ?: "DEFAULT_STORE",
                storeCode = resp.storeCode ?: storeCode.uppercase(),
                storeName = resp.storeName ?: storeName,
                userId = resp.userId ?: "DEFAULT_USER",
                username = resp.username ?: username,
                displayName = resp.displayName ?: displayName,
                role = resp.role ?: "ADMIN",
                sessionToken = resp.sessionToken ?: ""
            )
            if (wasGuest) {
                shelfRepository.migrateGuestDataToCurrentSession()
            }
            CloudSyncWorker.triggerImmediate(context)
        }
        return result
    }

    suspend fun joinStore(
        storeCode: String,
        username: String,
        password: String,
        displayName: String
    ): Result<AuthResponse> {
        val (url, key) = getSupabaseCredentials()
            ?: return Result.failure(Exception("当前安装包未配置云端服务，请使用单机模式或参考文档自部署 Supabase"))
        val wasGuest = !userSessionManager.isLoggedIn()
        val result = authApi.joinStore(
            supabaseUrl = url,
            supabaseKey = key,
            storeCode = storeCode,
            username = username,
            password = password,
            displayName = displayName
        )

        result.onSuccess { resp ->
            userSessionManager.saveSession(
                storeId = resp.storeId ?: "DEFAULT_STORE",
                storeCode = resp.storeCode ?: storeCode.uppercase(),
                storeName = resp.storeName ?: "我的门店",
                userId = resp.userId ?: "DEFAULT_USER",
                username = resp.username ?: username,
                displayName = resp.displayName ?: displayName,
                role = resp.role ?: "STAFF",
                sessionToken = resp.sessionToken ?: ""
            )
            if (wasGuest) {
                shelfRepository.migrateGuestDataToCurrentSession()
            }
            CloudSyncWorker.triggerImmediate(context)
        }
        return result
    }

    suspend fun login(
        storeCode: String,
        username: String,
        password: String
    ): Result<AuthResponse> {
        val (url, key) = getSupabaseCredentials()
            ?: return Result.failure(Exception("当前安装包未配置云端服务，请使用单机模式或参考文档自部署 Supabase"))
        val wasGuest = !userSessionManager.isLoggedIn()
        val result = authApi.login(
            supabaseUrl = url,
            supabaseKey = key,
            storeCode = storeCode,
            username = username,
            password = password
        )

        result.onSuccess { resp ->
            userSessionManager.saveSession(
                storeId = resp.storeId ?: "DEFAULT_STORE",
                storeCode = resp.storeCode ?: storeCode.uppercase(),
                storeName = resp.storeName ?: "我的门店",
                userId = resp.userId ?: "DEFAULT_USER",
                username = resp.username ?: username,
                displayName = resp.displayName ?: username,
                role = resp.role ?: "STAFF",
                sessionToken = resp.sessionToken ?: ""
            )
            if (wasGuest) {
                shelfRepository.migrateGuestDataToCurrentSession()
            }
            CloudSyncWorker.triggerImmediate(context)
        }
        return result
    }

    fun useGuestMode() {
        userSessionManager.clearSession()
    }

    fun logout() {
        userSessionManager.clearSession()
    }
}
