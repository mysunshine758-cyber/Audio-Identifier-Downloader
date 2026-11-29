package com.mrsep.musicrecognizer.core.data.download

import com.mrsep.musicrecognizer.core.domain.download.DownloadError
import com.mrsep.musicrecognizer.core.domain.download.DownloadRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFileValidatorAndFilenameTest {

    @Test
    fun filenameResolverSanitizesAndDeduplicates() {
        val request = DownloadRequest(
            trackId = "1",
            trackTitle = "Track: <Live> / Test?",
            trackArtist = "Artist*Name|1",
            sourceUrl = "https://example.com/audio.mp3",
        )
        val base = AudioFilenameResolver.buildBaseName(request)
        assertEquals("Artist Name 1 - Track Live Test", base)

        val existing = setOf(
            "Artist Name 1 - Track Live Test.mp3",
            "artist name 1 - track live test (1).mp3",
        )
        val resolved = AudioFilenameResolver.resolveUniqueDisplayName(base, "mp3", existing)
        assertEquals("Artist Name 1 - Track Live Test (2).mp3", resolved)
    }

    @Test
    fun detectsKnownAudioMagicHeaders() {
        val playable = PlayabilityCheckResult(isPlayableAudio = true, trackMimeType = "audio/mpeg", durationMs = 12_000L)

        val mp3Result = AudioFileValidator.validateBytes(
            header = byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00),
            sizeBytes = 2048L,
            declaredContentType = "application/octet-stream",
            urlExtension = null,
            playability = playable,
        )
        assertTrue(mp3Result.isSuccess)
        assertEquals("audio/mpeg", mp3Result.getOrThrow().mimeType)
        assertEquals("mp3", mp3Result.getOrThrow().extension)

        val oggResult = AudioFileValidator.validateBytes(
            header = byteArrayOf(0x4F, 0x67, 0x67, 0x53, 0x00),
            sizeBytes = 4096L,
            declaredContentType = null,
            urlExtension = "ogg",
            playability = PlayabilityCheckResult(true, "audio/vorbis", 5000L),
        )
        assertTrue(oggResult.isSuccess)
        assertEquals("audio/ogg", oggResult.getOrThrow().mimeType)
        assertEquals("ogg", oggResult.getOrThrow().extension)
    }

    @Test
    fun rejectsHtmlJsonEmptyAndUnplayableFiles() {
        val playable = PlayabilityCheckResult(true, "audio/mpeg", 1000L)

        val htmlResult = AudioFileValidator.validateBytes(
            header = "<!DOCTYPE html><html>".toByteArray(),
            sizeBytes = 512L,
            declaredContentType = "audio/mpeg",
            urlExtension = "mp3",
            playability = playable,
        )
        assertTrue((htmlResult.exceptionOrNull() as ValidationErrorException).error is DownloadError.InvalidFileType)

        val emptyResult = AudioFileValidator.validateBytes(
            header = ByteArray(0),
            sizeBytes = 0L,
            declaredContentType = "audio/mpeg",
            urlExtension = "mp3",
            playability = playable,
        )
        assertTrue((emptyResult.exceptionOrNull() as ValidationErrorException).error is DownloadError.EmptyOrCorruptAudio)

        val corruptResult = AudioFileValidator.validateBytes(
            header = byteArrayOf(0x49, 0x44, 0x33, 0x03),
            sizeBytes = 100L,
            declaredContentType = "audio/mpeg",
            urlExtension = "mp3",
            playability = PlayabilityCheckResult(false, null, null),
        )
        assertTrue((corruptResult.exceptionOrNull() as ValidationErrorException).error is DownloadError.EmptyOrCorruptAudio)

        assertFalse(AudioFileValidator.isAllowedContentType("text/html; charset=utf-8"))
        assertFalse(AudioFileValidator.isAllowedContentType("application/json"))
        assertTrue(AudioFileValidator.isAllowedContentType("audio/mpeg"))
        assertTrue(AudioFileValidator.isAllowedContentType("application/octet-stream"))
    }
}
