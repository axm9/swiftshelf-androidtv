package com.swiftshelf.data.model

import java.net.URI
import java.util.UUID

data class ServerProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val hostUrl: String,
    /** Bearer token: an API key, a legacy login token, or (ABS 2.26+/3.x) the current access token. */
    val apiKey: String,
    /** ABS 2.26+/3.x refresh token for username/password sign-ins; null for API keys and legacy tokens. */
    val refreshToken: String? = null,
    val username: String? = null,
    val selectedLibraryIds: Set<String> = emptySet(),
    val currentLibraryId: String? = null
) {
    val displayName: String
        get() = name.trim().ifEmpty { extractHostLabel(hostUrl) }

    companion object {
        fun extractHostLabel(url: String): String {
            return try {
                val uri = URI(url)
                val host = uri.host
                if (!host.isNullOrBlank()) {
                    if (uri.port > 0) "$host:${uri.port}" else host
                } else {
                    url.removePrefix("https://").removePrefix("http://").substringBefore("/")
                }
            } catch (_: Exception) {
                url.removePrefix("https://").removePrefix("http://").substringBefore("/")
            }.ifBlank { "Server" }
        }
    }
}

enum class LibrarySortOption(
    val displayName: String,
    val apiSortField: String,
    val descending: Boolean
) {
    TITLE_ASC("Title A–Z", "media.metadata.title", false),
    AUTHOR_ASC("Author A–Z", "media.metadata.authorName", false),
    ADDED_DESC("Newest First", "addedAt", true)
}

enum class LibraryFilterOption(val displayName: String) {
    ALL("All"),
    UNFINISHED("Unfinished"),
    IN_PROGRESS("In Progress"),
    FINISHED("Finished")
}

/**
 * Soundbar / HDMI audio output control for NVIDIA Shield Pro.
 */
enum class AudioOutputMode(val displayName: String, val subtitle: String) {
    AUTO("Auto (PCM + DSP)", "Supports speed, silence skip & speech boost"),
    PASSTHROUGH("Passthrough / Direct", "Direct HDMI offload to soundbar (bypasses DSP)"),
    FORCE_PCM("Force PCM Stereo", "Always decode to PCM (avoids HDMI handshake pops)")
}

enum class EpubTheme(val displayName: String) {
    OLED_DARK("OLED Black"),
    SEPIA("Sepia"),
    LIGHT("Light")
}

data class AudioBookmark(
    val libraryItemId: String,
    val title: String,
    val time: Double,
    val createdAt: Long? = null
)

data class BookmarkCreateRequest(
    val time: Double,
    val title: String
)

data class CollectionItem(
    val id: String,
    val libraryId: String? = null,
    val name: String,
    val description: String? = null,
    val books: List<LibraryItem>? = null
)

data class CollectionsResponse(
    val results: List<CollectionItem> = emptyList(),
    val total: Int? = null,
    val limit: Int? = null,
    val page: Int? = null
)

data class LibraryAuthor(
    val id: String,
    val name: String,
    val description: String? = null,
    val imagePath: String? = null,
    val numBooks: Int? = null
)

data class AuthorsResponse(
    val authors: List<LibraryAuthor> = emptyList()
)

data class AuthorDetailsResponse(
    val id: String,
    val name: String,
    val description: String? = null,
    val imagePath: String? = null,
    val libraryItems: List<LibraryItem>? = null
)

data class LibraryPageResult(
    val items: List<LibraryItem>,
    val total: Int,
    val page: Int,
    val hasMore: Boolean
)

data class SeriesPageResult(
    val series: List<SeriesWithBooks>,
    val total: Int,
    val page: Int,
    val hasMore: Boolean
)
