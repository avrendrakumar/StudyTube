package com.example.data.repository

import com.example.data.api.YouTubeApiService
import com.example.data.auth.GoogleYouTubeAuthManager
import com.example.data.model.StudyCategory
import com.example.data.model.StudyChannel
import com.example.data.model.StudyPlaylist
import com.example.data.model.StudyVideo
import com.example.data.model.VideoDurationFilter
import com.example.data.model.YouTubeSearchItem
import com.example.data.model.YouTubeUiError
import com.example.data.model.YouTubeVideoItem
import com.example.data.prefs.StudyTubePreferences
import com.example.util.EducationalFilter
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import retrofit2.Response
import java.io.IOException

sealed class RepoResult<out T> {
    data class Success<T>(val data: T) : RepoResult<T>()
    data class Failure(val error: YouTubeUiError) : RepoResult<Nothing>()
}

class YouTubeRepository(
    private val api: YouTubeApiService,
    private val preferences: StudyTubePreferences,
    private val authManager: GoogleYouTubeAuthManager,
) {
    private fun currentApiKey(): String? = preferences.getInternalApiKey().takeIf { it.isNotBlank() }

    private fun currentBearer(): String? = preferences.getAccessToken()?.let { "Bearer $it" }

    private fun hasAnyCredential(): Boolean = currentApiKey() != null || currentBearer() != null

    /**
     * Loads the Home screen feed:
     * - If a user search query is present: blocks entertainment terms BEFORE calling the API,
     *   appends study context, enforces strict YouTube Data API v3 Education + duration params,
     *   and runs the client-side distraction blocker.
     * - If default Home ("All" tab with no search): fetches recent videos directly from our
     *   hardcoded list of verified educational channels (Khan Academy, freeCodeCamp, MIT OCW,
     *   3Blue1Brown, CrashCourse, Gate Smashers, Jenny's Lectures, Physics Wallah, NPTEL).
     * - If a subject chip is selected: runs strict Education + duration search with client-side filter.
     */
    suspend fun fetchEducationalFeed(
        category: StudyCategory,
        durationFilter: VideoDurationFilter,
        searchQuery: String? = null,
    ): RepoResult<List<StudyVideo>> = withContext(Dispatchers.IO) {
        val rawSearch = searchQuery?.trim().orEmpty()
        if (rawSearch.isNotEmpty() && EducationalFilter.isBlockedSearchQuery(rawSearch)) {
            return@withContext RepoResult.Failure(YouTubeUiError.BlockedTopic)
        }

        if (!hasAnyCredential()) return@withContext RepoResult.Failure(YouTubeUiError.LoadFailed)

        if (rawSearch.isEmpty() && category == StudyCategory.ALL) {
            return@withContext fetchTrustedChannelsHomeFeed(durationFilter)
        }

        val effectiveQuery = if (rawSearch.isNotEmpty()) {
            EducationalFilter.enrichSearchQueryWithStudyContext(rawSearch)
        } else {
            category.query
        }

        val response = safeApiCall { apiKey, bearer ->
            api.searchEducationVideos(
                query = effectiveQuery,
                order = "relevance",
                part = "snippet",
                type = "video",
                videoCategoryId = EDUCATION_CATEGORY_ID,
                safeSearch = "strict",
                videoEmbeddable = "true",
                videoDuration = durationFilter.apiValue,
                maxResults = MAX_RESULTS,
                apiKey = apiKey,
                authorization = bearer,
            )
        }

        when (response) {
            is RepoResult.Failure -> response
            is RepoResult.Success -> {
                val enriched = enrichAndFilterSearchItems(
                    rawItems = response.data.items,
                    durationFilter = durationFilter,
                )
                RepoResult.Success(enriched)
            }
        }
    }

    /**
     * Fetches recent full-length educational lectures directly from our curated list of
     * verified educational YouTube channels using their official uploads playlists.
     */
    private suspend fun fetchTrustedChannelsHomeFeed(
        durationFilter: VideoDurationFilter,
    ): RepoResult<List<StudyVideo>> = coroutineScope {
        val trustedChannels = EducationalFilter.TRUSTED_CHANNELS
        val channelIdsCsv = trustedChannels.joinToString(",") { it.channelId }

        val channelsRes = safeApiCall { apiKey, bearer ->
            api.getChannelsById(
                ids = channelIdsCsv,
                part = "snippet,contentDetails",
                apiKey = apiKey,
                authorization = bearer,
            )
        }

        val avatarMap = mutableMapOf<String, String?>()
        val uploadsPlaylistIds = mutableListOf<String>()

        when (channelsRes) {
            is RepoResult.Success -> {
                channelsRes.data.items.forEach { ch ->
                    val chId = ch.id ?: return@forEach
                    avatarMap[chId] = ch.snippet?.thumbnails?.avatarUrl()
                    val uploadsId = ch.contentDetails?.relatedPlaylists?.uploads
                    if (!uploadsId.isNullOrBlank()) {
                        uploadsPlaylistIds.add(uploadsId)
                    }
                }
            }
            is RepoResult.Failure -> return@coroutineScope channelsRes
        }

        if (uploadsPlaylistIds.isEmpty()) {
            trustedChannels.forEach { uploadsPlaylistIds.add(it.uploadsPlaylistId) }
        }

        // Fetch recent uploads from each trusted educational channel in parallel (1 quota unit each)
        val playlistJobs = uploadsPlaylistIds.map { playlistId ->
            async {
                safeApiCall { apiKey, bearer ->
                    api.getPlaylistItems(
                        playlistId = playlistId,
                        part = "snippet",
                        maxResults = 6,
                        apiKey = apiKey,
                        authorization = bearer,
                    )
                }
            }
        }

        val candidateVideoIds = linkedSetOf<String>()
        var hadAnySuccess = false
        playlistJobs.awaitAll().forEach { res ->
            if (res is RepoResult.Success) {
                hadAnySuccess = true
                res.data.items.forEach { entry ->
                    val vid = entry.snippet?.resourceId?.videoId
                    if (!vid.isNullOrBlank() && Formatters.isValidVideoId(vid)) {
                        candidateVideoIds.add(vid)
                    }
                }
            }
        }

        if (!hadAnySuccess) {
            return@coroutineScope RepoResult.Failure(YouTubeUiError.LoadFailed)
        }
        if (candidateVideoIds.isEmpty()) {
            return@coroutineScope RepoResult.Success(emptyList())
        }

        // Hydrate full metadata (duration, embeddable status, stats) in a single batch call (up to 50)
        val videoDetails = fetchVideoDetailsBatch(candidateVideoIds.take(50))
        if (videoDetails.isEmpty()) {
            return@coroutineScope RepoResult.Failure(YouTubeUiError.LoadFailed)
        }

        // Filter out Shorts (< 4 min), non-embeddable videos, and any distraction keywords
        val allCleanLectures = videoDetails.values
            .mapNotNull { item ->
                if (item.status?.embeddable == false) return@mapNotNull null
                val mapped = mapVideoItem(item, avatarMap) ?: return@mapNotNull null
                if (!EducationalFilter.isAllowedEducationalVideo(
                        title = mapped.title,
                        description = mapped.description,
                        channelTitle = mapped.channelTitle,
                        durationSeconds = mapped.durationSeconds,
                        enforceMinimumFourMinutes = true,
                    )
                ) {
                    return@mapNotNull null
                }
                mapped
            }
            .sortedByDescending { it.publishedAt }

        val bucketMatched = allCleanLectures.filter { video ->
            EducationalFilter.matchesDurationBucket(video.durationSeconds, durationFilter.apiValue)
        }

        // Prioritize exact selected duration bucket; if trusted channels have fewer than 4 in that bucket,
        // still include full-length (>= 4 min) verified lectures so Home never feels sparse.
        val resultVideos = if (bucketMatched.size >= 4) bucketMatched else allCleanLectures
        RepoResult.Success(resultVideos.take(25))
    }

    /**
     * Fetches related educational videos for the Video Player screen,
     * applying the exact same videoCategoryId=27, duration filter (medium/long),
     * and client-side distraction blocklist.
     */
    suspend fun fetchRelatedEducationalVideos(
        currentVideo: StudyVideo,
        durationFilter: VideoDurationFilter,
    ): RepoResult<List<StudyVideo>> = withContext(Dispatchers.IO) {
        if (!hasAnyCredential()) return@withContext RepoResult.Failure(YouTubeUiError.LoadFailed)

        val rawTopic = Formatters.extractRelatedQuery(currentVideo.title, currentVideo.channelTitle)
        val safeTopic = if (EducationalFilter.isBlockedSearchQuery(rawTopic)) {
            "computer science mathematics physics lecture"
        } else {
            EducationalFilter.enrichSearchQueryWithStudyContext(rawTopic)
        }

        val response = safeApiCall { apiKey, bearer ->
            api.searchEducationVideos(
                query = safeTopic,
                order = "relevance",
                part = "snippet",
                type = "video",
                videoCategoryId = EDUCATION_CATEGORY_ID,
                safeSearch = "strict",
                videoEmbeddable = "true",
                videoDuration = durationFilter.apiValue,
                maxResults = MAX_RESULTS,
                apiKey = apiKey,
                authorization = bearer,
            )
        }

        when (response) {
            is RepoResult.Failure -> response
            is RepoResult.Success -> {
                val enriched = enrichAndFilterSearchItems(
                    rawItems = response.data.items,
                    durationFilter = durationFilter,
                ).filter { it.id != currentVideo.id }
                RepoResult.Success(enriched)
            }
        }
    }

    suspend fun fetchVideoDetails(videoId: String): RepoResult<StudyVideo?> = withContext(Dispatchers.IO) {
        if (!Formatters.isValidVideoId(videoId) || !hasAnyCredential()) {
            return@withContext RepoResult.Failure(YouTubeUiError.LoadFailed)
        }

        val response = safeApiCall { apiKey, bearer ->
            api.getVideosById(
                ids = videoId,
                apiKey = apiKey,
                authorization = bearer,
            )
        }

        when (response) {
            is RepoResult.Failure -> response
            is RepoResult.Success -> {
                val item = response.data.items.firstOrNull() ?: return@withContext RepoResult.Success(null)
                val avatars = fetchChannelAvatars(listOfNotNull(item.snippet?.channelId))
                RepoResult.Success(mapVideoItem(item, avatars))
            }
        }
    }

    suspend fun fetchSubscribedChannels(): RepoResult<List<StudyChannel>> = withContext(Dispatchers.IO) {
        val bearer = currentBearer() ?: return@withContext RepoResult.Failure(YouTubeUiError.AuthRequired)

        val response = safeAuthApiCall(bearer) { activeBearer ->
            api.getMySubscriptions(
                authorization = activeBearer,
                apiKey = currentApiKey(),
            )
        }

        when (response) {
            is RepoResult.Failure -> response
            is RepoResult.Success -> {
                val channels = response.data.items.mapNotNull { item ->
                    val snippet = item.snippet ?: return@mapNotNull null
                    val channelId = snippet.resourceId?.channelId ?: return@mapNotNull null
                    val title = Formatters.decodeHtml(snippet.title)
                    if (EducationalFilter.containsDistractionKeyword(title)) return@mapNotNull null
                    StudyChannel(
                        id = channelId,
                        title = title,
                        thumbnailUrl = snippet.thumbnails?.avatarUrl(),
                        description = Formatters.decodeHtml(snippet.description),
                    )
                }
                RepoResult.Success(channels)
            }
        }
    }

    suspend fun fetchSubscriptionVideos(
        channels: List<StudyChannel>,
        durationFilter: VideoDurationFilter,
        selectedChannelId: String? = null,
    ): RepoResult<List<StudyVideo>> = withContext(Dispatchers.IO) {
        if (!hasAnyCredential()) return@withContext RepoResult.Failure(YouTubeUiError.LoadFailed)
        if (channels.isEmpty()) return@withContext RepoResult.Success(emptyList())

        val targetChannels = if (!selectedChannelId.isNullOrBlank()) {
            channels.filter { it.id == selectedChannelId }
        } else {
            channels.take(5)
        }

        val perChannelMax = if (targetChannels.size == 1) MAX_RESULTS else 6
        val avatarMap = channels.associate { it.id to it.thumbnailUrl }

        val allItems = mutableListOf<YouTubeSearchItem>()
        var firstError: YouTubeUiError? = null

        coroutineScope {
            val jobs = targetChannels.map { channel ->
                async {
                    safeApiCall { apiKey, bearer ->
                        api.searchEducationVideos(
                            channelId = channel.id,
                            order = "date",
                            part = "snippet",
                            type = "video",
                            videoCategoryId = EDUCATION_CATEGORY_ID,
                            safeSearch = "strict",
                            videoEmbeddable = "true",
                            videoDuration = durationFilter.apiValue,
                            maxResults = perChannelMax,
                            apiKey = apiKey,
                            authorization = bearer,
                        )
                    }
                }
            }
            jobs.awaitAll().forEach { result ->
                when (result) {
                    is RepoResult.Success -> allItems.addAll(result.data.items)
                    is RepoResult.Failure -> if (firstError == null) firstError = result.error
                }
            }
        }

        val capturedError = firstError
        if (allItems.isEmpty() && capturedError != null) {
            return@withContext RepoResult.Failure(capturedError)
        }

        val enriched = enrichAndFilterSearchItems(
            rawItems = allItems,
            durationFilter = durationFilter,
            preloadedAvatars = avatarMap,
        )
            .distinctBy { it.id }
            .sortedByDescending { it.publishedAt }
        RepoResult.Success(enriched)
    }

    suspend fun fetchLikedEducationalVideos(): RepoResult<List<StudyVideo>> = withContext(Dispatchers.IO) {
        val bearer = currentBearer() ?: return@withContext RepoResult.Failure(YouTubeUiError.AuthRequired)

        val response = safeAuthApiCall(bearer) { activeBearer ->
            api.getMyLikedVideos(
                authorization = activeBearer,
                apiKey = currentApiKey(),
            )
        }

        when (response) {
            is RepoResult.Failure -> response
            is RepoResult.Success -> {
                val eduItems = response.data.items.filter { item ->
                    val snippet = item.snippet ?: return@filter false
                    if (item.status?.embeddable == false) return@filter false
                    val durationSec = Formatters.parseIsoDurationSeconds(item.contentDetails?.duration)
                    val title = Formatters.decodeHtml(snippet.title)
                    val desc = Formatters.decodeHtml(snippet.description)
                    val channelTitle = Formatters.decodeHtml(snippet.channelTitle)
                    snippet.categoryId == EDUCATION_CATEGORY_ID &&
                        EducationalFilter.isAllowedEducationalVideo(
                            title = title,
                            description = desc,
                            channelTitle = channelTitle,
                            durationSeconds = durationSec,
                            enforceMinimumFourMinutes = true,
                        )
                }
                val channelIds = eduItems.mapNotNull { it.snippet?.channelId }.distinct()
                val avatars = fetchChannelAvatars(channelIds)
                RepoResult.Success(eduItems.mapNotNull { mapVideoItem(it, avatars) })
            }
        }
    }

    suspend fun fetchUserPlaylists(): RepoResult<List<StudyPlaylist>> = withContext(Dispatchers.IO) {
        val bearer = currentBearer() ?: return@withContext RepoResult.Failure(YouTubeUiError.AuthRequired)

        val response = safeAuthApiCall(bearer) { activeBearer ->
            api.getMyPlaylists(
                authorization = activeBearer,
                apiKey = currentApiKey(),
            )
        }

        when (response) {
            is RepoResult.Failure -> response
            is RepoResult.Success -> {
                val playlists = response.data.items.mapNotNull { item ->
                    val id = item.id ?: return@mapNotNull null
                    val snippet = item.snippet ?: return@mapNotNull null
                    StudyPlaylist(
                        id = id,
                        title = Formatters.decodeHtml(snippet.title),
                        description = Formatters.decodeHtml(snippet.description),
                        thumbnailUrl = snippet.thumbnails?.bestUrl()?.takeIf { it.isNotBlank() },
                        itemCount = item.contentDetails?.itemCount ?: 0,
                        channelTitle = Formatters.decodeHtml(snippet.channelTitle),
                    )
                }
                RepoResult.Success(playlists)
            }
        }
    }

    suspend fun fetchPlaylistVideos(playlistId: String): RepoResult<List<StudyVideo>> =
        withContext(Dispatchers.IO) {
            if (!hasAnyCredential()) return@withContext RepoResult.Failure(YouTubeUiError.LoadFailed)

            val response = safeApiCall { apiKey, bearer ->
                api.getPlaylistItems(
                    playlistId = playlistId,
                    apiKey = apiKey,
                    authorization = bearer,
                )
            }

            when (response) {
                is RepoResult.Failure -> response
                is RepoResult.Success -> {
                    val videoIds = response.data.items
                        .mapNotNull { it.snippet?.resourceId?.videoId }
                        .filter { Formatters.isValidVideoId(it) }
                        .distinct()
                        .take(25)

                    if (videoIds.isEmpty()) return@withContext RepoResult.Success(emptyList())

                    val detailsResult = safeApiCall { apiKey, bearer ->
                        api.getVideosById(
                            ids = videoIds.joinToString(","),
                            apiKey = apiKey,
                            authorization = bearer,
                        )
                    }

                    when (detailsResult) {
                        is RepoResult.Failure -> detailsResult
                        is RepoResult.Success -> {
                            val filtered = detailsResult.data.items.filter { item ->
                                val snippet = item.snippet ?: return@filter false
                                if (item.status?.embeddable == false) return@filter false
                                val durationSec = Formatters.parseIsoDurationSeconds(item.contentDetails?.duration)
                                val title = Formatters.decodeHtml(snippet.title)
                                val desc = Formatters.decodeHtml(snippet.description)
                                val channelTitle = Formatters.decodeHtml(snippet.channelTitle)
                                snippet.categoryId == EDUCATION_CATEGORY_ID &&
                                    EducationalFilter.isAllowedEducationalVideo(
                                        title = title,
                                        description = desc,
                                        channelTitle = channelTitle,
                                        durationSeconds = durationSec,
                                        enforceMinimumFourMinutes = true,
                                    )
                            }
                            val avatars = fetchChannelAvatars(filtered.mapNotNull { it.snippet?.channelId }.distinct())
                            RepoResult.Success(filtered.mapNotNull { mapVideoItem(it, avatars) })
                        }
                    }
                }
            }
        }

    suspend fun getVideoLikeStatus(videoId: String): Boolean = withContext(Dispatchers.IO) {
        val bearer = currentBearer() ?: return@withContext false
        if (!Formatters.isValidVideoId(videoId)) return@withContext false
        val res = safeAuthApiCall(bearer) { activeBearer ->
            api.getVideoRating(
                authorization = activeBearer,
                videoId = videoId,
                apiKey = currentApiKey(),
            )
        }
        when (res) {
            is RepoResult.Success -> res.data.items.firstOrNull()?.rating == "like"
            is RepoResult.Failure -> false
        }
    }

    suspend fun setVideoLikeRating(videoId: String, liked: Boolean): RepoResult<Boolean> =
        withContext(Dispatchers.IO) {
            val bearer = currentBearer() ?: return@withContext RepoResult.Failure(YouTubeUiError.AuthRequired)
            if (!Formatters.isValidVideoId(videoId)) {
                return@withContext RepoResult.Failure(YouTubeUiError.LoadFailed)
            }

            val rating = if (liked) "like" else "none"
            val res = safeAuthApiCall(bearer) { activeBearer ->
                api.rateVideo(
                    authorization = activeBearer,
                    videoId = videoId,
                    rating = rating,
                    apiKey = currentApiKey(),
                )
            }
            when (res) {
                is RepoResult.Success -> RepoResult.Success(liked)
                is RepoResult.Failure -> res
            }
        }

    private suspend fun enrichAndFilterSearchItems(
        rawItems: List<YouTubeSearchItem>,
        durationFilter: VideoDurationFilter,
        preloadedAvatars: Map<String, String?> = emptyMap(),
    ): List<StudyVideo> {
        val prefiltered = rawItems.filter { item ->
            val videoId = item.id?.videoId ?: return@filter false
            val snippet = item.snippet ?: return@filter false
            val title = Formatters.decodeHtml(snippet.title)
            val desc = Formatters.decodeHtml(snippet.description)
            val channelTitle = Formatters.decodeHtml(snippet.channelTitle)
            Formatters.isValidVideoId(videoId) &&
                EducationalFilter.isAllowedEducationalVideo(
                    title = title,
                    description = desc,
                    channelTitle = channelTitle,
                    durationSeconds = null,
                    enforceMinimumFourMinutes = false,
                )
        }
        if (prefiltered.isEmpty()) return emptyList()

        val videoIds = prefiltered.mapNotNull { it.id?.videoId }.distinct()
        val channelIds = prefiltered.mapNotNull { it.snippet?.channelId }
            .distinct()
            .filterNot { preloadedAvatars.containsKey(it) }

        val (detailsMap, fetchedAvatars) = coroutineScope {
            val detailsDeferred = async { fetchVideoDetailsBatch(videoIds) }
            val avatarsDeferred = async { fetchChannelAvatars(channelIds) }
            detailsDeferred.await() to avatarsDeferred.await()
        }

        val combinedAvatars = preloadedAvatars + fetchedAvatars

        return prefiltered.mapNotNull { item ->
            val videoId = item.id?.videoId ?: return@mapNotNull null
            val snippet = item.snippet ?: return@mapNotNull null
            val detail = detailsMap[videoId]

            if (detail?.status?.embeddable == false) return@mapNotNull null

            val title = Formatters.decodeHtml(detail?.snippet?.title ?: snippet.title)
            val description = Formatters.decodeHtml(detail?.snippet?.description ?: snippet.description)
            val channelTitle = Formatters.decodeHtml(detail?.snippet?.channelTitle ?: snippet.channelTitle)
            val durationSeconds = Formatters.parseIsoDurationSeconds(detail?.contentDetails?.duration)
            val categoryId = detail?.snippet?.categoryId ?: EDUCATION_CATEGORY_ID

            // Strictly require Education category (27), >= 4 minutes duration, and clean distraction blocker
            if (categoryId != EDUCATION_CATEGORY_ID) return@mapNotNull null
            if (!EducationalFilter.isAllowedEducationalVideo(
                    title = title,
                    description = description,
                    channelTitle = channelTitle,
                    durationSeconds = durationSeconds,
                    enforceMinimumFourMinutes = true,
                )
            ) {
                return@mapNotNull null
            }
            if (!EducationalFilter.matchesDurationBucket(durationSeconds, durationFilter.apiValue)) {
                return@mapNotNull null
            }

            val channelId = snippet.channelId.orEmpty()
            StudyVideo(
                id = videoId,
                title = title,
                description = description,
                channelId = channelId,
                channelTitle = channelTitle,
                channelAvatarUrl = combinedAvatars[channelId],
                thumbnailUrl = (detail?.snippet?.thumbnails ?: snippet.thumbnails)?.bestUrl().orEmpty(),
                publishedAt = detail?.snippet?.publishedAt ?: snippet.publishedAt.orEmpty(),
                durationFormatted = Formatters.formatDuration(durationSeconds),
                durationSeconds = durationSeconds,
                viewCount = detail?.statistics?.viewCount?.toLongOrNull(),
                likeCount = detail?.statistics?.likeCount?.toLongOrNull(),
                categoryId = categoryId,
            )
        }
    }

    private suspend fun fetchVideoDetailsBatch(videoIds: List<String>): Map<String, YouTubeVideoItem> {
        if (videoIds.isEmpty()) return emptyMap()
        val res = safeApiCall { apiKey, bearer ->
            api.getVideosById(
                ids = videoIds.take(50).joinToString(","),
                apiKey = apiKey,
                authorization = bearer,
            )
        }
        return when (res) {
            is RepoResult.Success -> res.data.items.mapNotNull { item ->
                val id = item.id ?: return@mapNotNull null
                id to item
            }.toMap()
            is RepoResult.Failure -> emptyMap()
        }
    }

    private suspend fun fetchChannelAvatars(channelIds: List<String>): Map<String, String?> {
        if (channelIds.isEmpty()) return emptyMap()
        val res = safeApiCall { apiKey, bearer ->
            api.getChannelsById(
                ids = channelIds.take(50).joinToString(","),
                part = "snippet",
                apiKey = apiKey,
                authorization = bearer,
            )
        }
        return when (res) {
            is RepoResult.Success -> res.data.items.mapNotNull { ch ->
                val id = ch.id ?: return@mapNotNull null
                id to ch.snippet?.thumbnails?.avatarUrl()
            }.toMap()
            is RepoResult.Failure -> emptyMap()
        }
    }

    private fun mapVideoItem(item: YouTubeVideoItem, avatars: Map<String, String?>): StudyVideo? {
        val id = item.id?.takeIf { Formatters.isValidVideoId(it) } ?: return null
        val snippet = item.snippet ?: return null
        val durationSeconds = Formatters.parseIsoDurationSeconds(item.contentDetails?.duration)
        val channelId = snippet.channelId.orEmpty()
        return StudyVideo(
            id = id,
            title = Formatters.decodeHtml(snippet.title),
            description = Formatters.decodeHtml(snippet.description),
            channelId = channelId,
            channelTitle = Formatters.decodeHtml(snippet.channelTitle),
            channelAvatarUrl = avatars[channelId],
            thumbnailUrl = snippet.thumbnails?.bestUrl().orEmpty(),
            publishedAt = snippet.publishedAt.orEmpty(),
            durationFormatted = Formatters.formatDuration(durationSeconds),
            durationSeconds = durationSeconds,
            viewCount = item.statistics?.viewCount?.toLongOrNull(),
            likeCount = item.statistics?.likeCount?.toLongOrNull(),
            categoryId = snippet.categoryId,
        )
    }

    private suspend fun <T> safeApiCall(
        call: suspend (apiKey: String?, bearer: String?) -> Response<T>,
    ): RepoResult<T> {
        val apiKey = currentApiKey()
        val bearer = currentBearer()
        return try {
            val response = call(apiKey, bearer)
            if (response.code() == 401 && bearer != null) {
                val refreshed = authManager.tryRefreshAccessToken()
                if (!refreshed.isNullOrBlank()) {
                    return parsePublicResponse(call(apiKey, "Bearer $refreshed"))
                }
                if (apiKey != null) {
                    return parsePublicResponse(call(apiKey, null))
                }
            }
            parsePublicResponse(response)
        } catch (_: IOException) {
            RepoResult.Failure(YouTubeUiError.LoadFailed)
        } catch (_: Exception) {
            RepoResult.Failure(YouTubeUiError.LoadFailed)
        }
    }

    private suspend fun <T> safeAuthApiCall(
        bearer: String,
        call: suspend (activeBearer: String) -> Response<T>,
    ): RepoResult<T> {
        return try {
            val response = call(bearer)
            if (response.code() == 401) {
                val refreshed = authManager.tryRefreshAccessToken()
                if (!refreshed.isNullOrBlank()) {
                    return parseAuthResponse(call("Bearer $refreshed"))
                }
                return RepoResult.Failure(YouTubeUiError.AuthRequired)
            }
            parseAuthResponse(response)
        } catch (_: IOException) {
            RepoResult.Failure(YouTubeUiError.LoadFailed)
        } catch (_: Exception) {
            RepoResult.Failure(YouTubeUiError.LoadFailed)
        }
    }

    private fun <T> parsePublicResponse(response: Response<T>): RepoResult<T> {
        if (response.isSuccessful) {
            @Suppress("UNCHECKED_CAST")
            val body = response.body() ?: (Unit as T)
            return RepoResult.Success(body)
        }
        return RepoResult.Failure(YouTubeUiError.LoadFailed)
    }

    private fun <T> parseAuthResponse(response: Response<T>): RepoResult<T> {
        if (response.isSuccessful) {
            @Suppress("UNCHECKED_CAST")
            val body = response.body() ?: (Unit as T)
            return RepoResult.Success(body)
        }
        return if (response.code() == 401) {
            RepoResult.Failure(YouTubeUiError.AuthRequired)
        } else {
            RepoResult.Failure(YouTubeUiError.LoadFailed)
        }
    }

    companion object {
        const val EDUCATION_CATEGORY_ID = "27"
        const val MAX_RESULTS = 20
    }
}
