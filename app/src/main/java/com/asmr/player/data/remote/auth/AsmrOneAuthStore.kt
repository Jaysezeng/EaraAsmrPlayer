package com.asmr.player.data.remote.auth

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class AsmrOneAuthSnapshot(
    val token: String = "",
    val username: String = "",
    val group: String = "",
    val loggedInAtMs: Long? = null
) {
    val isLoggedIn: Boolean
        get() = token.isNotBlank()
}

@Singleton
class AsmrOneAuthStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _authState = MutableStateFlow(readSnapshot())
    val authState: StateFlow<AsmrOneAuthSnapshot> = _authState.asStateFlow()

    private fun readSnapshot(): AsmrOneAuthSnapshot {
        val token = prefs.getString(KEY_JWT_TOKEN, "").orEmpty().trim()
        val username = prefs.getString(KEY_USERNAME, "").orEmpty().trim()
        val group = prefs.getString(KEY_GROUP, "").orEmpty().trim()
        val loggedInAtMs = prefs.getLong(KEY_LOGGED_IN_AT_MS, -1L).takeIf { it > 0L }
        return AsmrOneAuthSnapshot(
            token = token,
            username = username,
            group = group,
            loggedInAtMs = loggedInAtMs
        )
    }

    fun saveSession(token: String, username: String, group: String = "") {
        val cleanToken = token.trim()
        val cleanUser = username.trim()
        val cleanGroup = group.trim()
        val now = System.currentTimeMillis()
        prefs.edit()
            .putString(KEY_JWT_TOKEN, cleanToken)
            .putString(KEY_USERNAME, cleanUser)
            .putString(KEY_GROUP, cleanGroup)
            .putLong(KEY_LOGGED_IN_AT_MS, now)
            .apply()
        _authState.value = AsmrOneAuthSnapshot(
            token = cleanToken,
            username = cleanUser,
            group = cleanGroup,
            loggedInAtMs = now
        )
    }

    fun updateProfile(username: String, group: String = "") {
        val current = readSnapshot()
        if (!current.isLoggedIn) return
        val cleanUser = username.trim().ifBlank { current.username }
        val cleanGroup = group.trim().ifBlank { current.group }
        prefs.edit()
            .putString(KEY_USERNAME, cleanUser)
            .putString(KEY_GROUP, cleanGroup)
            .apply()
        _authState.value = current.copy(username = cleanUser, group = cleanGroup)
    }

    fun getToken(): String = _authState.value.token
    fun getUsername(): String = _authState.value.username
    fun isLoggedIn(): Boolean = _authState.value.isLoggedIn

    fun clear() {
        prefs.edit().clear().apply()
        _authState.value = AsmrOneAuthSnapshot()
    }

    companion object {
        private const val PREFS_NAME = "asmr_one_auth"
        private const val KEY_JWT_TOKEN = "jwt_token"
        private const val KEY_USERNAME = "username"
        private const val KEY_GROUP = "group"
        private const val KEY_LOGGED_IN_AT_MS = "logged_in_at_ms"
    }
}
