package com.mrsep.musicrecognizer.core.data.download

import android.content.Context
import com.mrsep.musicrecognizer.core.common.di.IoDispatcher
import com.mrsep.musicrecognizer.core.domain.download.AudioDownloadManager
import com.mrsep.musicrecognizer.core.domain.download.AudioDownloadProgress
import com.mrsep.musicrecognizer.core.domain.download.AudioDownloadProvider
import com.mrsep.musicrecognizer.core.domain.download.DownloadError
import com.mrsep.musicrecognizer.core.domain.download.DownloadProviderException
import com.mrsep.musicrecognizer.core.domain.download.DownloadRequest
import com.mrsep.musicrecognizer.core.domain.download.ResolvedAudioSource
import com.mrsep.musicrecognizer.core.network.DownloadHttpClient
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.client.HttpClient
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.contentLength
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

internal class AudioDownloadManagerImpl internal constructor(
    private val providers: Set<@JvmSuppressWildcards AudioDownloadProvider>,
    private val httpClient: HttpClient,
    private val storage: AudioDownloadStorage,
    private val playabilityChecker: AudioPlayabilityChecker,
    private val ioDispatcher: CoroutineDispatcher,
    private val tempDirProvider: () -> File,
) : AudioDownloadManager {

    @Inject
    constructor(
        providers: Set<@JvmSuppressWildcards AudioDownloadProvider>,
        @DownloadHttpClient httpClient: HttpClient,
        storage: AudioDownloadStorage,
        playabilityChecker: AudioPlayabilityChecker,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
        @ApplicationContext appContext: Context,
    ) : this(
        providers = providers,
        httpClient = httpClient,
        storage = storage,
        playabilityChecker = playabilityChecker,
        ioDispatcher = ioDispatcher,
        tempDirProvider = { File(appContext.cacheDir, "download_tmp") },
    )

    override fun download(request: DownloadRequest): Flow<AudioDownloadProgress> = flow {
        val provider = providers.firstOrNull { it.supports(request) }
        if (provider == null) {
            emit(
                AudioDownloadProgress.Failed(
                    DownloadError.ProviderUnsupported("No download provider available for this request")
                )
            )
            return@flow
        }

        val candidatesResult = provider.resolveCandidates(request)
        val candidate = candidatesResult.getOrElse { throwable ->
            val error = (throwable as? DownloadProviderException)?.error
                ?: DownloadError.InvalidUrl(throwable.message ?: "Invalid download request")
            emit(AudioDownloadProgress.Failed(error))
            return@flow
        }.firstOrNull()

        if (candidate == null) {
            emit(
                AudioDownloadProgress.Failed(
                    DownloadError.ProviderUnsupported("No downloadable audio sources were returned")
                )
            )
            return@flow
        }

        val httpSource = candidate.source as ResolvedAudioSource.DirectHttpUrl
        emit(AudioDownloadProgress.Connecting(httpSource.url))

        val tempDir = tempDirProvider().apply { mkdirs() }
        val tempFile = File(tempDir, "aid_dl_${UUID.randomUUID()}.part")

        try {
            var declaredContentType: String? = candidate.mimeType
            val urlExtension = DirectHttpsDownloadProvider.extractPathExtension(
                runCatching { java.net.URI(httpSource.url).path }.getOrNull()
            )

            httpClient.prepareGet(httpSource.url) {
                httpSource.headers.forEach { (key, value) -> header(key, value) }
            }.execute { response ->
                if (!response.status.isSuccess()) {
                    throw HttpStatusErrorException(
                        statusCode = response.status.value,
                        statusDescription = response.status.description,
                    )
                }
                val contentTypeHeader = response.contentType()?.toString()
                if (!AudioFileValidator.isAllowedContentType(contentTypeHeader)) {
                    throw ValidationErrorException(
                        DownloadError.InvalidFileType(contentTypeHeader)
                    )
                }
                declaredContentType = contentTypeHeader ?: declaredContentType

                val totalBytes = response.contentLength()?.takeIf { it > 0L }
                val channel = response.bodyAsChannel()
                val buffer = ByteArray(STREAM_BUFFER_BYTES)
                var bytesRead = 0L
                var lastEmittedBytes = -1L
                var lastEmitTimeMs = 0L

                emit(AudioDownloadProgress.Downloading(bytesRead = 0L, totalBytes = totalBytes))

                tempFile.outputStream().buffered().use { output ->
                    while (!channel.isClosedForRead) {
                        currentCoroutineContext().ensureActive()
                        val read = channel.readAvailable(buffer, 0, buffer.size)
                        if (read == -1) break
                        if (read > 0) {
                            output.write(buffer, 0, read)
                            bytesRead += read
                            val now = System.currentTimeMillis()
                            if (bytesRead - lastEmittedBytes >= PROGRESS_BYTE_THRESHOLD ||
                                now - lastEmitTimeMs >= PROGRESS_TIME_THRESHOLD_MS
                            ) {
                                emit(
                                    AudioDownloadProgress.Downloading(
                                        bytesRead = bytesRead,
                                        totalBytes = totalBytes,
                                    )
                                )
                                lastEmittedBytes = bytesRead
                                lastEmitTimeMs = now
                            }
                        }
                    }
                    output.flush()
                }
                emit(AudioDownloadProgress.Downloading(bytesRead = bytesRead, totalBytes = totalBytes))
            }

            currentCoroutineContext().ensureActive()
            emit(AudioDownloadProgress.Validating)

            val validated = AudioFileValidator.validateDownloadedFile(
                file = tempFile,
                declaredContentType = declaredContentType,
                urlExtension = urlExtension,
                playabilityChecker = playabilityChecker,
            ).getOrElse { throwable ->
                throw (throwable as? ValidationErrorException)
                    ?: ValidationErrorException(
                        DownloadError.EmptyOrCorruptAudio(throwable.message ?: "Invalid audio file")
                    )
            }

            currentCoroutineContext().ensureActive()
            emit(AudioDownloadProgress.Saving)

            val persisted = storage.save(
                tempFile = tempFile,
                request = request,
                mimeType = validated.mimeType,
                extension = validated.extension,
                durationMs = validated.durationMs,
            )
            emit(AudioDownloadProgress.Completed(persisted))
        } catch (ce: CancellationException) {
            throw ce
        } catch (httpErr: HttpStatusErrorException) {
            emit(
                AudioDownloadProgress.Failed(
                    DownloadError.HttpError(httpErr.statusCode, httpErr.statusDescription)
                )
            )
        } catch (validationErr: ValidationErrorException) {
            emit(AudioDownloadProgress.Failed(validationErr.error))
        } catch (_: HttpRequestTimeoutException) {
            emit(AudioDownloadProgress.Failed(DownloadError.NetworkTimeout))
        } catch (_: ConnectTimeoutException) {
            emit(AudioDownloadProgress.Failed(DownloadError.NetworkTimeout))
        } catch (_: SocketTimeoutException) {
            emit(AudioDownloadProgress.Failed(DownloadError.NetworkTimeout))
        } catch (io: IOException) {
            emit(AudioDownloadProgress.Failed(DownloadError.NetworkFailure(io.message)))
        } catch (t: Throwable) {
            emit(AudioDownloadProgress.Failed(DownloadError.StorageError(t.message ?: "Unexpected download error")))
        } finally {
            runCatching { if (tempFile.exists()) tempFile.delete() }
        }
    }.flowOn(ioDispatcher)

    private class HttpStatusErrorException(
        val statusCode: Int,
        val statusDescription: String,
    ) : Exception("HTTP $statusCode $statusDescription")

    companion object {
        private const val STREAM_BUFFER_BYTES = 8 * 1024
        private const val PROGRESS_BYTE_THRESHOLD = 32 * 1024L
        private const val PROGRESS_TIME_THRESHOLD_MS = 100L
    }
}
