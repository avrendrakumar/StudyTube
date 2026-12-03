package com.example.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.FeedLoadState
import com.example.data.model.StudyVideo
import com.example.ui.components.ChannelAvatar
import com.example.ui.components.CompactVideoRow
import com.example.ui.components.YouTubeErrorStateView
import com.example.ui.theme.WhatsAppGreen
import com.example.util.Formatters
import com.example.util.IntentHelper
import com.example.viewmodel.StudyTubeUiState

private val ALLOWED_YOUTUBE_HOSTS = setOf(
    "www.youtube-nocookie.com",
    "youtube-nocookie.com",
    "www.youtube.com",
    "youtube.com",
    "m.youtube.com",
    "accounts.google.com",
    "consent.youtube.com",
)

@Composable
fun VideoPlayerScreen(
    uiState: StudyTubeUiState,
    onBack: () -> Unit,
    onLikeClick: () -> Unit,
    onSelectRelatedVideo: (StudyVideo) -> Unit,
    onRetryRelated: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val video = uiState.activeVideo
    if (video == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    var isDescriptionExpanded by remember(video.id) { mutableStateOf(false) }
    var isManualFullscreen by remember { mutableStateOf(false) }
    var customFullscreenView by remember { mutableStateOf<View?>(null) }
    var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    val isInFullscreen = isManualFullscreen || customFullscreenView != null || isLandscape

    fun exitFullscreen() {
        customViewCallback?.onCustomViewHidden()
        customFullscreenView = null
        customViewCallback = null
        isManualFullscreen = false
        activity?.let { act ->
            setSystemBarsVisible(act, visible = true)
            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    fun enterManualFullscreen() {
        isManualFullscreen = true
        activity?.let { act ->
            setSystemBarsVisible(act, visible = false)
            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    // Keep system bars synced with fullscreen/landscape state
    DisposableEffect(isInFullscreen) {
        activity?.let { setSystemBarsVisible(it, visible = !isInFullscreen) }
        onDispose { }
    }

    // Always restore portrait-capable orientation & system bars when leaving the player screen
    DisposableEffect(Unit) {
        onDispose {
            activity?.let { act ->
                setSystemBarsVisible(act, visible = true)
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    BackHandler {
        if (customFullscreenView != null || isManualFullscreen) {
            exitFullscreen()
        } else {
            onBack()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (isInFullscreen) Color.Black else MaterialTheme.colorScheme.background),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Embedded YouTube Player (16:9 in portrait, full-bleed in fullscreen/landscape)
            Box(
                modifier = if (isInFullscreen) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier
                        .fillMaxWidth()
                        .background(Color.Black)
                        .statusBarsPadding()
                        .aspectRatio(16f / 9f)
                },
            ) {
                YouTubeNoCookieWebView(
                    videoId = video.id,
                    thumbnailUrl = video.thumbnailUrl,
                    onShowCustomView = { view, callback ->
                        customFullscreenView = view
                        customViewCallback = callback
                        activity?.let { act ->
                            setSystemBarsVisible(act, visible = false)
                            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        }
                    },
                    onHideCustomView = {
                        customFullscreenView = null
                        customViewCallback = null
                        if (!isManualFullscreen) {
                            activity?.let { act ->
                                setSystemBarsVisible(act, visible = true)
                                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                // Back button overlay (top-left)
                IconButton(
                    onClick = {
                        if (customFullscreenView != null || isManualFullscreen) {
                            exitFullscreen()
                        } else {
                            onBack()
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .testTag("player_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = Color.White,
                    )
                }

                // Dedicated Fullscreen / Landscape toggle overlay (top-right)
                IconButton(
                    onClick = {
                        if (isManualFullscreen || customFullscreenView != null) {
                            exitFullscreen()
                        } else {
                            enterManualFullscreen()
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .testTag("player_fullscreen_toggle"),
                ) {
                    Icon(
                        imageVector = if (isInFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                        contentDescription = if (isInFullscreen) {
                            stringResource(R.string.action_exit_fullscreen)
                        } else {
                            stringResource(R.string.action_fullscreen)
                        },
                        tint = Color.White,
                    )
                }
            }

            // Below Video: Details, Working Action Row, Related Educational Videos (NO comments)
            if (!isInFullscreen) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .testTag("player_details_and_related_list"),
                    contentPadding = PaddingValues(bottom = 28.dp),
                ) {
                    // Title, Meta & Expandable Description
                    item(key = "video_header_${video.id}") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Text(
                                text = video.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.School,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = stringResource(R.string.education_verified_badge),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }

                                val metaText = buildList {
                                    Formatters.formatCompactCount(video.viewCount, "views")?.let { add(it) }
                                    val date = Formatters.formatRelativeDate(video.publishedAt)
                                    if (date.isNotBlank()) add(date)
                                }.joinToString(" • ")

                                if (metaText.isNotEmpty()) {
                                    Text(
                                        text = metaText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // Channel Row
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                ChannelAvatar(
                                    avatarUrl = video.channelAvatarUrl,
                                    channelTitle = video.channelTitle,
                                    sizeDp = 38,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = video.channelTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            // Working Action Row: Like, Share, Ask Avrendra (WhatsApp), Fullscreen
                            PlayerActionPillRow(
                                isLiked = uiState.isVideoLiked,
                                isLikeUpdating = uiState.isLikeUpdating,
                                likeCount = video.likeCount,
                                onLikeClick = onLikeClick,
                                onShareClick = { IntentHelper.shareVideo(context, video) },
                                onAskAvrendraClick = { IntentHelper.openAskAvrendraForVideo(context, video) },
                                onFullscreenClick = { enterManualFullscreen() },
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            // Expandable Description Card
                            ExpandableDescriptionCard(
                                description = video.description,
                                expanded = isDescriptionExpanded,
                                onToggle = { isDescriptionExpanded = !isDescriptionExpanded },
                            )
                        }
                    }

                    item(key = "related_divider") {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = stringResource(R.string.up_next_education),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }

                    // Related Educational Videos (Strictly categoryId=27, NO comments)
                    when (val related = uiState.relatedVideosState) {
                        is FeedLoadState.Idle, is FeedLoadState.Loading -> {
                            item(key = "related_loading") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(strokeWidth = 2.5.dp)
                                }
                            }
                        }
                        is FeedLoadState.Error -> {
                            item(key = "related_error") {
                                YouTubeErrorStateView(
                                    error = related.error,
                                    onRetry = onRetryRelated,
                                )
                            }
                        }
                        is FeedLoadState.Success -> {
                            if (related.data.isEmpty()) {
                                item(key = "related_empty") {
                                    Text(
                                        text = stringResource(R.string.no_related_videos),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    )
                                }
                            } else {
                                items(related.data, key = { it.id }) { relatedVideo ->
                                    CompactVideoRow(
                                        video = relatedVideo,
                                        onClick = { onSelectRelatedVideo(relatedVideo) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Native WebChromeClient Fullscreen Video View Overlay
        if (customFullscreenView != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
            ) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                        }
                    },
                    update = { container ->
                        container.removeAllViews()
                        val v = customFullscreenView
                        if (v != null) {
                            (v.parent as? ViewGroup)?.removeView(v)
                            container.addView(
                                v,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                ),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun PlayerActionPillRow(
    isLiked: Boolean,
    isLikeUpdating: Boolean,
    likeCount: Long?,
    onLikeClick: () -> Unit,
    onShareClick: () -> Unit,
    onAskAvrendraClick: () -> Unit,
    onFullscreenClick: () -> Unit,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        // 1. Like Button (Calls YouTube API or prompts sign-in)
        item(key = "action_like") {
            val likeLabel = Formatters.formatCompactCount(likeCount)
                ?: if (isLiked) stringResource(R.string.action_liked) else stringResource(R.string.action_like)
            Surface(
                onClick = onLikeClick,
                enabled = !isLikeUpdating,
                shape = RoundedCornerShape(22.dp),
                color = if (isLiked) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                modifier = Modifier
                    .height(40.dp)
                    .testTag("player_like_button"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp),
                ) {
                    Icon(
                        imageVector = if (isLiked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                        contentDescription = stringResource(R.string.action_like),
                        tint = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = likeLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        // 2. Share Button (Native Android Share Sheet)
        item(key = "action_share") {
            Surface(
                onClick = onShareClick,
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .height(40.dp)
                    .testTag("player_share_button"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = stringResource(R.string.action_share),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_share),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        // 3. "Ask Avrendra" WhatsApp Button (Pre-filled with video title)
        item(key = "action_ask_avrendra") {
            Surface(
                onClick = onAskAvrendraClick,
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                border = BorderStroke(1.dp, WhatsAppGreen.copy(alpha = 0.4f)),
                modifier = Modifier
                    .height(40.dp)
                    .testTag("player_ask_avrendra_button"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp),
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_whatsapp),
                        contentDescription = stringResource(R.string.action_ask_avrendra),
                        tint = WhatsAppGreen,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_ask_avrendra),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }
        }

        // 4. Fullscreen Button
        item(key = "action_fullscreen") {
            Surface(
                onClick = onFullscreenClick,
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .height(40.dp)
                    .testTag("player_fullscreen_pill_button"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Fullscreen,
                        contentDescription = stringResource(R.string.action_fullscreen),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.action_fullscreen),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandableDescriptionCard(
    description: String,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val body = description.ifBlank { "Educational lecture streamed directly from YouTube." }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable(onClick = onToggle)
            .testTag("player_description_card"),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = stringResource(R.string.description_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (expanded) stringResource(R.string.show_less) else "...${stringResource(R.string.show_more)}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubeNoCookieWebView(
    videoId: String,
    thumbnailUrl: String,
    onShowCustomView: (View, WebChromeClient.CustomViewCallback) -> Unit,
    onHideCustomView: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val safeVideoId = remember(videoId) { videoId.takeIf { Formatters.isValidVideoId(it) } }
    val embedUrl = remember(safeVideoId) {
        safeVideoId?.let {
            "https://www.youtube-nocookie.com/embed/$it?rel=0&modestbranding=1&playsinline=1"
        }
    }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var lastLoadedUrl by remember { mutableStateOf<String?>(null) }
    var webViewGeneration by remember { mutableIntStateOf(0) }
    var useSoftwareLayer by remember { mutableStateOf(isVirtualizedEmulator()) }
    var rendererCrashed by remember(videoId) { mutableStateOf(false) }

    fun safelyDestroyWebView(target: WebView?) {
        if (target == null) return
        try {
            (target.parent as? ViewGroup)?.removeView(target)
            target.stopLoading()
            target.onPause()
            target.webChromeClient = null
            target.loadUrl("about:blank")
            target.removeAllViews()
            target.destroy()
        } catch (_: Exception) {
            // Ignore cleanup exceptions on already-terminated renderers
        }
    }

    // Sync WebView with Activity lifecycle (prevents background renderer termination)
    DisposableEffect(lifecycleOwner, webViewGeneration) {
        val observer = LifecycleEventObserver { _, event ->
            val current = webViewRef ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_RESUME -> current.onResume()
                Lifecycle.Event.ON_PAUSE -> current.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            safelyDestroyWebView(webViewRef)
            webViewRef = null
            lastLoadedUrl = null
        }
    }

    if (embedUrl == null || safeVideoId == null) {
        Box(modifier = modifier.background(Color.Black), contentAlignment = Alignment.Center) {
            Text("Invalid YouTube video ID", color = Color.White)
        }
        return
    }

    if (rendererCrashed) {
        Box(
            modifier = modifier.background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbnailUrl.isNotBlank()) {
                AsyncImage(
                    model = thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.35f,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(16.dp),
            ) {
                Text(
                    text = "Video player renderer restarted",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            rendererCrashed = false
                            useSoftwareLayer = true
                            webViewGeneration++
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.testTag("player_reload_button"),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reload Player")
                    }
                    OutlinedButton(
                        onClick = {
                            IntentHelper.openExternalUrl(
                                context,
                                "https://www.youtube.com/watch?v=$safeVideoId",
                            )
                        },
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.65f)),
                        modifier = Modifier.testTag("player_open_external_button"),
                    ) {
                        Icon(
                            Icons.Filled.OpenInNew,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open YouTube", color = Color.White)
                    }
                }
            }
        }
        return
    }

    key(webViewGeneration) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    setBackgroundColor(android.graphics.Color.BLACK)
                    if (useSoftwareLayer) {
                        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                    }
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        databaseEnabled = true
                        cacheMode = WebSettings.LOAD_DEFAULT
                        mediaPlaybackRequiresUserGesture = false
                        javaScriptCanOpenWindowsAutomatically = false
                        setSupportMultipleWindows(false)
                        loadWithOverviewMode = true
                        useWideViewPort = true
                        builtInZoomControls = false
                        displayZoomControls = false
                        allowFileAccess = false
                        allowContentAccess = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean {
                            val uri = request?.url ?: return true
                            val scheme = uri.scheme?.lowercase()
                            if (scheme != "https") return true
                            val host = uri.host?.lowercase().orEmpty()
                            if (host in ALLOWED_YOUTUBE_HOSTS) {
                                return false
                            }
                            IntentHelper.openExternalUrl(context, uri.toString())
                            return true
                        }

                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: RenderProcessGoneDetail?,
                        ): Boolean {
                            // Always return true so Chromium renderer crashes never kill the app
                            safelyDestroyWebView(view)
                            if (webViewRef === view) {
                                webViewRef = null
                            }
                            lastLoadedUrl = null
                            if (!useSoftwareLayer) {
                                // Auto-recover once using software rendering (avoids emulator GPU rendernode failures)
                                useSoftwareLayer = true
                                webViewGeneration++
                            } else {
                                rendererCrashed = true
                            }
                            return true
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                            if (view != null && callback != null) {
                                onShowCustomView(view, callback)
                            }
                        }

                        override fun onHideCustomView() {
                            onHideCustomView()
                        }
                    }
                    webViewRef = this
                    lastLoadedUrl = embedUrl
                    loadUrl(embedUrl, mapOf("Referer" to "https://www.youtube-nocookie.com"))
                }
            },
            update = { webView ->
                if (lastLoadedUrl != embedUrl) {
                    lastLoadedUrl = embedUrl
                    webView.loadUrl(embedUrl, mapOf("Referer" to "https://www.youtube-nocookie.com"))
                }
            },
            modifier = modifier.testTag("youtube_webview_player"),
        )
    }
}

private fun setSystemBarsVisible(activity: Activity, visible: Boolean) {
    val window = activity.window ?: return
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    controller.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    if (visible) {
        controller.show(WindowInsetsCompat.Type.systemBars())
    } else {
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun isVirtualizedEmulator(): Boolean {
    return Build.FINGERPRINT.contains("generic", ignoreCase = true) ||
        Build.FINGERPRINT.contains("emulator", ignoreCase = true) ||
        Build.MODEL.contains("Emulator", ignoreCase = true) ||
        Build.MODEL.contains("Android SDK built for", ignoreCase = true) ||
        Build.HARDWARE.contains("ranchu", ignoreCase = true) ||
        Build.HARDWARE.contains("goldfish", ignoreCase = true)
}
