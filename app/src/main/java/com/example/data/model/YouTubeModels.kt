package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// ==================== Domain Models ====================

enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    DARK("dark"),
    LIGHT("light");

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

enum class VideoDurationFilter(
    val apiValue: String,
    val label: String,
) {
    MEDIUM("medium", "4–20 min"),
    LONG("long", "20+ min");

    companion object {
        fun fromApiValue(value: String?): VideoDurationFilter =
            entries.firstOrNull { it.apiValue == value } ?: MEDIUM
    }
}

enum class StudyCategory(
    val id: String,
    val label: String,
    val query: String,
) {
    ALL("all", "All", ""),
    COMPUTER_SCIENCE("cs", "Computer Science", "computer science algorithms data structures operating systems lecture"),
    MATHEMATICS("math", "Mathematics", "mathematics calculus linear algebra probability lecture"),
    PHYSICS("physics", "Physics", "physics mechanics electromagnetism quantum lecture"),
    ELECTRONICS("electronics", "Electronics", "electronics engineering digital circuits embedded systems lecture"),
    CODING("coding", "Coding", "programming coding software engineering full course tutorial"),
    EXAM_PREP("exam_prep", "Exam Prep", "exam preparation revision problem solving study lecture"),
}

data class StudyVideo(
    val id: String,
    val title: String,
    val description: String,
    val channelId: String,
    val channelTitle: String,
    val channelAvatarUrl: String?,
    val thumbnailUrl: String,
    val publishedAt: String,
    val durationFormatted: String? = null,
    val durationSeconds: Long? = null,
    val viewCount: Long? = null,
    val likeCount: Long? = null,
    val categoryId: String? = "27",
)

data class StudyChannel(
    val id: String,
    val title: String,
    val thumbnailUrl: String?,
    val description: String = "",
)

data class StudyPlaylist(
    val id: String,
    val title: String,
    val description: String,
    val thumbnailUrl: String?,
    val itemCount: Int,
    val channelTitle: String,
)

data class UserAccount(
    val name: String,
    val email: String,
    val avatarUrl: String?,
    val channelId: String? = null,
    val channelHandle: String? = null,
    val subscriberCount: String? = null,
)

/**
 * Clean, user-friendly error categories without exposing API keys, quota details, or HTTP codes.
 */
sealed class YouTubeUiError {
    data object LoadFailed : YouTubeUiError()
    data object AuthRequired : YouTubeUiError()
    data object BlockedTopic : YouTubeUiError()
}

sealed class FeedLoadState<out T> {
    data object Idle : FeedLoadState<Nothing>()
    data object Loading : FeedLoadState<Nothing>()
    data class Success<T>(val data: T) : FeedLoadState<T>()
    data class Error(val error: YouTubeUiError) : FeedLoadState<Nothing>()
}

// ==================== YouTube Data API v3 DTOs ====================

@JsonClass(generateAdapter = true)
data class YouTubeSearchResponse(
    val items: List<YouTubeSearchItem> = emptyList(),
    val nextPageToken: String? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubeSearchItem(
    val id: YouTubeSearchId? = null,
    val snippet: YouTubeSnippet? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubeSearchId(
    val kind: String? = null,
    val videoId: String? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubeVideoListResponse(
    val items: List<YouTubeVideoItem> = emptyList(),
    val nextPageToken: String? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubeVideoItem(
    val id: String? = null,
    val snippet: YouTubeSnippet? = null,
    val contentDetails: YouTubeVideoContentDetails? = null,
    val statistics: YouTubeVideoStatistics? = null,
    val status: YouTubeVideoStatus? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubeVideoStatus(
    val embeddable: Boolean? = null,
    val privacyStatus: String? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubeSnippet(
    val publishedAt: String? = null,
    val channelId: String? = null,
    val title: String? = null,
    val description: String? = null,
    val thumbnails: YouTubeThumbnails? = null,
    val channelTitle: String? = null,
    val categoryId: String? = null,
    val resourceId: YouTubeResourceId? = null,
    val customUrl: String? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubeResourceId(
    val kind: String? = null,
    val videoId: String? = null,
    val channelId: String? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubeThumbnails(
    @Json(name = "default") val defaultThumb: YouTubeThumbnail? = null,
    val medium: YouTubeThumbnail? = null,
    val high: YouTubeThumbnail? = null,
    val standard: YouTubeThumbnail? = null,
    val maxres: YouTubeThumbnail? = null,
) {
    fun bestUrl(): String =
        high?.url ?: medium?.url ?: standard?.url ?: maxres?.url ?: defaultThumb?.url.orEmpty()

    fun avatarUrl(): String? =
        medium?.url ?: defaultThumb?.url ?: high?.url
}

@JsonClass(generateAdapter = true)
data class YouTubeThumbnail(
    val url: String? = null,
    val width: Int? = null,
    val height: Int? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubeVideoContentDetails(
    val duration: String? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubeVideoStatistics(
    val viewCount: String? = null,
    val likeCount: String? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubeChannelListResponse(
    val items: List<YouTubeChannelItem> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class YouTubeChannelItem(
    val id: String? = null,
    val snippet: YouTubeSnippet? = null,
    val statistics: YouTubeChannelStatistics? = null,
    val contentDetails: YouTubeChannelContentDetails? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubeChannelContentDetails(
    val relatedPlaylists: YouTubeRelatedPlaylists? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubeRelatedPlaylists(
    val uploads: String? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubeChannelStatistics(
    val subscriberCount: String? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubeSubscriptionListResponse(
    val items: List<YouTubeSubscriptionItem> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class YouTubeSubscriptionItem(
    val id: String? = null,
    val snippet: YouTubeSnippet? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubePlaylistListResponse(
    val items: List<YouTubePlaylistItem> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class YouTubePlaylistItem(
    val id: String? = null,
    val snippet: YouTubeSnippet? = null,
    val contentDetails: YouTubePlaylistContentDetails? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubePlaylistContentDetails(
    val itemCount: Int? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubePlaylistItemsResponse(
    val items: List<YouTubePlaylistVideoEntry> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class YouTubePlaylistVideoEntry(
    val id: String? = null,
    val snippet: YouTubeSnippet? = null,
)

@JsonClass(generateAdapter = true)
data class YouTubeRatingResponse(
    val items: List<YouTubeRatingItem> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class YouTubeRatingItem(
    val videoId: String? = null,
    val rating: String? = null,
)

@JsonClass(generateAdapter = true)
data class GoogleUserInfoResponse(
    val id: String? = null,
    val email: String? = null,
    val name: String? = null,
    val picture: String? = null,
)

@JsonClass(generateAdapter = true)
data class OAuthTokenResponse(
    @Json(name = "access_token") val accessToken: String? = null,
    @Json(name = "refresh_token") val refreshToken: String? = null,
    @Json(name = "expires_in") val expiresIn: Long? = null,
    @Json(name = "token_type") val tokenType: String? = null,
)
