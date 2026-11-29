package com.mrsep.musicrecognizer.core.data.download

import com.mrsep.musicrecognizer.core.domain.download.DownloadRequest
import java.net.URI

internal object AudioFilenameResolver {

    private val ILLEGAL_CHARS_REGEX = Regex("""[\\/:*?"<>|\u0000-\u001F]""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    fun buildBaseName(request: DownloadRequest): String {
        val artist = sanitizePart(request.trackArtist)
        val title = sanitizePart(request.trackTitle)
        val combined = when {
            artist.isNotEmpty() && title.isNotEmpty() -> "$artist - $title"
            title.isNotEmpty() -> title
            artist.isNotEmpty() -> artist
            else -> extractUrlStem(request.sourceUrl) ?: "AID_Audio"
        }
        return combined.take(120).trimEnd('.', ' ')
            .ifEmpty { "AID_Audio" }
    }

    fun resolveUniqueDisplayName(
        baseName: String,
        extension: String,
        existingDisplayNames: Set<String>,
    ): String {
        val cleanExt = extension.trimStart('.').lowercase().ifEmpty { "audio" }
        val normalizedExisting = existingDisplayNames.mapTo(HashSet()) { it.lowercase() }
        val primary = "$baseName.$cleanExt"
        if (primary.lowercase() !in normalizedExisting) {
            return primary
        }
        var index = 1
        while (true) {
            val candidate = "$baseName ($index).$cleanExt"
            if (candidate.lowercase() !in normalizedExisting) {
                return candidate
            }
            index++
        }
    }

    private fun sanitizePart(raw: String): String {
        return raw
            .replace(ILLEGAL_CHARS_REGEX, " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }

    private fun extractUrlStem(url: String): String? {
        val path = runCatching { URI(url).path }.getOrNull() ?: return null
        val fileName = path.substringAfterLast('/').substringBeforeLast('.')
        return sanitizePart(fileName).takeIf { it.isNotEmpty() }
    }
}
