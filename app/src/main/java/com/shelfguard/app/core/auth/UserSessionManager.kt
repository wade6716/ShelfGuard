package com.shelfguard.app.core.auth

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class UserSession(
    val isLoggedIn: Boolean = false,
    val storeId: String = "DEFAULT_STORE",
    val storeCode: String = "DEFAULT",
    val storeName: String = "鲜盾演示体验店",
    val userId: String = "DEFAULT_USER",
    val username: String = "admin",
    val displayName: String = "体验用户",
    val role: String = "ADMIN",
    val sessionToken: String = ""
)

@Singleton
class UserSessionManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val prefs = context.getSharedPreferences("shelfguard_user_session", Context.MODE_PRIVATE)

    private val _sessionFlow = MutableStateFlow(loadSessionFromPrefs())
    val sessionFlow: StateFlow<UserSession> = _sessionFlow.asStateFlow()

    private fun loadSessionFromPrefs(): UserSession {
        val isLoggedIn = prefs.getBoolean("is_logged_in", false)
        return UserSession(
            isLoggedIn = isLoggedIn,
            storeId = prefs.getString("store_id", "DEFAULT_STORE") ?: "DEFAULT_STORE",
            storeCode = prefs.getString("store_code", "DEFAULT") ?: "DEFAULT",
            storeName = prefs.getString("store_name", "鲜盾演示体验店") ?: "鲜盾演示体验店",
            userId = prefs.getString("user_id", "DEFAULT_USER") ?: "DEFAULT_USER",
            username = prefs.getString("username", "admin") ?: "admin",
            displayName = prefs.getString("display_name", "体验用户") ?: "体验用户",
            role = prefs.getString("role", "ADMIN") ?: "ADMIN",
            sessionToken = prefs.getString("session_token", "") ?: ""
        )
    }

    fun getSession(): UserSession = _sessionFlow.value

    fun getStoreId(): String = _sessionFlow.value.storeId

    fun getUserId(): String = _sessionFlow.value.userId

    fun getSessionToken(): String = _sessionFlow.value.sessionToken

    fun isLoggedIn(): Boolean = _sessionFlow.value.isLoggedIn

    fun isAdminOrGuest(): Boolean {
        val session = _sessionFlow.value
        return !session.isLoggedIn || session.role.equals("ADMIN", ignoreCase = true)
    }

    fun saveSession(
        storeId: String,
        storeCode: String,
        storeName: String,
        userId: String,
        username: String,
        displayName: String,
        role: String,
        sessionToken: String = ""
    ) {
        prefs.edit()
            .putBoolean("is_logged_in", true)
            .putString("store_id", storeId)
            .putString("store_code", storeCode)
            .putString("store_name", storeName)
            .putString("user_id", userId)
            .putString("username", username)
            .putString("display_name", displayName)
            .putString("role", role)
            .putString("session_token", sessionToken)
            .apply()

        _sessionFlow.value = UserSession(
            isLoggedIn = true,
            storeId = storeId,
            storeCode = storeCode,
            storeName = storeName,
            userId = userId,
            username = username,
            displayName = displayName,
            role = role,
            sessionToken = sessionToken
        )
    }

    fun clearSession() {
        prefs.edit()
            .putBoolean("is_logged_in", false)
            .putString("store_id", "DEFAULT_STORE")
            .putString("store_code", "DEFAULT")
            .putString("store_name", "鲜盾演示体验店")
            .putString("user_id", "DEFAULT_USER")
            .putString("username", "admin")
            .putString("display_name", "体验用户")
            .putString("role", "ADMIN")
            .putString("session_token", "")
            .apply()

        _sessionFlow.value = UserSession(isLoggedIn = false)
    }
}
