package com.asmr.player.ui.asmrone

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.asmr.player.data.remote.asmrone.AsmrOneAccountClient
import com.asmr.player.data.remote.auth.AsmrOneAuthStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AsmrOneLoginUiState(
    val isLoading: Boolean = false,
    val isVerifying: Boolean = false,
    val message: String = "",
    val isError: Boolean = false,
    val isLoggedIn: Boolean = false,
    val username: String = "",
    val group: String = "",
    val token: String = "",
    val loggedInAtMs: Long? = null,
    val activeSiteName: String = "asmr-200"
)

@HiltViewModel
class AsmrOneLoginViewModel @Inject constructor(
    private val accountClient: AsmrOneAccountClient,
    private val authStore: AsmrOneAuthStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(snapshot())
    val uiState: StateFlow<AsmrOneLoginUiState> = _uiState.asStateFlow()

    init {
        refreshSiteName()
        viewModelScope.launch {
            authStore.authState.collect { auth ->
                val current = _uiState.value
                _uiState.value = current.copy(
                    isLoggedIn = auth.isLoggedIn,
                    username = auth.username,
                    group = auth.group,
                    token = auth.token,
                    loggedInAtMs = auth.loggedInAtMs
                )
            }
        }
    }

    private fun snapshot(
        message: String = "",
        isError: Boolean = false,
        isLoading: Boolean = false,
        isVerifying: Boolean = false,
        activeSiteName: String = "asmr-200"
    ): AsmrOneLoginUiState {
        val auth = authStore.authState.value
        return AsmrOneLoginUiState(
            isLoading = isLoading,
            isVerifying = isVerifying,
            message = message,
            isError = isError,
            isLoggedIn = auth.isLoggedIn,
            username = auth.username,
            group = auth.group,
            token = auth.token,
            loggedInAtMs = auth.loggedInAtMs,
            activeSiteName = activeSiteName
        )
    }

    fun refreshSiteName() {
        viewModelScope.launch {
            val siteName = runCatching { accountClient.activeSiteDisplayName() }.getOrDefault("asmr-200")
            _uiState.value = _uiState.value.copy(activeSiteName = siteName)
        }
    }

    fun login(username: String, password: String) {
        viewModelScope.launch {
            val siteName = _uiState.value.activeSiteName
            _uiState.value = snapshot(isLoading = true, activeSiteName = siteName)
            val result = runCatching { accountClient.login(username, password) }
            result.onSuccess { loginResult ->
                _uiState.value = snapshot(
                    message = "登录成功，欢迎回来 ${loginResult.user.name}",
                    isError = false,
                    activeSiteName = siteName
                )
            }.onFailure { err ->
                _uiState.value = snapshot(
                    message = err.message.orEmpty().ifBlank { "登录失败，请检查账号密码或网络" },
                    isError = true,
                    activeSiteName = siteName
                )
            }
        }
    }

    fun verifySession() {
        viewModelScope.launch {
            val siteName = _uiState.value.activeSiteName
            _uiState.value = snapshot(isVerifying = true, activeSiteName = siteName)
            val result = runCatching { accountClient.verifySession() }
            result.onSuccess { profile ->
                _uiState.value = snapshot(
                    message = "登录状态有效（${profile.name}）",
                    isError = false,
                    activeSiteName = siteName
                )
            }.onFailure { err ->
                _uiState.value = snapshot(
                    message = err.message.orEmpty().ifBlank { "登录状态校验失败" },
                    isError = true,
                    activeSiteName = siteName
                )
            }
        }
    }

    fun logout() {
        val siteName = _uiState.value.activeSiteName
        authStore.clear()
        _uiState.value = snapshot(
            message = "已退出 asmr.one 账号",
            isError = false,
            activeSiteName = siteName
        )
    }
}
