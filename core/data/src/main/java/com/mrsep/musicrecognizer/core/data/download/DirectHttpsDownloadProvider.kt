package com.mrsep.musicrecognizer.core.data.download

import com.mrsep.musicrecognizer.core.domain.download.AudioDownloadProvider
import com.mrsep.musicrecognizer.core.domain.download.DownloadCandidate
import com.mrsep.musicrecognizer.core.domain.download.DownloadError
import com.mrsep.musicrecognizer.core.domain.download.DownloadProviderException
import com.mrsep.musicrecognizer.core.domain.download.DownloadRequest
import com.mrsep.musicrecognizer.core.domain.download.DownloadSourceKind
import com.mrsep.musicrecognizer.core.domain.download.ResolvedAudioSource
import java.net.URI
import javax.inject.Inject

internal class DirectHttpsDownloadProvider @Inject constructor() : AudioDownloadProvider {

    override val kind: DownloadSourceKind = DownloadSourceKind.DIRECT_HTTPS

    override fun supports(request: DownloadRequest): Boolean {
        return true
    }

    override suspend fun resolveCandidates(request: DownloadRequest): Result<List<DownloadCandidate>> {
        val trimmed = request.sourceUrl.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(
                DownloadProviderException(DownloadError.InvalidUrl("Enter an authorized HTTPS audio URL"))
            )
        }

        val parsed = runCatching { URI(trimmed) }.getOrElse { error ->
            return Result.failure(
                DownloadProviderException(
                    DownloadError.InvalidUrl(error.message ?: "Malformed URL"),
                    cause = error,
                )
            )
        }

        val scheme = parsed.scheme?.lowercase()
        if (scheme.isNullOrBlank()) {
            return Result.failure(
                DownloadProviderException(DownloadError.InvalidUrl("URL must start with https://"))
            )
        }
        if (scheme != "https") {
            return Result.failure(
                DownloadProviderException(DownloadError.UnsupportedScheme(scheme))
            )
        }
        if (parsed.host.isNullOrBlank()) {
            return Result.failure(
                DownloadProviderException(DownloadError.InvalidUrl("URL is missing a host name"))
            )
        }
        if (!parsed.userInfo.isNullOrEmpty()) {
            return Result.failure(
                DownloadProviderException(DownloadError.InvalidUrl("Embedded URL credentials are not supported"))
            )
        }

        val extension = extractPathExtension(parsed.path)
        val mimeHint = extension?.let { ext -> EXTENSION_TO_MIME[ext] }
        val normalizedUrl = parsed.toASCIIString()
        val displayTitle = listOf(request.trackArtist, request.trackTitle)
            .filter { it.isNotBlank() }
            .joinToString(" - ")
            .ifBlank { "Audio sample" }

        return Result.success(
            listOf(
                DownloadCandidate(
                    id = normalizedUrl,
                    title = displayTitle,
                    sourceKind = DownloadSourceKind.DIRECT_HTTPS,
                    source = ResolvedAudioSource.DirectHttpUrl(normalizedUrl),
                    mimeType = mimeHint,
                )
            )
        )
    }

    companion object {
        internal fun extractPathExtension(path: String?): String? {
            if (path.isNullOrBlank()) return null
            val lastSegment = path.substringAfterLast('/')
            val dotIndex = lastSegment.lastIndexOf('.')
            if (dotIndex <= 0 || dotIndex == lastSegment.lastIndex) return null
            val ext = lastSegment.substring(dotIndex + 1).lowercase()
            return ext.takeIf { it in EXTENSION_TO_MIME.keys }
        }

        internal val EXTENSION_TO_MIME = mapOf(
            "mp3" to "audio/mpeg",
            "m4a" to "audio/mp4",
            "aac" to "audio/aac",
            "ogg" to "audio/ogg",
            "opus" to "audio/ogg",
            "flac" to "audio/flac",
            "wav" to "audio/wav",
            "webm" to "audio/webm",
        )
    }
}
