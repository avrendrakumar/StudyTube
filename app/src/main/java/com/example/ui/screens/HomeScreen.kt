package com.example.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.FeedLoadState
import com.example.data.model.StudyCategory
import com.example.data.model.StudyVideo
import com.example.data.model.VideoDurationFilter
import com.example.ui.components.CategoryChipRow
import com.example.ui.components.DurationFilterRow
import com.example.ui.components.VideoFeedCard
import com.example.ui.components.VideoFeedLoadingSkeleton
import com.example.ui.components.YouTubeErrorStateView
import com.example.viewmodel.StudyTubeUiState

@Composable
fun HomeScreen(
    uiState: StudyTubeUiState,
    onCategorySelected: (StudyCategory) -> Unit,
    onDurationSelected: (VideoDurationFilter) -> Unit,
    onRecentSearchClick: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onClearActiveSearch: () -> Unit,
    onVideoClick: (StudyVideo) -> Unit,
    onRetry: () -> Unit,
    onSignInClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        // Horizontally scrollable Education Category Chips
        CategoryChipRow(
            selectedCategory = uiState.selectedCategory,
            onCategorySelected = onCategorySelected,
        )

        // Strict Lecture Length Filter (4–20 min / 20+ min; never fetches Shorts < 4 min)
        DurationFilterRow(
            selectedDuration = uiState.durationFilter,
            showVerifiedEducatorsBadge = uiState.selectedCategory == StudyCategory.ALL &&
                uiState.activeSearchQuery.isNullOrBlank(),
            onDurationSelected = onDurationSelected,
        )

        // Recent study searches when search bar is active
        if (uiState.isSearchActive && uiState.recentSearches.isNotEmpty()) {
            RecentSearchesRow(
                searches = uiState.recentSearches,
                onSelect = onRecentSearchClick,
                onClearAll = onClearRecentSearches,
            )
        }

        // Active Search Banner
        if (!uiState.activeSearchQuery.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.search_results_for, uiState.activeSearchQuery),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onRetry,
                    modifier = Modifier.testTag("home_refresh_search_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.refresh),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = onClearActiveSearch,
                    modifier = Modifier.testTag("home_clear_search_banner_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.cd_clear_search),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        when (val feed = uiState.homeFeedState) {
            is FeedLoadState.Idle, is FeedLoadState.Loading -> {
                VideoFeedLoadingSkeleton(
                    count = 3,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            is FeedLoadState.Error -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    YouTubeErrorStateView(
                        error = feed.error,
                        onRetry = onRetry,
                        onSignInClick = onSignInClick,
                    )
                }
            }
            is FeedLoadState.Success -> {
                if (feed.data.isEmpty()) {
                    EmptyEducationFeedState(
                        onRetry = onRetry,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("home_video_feed_list"),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        items(feed.data, key = { it.id }) { video ->
                            VideoFeedCard(
                                video = video,
                                onClick = { onVideoClick(video) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentSearchesRow(
    searches: List<String>,
    onSelect: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.recent_searches),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onClearAll) {
                Text(stringResource(R.string.clear_history))
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(searches, key = { it }) { term ->
                AssistChip(
                    onClick = { onSelect(term) },
                    label = { Text(term) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    shape = RoundedCornerShape(10.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun EmptyEducationFeedState(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_study_empty_state_1796234735842),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(16.dp)),
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.empty_search_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.empty_search_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .clickable(onClick = onRetry)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.btn_retry),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
