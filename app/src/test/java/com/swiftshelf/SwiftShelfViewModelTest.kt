package com.swiftshelf

import android.app.Application
import com.swiftshelf.data.model.AudioOutputMode
import com.swiftshelf.data.model.EpubTheme
import com.swiftshelf.data.model.LibraryFilterOption
import com.swiftshelf.data.model.LibraryItem
import com.swiftshelf.data.model.LibrarySortOption
import com.swiftshelf.data.model.Media
import com.swiftshelf.data.model.ServerProfile
import com.swiftshelf.data.model.UserMediaProgress
import com.swiftshelf.util.PreferencesStorage
import com.swiftshelf.util.SecurePreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

private class FakePreferencesStorage : PreferencesStorage {
    private var servers: List<ServerProfile> = emptyList()
    private var activeServerId: String? = null
    private var hostUrl: String? = null
    private var apiKey: String? = null
    private var username: String? = null
    private var selectedLibraries: Set<String> = emptySet()
    private var itemLimit: Int = SecurePreferences.DEFAULT_ITEM_LIMIT
    private var progressBarColor: String = SecurePreferences.DEFAULT_PROGRESS_COLOR
    private var playbackSpeed: Float = SecurePreferences.DEFAULT_PLAYBACK_SPEED
    private var oledBlackoutMinutes: Int = SecurePreferences.DEFAULT_OLED_BLACKOUT_MINUTES
    private var skipBackwardSeconds: Int = SecurePreferences.DEFAULT_SKIP_BACKWARD_SECONDS
    private var skipForwardSeconds: Int = SecurePreferences.DEFAULT_SKIP_FORWARD_SECONDS
    private var audioOutputMode: AudioOutputMode = AudioOutputMode.AUTO
    private var skipSilenceEnabled: Boolean = false
    private var speechBoostDb: Int = 0
    private var autoPlayNextInSeries: Boolean = true
    private val bookSpeeds = mutableMapOf<String, Float>()
    private val epubSpreads = mutableMapOf<String, Int>()
    private var epubTheme: EpubTheme = EpubTheme.OLED_DARK
    private var epubFontSizeSp: Int = SecurePreferences.DEFAULT_EPUB_FONT_SIZE_SP
    private var currentLibraryId: String? = null

    override fun getServers(): List<ServerProfile> = servers
    override fun saveServers(servers: List<ServerProfile>) { this.servers = servers }
    override fun getActiveServerId(): String? = activeServerId
    override fun saveActiveServerId(serverId: String?) { activeServerId = serverId }

    override fun saveHostUrl(hostUrl: String) { this.hostUrl = hostUrl }
    override fun getHostUrl(): String? = hostUrl
    override fun saveApiKey(apiKey: String) { this.apiKey = apiKey }
    override fun getApiKey(): String? = apiKey
    override fun saveUsername(username: String?) { this.username = username }
    override fun getUsername(): String? = username
    override fun saveSelectedLibraries(libraryIds: Set<String>) { selectedLibraries = libraryIds.toSet() }
    override fun getSelectedLibraries(): Set<String> = selectedLibraries
    override fun saveItemLimit(limit: Int) { itemLimit = limit }
    override fun getItemLimit(): Int = itemLimit
    override fun saveProgressBarColor(color: String) { progressBarColor = color }
    override fun getProgressBarColor(): String = progressBarColor
    override fun savePreferredPlaybackSpeed(speed: Float) { playbackSpeed = speed }
    override fun getPreferredPlaybackSpeed(): Float = playbackSpeed
    override fun saveOledBlackoutMinutes(minutes: Int) { oledBlackoutMinutes = minutes }
    override fun getOledBlackoutMinutes(): Int = oledBlackoutMinutes
    override fun saveSkipBackwardSeconds(seconds: Int) { skipBackwardSeconds = seconds }
    override fun getSkipBackwardSeconds(): Int = skipBackwardSeconds
    override fun saveSkipForwardSeconds(seconds: Int) { skipForwardSeconds = seconds }
    override fun getSkipForwardSeconds(): Int = skipForwardSeconds
    override fun saveAudioOutputMode(mode: AudioOutputMode) { audioOutputMode = mode }
    override fun getAudioOutputMode(): AudioOutputMode = audioOutputMode
    override fun saveSkipSilenceEnabled(enabled: Boolean) { skipSilenceEnabled = enabled }
    override fun getSkipSilenceEnabled(): Boolean = skipSilenceEnabled
    override fun saveSpeechBoostDb(db: Int) { speechBoostDb = db }
    override fun getSpeechBoostDb(): Int = speechBoostDb
    override fun saveAutoPlayNextInSeries(enabled: Boolean) { autoPlayNextInSeries = enabled }
    override fun getAutoPlayNextInSeries(): Boolean = autoPlayNextInSeries
    override fun saveBookPlaybackSpeed(itemId: String, speed: Float) { bookSpeeds[itemId] = speed }
    override fun getBookPlaybackSpeed(itemId: String): Float? = bookSpeeds[itemId]
    override fun saveEpubSpread(itemId: String, spreadIndex: Int) { epubSpreads[itemId] = spreadIndex.coerceAtLeast(0) }
    override fun getEpubSpread(itemId: String): Int = epubSpreads[itemId] ?: 0
    override fun saveEpubTheme(theme: EpubTheme) { epubTheme = theme }
    override fun getEpubTheme(): EpubTheme = epubTheme
    override fun saveEpubFontSizeSp(sizeSp: Int) { epubFontSizeSp = sizeSp }
    override fun getEpubFontSizeSp(): Int = epubFontSizeSp
    override fun saveCurrentLibraryId(libraryId: String?) { currentLibraryId = libraryId }
    override fun getCurrentLibraryId(): String? = currentLibraryId
    override fun clear() {
        servers = emptyList()
        activeServerId = null
        hostUrl = null
        apiKey = null
        username = null
        selectedLibraries = emptySet()
        currentLibraryId = null
    }
    override fun isLoggedIn(): Boolean = servers.isNotEmpty() || (!hostUrl.isNullOrEmpty() && !apiKey.isNullOrEmpty())
}

@ExperimentalCoroutinesApi
class SwiftShelfViewModelTest {

    private lateinit var fakePrefs: FakePreferencesStorage
    private lateinit var viewModel: SwiftShelfViewModel
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        fakePrefs = FakePreferencesStorage()
        viewModel = SwiftShelfViewModel(Application(), fakePrefs)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial uiState is Login with sensible OLED, soundbar, and skip defaults`() = runTest {
        assertEquals(SwiftShelfViewModel.UiState.Login, viewModel.uiState.value)
        assertTrue(viewModel.autoDefaultLocalPort.value)
        assertEquals(LibrarySortOption.TITLE_ASC, viewModel.librarySortOption.value)
        assertEquals(LibraryFilterOption.ALL, viewModel.libraryFilterOption.value)
        assertEquals(5, viewModel.oledBlackoutMinutes.value)
        assertEquals(10, viewModel.skipBackwardSeconds.value)
        assertEquals(30, viewModel.skipForwardSeconds.value)
        assertEquals(AudioOutputMode.AUTO, viewModel.audioOutputMode.value)
        assertFalse(viewModel.skipSilenceEnabled.value)
        assertEquals(0, viewModel.speechBoostDb.value)
        assertTrue(viewModel.autoPlayNextInSeries.value)
        assertEquals(EpubTheme.OLED_DARK, viewModel.epubTheme.value)
        assertEquals(18, viewModel.epubFontSizeSp.value)
    }

    @Test
    fun `OLED blackout and custom skip intervals persist correctly`() = runTest {
        viewModel.updateOledBlackoutMinutes(3)
        viewModel.updateSkipBackwardSeconds(15)
        viewModel.updateSkipForwardSeconds(45)

        assertEquals(3, viewModel.oledBlackoutMinutes.value)
        assertEquals(3, fakePrefs.getOledBlackoutMinutes())
        assertEquals(15, viewModel.skipBackwardSeconds.value)
        assertEquals(15, fakePrefs.getSkipBackwardSeconds())
        assertEquals(45, viewModel.skipForwardSeconds.value)
        assertEquals(45, fakePrefs.getSkipForwardSeconds())
    }

    @Test
    fun `soundbar audio output mode, DSP, and auto-play next persist and clamp correctly`() = runTest {
        viewModel.updateAudioOutputMode(AudioOutputMode.PASSTHROUGH)
        assertEquals(AudioOutputMode.PASSTHROUGH, viewModel.audioOutputMode.value)
        assertEquals(AudioOutputMode.PASSTHROUGH, fakePrefs.getAudioOutputMode())

        viewModel.updateAudioOutputMode(AudioOutputMode.FORCE_PCM)
        assertEquals(AudioOutputMode.FORCE_PCM, viewModel.audioOutputMode.value)

        viewModel.updateSkipSilenceEnabled(true)
        assertTrue(viewModel.skipSilenceEnabled.value)
        assertTrue(fakePrefs.getSkipSilenceEnabled())

        viewModel.updateSpeechBoostDb(6)
        assertEquals(6, viewModel.speechBoostDb.value)
        assertEquals(6, fakePrefs.getSpeechBoostDb())

        viewModel.updateSpeechBoostDb(25)
        assertEquals(12, viewModel.speechBoostDb.value)

        viewModel.updateSpeechBoostDb(-5)
        assertEquals(0, viewModel.speechBoostDb.value)

        viewModel.updateAutoPlayNextInSeries(false)
        assertFalse(viewModel.autoPlayNextInSeries.value)
        assertFalse(fakePrefs.getAutoPlayNextInSeries())
    }

    @Test
    fun `EPUB theme, font size clamping, and per-book reading position persist`() = runTest {
        viewModel.updateEpubTheme(EpubTheme.SEPIA)
        assertEquals(EpubTheme.SEPIA, viewModel.epubTheme.value)
        assertEquals(EpubTheme.SEPIA, fakePrefs.getEpubTheme())

        viewModel.updateEpubFontSizeSp(22)
        assertEquals(22, viewModel.epubFontSizeSp.value)
        viewModel.updateEpubFontSizeSp(100)
        assertEquals(28, viewModel.epubFontSizeSp.value)
        viewModel.updateEpubFontSizeSp(4)
        assertEquals(14, viewModel.epubFontSizeSp.value)

        viewModel.saveEpubSpread("book-42", 17)
        assertEquals(17, viewModel.getSavedEpubSpread("book-42"))
        assertEquals(0, viewModel.getSavedEpubSpread("book-other"))
    }

    @Test
    fun `playback queue adds without duplicates, removes, and clears`() = runTest {
        val bookA = LibraryItem(id = "a", media = Media(100.0, null, null, null, null, null))
        val bookB = LibraryItem(id = "b", media = Media(200.0, null, null, null, null, null))

        viewModel.addToQueue(bookA)
        viewModel.addToQueue(bookA) // duplicate ignored
        viewModel.addToQueue(bookB)
        assertEquals(listOf("a", "b"), viewModel.playbackQueue.value.map { it.id })

        viewModel.removeFromQueue("a")
        assertEquals(listOf("b"), viewModel.playbackQueue.value.map { it.id })

        viewModel.clearQueue()
        assertTrue(viewModel.playbackQueue.value.isEmpty())
    }

    @Test
    fun `applyFilter partitions unstarted, in-progress, and finished items accurately`() {
        fun makeItem(id: String, progress: Double?, isFinished: Boolean?): LibraryItem {
            val userProgress = if (progress != null || isFinished != null) {
                UserMediaProgress(
                    id = id,
                    libraryItemId = id,
                    duration = 100.0,
                    progress = progress,
                    currentTime = (progress ?: 0.0) * 100.0,
                    isFinished = isFinished,
                    hideFromContinueListening = false,
                    lastUpdate = 0L,
                    startedAt = 0L,
                    finishedAt = null
                )
            } else null

            return LibraryItem(
                id = id,
                media = Media(100.0, null, null, null, null, null),
                userMediaProgress = userProgress
            )
        }

        val items = listOf(
            makeItem("unstarted", null, null),
            makeItem("in_progress", 0.4, false),
            makeItem("finished", 1.0, true)
        )

        assertEquals(listOf("unstarted", "in_progress", "finished"), SwiftShelfViewModel.applyFilter(items, LibraryFilterOption.ALL).map { it.id })
        assertEquals(listOf("unstarted", "in_progress"), SwiftShelfViewModel.applyFilter(items, LibraryFilterOption.UNFINISHED).map { it.id })
        assertEquals(listOf("in_progress"), SwiftShelfViewModel.applyFilter(items, LibraryFilterOption.IN_PROGRESS).map { it.id })
        assertEquals(listOf("finished"), SwiftShelfViewModel.applyFilter(items, LibraryFilterOption.FINISHED).map { it.id })
    }

    @Test
    fun `selecting and dismissing item updates selectedItem state`() = runTest {
        val testItem = LibraryItem(
            id = "1",
            media = Media(
                duration = 100.0,
                coverPath = null,
                metadata = null,
                audioFiles = null,
                chapters = null,
                tracks = null
            ),
            userMediaProgress = null,
            libraryFiles = null,
            addedAt = 0.0,
            updatedAt = 0.0
        )

        viewModel.selectItem(testItem)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(testItem, viewModel.selectedItem.value)

        viewModel.dismissItemDetails()
        assertNull(viewModel.selectedItem.value)
    }

    @Test
    fun `playback speed increments without floating point drift`() = runTest {
        viewModel.updatePreferredPlaybackSpeed(1.0f)
        repeat(3) { viewModel.increaseSpeed() }
        assertEquals(1.3f, viewModel.preferredPlaybackSpeed.value, 0.0001f)

        repeat(2) { viewModel.decreaseSpeed() }
        assertEquals(1.1f, viewModel.preferredPlaybackSpeed.value, 0.0001f)
    }

    @Test
    fun `startAddServer resets login form and enables adding state`() = runTest {
        viewModel.updateHostUrl("http://192.168.1.50:13378")
        viewModel.updateServerName("Home")
        viewModel.startAddServer()

        assertTrue(viewModel.isAddingServer.value)
        assertEquals("", viewModel.hostUrl.value)
        assertEquals("", viewModel.serverName.value)
        assertTrue(viewModel.autoDefaultLocalPort.value)
        assertEquals(SwiftShelfViewModel.UiState.Login, viewModel.uiState.value)
    }

    @Test
    fun `setLibrarySortOption updates active sort order`() = runTest {
        viewModel.setLibrarySortOption(LibrarySortOption.AUTHOR_ASC)
        assertEquals(LibrarySortOption.AUTHOR_ASC, viewModel.librarySortOption.value)

        viewModel.setLibrarySortOption(LibrarySortOption.ADDED_DESC)
        assertEquals(LibrarySortOption.ADDED_DESC, viewModel.librarySortOption.value)
    }

    @Test
    fun `logout clears credentials, servers, search, and selections`() = runTest {
        viewModel.updateHostUrl("https://example.com")
        viewModel.updateApiKey("secret-key")
        viewModel.updateUsername("alice")
        viewModel.updatePassword("password123")
        viewModel.updateSearchQuery("dune")
        viewModel.toggleLibrarySelection("lib-1")

        viewModel.logout()

        assertEquals(SwiftShelfViewModel.UiState.Login, viewModel.uiState.value)
        assertEquals("", viewModel.hostUrl.value)
        assertEquals("", viewModel.apiKey.value)
        assertEquals("", viewModel.username.value)
        assertEquals("", viewModel.password.value)
        assertEquals("", viewModel.searchQuery.value)
        assertTrue(viewModel.servers.value.isEmpty())
        assertTrue(viewModel.selectedLibraryIds.value.isEmpty())
    }
}
