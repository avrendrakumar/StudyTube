package com.example.data.prefs

import android.content.Context
import android.content.SharedPreferences
import com.example.BuildConfig
import com.example.data.model.ThemeMode
import com.example.data.model.UserAccount
import com.example.data.model.VideoDurationFilter

class StudyTubePreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Reads YouTube Data API v3 key strictly from internal BuildConfig.
     * Never exposed to or editable by end users.
     */
    fun getInternalApiKey(): String {
        val buildConfigKey = BuildConfig.YOUTUBE_API_KEY.trim()
        return if (buildConfigKey.isNotEmpty() && buildConfigKey != PLACEHOLDER_API_KEY) {
            buildConfigKey
        } else {
            ""
        }
    }

    /**
     * Reads the Android OAuth 2.0 Client ID from internal BuildConfig.
     * Never exposed to or editable by end users.
     */
    fun getInternalOAuthClientId(): String = BuildConfig.ANDROID_OAUTH_CLIENT_ID.trim()

    fun getThemeMode(): ThemeMode =
        ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.key))

    fun saveThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.key).apply()
    }

    fun getDurationFilter(): VideoDurationFilter =
        VideoDurationFilter.fromApiValue(prefs.getString(KEY_DURATION_FILTER, VideoDurationFilter.MEDIUM.apiValue))

    fun saveDurationFilter(filter: VideoDurationFilter) {
        prefs.edit().putString(KEY_DURATION_FILTER, filter.apiValue).apply()
    }

    fun getRecentSearches(): List<String> {
        val raw = prefs.getString(KEY_RECENT_SEARCHES, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(SEARCH_DELIMITER).filter { it.isNotBlank() }
    }

    fun addRecentSearch(query: String) {
        val cleaned = query.trim().replace(SEARCH_DELIMITER, " ")
        if (cleaned.isBlank()) return
        val updated = buildList {
            add(cleaned)
            addAll(getRecentSearches().filterNot { it.equals(cleaned, ignoreCase = true) })
        }.take(8)
        prefs.edit().putString(KEY_RECENT_SEARCHES, updated.joinToString(SEARCH_DELIMITER)).apply()
    }

    fun clearRecentSearches() {
        prefs.edit().remove(KEY_RECENT_SEARCHES).apply()
    }

    fun getAccessToken(): String? =
        prefs.getString(KEY_ACCESS_TOKEN, null)?.takeIf { it.isNotBlank() }

    fun getRefreshToken(): String? =
        prefs.getString(KEY_REFRESH_TOKEN, null)?.takeIf { it.isNotBlank() }

    fun saveOAuthSession(
        accessToken: String,
        refreshToken: String?,
        account: UserAccount,
    ) {
        prefs.edit()
            .putString(KEY_ACCESS_TOKEN, accessToken)
            .apply {
                if (!refreshToken.isNullOrBlank()) {
                    putString(KEY_REFRESH_TOKEN, refreshToken)
                }
            }
            .putString(KEY_ACCOUNT_NAME, account.name)
            .putString(KEY_ACCOUNT_EMAIL, account.email)
            .putString(KEY_ACCOUNT_AVATAR, account.avatarUrl)
            .putString(KEY_CHANNEL_ID, account.channelId)
            .putString(KEY_CHANNEL_HANDLE, account.channelHandle)
            .putString(KEY_SUBSCRIBER_COUNT, account.subscriberCount)
            .apply()
    }

    fun updateAccessToken(accessToken: String) {
        prefs.edit().putString(KEY_ACCESS_TOKEN, accessToken).apply()
    }

    fun getSavedAccount(): UserAccount? {
        if (getAccessToken().isNullOrBlank()) return null
        val name = prefs.getString(KEY_ACCOUNT_NAME, null) ?: return null
        val email = prefs.getString(KEY_ACCOUNT_EMAIL, "").orEmpty()
        return UserAccount(
            name = name,
            email = email,
            avatarUrl = prefs.getString(KEY_ACCOUNT_AVATAR, null),
            channelId = prefs.getString(KEY_CHANNEL_ID, null),
            channelHandle = prefs.getString(KEY_CHANNEL_HANDLE, null),
            subscriberCount = prefs.getString(KEY_SUBSCRIBER_COUNT, null),
        )
    }

    fun clearOAuthSession() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_ACCOUNT_NAME)
            .remove(KEY_ACCOUNT_EMAIL)
            .remove(KEY_ACCOUNT_AVATAR)
            .remove(KEY_CHANNEL_ID)
            .remove(KEY_CHANNEL_HANDLE)
            .remove(KEY_SUBSCRIBER_COUNT)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "studytube_preferences"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_DURATION_FILTER = "duration_filter"
        private const val KEY_RECENT_SEARCHES = "recent_searches"
        private const val KEY_ACCESS_TOKEN = "oauth_access_token"
        private const val KEY_REFRESH_TOKEN = "oauth_refresh_token"
        private const val KEY_ACCOUNT_NAME = "account_name"
        private const val KEY_ACCOUNT_EMAIL = "account_email"
        private const val KEY_ACCOUNT_AVATAR = "account_avatar"
        private const val KEY_CHANNEL_ID = "channel_id"
        private const val KEY_CHANNEL_HANDLE = "channel_handle"
        private const val KEY_SUBSCRIBER_COUNT = "subscriber_count"
        private const val SEARCH_DELIMITER = "\u001F"
        private const val PLACEHOLDER_API_KEY = "YOUR_YOUTUBE_API_KEY"
    }
}
