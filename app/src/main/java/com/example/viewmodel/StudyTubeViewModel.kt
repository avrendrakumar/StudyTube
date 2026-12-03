package com.example.viewmodel

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.api.NetworkModule
import com.example.data.auth.AuthLaunchOutcome
import com.example.data.auth.GoogleYouTubeAuthManager
import com.example.data.model.FeedLoadState
import com.example.data.model.StudyCategory
import com.example.data.model.StudyChannel
import com.example.data.model.StudyPlaylist
import com.example.data.model.StudyVideo
import com.example.data.model.ThemeMode
import com.example.data.model.UserAccount
import com.example.data.model.VideoDurationFilter
import com.example.data.model.YouTubeUiError
import com.example.data.prefs.StudyTubePreferences
import com.example.data.repository.RepoResult
import com.example.data.repository.YouTubeRepository
import com.example.util.EducationalFilter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StudyTubeUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val durationFilter: VideoDurationFilter = VideoDurationFilter.MEDIUM,
    val account: UserAccount? = null,
    val isSigningIn: Boolean = false,
    val showAccountSheet: Boolean = false,
    val showPrivacyPolicyDialog: Boolean = false,
    val showSignInForLikeDialog: Boolean = false,

    // Home & Search
    val selectedCategory: StudyCategory = StudyCategory.ALL,
    val isSearchActive: Boolean = false,
    val searchInput: String = "",
    val activeSearchQuery: String? = null,
    val recentSearches: List<String> = emptyList(),
    val homeFeedState: FeedLoadState<List<StudyVideo>> = FeedLoadState.Idle,

    // Subscriptions Tab
    val subscribedChannels: List<StudyChannel> = emptyList(),
    val selectedSubscriptionChannelId: String? = null,
    val subscriptionsState: FeedLoadState<List<StudyVideo>> = FeedLoadState.Idle,

    // You (Library) Tab
    val likedVideosState: FeedLoadState<List<StudyVideo>> = FeedLoadState.Idle,
    val playlistsState: FeedLoadState<List<StudyPlaylist>> = FeedLoadState.Idle,

    // Playlist Detail
    val selectedPlaylist: StudyPlaylist? = null,
    val playlistVideosState: FeedLoadState<List<StudyVideo>> = FeedLoadState.Idle,

    // Video Player
    val activeVideo: StudyVideo? = null,
    val isVideoLiked: Boolean = false,
    val isLikeUpdating: Boolean = false,
    val relatedVideosState: FeedLoadState<List<StudyVideo>> = FeedLoadState.Idle,
) {
    val isSignedIn: Boolean get() = account != null
}

class StudyTubeViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = StudyTubePreferences(application)
    private val authManager = GoogleYouTubeAuthManager(
        preferences = preferences,
        authApi = NetworkModule.googleAuthApiService,
        youTubeApi = NetworkModule.youTubeApiService,
    )
    private val repository = YouTubeRepository(
        api = NetworkModule.youTubeApiService,
        preferences = preferences,
        authManager = authManager,
    )

    private val _uiState = MutableStateFlow(
        StudyTubeUiState(
            themeMode = preferences.getThemeMode(),
            durationFilter = preferences.getDurationFilter(),
            account = preferences.getSavedAccount(),
            recentSearches = preferences.getRecentSearches(),
        )
    )
    val uiState: StateFlow<StudyTubeUiState> = _uiState.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private var searchDebounceJob: Job? = null
    private var homeFeedJob: Job? = null
    private var playerJob: Job? = null

    init {
        loadHomeFeed()
        if (_uiState.value.isSignedIn) {
            refreshSignedInTabs()
        }
    }

    // ==================== Category, Duration & Search ====================

    fun selectCategory(category: StudyCategory) {
        if (_uiState.value.selectedCategory == category && _uiState.value.activeSearchQuery == null) {
            return
        }
        _uiState.update {
            it.copy(
                selectedCategory = category,
                activeSearchQuery = null,
                isSearchActive = false,
                searchInput = "",
            )
        }
        loadHomeFeed()
    }

    fun selectDurationFilter(filter: VideoDurationFilter) {
        if (_uiState.value.durationFilter == filter) return
        preferences.saveDurationFilter(filter)
        _uiState.update { it.copy(durationFilter = filter) }
        loadHomeFeed()
        if (_uiState.value.isSignedIn && _uiState.value.subscribedChannels.isNotEmpty()) {
            viewModelScope.launch {
                fetchSubscriptionFeedForChannel(
                    _uiState.value.subscribedChannels,
                    _uiState.value.selectedSubscriptionChannelId,
                )
            }
        }
        if (_uiState.value.activeVideo != null) {
            retryRelatedVideos()
        }
    }

    fun openSearch() {
        _uiState.update { it.copy(isSearchActive = true) }
    }

    fun closeSearch() {
        val hadActiveSearch = _uiState.value.activeSearchQuery != null
        _uiState.update {
            it.copy(
                isSearchActive = false,
                searchInput = "",
                activeSearchQuery = null,
            )
        }
        if (hadActiveSearch) {
            loadHomeFeed()
        }
    }

    fun onSearchInputChanged(newText: String) {
        _uiState.update { it.copy(searchInput = newText) }
        searchDebounceJob?.cancel()
        val trimmed = newText.trim()
        if (trimmed.length >= 3) {
            searchDebounceJob = viewModelScope.launch {
                delay(550L)
                executeSearch(trimmed, saveToHistory = false)
            }
        }
    }

    fun submitSearch(query: String = _uiState.value.searchInput) {
        searchDebounceJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        executeSearch(trimmed, saveToHistory = true)
    }

    private fun executeSearch(query: String, saveToHistory: Boolean) {
        if (EducationalFilter.isBlockedSearchQuery(query)) {
            homeFeedJob?.cancel()
            _uiState.update {
                it.copy(
                    searchInput = query,
                    activeSearchQuery = query,
                    homeFeedState = FeedLoadState.Error(YouTubeUiError.BlockedTopic),
                )
            }
            return
        }

        if (saveToHistory) {
            preferences.addRecentSearch(query)
        }
        _uiState.update {
            it.copy(
                searchInput = query,
                activeSearchQuery = query,
                recentSearches = preferences.getRecentSearches(),
            )
        }
        loadHomeFeed()
    }

    fun clearRecentSearches() {
        preferences.clearRecentSearches()
        _uiState.update { it.copy(recentSearches = emptyList()) }
    }

    fun loadHomeFeed() {
        homeFeedJob?.cancel()
        val state = _uiState.value
        val activeQuery = state.activeSearchQuery
        if (!activeQuery.isNullOrBlank() && EducationalFilter.isBlockedSearchQuery(activeQuery)) {
            _uiState.update { it.copy(homeFeedState = FeedLoadState.Error(YouTubeUiError.BlockedTopic)) }
            return
        }

        homeFeedJob = viewModelScope.launch {
            _uiState.update { it.copy(homeFeedState = FeedLoadState.Loading) }
            when (
                val res = repository.fetchEducationalFeed(
                    category = state.selectedCategory,
                    durationFilter = state.durationFilter,
                    searchQuery = activeQuery,
                )
            ) {
                is RepoResult.Success -> {
                    _uiState.update { it.copy(homeFeedState = FeedLoadState.Success(res.data)) }
                }
                is RepoResult.Failure -> {
                    _uiState.update { it.copy(homeFeedState = FeedLoadState.Error(res.error)) }
                }
            }
        }
    }

    // ==================== Subscriptions ====================

    fun loadSubscriptions(forceReload: Boolean = false) {
        val state = _uiState.value
        if (!state.isSignedIn) return
        if (!forceReload && state.subscriptionsState is FeedLoadState.Success && state.subscribedChannels.isNotEmpty()) {
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(subscriptionsState = FeedLoadState.Loading) }
            when (val channelsRes = repository.fetchSubscribedChannels()) {
                is RepoResult.Failure -> {
                    if (channelsRes.error is YouTubeUiError.AuthRequired) {
                        handleExpiredSession()
                    }
                    _uiState.update { it.copy(subscriptionsState = FeedLoadState.Error(channelsRes.error)) }
                }
                is RepoResult.Success -> {
                    val channels = channelsRes.data
                    _uiState.update {
                        it.copy(
                            subscribedChannels = channels,
                            selectedSubscriptionChannelId = null,
                        )
                    }
                    fetchSubscriptionFeedForChannel(channels, null)
                }
            }
        }
    }

    fun selectSubscriptionChannel(channelId: String?) {
        val channels = _uiState.value.subscribedChannels
        if (_uiState.value.selectedSubscriptionChannelId == channelId) return
        _uiState.update { it.copy(selectedSubscriptionChannelId = channelId) }
        viewModelScope.launch {
            fetchSubscriptionFeedForChannel(channels, channelId)
        }
    }

    private suspend fun fetchSubscriptionFeedForChannel(
        channels: List<StudyChannel>,
        channelId: String?,
    ) {
        _uiState.update { it.copy(subscriptionsState = FeedLoadState.Loading) }
        when (
            val videosRes = repository.fetchSubscriptionVideos(
                channels = channels,
                durationFilter = _uiState.value.durationFilter,
                selectedChannelId = channelId,
            )
        ) {
            is RepoResult.Success -> {
                _uiState.update { it.copy(subscriptionsState = FeedLoadState.Success(videosRes.data)) }
            }
            is RepoResult.Failure -> {
                _uiState.update { it.copy(subscriptionsState = FeedLoadState.Error(videosRes.error)) }
            }
        }
    }

    // ==================== Library (You) & Playlists ====================

    fun loadLibraryData(forceReload: Boolean = false) {
        val state = _uiState.value
        if (!state.isSignedIn) return
        if (!forceReload &&
            state.likedVideosState is FeedLoadState.Success &&
            state.playlistsState is FeedLoadState.Success
        ) {
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    likedVideosState = FeedLoadState.Loading,
                    playlistsState = FeedLoadState.Loading,
                )
            }
            launch {
                when (val res = repository.fetchLikedEducationalVideos()) {
                    is RepoResult.Success -> _uiState.update {
                        it.copy(likedVideosState = FeedLoadState.Success(res.data))
                    }
                    is RepoResult.Failure -> {
                        if (res.error is YouTubeUiError.AuthRequired) handleExpiredSession()
                        _uiState.update { it.copy(likedVideosState = FeedLoadState.Error(res.error)) }
                    }
                }
            }
            launch {
                when (val res = repository.fetchUserPlaylists()) {
                    is RepoResult.Success -> _uiState.update {
                        it.copy(playlistsState = FeedLoadState.Success(res.data))
                    }
                    is RepoResult.Failure -> {
                        if (res.error is YouTubeUiError.AuthRequired) handleExpiredSession()
                        _uiState.update { it.copy(playlistsState = FeedLoadState.Error(res.error)) }
                    }
                }
            }
        }
    }

    fun openPlaylist(playlist: StudyPlaylist) {
        _uiState.update {
            it.copy(
                selectedPlaylist = playlist,
                playlistVideosState = FeedLoadState.Loading,
            )
        }
        viewModelScope.launch {
            when (val res = repository.fetchPlaylistVideos(playlist.id)) {
                is RepoResult.Success -> _uiState.update {
                    it.copy(playlistVideosState = FeedLoadState.Success(res.data))
                }
                is RepoResult.Failure -> _uiState.update {
                    it.copy(playlistVideosState = FeedLoadState.Error(res.error))
                }
            }
        }
    }

    // ==================== Video Player ====================

    fun openVideo(video: StudyVideo) {
        playerJob?.cancel()
        _uiState.update {
            it.copy(
                activeVideo = video,
                isVideoLiked = false,
                isLikeUpdating = false,
                relatedVideosState = FeedLoadState.Loading,
            )
        }
        val currentDuration = _uiState.value.durationFilter
        playerJob = viewModelScope.launch {
            launch {
                val detailRes = repository.fetchVideoDetails(video.id)
                if (detailRes is RepoResult.Success && detailRes.data != null) {
                    _uiState.update { state ->
                        if (state.activeVideo?.id == video.id) {
                            state.copy(
                                activeVideo = detailRes.data.copy(
                                    channelAvatarUrl = detailRes.data.channelAvatarUrl ?: video.channelAvatarUrl
                                )
                            )
                        } else {
                            state
                        }
                    }
                }
            }

            if (_uiState.value.isSignedIn) {
                launch {
                    val liked = repository.getVideoLikeStatus(video.id)
                    _uiState.update { state ->
                        if (state.activeVideo?.id == video.id) state.copy(isVideoLiked = liked) else state
                    }
                }
            }

            launch {
                when (val relRes = repository.fetchRelatedEducationalVideos(video, currentDuration)) {
                    is RepoResult.Success -> _uiState.update { state ->
                        if (state.activeVideo?.id == video.id) {
                            state.copy(relatedVideosState = FeedLoadState.Success(relRes.data))
                        } else {
                            state
                        }
                    }
                    is RepoResult.Failure -> _uiState.update { state ->
                        if (state.activeVideo?.id == video.id) {
                            state.copy(relatedVideosState = FeedLoadState.Error(relRes.error))
                        } else {
                            state
                        }
                    }
                }
            }
        }
    }

    fun retryRelatedVideos() {
        val video = _uiState.value.activeVideo ?: return
        val currentDuration = _uiState.value.durationFilter
        viewModelScope.launch {
            _uiState.update { it.copy(relatedVideosState = FeedLoadState.Loading) }
            when (val res = repository.fetchRelatedEducationalVideos(video, currentDuration)) {
                is RepoResult.Success -> _uiState.update {
                    it.copy(relatedVideosState = FeedLoadState.Success(res.data))
                }
                is RepoResult.Failure -> _uiState.update {
                    it.copy(relatedVideosState = FeedLoadState.Error(res.error))
                }
            }
        }
    }

    fun toggleLikeActiveVideo() {
        val video = _uiState.value.activeVideo ?: return
        if (!_uiState.value.isSignedIn) {
            _uiState.update { it.copy(showSignInForLikeDialog = true) }
            return
        }
        if (_uiState.value.isLikeUpdating) return

        val previousLiked = _uiState.value.isVideoLiked
        val targetLiked = !previousLiked
        val currentLikes = video.likeCount

        _uiState.update { state ->
            val adjustedLikes = currentLikes?.let { count ->
                if (targetLiked) count + 1 else (count - 1).coerceAtLeast(0L)
            }
            state.copy(
                isVideoLiked = targetLiked,
                isLikeUpdating = true,
                activeVideo = state.activeVideo?.copy(likeCount = adjustedLikes),
            )
        }

        viewModelScope.launch {
            when (val res = repository.setVideoLikeRating(video.id, targetLiked)) {
                is RepoResult.Success -> {
                    _uiState.update { it.copy(isLikeUpdating = false) }
                    _snackbarMessages.tryEmit(
                        if (targetLiked) "Added to liked educational videos" else "Removed from liked videos"
                    )
                    loadLibraryData(forceReload = true)
                }
                is RepoResult.Failure -> {
                    _uiState.update { state ->
                        state.copy(
                            isVideoLiked = previousLiked,
                            isLikeUpdating = false,
                            activeVideo = state.activeVideo?.copy(likeCount = currentLikes),
                        )
                    }
                    if (res.error is YouTubeUiError.AuthRequired) {
                        handleExpiredSession()
                        _snackbarMessages.tryEmit("Please sign in with Google again.")
                    } else {
                        _snackbarMessages.tryEmit("Unable to update like right now. Please try again.")
                    }
                }
            }
        }
    }

    // ==================== Account Sheet, Privacy Policy & Theme ====================

    fun openAccountSheet() {
        _uiState.update { it.copy(showAccountSheet = true) }
    }

    fun closeAccountSheet() {
        _uiState.update { it.copy(showAccountSheet = false) }
    }

    fun openPrivacyPolicy() {
        _uiState.update { it.copy(showPrivacyPolicyDialog = true, showAccountSheet = false) }
    }

    fun closePrivacyPolicy() {
        _uiState.update { it.copy(showPrivacyPolicyDialog = false) }
    }

    fun dismissSignInForLikeDialog() {
        _uiState.update { it.copy(showSignInForLikeDialog = false) }
    }

    fun setThemeMode(mode: ThemeMode) {
        preferences.saveThemeMode(mode)
        _uiState.update { it.copy(themeMode = mode) }
    }

    // ==================== Google Sign-In ====================

    fun startYouTubeSignIn(
        activity: Activity,
        onResolutionRequired: (IntentSenderRequest) -> Unit,
    ) {
        _uiState.update {
            it.copy(
                isSigningIn = true,
                showSignInForLikeDialog = false,
            )
        }
        authManager.startYouTubeSignIn(activity) { outcome ->
            when (outcome) {
                is AuthLaunchOutcome.ImmediateToken -> {
                    completeSignInWithToken(outcome.accessToken)
                }
                is AuthLaunchOutcome.NeedsResolution -> {
                    onResolutionRequired(outcome.intentSenderRequest)
                }
                is AuthLaunchOutcome.BrowserFlowLaunched -> {
                    _uiState.update { it.copy(isSigningIn = false) }
                }
                is AuthLaunchOutcome.Failure -> {
                    _uiState.update { it.copy(isSigningIn = false) }
                    _snackbarMessages.tryEmit(outcome.message)
                }
            }
        }
    }

    fun onPlayServicesAuthResult(activity: Activity, resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK || data == null) {
            _uiState.update { it.copy(isSigningIn = false) }
            _snackbarMessages.tryEmit("Sign-in cancelled.")
            return
        }
        val tokenResult = authManager.extractAuthorizationResult(activity, data)
        tokenResult.onSuccess { accessToken ->
            completeSignInWithToken(accessToken)
        }.onFailure { err ->
            _uiState.update { it.copy(isSigningIn = false) }
            _snackbarMessages.tryEmit(err.message ?: "Unable to sign in with Google right now.")
        }
    }

    fun handleOAuthRedirectUri(uri: Uri) {
        _uiState.update { it.copy(isSigningIn = true) }
        viewModelScope.launch {
            val result = authManager.handleOAuthRedirect(uri)
            result.onSuccess { account ->
                onAccountSignedIn(account)
            }.onFailure { err ->
                _uiState.update { it.copy(isSigningIn = false) }
                _snackbarMessages.tryEmit(err.message ?: "Unable to sign in with Google right now.")
            }
        }
    }

    private fun completeSignInWithToken(accessToken: String) {
        viewModelScope.launch {
            val result = authManager.completeSessionWithAccessToken(accessToken)
            result.onSuccess { account ->
                onAccountSignedIn(account)
            }.onFailure { err ->
                _uiState.update { it.copy(isSigningIn = false) }
                _snackbarMessages.tryEmit(err.message ?: "Unable to sign in with Google right now.")
            }
        }
    }

    private fun onAccountSignedIn(account: UserAccount) {
        _uiState.update {
            it.copy(
                account = account,
                isSigningIn = false,
                showAccountSheet = false,
            )
        }
        _snackbarMessages.tryEmit("Signed in as ${account.name}")
        loadHomeFeed()
        refreshSignedInTabs()
    }

    fun signOut() {
        authManager.signOut()
        _uiState.update {
            it.copy(
                account = null,
                subscribedChannels = emptyList(),
                selectedSubscriptionChannelId = null,
                subscriptionsState = FeedLoadState.Idle,
                likedVideosState = FeedLoadState.Idle,
                playlistsState = FeedLoadState.Idle,
                isVideoLiked = false,
                showAccountSheet = false,
            )
        }
        _snackbarMessages.tryEmit("Signed out")
        loadHomeFeed()
    }

    private fun handleExpiredSession() {
        authManager.signOut()
        _uiState.update {
            it.copy(
                account = null,
                subscribedChannels = emptyList(),
                selectedSubscriptionChannelId = null,
            )
        }
    }

    private fun refreshSignedInTabs() {
        loadSubscriptions(forceReload = true)
        loadLibraryData(forceReload = true)
    }
}
