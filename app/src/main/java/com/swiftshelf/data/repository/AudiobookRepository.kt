package com.swiftshelf.data.repository

import android.util.Base64
import com.swiftshelf.data.model.*
import com.swiftshelf.data.network.AudiobookshelfApi
import com.swiftshelf.data.network.RetrofitClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AudiobookRepository(
    private val api: AudiobookshelfApi = RetrofitClient.getApi()
) {

    suspend fun getCurrentUser(): Result<UserMeResponse> = withContext(Dispatchers.IO) {
        try {
            val response = api.getMe()
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(Exception("Failed to fetch user profile: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getUserProgressMap(): Map<String, UserMediaProgress> {
        val user = getCurrentUser().getOrNull() ?: return emptyMap()
        return user.resolvedMediaProgress
            .filter { it.episodeId.isNullOrEmpty() && !it.libraryItemId.isNullOrEmpty() }
            .associateBy { it.libraryItemId!! }
    }

    suspend fun getEpisodeProgressMap(itemId: String): Map<String, UserMediaProgress> {
        val user = getCurrentUser().getOrNull() ?: return emptyMap()
        return user.resolvedMediaProgress
            .filter { it.libraryItemId == itemId && !it.episodeId.isNullOrEmpty() }
            .associateBy { it.episodeId!! }
    }

    suspend fun getBookmarksForItem(itemId: String): Result<List<AudioBookmark>> = withContext(Dispatchers.IO) {
        getCurrentUser().map { user ->
            user.resolvedBookmarks
                .filter { it.libraryItemId == itemId }
                .sortedBy { it.time }
        }
    }

    suspend fun createBookmark(itemId: String, timeSeconds: Double, title: String): Result<AudioBookmark> =
        withContext(Dispatchers.IO) {
            try {
                val wholeSeconds = timeSeconds.toLong().coerceAtLeast(0L).toDouble()
                val response = api.createBookmark(itemId, BookmarkCreateRequest(time = wholeSeconds, title = title))
                if (response.isSuccessful && response.body() != null) {
                    Result.success(response.body()!!)
                } else if (response.isSuccessful) {
                    Result.success(AudioBookmark(itemId, title, wholeSeconds, System.currentTimeMillis()))
                } else {
                    Result.failure(Exception("Failed to save bookmark: ${response.code()}"))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun deleteBookmark(itemId: String, timeSeconds: Double): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val response = api.deleteBookmark(itemId, timeSeconds.toLong().coerceAtLeast(0L))
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(Exception("Failed to delete bookmark: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getLibraries(): Result<List<LibrarySummary>> = withContext(Dispatchers.IO) {
        try {
            val response = api.getLibraries()
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!.libraries)
            } else {
                Result.failure(Exception("Failed to fetch libraries: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getLibraryItems(
        libraryId: String,
        limit: Int = 50,
        sort: String = "addedAt",
        descending: Boolean = true,
        progressByItemId: Map<String, UserMediaProgress>? = null
    ): Result<List<LibraryItem>> = getLibraryItemsPage(
        libraryId = libraryId,
        page = 0,
        limit = limit,
        sort = sort,
        descending = descending,
        progressByItemId = progressByItemId
    ).map { it.items }

    suspend fun getLibraryItemsPage(
        libraryId: String,
        page: Int = 0,
        limit: Int = 50,
        sort: String = "media.metadata.title",
        descending: Boolean = false,
        progressByItemId: Map<String, UserMediaProgress>? = null
    ): Result<LibraryPageResult> = withContext(Dispatchers.IO) {
        try {
            val response = api.getLibraryItems(
                libraryId = libraryId,
                limit = limit,
                page = page,
                sort = sort,
                descending = if (descending) 1 else 0
            )
            if (response.isSuccessful && response.body() != null) {
                val body = response.body()!!
                val items = body.results
                val progressMap = progressByItemId ?: getUserProgressMap()
                val itemsWithProgress = items.map { item ->
                    val progress = item.userMediaProgress ?: progressMap[item.id]
                    if (progress != null) item.copy(userMediaProgress = progress) else item
                }
                val total = body.total ?: itemsWithProgress.size
                val loadedCount = (page * limit) + itemsWithProgress.size
                val hasMore = itemsWithProgress.isNotEmpty() && loadedCount < total
                Result.success(
                    LibraryPageResult(
                        items = itemsWithProgress,
                        total = total,
                        page = page,
                        hasMore = hasMore
                    )
                )
            } else {
                Result.failure(Exception("Failed to fetch library items: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getContinueListening(
        libraryId: String,
        limit: Int = 50,
        progressByItemId: Map<String, UserMediaProgress>? = null
    ): Result<List<LibraryItem>> = withContext(Dispatchers.IO) {
        try {
            val progressMap = progressByItemId ?: getUserProgressMap()
            val response = api.getItemsInProgress(limit = maxOf(limit, 50))
            if (response.isSuccessful && response.body() != null) {
                val items = response.body()!!.libraryItems
                    .filter { it.libraryId == null || it.libraryId == libraryId }
                    .map { item ->
                        val progress = item.userMediaProgress ?: progressMap[item.id]
                        if (progress != null) item.copy(userMediaProgress = progress) else item
                    }
                    .filter { item ->
                        val p = item.userMediaProgress
                        val isFinished = p?.isFinished == true
                        val isHidden = p?.hideFromContinueListening == true
                        !isFinished && !isHidden
                    }
                    .sortedByDescending { item ->
                        item.progressLastUpdate
                            ?: item.userMediaProgress?.lastUpdate
                            ?: item.updatedAt?.toLong()
                            ?: 0L
                    }
                    .take(limit)
                return@withContext Result.success(items)
            }

            val fallback = getLibraryItems(
                libraryId = libraryId,
                limit = maxOf(limit, 50),
                sort = "updatedAt",
                descending = true,
                progressByItemId = progressMap
            )
            fallback.map { items ->
                items.filter { item ->
                    val p = item.userMediaProgress ?: return@filter false
                    p.isFinished != true &&
                        p.hideFromContinueListening != true &&
                        p.progressFraction() > 0.0
                }
                    .sortedByDescending { it.userMediaProgress?.lastUpdate ?: it.updatedAt?.toLong() ?: 0L }
                    .take(limit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun searchLibrary(
        libraryId: String,
        query: String,
        limit: Int = 15
    ): Result<SearchResponse> = withContext(Dispatchers.IO) {
        try {
            val response = api.searchLibrary(libraryId, query, limit)
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(Exception("Failed to search: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getItemDetails(itemId: String): Result<LibraryItem> = withContext(Dispatchers.IO) {
        try {
            val response = api.getItemDetails(itemId)
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(Exception("Failed to fetch item details: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getLibrarySeriesPage(
        libraryId: String,
        page: Int = 0,
        limit: Int = 50
    ): Result<SeriesPageResult> = withContext(Dispatchers.IO) {
        try {
            val response = api.getLibrarySeries(
                libraryId = libraryId,
                filter = null,
                limit = limit,
                page = page,
                sort = "name",
                descending = 0
            )
            if (response.isSuccessful && response.body() != null) {
                val body = response.body()!!
                val seriesList = body.results
                val total = body.total ?: seriesList.size
                val loaded = (page * limit) + seriesList.size
                Result.success(
                    SeriesPageResult(
                        series = seriesList,
                        total = total,
                        page = page,
                        hasMore = seriesList.isNotEmpty() && loaded < total
                    )
                )
            } else {
                Result.failure(Exception("Failed to fetch series list: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getSeriesWithBooks(
        libraryId: String,
        seriesId: String
    ): Result<SeriesWithBooks> = withContext(Dispatchers.IO) {
        try {
            val filterValue = "id.$seriesId"
            val filter = Base64.encodeToString(
                filterValue.toByteArray(Charsets.UTF_8),
                Base64.NO_WRAP
            )
            val response = api.getLibrarySeries(libraryId, filter)
            if (response.isSuccessful && response.body() != null) {
                val series = response.body()!!.results.firstOrNull()
                if (series != null) {
                    Result.success(series)
                } else {
                    Result.failure(Exception("Series not found"))
                }
            } else {
                Result.failure(Exception("Failed to fetch series: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getLibraryCollections(libraryId: String): Result<List<CollectionItem>> = withContext(Dispatchers.IO) {
        try {
            val response = api.getLibraryCollections(libraryId, limit = 0)
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!.results)
            } else {
                Result.failure(Exception("Failed to fetch collections: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getLibraryAuthors(libraryId: String): Result<List<LibraryAuthor>> = withContext(Dispatchers.IO) {
        try {
            val response = api.getLibraryAuthors(libraryId)
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!.authors.sortedBy { it.name.lowercase() })
            } else {
                Result.failure(Exception("Failed to fetch authors: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getAuthorDetails(authorId: String): Result<AuthorDetailsResponse> = withContext(Dispatchers.IO) {
        try {
            val response = api.getAuthorDetails(authorId)
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(Exception("Failed to fetch author details: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadEbook(itemId: String, ebookIno: String): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            try {
                val response = api.downloadEbook(itemId, ebookIno)
                if (response.isSuccessful) {
                    val bytes = response.body()?.use { it.bytes() }
                    if (bytes != null && bytes.isNotEmpty()) {
                        Result.success(bytes)
                    } else {
                        Result.failure(Exception("Empty ebook response"))
                    }
                } else {
                    Result.failure(Exception("Failed to download ebook: HTTP ${response.code()}"))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun updateProgress(
        libraryItemId: String,
        duration: Double,
        currentTime: Double,
        isFinished: Boolean = false,
        episodeId: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val progress = when {
                isFinished -> 1.0
                duration > 0.0 -> (currentTime / duration).coerceIn(0.0, 1.0)
                else -> 0.0
            }
            val request = ProgressUpdateRequest(
                duration = duration,
                progress = progress,
                currentTime = currentTime.coerceAtLeast(0.0),
                isFinished = isFinished
            )
            val response = if (episodeId != null) {
                api.updateEpisodeProgress(libraryItemId, episodeId, request)
            } else {
                api.updateProgress(libraryItemId, request)
            }
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(Exception("Failed to update progress: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getProgress(itemId: String, episodeId: String? = null): Result<UserMediaProgress> =
        withContext(Dispatchers.IO) {
            try {
                val response = if (episodeId != null) {
                    api.getEpisodeProgress(itemId, episodeId)
                } else {
                    api.getProgress(itemId)
                }
                if (response.isSuccessful && response.body() != null) {
                    Result.success(response.body()!!)
                } else {
                    Result.failure(Exception("Failed to fetch progress: ${response.code()}"))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    // Playback Session Methods (Books & Podcast Episodes)
    suspend fun startPlaybackSession(
        itemId: String,
        deviceId: String,
        model: String,
        deviceName: String,
        episodeId: String? = null
    ): Result<PlaybackSessionResponse> = withContext(Dispatchers.IO) {
        try {
            val request = SessionStartRequest(
                deviceInfo = DeviceInfo(
                    deviceId = deviceId,
                    model = model,
                    deviceName = deviceName
                ),
                supportedMimeTypes = listOf(
                    "audio/mpeg",
                    "audio/mp4",
                    "audio/flac",
                    "audio/x-m4a",
                    "audio/aac",
                    "audio/ogg",
                    "audio/opus",
                    "audio/webm",
                    "audio/ac3",
                    "audio/eac3"
                )
            )
            val response = if (episodeId != null) {
                api.startEpisodePlaybackSession(itemId, episodeId, request)
            } else {
                api.startPlaybackSession(itemId, request)
            }
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(Exception("Failed to start session: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun syncSession(
        sessionId: String,
        currentTime: Double,
        timeListened: Double,
        duration: Double
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val request = SessionSyncRequest(
                currentTime = currentTime.coerceAtLeast(0.0),
                timeListened = timeListened.coerceAtLeast(0.0),
                duration = duration.coerceAtLeast(0.0)
            )
            val response = api.syncSession(sessionId, request)
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(Exception("Failed to sync session: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun closeSession(
        sessionId: String,
        currentTime: Double? = null,
        timeListened: Double? = null,
        duration: Double? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val request = if (currentTime != null && duration != null && duration > 0.0) {
                SessionSyncRequest(
                    currentTime = currentTime.coerceAtLeast(0.0),
                    timeListened = (timeListened ?: 0.0).coerceAtLeast(0.0),
                    duration = duration
                )
            } else {
                null
            }

            val response = api.closeSession(sessionId, request)
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(Exception("Failed to close session: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
