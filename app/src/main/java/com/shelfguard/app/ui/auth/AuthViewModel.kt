package com.shelfguard.app.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shelfguard.app.core.auth.UserSession
import com.shelfguard.app.core.auth.UserSessionManager
import com.shelfguard.app.data.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class AuthMode(val title: String) {
    LOGIN("员工登录"),
    JOIN_STORE("加入门店"),
    REGISTER_STORE("创建新店")
}

data class AuthUiState(
    val authMode: AuthMode = AuthMode.LOGIN,
    val storeCode: String = "",
    val storeName: String = "",
    val username: String = "",
    val password: String = "",
    val displayName: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val userSessionManager: UserSessionManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AuthUiState(
            storeCode = if (userSessionManager.getSession().storeCode != "DEFAULT") {
                userSessionManager.getSession().storeCode
            } else ""
        )
    )
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    val currentSession: StateFlow<UserSession> = userSessionManager.sessionFlow

    fun setAuthMode(mode: AuthMode) {
        _uiState.update { it.copy(authMode = mode, errorMessage = null, successMessage = null) }
    }

    fun onStoreCodeChange(value: String) {
        _uiState.update { it.copy(storeCode = value.uppercase().trim(), errorMessage = null) }
    }

    fun onStoreNameChange(value: String) {
        _uiState.update { it.copy(storeName = value, errorMessage = null) }
    }

    fun onUsernameChange(value: String) {
        _uiState.update { it.copy(username = value.trim(), errorMessage = null) }
    }

    fun onPasswordChange(value: String) {
        _uiState.update { it.copy(password = value, errorMessage = null) }
    }

    fun onDisplayNameChange(value: String) {
        _uiState.update { it.copy(displayName = value, errorMessage = null) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun submit(onSuccess: () -> Unit) {
        val state = _uiState.value

        if (state.storeCode.isBlank()) {
            _uiState.update { it.copy(errorMessage = "请输入门店码") }
            return
        }
        if (state.username.isBlank()) {
            _uiState.update { it.copy(errorMessage = "请输入工号/账号") }
            return
        }
        if (state.password.isBlank()) {
            _uiState.update { it.copy(errorMessage = "请输入密码") }
            return
        }

        when (state.authMode) {
            AuthMode.LOGIN -> {
                _uiState.update { it.copy(isLoading = true, errorMessage = null) }
                viewModelScope.launch {
                    val result = authRepository.login(state.storeCode, state.username, state.password)
                    _uiState.update { it.copy(isLoading = false) }
                    result.onSuccess {
                        onSuccess()
                    }.onFailure { err ->
                        _uiState.update { it.copy(errorMessage = err.message ?: "登录验证失败") }
                    }
                }
            }
            AuthMode.JOIN_STORE -> {
                if (state.displayName.isBlank()) {
                    _uiState.update { it.copy(errorMessage = "请输入员工姓名/昵称") }
                    return
                }
                _uiState.update { it.copy(isLoading = true, errorMessage = null) }
                viewModelScope.launch {
                    val result = authRepository.joinStore(
                        storeCode = state.storeCode,
                        username = state.username,
                        password = state.password,
                        displayName = state.displayName
                    )
                    _uiState.update { it.copy(isLoading = false) }
                    result.onSuccess {
                        onSuccess()
                    }.onFailure { err ->
                        _uiState.update { it.copy(errorMessage = err.message ?: "加入门店失败") }
                    }
                }
            }
            AuthMode.REGISTER_STORE -> {
                if (state.storeName.isBlank()) {
                    _uiState.update { it.copy(errorMessage = "请输入门店名称") }
                    return
                }
                val adminName = if (state.displayName.isNotBlank()) state.displayName else state.username
                _uiState.update { it.copy(isLoading = true, errorMessage = null) }
                viewModelScope.launch {
                    val result = authRepository.registerStore(
                        storeCode = state.storeCode,
                        storeName = state.storeName,
                        username = state.username,
                        password = state.password,
                        displayName = adminName
                    )
                    _uiState.update { it.copy(isLoading = false) }
                    result.onSuccess {
                        onSuccess()
                    }.onFailure { err ->
                        _uiState.update { it.copy(errorMessage = err.message ?: "创建门店失败") }
                    }
                }
            }
        }
    }

    fun useGuestMode(onSuccess: () -> Unit) {
        authRepository.useGuestMode()
        onSuccess()
    }

    fun logout() {
        authRepository.logout()
    }
}
