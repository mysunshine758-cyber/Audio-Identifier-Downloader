package com.mrsep.musicrecognizer.core.data.download

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import com.mrsep.musicrecognizer.core.domain.download.DownloadRequest
import com.mrsep.musicrecognizer.core.domain.download.DownloadedAudioFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject

internal interface AudioDownloadStorage {
    suspend fun save(
        tempFile: File,
        request: DownloadRequest,
        mimeType: String,
        extension: String,
        durationMs: Long?,
    ): DownloadedAudioFile
}

internal class AndroidAudioDownloadStorage @Inject constructor(
    @ApplicationContext private val appContext: Context,
) : AudioDownloadStorage {

    override suspend fun save(
        tempFile: File,
        request: DownloadRequest,
        mimeType: String,
        extension: String,
        durationMs: Long?,
    ): DownloadedAudioFile {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveViaMediaStore(tempFile, request, mimeType, extension, durationMs)
        } else {
            saveViaAppFilesFallback(tempFile, request, mimeType, extension, durationMs)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveViaMediaStore(
        tempFile: File,
        request: DownloadRequest,
        mimeType: String,
        extension: String,
        durationMs: Long?,
    ): DownloadedAudioFile {
        val resolver = appContext.contentResolver
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val baseName = AudioFilenameResolver.buildBaseName(request)
        val existingNames = queryExistingMediaStoreNames(collection)
        val displayName = AudioFilenameResolver.resolveUniqueDisplayName(
            baseName = baseName,
            extension = extension,
            existingDisplayNames = existingNames,
        )

        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
            put(MediaStore.Audio.Media.RELATIVE_PATH, AID_MUSIC_RELATIVE_PATH)
            put(MediaStore.Audio.Media.TITLE, request.trackTitle.ifBlank { baseName })
            if (request.trackArtist.isNotBlank()) {
                put(MediaStore.Audio.Media.ARTIST, request.trackArtist)
            }
            if (!request.album.isNullOrBlank()) {
                put(MediaStore.Audio.Media.ALBUM, request.album)
            }
            if (durationMs != null && durationMs > 0L) {
                put(MediaStore.Audio.Media.DURATION, durationMs)
            }
            put(MediaStore.Audio.Media.IS_MUSIC, 1)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }

        val itemUri = resolver.insert(collection, values)
            ?: throw IOException("Failed to create MediaStore entry for $displayName")

        var finalized = false
        try {
            val out = resolver.openOutputStream(itemUri)
                ?: throw IOException("Failed to open output stream for $itemUri")
            out.use { outputStream ->
                tempFile.inputStream().use { inputStream ->
                    inputStream.copyTo(outputStream)
                }
                outputStream.flush()
            }

            val publishValues = ContentValues().apply {
                put(MediaStore.Audio.Media.IS_PENDING, 0)
            }
            resolver.update(itemUri, publishValues, null, null)
            finalized = true

            val resolvedName = queryDisplayName(itemUri) ?: displayName
            return DownloadedAudioFile(
                uriString = itemUri.toString(),
                displayName = resolvedName,
                relativePath = AID_MUSIC_RELATIVE_PATH,
                mimeType = mimeType,
                sizeBytes = tempFile.length(),
                durationMs = durationMs,
            )
        } finally {
            if (!finalized) {
                runCatching { resolver.delete(itemUri, null, null) }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun queryExistingMediaStoreNames(collection: Uri): Set<String> {
        val names = HashSet<String>()
        val projection = arrayOf(MediaStore.Audio.Media.DISPLAY_NAME)
        val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf("$AID_MUSIC_RELATIVE_PATH%")
        runCatching {
            appContext.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                null,
            )?.use { cursor ->
                val nameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                if (nameCol >= 0) {
                    while (cursor.moveToNext()) {
                        cursor.getString(nameCol)?.let(names::add)
                    }
                }
            }
        }
        return names
    }

    private fun queryDisplayName(uri: Uri): String? {
        val projection = arrayOf(MediaStore.Audio.Media.DISPLAY_NAME)
        return runCatching {
            appContext.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull()
    }

    private fun saveViaAppFilesFallback(
        tempFile: File,
        request: DownloadRequest,
        mimeType: String,
        extension: String,
        durationMs: Long?,
    ): DownloadedAudioFile {
        val musicRoot = appContext.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
            ?: appContext.filesDir
        val aidDir = File(musicRoot, "AID").apply { mkdirs() }
        val existingNames = aidDir.list()?.toSet().orEmpty()
        val displayName = AudioFilenameResolver.resolveUniqueDisplayName(
            baseName = AudioFilenameResolver.buildBaseName(request),
            extension = extension,
            existingDisplayNames = existingNames,
        )
        val targetFile = File(aidDir, displayName)
        tempFile.inputStream().use { input ->
            targetFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        val contentUri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            targetFile,
        )
        return DownloadedAudioFile(
            uriString = contentUri.toString(),
            displayName = displayName,
            relativePath = AID_MUSIC_RELATIVE_PATH,
            mimeType = mimeType,
            sizeBytes = targetFile.length(),
            durationMs = durationMs,
        )
    }

    companion object {
        val AID_MUSIC_RELATIVE_PATH: String = "${Environment.DIRECTORY_MUSIC}/AID"
    }
}
