package com.mrsep.musicrecognizer.core.domain.download

/**
 * Supported or planned download source types.
 */
enum class DownloadSourceKind {
    DIRECT_HTTPS,
    TELEGRAM,
    WEBSITE,
}

/**
 * Request to resolve and download authorized audio for a recognized track.
 */
data class DownloadRequest(
    val trackId: String,
    val trackTitle: String,
    val trackArtist: String,
    val album: String? = null,
    val sourceUrl: String,
    val preferredExtension: String? = null,
)

/**
 * Transport-level source resolved by an [AudioDownloadProvider].
 */
sealed interface ResolvedAudioSource {
    data class DirectHttpUrl(
        val url: String,
        val headers: Map<String, String> = emptyMap(),
    ) : ResolvedAudioSource
}

/**
 * Selectable audio download candidate produced by an [AudioDownloadProvider].
 */
data class DownloadCandidate(
    val id: String,
    val title: String,
    val sourceKind: DownloadSourceKind,
    val source: ResolvedAudioSource,
    val mimeType: String? = null,
    val qualityLabel: String? = null,
    val expectedSizeBytes: Long? = null,
)

/**
 * Metadata for a verified, persisted audio download.
 */
data class DownloadedAudioFile(
    val uriString: String,
    val displayName: String,
    val relativePath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long?,
)

/**
 * Typed failure reasons emitted during candidate resolution, streaming, validation, or saving.
 */
sealed interface DownloadError {
    data class InvalidUrl(val reason: String) : DownloadError
    data class UnsupportedScheme(val scheme: String) : DownloadError
    data object NetworkTimeout : DownloadError
    data class NetworkFailure(val message: String?) : DownloadError
    data class HttpError(val statusCode: Int, val statusMessage: String?) : DownloadError
    data class InvalidFileType(val detectedType: String?) : DownloadError
    data class EmptyOrCorruptAudio(val reason: String) : DownloadError
    data class StorageError(val reason: String) : DownloadError
    data class ProviderUnsupported(val reason: String) : DownloadError
}

/**
 * Real-time progress and terminal state for an active audio download.
 */
sealed interface AudioDownloadProgress {
    data object Idle : AudioDownloadProgress
    data class Connecting(val sourceUrl: String) : AudioDownloadProgress
    data class Downloading(val bytesRead: Long, val totalBytes: Long?) : AudioDownloadProgress
    data object Validating : AudioDownloadProgress
    data object Saving : AudioDownloadProgress
    data class Completed(val file: DownloadedAudioFile) : AudioDownloadProgress
    data object Cancelled : AudioDownloadProgress
    data class Failed(val error: DownloadError) : AudioDownloadProgress
}
