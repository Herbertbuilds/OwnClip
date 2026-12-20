package dev.herbert.ownclip.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.herbert.ownclip.core.Formatters
import dev.herbert.ownclip.data.QualityOption

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkSheet(
    preview: PreviewState,
    updateState: EngineUpdateState,
    destinationLabel: String,
    onSelectQuality: (String) -> Unit,
    onRetry: () -> Unit,
    onUpdateEngine: () -> Unit,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.outline) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            when (val phase = preview.phase) {
                PreviewPhase.Fetching -> FetchingContent(platform = preview.platform)
                is PreviewPhase.Loaded -> LoadedContent(
                    preview = preview,
                    video = phase.video,
                    selected = phase.selected,
                    destinationLabel = destinationLabel,
                    updating = updateState is EngineUpdateState.Updating,
                    onSelectQuality = onSelectQuality,
                    onDownload = onDownload,
                )
                is PreviewPhase.Error -> ErrorContent(
                    error = phase.error,
                    canRetry = phase.canRetry,
                    updateState = updateState,
                    onRetry = onRetry,
                    onUpdateEngine = onUpdateEngine,
                    onDismiss = onDismiss,
                )
            }
        }
    }
}

@Composable
private fun FetchingContent(platform: dev.herbert.ownclip.data.Platform) {
    Text(
        text = "Save this video",
        style = MaterialTheme.typography.displayMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(16.dp))
    SourceTag(platform)
    Spacer(Modifier.height(18.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = "Fetching details…",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
    Spacer(Modifier.height(6.dp))
    Text(
        text = "Usually takes a few seconds.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LoadedContent(
    preview: PreviewState,
    video: dev.herbert.ownclip.data.FetchedVideo,
    selected: QualityOption,
    destinationLabel: String,
    updating: Boolean,
    onSelectQuality: (String) -> Unit,
    onDownload: () -> Unit,
) {
    Text(
        text = "Save this video",
        style = MaterialTheme.typography.displayMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(14.dp))
    SourceTag(preview.platform)
    Spacer(Modifier.height(10.dp))
    Text(
        text = video.title,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        video.uploader?.let { uploader ->
            Text(
                text = uploader,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Formatters.duration(video.durationSeconds)?.let { duration ->
            Text(
                text = duration,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Spacer(Modifier.height(20.dp))
    Text(
        text = "Quality",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(10.dp))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        video.plan.options.forEach { option ->
            QualityChip(
                label = option.label,
                selected = option.label == selected.label,
                onClick = { onSelectQuality(option.label) },
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    val helper = if (selected.capShortSide == null) {
        if (video.plan.sourceMaxShortSide > 0) {
            "Highest available, up to ${video.plan.sourceMaxShortSide}p."
        } else {
            "Highest available."
        }
    } else {
        "Keeps the frame's short side at ${selected.capShortSide}p or less."
    }
    Text(
        text = helper,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(20.dp))
    PrimaryLabelButton(
        text = "Download MP4",
        onClick = onDownload,
        enabled = !updating,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = "Saves to $destinationLabel.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ErrorContent(
    error: dev.herbert.ownclip.core.MappedError,
    canRetry: Boolean,
    updateState: EngineUpdateState,
    onRetry: () -> Unit,
    onUpdateEngine: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showDetails by remember(error.detail) { mutableStateOf(false) }
    val hasRawDetail = error.detail.isNotBlank() && error.detail != "No further details."
    val updating = updateState is EngineUpdateState.Updating

    Text(
        text = error.title,
        style = MaterialTheme.typography.displayMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(8.dp))
    if (hasRawDetail) {
        TextAction(
            text = if (showDetails) "Hide details" else "Details",
            onClick = { showDetails = !showDetails },
        )
        if (showDetails) {
            Spacer(Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = error.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(10.dp),
                )
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    if (canRetry) {
        PrimaryLabelButton(
            text = "Try again",
            onClick = onRetry,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
    }
    if (error.isExtractor) {
        if (canRetry) {
            SecondaryLabelButton(
                text = if (updating) "Updating engine…" else "Update engine",
                onClick = onUpdateEngine,
                enabled = !updating,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            PrimaryLabelButton(
                text = if (updating) "Updating engine…" else "Update engine",
                onClick = onUpdateEngine,
                enabled = !updating,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(8.dp))
    }
    when (updateState) {
        is EngineUpdateState.Updating -> Text(
            text = updateState.percent?.let { "Updating engine… $it%" } ?: "Updating engine…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        is EngineUpdateState.Result -> Text(
            text = updateState.message,
            style = MaterialTheme.typography.bodyMedium,
            color = if (updateState.isError) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.tertiary
            },
        )
        EngineUpdateState.Idle -> Unit
    }
    Spacer(Modifier.height(8.dp))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TextAction(text = "Close", onClick = onDismiss)
    }
}
