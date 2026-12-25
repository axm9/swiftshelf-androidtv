package com.swiftshelf

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.swiftshelf.audio.GlobalAudioManager
import com.swiftshelf.data.model.*
import com.swiftshelf.data.network.RetrofitClient
import com.swiftshelf.data.repository.AudiobookRepository
import com.swiftshelf.ui.screens.AuthType
import com.swiftshelf.util.PreferencesStorage
import com.swiftshelf.util.SecurePreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalCoroutinesApi::class)
class SwiftShelfViewModel(
    application: Application,
    private val securePrefs: PreferencesStorage = SecurePreferences(application)
) : AndroidViewModel(application) {

    constructor(application: Application) : this(application, SecurePreferences(application))

    private var repository: AudiobookRepository? = null
    private val _audioManager = MutableStateFlow<GlobalAudioManager?>(null)

    private var selectItemJob: Job? = null
    private var loadItemsJob: Job? = null
    private var loadMoreJob: Job? = null
    private var loadSeriesJob: Job? = null
    private var loadCollectionsJob: Job? = null
    private var loadAuthorsJob: Job? = null

    // UI State
    private val _uiState = MutableStateFlow<UiState>(UiState.Loading)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    // Multi-server state
    private val _servers = MutableStateFlow<List<ServerProfile>>(emptyList())
    val servers: StateFlow<List<ServerProfile>> = _servers.asStateFlow()

    private val _activeServerId = MutableStateFlow<String?>(null)
    val activeServerId: StateFlow<String?> = _activeServerId.asStateFlow()

    val activeServer: StateFlow<ServerProfile?> = combine(_servers, _activeServerId) { list, id ->
        list.firstOrNull { it.id == id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _isAddingServer = MutableStateFlow(false)
    val isAddingServer: StateFlow<Boolean> = _isAddingServer.asStateFlow()

    // Login form state
    private val _serverName = MutableStateFlow("")
    val serverName: StateFlow<String> = _serverName.asStateFlow()

    private val _hostUrl = MutableStateFlow("")
    val hostUrl: StateFlow<String> = _hostUrl.asStateFlow()

    private val _autoDefaultLocalPort = MutableStateFlow(true)
    val autoDefaultLocalPort: StateFlow<Boolean> = _autoDefaultLocalPort.asStateFlow()

    private val _apiKey = MutableStateFlow("")
    val apiKey: StateFlow<String> = _apiKey.asStateFlow()

    private val _username = MutableStateFlow("")
    val username: StateFlow<String> = _username.asStateFlow()

    private val _password = MutableStateFlow("")
    val password: StateFlow<String> = _password.asStateFlow()

    private val _authType = MutableStateFlow(AuthType.API_KEY)
    val authType: StateFlow<AuthType> = _authType.asStateFlow()

    private val _isConnecting = MutableStateFlow(false)
    val isConnecting: StateFlow<Boolean> = _isConnecting.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    // Main screen feedback
    private val _mainErrorMessage = MutableStateFlow<String?>(null)
    val mainErrorMessage: StateFlow<String?> = _mainErrorMessage.asStateFlow()

    private val _isLoadingLibrary = MutableStateFlow(false)
    val isLoadingLibrary: StateFlow<Boolean> = _isLoadingLibrary.asStateFlow()

    private val _userDisplayName = MutableStateFlow<String?>(null)
    val userDisplayName: StateFlow<String?> = _userDisplayName.asStateFlow()

    val userInitial: StateFlow<String> = _userDisplayName
        .map { name -> name?.trim()?.firstOrNull()?.uppercase() ?: "U" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "U")

    // Libraries
    private val _libraries = MutableStateFlow<List<LibrarySummary>>(emptyList())
    val libraries: StateFlow<List<LibrarySummary>> = _libraries.asStateFlow()

    private val _selectedLibraryIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedLibraryIds: StateFlow<Set<String>> = _selectedLibraryIds.asStateFlow()

    private val _currentLibraryId = MutableStateFlow<String?>(null)
    val currentLibraryId: StateFlow<String?> = _currentLibraryId.asStateFlow()

    private val _recentItemsByLibrary = MutableStateFlow<Map<String, List<LibraryItem>>>(emptyMap())
    private val _continueListeningItemsByLibrary = MutableStateFlow<Map<String, List<LibraryItem>>>(emptyMap())

    // Full library browsing (paginated + sortable + filterable)
    private val _librarySortOption = MutableStateFlow(LibrarySortOption.TITLE_ASC)
    val librarySortOption: StateFlow<LibrarySortOption> = _librarySortOption.asStateFlow()

    private val _libraryFilterOption = MutableStateFlow(LibraryFilterOption.ALL)
    val libraryFilterOption: StateFlow<LibraryFilterOption> = _libraryFilterOption.asStateFlow()

    private val _allItemsByLibrary = MutableStateFlow<Map<String, List<LibraryItem>>>(emptyMap())
    private val _totalItemsByLibrary = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val _nextPageByLibrary = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val _hasMoreByLibrary = MutableStateFlow<Map<String, Boolean>>(emptyMap())

    private val _isLoadingMoreItems = MutableStateFlow(false)
    val isLoadingMoreItems: StateFlow<Boolean> = _isLoadingMoreItems.asStateFlow()

    // Direct Series browsing (Tab 2)
    private val _seriesByLibrary = MutableStateFlow<Map<String, List<SeriesWithBooks>>>(emptyMap())
    private val _totalSeriesByLibrary = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val _nextSeriesPageByLibrary = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val _hasMoreSeriesByLibrary = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private val _isLoadingSeriesList = MutableStateFlow(false)
    val isLoadingSeriesList: StateFlow<Boolean> = _isLoadingSeriesList.asStateFlow()

    // Collections browsing (Tab 3)
    private val _collectionsByLibrary = MutableStateFlow<Map<String, List<CollectionItem>>>(emptyMap())
    private val _isLoadingCollections = MutableStateFlow(false)
    val isLoadingCollections: StateFlow<Boolean> = _isLoadingCollections.asStateFlow()
    private val _selectedCollection = MutableStateFlow<CollectionItem?>(null)
    val selectedCollection: StateFlow<CollectionItem?> = _selectedCollection.asStateFlow()

    // Authors browsing (Tab 4)
    private val _authorsByLibrary = MutableStateFlow<Map<String, List<LibraryAuthor>>>(emptyMap())
    private val _isLoadingAuthors = MutableStateFlow(false)
    val isLoadingAuthors: StateFlow<Boolean> = _isLoadingAuthors.asStateFlow()
    private val _selectedAuthor = MutableStateFlow<AuthorDetailsResponse?>(null)
    val selectedAuthor: StateFlow<AuthorDetailsResponse?> = _selectedAuthor.asStateFlow()

    // Bookmarks & Up Next Queue
    private val _currentItemBookmarks = MutableStateFlow<List<AudioBookmark>>(emptyList())
    val currentItemBookmarks: StateFlow<List<AudioBookmark>> = _currentItemBookmarks.asStateFlow()

    private val _playbackQueue = MutableStateFlow<List<LibraryItem>>(emptyList())
    val playbackQueue: StateFlow<List<LibraryItem>> = _playbackQueue.asStateFlow()

    // Podcast episode progress for selected item
    private val _selectedEpisodeProgress = MutableStateFlow<Map<String, UserMediaProgress>>(emptyMap())
    val selectedEpisodeProgress: StateFlow<Map<String, UserMediaProgress>> = _selectedEpisodeProgress.asStateFlow()

    val recentItems: StateFlow<List<LibraryItem>> = combine(
        _currentLibraryId,
        _recentItemsByLibrary
    ) { currentId, itemsMap -> currentId?.let { itemsMap[it] } ?: emptyList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val continueListeningItems: StateFlow<List<LibraryItem>> = combine(
        _currentLibraryId,
        _continueListeningItemsByLibrary
    ) { currentId, itemsMap -> currentId?.let { itemsMap[it] } ?: emptyList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allLibraryItems: StateFlow<List<LibraryItem>> = combine(
        _currentLibraryId,
        _allItemsByLibrary
    ) { currentId, itemsMap -> currentId?.let { itemsMap[it] } ?: emptyList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val filteredLibraryItems: StateFlow<List<LibraryItem>> = combine(
        allLibraryItems,
        _libraryFilterOption
    ) { items, filter -> applyFilter(items, filter) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val totalLibraryItemCount: StateFlow<Int> = combine(
        _currentLibraryId,
        _totalItemsByLibrary
    ) { currentId, totalsMap -> currentId?.let { totalsMap[it] } ?: 0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val hasMoreLibraryItems: StateFlow<Boolean> = combine(
        _currentLibraryId,
        _hasMoreByLibrary
    ) { currentId, moreMap -> currentId?.let { moreMap[it] } ?: false }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val librarySeries: StateFlow<List<SeriesWithBooks>> = combine(
        _currentLibraryId,
        _seriesByLibrary
    ) { currentId, map -> currentId?.let { map[it] } ?: emptyList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val totalSeriesCount: StateFlow<Int> = combine(
        _currentLibraryId,
        _totalSeriesByLibrary
    ) { currentId, map -> currentId?.let { map[it] } ?: 0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val hasMoreSeries: StateFlow<Boolean> = combine(
        _currentLibraryId,
        _hasMoreSeriesByLibrary
    ) { currentId, map -> currentId?.let { map[it] } ?: false }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val libraryCollections: StateFlow<List<CollectionItem>> = combine(
        _currentLibraryId,
        _collectionsByLibrary
    ) { currentId, map -> currentId?.let { map[it] } ?: emptyList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val libraryAuthors: StateFlow<List<LibraryAuthor>> = combine(
        _currentLibraryId,
        _authorsByLibrary
    ) { currentId, map -> currentId?.let { map[it] } ?: emptyList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Search
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<SearchResponse?>(null)
    val searchResults: StateFlow<SearchResponse?> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    // Dialog states
    private val _selectedItem = MutableStateFlow<LibraryItem?>(null)
    val selectedItem: StateFlow<LibraryItem?> = _selectedItem.asStateFlow()

    private val _selectedSeries = MutableStateFlow<SeriesWithBooks?>(null)
    val selectedSeries: StateFlow<SeriesWithBooks?> = _selectedSeries.asStateFlow()

    private val _isLoadingSeries = MutableStateFlow(false)
    val isLoadingSeries: StateFlow<Boolean> = _isLoadingSeries.asStateFlow()

    // Settings
    private val _itemLimit = MutableStateFlow(SecurePreferences.DEFAULT_ITEM_LIMIT)
    val itemLimit: StateFlow<Int> = _itemLimit.asStateFlow()

    private val _progressBarColor = MutableStateFlow(SecurePreferences.DEFAULT_PROGRESS_COLOR)
    val progressBarColor: StateFlow<String> = _progressBarColor.asStateFlow()

    private val _preferredPlaybackSpeed = MutableStateFlow(SecurePreferences.DEFAULT_PLAYBACK_SPEED)
    val preferredPlaybackSpeed: StateFlow<Float> = _preferredPlaybackSpeed.asStateFlow()

    private val _oledBlackoutMinutes = MutableStateFlow(SecurePreferences.DEFAULT_OLED_BLACKOUT_MINUTES)
    val oledBlackoutMinutes: StateFlow<Int> = _oledBlackoutMinutes.asStateFlow()

    private val _skipBackwardSeconds = MutableStateFlow(SecurePreferences.DEFAULT_SKIP_BACKWARD_SECONDS)
    val skipBackwardSeconds: StateFlow<Int> = _skipBackwardSeconds.asStateFlow()

    private val _skipForwardSeconds = MutableStateFlow(SecurePreferences.DEFAULT_SKIP_FORWARD_SECONDS)
    val skipForwardSeconds: StateFlow<Int> = _skipForwardSeconds.asStateFlow()

    private val _audioOutputMode = MutableStateFlow(AudioOutputMode.AUTO)
    val audioOutputMode: StateFlow<AudioOutputMode> = _audioOutputMode.asStateFlow()

    private val _skipSilenceEnabled = MutableStateFlow(false)
    val skipSilenceEnabled: StateFlow<Boolean> = _skipSilenceEnabled.asStateFlow()

    private val _speechBoostDb = MutableStateFlow(0)
    val speechBoostDb: StateFlow<Int> = _speechBoostDb.asStateFlow()

    private val _autoPlayNextInSeries = MutableStateFlow(true)
    val autoPlayNextInSeries: StateFlow<Boolean> = _autoPlayNextInSeries.asStateFlow()

    private val _epubTheme = MutableStateFlow(EpubTheme.OLED_DARK)
    val epubTheme: StateFlow<EpubTheme> = _epubTheme.asStateFlow()

    private val _epubFontSizeSp = MutableStateFlow(SecurePreferences.DEFAULT_EPUB_FONT_SIZE_SP)
    val epubFontSizeSp: StateFlow<Int> = _epubFontSizeSp.asStateFlow()

    // Current tab (0 = Search, 1 = Library, 2 = Series, 3 = Collections, 4 = Authors)
    private val _currentTab = MutableStateFlow(1)
    val currentTab: StateFlow<Int> = _currentTab.asStateFlow()

    // Stable reactive audio player StateFlows
    val currentItem: StateFlow<LibraryItem?> = _audioManager
        .flatMapLatest { it?.currentItem ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val currentEpisode: StateFlow<PodcastEpisode?> = _audioManager
        .flatMapLatest { it?.currentEpisode ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val isPlaying: StateFlow<Boolean> = _audioManager
        .flatMapLatest { it?.isPlaying ?: flowOf(false) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val currentTime: StateFlow<Long> = _audioManager
        .flatMapLatest { it?.currentTime ?: flowOf(0L) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val duration: StateFlow<Long> = _audioManager
        .flatMapLatest { it?.duration ?: flowOf(0L) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val playbackSpeed: StateFlow<Float> = _audioManager
        .flatMapLatest { it?.playbackSpeed ?: _preferredPlaybackSpeed }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SecurePreferences.DEFAULT_PLAYBACK_SPEED)

    val playbackLoadingStatus: StateFlow<GlobalAudioManager.LoadingStatus> = _audioManager
        .flatMapLatest { it?.loadingStatus ?: flowOf(GlobalAudioManager.LoadingStatus.Idle) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GlobalAudioManager.LoadingStatus.Idle)

    val sleepTimerState: StateFlow<GlobalAudioManager.SleepTimerState> = _audioManager
        .flatMapLatest { it?.sleepTimerState ?: flowOf(GlobalAudioManager.SleepTimerState.Off) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GlobalAudioManager.SleepTimerState.Off)

    private var persistedCurrentLibraryId: String? = null

    init {
        RetrofitClient.onTokensRefreshed = { baseUrl, oldRefresh, newAccess, newRefresh ->
            persistRefreshedTokens(baseUrl, oldRefresh, newAccess, newRefresh)
        }
        loadSavedSettingsAndCheckLogin()
        // Keep bookmarks automatically synced whenever the active audiobook changes
        viewModelScope.launch {
            currentItem.collectLatest { item ->
                if (item != null) {
                    loadBookmarksForItem(item.id)
                } else {
                    _currentItemBookmarks.value = emptyList()
                }
            }
        }
    }

    private fun loadSavedSettingsAndCheckLogin() {
        _itemLimit.value = securePrefs.getItemLimit()
        _progressBarColor.value = securePrefs.getProgressBarColor()
        _preferredPlaybackSpeed.value = roundSpeed(securePrefs.getPreferredPlaybackSpeed())
        _oledBlackoutMinutes.value = securePrefs.getOledBlackoutMinutes()
        _skipBackwardSeconds.value = securePrefs.getSkipBackwardSeconds()
        _skipForwardSeconds.value = securePrefs.getSkipForwardSeconds()
        _audioOutputMode.value = securePrefs.getAudioOutputMode()
        _skipSilenceEnabled.value = securePrefs.getSkipSilenceEnabled()
        _speechBoostDb.value = securePrefs.getSpeechBoostDb()
        _autoPlayNextInSeries.value = securePrefs.getAutoPlayNextInSeries()
        _epubTheme.value = securePrefs.getEpubTheme()
        _epubFontSizeSp.value = securePrefs.getEpubFontSizeSp()

        val savedServers = securePrefs.getServers()
        _servers.value = savedServers

        val savedActiveId = securePrefs.getActiveServerId()
        val initialServer = savedServers.firstOrNull { it.id == savedActiveId }
            ?: savedServers.firstOrNull()

        if (initialServer != null) {
            activateServerProfileState(initialServer)
            connectWithApiKey(
                host = initialServer.hostUrl,
                key = initialServer.apiKey,
                serverLabel = initialServer.name,
                existingServerId = initialServer.id,
                useAutoLocalPort = false,
                refreshToken = initialServer.refreshToken
            )
        } else {
            _uiState.value = UiState.Login
        }
    }

    private fun activateServerProfileState(profile: ServerProfile) {
        _activeServerId.value = profile.id
        securePrefs.saveActiveServerId(profile.id)
        _serverName.value = profile.name
        _hostUrl.value = profile.hostUrl
        _apiKey.value = profile.apiKey
        _userDisplayName.value = profile.username
        _selectedLibraryIds.value = profile.selectedLibraryIds
        persistedCurrentLibraryId = profile.currentLibraryId
        if (profile.currentLibraryId != null && profile.selectedLibraryIds.contains(profile.currentLibraryId)) {
            setCurrentLibraryInternal(profile.currentLibraryId, persist = false)
        } else {
            setCurrentLibraryInternal(null, persist = false)
        }
    }

    fun updateServerName(name: String) { _serverName.value = name }
    fun updateHostUrl(url: String) { _hostUrl.value = url }
    fun updateAutoDefaultLocalPort(enabled: Boolean) { _autoDefaultLocalPort.value = enabled }
    fun updateApiKey(key: String) { _apiKey.value = key }
    fun updateUsername(value: String) { _username.value = value }
    fun updatePassword(value: String) { _password.value = value }
    fun updateAuthType(type: AuthType) { _authType.value = type; _errorMessage.value = null }
    fun clearMainError() { _mainErrorMessage.value = null }

    fun startAddServer() {
        _isAddingServer.value = true
        _serverName.value = ""
        _hostUrl.value = ""
        _apiKey.value = ""
        _username.value = ""
        _password.value = ""
        _autoDefaultLocalPort.value = true
        _errorMessage.value = null
        _uiState.value = UiState.Login
    }

    fun cancelAddServer() {
        val current = activeServer.value
        _isAddingServer.value = false
        _errorMessage.value = null
        if (current != null && repository != null) {
            _serverName.value = current.name
            _hostUrl.value = current.hostUrl
            _apiKey.value = current.apiKey
            _uiState.value = UiState.Main
        }
    }

    fun switchServer(serverId: String) {
        val target = _servers.value.firstOrNull { it.id == serverId } ?: return
        if (target.id == _activeServerId.value && _uiState.value == UiState.Main && repository != null) return

        cancelLibraryAndSelectionJobs()
        _audioManager.value?.release()
        _audioManager.value = null
        _playbackQueue.value = emptyList()
        clearInMemoryLibraryCaches()

        _isAddingServer.value = false
        _errorMessage.value = null
        _uiState.value = UiState.Loading

        activateServerProfileState(target)
        connectWithApiKey(
            host = target.hostUrl,
            key = target.apiKey,
            serverLabel = target.name,
            existingServerId = target.id,
            useAutoLocalPort = false,
            refreshToken = target.refreshToken
        )
    }

    fun removeServer(serverId: String) {
        val remaining = _servers.value.filterNot { it.id == serverId }
        _servers.value = remaining
        securePrefs.saveServers(remaining)

        if (_activeServerId.value != serverId) return

        cancelLibraryAndSelectionJobs()
        _audioManager.value?.release()
        _audioManager.value = null
        clearInMemoryLibraryCaches()

        val next = remaining.firstOrNull()
        if (next != null) switchServer(next.id) else logout()
    }

    fun connectToServer() {
        val useAutoPort = _autoDefaultLocalPort.value
        val label = _serverName.value.trim()
        when (_authType.value) {
            AuthType.API_KEY -> connectWithApiKey(_hostUrl.value, _apiKey.value, label, null, useAutoPort)
            AuthType.USERNAME_PASSWORD -> connectWithUsernamePassword(
                _hostUrl.value, _username.value.trim(), _password.value, label, useAutoPort
            )
        }
    }

    private fun connectWithApiKey(
        host: String,
        key: String,
        serverLabel: String,
        existingServerId: String?,
        useAutoLocalPort: Boolean,
        refreshToken: String? = null
    ) {
        viewModelScope.launch {
            _isConnecting.value = true
            _errorMessage.value = null
            try {
                val normalizedHost = RetrofitClient.normalizeHostUrl(host, useAutoLocalPort)
                val cleanKey = key.trim()
                if (normalizedHost.isEmpty() || cleanKey.isEmpty()) {
                    _errorMessage.value = "Please enter both a server URL and API key"
                    _uiState.value = UiState.Login
                    return@launch
                }

                RetrofitClient.initialize(
                    normalizedHost, cleanKey, autoDefaultLocalPort = false, refreshToken = refreshToken
                )
                val newRepo = AudiobookRepository()
                newRepo.getLibraries().onSuccess { libs ->
                    repository = newRepo
                    val user = newRepo.getCurrentUser().getOrNull()
                    onConnectionSuccess(libs, normalizedHost, cleanKey, user?.resolvedUsername, serverLabel, existingServerId)
                }.onFailure { error ->
                    restoreActiveClientIfAdding()
                    val message = error.message
                    _errorMessage.value = if (existingServerId != null && message?.endsWith(": 401") == true) {
                        // Typical after upgrading to Audiobookshelf 3.0: the saved legacy token was removed.
                        "Your sign-in for this server has expired. Please sign in again with your username and password."
                    } else {
                        message ?: "Connection failed"
                    }
                    _uiState.value = UiState.Login
                }
            } catch (e: Exception) {
                restoreActiveClientIfAdding()
                _errorMessage.value = e.message ?: "Unknown error"
                _uiState.value = UiState.Login
            } finally {
                _isConnecting.value = false
            }
        }
    }

    private fun connectWithUsernamePassword(
        host: String,
        username: String,
        password: String,
        serverLabel: String,
        useAutoLocalPort: Boolean
    ) {
        viewModelScope.launch {
            _isConnecting.value = true
            _errorMessage.value = null
            try {
                val normalizedHost = RetrofitClient.normalizeHostUrl(host, useAutoLocalPort)
                if (normalizedHost.isEmpty() || username.isBlank() || password.isEmpty()) {
                    _errorMessage.value = "Please fill in server URL, username, and password"
                    _uiState.value = UiState.Login
                    return@launch
                }

                val unauthApi = RetrofitClient.createUnauthenticatedApi(normalizedHost, autoDefaultLocalPort = false)
                val loginResponse = unauthApi.login(LoginRequest(username = username, password = password))

                val loginUser = if (loginResponse.isSuccessful) loginResponse.body()?.user else null
                if (loginResponse.isSuccessful) {
                    // ABS 2.26+/3.x: accessToken (+ refreshToken). Older servers: legacy `token`.
                    val token = loginUser?.bearerToken
                    if (token == null || loginUser == null) {
                        _errorMessage.value = "Signed in, but the server didn't send a sign-in token. " +
                            "Check that your Audiobookshelf server is up to date, or sign in with an API key."
                        _uiState.value = UiState.Login
                        return@launch
                    }
                    RetrofitClient.initialize(
                        normalizedHost, token, autoDefaultLocalPort = false,
                        refreshToken = loginUser.refreshToken
                    )
                    val newRepo = AudiobookRepository()

                    newRepo.getLibraries().onSuccess { libs ->
                        repository = newRepo
                        onConnectionSuccess(
                            libs, normalizedHost, token,
                            loginUser.username?.takeIf { it.isNotBlank() } ?: username, serverLabel, null
                        )
                    }.onFailure { error ->
                        restoreActiveClientIfAdding()
                        _errorMessage.value = error.message ?: "Failed to fetch libraries"
                        _uiState.value = UiState.Login
                    }
                } else {
                    _errorMessage.value = when (loginResponse.code()) {
                        401 -> "Invalid username or password"
                        else -> "Login failed (HTTP ${loginResponse.code()})"
                    }
                    _uiState.value = UiState.Login
                }
            } catch (e: Exception) {
                restoreActiveClientIfAdding()
                _errorMessage.value = e.message ?: "Unknown error"
                _uiState.value = UiState.Login
            } finally {
                _isConnecting.value = false
            }
        }
    }

    private fun restoreActiveClientIfAdding() {
        if (!_isAddingServer.value) return
        val current = activeServer.value ?: return
        RetrofitClient.initialize(
            current.hostUrl, current.apiKey, autoDefaultLocalPort = false, refreshToken = current.refreshToken
        )
        repository = AudiobookRepository()
    }

    /** Saves tokens that Audiobookshelf rotated during a refresh, so the next app start still works. */
    private fun persistRefreshedTokens(baseUrl: String, oldRefresh: String, newAccess: String, newRefresh: String) {
        val host = baseUrl.trimEnd('/')
        val updated = _servers.updateAndGet { list ->
            list.map { profile ->
                if (profile.refreshToken == oldRefresh && profile.hostUrl.trimEnd('/').equals(host, ignoreCase = true)) {
                    profile.copy(apiKey = newAccess, refreshToken = newRefresh)
                } else {
                    profile
                }
            }
        }
        securePrefs.saveServers(updated)
        val active = updated.firstOrNull { it.id == _activeServerId.value }
        if (active != null && active.refreshToken == newRefresh) {
            _apiKey.value = newAccess
            securePrefs.saveApiKey(newAccess)
        }
    }

    private fun onConnectionSuccess(
        libs: List<LibrarySummary>,
        normalizedHost: String,
        connectedToken: String,
        username: String?,
        serverLabel: String,
        existingServerId: String?
    ) {
        cancelLibraryAndSelectionJobs()
        clearInMemoryLibraryCaches()

        // The client may have refreshed the access token while connecting; store what it uses now.
        val token = RetrofitClient.currentAccessToken() ?: connectedToken
        val refreshToken = RetrofitClient.currentRefreshToken()

        _libraries.value = libs
        _isAddingServer.value = false

        val existingList = _servers.value
        val matched = existingServerId?.let { id -> existingList.firstOrNull { it.id == id } }
            ?: existingList.firstOrNull {
                it.hostUrl.equals(normalizedHost, ignoreCase = true) &&
                    (username.isNullOrBlank() || it.username.equals(username, ignoreCase = true))
            }

        val validLibIds = libs.map { it.id }.toSet()
        val initialSelectedLibs = (matched?.selectedLibraryIds ?: emptySet()).intersect(validLibIds)
        val initialCurrentLib = matched?.currentLibraryId?.takeIf { it in initialSelectedLibs }
        val resolvedName = serverLabel.ifBlank {
            matched?.name?.ifBlank { ServerProfile.extractHostLabel(normalizedHost) }
                ?: ServerProfile.extractHostLabel(normalizedHost)
        }
        val resolvedUsername = username?.takeIf { it.isNotBlank() } ?: matched?.username

        val updatedProfile = (matched ?: ServerProfile(
            name = resolvedName, hostUrl = normalizedHost, apiKey = token
        )).copy(
            name = resolvedName,
            hostUrl = normalizedHost,
            apiKey = token,
            refreshToken = refreshToken,
            username = resolvedUsername,
            selectedLibraryIds = initialSelectedLibs,
            currentLibraryId = initialCurrentLib
        )

        val newServerList = if (matched != null) {
            existingList.map { if (it.id == matched.id) updatedProfile else it }
        } else {
            existingList + updatedProfile
        }

        _servers.value = newServerList
        _activeServerId.value = updatedProfile.id
        securePrefs.saveServers(newServerList)
        securePrefs.saveActiveServerId(updatedProfile.id)

        _serverName.value = updatedProfile.name
        _hostUrl.value = normalizedHost
        _apiKey.value = token
        _password.value = ""
        _userDisplayName.value = resolvedUsername
        _selectedLibraryIds.value = initialSelectedLibs
        persistedCurrentLibraryId = initialCurrentLib

        securePrefs.saveHostUrl(normalizedHost)
        securePrefs.saveApiKey(token)
        securePrefs.saveUsername(resolvedUsername)
        securePrefs.saveSelectedLibraries(initialSelectedLibs)
        securePrefs.saveCurrentLibraryId(initialCurrentLib)

        _audioManager.value?.release()
        _audioManager.value = GlobalAudioManager(
            context = getApplication(),
            repository = repository!!,
            hostUrl = normalizedHost,
            initialPlaybackSpeed = _preferredPlaybackSpeed.value,
            initialSkipBackwardSeconds = _skipBackwardSeconds.value,
            initialSkipForwardSeconds = _skipForwardSeconds.value,
            initialAudioOutputMode = _audioOutputMode.value,
            initialSkipSilenceEnabled = _skipSilenceEnabled.value,
            initialSpeechBoostDb = _speechBoostDb.value,
            onProgressSynced = { refreshCurrentLibraryProgress() },
            onBookFinished = { finishedItem -> handleBookFinished(finishedItem) }
        )

        if (initialSelectedLibs.isEmpty()) {
            setCurrentLibraryInternal(null, persist = true)
            _uiState.value = UiState.LibrarySelection
        } else {
            ensureCurrentLibrary(triggerLoad = false)
            loadLibraryItems()
            _uiState.value = UiState.Main
        }
    }

    // --- Bookmarks ---

    private fun loadBookmarksForItem(itemId: String) {
        viewModelScope.launch {
            repository?.getBookmarksForItem(itemId)?.onSuccess { list ->
                if (currentItem.value?.id == itemId) {
                    _currentItemBookmarks.value = list
                }
            }
        }
    }

    fun addBookmarkAtCurrentTime(customTitle: String? = null) {
        val item = currentItem.value ?: return
        val timeSec = (currentTime.value / 1000.0).coerceAtLeast(0.0)
        val formattedTime = formatTimestamp(timeSec.toLong())
        val activeChapter = item.media?.chapters?.find { ch ->
            val start = ch.start ?: 0.0
            val end = ch.end ?: Double.MAX_VALUE
            timeSec >= start && timeSec < end
        }
        val title = customTitle?.takeIf { it.isNotBlank() }
            ?: activeChapter?.title?.let { "$it • $formattedTime" }
            ?: "Bookmark • $formattedTime"

        viewModelScope.launch {
            repository?.createBookmark(item.id, timeSec, title)
                ?.onSuccess { saved ->
                    _currentItemBookmarks.update { existing ->
                        (existing.filterNot { it.time.toLong() == saved.time.toLong() } + saved)
                            .sortedBy { it.time }
                    }
                    _mainErrorMessage.value = "Bookmark saved at $formattedTime"
                }
                ?.onFailure { err ->
                    _mainErrorMessage.value = "Failed to save bookmark: ${err.message}"
                }
        }
    }

    fun deleteBookmark(bookmark: AudioBookmark) {
        viewModelScope.launch {
            repository?.deleteBookmark(bookmark.libraryItemId, bookmark.time)
                ?.onSuccess {
                    _currentItemBookmarks.update { list ->
                        list.filterNot { it.time.toLong() == bookmark.time.toLong() }
                    }
                }
                ?.onFailure { err ->
                    _mainErrorMessage.value = "Failed to delete bookmark: ${err.message}"
                }
        }
    }

    // --- Up Next Queue & Auto-Play Next Book in Series ---

    fun addToQueue(item: LibraryItem) {
        _playbackQueue.update { current ->
            if (current.any { it.id == item.id }) current else current + item
        }
        val title = item.media?.metadata?.title ?: "Book"
        _mainErrorMessage.value = "Added \"$title\" to Up Next queue"
    }

    fun removeFromQueue(itemId: String) {
        _playbackQueue.update { current -> current.filterNot { it.id == itemId } }
    }

    fun clearQueue() {
        _playbackQueue.value = emptyList()
    }

    fun playQueuedItem(item: LibraryItem) {
        removeFromQueue(item.id)
        playItem(item)
    }

    private fun handleBookFinished(finishedItem: LibraryItem) {
        // 1. Play next item in Up Next queue if available
        val queued = _playbackQueue.value.firstOrNull()
        if (queued != null) {
            removeFromQueue(queued.id)
            _mainErrorMessage.value = "Up Next: ${queued.media?.metadata?.title ?: "Next book"}"
            playItem(queued)
            return
        }

        // 2. Otherwise auto-play next book in series if enabled
        if (!_autoPlayNextInSeries.value) return
        val seriesInfo = finishedItem.media?.metadata?.series?.firstOrNull() ?: return
        val seriesId = seriesInfo.id ?: return
        val currentSeq = seriesInfo.sequence?.toDoubleOrNull() ?: return
        val libId = finishedItem.libraryId ?: _currentLibraryId.value ?: return

        viewModelScope.launch {
            repository?.getSeriesWithBooks(libId, seriesId)?.onSuccess { series ->
                val sorted = series.books
                    ?.sortedBy { it.media?.metadata?.series?.sequence?.toDoubleOrNull() ?: Double.MAX_VALUE }
                    .orEmpty()
                val nextBook = sorted.firstOrNull { book ->
                    val seq = book.media?.metadata?.series?.sequence?.toDoubleOrNull()
                    book.id != finishedItem.id && seq != null && seq > currentSeq
                }
                if (nextBook != null) {
                    repository?.getItemDetails(nextBook.id)?.onSuccess { fullNext ->
                        _mainErrorMessage.value = "Next in ${series.name}: ${fullNext.media?.metadata?.title ?: "Next book"}"
                        playItem(fullNext)
                    }
                }
            }
        }
    }

    // --- Libraries, Collections, Authors, Series ---

    private fun persistActiveServerLibraryState() {
        val activeId = _activeServerId.value ?: return
        val updated = _servers.value.map { server ->
            if (server.id == activeId) {
                server.copy(selectedLibraryIds = _selectedLibraryIds.value, currentLibraryId = _currentLibraryId.value)
            } else server
        }
        _servers.value = updated
        securePrefs.saveServers(updated)
    }

    fun toggleLibrarySelection(libraryId: String) {
        val current = _selectedLibraryIds.value.toMutableSet()
        val wasSelected = current.contains(libraryId)
        if (wasSelected) current.remove(libraryId) else current.add(libraryId)
        _selectedLibraryIds.value = current
        securePrefs.saveSelectedLibraries(current)

        if (wasSelected) {
            _recentItemsByLibrary.update { it - libraryId }
            _continueListeningItemsByLibrary.update { it - libraryId }
            _allItemsByLibrary.update { it - libraryId }
            _totalItemsByLibrary.update { it - libraryId }
            _nextPageByLibrary.update { it - libraryId }
            _hasMoreByLibrary.update { it - libraryId }
            _seriesByLibrary.update { it - libraryId }
            _totalSeriesByLibrary.update { it - libraryId }
            _nextSeriesPageByLibrary.update { it - libraryId }
            _hasMoreSeriesByLibrary.update { it - libraryId }
            _collectionsByLibrary.update { it - libraryId }
            _authorsByLibrary.update { it - libraryId }
            if (persistedCurrentLibraryId == libraryId) {
                persistedCurrentLibraryId = null
                securePrefs.saveCurrentLibraryId(null)
            }
        }

        if (current.isEmpty()) {
            setCurrentLibraryInternal(null, persist = true)
            clearInMemoryLibraryCaches()
        } else {
            ensureCurrentLibrary(triggerLoad = false)
            if (!wasSelected && _uiState.value == UiState.Main) {
                loadLibraryItems(libraryId)
            }
        }
        persistActiveServerLibraryState()
    }

    fun confirmLibrarySelection() {
        if (_selectedLibraryIds.value.isNotEmpty()) {
            ensureCurrentLibrary(triggerLoad = false)
            persistActiveServerLibraryState()
            loadLibraryItems()
            _uiState.value = UiState.Main
        }
    }

    fun setLibrarySortOption(option: LibrarySortOption) {
        if (_librarySortOption.value == option) return
        _librarySortOption.value = option
        val currentLibId = _currentLibraryId.value ?: return
        _allItemsByLibrary.update { it - currentLibId }
        _nextPageByLibrary.update { it - currentLibId }
        _hasMoreByLibrary.update { it - currentLibId }
        loadFullLibraryFirstPage(currentLibId)
    }

    fun setLibraryFilterOption(option: LibraryFilterOption) {
        _libraryFilterOption.value = option
        val libId = _currentLibraryId.value ?: return
        val currentItems = _allItemsByLibrary.value[libId].orEmpty()
        if (applyFilter(currentItems, option).size < 10 && _hasMoreByLibrary.value[libId] == true) {
            loadMoreLibraryItems()
        }
    }

    fun toggleItemFinished(item: LibraryItem) {
        viewModelScope.launch {
            val repo = repository ?: return@launch
            val markFinished = !item.isFinished
            val durationSec = item.media?.duration?.takeIf { it > 0.0 }
                ?: item.userMediaProgress?.duration?.takeIf { it > 0.0 }
                ?: 1.0
            val newTimeSec = if (markFinished) durationSec else 0.0

            repo.updateProgress(item.id, durationSec, newTimeSec, markFinished).onSuccess {
                val now = System.currentTimeMillis()
                val updatedProgress = (item.userMediaProgress ?: UserMediaProgress(
                    id = item.id, libraryItemId = item.id, duration = durationSec,
                    progress = if (markFinished) 1.0 else 0.0, currentTime = newTimeSec,
                    isFinished = markFinished, hideFromContinueListening = false,
                    lastUpdate = now, startedAt = now, finishedAt = if (markFinished) now else null
                )).copy(
                    duration = durationSec,
                    progress = if (markFinished) 1.0 else 0.0,
                    currentTime = newTimeSec,
                    isFinished = markFinished,
                    lastUpdate = now,
                    finishedAt = if (markFinished) now else null
                )

                val updatedItem = item.copy(userMediaProgress = updatedProgress)
                if (_selectedItem.value?.id == item.id) _selectedItem.value = updatedItem

                _recentItemsByLibrary.update { map ->
                    map.mapValues { (_, list) -> list.map { if (it.id == item.id) it.copy(userMediaProgress = updatedProgress) else it } }
                }
                _allItemsByLibrary.update { map ->
                    map.mapValues { (_, list) -> list.map { if (it.id == item.id) it.copy(userMediaProgress = updatedProgress) else it } }
                }
                _continueListeningItemsByLibrary.update { map ->
                    map.mapValues { (_, list) -> list.filterNot { it.id == item.id } }
                }
            }.onFailure { err ->
                _mainErrorMessage.value = "Failed to update progress: ${err.message}"
            }
        }
    }

    private fun loadFullLibraryFirstPage(libraryId: String) {
        loadMoreJob?.cancel()
        viewModelScope.launch {
            val repo = repository ?: return@launch
            val sortOption = _librarySortOption.value
            val progressMap = repo.getUserProgressMap()

            repo.getLibraryItemsPage(
                libraryId = libraryId, page = 0, limit = FULL_LIBRARY_PAGE_SIZE,
                sort = sortOption.apiSortField, descending = sortOption.descending,
                progressByItemId = progressMap
            ).onSuccess { pageResult ->
                _allItemsByLibrary.update { it + (libraryId to pageResult.items) }
                _totalItemsByLibrary.update { it + (libraryId to pageResult.total) }
                _nextPageByLibrary.update { it + (libraryId to 1) }
                _hasMoreByLibrary.update { it + (libraryId to pageResult.hasMore) }
            }
        }
    }

    fun loadMoreLibraryItems() {
        val libraryId = _currentLibraryId.value ?: return
        if (_isLoadingMoreItems.value || _hasMoreByLibrary.value[libraryId] != true) return
        val nextPage = _nextPageByLibrary.value[libraryId] ?: 1
        val repo = repository ?: return
        val sortOption = _librarySortOption.value

        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            _isLoadingMoreItems.value = true
            try {
                val progressMap = repo.getUserProgressMap()
                repo.getLibraryItemsPage(
                    libraryId = libraryId, page = nextPage, limit = FULL_LIBRARY_PAGE_SIZE,
                    sort = sortOption.apiSortField, descending = sortOption.descending,
                    progressByItemId = progressMap
                ).onSuccess { pageResult ->
                    _allItemsByLibrary.update { currentMap ->
                        val existing = currentMap[libraryId].orEmpty()
                        val existingIds = existing.mapTo(HashSet()) { it.id }
                        currentMap + (libraryId to (existing + pageResult.items.filter { it.id !in existingIds }))
                    }
                    _totalItemsByLibrary.update { it + (libraryId to pageResult.total) }
                    _nextPageByLibrary.update { it + (libraryId to nextPage + 1) }
                    _hasMoreByLibrary.update { it + (libraryId to pageResult.hasMore) }
                }
            } finally {
                _isLoadingMoreItems.value = false
            }
        }
    }

    fun loadLibrarySeries(forceRefresh: Boolean = false) {
        val libraryId = _currentLibraryId.value ?: return
        if (!forceRefresh && _seriesByLibrary.value.containsKey(libraryId)) return
        val repo = repository ?: return
        loadSeriesJob?.cancel()
        loadSeriesJob = viewModelScope.launch {
            _isLoadingSeriesList.value = true
            try {
                repo.getLibrarySeriesPage(libraryId, 0, SERIES_PAGE_SIZE).onSuccess { pageResult ->
                    _seriesByLibrary.update { it + (libraryId to pageResult.series) }
                    _totalSeriesByLibrary.update { it + (libraryId to pageResult.total) }
                    _nextSeriesPageByLibrary.update { it + (libraryId to 1) }
                    _hasMoreSeriesByLibrary.update { it + (libraryId to pageResult.hasMore) }
                }.onFailure { err ->
                    _mainErrorMessage.value = "Failed to load series: ${err.message}"
                }
            } finally {
                _isLoadingSeriesList.value = false
            }
        }
    }

    fun loadMoreSeries() {
        val libraryId = _currentLibraryId.value ?: return
        if (_isLoadingSeriesList.value || _hasMoreSeriesByLibrary.value[libraryId] != true) return
        val nextPage = _nextSeriesPageByLibrary.value[libraryId] ?: 1
        val repo = repository ?: return
        loadSeriesJob?.cancel()
        loadSeriesJob = viewModelScope.launch {
            _isLoadingSeriesList.value = true
            try {
                repo.getLibrarySeriesPage(libraryId, nextPage, SERIES_PAGE_SIZE).onSuccess { pageResult ->
                    _seriesByLibrary.update { currentMap ->
                        val existing = currentMap[libraryId].orEmpty()
                        val existingIds = existing.mapTo(HashSet()) { it.id }
                        currentMap + (libraryId to (existing + pageResult.series.filter { it.id !in existingIds }))
                    }
                    _totalSeriesByLibrary.update { it + (libraryId to pageResult.total) }
                    _nextSeriesPageByLibrary.update { it + (libraryId to nextPage + 1) }
                    _hasMoreSeriesByLibrary.update { it + (libraryId to pageResult.hasMore) }
                }
            } finally {
                _isLoadingSeriesList.value = false
            }
        }
    }

    fun openSeries(series: SeriesWithBooks) { _selectedSeries.value = series }

    fun loadLibraryCollections(forceRefresh: Boolean = false) {
        val libraryId = _currentLibraryId.value ?: return
        if (!forceRefresh && _collectionsByLibrary.value.containsKey(libraryId)) return
        val repo = repository ?: return
        loadCollectionsJob?.cancel()
        loadCollectionsJob = viewModelScope.launch {
            _isLoadingCollections.value = true
            try {
                repo.getLibraryCollections(libraryId).onSuccess { list ->
                    _collectionsByLibrary.update { it + (libraryId to list) }
                }.onFailure { err ->
                    _mainErrorMessage.value = "Failed to load collections: ${err.message}"
                }
            } finally {
                _isLoadingCollections.value = false
            }
        }
    }

    fun openCollection(collection: CollectionItem) { _selectedCollection.value = collection }
    fun dismissCollection() { _selectedCollection.value = null }

    fun loadLibraryAuthors(forceRefresh: Boolean = false) {
        val libraryId = _currentLibraryId.value ?: return
        if (!forceRefresh && _authorsByLibrary.value.containsKey(libraryId)) return
        val repo = repository ?: return
        loadAuthorsJob?.cancel()
        loadAuthorsJob = viewModelScope.launch {
            _isLoadingAuthors.value = true
            try {
                repo.getLibraryAuthors(libraryId).onSuccess { list ->
                    _authorsByLibrary.update { it + (libraryId to list) }
                }.onFailure { err ->
                    _mainErrorMessage.value = "Failed to load authors: ${err.message}"
                }
            } finally {
                _isLoadingAuthors.value = false
            }
        }
    }

    fun openAuthor(authorId: String?, authorName: String?) {
        viewModelScope.launch {
            _isLoadingSeries.value = true
            try {
                val repo = repository ?: return@launch
                if (!authorId.isNullOrBlank()) {
                    repo.getAuthorDetails(authorId).onSuccess { details ->
                        _selectedAuthor.value = details
                        return@launch
                    }
                }
                // Fallback: search by author name in active library
                val name = authorName?.takeIf { it.isNotBlank() } ?: return@launch
                val libId = _currentLibraryId.value ?: _selectedLibraryIds.value.firstOrNull() ?: return@launch
                repo.searchLibrary(libId, name, limit = 25).onSuccess { res ->
                    val books = res.book?.map { it.libraryItem }.orEmpty()
                    _selectedAuthor.value = AuthorDetailsResponse(
                        id = authorId ?: name,
                        name = name,
                        libraryItems = books
                    )
                }.onFailure { err ->
                    _mainErrorMessage.value = "Failed to load author: ${err.message}"
                }
            } finally {
                _isLoadingSeries.value = false
            }
        }
    }

    fun dismissAuthor() { _selectedAuthor.value = null }

    private fun refreshCurrentLibraryProgress() {
        val libId = _currentLibraryId.value ?: return
        loadLibraryItems(libId)
    }

    private fun loadLibraryItems(targetLibraryId: String? = null) {
        if (targetLibraryId == null) loadItemsJob?.cancel()
        val job = viewModelScope.launch {
            val selectedIds = _selectedLibraryIds.value
            if (selectedIds.isEmpty()) {
                clearInMemoryLibraryCaches()
                return@launch
            }
            if (targetLibraryId != null && !selectedIds.contains(targetLibraryId)) return@launch
            val repo = repository ?: return@launch
            val sortOption = _librarySortOption.value
            _isLoadingLibrary.value = true

            try {
                val progressMap = repo.getUserProgressMap()
                val librariesToLoad: Collection<String> = targetLibraryId?.let { listOf(it) } ?: selectedIds
                var firstError: String? = null

                coroutineScope {
                    librariesToLoad.map { libraryId ->
                        async {
                            val recentDeferred = async {
                                repo.getLibraryItems(libraryId, _itemLimit.value, "addedAt", true, progressMap)
                            }
                            val continueDeferred = async {
                                repo.getContinueListening(libraryId, _itemLimit.value, progressMap)
                            }
                            val allItemsDeferred = async {
                                repo.getLibraryItemsPage(
                                    libraryId, 0, FULL_LIBRARY_PAGE_SIZE,
                                    sortOption.apiSortField, sortOption.descending, progressMap
                                )
                            }

                            recentDeferred.await().onSuccess { items ->
                                _recentItemsByLibrary.update { it + (libraryId to items.sortedByDescending { i -> i.addedAt ?: 0.0 }) }
                            }.onFailure { err ->
                                if (firstError == null) firstError = err.message
                            }

                            continueDeferred.await().onSuccess { items ->
                                _continueListeningItemsByLibrary.update { it + (libraryId to items) }
                            }

                            allItemsDeferred.await().onSuccess { pageResult ->
                                _allItemsByLibrary.update { it + (libraryId to pageResult.items) }
                                _totalItemsByLibrary.update { it + (libraryId to pageResult.total) }
                                _nextPageByLibrary.update { it + (libraryId to 1) }
                                _hasMoreByLibrary.update { it + (libraryId to pageResult.hasMore) }
                            }.onFailure { err ->
                                if (firstError == null) firstError = err.message
                            }
                        }
                    }.awaitAll()
                }

                if (firstError != null && recentItems.value.isEmpty() &&
                    continueListeningItems.value.isEmpty() && allLibraryItems.value.isEmpty()
                ) {
                    _mainErrorMessage.value = "Failed to load library items: $firstError"
                }
            } finally {
                _isLoadingLibrary.value = false
            }
        }
        if (targetLibraryId == null) loadItemsJob = job
    }

    fun refreshLibraryItems() { loadLibraryItems() }
    fun updateSearchQuery(query: String) { _searchQuery.value = query }

    fun performSearch() {
        viewModelScope.launch {
            val query = _searchQuery.value.trim()
            if (query.isBlank()) return@launch
            val repo = repository ?: return@launch
            val libraryId = _currentLibraryId.value ?: _selectedLibraryIds.value.firstOrNull() ?: return@launch

            _isSearching.value = true
            try {
                repo.searchLibrary(libraryId, query, limit = 15)
                    .onSuccess { _searchResults.value = it }
                    .onFailure { _mainErrorMessage.value = "Search failed: ${it.message}" }
            } finally {
                _isSearching.value = false
            }
        }
    }

    fun searchByNarrator(narratorName: String) {
        _searchQuery.value = narratorName
        performSearch()
    }

    fun selectItem(item: LibraryItem) {
        selectItemJob?.cancel()
        _selectedItem.value = item
        _selectedEpisodeProgress.value = emptyMap()

        selectItemJob = viewModelScope.launch {
            repository?.getItemDetails(item.id)?.onSuccess { fullItem ->
                if (_selectedItem.value?.id == item.id) {
                    val preservedProgress = fullItem.userMediaProgress ?: item.userMediaProgress
                    _selectedItem.value = if (preservedProgress != null) {
                        fullItem.copy(userMediaProgress = preservedProgress)
                    } else fullItem

                    if (fullItem.isPodcast) {
                        _selectedEpisodeProgress.value = repository?.getEpisodeProgressMap(fullItem.id).orEmpty()
                    }
                }
            }
        }
    }

    fun selectItemById(itemId: String) {
        selectItemJob?.cancel()
        _selectedEpisodeProgress.value = emptyMap()
        selectItemJob = viewModelScope.launch {
            repository?.getItemDetails(itemId)?.onSuccess { item ->
                _selectedItem.value = item
                if (item.isPodcast) {
                    _selectedEpisodeProgress.value = repository?.getEpisodeProgressMap(item.id).orEmpty()
                }
            }?.onFailure { error ->
                _mainErrorMessage.value = "Failed to load item details: ${error.message}"
            }
        }
    }

    fun dismissItemDetails() {
        selectItemJob?.cancel()
        _selectedItem.value = null
        _selectedEpisodeProgress.value = emptyMap()
    }

    fun selectSeries(seriesId: String) {
        viewModelScope.launch {
            _isLoadingSeries.value = true
            try {
                val libraryId = _currentLibraryId.value ?: _selectedLibraryIds.value.firstOrNull() ?: return@launch
                repository?.getSeriesWithBooks(libraryId, seriesId)
                    ?.onSuccess { _selectedSeries.value = it }
                    ?.onFailure { _mainErrorMessage.value = "Failed to load series: ${it.message}" }
            } finally {
                _isLoadingSeries.value = false
            }
        }
    }

    fun dismissSeriesDetails() { _selectedSeries.value = null }

    suspend fun downloadEbook(itemId: String, ebookIno: String): Result<ByteArray> {
        val repo = repository ?: return Result.failure(IllegalStateException("Not connected to server"))
        return repo.downloadEbook(itemId, ebookIno)
    }

    // --- Playback with Per-Book Speed & Podcast Episodes ---

    fun playItem(item: LibraryItem) {
        val bookSpeed = securePrefs.getBookPlaybackSpeed(item.id) ?: _preferredPlaybackSpeed.value
        _audioManager.value?.loadItem(item, playbackSpeedOverride = bookSpeed)
    }

    fun playItemFromTime(item: LibraryItem, startTimeSeconds: Double) {
        val bookSpeed = securePrefs.getBookPlaybackSpeed(item.id) ?: _preferredPlaybackSpeed.value
        _audioManager.value?.loadItem(item, startTimeSeconds = startTimeSeconds, playbackSpeedOverride = bookSpeed)
    }

    fun playEpisode(podcastItem: LibraryItem, episode: PodcastEpisode) {
        val bookSpeed = securePrefs.getBookPlaybackSpeed(podcastItem.id) ?: _preferredPlaybackSpeed.value
        _audioManager.value?.loadItem(podcastItem, episode = episode, playbackSpeedOverride = bookSpeed)
    }

    fun setCurrentTab(index: Int) {
        _currentTab.value = index
        when (index) {
            2 -> loadLibrarySeries()
            3 -> loadLibraryCollections()
            4 -> loadLibraryAuthors()
        }
    }

    fun playPause() {
        _audioManager.value?.let { if (it.isPlaying.value) it.pause() else it.play() }
    }

    fun skipForward() { _audioManager.value?.skipForward(_skipForwardSeconds.value) }
    fun skipBackward() { _audioManager.value?.skipBackward(_skipBackwardSeconds.value) }
    fun nextTrack() { _audioManager.value?.nextTrack() }
    fun previousTrack() { _audioManager.value?.previousTrack() }
    fun seekTo(position: Long) { _audioManager.value?.seekTo(position) }
    fun setSleepTimerMinutes(minutes: Int) { _audioManager.value?.setSleepTimerMinutes(minutes) }
    fun setSleepTimerEndOfChapter() { _audioManager.value?.setSleepTimerEndOfChapter() }
    fun cancelSleepTimer() { _audioManager.value?.cancelSleepTimer() }

    private fun currentLivePlaybackSpeed(): Float {
        return _audioManager.value?.playbackSpeed?.value ?: _preferredPlaybackSpeed.value
    }

    /**
     * Adjusts playback speed for the currently playing book (saved per-book!),
     * or updates global default if nothing is playing.
     */
    fun increaseSpeed() {
        val next = roundSpeed(currentLivePlaybackSpeed() + 0.1f)
        applyActiveOrDefaultSpeed(next)
    }

    fun decreaseSpeed() {
        val next = roundSpeed(currentLivePlaybackSpeed() - 0.1f)
        applyActiveOrDefaultSpeed(next)
    }

    private fun applyActiveOrDefaultSpeed(speed: Float) {
        val activeItemId = currentItem.value?.id
        if (activeItemId != null) {
            securePrefs.saveBookPlaybackSpeed(activeItemId, speed)
            _audioManager.value?.setPlaybackSpeed(speed)
        } else {
            updatePreferredPlaybackSpeed(speed)
        }
    }

    fun setCurrentLibrary(libraryId: String) {
        if (!_selectedLibraryIds.value.contains(libraryId)) return
        if (_currentLibraryId.value == libraryId) return
        setCurrentLibraryInternal(libraryId, persist = true)
        persistActiveServerLibraryState()
        val hasRecent = _recentItemsByLibrary.value.containsKey(libraryId)
        val hasContinue = _continueListeningItemsByLibrary.value.containsKey(libraryId)
        val hasAll = _allItemsByLibrary.value.containsKey(libraryId)
        if (!hasRecent || !hasContinue || !hasAll) loadLibraryItems(libraryId)
        when (_currentTab.value) {
            2 -> loadLibrarySeries()
            3 -> loadLibraryCollections()
            4 -> loadLibraryAuthors()
        }
    }

    // --- Settings ---

    fun updateItemLimit(limit: Int) {
        val clamped = limit.coerceIn(5, 50)
        _itemLimit.value = clamped
        securePrefs.saveItemLimit(clamped)
        refreshLibraryItems()
    }

    fun updateProgressBarColor(color: String) {
        _progressBarColor.value = color
        securePrefs.saveProgressBarColor(color)
    }

    fun updatePreferredPlaybackSpeed(speed: Float) {
        val rounded = roundSpeed(speed)
        _preferredPlaybackSpeed.value = rounded
        securePrefs.savePreferredPlaybackSpeed(rounded)
        if (currentItem.value == null) {
            _audioManager.value?.setPlaybackSpeed(rounded)
        }
    }

    fun updateOledBlackoutMinutes(minutes: Int) {
        val safe = minutes.coerceIn(0, 60)
        _oledBlackoutMinutes.value = safe
        securePrefs.saveOledBlackoutMinutes(safe)
    }

    fun updateSkipBackwardSeconds(seconds: Int) {
        val safe = seconds.coerceIn(5, 120)
        _skipBackwardSeconds.value = safe
        securePrefs.saveSkipBackwardSeconds(safe)
        _audioManager.value?.updateSkipIntervals(safe, _skipForwardSeconds.value)
    }

    fun updateSkipForwardSeconds(seconds: Int) {
        val safe = seconds.coerceIn(5, 120)
        _skipForwardSeconds.value = safe
        securePrefs.saveSkipForwardSeconds(safe)
        _audioManager.value?.updateSkipIntervals(_skipBackwardSeconds.value, safe)
    }

    fun updateAudioOutputMode(mode: AudioOutputMode) {
        _audioOutputMode.value = mode
        securePrefs.saveAudioOutputMode(mode)
        _audioManager.value?.setAudioOutputMode(mode)
    }

    fun updateSkipSilenceEnabled(enabled: Boolean) {
        _skipSilenceEnabled.value = enabled
        securePrefs.saveSkipSilenceEnabled(enabled)
        _audioManager.value?.setSkipSilenceEnabled(enabled)
    }

    fun updateSpeechBoostDb(db: Int) {
        val safe = db.coerceIn(0, 12)
        _speechBoostDb.value = safe
        securePrefs.saveSpeechBoostDb(safe)
        _audioManager.value?.setSpeechBoostDb(safe)
    }

    fun updateAutoPlayNextInSeries(enabled: Boolean) {
        _autoPlayNextInSeries.value = enabled
        securePrefs.saveAutoPlayNextInSeries(enabled)
    }

    fun updateEpubTheme(theme: EpubTheme) {
        _epubTheme.value = theme
        securePrefs.saveEpubTheme(theme)
    }

    fun updateEpubFontSizeSp(sizeSp: Int) {
        val clamped = sizeSp.coerceIn(14, 28)
        _epubFontSizeSp.value = clamped
        securePrefs.saveEpubFontSizeSp(clamped)
    }

    fun getSavedEpubSpread(itemId: String): Int = securePrefs.getEpubSpread(itemId)
    fun saveEpubSpread(itemId: String, spreadIndex: Int) { securePrefs.saveEpubSpread(itemId, spreadIndex) }

    fun logout() {
        cancelLibraryAndSelectionJobs()
        _audioManager.value?.release()
        _audioManager.value = null
        repository = null
        RetrofitClient.reset()
        securePrefs.clear()

        _servers.value = emptyList()
        _activeServerId.value = null
        _isAddingServer.value = false
        _serverName.value = ""
        _hostUrl.value = ""
        _apiKey.value = ""
        _username.value = ""
        _password.value = ""
        _userDisplayName.value = null
        _errorMessage.value = null
        _mainErrorMessage.value = null
        _selectedLibraryIds.value = emptySet()
        _libraries.value = emptyList()
        _playbackQueue.value = emptyList()
        _currentItemBookmarks.value = emptyList()
        clearInMemoryLibraryCaches()
        _currentTab.value = 1
        setCurrentLibraryInternal(null, persist = true)
        _uiState.value = UiState.Login
    }

    private fun cancelLibraryAndSelectionJobs() {
        selectItemJob?.cancel()
        loadItemsJob?.cancel()
        loadMoreJob?.cancel()
        loadSeriesJob?.cancel()
        loadCollectionsJob?.cancel()
        loadAuthorsJob?.cancel()
    }

    private fun clearInMemoryLibraryCaches() {
        _recentItemsByLibrary.value = emptyMap()
        _continueListeningItemsByLibrary.value = emptyMap()
        _allItemsByLibrary.value = emptyMap()
        _totalItemsByLibrary.value = emptyMap()
        _nextPageByLibrary.value = emptyMap()
        _hasMoreByLibrary.value = emptyMap()
        _seriesByLibrary.value = emptyMap()
        _totalSeriesByLibrary.value = emptyMap()
        _nextSeriesPageByLibrary.value = emptyMap()
        _hasMoreSeriesByLibrary.value = emptyMap()
        _collectionsByLibrary.value = emptyMap()
        _authorsByLibrary.value = emptyMap()
        _selectedCollection.value = null
        _selectedAuthor.value = null
        _searchQuery.value = ""
        _searchResults.value = null
        _selectedItem.value = null
        _selectedSeries.value = null
        _selectedEpisodeProgress.value = emptyMap()
    }

    override fun onCleared() {
        super.onCleared()
        _audioManager.value?.release()
        _audioManager.value = null
    }

    private fun ensureCurrentLibrary(triggerLoad: Boolean = true) {
        val selected = _selectedLibraryIds.value
        if (selected.isEmpty()) {
            setCurrentLibraryInternal(null, persist = true)
            return
        }
        val current = _currentLibraryId.value
        if (current != null && selected.contains(current)) return

        persistedCurrentLibraryId?.let { savedId ->
            if (selected.contains(savedId)) {
                setCurrentLibraryInternal(savedId, persist = false)
                if (triggerLoad && (!_recentItemsByLibrary.value.containsKey(savedId) ||
                        !_continueListeningItemsByLibrary.value.containsKey(savedId) ||
                        !_allItemsByLibrary.value.containsKey(savedId))
                ) loadLibraryItems(savedId)
                return
            }
        }

        val availableLibraries = _libraries.value
        if (availableLibraries.isEmpty()) return
        val fallbackId = availableLibraries.firstOrNull { selected.contains(it.id) }?.id ?: selected.first()
        setCurrentLibraryInternal(fallbackId, persist = true)
        if (triggerLoad && (!_recentItemsByLibrary.value.containsKey(fallbackId) ||
                !_continueListeningItemsByLibrary.value.containsKey(fallbackId) ||
                !_allItemsByLibrary.value.containsKey(fallbackId))
        ) loadLibraryItems(fallbackId)
    }

    private fun setCurrentLibraryInternal(libraryId: String?, persist: Boolean) {
        _currentLibraryId.value = libraryId
        if (persist) {
            persistedCurrentLibraryId = libraryId
            securePrefs.saveCurrentLibraryId(libraryId)
        }
    }

    private fun formatTimestamp(totalSec: Long): String {
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    sealed class UiState {
        data object Loading : UiState()
        data object Login : UiState()
        data object LibrarySelection : UiState()
        data object Main : UiState()
    }

    companion object {
        const val FULL_LIBRARY_PAGE_SIZE = 50
        const val SERIES_PAGE_SIZE = 50

        fun roundSpeed(speed: Float): Float = ((speed * 10f).roundToInt() / 10f).coerceIn(0.5f, 3.0f)

        fun applyFilter(items: List<LibraryItem>, filter: LibraryFilterOption): List<LibraryItem> {
            return when (filter) {
                LibraryFilterOption.ALL -> items
                LibraryFilterOption.UNFINISHED -> items.filter { !it.isFinished }
                LibraryFilterOption.IN_PROGRESS -> items.filter {
                    !it.isFinished && (it.userMediaProgress?.progressFraction() ?: 0.0) > 0.0
                }
                LibraryFilterOption.FINISHED -> items.filter { it.isFinished }
            }
        }
    }
}
