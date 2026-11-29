package com.mrsep.musicrecognizer.core.domain.download

/**
 * Reusable provider contract for resolving authorized audio sources
 * (direct HTTPS URLs, future Telegram adapters, or future website adapters).
 */
interface AudioDownloadProvider {

    val kind: DownloadSourceKind

    fun supports(request: DownloadRequest): Boolean

    suspend fun resolveCandidates(request: DownloadRequest): Result<List<DownloadCandidate>>
}

/**
 * Exception carrying a typed [DownloadError] from an [AudioDownloadProvider].
 */
class DownloadProviderException(
    val error: DownloadError,
    message: String? = null,
    cause: Throwable? = null,
) : Exception(message, cause)
