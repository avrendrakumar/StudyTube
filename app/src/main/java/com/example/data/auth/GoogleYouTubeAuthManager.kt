package com.example.data.auth

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.activity.result.IntentSenderRequest
import com.example.data.api.GoogleAuthApiService
import com.example.data.api.YouTubeApiService
import com.example.data.model.UserAccount
import com.example.data.prefs.StudyTubePreferences
import com.example.util.Formatters
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom

sealed class AuthLaunchOutcome {
    data class ImmediateToken(val accessToken: String) : AuthLaunchOutcome()
    data class NeedsResolution(val intentSenderRequest: IntentSenderRequest) : AuthLaunchOutcome()
    data object BrowserFlowLaunched : AuthLaunchOutcome()
    data class Failure(val message: String) : AuthLaunchOutcome()
}

class GoogleYouTubeAuthManager(
    private val preferences: StudyTubePreferences,
    private val authApi: GoogleAuthApiService,
    private val youTubeApi: YouTubeApiService,
) {
    private var pendingPkceVerifier: String? = null
    private var pendingOAuthState: String? = null

    fun startYouTubeSignIn(
        activity: Activity,
        onOutcome: (AuthLaunchOutcome) -> Unit,
    ) {
        val internalClientId = preferences.getInternalOAuthClientId()
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(YOUTUBE_SCOPES.map { Scope(it) })
            .build()

        Identity.getAuthorizationClient(activity)
            .authorize(request)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    val pendingIntent = result.pendingIntent
                    if (pendingIntent != null) {
                        val senderRequest = IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                        onOutcome(AuthLaunchOutcome.NeedsResolution(senderRequest))
                    } else if (internalClientId.isNotBlank()) {
                        launchBrowserPkceFlow(activity, internalClientId, onOutcome)
                    } else {
                        onOutcome(AuthLaunchOutcome.Failure(GENERIC_SIGN_IN_ERROR))
                    }
                } else {
                    val token = result.accessToken
                    if (!token.isNullOrBlank()) {
                        onOutcome(AuthLaunchOutcome.ImmediateToken(token))
                    } else if (internalClientId.isNotBlank()) {
                        launchBrowserPkceFlow(activity, internalClientId, onOutcome)
                    } else {
                        onOutcome(AuthLaunchOutcome.Failure(GENERIC_SIGN_IN_ERROR))
                    }
                }
            }
            .addOnFailureListener {
                if (internalClientId.isNotBlank()) {
                    launchBrowserPkceFlow(activity, internalClientId, onOutcome)
                } else {
                    onOutcome(AuthLaunchOutcome.Failure(GENERIC_SIGN_IN_ERROR))
                }
            }
    }

    fun extractAuthorizationResult(activity: Activity, data: Intent?): Result<String> {
        return try {
            val result: AuthorizationResult =
                Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                Result.success(token)
            } else {
                Result.failure(IllegalStateException(GENERIC_SIGN_IN_ERROR))
            }
        } catch (_: Exception) {
            Result.failure(IllegalStateException(GENERIC_SIGN_IN_ERROR))
        }
    }

    private fun launchBrowserPkceFlow(
        activity: Activity,
        clientId: String,
        onOutcome: (AuthLaunchOutcome) -> Unit,
    ) {
        val verifier = generateRandomUrlSafeString(64)
        val state = generateRandomUrlSafeString(32)
        val challenge = sha256Base64Url(verifier)

        pendingPkceVerifier = verifier
        pendingOAuthState = state

        val authUri = Uri.Builder()
            .scheme("https")
            .authority("accounts.google.com")
            .path("/o/oauth2/v2/auth")
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", OAUTH_REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", YOUTUBE_SCOPES.joinToString(" "))
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("state", state)
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent")
            .build()

        val intent = Intent(Intent.ACTION_VIEW, authUri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        try {
            activity.startActivity(intent)
            onOutcome(AuthLaunchOutcome.BrowserFlowLaunched)
        } catch (_: Exception) {
            onOutcome(AuthLaunchOutcome.Failure(GENERIC_SIGN_IN_ERROR))
        }
    }

    suspend fun handleOAuthRedirect(uri: Uri): Result<UserAccount> = withContext(Dispatchers.IO) {
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            pendingPkceVerifier = null
            pendingOAuthState = null
            return@withContext Result.failure(IllegalStateException("Google Sign-In was cancelled."))
        }

        val returnedState = uri.getQueryParameter("state")
        val code = uri.getQueryParameter("code")
        val expectedState = pendingOAuthState
        val verifier = pendingPkceVerifier

        pendingPkceVerifier = null
        pendingOAuthState = null

        if (expectedState.isNullOrBlank() || returnedState != expectedState) {
            return@withContext Result.failure(IllegalStateException(GENERIC_SIGN_IN_ERROR))
        }
        if (code.isNullOrBlank() || verifier.isNullOrBlank()) {
            return@withContext Result.failure(IllegalStateException(GENERIC_SIGN_IN_ERROR))
        }

        val clientId = preferences.getInternalOAuthClientId()
        if (clientId.isBlank()) {
            return@withContext Result.failure(IllegalStateException(GENERIC_SIGN_IN_ERROR))
        }

        try {
            val tokenResponse = authApi.exchangeAuthorizationCode(
                code = code,
                clientId = clientId,
                redirectUri = OAUTH_REDIRECT_URI,
                codeVerifier = verifier,
            )
            val body = tokenResponse.body()
            val accessToken = body?.accessToken
            if (!tokenResponse.isSuccessful || accessToken.isNullOrBlank()) {
                return@withContext Result.failure(IllegalStateException(GENERIC_SIGN_IN_ERROR))
            }
            completeSessionWithAccessToken(accessToken, body.refreshToken)
        } catch (_: Exception) {
            Result.failure(IllegalStateException(GENERIC_SIGN_IN_ERROR))
        }
    }

    suspend fun completeSessionWithAccessToken(
        accessToken: String,
        refreshToken: String? = null,
    ): Result<UserAccount> = withContext(Dispatchers.IO) {
        val bearer = "Bearer $accessToken"
        try {
            val userInfoRes = runCatching { authApi.getUserInfo(bearer) }.getOrNull()
            val userInfo = userInfoRes?.body()

            val apiKey = preferences.getInternalApiKey().takeIf { it.isNotBlank() }
            val channelRes = runCatching {
                youTubeApi.getMyChannel(authorization = bearer, apiKey = apiKey)
            }.getOrNull()
            val channel = channelRes?.body()?.items?.firstOrNull()

            val displayName = channel?.snippet?.title
                ?: userInfo?.name
                ?: "StudyTube Learner"
            val email = userInfo?.email.orEmpty()
            val avatar = channel?.snippet?.thumbnails?.avatarUrl() ?: userInfo?.picture
            val subCount = channel?.statistics?.subscriberCount?.toLongOrNull()?.let {
                Formatters.formatCompactCount(it, "subscribers")
            }

            val account = UserAccount(
                name = Formatters.decodeHtml(displayName),
                email = email,
                avatarUrl = avatar,
                channelId = channel?.id,
                channelHandle = channel?.snippet?.customUrl,
                subscriberCount = subCount,
            )

            preferences.saveOAuthSession(
                accessToken = accessToken,
                refreshToken = refreshToken,
                account = account,
            )
            Result.success(account)
        } catch (_: Exception) {
            Result.failure(IllegalStateException(GENERIC_SIGN_IN_ERROR))
        }
    }

    suspend fun tryRefreshAccessToken(): String? = withContext(Dispatchers.IO) {
        val refreshToken = preferences.getRefreshToken() ?: return@withContext null
        val clientId = preferences.getInternalOAuthClientId().takeIf { it.isNotBlank() } ?: return@withContext null
        return@withContext try {
            val response = authApi.refreshAccessToken(
                refreshToken = refreshToken,
                clientId = clientId,
            )
            val newToken = response.body()?.accessToken
            if (response.isSuccessful && !newToken.isNullOrBlank()) {
                preferences.updateAccessToken(newToken)
                newToken
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun signOut() {
        pendingPkceVerifier = null
        pendingOAuthState = null
        preferences.clearOAuthSession()
    }

    private fun generateRandomUrlSafeString(byteLength: Int): String {
        val bytes = ByteArray(byteLength)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    private fun sha256Base64Url(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    companion object {
        const val OAUTH_REDIRECT_URI = "com.aistudio.studytube.kxmvqr:/oauth2redirect"
        private const val GENERIC_SIGN_IN_ERROR = "Unable to sign in with Google right now. Please try again."
        val YOUTUBE_SCOPES = listOf(
            "https://www.googleapis.com/auth/youtube.readonly",
            "https://www.googleapis.com/auth/youtube.force-ssl",
            "https://www.googleapis.com/auth/userinfo.profile",
            "https://www.googleapis.com/auth/userinfo.email",
        )
    }
}
