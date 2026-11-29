package com.mrsep.musicrecognizer.core.data.download

import com.mrsep.musicrecognizer.core.domain.download.AudioDownloadProgress
import com.mrsep.musicrecognizer.core.domain.download.DownloadError
import com.mrsep.musicrecognizer.core.domain.download.DownloadRequest
import com.mrsep.musicrecognizer.core.domain.download.DownloadedAudioFile
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class AudioDownloadManagerImplTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeAudioStorage : AudioDownloadStorage {
        private val existingNames = mutableSetOf<String>()
        var saveCallCount = 0

        override suspend fun save(
            tempFile: File,
            request: DownloadRequest,
            mimeType: String,
            extension: String,
            durationMs: Long?,
        ): DownloadedAudioFile {
            saveCallCount++
            val displayName = AudioFilenameResolver.resolveUniqueDisplayName(
                baseName = AudioFilenameResolver.buildBaseName(request),
                extension = extension,
                existingDisplayNames = existingNames,
            )
            existingNames.add(displayName)
            return DownloadedAudioFile(
                uriString = "content://media/external/audio/media/$saveCallCount",
                displayName = displayName,
                relativePath = "Music/AID",
                mimeType = mimeType,
                sizeBytes = tempFile.length(),
                durationMs = durationMs,
            )
        }
    }

    @Test
    fun downloadsValidAudioWithRealProgressAndDeduplicatesNames() = runTest {
        val payload = byteArrayOf(0x49, 0x44, 0x33, 0x04) + ByteArray(64 * 1024) { 0x11 }
        val storage = FakeAudioStorage()
        val manager = createManager(
            dispatcher = StandardTestDispatcher(testScheduler),
            storage = storage,
            playabilityChecker = { PlayabilityCheckResult(true, "audio/mpeg", 15_000L) },
        ) {
            respond(
                content = payload,
                status = HttpStatusCode.OK,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf("audio/mpeg"),
                    HttpHeaders.ContentLength to listOf(payload.size.toString()),
                ),
            )
        }

        val request = sampleRequest("https://cdn.example.org/sample.mp3")
        val events1 = manager.download(request).toList()

        assertTrue(events1.first() is AudioDownloadProgress.Connecting)
        val downloadingEvents = events1.filterIsInstance<AudioDownloadProgress.Downloading>()
        assertTrue(downloadingEvents.isNotEmpty())
        assertEquals(payload.size.toLong(), downloadingEvents.last().bytesRead)
        assertEquals(payload.size.toLong(), downloadingEvents.last().totalBytes)
        assertTrue(events1.contains(AudioDownloadProgress.Validating))
        assertTrue(events1.contains(AudioDownloadProgress.Saving))

        val completed1 = events1.last() as AudioDownloadProgress.Completed
        assertEquals("Artist - Song.mp3", completed1.file.displayName)
        assertEquals(payload.size.toLong(), completed1.file.sizeBytes)
        assertEquals(15_000L, completed1.file.durationMs)
        assertEquals(0, tempDir().listFiles()?.size ?: 0)

        val events2 = manager.download(request).toList()
        val completed2 = events2.last() as AudioDownloadProgress.Completed
        assertEquals("Artist - Song (1).mp3", completed2.file.displayName)
    }

    @Test
    fun emitsHttpErrorAndDoesNotPersistFile() = runTest {
        val storage = FakeAudioStorage()
        val manager = createManager(
            dispatcher = StandardTestDispatcher(testScheduler),
            storage = storage,
        ) {
            respond("Not found", HttpStatusCode.NotFound)
        }

        val events = manager.download(sampleRequest("https://cdn.example.org/missing.mp3")).toList()
        val failed = events.last() as AudioDownloadProgress.Failed
        assertTrue(failed.error is DownloadError.HttpError)
        assertEquals(404, (failed.error as DownloadError.HttpError).statusCode)
        assertEquals(0, storage.saveCallCount)
        assertEquals(0, tempDir().listFiles()?.size ?: 0)
    }

    @Test
    fun rejectsHtmlResponseAndTimeoutsAndNetworkFailures() = runTest {
        val storage = FakeAudioStorage()

        val htmlManager = createManager(StandardTestDispatcher(testScheduler), storage) {
            respond(
                content = "<html>error</html>",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "text/html"),
            )
        }
        val htmlErr = htmlManager.download(sampleRequest("https://cdn.example.org/page.mp3")).toList().last()
        assertTrue((htmlErr as AudioDownloadProgress.Failed).error is DownloadError.InvalidFileType)

        val timeoutManager = createManager(StandardTestDispatcher(testScheduler), storage) { request ->
            throw HttpRequestTimeoutException(request)
        }
        val timeoutErr = timeoutManager.download(sampleRequest("https://cdn.example.org/slow.mp3")).toList().last()
        assertEquals(DownloadError.NetworkTimeout, (timeoutErr as AudioDownloadProgress.Failed).error)

        val ioManager = createManager(StandardTestDispatcher(testScheduler), storage) {
            throw IOException("Connection reset")
        }
        val ioErr = ioManager.download(sampleRequest("https://cdn.example.org/io.mp3")).toList().last()
        assertTrue((ioErr as AudioDownloadProgress.Failed).error is DownloadError.NetworkFailure)
        assertEquals(0, storage.saveCallCount)
    }

    @Test
    fun cancellationStopsStreamingAndCleansUpTempFile() = runTest {
        val storage = FakeAudioStorage()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val manager = createManager(dispatcher, storage) {
            val channel = ByteChannel(autoFlush = true)
            launch(dispatcher) {
                channel.writeFully(byteArrayOf(0x49, 0x44, 0x33, 0x04) + ByteArray(1024))
                delay(5_000L)
                channel.close()
            }
            respond(
                content = channel,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "audio/mpeg"),
            )
        }

        val collected = mutableListOf<AudioDownloadProgress>()
        val job = launch(dispatcher) {
            manager.download(sampleRequest("https://cdn.example.org/stream.mp3")).collect {
                collected.add(it)
            }
        }
        advanceTimeBy(1_000L)
        job.cancel()
        job.join()

        assertEquals(0, storage.saveCallCount)
        assertEquals(0, tempDir().listFiles()?.size ?: 0)
    }

    private fun tempDir(): File = File(tempFolder.root, "download_tmp")

    private fun createManager(
        dispatcher: kotlinx.coroutines.CoroutineDispatcher,
        storage: AudioDownloadStorage,
        playabilityChecker: AudioPlayabilityChecker = AudioPlayabilityChecker {
            PlayabilityCheckResult(true, "audio/mpeg", 10_000L)
        },
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): AudioDownloadManagerImpl {
        val client = HttpClient(MockEngine) {
            engine { addHandler(handler) }
        }
        return AudioDownloadManagerImpl(
            providers = setOf(DirectHttpsDownloadProvider()),
            httpClient = client,
            storage = storage,
            playabilityChecker = playabilityChecker,
            ioDispatcher = dispatcher,
            tempDirProvider = { tempDir() },
        )
    }

    private fun sampleRequest(url: String) = DownloadRequest(
        trackId = "t1",
        trackTitle = "Song",
        trackArtist = "Artist",
        sourceUrl = url,
    )
}
