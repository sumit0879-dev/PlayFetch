package com.sumit.playfetch.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sumit.playfetch.domain.model.AudioContainer
import com.sumit.playfetch.domain.model.DownloadFormatConfig
import com.sumit.playfetch.domain.model.DownloadMode
import com.sumit.playfetch.domain.model.ResolutionOption
import com.sumit.playfetch.domain.model.VideoContainer
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FormatSelectionSheet(
    title: String,
    itemCount: Int,
    isPlaylist: Boolean,
    initialConfig: DownloadFormatConfig,
    availableHeights: List<Int> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (DownloadFormatConfig) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val effectiveInitial = remember {
        val maxAvailable = availableHeights.maxOrNull()
        val chosenRes = if (maxAvailable != null &&
            initialConfig.resolution.maxHeight != null &&
            initialConfig.resolution.maxHeight > maxAvailable
        ) {
            ResolutionOption.entries
                .filter { it.maxHeight != null && it.maxHeight <= maxAvailable }
                .maxByOrNull { it.maxHeight ?: 0 }
                ?: ResolutionOption.BEST
        } else {
            initialConfig.resolution
        }
        initialConfig.copy(resolution = chosenRes)
    }
    var config by remember { mutableStateOf(effectiveInitial) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Download Options",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "$title • $itemCount item${if (itemCount == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Download Mode",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                val modes = DownloadMode.entries
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = config.mode == mode,
                            onClick = {
                                val nextVideoContainer = if (mode == DownloadMode.VIDEO_ONLY &&
                                    !config.videoContainer.supportsVideoOnly
                                ) {
                                    VideoContainer.MP4
                                } else {
                                    config.videoContainer
                                }
                                config = config.copy(mode = mode, videoContainer = nextVideoContainer)
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size)
                        ) {
                            Text(
                                text = mode.displayName,
                                maxLines = 1,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }

            if (config.mode != DownloadMode.AUDIO_ONLY) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Max Resolution",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ResolutionOption.entries.forEach { option ->
                            val isAvailable = availableHeights.isEmpty() ||
                                option.maxHeight == null ||
                                availableHeights.any { it >= option.maxHeight } ||
                                option.maxHeight <= (availableHeights.maxOrNull() ?: Int.MAX_VALUE)

                            FilterChip(
                                selected = config.resolution == option,
                                onClick = { config = config.copy(resolution = option) },
                                enabled = isAvailable,
                                label = { Text(option.label) }
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (config.mode == DownloadMode.VIDEO_ONLY) {
                            "Video-Only Container (No Audio)"
                        } else {
                            "Output Container"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    val containers = VideoContainer.entries.filter {
                        config.mode != DownloadMode.VIDEO_ONLY || it.supportsVideoOnly
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        containers.forEach { container ->
                            FilterChip(
                                selected = config.videoContainer == container,
                                onClick = { config = config.copy(videoContainer = container) },
                                label = { Text(".${container.ext}") }
                            )
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Audio Format",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AudioContainer.entries.forEach { audio ->
                            FilterChip(
                                selected = config.audioContainer == audio,
                                onClick = { config = config.copy(audioContainer = audio) },
                                label = { Text(".${audio.ext}") }
                            )
                        }
                    }
                }
            }

            if (isPlaylist) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Save inside playlist folder",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Each video saves individually as soon as it finishes",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = config.saveInPlaylistSubfolder,
                        onCheckedChange = {
                            config = config.copy(saveInPlaylistSubfolder = it)
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = { onConfirm(config) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Start Download ($itemCount • ${config.summaryLabel()})",
                    maxLines = 1
                )
            }
        }
    }
}

fun formatDuration(seconds: Long): String {
    if (seconds <= 0L) return ""
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = seconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, secs)
    }
}
