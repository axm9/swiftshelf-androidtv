package com.swiftshelf.data.model

data class LibraryItemsResponse(
    val results: List<LibraryItem>,
    val total: Int?,
    val limit: Int?,
    val page: Int?
)

data class ItemsInProgressResponse(
    val libraryItems: List<LibraryItem> = emptyList()
)

data class UserMePayload(
    val id: String? = null,
    val username: String? = null,
    val mediaProgress: List<UserMediaProgress>? = null,
    val bookmarks: List<AudioBookmark>? = null
)

/**
 * Supports both top-level user JSON (`GET /api/me`) and `{ "user": ... }` wrappers.
 */
data class UserMeResponse(
    val id: String? = null,
    val username: String? = null,
    val mediaProgress: List<UserMediaProgress>? = null,
    val bookmarks: List<AudioBookmark>? = null,
    val user: UserMePayload? = null
) {
    val resolvedUsername: String?
        get() = username?.takeIf { it.isNotBlank() } ?: user?.username?.takeIf { it.isNotBlank() }

    val resolvedMediaProgress: List<UserMediaProgress>
        get() = mediaProgress ?: user?.mediaProgress ?: emptyList()

    val resolvedBookmarks: List<AudioBookmark>
        get() = bookmarks ?: user?.bookmarks ?: emptyList()
}

data class ProgressUpdateRequest(
    val duration: Double,
    val progress: Double,
    val currentTime: Double,
    val isFinished: Boolean
)

// Playback Session Models (Canonical ABS API)
data class PlaybackSessionResponse(
    val id: String,
    val libraryItemId: String? = null,
    val audioTracks: List<PlaybackTrack>? = null,
    val chapters: List<Chapter>? = null,
    val duration: Double? = null,
    val currentTime: Double? = null,
    val startTime: Double? = null
)

data class PlaybackTrack(
    val index: Int? = null,
    val startOffset: Double? = null,
    val duration: Double? = null,
    val title: String? = null,
    val contentUrl: String,
    val mimeType: String? = null
)

data class SessionStartRequest(
    val deviceInfo: DeviceInfo,
    val supportedMimeTypes: List<String>,
    val mediaPlayer: String = "ExoPlayer"
)

data class DeviceInfo(
    val deviceId: String,
    val clientName: String = "SwiftShelf",
    val clientVersion: String = "1.0.0",
    val platform: String = "Android TV",
    val model: String,
    val deviceName: String
)

data class SessionSyncRequest(
    val currentTime: Double,
    val timeListened: Double, // Delta since last sync
    val duration: Double
)

// Login Models
data class LoginRequest(
    val username: String,
    val password: String
)

data class LoginResponse(
    val user: LoginUser,
    val userDefaultLibraryId: String?
)

data class LoginUser(
    val id: String,
    val username: String,
    val token: String
)
