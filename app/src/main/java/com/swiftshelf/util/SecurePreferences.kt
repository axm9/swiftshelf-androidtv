package com.swiftshelf.util

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.swiftshelf.data.model.AudioOutputMode
import com.swiftshelf.data.model.EpubTheme
import com.swiftshelf.data.model.ServerProfile
import java.io.IOException
import java.security.GeneralSecurityException

interface PreferencesStorage {
    fun getServers(): List<ServerProfile>
    fun saveServers(servers: List<ServerProfile>)
    fun getActiveServerId(): String?
    fun saveActiveServerId(serverId: String?)

    fun saveHostUrl(hostUrl: String)
    fun getHostUrl(): String?
    fun saveApiKey(apiKey: String)
    fun getApiKey(): String?
    fun saveUsername(username: String?)
    fun getUsername(): String?
    fun saveSelectedLibraries(libraryIds: Set<String>)
    fun getSelectedLibraries(): Set<String>
    fun saveItemLimit(limit: Int)
    fun getItemLimit(): Int
    fun saveProgressBarColor(color: String)
    fun getProgressBarColor(): String
    fun savePreferredPlaybackSpeed(speed: Float)
    fun getPreferredPlaybackSpeed(): Float
    fun saveOledBlackoutMinutes(minutes: Int)
    fun getOledBlackoutMinutes(): Int
    fun saveSkipBackwardSeconds(seconds: Int)
    fun getSkipBackwardSeconds(): Int
    fun saveSkipForwardSeconds(seconds: Int)
    fun getSkipForwardSeconds(): Int
    fun saveAudioOutputMode(mode: AudioOutputMode)
    fun getAudioOutputMode(): AudioOutputMode
    fun saveSkipSilenceEnabled(enabled: Boolean)
    fun getSkipSilenceEnabled(): Boolean
    fun saveSpeechBoostDb(db: Int)
    fun getSpeechBoostDb(): Int
    fun saveAutoPlayNextInSeries(enabled: Boolean)
    fun getAutoPlayNextInSeries(): Boolean
    fun saveBookPlaybackSpeed(itemId: String, speed: Float)
    fun getBookPlaybackSpeed(itemId: String): Float?
    fun saveEpubSpread(itemId: String, spreadIndex: Int)
    fun getEpubSpread(itemId: String): Int
    fun saveEpubTheme(theme: EpubTheme)
    fun getEpubTheme(): EpubTheme
    fun saveEpubFontSizeSp(sizeSp: Int)
    fun getEpubFontSizeSp(): Int
    fun saveCurrentLibraryId(libraryId: String?)
    fun getCurrentLibraryId(): String?
    fun clear()
    fun isLoggedIn(): Boolean
}

class SecurePreferences(context: Context) : PreferencesStorage {

    private val appContext = context.applicationContext
    private val gson = Gson()

    private val sharedPreferences: SharedPreferences by lazy {
        createEncryptedPrefsWithRecovery()
    }

    private fun createEncryptedPrefsWithRecovery(): SharedPreferences {
        return try {
            createEncryptedPrefs()
        } catch (e: GeneralSecurityException) {
            Log.w(TAG, "EncryptedSharedPreferences key invalid; clearing and recreating", e)
            resetCorruptedPrefs()
            createEncryptedPrefs()
        } catch (e: IOException) {
            Log.w(TAG, "EncryptedSharedPreferences IO failure; clearing and recreating", e)
            resetCorruptedPrefs()
            createEncryptedPrefs()
        }
    }

    private fun createEncryptedPrefs(): SharedPreferences {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        return EncryptedSharedPreferences.create(
            appContext,
            PREFS_FILENAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private fun resetCorruptedPrefs() {
        try {
            appContext.deleteSharedPreferences(PREFS_FILENAME)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete corrupted preferences file", e)
        }
    }

    override fun getServers(): List<ServerProfile> {
        val json = sharedPreferences.getString(KEY_SERVERS_JSON, null)
        if (!json.isNullOrBlank()) {
            return try {
                val type = object : TypeToken<List<ServerProfile>>() {}.type
                gson.fromJson<List<ServerProfile>>(json, type) ?: emptyList()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to parse saved servers JSON", e)
                emptyList()
            }
        }

        val legacyHost = getHostUrl()
        val legacyKey = getApiKey()
        if (!legacyHost.isNullOrEmpty() && !legacyKey.isNullOrEmpty()) {
            val migrated = ServerProfile(
                name = ServerProfile.extractHostLabel(legacyHost),
                hostUrl = legacyHost,
                apiKey = legacyKey,
                username = getUsername(),
                selectedLibraryIds = getSelectedLibraries(),
                currentLibraryId = getCurrentLibraryId()
            )
            saveServers(listOf(migrated))
            saveActiveServerId(migrated.id)
            return listOf(migrated)
        }

        return emptyList()
    }

    override fun saveServers(servers: List<ServerProfile>) {
        sharedPreferences.edit().putString(KEY_SERVERS_JSON, gson.toJson(servers)).apply()
    }

    override fun getActiveServerId(): String? = sharedPreferences.getString(KEY_ACTIVE_SERVER_ID, null)

    override fun saveActiveServerId(serverId: String?) {
        sharedPreferences.edit().apply {
            if (serverId.isNullOrBlank()) remove(KEY_ACTIVE_SERVER_ID)
            else putString(KEY_ACTIVE_SERVER_ID, serverId)
        }.apply()
    }

    override fun saveHostUrl(hostUrl: String) {
        sharedPreferences.edit().putString(KEY_HOST_URL, hostUrl.trim()).apply()
    }

    override fun getHostUrl(): String? = sharedPreferences.getString(KEY_HOST_URL, null)?.trim()

    override fun saveApiKey(apiKey: String) {
        sharedPreferences.edit().putString(KEY_API_KEY, apiKey.trim()).apply()
    }

    override fun getApiKey(): String? = sharedPreferences.getString(KEY_API_KEY, null)?.trim()

    override fun saveUsername(username: String?) {
        sharedPreferences.edit().apply {
            if (username.isNullOrBlank()) remove(KEY_USERNAME)
            else putString(KEY_USERNAME, username.trim())
        }.apply()
    }

    override fun getUsername(): String? = sharedPreferences.getString(KEY_USERNAME, null)?.trim()

    override fun saveSelectedLibraries(libraryIds: Set<String>) {
        sharedPreferences.edit().putStringSet(KEY_SELECTED_LIBRARIES, libraryIds.toSet()).apply()
    }

    override fun getSelectedLibraries(): Set<String> =
        sharedPreferences.getStringSet(KEY_SELECTED_LIBRARIES, emptySet())?.toSet() ?: emptySet()

    override fun saveItemLimit(limit: Int) {
        sharedPreferences.edit().putInt(KEY_ITEM_LIMIT, limit).apply()
    }

    override fun getItemLimit(): Int = sharedPreferences.getInt(KEY_ITEM_LIMIT, DEFAULT_ITEM_LIMIT)

    override fun saveProgressBarColor(color: String) {
        sharedPreferences.edit().putString(KEY_PROGRESS_COLOR, color).apply()
    }

    override fun getProgressBarColor(): String =
        sharedPreferences.getString(KEY_PROGRESS_COLOR, DEFAULT_PROGRESS_COLOR) ?: DEFAULT_PROGRESS_COLOR

    override fun savePreferredPlaybackSpeed(speed: Float) {
        sharedPreferences.edit().putFloat(KEY_PLAYBACK_SPEED, speed).apply()
    }

    override fun getPreferredPlaybackSpeed(): Float =
        sharedPreferences.getFloat(KEY_PLAYBACK_SPEED, DEFAULT_PLAYBACK_SPEED)

    override fun saveOledBlackoutMinutes(minutes: Int) {
        sharedPreferences.edit().putInt(KEY_OLED_BLACKOUT_MINUTES, minutes).apply()
    }

    override fun getOledBlackoutMinutes(): Int =
        sharedPreferences.getInt(KEY_OLED_BLACKOUT_MINUTES, DEFAULT_OLED_BLACKOUT_MINUTES)

    override fun saveSkipBackwardSeconds(seconds: Int) {
        sharedPreferences.edit().putInt(KEY_SKIP_BACKWARD_SECONDS, seconds).apply()
    }

    override fun getSkipBackwardSeconds(): Int =
        sharedPreferences.getInt(KEY_SKIP_BACKWARD_SECONDS, DEFAULT_SKIP_BACKWARD_SECONDS)

    override fun saveSkipForwardSeconds(seconds: Int) {
        sharedPreferences.edit().putInt(KEY_SKIP_FORWARD_SECONDS, seconds).apply()
    }

    override fun getSkipForwardSeconds(): Int =
        sharedPreferences.getInt(KEY_SKIP_FORWARD_SECONDS, DEFAULT_SKIP_FORWARD_SECONDS)

    override fun saveAudioOutputMode(mode: AudioOutputMode) {
        sharedPreferences.edit().putString(KEY_AUDIO_OUTPUT_MODE, mode.name).apply()
    }

    override fun getAudioOutputMode(): AudioOutputMode {
        val raw = sharedPreferences.getString(KEY_AUDIO_OUTPUT_MODE, null)
        return AudioOutputMode.entries.firstOrNull { it.name == raw } ?: AudioOutputMode.AUTO
    }

    override fun saveSkipSilenceEnabled(enabled: Boolean) {
        sharedPreferences.edit().putBoolean(KEY_SKIP_SILENCE, enabled).apply()
    }

    override fun getSkipSilenceEnabled(): Boolean =
        sharedPreferences.getBoolean(KEY_SKIP_SILENCE, false)

    override fun saveSpeechBoostDb(db: Int) {
        sharedPreferences.edit().putInt(KEY_SPEECH_BOOST_DB, db).apply()
    }

    override fun getSpeechBoostDb(): Int =
        sharedPreferences.getInt(KEY_SPEECH_BOOST_DB, 0)

    override fun saveAutoPlayNextInSeries(enabled: Boolean) {
        sharedPreferences.edit().putBoolean(KEY_AUTO_PLAY_NEXT_SERIES, enabled).apply()
    }

    override fun getAutoPlayNextInSeries(): Boolean =
        sharedPreferences.getBoolean(KEY_AUTO_PLAY_NEXT_SERIES, true)

    private fun getBookSpeedsMap(): MutableMap<String, Float> {
        val json = sharedPreferences.getString(KEY_BOOK_SPEEDS_JSON, null) ?: return mutableMapOf()
        return try {
            val type = object : TypeToken<MutableMap<String, Float>>() {}.type
            gson.fromJson(json, type) ?: mutableMapOf()
        } catch (_: Exception) {
            mutableMapOf()
        }
    }

    override fun saveBookPlaybackSpeed(itemId: String, speed: Float) {
        val map = getBookSpeedsMap()
        map[itemId] = speed
        sharedPreferences.edit().putString(KEY_BOOK_SPEEDS_JSON, gson.toJson(map)).apply()
    }

    override fun getBookPlaybackSpeed(itemId: String): Float? = getBookSpeedsMap()[itemId]

    private fun getEpubPositionsMap(): MutableMap<String, Int> {
        val json = sharedPreferences.getString(KEY_EPUB_POSITIONS_JSON, null) ?: return mutableMapOf()
        return try {
            val type = object : TypeToken<MutableMap<String, Int>>() {}.type
            gson.fromJson(json, type) ?: mutableMapOf()
        } catch (_: Exception) {
            mutableMapOf()
        }
    }

    override fun saveEpubSpread(itemId: String, spreadIndex: Int) {
        val map = getEpubPositionsMap()
        map[itemId] = spreadIndex.coerceAtLeast(0)
        sharedPreferences.edit().putString(KEY_EPUB_POSITIONS_JSON, gson.toJson(map)).apply()
    }

    override fun getEpubSpread(itemId: String): Int = getEpubPositionsMap()[itemId] ?: 0

    override fun saveEpubTheme(theme: EpubTheme) {
        sharedPreferences.edit().putString(KEY_EPUB_THEME, theme.name).apply()
    }

    override fun getEpubTheme(): EpubTheme {
        val raw = sharedPreferences.getString(KEY_EPUB_THEME, null)
        return EpubTheme.entries.firstOrNull { it.name == raw } ?: EpubTheme.OLED_DARK
    }

    override fun saveEpubFontSizeSp(sizeSp: Int) {
        sharedPreferences.edit().putInt(KEY_EPUB_FONT_SIZE, sizeSp).apply()
    }

    override fun getEpubFontSizeSp(): Int =
        sharedPreferences.getInt(KEY_EPUB_FONT_SIZE, DEFAULT_EPUB_FONT_SIZE_SP)

    override fun saveCurrentLibraryId(libraryId: String?) {
        sharedPreferences.edit().apply {
            if (libraryId.isNullOrEmpty()) remove(KEY_CURRENT_LIBRARY_ID)
            else putString(KEY_CURRENT_LIBRARY_ID, libraryId)
        }.apply()
    }

    override fun getCurrentLibraryId(): String? = sharedPreferences.getString(KEY_CURRENT_LIBRARY_ID, null)

    override fun clear() {
        sharedPreferences.edit().clear().apply()
    }

    override fun isLoggedIn(): Boolean =
        getServers().isNotEmpty() || (!getHostUrl().isNullOrEmpty() && !getApiKey().isNullOrEmpty())

    companion object {
        private const val TAG = "SecurePreferences"
        private const val PREFS_FILENAME = "swiftshelf_secure_prefs"
        private const val KEY_SERVERS_JSON = "servers_json"
        private const val KEY_ACTIVE_SERVER_ID = "active_server_id"
        private const val KEY_HOST_URL = "host_url"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_USERNAME = "username"
        private const val KEY_SELECTED_LIBRARIES = "selected_libraries"
        private const val KEY_ITEM_LIMIT = "item_limit"
        private const val KEY_PROGRESS_COLOR = "progress_bar_color"
        private const val KEY_PLAYBACK_SPEED = "playback_speed"
        private const val KEY_OLED_BLACKOUT_MINUTES = "oled_blackout_minutes"
        private const val KEY_SKIP_BACKWARD_SECONDS = "skip_backward_seconds"
        private const val KEY_SKIP_FORWARD_SECONDS = "skip_forward_seconds"
        private const val KEY_AUDIO_OUTPUT_MODE = "audio_output_mode"
        private const val KEY_SKIP_SILENCE = "skip_silence"
        private const val KEY_SPEECH_BOOST_DB = "speech_boost_db"
        private const val KEY_AUTO_PLAY_NEXT_SERIES = "auto_play_next_series"
        private const val KEY_BOOK_SPEEDS_JSON = "book_speeds_json"
        private const val KEY_EPUB_POSITIONS_JSON = "epub_positions_json"
        private const val KEY_EPUB_THEME = "epub_theme"
        private const val KEY_EPUB_FONT_SIZE = "epub_font_size"
        private const val KEY_CURRENT_LIBRARY_ID = "current_library_id"

        const val DEFAULT_ITEM_LIMIT = 10
        const val DEFAULT_PROGRESS_COLOR = "Yellow"
        const val DEFAULT_PLAYBACK_SPEED = 1.0f
        const val DEFAULT_OLED_BLACKOUT_MINUTES = 5
        const val DEFAULT_SKIP_BACKWARD_SECONDS = 10
        const val DEFAULT_SKIP_FORWARD_SECONDS = 30
        const val DEFAULT_EPUB_FONT_SIZE_SP = 18
    }
}
