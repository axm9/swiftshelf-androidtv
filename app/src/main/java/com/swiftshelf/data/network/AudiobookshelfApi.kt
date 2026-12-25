package com.swiftshelf.data.network

import com.swiftshelf.data.model.*
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.*

interface AudiobookshelfApi {

    // Login (no auth required)
    // `x-return-tokens: true` asks Audiobookshelf 2.26+ to put the refresh token in the body
    // (instead of only a browser cookie). Older servers ignore the header.
    @Headers("x-return-tokens: true")
    @POST("login")
    suspend fun login(
        @Body request: LoginRequest
    ): Response<LoginResponse>

    @GET("api/me")
    suspend fun getMe(): Response<UserMeResponse>

    @GET("api/me/items-in-progress")
    suspend fun getItemsInProgress(
        @Query("limit") limit: Int = 50
    ): Response<ItemsInProgressResponse>

    @GET("api/libraries")
    suspend fun getLibraries(): Response<LibraryResponse>

    @GET("api/libraries/{id}/items")
    suspend fun getLibraryItems(
        @Path("id") libraryId: String,
        @Query("limit") limit: Int = 50,
        @Query("page") page: Int = 0,
        @Query("sort") sort: String = "addedAt",
        @Query("desc") descending: Int = 1,
        @Query("expanded") expanded: Int = 1
    ): Response<LibraryItemsResponse>

    @GET("api/libraries/{id}/search")
    suspend fun searchLibrary(
        @Path("id") libraryId: String,
        @Query("q") query: String,
        @Query("limit") limit: Int = 15
    ): Response<SearchResponse>

    @GET("api/items/{id}")
    suspend fun getItemDetails(
        @Path("id") itemId: String,
        @Query("include") include: String = "progress",
        @Query("expanded") expanded: Int = 1
    ): Response<LibraryItem>

    @GET("api/libraries/{libraryId}/series")
    suspend fun getLibrarySeries(
        @Path("libraryId") libraryId: String,
        @Query("filter") filter: String? = null,
        @Query("limit") limit: Int = 50,
        @Query("page") page: Int = 0,
        @Query("sort") sort: String = "name",
        @Query("desc") descending: Int = 0,
        @Query("include") include: String = "progress"
    ): Response<LibrarySeriesResponse>

    @GET("api/libraries/{libraryId}/collections")
    suspend fun getLibraryCollections(
        @Path("libraryId") libraryId: String,
        @Query("limit") limit: Int = 50,
        @Query("page") page: Int = 0,
        @Query("include") include: String = "progress"
    ): Response<CollectionsResponse>

    @GET("api/libraries/{libraryId}/authors")
    suspend fun getLibraryAuthors(
        @Path("libraryId") libraryId: String
    ): Response<AuthorsResponse>

    @GET("api/authors/{authorId}")
    suspend fun getAuthorDetails(
        @Path("authorId") authorId: String,
        @Query("include") include: String = "items"
    ): Response<AuthorDetailsResponse>

    @Streaming
    @GET("api/items/{id}/ebook/{ino}")
    suspend fun downloadEbook(
        @Path("id") itemId: String,
        @Path("ino") ebookIno: String
    ): Response<ResponseBody>

    // Progress (Books & Podcast Episodes)
    @PATCH("api/me/progress/{id}")
    suspend fun updateProgress(
        @Path("id") libraryItemId: String,
        @Body request: ProgressUpdateRequest
    ): Response<Unit>

    @PATCH("api/me/progress/{id}/{episodeId}")
    suspend fun updateEpisodeProgress(
        @Path("id") libraryItemId: String,
        @Path("episodeId") episodeId: String,
        @Body request: ProgressUpdateRequest
    ): Response<Unit>

    @GET("api/me/progress/{id}")
    suspend fun getProgress(
        @Path("id") itemId: String
    ): Response<UserMediaProgress>

    @GET("api/me/progress/{id}/{episodeId}")
    suspend fun getEpisodeProgress(
        @Path("id") itemId: String,
        @Path("episodeId") episodeId: String
    ): Response<UserMediaProgress>

    // Synced Bookmarks
    @POST("api/me/item/{id}/bookmark")
    suspend fun createBookmark(
        @Path("id") itemId: String,
        @Body request: BookmarkCreateRequest
    ): Response<AudioBookmark>

    @DELETE("api/me/item/{id}/bookmark/{time}")
    suspend fun deleteBookmark(
        @Path("id") itemId: String,
        @Path("time") timeSeconds: Long
    ): Response<Unit>

    // Playback Session Endpoints (Books & Podcast Episodes)
    @POST("api/items/{id}/play")
    suspend fun startPlaybackSession(
        @Path("id") itemId: String,
        @Body request: SessionStartRequest
    ): Response<PlaybackSessionResponse>

    @POST("api/items/{id}/play/{episodeId}")
    suspend fun startEpisodePlaybackSession(
        @Path("id") itemId: String,
        @Path("episodeId") episodeId: String,
        @Body request: SessionStartRequest
    ): Response<PlaybackSessionResponse>

    @POST("api/session/{sessionId}/sync")
    suspend fun syncSession(
        @Path("sessionId") sessionId: String,
        @Body request: SessionSyncRequest
    ): Response<Unit>

    @POST("api/session/{sessionId}/close")
    suspend fun closeSession(
        @Path("sessionId") sessionId: String,
        @Body request: SessionSyncRequest?
    ): Response<Unit>
}
