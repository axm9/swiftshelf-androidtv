package com.swiftshelf

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.DrawerValue as TvDrawerValue
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.NavigationDrawer
import androidx.tv.material3.rememberDrawerState as rememberTvDrawerState
import coil.Coil
import coil.ImageLoader
import coil.compose.rememberAsyncImagePainter
import com.swiftshelf.data.model.LibraryFile
import com.swiftshelf.data.model.LibraryItem
import com.swiftshelf.data.model.LibrarySummary
import com.swiftshelf.data.model.PodcastEpisode
import com.swiftshelf.data.network.RetrofitClient
import com.swiftshelf.ui.screens.*
import com.swiftshelf.ui.theme.SwiftShelfTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.Call

class MainActivity : ComponentActivity() {

    private val viewModel: SwiftShelfViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Shared Coil ImageLoader delegating dynamically to RetrofitClient's active OkHttpClient
        Coil.setImageLoader(
            ImageLoader.Builder(applicationContext)
                .callFactory(Call.Factory { request -> RetrofitClient.getOkHttpClient().newCall(request) })
                .crossfade(true)
                .build()
        )

        setContent {
            // Keep screen awake ONLY while audio is actively playing so Android TV's bright
            // Daydream/Backdrop screensaver does not override OLED pure-black mode; releasing
            // the flag on pause or Sleep Timer lets the Shield & OLED TV sleep normally.
            val isPlaying by viewModel.isPlaying.collectAsState()
            DisposableEffect(isPlaying) {
                if (isPlaying) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                onDispose {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            SwiftShelfTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    SwiftShelfApp(viewModel)
                }
            }
        }
    }
}

@Composable
fun SwiftShelfApp(viewModel: SwiftShelfViewModel) {
    val uiState by viewModel.uiState.collectAsState()

    Box(modifier = Modifier.fillMaxSize()) {
        when (uiState) {
            is SwiftShelfViewModel.UiState.Loading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }

            is SwiftShelfViewModel.UiState.Login -> {
                val serverName by viewModel.serverName.collectAsState()
                val hostUrl by viewModel.hostUrl.collectAsState()
                val autoDefaultLocalPort by viewModel.autoDefaultLocalPort.collectAsState()
                val apiKey by viewModel.apiKey.collectAsState()
                val username by viewModel.username.collectAsState()
                val password by viewModel.password.collectAsState()
                val authType by viewModel.authType.collectAsState()
                val isConnecting by viewModel.isConnecting.collectAsState()
                val isAddingServer by viewModel.isAddingServer.collectAsState()
                val savedServers by viewModel.servers.collectAsState()
                val activeServerId by viewModel.activeServerId.collectAsState()
                val errorMessage by viewModel.errorMessage.collectAsState()

                LoginScreen(
                    serverName = serverName,
                    hostUrl = hostUrl,
                    autoDefaultLocalPort = autoDefaultLocalPort,
                    apiKey = apiKey,
                    username = username,
                    password = password,
                    authType = authType,
                    isLoading = isConnecting,
                    isAddingServer = isAddingServer,
                    savedServers = savedServers,
                    activeServerId = activeServerId,
                    errorMessage = errorMessage,
                    onServerNameChange = viewModel::updateServerName,
                    onHostUrlChange = viewModel::updateHostUrl,
                    onAutoDefaultLocalPortChange = viewModel::updateAutoDefaultLocalPort,
                    onApiKeyChange = viewModel::updateApiKey,
                    onUsernameChange = viewModel::updateUsername,
                    onPasswordChange = viewModel::updatePassword,
                    onAuthTypeChange = viewModel::updateAuthType,
                    onConnectClick = viewModel::connectToServer,
                    onCancelAddServer = viewModel::cancelAddServer,
                    onSwitchSavedServer = viewModel::switchServer,
                    onRemoveSavedServer = viewModel::removeServer
                )
            }

            is SwiftShelfViewModel.UiState.LibrarySelection -> {
                val libraries by viewModel.libraries.collectAsState()
                val selectedLibraryIds by viewModel.selectedLibraryIds.collectAsState()

                LibrarySelectionScreen(
                    libraries = libraries,
                    selectedLibraryIds = selectedLibraryIds,
                    onLibraryToggle = viewModel::toggleLibrarySelection,
                    onContinue = viewModel::confirmLibrarySelection
                )
            }

            is SwiftShelfViewModel.UiState.Main -> {
                MainAppContent(viewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalTvMaterial3Api::class)
@Composable
fun MainAppContent(viewModel: SwiftShelfViewModel) {
    val currentTab by viewModel.currentTab.collectAsState()
    val selectedItem by viewModel.selectedItem.collectAsState()
    val selectedEpisodeProgress by viewModel.selectedEpisodeProgress.collectAsState()
    val selectedSeries by viewModel.selectedSeries.collectAsState()
    val selectedCollection by viewModel.selectedCollection.collectAsState()
    val selectedAuthor by viewModel.selectedAuthor.collectAsState()
    val isLoadingSeries by viewModel.isLoadingSeries.collectAsState()
    val isLoadingLibrary by viewModel.isLoadingLibrary.collectAsState()
    val mainErrorMessage by viewModel.mainErrorMessage.collectAsState()
    val hostUrl by viewModel.hostUrl.collectAsState()
    val userInitial by viewModel.userInitial.collectAsState()
    val servers by viewModel.servers.collectAsState()
    val activeServer by viewModel.activeServer.collectAsState()
    val libraries by viewModel.libraries.collectAsState()
    val selectedLibraryIds by viewModel.selectedLibraryIds.collectAsState()
    val currentLibraryId by viewModel.currentLibraryId.collectAsState()
    val currentLibrary = libraries.firstOrNull { it.id == currentLibraryId }

    val currentItem by viewModel.currentItem.collectAsState()
    val currentEpisode by viewModel.currentEpisode.collectAsState()
    val isAudioPlaying by viewModel.isPlaying.collectAsState()

    val drawerState = rememberTvDrawerState(initialValue = TvDrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val firstCarouselFocusRequester = remember { FocusRequester() }

    // Overlay visibility states
    var showPlayer by remember { mutableStateOf(false) }
    var playerItem by remember { mutableStateOf<LibraryItem?>(null) }

    var showEpubReader by remember { mutableStateOf(false) }
    var ebookItem by remember { mutableStateOf<LibraryItem?>(null) }
    var ebookFile by remember { mutableStateOf<LibraryFile?>(null) }

    var showSettings by remember { mutableStateOf(false) }
    var showServersDialog by remember { mutableStateOf(false) }

    LaunchedEffect(mainErrorMessage) {
        mainErrorMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            viewModel.clearMainError()
        }
    }

    LaunchedEffect(currentItem) {
        if (currentItem != null) {
            playerItem = currentItem
        }
    }

    val openDrawer: () -> Unit = {
        scope.launch { drawerState.setValue(TvDrawerValue.Open) }
    }
    val closeDrawer: () -> Unit = {
        scope.launch { drawerState.setValue(TvDrawerValue.Closed) }
    }

    val recentItems by viewModel.recentItems.collectAsState()
    val continueListeningItems by viewModel.continueListeningItems.collectAsState()
    val filteredLibraryItems by viewModel.filteredLibraryItems.collectAsState()
    val totalLibraryItemCount by viewModel.totalLibraryItemCount.collectAsState()
    val hasMoreLibraryItems by viewModel.hasMoreLibraryItems.collectAsState()
    val isLoadingMoreItems by viewModel.isLoadingMoreItems.collectAsState()
    val sortOption by viewModel.librarySortOption.collectAsState()
    val filterOption by viewModel.libraryFilterOption.collectAsState()

    val hasBlockingOverlay = showPlayer || showEpubReader || showSettings || showServersDialog ||
        selectedItem != null || selectedSeries != null || selectedCollection != null || selectedAuthor != null

    val hasAnyItems = recentItems.isNotEmpty() || continueListeningItems.isNotEmpty() || filteredLibraryItems.isNotEmpty()

    LaunchedEffect(currentTab, currentLibraryId, activeServer?.id, drawerState.currentValue, hasBlockingOverlay, hasAnyItems) {
        if (currentTab == 1 && drawerState.currentValue == TvDrawerValue.Closed && !hasBlockingOverlay && hasAnyItems) {
            delay(100)
            try {
                firstCarouselFocusRequester.requestFocus()
            } catch (_: IllegalStateException) {
                // Focus requester not attached yet
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavigationDrawer(
            drawerState = drawerState,
            drawerContent = { drawerValue ->
                TvDrawerContent(
                    drawerValue = drawerValue,
                    userInitial = userInitial,
                    libraries = libraries,
                    selectedLibraryIds = selectedLibraryIds,
                    currentLibraryId = currentLibraryId,
                    currentTab = currentTab,
                    showSettings = showSettings,
                    showServers = showServersDialog,
                    currentItem = currentItem,
                    onServersClick = {
                        showServersDialog = true
                        closeDrawer()
                    },
                    onLibraryClick = { libraryId ->
                        viewModel.setCurrentLibrary(libraryId)
                        viewModel.setCurrentTab(1)
                        closeDrawer()
                    },
                    onSearchClick = {
                        viewModel.setCurrentTab(0)
                        closeDrawer()
                    },
                    onSeriesClick = {
                        viewModel.setCurrentTab(2)
                        closeDrawer()
                    },
                    onCollectionsClick = {
                        viewModel.setCurrentTab(3)
                        closeDrawer()
                    },
                    onAuthorsClick = {
                        viewModel.setCurrentTab(4)
                        closeDrawer()
                    },
                    onNowPlayingClick = {
                        if (currentItem != null) {
                            playerItem = currentItem
                        }
                        showPlayer = true
                        closeDrawer()
                    },
                    onSettingsClick = {
                        showSettings = true
                        closeDrawer()
                    }
                )
            }
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) }
                ) { paddingValues ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                    ) {
                        when (currentTab) {
                            0 -> {
                                val searchQuery by viewModel.searchQuery.collectAsState()
                                val searchResults by viewModel.searchResults.collectAsState()
                                val isSearching by viewModel.isSearching.collectAsState()

                                SearchScreen(
                                    searchQuery = searchQuery,
                                    searchResults = searchResults,
                                    isSearching = isSearching,
                                    hostUrl = hostUrl,
                                    onSearchQueryChange = viewModel::updateSearchQuery,
                                    onSearch = viewModel::performSearch,
                                    onItemClick = viewModel::selectItem,
                                    onSeriesClick = viewModel::selectSeries,
                                    onNarratorClick = viewModel::searchByNarrator,
                                    onRequestOpenDrawer = openDrawer
                                )
                            }

                            1 -> {
                                val progressBarColor by viewModel.progressBarColor.collectAsState()

                                LibraryBrowseScreen(
                                    serverName = activeServer?.displayName,
                                    libraryName = currentLibrary?.name,
                                    libraryMediaType = currentLibrary?.mediaType,
                                    firstItemFocusRequester = firstCarouselFocusRequester,
                                    recentItems = recentItems,
                                    continueListeningItems = continueListeningItems,
                                    allLibraryItems = filteredLibraryItems,
                                    totalLibraryItemCount = totalLibraryItemCount,
                                    hasMoreLibraryItems = hasMoreLibraryItems,
                                    isLoadingMoreItems = isLoadingMoreItems,
                                    sortOption = sortOption,
                                    filterOption = filterOption,
                                    isLoading = isLoadingLibrary,
                                    hostUrl = hostUrl,
                                    progressBarColor = progressBarColor,
                                    onItemClick = viewModel::selectItem,
                                    onSortOptionChange = viewModel::setLibrarySortOption,
                                    onFilterOptionChange = viewModel::setLibraryFilterOption,
                                    onLoadMoreItems = viewModel::loadMoreLibraryItems,
                                    onRequestOpenDrawer = openDrawer
                                )
                            }

                            2 -> {
                                val librarySeries by viewModel.librarySeries.collectAsState()
                                val totalSeriesCount by viewModel.totalSeriesCount.collectAsState()
                                val hasMoreSeries by viewModel.hasMoreSeries.collectAsState()
                                val isLoadingSeriesList by viewModel.isLoadingSeriesList.collectAsState()

                                SeriesBrowseScreen(
                                    libraryName = currentLibrary?.name,
                                    seriesList = librarySeries,
                                    totalSeriesCount = totalSeriesCount,
                                    hasMoreSeries = hasMoreSeries,
                                    isLoading = isLoadingSeriesList,
                                    hostUrl = hostUrl,
                                    onSeriesClick = viewModel::openSeries,
                                    onLoadMore = viewModel::loadMoreSeries,
                                    onRequestOpenDrawer = openDrawer
                                )
                            }

                            3 -> {
                                val collections by viewModel.libraryCollections.collectAsState()
                                val isLoadingCollections by viewModel.isLoadingCollections.collectAsState()

                                CollectionsBrowseScreen(
                                    libraryName = currentLibrary?.name,
                                    collections = collections,
                                    isLoading = isLoadingCollections,
                                    hostUrl = hostUrl,
                                    onCollectionClick = viewModel::openCollection,
                                    onRequestOpenDrawer = openDrawer
                                )
                            }

                            4 -> {
                                val authors by viewModel.libraryAuthors.collectAsState()
                                val isLoadingAuthors by viewModel.isLoadingAuthors.collectAsState()

                                AuthorsBrowseScreen(
                                    libraryName = currentLibrary?.name,
                                    authors = authors,
                                    isLoading = isLoadingAuthors,
                                    hostUrl = hostUrl,
                                    onAuthorClick = { author -> viewModel.openAuthor(author.id, author.name) },
                                    onRequestOpenDrawer = openDrawer
                                )
                            }
                        }

                        // Compact Now Playing quick-jump pill when browsing while audio is loaded
                        if (currentItem != null && !showPlayer && !showEpubReader) {
                            NowPlayingQuickPill(
                                item = currentItem!!,
                                episode = currentEpisode,
                                isPlaying = isAudioPlaying,
                                hostUrl = hostUrl,
                                onClick = {
                                    playerItem = currentItem
                                    showPlayer = true
                                },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 18.dp, end = 28.dp)
                            )
                        }

                        if (isLoadingSeries) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.4f)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                }

                selectedItem?.let { item ->
                    BookDetailsDialog(
                        item = item,
                        hostUrl = hostUrl,
                        episodeProgressMap = selectedEpisodeProgress,
                        onDismiss = viewModel::dismissItemDetails,
                        onPlayClick = if (item.hasAudio && !item.isPodcast) {
                            {
                                playerItem = item
                                viewModel.playItem(item)
                                viewModel.dismissItemDetails()
                                showPlayer = true
                            }
                        } else null,
                        onPlayFromChapter = if (item.hasAudio && !item.isPodcast) {
                            { startTimeSeconds ->
                                playerItem = item
                                viewModel.playItemFromTime(item, startTimeSeconds)
                                viewModel.dismissItemDetails()
                                showPlayer = true
                            }
                        } else null,
                        onPlayEpisode = if (item.isPodcast) {
                            { episode ->
                                playerItem = item
                                viewModel.playEpisode(item, episode)
                                viewModel.dismissItemDetails()
                                showPlayer = true
                            }
                        } else null,
                        onReadClick = if (item.hasEbook) {
                            {
                                item.ebookFile?.let { file ->
                                    ebookItem = item
                                    ebookFile = file
                                    showEpubReader = true
                                    viewModel.dismissItemDetails()
                                }
                            }
                        } else null,
                        onAddToQueue = if (item.hasAudio && !item.isPodcast) {
                            { viewModel.addToQueue(item) }
                        } else null,
                        onToggleFinished = if (!item.isPodcast) {
                            { viewModel.toggleItemFinished(item) }
                        } else null,
                        onSeriesClick = { seriesId ->
                            viewModel.dismissItemDetails()
                            viewModel.selectSeries(seriesId)
                        },
                        onAuthorClick = { authorId, authorName ->
                            viewModel.dismissItemDetails()
                            viewModel.openAuthor(authorId, authorName)
                        }
                    )
                }

                selectedSeries?.let { series ->
                    SeriesDialog(
                        series = series,
                        hostUrl = hostUrl,
                        onDismiss = viewModel::dismissSeriesDetails,
                        onBookClick = { bookId ->
                            viewModel.dismissSeriesDetails()
                            viewModel.selectItemById(bookId)
                        }
                    )
                }

                selectedCollection?.let { collection ->
                    CollectionDialog(
                        collection = collection,
                        hostUrl = hostUrl,
                        onDismiss = viewModel::dismissCollection,
                        onBookClick = { book ->
                            viewModel.dismissCollection()
                            viewModel.selectItem(book)
                        }
                    )
                }

                selectedAuthor?.let { author ->
                    AuthorDialog(
                        author = author,
                        hostUrl = hostUrl,
                        onDismiss = viewModel::dismissAuthor,
                        onBookClick = { book ->
                            viewModel.dismissAuthor()
                            viewModel.selectItem(book)
                        }
                    )
                }
            }
        }

        // Fullscreen Media Player
        if (showPlayer && playerItem != null) {
            val isPlaying by viewModel.isPlaying.collectAsState()
            val currentTimeMs by viewModel.currentTime.collectAsState()
            val durationMs by viewModel.duration.collectAsState()
            val playbackSpeed by viewModel.playbackSpeed.collectAsState()
            val skipBackSec by viewModel.skipBackwardSeconds.collectAsState()
            val skipFwdSec by viewModel.skipForwardSeconds.collectAsState()
            val oledBlackoutMins by viewModel.oledBlackoutMinutes.collectAsState()
            val sleepTimerState by viewModel.sleepTimerState.collectAsState()
            val loadingStatus by viewModel.playbackLoadingStatus.collectAsState()
            val bookmarks by viewModel.currentItemBookmarks.collectAsState()
            val queue by viewModel.playbackQueue.collectAsState()
            val audioOutputMode by viewModel.audioOutputMode.collectAsState()
            val skipSilenceEnabled by viewModel.skipSilenceEnabled.collectAsState()
            val speechBoostDb by viewModel.speechBoostDb.collectAsState()

            // Its own window, so remote keys can never reach the page behind the player
            Dialog(
                onDismissRequest = { showPlayer = false },
                properties = DialogProperties(
                    dismissOnClickOutside = false,
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false
                )
            ) {
                MediaPlayerScreen(
                    item = playerItem,
                    episode = currentEpisode,
                    isPlaying = isPlaying,
                    currentTimeMs = currentTimeMs,
                    durationMs = durationMs,
                    playbackSpeed = playbackSpeed,
                    skipBackwardSeconds = skipBackSec,
                    skipForwardSeconds = skipFwdSec,
                    oledBlackoutMinutes = oledBlackoutMins,
                    sleepTimerState = sleepTimerState,
                    loadingStatus = loadingStatus,
                    bookmarks = bookmarks,
                    queue = queue,
                    audioOutputMode = audioOutputMode,
                    skipSilenceEnabled = skipSilenceEnabled,
                    speechBoostDb = speechBoostDb,
                    hostUrl = hostUrl,
                    onDismiss = { showPlayer = false },
                    onPlayPause = viewModel::playPause,
                    onSkipBackward = viewModel::skipBackward,
                    onSkipForward = viewModel::skipForward,
                    onPreviousTrack = viewModel::previousTrack,
                    onNextTrack = viewModel::nextTrack,
                    onSpeedDecrease = viewModel::decreaseSpeed,
                    onSpeedIncrease = viewModel::increaseSpeed,
                    onSeek = viewModel::seekTo,
                    onSetSleepTimerMinutes = viewModel::setSleepTimerMinutes,
                    onSetSleepTimerEndOfChapter = viewModel::setSleepTimerEndOfChapter,
                    onCancelSleepTimer = viewModel::cancelSleepTimer,
                    onAddBookmark = { viewModel.addBookmarkAtCurrentTime() },
                    onDeleteBookmark = viewModel::deleteBookmark,
                    onPlayQueuedItem = { queued ->
                        playerItem = queued
                        viewModel.playQueuedItem(queued)
                    },
                    onRemoveFromQueue = viewModel::removeFromQueue,
                    onClearQueue = viewModel::clearQueue,
                    onAudioOutputModeChange = viewModel::updateAudioOutputMode,
                    onSkipSilenceToggle = viewModel::updateSkipSilenceEnabled,
                    onSpeechBoostChange = viewModel::updateSpeechBoostDb
                )
            }
        }

        // Fullscreen EPUB Reader
        if (showEpubReader && ebookItem != null && ebookFile != null) {
            val epubTheme by viewModel.epubTheme.collectAsState()
            val epubFontSizeSp by viewModel.epubFontSizeSp.collectAsState()
            val activeEbookItem = ebookItem!!

            EpubReaderScreen(
                item = activeEbookItem,
                ebookFile = ebookFile!!,
                initialSpreadIndex = remember(activeEbookItem.id) { viewModel.getSavedEpubSpread(activeEbookItem.id) },
                theme = epubTheme,
                fontSizeSp = epubFontSizeSp,
                downloadEbook = viewModel::downloadEbook,
                onSpreadChanged = { spread -> viewModel.saveEpubSpread(activeEbookItem.id, spread) },
                onThemeChange = viewModel::updateEpubTheme,
                onFontSizeChange = viewModel::updateEpubFontSizeSp,
                onDismiss = {
                    showEpubReader = false
                    ebookItem = null
                    ebookFile = null
                }
            )
        }

        // Quick Server Switcher Dialog
        if (showServersDialog) {
            ServerSwitcherDialog(
                servers = servers,
                activeServerId = activeServer?.id,
                onSelectServer = { serverId ->
                    showPlayer = false
                    showEpubReader = false
                    playerItem = null
                    viewModel.switchServer(serverId)
                },
                onAddServer = {
                    showServersDialog = false
                    viewModel.startAddServer()
                },
                onRemoveServer = viewModel::removeServer,
                onDismiss = { showServersDialog = false }
            )
        }

        // Settings Popup
        if (showSettings) {
            val itemLimit by viewModel.itemLimit.collectAsState()
            val progressBarColor by viewModel.progressBarColor.collectAsState()
            val preferredPlaybackSpeed by viewModel.preferredPlaybackSpeed.collectAsState()
            val oledBlackoutMinutes by viewModel.oledBlackoutMinutes.collectAsState()
            val skipBackwardSeconds by viewModel.skipBackwardSeconds.collectAsState()
            val skipForwardSeconds by viewModel.skipForwardSeconds.collectAsState()
            val audioOutputMode by viewModel.audioOutputMode.collectAsState()
            val skipSilenceEnabled by viewModel.skipSilenceEnabled.collectAsState()
            val speechBoostDb by viewModel.speechBoostDb.collectAsState()
            val autoPlayNextInSeries by viewModel.autoPlayNextInSeries.collectAsState()

            SettingsScreen(
                servers = servers,
                activeServer = activeServer,
                itemLimit = itemLimit,
                progressBarColor = progressBarColor,
                preferredPlaybackSpeed = preferredPlaybackSpeed,
                oledBlackoutMinutes = oledBlackoutMinutes,
                skipBackwardSeconds = skipBackwardSeconds,
                skipForwardSeconds = skipForwardSeconds,
                audioOutputMode = audioOutputMode,
                skipSilenceEnabled = skipSilenceEnabled,
                speechBoostDb = speechBoostDb,
                autoPlayNextInSeries = autoPlayNextInSeries,
                libraries = libraries,
                selectedLibraryIds = selectedLibraryIds,
                onSelectServer = { serverId ->
                    showPlayer = false
                    showEpubReader = false
                    playerItem = null
                    viewModel.switchServer(serverId)
                },
                onAddServer = viewModel::startAddServer,
                onRemoveServer = viewModel::removeServer,
                onItemLimitChange = viewModel::updateItemLimit,
                onProgressBarColorChange = viewModel::updateProgressBarColor,
                onPlaybackSpeedChange = viewModel::updatePreferredPlaybackSpeed,
                onOledBlackoutChange = viewModel::updateOledBlackoutMinutes,
                onSkipBackwardChange = viewModel::updateSkipBackwardSeconds,
                onSkipForwardChange = viewModel::updateSkipForwardSeconds,
                onAudioOutputModeChange = viewModel::updateAudioOutputMode,
                onSkipSilenceChange = viewModel::updateSkipSilenceEnabled,
                onSpeechBoostChange = viewModel::updateSpeechBoostDb,
                onAutoPlayNextInSeriesChange = viewModel::updateAutoPlayNextInSeries,
                onLibraryToggle = viewModel::toggleLibrarySelection,
                onLogout = {
                    showSettings = false
                    showPlayer = false
                    showEpubReader = false
                    viewModel.logout()
                },
                onDismiss = { showSettings = false }
            )
        }
    }
}

@Composable
private fun NowPlayingQuickPill(
    item: LibraryItem,
    episode: PodcastEpisode?,
    isPlaying: Boolean,
    hostUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val coverUrl = item.media?.coverPath?.let { "$hostUrl/api/items/${item.id}/cover" }
    val displayTitle = episode?.title?.takeIf { it.isNotBlank() }
        ?: item.media?.metadata?.title
        ?: "Now Playing"

    Surface(
        onClick = onClick,
        modifier = modifier
            .widthIn(max = 260.dp)
            .onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(24.dp),
        color = if (focused) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.72f),
        border = BorderStroke(
            width = if (focused) 2.5.dp else 1.dp,
            color = if (focused) Color.White else MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (coverUrl != null) {
                Image(
                    painter = rememberAsyncImagePainter(coverUrl),
                    contentDescription = null,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape),
                    contentScale = ContentScale.Crop
                )
            }
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (focused) MaterialTheme.colorScheme.onPrimary else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isPlaying) "Playing • Open Player" else "Paused • Open Player",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (focused) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.65f),
                    maxLines = 1
                )
            }
            Icon(
                imageVector = if (isPlaying) Icons.Default.GraphicEq else Icons.Default.Pause,
                contentDescription = null,
                tint = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvDrawerContent(
    drawerValue: TvDrawerValue,
    userInitial: String,
    libraries: List<LibrarySummary>,
    selectedLibraryIds: Set<String>,
    currentLibraryId: String?,
    currentTab: Int,
    showSettings: Boolean,
    showServers: Boolean,
    currentItem: LibraryItem?,
    onServersClick: () -> Unit,
    onLibraryClick: (String) -> Unit,
    onSearchClick: () -> Unit,
    onSeriesClick: () -> Unit,
    onCollectionsClick: () -> Unit,
    onAuthorsClick: () -> Unit,
    onNowPlayingClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    val selectedLibraries = libraries.filter { selectedLibraryIds.contains(it.id) }

    Column(
        modifier = Modifier
            .width(80.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Scrollable top & navigation section so nothing ever clips on 1080p TVs
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // User initial badge (opens Server Switcher)
            DrawerTextItem(
                label = userInitial,
                isSelected = showServers,
                onClick = onServersClick
            )

            // Dedicated Servers switcher button
            DrawerIconItem(
                icon = Icons.Default.Dns,
                contentDescription = "Switch Server",
                isSelected = showServers,
                onClick = onServersClick
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp))

            // Search
            DrawerIconItem(
                icon = Icons.Default.Search,
                contentDescription = "Search",
                isSelected = currentTab == 0 && !showSettings && !showServers,
                onClick = onSearchClick
            )

            // Series Browse
            DrawerIconItem(
                icon = Icons.Default.CollectionsBookmark,
                contentDescription = "Series",
                isSelected = currentTab == 2 && !showSettings && !showServers,
                onClick = onSeriesClick
            )

            // Collections Browse
            DrawerIconItem(
                icon = Icons.Default.Bookmarks,
                contentDescription = "Collections",
                isSelected = currentTab == 3 && !showSettings && !showServers,
                onClick = onCollectionsClick
            )

            // Authors Browse
            DrawerIconItem(
                icon = Icons.Default.People,
                contentDescription = "Authors",
                isSelected = currentTab == 4 && !showSettings && !showServers,
                onClick = onAuthorsClick
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp))

            // Library badges
            selectedLibraries.forEach { library ->
                val isActive = currentTab == 1 && library.id == currentLibraryId && !showServers && !showSettings
                DrawerTextItem(
                    label = library.name.firstOrNull()?.uppercase() ?: "?",
                    isSelected = isActive,
                    onClick = { onLibraryClick(library.id) }
                )
            }
        }

        // Fixed footer: Now Playing + Settings
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 6.dp)
        ) {
            HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp))

            if (currentItem != null) {
                DrawerIconItem(
                    icon = Icons.Default.PlayCircle,
                    contentDescription = "Now Playing",
                    isSelected = true,
                    onClick = onNowPlayingClick
                )
            }

            DrawerIconItem(
                icon = Icons.Default.Settings,
                contentDescription = "Settings",
                isSelected = showSettings,
                onClick = onSettingsClick
            )
        }
    }
}

@Composable
private fun DrawerIconItem(
    icon: ImageVector,
    contentDescription: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(42.dp)
            .scale(if (isFocused) 1.12f else 1.0f)
            .onFocusChanged { isFocused = it.isFocused },
        shape = CircleShape,
        color = when {
            isFocused -> MaterialTheme.colorScheme.primary
            isSelected -> MaterialTheme.colorScheme.primaryContainer
            else -> Color.Transparent
        },
        border = if (isFocused) BorderStroke(2.5.dp, Color.White) else null
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(22.dp),
                tint = when {
                    isFocused -> MaterialTheme.colorScheme.onPrimary
                    isSelected -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                }
            )
        }
    }
}

@Composable
private fun DrawerTextItem(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(42.dp)
            .scale(if (isFocused) 1.12f else 1.0f)
            .onFocusChanged { isFocused = it.isFocused },
        shape = CircleShape,
        color = when {
            isFocused -> MaterialTheme.colorScheme.primary
            isSelected -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
        border = if (isFocused) BorderStroke(2.5.dp, Color.White) else null
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = when {
                    isFocused -> MaterialTheme.colorScheme.onPrimary
                    isSelected -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}
