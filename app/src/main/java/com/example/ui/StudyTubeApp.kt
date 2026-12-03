package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.ui.components.AccountAndPreferencesSheet
import com.example.ui.components.PrivacyPolicyDialog
import com.example.ui.components.SignInPromptDialog
import com.example.ui.components.StudyTubeTopBar
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.PlaylistDetailScreen
import com.example.ui.screens.SubscriptionsScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.theme.StudyTubeTheme
import com.example.util.IntentHelper
import com.example.viewmodel.StudyTubeViewModel

object StudyTubeRoutes {
    const val HOME = "home"
    const val SUBSCRIPTIONS = "subscriptions"
    const val LIBRARY = "library"
    const val PLAYER = "player"
    const val PLAYLIST_DETAIL = "playlist_detail"
}

private data class StudyNavTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val MAIN_TABS = listOf(
    StudyNavTab(
        route = StudyTubeRoutes.HOME,
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_tab_home",
    ),
    StudyNavTab(
        route = StudyTubeRoutes.SUBSCRIPTIONS,
        labelRes = R.string.nav_subscriptions,
        selectedIcon = Icons.Filled.Subscriptions,
        unselectedIcon = Icons.Outlined.Subscriptions,
        testTag = "nav_tab_subscriptions",
    ),
    StudyNavTab(
        route = StudyTubeRoutes.LIBRARY,
        labelRes = R.string.nav_you,
        selectedIcon = Icons.Filled.AccountCircle,
        unselectedIcon = Icons.Outlined.AccountCircle,
        testTag = "nav_tab_you",
    ),
)

@Composable
fun StudyTubeApp(
    viewModel: StudyTubeViewModel,
    onRequestYouTubeSignIn: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: StudyTubeRoutes.HOME
    val isTopLevelRoute = currentRoute in setOf(
        StudyTubeRoutes.HOME,
        StudyTubeRoutes.SUBSCRIPTIONS,
        StudyTubeRoutes.LIBRARY,
    )

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    StudyTubeTheme(themeMode = uiState.themeMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    if (isTopLevelRoute) {
                        StudyTubeTopBar(
                            isSearchActive = uiState.isSearchActive,
                            searchInput = uiState.searchInput,
                            account = uiState.account,
                            onWhatsAppClick = { IntentHelper.openWhatsAppAvrendra(context) },
                            onSearchOpen = {
                                if (currentRoute != StudyTubeRoutes.HOME) {
                                    navigateToTab(StudyTubeRoutes.HOME)
                                }
                                viewModel.openSearch()
                            },
                            onSearchClose = { viewModel.closeSearch() },
                            onSearchInputChanged = { viewModel.onSearchInputChanged(it) },
                            onSearchSubmit = { viewModel.submitSearch() },
                            onProfileClick = { viewModel.openAccountSheet() },
                        )
                    }
                },
                bottomBar = {
                    if (isTopLevelRoute && !useNavRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp,
                        ) {
                            MAIN_TABS.forEach { tab ->
                                val selected = currentRoute == tab.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToTab(tab.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes),
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(tab.labelRes),
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.onSurface,
                                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                        indicatorColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                    modifier = Modifier.testTag(tab.testTag),
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (isTopLevelRoute && useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ) {
                            MAIN_TABS.forEach { tab ->
                                val selected = currentRoute == tab.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateToTab(tab.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes),
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(tab.labelRes),
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    },
                                    modifier = Modifier.testTag(tab.testTag),
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        NavHost(
                            navController = navController,
                            startDestination = StudyTubeRoutes.HOME,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            composable(StudyTubeRoutes.HOME) {
                                HomeScreen(
                                    uiState = uiState,
                                    onCategorySelected = { viewModel.selectCategory(it) },
                                    onDurationSelected = { viewModel.selectDurationFilter(it) },
                                    onRecentSearchClick = { viewModel.submitSearch(it) },
                                    onClearRecentSearches = { viewModel.clearRecentSearches() },
                                    onClearActiveSearch = { viewModel.closeSearch() },
                                    onVideoClick = { video ->
                                        viewModel.openVideo(video)
                                        navController.navigate(StudyTubeRoutes.PLAYER)
                                    },
                                    onRetry = { viewModel.loadHomeFeed() },
                                    onSignInClick = onRequestYouTubeSignIn,
                                )
                            }

                            composable(StudyTubeRoutes.SUBSCRIPTIONS) {
                                SubscriptionsScreen(
                                    uiState = uiState,
                                    onSignInClick = onRequestYouTubeSignIn,
                                    onChannelSelect = { viewModel.selectSubscriptionChannel(it) },
                                    onVideoClick = { video ->
                                        viewModel.openVideo(video)
                                        navController.navigate(StudyTubeRoutes.PLAYER)
                                    },
                                    onRefresh = { viewModel.loadSubscriptions(forceReload = true) },
                                )
                            }

                            composable(StudyTubeRoutes.LIBRARY) {
                                LibraryScreen(
                                    uiState = uiState,
                                    onSignInClick = onRequestYouTubeSignIn,
                                    onSignOutClick = { viewModel.signOut() },
                                    onRefreshLibrary = { viewModel.loadLibraryData(forceReload = true) },
                                    onVideoClick = { video ->
                                        viewModel.openVideo(video)
                                        navController.navigate(StudyTubeRoutes.PLAYER)
                                    },
                                    onPlaylistClick = { playlist ->
                                        viewModel.openPlaylist(playlist)
                                        navController.navigate(StudyTubeRoutes.PLAYLIST_DETAIL)
                                    },
                                    onWhatsAppClick = { IntentHelper.openWhatsAppAvrendra(context) },
                                    onPrivacyPolicyClick = { viewModel.openPrivacyPolicy() },
                                )
                            }

                            composable(StudyTubeRoutes.PLAYLIST_DETAIL) {
                                PlaylistDetailScreen(
                                    playlist = uiState.selectedPlaylist,
                                    videosState = uiState.playlistVideosState,
                                    onBack = { navController.popBackStack() },
                                    onVideoClick = { video ->
                                        viewModel.openVideo(video)
                                        navController.navigate(StudyTubeRoutes.PLAYER)
                                    },
                                    onRetry = {
                                        uiState.selectedPlaylist?.let { viewModel.openPlaylist(it) }
                                    },
                                )
                            }

                            composable(StudyTubeRoutes.PLAYER) {
                                VideoPlayerScreen(
                                    uiState = uiState,
                                    onBack = { navController.popBackStack() },
                                    onLikeClick = { viewModel.toggleLikeActiveVideo() },
                                    onSelectRelatedVideo = { relatedVideo ->
                                        viewModel.openVideo(relatedVideo)
                                    },
                                    onRetryRelated = { viewModel.retryRelatedVideos() },
                                )
                            }
                        }
                    }
                }
            }

            // Clean Account, Appearance, Support & Privacy Sheet (zero API key / developer UI)
            if (uiState.showAccountSheet) {
                AccountAndPreferencesSheet(
                    account = uiState.account,
                    isSigningIn = uiState.isSigningIn,
                    themeMode = uiState.themeMode,
                    onDismiss = { viewModel.closeAccountSheet() },
                    onSignInClick = onRequestYouTubeSignIn,
                    onSignOutClick = { viewModel.signOut() },
                    onThemeModeChange = { viewModel.setThemeMode(it) },
                    onWhatsAppClick = { IntentHelper.openWhatsAppAvrendra(context) },
                    onPrivacyPolicyClick = { viewModel.openPrivacyPolicy() },
                )
            }

            // Privacy Policy Modal Dialog
            if (uiState.showPrivacyPolicyDialog) {
                PrivacyPolicyDialog(
                    onDismiss = { viewModel.closePrivacyPolicy() },
                    onContactSupport = { IntentHelper.openWhatsAppAvrendra(context) },
                )
            }

            // Prompt Google sign-in if signed-out user taps Like on a lecture
            if (uiState.showSignInForLikeDialog) {
                SignInPromptDialog(
                    onSignIn = onRequestYouTubeSignIn,
                    onDismiss = { viewModel.dismissSignInForLikeDialog() },
                )
            }
        }
    }
}
