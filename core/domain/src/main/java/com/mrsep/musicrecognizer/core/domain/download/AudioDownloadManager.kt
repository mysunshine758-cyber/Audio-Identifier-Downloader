package com.mrsep.musicrecognizer.core.domain.download

import kotlinx.coroutines.flow.Flow

/**
 * Coordinates provider resolution, streaming download, audio validation, and native storage.
 */
interface AudioDownloadManager {

    fun download(request: DownloadRequest): Flow<AudioDownloadProgress>
}
