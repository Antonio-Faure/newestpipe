/*
 * SPDX-FileCopyrightText: 2026 NewestPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.screen.offline

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.newpipe.app.composable.TopAppBar
import net.newpipe.app.navigation.LocalNavigator
import net.newpipe.app.navigation.Navigator
import net.newpipe.app.platform.OfflineActionResult
import net.newpipe.app.platform.OfflineFormatKeys
import net.newpipe.app.platform.OfflineLibraryActions
import net.newpipe.app.platform.OfflineLibrarySnapshot
import net.newpipe.app.platform.OfflineMediaItemUi
import net.newpipe.app.platform.PendingDownloadUi
import net.newpipe.app.platform.PendingStatus
import net.newpipe.app.preview.ThemePreviewProvider
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.ic_add
import newpipe.shared.generated.resources.ic_close
import newpipe.shared.generated.resources.ic_delete
import newpipe.shared.generated.resources.ic_file_download
import newpipe.shared.generated.resources.ic_movie
import newpipe.shared.generated.resources.ic_music_note
import newpipe.shared.generated.resources.ic_play_arrow
import newpipe.shared.generated.resources.ic_refresh
import newpipe.shared.generated.resources.ic_search
import newpipe.shared.generated.resources.ic_settings
import newpipe.shared.generated.resources.offline_action_cancel
import newpipe.shared.generated.resources.offline_action_delete
import newpipe.shared.generated.resources.offline_action_dismiss
import newpipe.shared.generated.resources.offline_action_failed
import newpipe.shared.generated.resources.offline_action_play
import newpipe.shared.generated.resources.offline_action_retry
import newpipe.shared.generated.resources.offline_add_url
import newpipe.shared.generated.resources.offline_add_url_confirm
import newpipe.shared.generated.resources.offline_add_url_hint
import newpipe.shared.generated.resources.offline_add_url_invalid
import newpipe.shared.generated.resources.offline_add_url_queued
import newpipe.shared.generated.resources.offline_attempts
import newpipe.shared.generated.resources.offline_badge_audio
import newpipe.shared.generated.resources.offline_badge_video
import newpipe.shared.generated.resources.offline_delete_confirm
import newpipe.shared.generated.resources.offline_delete_message
import newpipe.shared.generated.resources.offline_delete_title
import newpipe.shared.generated.resources.offline_empty_hint
import newpipe.shared.generated.resources.offline_empty_search_hint
import newpipe.shared.generated.resources.offline_empty_search_title
import newpipe.shared.generated.resources.offline_empty_title
import newpipe.shared.generated.resources.offline_filter_all
import newpipe.shared.generated.resources.offline_filter_audio
import newpipe.shared.generated.resources.offline_filter_video
import newpipe.shared.generated.resources.offline_folder_path
import newpipe.shared.generated.resources.offline_format_audio_best
import newpipe.shared.generated.resources.offline_format_video_480
import newpipe.shared.generated.resources.offline_format_video_720
import newpipe.shared.generated.resources.offline_format_video_best
import newpipe.shared.generated.resources.offline_library_title
import newpipe.shared.generated.resources.offline_library_unavailable
import newpipe.shared.generated.resources.offline_media_count
import newpipe.shared.generated.resources.offline_queue_title
import newpipe.shared.generated.resources.offline_queue_unknown_title
import newpipe.shared.generated.resources.offline_retry_in_hours
import newpipe.shared.generated.resources.offline_retry_in_minutes
import newpipe.shared.generated.resources.offline_retry_in_seconds
import newpipe.shared.generated.resources.offline_retry_now
import newpipe.shared.generated.resources.offline_search_hint
import newpipe.shared.generated.resources.offline_status_downloading
import newpipe.shared.generated.resources.offline_status_failed
import newpipe.shared.generated.resources.offline_status_queued
import newpipe.shared.generated.resources.offline_status_resolving
import newpipe.shared.generated.resources.offline_status_waiting_retry
import newpipe.shared.generated.resources.offline_storage_used
import newpipe.shared.generated.resources.offline_update_done
import newpipe.shared.generated.resources.offline_update_ytdlp
import newpipe.shared.generated.resources.offline_ytdlp_settings
import newpipe.shared.generated.resources.offline_ytdlp_version
import newpipe.shared.generated.resources.offline_ytdlp_version_bundled
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

private const val SNAPSHOT_POLL_INTERVAL_MS = 1_000L
private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3_600L
private val FILTERS = listOf(
    OfflineFilterChip.ALL,
    OfflineFilterChip.VIDEO,
    OfflineFilterChip.AUDIO,
)

private enum class OfflineFilterChip { ALL, VIDEO, AUDIO }

@Composable
fun OfflineLibraryScreen(
    navigator: Navigator = LocalNavigator.current,
    actions: OfflineLibraryActions = koinInject(),
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf(OfflineLibrarySnapshot()) }
    var loading by remember { mutableStateOf(true) }
    var showAddDialog by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var updatingYtDlp by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<OfflineMediaItemUi?>(null) }

    val actionFailedTemplate = stringResource(Res.string.offline_action_failed, "")
    val addedMessage = stringResource(Res.string.offline_add_url_queued)
    val invalidUrlMessage = stringResource(Res.string.offline_add_url_invalid)
    val updatedMessage = stringResource(Res.string.offline_update_done)
    val genericFailure = stringResource(Res.string.offline_library_unavailable)

    fun showMessage(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    fun reportResult(result: OfflineActionResult, successMessage: String) {
        if (result.success) {
            showMessage(successMessage)
        } else {
            showMessage(
                result.message?.takeIf { it.isNotBlank() }?.let { actionFailedTemplate + it }
                    ?: genericFailure,
            )
        }
    }

    LaunchedEffect(actions) {
        if (!actions.isAvailable) {
            loading = false
            return@LaunchedEffect
        }
        while (true) {
            val next = runCatching { actions.snapshot() }.getOrNull()
            if (next != null) {
                snapshot = next
            }
            loading = false
            delay(SNAPSHOT_POLL_INTERVAL_MS)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(Res.string.offline_library_title),
                onNavigateUp = { navigator.navigateUp() },
                actions = {
                    IconButton(
                        enabled = actions.isAvailable && !updatingYtDlp,
                        onClick = {
                            if (!actions.isAvailable || updatingYtDlp) return@IconButton
                            updatingYtDlp = true
                            scope.launch {
                                val result = runCatching { actions.updateYtDlp() }.getOrNull()
                                    ?: OfflineActionResult(success = false)
                                updatingYtDlp = false
                                reportResult(result, updatedMessage)
                            }
                        },
                    ) {
                        if (updatingYtDlp) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                painter = painterResource(Res.drawable.ic_refresh),
                                contentDescription = stringResource(Res.string.offline_update_ytdlp),
                            )
                        }
                    }
                    IconButton(
                        enabled = actions.isAvailable,
                        onClick = { showAddDialog = true },
                    ) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_add),
                            contentDescription = stringResource(Res.string.offline_add_url),
                        )
                    }
                    IconButton(
                        enabled = actions.isAvailable,
                        onClick = { actions.openYtDlpSettings() },
                    ) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_settings),
                            contentDescription = stringResource(Res.string.offline_ytdlp_settings),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { paddingValues ->
        OfflineLibraryContent(
            snapshot = snapshot,
            loading = loading,
            actionsAvailable = actions.isAvailable,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
                .padding(WindowInsets.navigationBars.asPaddingValues()),
            onPlay = { item -> actions.play(item.id) },
            onDelete = { item -> deleteCandidate = item },
            onCancelTask = { task ->
                scope.launch { runCatching { actions.cancel(task.id) } }
            },
            onRetryTask = { task ->
                scope.launch { runCatching { actions.retry(task.id) } }
            },
            onDismissTask = { task ->
                scope.launch { runCatching { actions.dismissTask(task.id) } }
            },
        )
    }

    if (showAddDialog) {
        AddUrlDialog(
            submitting = submitting,
            onDismiss = { if (!submitting) showAddDialog = false },
            onConfirm = { url, formatKey ->
                if (!isSupportedHttpUrl(url)) {
                    showMessage(invalidUrlMessage)
                    return@AddUrlDialog
                }
                submitting = true
                scope.launch {
                    val result = runCatching { actions.enqueue(url, formatKey) }.getOrNull()
                        ?: OfflineActionResult(success = false)
                    submitting = false
                    if (result.success) {
                        showAddDialog = false
                        showMessage(addedMessage)
                    } else {
                        reportResult(result, addedMessage)
                    }
                }
            },
        )
    }

    deleteCandidate?.let { candidate ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(text = stringResource(Res.string.offline_delete_title)) },
            text = {
                Text(text = stringResource(Res.string.offline_delete_message, candidate.title))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteCandidate = null
                        scope.launch {
                            runCatching { actions.deleteItem(candidate.id) }
                                .onFailure { showMessage(genericFailure) }
                        }
                    },
                ) {
                    Text(text = stringResource(Res.string.offline_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text(text = stringResource(Res.string.offline_action_cancel))
                }
            },
        )
    }
}

@Composable
private fun OfflineLibraryContent(
    snapshot: OfflineLibrarySnapshot,
    loading: Boolean,
    actionsAvailable: Boolean,
    modifier: Modifier = Modifier,
    onPlay: (OfflineMediaItemUi) -> Unit = {},
    onDelete: (OfflineMediaItemUi) -> Unit = {},
    onCancelTask: (PendingDownloadUi) -> Unit = {},
    onRetryTask: (PendingDownloadUi) -> Unit = {},
    onDismissTask: (PendingDownloadUi) -> Unit = {},
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(OfflineFilterChip.ALL) }

    if (!actionsAvailable) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(Res.string.offline_library_unavailable),
                modifier = Modifier.padding(24.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        return
    }

    if (loading && snapshot.items.isEmpty() && snapshot.pending.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val visibleItems = remember(snapshot.items, query, filter) {
        val needle = query.trim().lowercase()
        snapshot.items.asSequence()
            .filter { item ->
                when (filter) {
                    OfflineFilterChip.ALL -> true
                    OfflineFilterChip.VIDEO -> !item.isAudio
                    OfflineFilterChip.AUDIO -> item.isAudio
                }
            }
            .filter { item ->
                needle.isEmpty() ||
                    item.title.lowercase().contains(needle) ||
                    item.uploader.orEmpty().lowercase().contains(needle)
            }
            .toList()
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "storage-header") {
            StorageHeader(snapshot)
        }

        if (snapshot.pending.isNotEmpty()) {
            item(key = "queue-title") {
                SectionTitle(stringResource(Res.string.offline_queue_title))
            }
            items(items = snapshot.pending, key = { "pending-${it.id}" }) { task ->
                PendingDownloadRow(
                    task = task,
                    nowMillis = snapshot.nowMillis,
                    onCancel = { onCancelTask(task) },
                    onRetry = { onRetryTask(task) },
                    onDismiss = { onDismissTask(task) },
                )
            }
        }

        item(key = "search") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text(text = stringResource(Res.string.offline_search_hint)) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(Res.drawable.ic_search),
                            contentDescription = null,
                        )
                    },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { query = "" }) {
                                Icon(
                                    painter = painterResource(Res.drawable.ic_close),
                                    contentDescription = stringResource(Res.string.offline_action_cancel),
                                )
                            }
                        }
                    } else {
                        null
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FILTERS.forEach { chip ->
                        FilterChip(
                            selected = filter == chip,
                            onClick = { filter = chip },
                            label = { Text(text = stringResource(chip.labelRes())) },
                        )
                    }
                }
            }
        }

        if (visibleItems.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    hasFilterOrSearch = query.isNotBlank() || filter != OfflineFilterChip.ALL,
                )
            }
        } else {
            items(items = visibleItems, key = { it.id }) { item ->
                OfflineMediaRow(
                    item = item,
                    onPlay = { onPlay(item) },
                    onDelete = { onDelete(item) },
                )
            }
        }
    }
}

@Composable
private fun StorageHeader(snapshot: OfflineLibrarySnapshot) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(Res.string.offline_media_count, snapshot.items.size),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(Res.string.offline_storage_used, formatBytes(snapshot.totalBytes)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val version = snapshot.ytDlpVersion
            Text(
                text = if (version.isNullOrBlank()) {
                    stringResource(Res.string.offline_ytdlp_version_bundled)
                } else {
                    stringResource(Res.string.offline_ytdlp_version, version)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val folder = snapshot.downloadFolder
            if (!folder.isNullOrBlank()) {
                Text(
                    text = stringResource(Res.string.offline_folder_path, folder),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun PendingDownloadRow(
    task: PendingDownloadUi,
    nowMillis: Long,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(100.dp)
                        .height(56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    val fallback = Res.drawable.ic_movie
                    if (task.thumbnailModel.isNullOrBlank()) {
                        Icon(
                            painter = painterResource(fallback),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    } else {
                        AsyncImage(
                            model = task.thumbnailModel,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            placeholder = painterResource(fallback),
                            error = painterResource(fallback),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = task.title ?: stringResource(Res.string.offline_queue_unknown_title),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!task.uploader.isNullOrBlank()) {
                        Text(
                            text = task.uploader,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (task.status == PendingStatus.FAILED) {
                    TextButton(onClick = onRetry) {
                        Text(text = stringResource(Res.string.offline_action_retry))
                    }
                } else {
                    TextButton(onClick = onCancel) {
                        Text(text = stringResource(Res.string.offline_action_cancel))
                    }
                }
            }

            when (task.status) {
                PendingStatus.DOWNLOADING -> {
                    LinearProgressIndicator(
                        progress = { formatProgressPercent(task.progress) / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    StatusText(
                        stringResource(Res.string.offline_status_downloading, formatProgressPercent(task.progress)),
                    )
                    if (task.retryAtMillis != null && task.retryAtMillis > nowMillis) {
                        StatusText(
                            stringResource(
                                Res.string.offline_status_waiting_retry,
                                retryLabel(nowMillis, task.retryAtMillis),
                            ),
                        )
                    }
                }

                PendingStatus.QUEUED -> {
                    if (task.retryAtMillis != null && task.retryAtMillis > nowMillis) {
                        StatusText(
                            stringResource(
                                Res.string.offline_status_waiting_retry,
                                retryLabel(nowMillis, task.retryAtMillis),
                            ),
                        )
                    } else {
                        StatusText(stringResource(Res.string.offline_status_queued))
                    }
                }

                PendingStatus.RESOLVING -> StatusText(stringResource(Res.string.offline_status_resolving))

                PendingStatus.FAILED -> {
                    val message = task.errorMessage ?: stringResource(Res.string.offline_status_failed)
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text(text = stringResource(Res.string.offline_action_dismiss))
                        }
                    }
                }
            }

            if (task.attempts > 0 && task.status != PendingStatus.FAILED) {
                StatusText(stringResource(Res.string.offline_attempts, task.attempts))
            }
        }
    }
}

@Composable
private fun StatusText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun retryLabel(nowMillis: Long, retryAtMillis: Long): String {
    val remaining = retryRemainingSeconds(nowMillis, retryAtMillis)
    return when {
        remaining <= 0L -> stringResource(Res.string.offline_retry_now)
        remaining < SECONDS_PER_MINUTE -> {
            stringResource(Res.string.offline_retry_in_seconds, remaining.toInt())
        }

        remaining < SECONDS_PER_HOUR -> {
            stringResource(
                Res.string.offline_retry_in_minutes,
                ((remaining + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE).toInt(),
            )
        }

        else -> {
            val hours = remaining / SECONDS_PER_HOUR
            val minutes = ((remaining % SECONDS_PER_HOUR) + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE
            stringResource(Res.string.offline_retry_in_hours, hours.toInt(), minutes.toInt())
        }
    }
}

@Composable
private fun OfflineMediaRow(
    item: OfflineMediaItemUi,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(124.dp)
                    .height(70.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                val fallback = if (item.isAudio) Res.drawable.ic_music_note else Res.drawable.ic_movie
                if (item.thumbnailModel.isNullOrBlank()) {
                    Icon(
                        painter = painterResource(fallback),
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                    )
                } else {
                    AsyncImage(
                        model = item.thumbnailModel,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        placeholder = painterResource(fallback),
                        error = painterResource(fallback),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_play_arrow),
                        contentDescription = stringResource(Res.string.offline_action_play),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!item.uploader.isNullOrBlank()) {
                    Text(
                        text = item.uploader,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!item.description.isNullOrBlank()) {
                    Text(
                        text = item.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val typeBadge = stringResource(
                    if (item.isAudio) Res.string.offline_badge_audio else Res.string.offline_badge_video,
                )
                val meta = buildList {
                    if (item.durationSeconds > 0L) add(formatDuration(item.durationSeconds))
                    if (item.sizeBytes > 0L) add(formatBytes(item.sizeBytes))
                    add(typeBadge)
                }.joinToString(" · ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            IconButton(onClick = onDelete) {
                Icon(
                    painter = painterResource(Res.drawable.ic_delete),
                    contentDescription = stringResource(Res.string.offline_action_delete),
                )
            }
        }
    }
}

@Composable
private fun EmptyState(hasFilterOrSearch: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_file_download),
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(
                if (hasFilterOrSearch) Res.string.offline_empty_search_title else Res.string.offline_empty_title,
            ),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(
                if (hasFilterOrSearch) Res.string.offline_empty_search_hint else Res.string.offline_empty_hint,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddUrlDialog(
    submitting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (url: String, formatKey: String) -> Unit,
) {
    var url by remember { mutableStateOf("") }
    var formatKey by remember { mutableStateOf(OfflineFormatKeys.VIDEO_BEST) }
    var showValidationError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(Res.string.offline_add_url)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        showValidationError = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = showValidationError,
                    placeholder = { Text(text = stringResource(Res.string.offline_add_url_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    supportingText = if (showValidationError) {
                        {
                            Text(text = stringResource(Res.string.offline_add_url_invalid))
                        }
                    } else {
                        null
                    },
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OfflineFormatKeys.all.forEach { key ->
                        FilterChip(
                            selected = formatKey == key,
                            onClick = { formatKey = key },
                            label = { Text(text = stringResource(formatLabelRes(key))) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
            }
        },
        confirmButton = {
            Button(
                enabled = !submitting,
                onClick = {
                    val trimmed = url.trim()
                    if (!isSupportedHttpUrl(trimmed)) {
                        showValidationError = true
                    } else {
                        onConfirm(trimmed, formatKey)
                    }
                },
            ) {
                if (submitting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(text = stringResource(Res.string.offline_add_url_confirm))
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !submitting, onClick = onDismiss) {
                Text(text = stringResource(Res.string.offline_action_cancel))
            }
        },
    )
}

private fun OfflineFilterChip.labelRes() = when (this) {
    OfflineFilterChip.ALL -> Res.string.offline_filter_all
    OfflineFilterChip.VIDEO -> Res.string.offline_filter_video
    OfflineFilterChip.AUDIO -> Res.string.offline_filter_audio
}

private fun formatLabelRes(key: String) = when (key) {
    OfflineFormatKeys.VIDEO_720 -> Res.string.offline_format_video_720
    OfflineFormatKeys.VIDEO_480 -> Res.string.offline_format_video_480
    OfflineFormatKeys.AUDIO_BEST -> Res.string.offline_format_audio_best
    else -> Res.string.offline_format_video_best
}

@PreviewWrapper(ThemePreviewProvider::class)
@PreviewLightDark
@Composable
private fun OfflineLibraryScreenPreview() {
    OfflineLibraryContent(
        snapshot = OfflineLibrarySnapshot(
            items = listOf(
                OfflineMediaItemUi(
                    id = "abc",
                    title = "A very long offline video title that demonstrates how the layout wraps",
                    uploader = "Some channel",
                    durationSeconds = 372L,
                    sizeBytes = 54_000_000L,
                    thumbnailModel = null,
                    addedAtMillis = 1L,
                ),
                OfflineMediaItemUi(
                    id = "def",
                    title = "Offline music track",
                    uploader = "Some artist",
                    durationSeconds = 245L,
                    sizeBytes = 4_200_000L,
                    isAudio = true,
                    thumbnailModel = null,
                    addedAtMillis = 2L,
                ),
            ),
            pending = listOf(
                PendingDownloadUi(
                    id = "task-1",
                    url = "https://www.youtube.com/watch?v=xyz",
                    title = "Pending video",
                    uploader = "Some channel",
                    status = PendingStatus.DOWNLOADING,
                    progress = 42,
                ),
            ),
            totalBytes = 58_200_000L,
            ytDlpVersion = "2026.12.12",
            available = true,
            nowMillis = 1_000L,
        ),
        loading = false,
        actionsAvailable = true,
    )
}
