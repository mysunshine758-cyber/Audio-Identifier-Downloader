package com.mrsep.musicrecognizer.core.data.download

import com.mrsep.musicrecognizer.core.domain.download.DownloadError
import com.mrsep.musicrecognizer.core.domain.download.DownloadProviderException
import com.mrsep.musicrecognizer.core.domain.download.DownloadRequest
import com.mrsep.musicrecognizer.core.domain.download.DownloadSourceKind
import com.mrsep.musicrecognizer.core.domain.download.ResolvedAudioSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectHttpsDownloadProviderTest {

    private val provider = DirectHttpsDownloadProvider()

    @Test
    fun resolvesValidHttpsAudioUrl() = runTest {
        val request = sampleRequest("  https://commons.wikimedia.org/wiki/sample.ogg?download=1  ")
        val result = provider.resolveCandidates(request)
        assertTrue(result.isSuccess)
        val candidate = result.getOrThrow().single()
        assertEquals(DownloadSourceKind.DIRECT_HTTPS, candidate.sourceKind)
        assertEquals("audio/ogg", candidate.mimeType)
        val http = candidate.source as ResolvedAudioSource.DirectHttpUrl
        assertEquals("https://commons.wikimedia.org/wiki/sample.ogg?download=1", http.url)
    }

    @Test
    fun rejectsBlankUrl() = runTest {
        val result = provider.resolveCandidates(sampleRequest("   "))
        val error = (result.exceptionOrNull() as DownloadProviderException).error
        assertTrue(error is DownloadError.InvalidUrl)
    }

    @Test
    fun rejectsCleartextHttpScheme() = runTest {
        val result = provider.resolveCandidates(sampleRequest("http://example.com/audio.mp3"))
        val error = (result.exceptionOrNull() as DownloadProviderException).error
        assertEquals(DownloadError.UnsupportedScheme("http"), error)
    }

    @Test
    fun rejectsFileScheme() = runTest {
        val result = provider.resolveCandidates(sampleRequest("file:///sdcard/test.mp3"))
        val error = (result.exceptionOrNull() as DownloadProviderException).error
        assertEquals(DownloadError.UnsupportedScheme("file"), error)
    }

    @Test
    fun rejectsMalformedOrHostlessUrls() = runTest {
        val missingScheme = provider.resolveCandidates(sampleRequest("example.com/test.mp3"))
        assertTrue((missingScheme.exceptionOrNull() as DownloadProviderException).error is DownloadError.InvalidUrl)

        val hostless = provider.resolveCandidates(sampleRequest("https:///test.mp3"))
        assertTrue((hostless.exceptionOrNull() as DownloadProviderException).error is DownloadError.InvalidUrl)

        val withUserInfo = provider.resolveCandidates(sampleRequest("https://user:pass@example.com/test.mp3"))
        assertTrue((withUserInfo.exceptionOrNull() as DownloadProviderException).error is DownloadError.InvalidUrl)
    }

    private fun sampleRequest(url: String) = DownloadRequest(
        trackId = "t1",
        trackTitle = "Sample Track",
        trackArtist = "Sample Artist",
        sourceUrl = url,
    )
}
