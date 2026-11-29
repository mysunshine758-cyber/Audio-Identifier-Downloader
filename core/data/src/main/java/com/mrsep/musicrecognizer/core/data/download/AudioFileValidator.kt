package com.mrsep.musicrecognizer.core.data.download

import android.content.Context
import android.media.MediaFormat
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.inspector.MediaExtractorCompat
import com.mrsep.musicrecognizer.core.domain.download.DownloadError
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject

internal data class ValidatedAudioInfo(
    val mimeType: String,
    val extension: String,
    val durationMs: Long?,
)

internal data class PlayabilityCheckResult(
    val isPlayableAudio: Boolean,
    val trackMimeType: String?,
    val durationMs: Long?,
)

internal fun interface AudioPlayabilityChecker {
    fun inspect(file: File): PlayabilityCheckResult
}

internal class AndroidAudioPlayabilityChecker @Inject constructor(
    @ApplicationContext private val appContext: Context,
) : AudioPlayabilityChecker {

    @OptIn(UnstableApi::class)
    override fun inspect(file: File): PlayabilityCheckResult {
        val extractor = MediaExtractorCompat(appContext)
        return try {
            extractor.setDataSource(file.absolutePath)
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME)
                if (MimeTypes.isAudio(mime)) {
                    val durationMs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        format.getLong(MediaFormat.KEY_DURATION) / 1_000L
                    } else {
                        null
                    }
                    return PlayabilityCheckResult(
                        isPlayableAudio = true,
                        trackMimeType = mime,
                        durationMs = durationMs?.takeIf { it > 0L },
                    )
                }
            }
            PlayabilityCheckResult(isPlayableAudio = false, trackMimeType = null, durationMs = null)
        } catch (e: Exception) {
            Log.w("AudioPlayability", "Audio inspection failed for ${file.name}", e)
            PlayabilityCheckResult(isPlayableAudio = false, trackMimeType = null, durationMs = null)
        } finally {
            extractor.release()
        }
    }
}

internal object AudioFileValidator {

    private val GENERIC_BINARY_TYPES = setOf(
        "application/octet-stream",
        "binary/octet-stream",
        "application/x-download",
        "application/force-download",
    )

    private val ALLOWED_AUDIO_TYPES = setOf(
        "audio/mpeg",
        "audio/mp3",
        "audio/mp4",
        "audio/m4a",
        "audio/x-m4a",
        "audio/aac",
        "audio/aacp",
        "audio/ogg",
        "application/ogg",
        "audio/opus",
        "audio/vorbis",
        "audio/flac",
        "audio/x-flac",
        "audio/wav",
        "audio/x-wav",
        "audio/wave",
        "audio/vnd.wave",
        "audio/webm",
    )

    fun isAllowedContentType(rawContentType: String?): Boolean {
        val mediaType = rawContentType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotEmpty() }
            ?: return true
        return mediaType.startsWith("audio/") ||
            mediaType in ALLOWED_AUDIO_TYPES ||
            mediaType in GENERIC_BINARY_TYPES
    }

    fun validateDownloadedFile(
        file: File,
        declaredContentType: String?,
        urlExtension: String?,
        playabilityChecker: AudioPlayabilityChecker,
    ): Result<ValidatedAudioInfo> {
        val sizeBytes = file.length()
        if (sizeBytes <= 0L) {
            return Result.failure(
                ValidationErrorException(DownloadError.EmptyOrCorruptAudio("Downloaded file is empty")),
            )
        }
        val header = readHeaderBytes(file, 32)
        return validateBytes(
            header = header,
            sizeBytes = sizeBytes,
            declaredContentType = declaredContentType,
            urlExtension = urlExtension,
            playability = playabilityChecker.inspect(file),
        )
    }

    internal fun validateBytes(
        header: ByteArray,
        sizeBytes: Long,
        declaredContentType: String?,
        urlExtension: String?,
        playability: PlayabilityCheckResult,
    ): Result<ValidatedAudioInfo> {
        if (sizeBytes <= 0L) {
            return Result.failure(
                ValidationErrorException(DownloadError.EmptyOrCorruptAudio("Downloaded file is empty"))
            )
        }
        if (looksLikeTextOrMarkup(header)) {
            return Result.failure(
                ValidationErrorException(
                    DownloadError.InvalidFileType("Server returned text or HTML instead of audio")
                )
            )
        }
        if (!playability.isPlayableAudio) {
            return Result.failure(
                ValidationErrorException(
                    DownloadError.EmptyOrCorruptAudio("File has no playable audio track")
                )
            )
        }

        val magic = detectFormatByMagic(header, urlExtension)
        if (magic != null) {
            return Result.success(
                ValidatedAudioInfo(
                    mimeType = magic.first,
                    extension = magic.second,
                    durationMs = playability.durationMs,
                )
            )
        }

        val resolvedFromMetadata = resolveFormatFallback(
            declaredContentType = declaredContentType,
            trackMimeType = playability.trackMimeType,
            urlExtension = urlExtension,
        ) ?: return Result.failure(
            ValidationErrorException(
                DownloadError.InvalidFileType(declaredContentType ?: playability.trackMimeType)
            )
        )

        return Result.success(
            ValidatedAudioInfo(
                mimeType = resolvedFromMetadata.first,
                extension = resolvedFromMetadata.second,
                durationMs = playability.durationMs,
            )
        )
    }

    internal fun detectFormatByMagic(
        header: ByteArray,
        urlExtension: String?,
    ): Pair<String, String>? {
        if (header.size >= 3 &&
            header[0] == 0x49.toByte() &&
            header[1] == 0x44.toByte() &&
            header[2] == 0x33.toByte()
        ) {
            return "audio/mpeg" to "mp3"
        }
        if (header.size >= 4 &&
            header[0] == 0x4F.toByte() &&
            header[1] == 0x67.toByte() &&
            header[2] == 0x67.toByte() &&
            header[3] == 0x53.toByte()
        ) {
            val ext = if (urlExtension == "opus") "opus" else "ogg"
            return "audio/ogg" to ext
        }
        if (header.size >= 4 &&
            header[0] == 0x66.toByte() &&
            header[1] == 0x4C.toByte() &&
            header[2] == 0x61.toByte() &&
            header[3] == 0x43.toByte()
        ) {
            return "audio/flac" to "flac"
        }
        if (header.size >= 12 &&
            header[0] == 0x52.toByte() &&
            header[1] == 0x49.toByte() &&
            header[2] == 0x46.toByte() &&
            header[3] == 0x46.toByte() &&
            header[8] == 0x57.toByte() &&
            header[9] == 0x41.toByte() &&
            header[10] == 0x56.toByte() &&
            header[11] == 0x45.toByte()
        ) {
            return "audio/wav" to "wav"
        }
        if (header.size >= 8 &&
            header[4] == 0x66.toByte() &&
            header[5] == 0x74.toByte() &&
            header[6] == 0x79.toByte() &&
            header[7] == 0x70.toByte()
        ) {
            return "audio/mp4" to "m4a"
        }
        if (header.size >= 4 &&
            header[0] == 0x1A.toByte() &&
            header[1] == 0x45.toByte() &&
            header[2] == 0xDF.toByte() &&
            header[3] == 0xA3.toByte()
        ) {
            return "audio/webm" to "webm"
        }
        if (header.size >= 2 && (header[0].toInt() and 0xFF) == 0xFF) {
            val second = header[1].toInt() and 0xFF
            if (second == 0xF1 || second == 0xF9) {
                return "audio/aac" to "aac"
            }
            // MPEG audio frame sync: 11 sync bits + non-zero layer bits
            if ((second and 0xE0) == 0xE0 && (second and 0x06) != 0) {
                return "audio/mpeg" to "mp3"
            }
        }
        return null
    }

    internal fun looksLikeTextOrMarkup(header: ByteArray): Boolean {
        val text = header.toString(Charsets.UTF_8).trimStart().lowercase()
        return text.startsWith("<!doctype") ||
            text.startsWith("<html") ||
            text.startsWith("<head") ||
            text.startsWith("<body") ||
            text.startsWith("<?xml") ||
            text.startsWith("<script") ||
            text.startsWith("{") ||
            text.startsWith("[")
    }

    private fun resolveFormatFallback(
        declaredContentType: String?,
        trackMimeType: String?,
        urlExtension: String?,
    ): Pair<String, String>? {
        val normalizedDeclared = declaredContentType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
        when (normalizedDeclared) {
            "audio/mpeg", "audio/mp3" -> return "audio/mpeg" to "mp3"
            "audio/mp4", "audio/m4a", "audio/x-m4a" -> return "audio/mp4" to "m4a"
            "audio/aac", "audio/aacp" -> return "audio/aac" to "aac"
            "audio/ogg", "application/ogg", "audio/opus", "audio/vorbis" ->
                return "audio/ogg" to (if (urlExtension == "opus") "opus" else "ogg")
            "audio/flac", "audio/x-flac" -> return "audio/flac" to "flac"
            "audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave" -> return "audio/wav" to "wav"
            "audio/webm" -> return "audio/webm" to "webm"
        }
        if (!urlExtension.isNullOrBlank()) {
            val fromExt = DirectHttpsDownloadProvider.EXTENSION_TO_MIME[urlExtension]
            if (fromExt != null) return fromExt to urlExtension
        }
        return when (trackMimeType?.lowercase()) {
            "audio/mpeg" -> "audio/mpeg" to "mp3"
            "audio/mp4a-latm" -> "audio/mp4" to "m4a"
            "audio/flac" -> "audio/flac" to "flac"
            "audio/vorbis", "audio/opus" -> "audio/ogg" to "ogg"
            "audio/raw" -> "audio/wav" to "wav"
            else -> null
        }
    }

    private fun readHeaderBytes(file: File, maxBytes: Int): ByteArray {
        return file.inputStream().use { stream ->
            val buffer = ByteArray(maxBytes)
            val read = stream.read(buffer)
            if (read <= 0) ByteArray(0) else buffer.copyOf(read)
        }
    }
}

internal class ValidationErrorException(val error: DownloadError) : Exception()
