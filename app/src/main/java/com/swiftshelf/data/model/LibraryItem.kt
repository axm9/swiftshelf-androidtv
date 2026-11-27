package com.swiftshelf.data.model

import com.google.gson.annotations.SerializedName

data class LibraryItem(
    val id: String,
    val media: Media?,
    @SerializedName("userMediaProgress", alternate = ["mediaProgress"])
    val userMediaProgress: UserMediaProgress? = null,
    val libraryFiles: List<LibraryFile>? = null,
    val addedAt: Double? = null,
    val updatedAt: Double? = null,
    val libraryId: String? = null,
    val mediaType: String? = null,
    val progressLastUpdate: Long? = null
) {
    val ebookFile: LibraryFile?
        get() = libraryFiles?.firstOrNull { it.fileType == "ebook" }
            ?: media?.ebookFile?.let { ef ->
                LibraryFile(
                    ino = ef.ino,
                    fileType = "ebook",
                    metadata = ef.metadata,
                    addedAt = ef.addedAt,
                    updatedAt = ef.updatedAt
                )
            }

    val hasEbook: Boolean
        get() = ebookFile != null

    val isPodcast: Boolean
        get() = mediaType.equals("podcast", ignoreCase = true) ||
            !media?.episodes.isNullOrEmpty()

    val hasAudio: Boolean
        get() = (media?.duration ?: 0.0) > 0.0 ||
            !media?.audioFiles.isNullOrEmpty() ||
            !media?.tracks.isNullOrEmpty() ||
            !media?.episodes.isNullOrEmpty()

    val isEbookOnly: Boolean
        get() = hasEbook && !hasAudio

    val isFinished: Boolean
        get() = userMediaProgress?.isFinished == true ||
            (userMediaProgress?.progress ?: 0.0) >= 1.0
}

data class LibraryFile(
    val ino: String?,
    val fileType: String?,
    val metadata: LibraryFileMetadata?,
    val addedAt: Double?,
    val updatedAt: Double?
)

data class EbookFile(
    val ino: String?,
    val ebookFormat: String? = null,
    val metadata: LibraryFileMetadata? = null,
    val addedAt: Double? = null,
    val updatedAt: Double? = null
)

data class LibraryFileMetadata(
    val filename: String?,
    val ext: String?,
    val path: String?,
    val relPath: String?,
    val size: Long?
)

data class PodcastEpisode(
    val id: String,
    val title: String?,
    val subtitle: String? = null,
    val description: String? = null,
    val pubDate: String? = null,
    val publishedAt: Long? = null,
    val season: String? = null,
    val episode: String? = null,
    val duration: Double? = null,
    val audioFile: AudioFile? = null,
    val chapters: List<Chapter>? = null
) {
    val resolvedDuration: Double
        get() = duration?.takeIf { it > 0.0 } ?: audioFile?.duration ?: 0.0
}

data class Media(
    val duration: Double?,
    val coverPath: String?,
    val metadata: Metadata?,
    val audioFiles: List<AudioFile>?,
    val chapters: List<Chapter>?,
    val tracks: List<Track>?,
    val ebookFile: EbookFile? = null,
    val episodes: List<PodcastEpisode>? = null
)

data class Metadata(
    val title: String?,
    val subtitle: String?,
    val authors: List<Author>?,
    val authorName: String?,
    val author: String? = null, // Podcasts often use single "author" string
    val narrators: List<String>?,
    val series: List<SeriesInfo>?,
    val publishedYear: String?,
    val description: String?
) {
    fun getAuthorDisplayName(): String? {
        return authors?.firstOrNull()?.name?.takeIf { it.isNotBlank() }
            ?: authorName?.takeIf { it.isNotBlank() }
            ?: author?.takeIf { it.isNotBlank() }
    }
}

data class Author(
    val id: String?,
    val name: String?
)

data class SeriesInfo(
    val id: String?,
    val name: String?,
    val sequence: String?
)

data class AudioFile(
    val index: Int?,
    val ino: String?,
    @SerializedName("filename", alternate = ["name"])
    val fileName: String?,
    val duration: Double?,
    val metadata: AudioFileMetadata?
)

data class AudioFileMetadata(
    val filename: String?,
    val ext: String?,
    val path: String?,
    val relPath: String?,
    val size: Long?
)

data class Chapter(
    val id: Int?,
    val start: Double?,
    val end: Double?,
    val title: String?
)

data class Track(
    val index: Int?,
    val startOffset: Double?,
    val duration: Double?,
    val title: String?,
    val contentUrl: String?,
    val mimeType: String?
)

data class UserMediaProgress(
    val id: String?,
    val libraryItemId: String?,
    val episodeId: String? = null,
    val duration: Double?,
    val progress: Double?,
    val currentTime: Double?,
    val isFinished: Boolean?,
    val hideFromContinueListening: Boolean?,
    val lastUpdate: Long?,
    val startedAt: Long?,
    val finishedAt: Long?
)

fun UserMediaProgress.progressFraction(): Double {
    val stored = progress
    if (stored != null && stored > 0.0) {
        return stored.coerceIn(0.0, 1.0)
    }

    val current = currentTime
    val total = duration
    if (current != null && total != null && total > 0) {
        val computed = (current / total).coerceIn(0.0, 1.0)
        if (computed > 0.0) {
            return computed
        }
    }

    return if (isFinished == true) 1.0 else 0.0
}
