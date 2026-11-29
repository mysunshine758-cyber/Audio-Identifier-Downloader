package com.mrsep.musicrecognizer.feature.track.presentation.track

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mrsep.musicrecognizer.core.domain.download.AudioDownloadProgress
import com.mrsep.musicrecognizer.core.domain.download.DownloadError
import com.mrsep.musicrecognizer.core.domain.download.DownloadedAudioFile
import java.util.Locale
import com.mrsep.musicrecognizer.core.strings.R as StringsR
import com.mrsep.musicrecognizer.core.ui.R as UiR

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrackDownloadBottomSheet(
    track: TrackUi,
    downloadProgress: AudioDownloadProgress,
    sheetState: SheetState,
    onDismissRequest: () -> Unit,
    onStartDownload: (url: String) -> Unit,
    onCancelDownload: () -> Unit,
    onOpenFile: (DownloadedAudioFile) -> Unit,
    onShareFile: (DownloadedAudioFile) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var urlInput by rememberSaveable(track.id) { mutableStateOf("") }
    val isBusy = downloadProgress is AudioDownloadProgress.Connecting ||
        downloadProgress is AudioDownloadProgress.Downloading ||
        downloadProgress is AudioDownloadProgress.Validating ||
        downloadProgress is AudioDownloadProgress.Saving

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(StringsR.string.download_audio_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${track.title} — ${track.artist}",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(StringsR.string.download_destination_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                enabled = !isBusy,
                label = { Text(text = stringResource(StringsR.string.download_testing_section_label)) },
                placeholder = { Text(text = stringResource(StringsR.string.download_url_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (!isBusy && urlInput.isNotBlank()) {
                            onStartDownload(urlInput)
                        }
                    },
                ),
                trailingIcon = {
                    if (urlInput.isNotEmpty() && !isBusy) {
                        IconButton(onClick = { urlInput = "" }) {
                            Icon(
                                painter = painterResource(UiR.drawable.outline_close_24),
                                contentDescription = stringResource(StringsR.string.clear_text_field),
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            ) {
                if (isBusy) {
                    OutlinedButton(onClick = onCancelDownload) {
                        Text(text = stringResource(StringsR.string.cancel))
                    }
                } else {
                    Button(
                        onClick = { onStartDownload(urlInput) },
                        enabled = urlInput.isNotBlank(),
                    ) {
                        Icon(
                            painter = painterResource(UiR.drawable.outline_download_24),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(text = stringResource(StringsR.string.download))
                    }
                }
            }

            DownloadStatusCard(
                context = context,
                progress = downloadProgress,
                onOpenFile = onOpenFile,
                onShareFile = onShareFile,
            )
        }
    }
}

@Composable
private fun DownloadStatusCard(
    context: Context,
    progress: AudioDownloadProgress,
    onOpenFile: (DownloadedAudioFile) -> Unit,
    onShareFile: (DownloadedAudioFile) -> Unit,
) {
    when (progress) {
        AudioDownloadProgress.Idle -> Unit

        is AudioDownloadProgress.Connecting -> {
            StatusProgressCard(
                statusText = stringResource(StringsR.string.download_status_connecting),
                fraction = null,
            )
        }

        is AudioDownloadProgress.Downloading -> {
            val readFormatted = Formatter.formatShortFileSize(context, progress.bytesRead)
            val totalBytes = progress.totalBytes
            val (statusText, fraction) = if (totalBytes != null && totalBytes > 0L) {
                val totalFormatted = Formatter.formatShortFileSize(context, totalBytes)
                val pct = ((progress.bytesRead * 100L) / totalBytes).toInt().coerceIn(0, 100)
                val ratio = (progress.bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                "$readFormatted / $totalFormatted ($pct%)" to ratio
            } else {
                "$readFormatted downloaded" to null
            }
            StatusProgressCard(statusText = statusText, fraction = fraction)
        }

        AudioDownloadProgress.Validating -> {
            StatusProgressCard(
                statusText = stringResource(StringsR.string.download_status_validating),
                fraction = null,
            )
        }

        AudioDownloadProgress.Saving -> {
            StatusProgressCard(
                statusText = stringResource(StringsR.string.download_status_saving),
                fraction = null,
            )
        }

        AudioDownloadProgress.Cancelled -> {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(StringsR.string.download_status_cancelled),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        is AudioDownloadProgress.Failed -> {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        painter = painterResource(UiR.drawable.outline_error_24),
                        contentDescription = null,
                    )
                    Text(
                        text = formatDownloadError(progress.error),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        is AudioDownloadProgress.Completed -> {
            val file = progress.file
            val sizeText = Formatter.formatShortFileSize(context, file.sizeBytes)
            val durationText = file.durationMs?.let(::formatDurationMs)
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            painter = painterResource(UiR.drawable.outline_check_24),
                            contentDescription = null,
                        )
                        Text(
                            text = file.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val details = listOfNotNull(
                        "${file.relativePath}/${file.displayName}",
                        "$sizeText • ${file.mimeType}",
                        durationText?.let { "Duration: $it" },
                    ).joinToString("\n")
                    Text(
                        text = details,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    ) {
                        OutlinedButton(onClick = { onShareFile(file) }) {
                            Icon(
                                painter = painterResource(UiR.drawable.outline_share_24),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(text = stringResource(StringsR.string.share))
                        }
                        Button(onClick = { onOpenFile(file) }) {
                            Icon(
                                painter = painterResource(UiR.drawable.outline_play_arrow_24),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(text = stringResource(StringsR.string.download_action_open))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusProgressCard(
    statusText: String,
    fraction: Float?,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (fraction != null) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

private fun formatDownloadError(error: DownloadError): String = when (error) {
    is DownloadError.InvalidUrl -> "Invalid URL: ${error.reason}"
    is DownloadError.UnsupportedScheme ->
        "Only HTTPS audio URLs are supported (got '${error.scheme}')"
    DownloadError.NetworkTimeout -> "Network timeout while downloading audio"
    is DownloadError.NetworkFailure ->
        "Network failure: ${error.message ?: "check your connection"}"
    is DownloadError.HttpError ->
        "Server returned HTTP ${error.statusCode}${error.statusMessage?.let { " ($it)" }.orEmpty()}"
    is DownloadError.InvalidFileType ->
        "Unsupported or non-audio file type${error.detectedType?.let { " ($it)" }.orEmpty()}"
    is DownloadError.EmptyOrCorruptAudio ->
        "Invalid audio file: ${error.reason}"
    is DownloadError.StorageError ->
        "Storage error: ${error.reason}"
    is DownloadError.ProviderUnsupported ->
        error.reason
}

private fun formatDurationMs(durationMs: Long): String {
    val totalSeconds = durationMs / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
}
