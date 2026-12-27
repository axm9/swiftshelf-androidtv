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
    val startTime: Double? = null,
    /** 0 = direct play, 1 = direct stream, 2 = transcode (HLS), 3 = local. */
    val playMethod: Int? = null,
    val mediaPlayer: String? = null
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

// Fields are nullable on purpose: Gson ignores Kotlin null-safety, and Audiobookshelf has changed
// this payload across versions (3.0 removed the legacy `token`). Missing fields must not crash.
data class LoginResponse(
    val user: LoginUser?,
    val userDefaultLibraryId: String?
)

data class LoginUser(
    val id: String?,
    val username: String?,
    /** Legacy non-expiring token. Returned by Audiobookshelf before 3.0, removed in 3.0. */
    val token: String? = null,
    /** Short-lived JWT (Audiobookshelf 2.26+). */
    val accessToken: String? = null,
    /** Long-lived refresh token, only returned when the request sends `x-return-tokens: true`. */
    val refreshToken: String? = null
) {
    /** The token to send as `Authorization: Bearer`, preferring the new access token. */
    val bearerToken: String?
        get() = accessToken?.takeIf { it.isNotBlank() } ?: token?.takeIf { it.isNotBlank() }
}
