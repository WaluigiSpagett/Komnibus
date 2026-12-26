package app.komnibus.feature.home

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import app.komnibus.core.model.AppLockTimeout
import app.komnibus.core.model.AutoDeleteReadPolicy
import app.komnibus.core.model.DownloadState
import app.komnibus.core.model.Entry
import app.komnibus.engine.downloader.SeriesStorageUsage
import app.komnibus.engine.downloader.StorageBreakdown
import java.security.MessageDigest
import app.komnibus.engine.sync.AppReleaseInfo
import app.komnibus.engine.sync.UpdateCheckState
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DownloadQueueItem(
    val entry: Entry,
    val sourceId: String,
    val workTitle: String,
    val fileSizeBytes: Long,
)

data class SeriesStorageDisplayItem(
    val usage: SeriesStorageUsage,
    val title: String,
)

private fun hashAppLockPin(pin: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest("komnibus_pin_v1:${pin.trim()}".toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppHubModalSheet(
    currentAppVersion: String,
    updateState: UpdateCheckState,
    storageBreakdown: StorageBreakdown,
    downloadItems: List<DownloadQueueItem>,
    perSeriesStorage: List<SeriesStorageDisplayItem> = emptyList(),
    isQueuePaused: Boolean = false,
    autoDeleteReadPolicy: AutoDeleteReadPolicy = AutoDeleteReadPolicy.OFF,
    appLockEnabled: Boolean = false,
    appLockTimeout: AppLockTimeout = AppLockTimeout.ONE_MINUTE,
    hasAppLockPin: Boolean = false,
    hiddenShelvesUnlocked: Boolean = false,
    eInkModeEnabled: Boolean = false,
    hasCrashLog: Boolean,
    crashLogTimestampMs: Long?,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: (AppReleaseInfo) -> Unit,
    onInstallUpdate: (File) -> Unit,
    onCancelDownload: (entryId: String) -> Unit,
    onCancelAllActive: () -> Unit,
    onTogglePauseQueue: () -> Unit = {},
    onMoveDownloadToFront: (DownloadQueueItem) -> Unit = {},
    onSetAutoDeletePolicy: (AutoDeleteReadPolicy) -> Unit = {},
    onClearAllReadDownloads: () -> Unit = {},
    onDeleteSeriesDownloads: (workId: String) -> Unit = {},
    onRetryDownload: (DownloadQueueItem) -> Unit,
    onDeleteDownload: (DownloadQueueItem) -> Unit,
    onClearCache: () -> Unit,
    onDeleteAllDownloads: () -> Unit,
    onCopyDebugReport: () -> Unit,
    onShareDebugReport: () -> Unit,
    onClearCrashLog: () -> Unit,
    onReplayOnboarding: () -> Unit,
    incognitoMode: Boolean = false,
    onToggleIncognitoMode: (Boolean) -> Unit = {},
    onToggleAppLockEnabled: (Boolean) -> Unit = {},
    onSetAppLockTimeout: (AppLockTimeout) -> Unit = {},
    onSetAppLockPinHash: (String?) -> Unit = {},
    onRelockHiddenShelves: () -> Unit = {},
    onToggleEInkMode: (Boolean) -> Unit = {},
    onOpenCrossDeviceSync: () -> Unit = {},
    onOpenHistoryAndStats: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showConfirmDeleteAll by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    val activeCount = downloadItems.count {
        it.entry.downloadState == DownloadState.QUEUED || it.entry.downloadState == DownloadState.DOWNLOADING
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Komnibus Hub",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
            )

            // 0. Incognito Mode & Local Reading History / Stats
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (incognitoMode) Color(0xFF4C1D95).copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    1.dp,
                    if (incognitoMode) Color(0xFF8B5CF6) else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Incognito Mode", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Pauses Reading History, Continue Reading & Party progress sync.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        androidx.compose.material3.Switch(
                            checked = incognitoMode,
                            onCheckedChange = onToggleIncognitoMode,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenHistoryAndStats()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Reading History & Streaks")
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenCrossDeviceSync()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Cross-Device Sync (GitHub / Wi-Fi QR)")
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("E-Ink Display Mode", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Zero animations, crisp black & white contrast, no halftones.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = eInkModeEnabled, onCheckedChange = onToggleEInkMode)
                    }
                }
            }

            // 0b. Privacy & Biometric App Lock
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text("App Lock (Biometric / PIN)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "Also blocks screenshots & recents preview when locked or in Incognito.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Switch(checked = appLockEnabled, onCheckedChange = onToggleAppLockEnabled)
                    }
                    if (appLockEnabled) {
                        Text("Lock Grace Timeout", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            AppLockTimeout.entries.forEach { timeout ->
                                FilterChip(
                                    selected = appLockTimeout == timeout,
                                    onClick = { onSetAppLockTimeout(timeout) },
                                    label = { Text(timeout.label, maxLines = 1, softWrap = false) },
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { showPinDialog = true },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(if (hasAppLockPin) "Change / Remove PIN" else "Set Backup PIN", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (hiddenShelvesUnlocked) {
                            OutlinedButton(
                                onClick = onRelockHiddenShelves,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Lock Hidden", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            // 1. App Updates
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "App Updates",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Installed: Komnibus v$currentAppVersion",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    when (updateState) {
                        UpdateCheckState.Idle -> {
                            Text(
                                text = "Check GitHub Releases for newer signed APKs.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(
                                onClick = onCheckForUpdates,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Check for Updates")
                            }
                        }
                        UpdateCheckState.Checking -> {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                text = "Checking GitHub Releases…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        is UpdateCheckState.UpToDate -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "You're up to date (v${updateState.currentVersion})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            OutlinedButton(
                                onClick = onCheckForUpdates,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Check Again")
                            }
                        }
                        is UpdateCheckState.UpdateAvailable -> {
                            val rel = updateState.release
                            Text(
                                text = "Update available: ${rel.tagName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (rel.body.isNotBlank()) {
                                Text(
                                    text = rel.body.lineSequence().take(5).joinToString("\n"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 5,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Button(
                                onClick = { onDownloadUpdate(rel) },
                                enabled = !rel.apkDownloadUrl.isNullOrBlank(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (rel.apkSizeBytes > 0L) {
                                        "Download & Install (${formatBytes(rel.apkSizeBytes)})"
                                    } else {
                                        "Download & Install"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        is UpdateCheckState.Downloading -> {
                            Text(
                                text = "Downloading ${updateState.release.tagName}… ${(updateState.progress * 100).toInt()}%",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            LinearProgressIndicator(
                                progress = { updateState.progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        is UpdateCheckState.ReadyToInstall -> {
                            Text(
                                text = "${updateState.release.tagName} is ready to install.",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Button(
                                onClick = { onInstallUpdate(updateState.apkFile) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Install ${updateState.release.tagName}")
                            }
                        }
                        is UpdateCheckState.Error -> {
                            Text(
                                text = updateState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            OutlinedButton(
                                onClick = onCheckForUpdates,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Retry Update Check")
                            }
                        }
                    }
                }
            }

            // 2. Downloads & Storage Manager
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Storage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Downloads & Storage",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Total app storage: ${formatBytes(storageBreakdown.totalBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    StorageMetricRow("Downloaded Comics", formatBytes(storageBreakdown.downloadsBytes))
                    StorageMetricRow("Image & Page Cache", formatBytes(storageBreakdown.cacheBytes))
                    StorageMetricRow("Neural Panel Models", formatBytes(storageBreakdown.modelsBytes))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onClearCache,
                            enabled = storageBreakdown.cacheBytes > 0L,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear Cache", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { showConfirmDeleteAll = true },
                            enabled = storageBreakdown.downloadsBytes > 0L || downloadItems.any { it.entry.downloadState == DownloadState.DOWNLOADED },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete All", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    OutlinedButton(
                        onClick = onClearAllReadDownloads,
                        enabled = storageBreakdown.downloadsBytes > 0L,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Clear All Read Downloads (Safe)")
                    }

                    HorizontalDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Auto-Delete Read Issues", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Offline downloads only — never touches local folders, bookmarked pages, or Notes Party issues.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            AutoDeleteReadPolicy.entries.forEach { policy ->
                                FilterChip(
                                    selected = autoDeleteReadPolicy == policy,
                                    onClick = { onSetAutoDeletePolicy(policy) },
                                    label = { Text(policy.label, maxLines = 1, softWrap = false) },
                                )
                            }
                        }
                    }

                    if (perSeriesStorage.isNotEmpty()) {
                        HorizontalDivider()
                        Text("Per-Series Storage", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        perSeriesStorage.take(8).forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${item.usage.archiveCount} issue(s) • ${formatBytes(item.usage.totalBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { onDeleteSeriesDownloads(item.usage.workId) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete series downloads")
                                }
                            }
                        }
                    }

                    if (downloadItems.isNotEmpty()) {
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Queue & Offline (${downloadItems.size})" + if (isQueuePaused) " • Paused" else "",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Row {
                                if (activeCount > 0 || isQueuePaused) {
                                    IconButton(onClick = onTogglePauseQueue) {
                                        Icon(
                                            imageVector = if (isQueuePaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                            contentDescription = if (isQueuePaused) "Resume queue" else "Pause queue",
                                        )
                                    }
                                }
                                if (activeCount > 0) {
                                    TextButton(onClick = onCancelAllActive) {
                                        Text("Cancel ($activeCount)")
                                    }
                                }
                            }
                        }

                        downloadItems.take(12).forEach { item ->
                            val statusText = when (item.entry.downloadState) {
                                DownloadState.DOWNLOADING -> "Downloading…"
                                DownloadState.QUEUED -> if (isQueuePaused) "Paused" else "Queued"
                                DownloadState.ERROR -> "Failed"
                                DownloadState.DOWNLOADED -> if (item.fileSizeBytes > 0L) formatBytes(item.fileSizeBytes) else "Offline"
                                DownloadState.NOT_DOWNLOADED -> ""
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.workTitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${item.entry.title} • $statusText",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (item.entry.downloadState == DownloadState.ERROR) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                when (item.entry.downloadState) {
                                    DownloadState.QUEUED -> {
                                        IconButton(onClick = { onMoveDownloadToFront(item) }) {
                                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move to top of queue")
                                        }
                                        IconButton(onClick = { onCancelDownload(item.entry.id) }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Cancel Download")
                                        }
                                    }
                                    DownloadState.DOWNLOADING -> {
                                        IconButton(onClick = { onCancelDownload(item.entry.id) }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Cancel Download")
                                        }
                                    }
                                    DownloadState.ERROR -> {
                                        IconButton(onClick = { onRetryDownload(item) }) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = "Retry Download")
                                        }
                                    }
                                    DownloadState.DOWNLOADED -> {
                                        IconButton(onClick = { onDeleteDownload(item) }) {
                                            Icon(Icons.Rounded.Delete, contentDescription = "Delete Downloaded Issue")
                                        }
                                    }
                                    DownloadState.NOT_DOWNLOADED -> Unit
                                }
                            }
                        }
                    }
                }
            }

            // 3. Diagnostics & Local Crash Log (Zero Telemetry)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BugReport,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Diagnostics & Crash Report",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = if (hasCrashLog && crashLogTimestampMs != null) {
                                    "Local crash captured • ${formatDate(crashLogTimestampMs)}"
                                } else {
                                    "No crashes recorded • Zero telemetry"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onCopyDebugReport,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy Report", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onShareDebugReport,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (hasCrashLog) {
                        TextButton(
                            onClick = onClearCrashLog,
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            Text("Clear Crash Log")
                        }
                    }
                    HorizontalDivider()
                    TextButton(
                        onClick = {
                            onDismiss()
                            onReplayOnboarding()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Replay Quick Start Guide")
                    }
                }
            }
        }
    }

    if (showPinDialog) {
        var pinInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text(if (hasAppLockPin) "Change or Remove PIN" else "Set Backup PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter a 4–6 digit backup PIN used when biometrics aren't available.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pinInput = it },
                        label = { Text("PIN (4–6 digits)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (hasAppLockPin) {
                        TextButton(
                            onClick = {
                                onSetAppLockPinHash(null)
                                showPinDialog = false
                            },
                        ) {
                            Text("Remove Existing PIN")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = pinInput.length in 4..6,
                    onClick = {
                        onSetAppLockPinHash(hashAppLockPin(pinInput))
                        showPinDialog = false
                    },
                ) {
                    Text("Save PIN")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showConfirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { showConfirmDeleteAll = false },
            title = { Text("Delete all downloads?") },
            text = { Text("This removes all downloaded offline CBZ archives (${formatBytes(storageBreakdown.downloadsBytes)}). Your library entries and reading progress stay intact.") },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDeleteAll = false
                        onDeleteAllDownloads()
                    },
                ) {
                    Text("Delete All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDeleteAll = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun StorageMetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}

private data class OnboardingStep(
    val icon: ImageVector,
    val badge: String,
    val title: String,
    val description: String,
)

@Composable
fun KomnibusOnboardingSheet(
    onComplete: () -> Unit,
    onOpenSources: () -> Unit,
) {
    val steps = remember {
        listOf(
            OnboardingStep(
                icon = Icons.Rounded.Extension,
                badge = "STEP 1 OF 3",
                title = "Connect Your Comics",
                description = "Add local CBZ/CBR/CB7/PDF folders, connect a self-hosted Komga or OPDS server, or subscribe to open extension repositories. Komnibus stays 100% clean-room.",
            ),
            OnboardingStep(
                icon = Icons.Rounded.Map,
                badge = "STEP 2 OF 3",
                title = "1,700+ Reading Guides",
                description = "Explore 32 built-in offline runs and over 1,700 community reading orders. Komnibus resolves issues across all your sources and jumps straight to the next issue in an event.",
            ),
            OnboardingStep(
                icon = Icons.Rounded.AutoAwesome,
                badge = "STEP 3 OF 3",
                title = "Neural Smart Panel Auto-Read",
                description = "Read panel-by-panel offline with on-device YOLO13n + pixel-gutter refinement, Full-Page establishing shots on page turns, and an interactive numbered Panel Map.",
            ),
        )
    }
    var stepIdx by remember { mutableIntStateOf(0) }
    val step = steps[stepIdx]

    AlertDialog(
        onDismissRequest = onComplete,
        icon = {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = step.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(30.dp),
                )
            }
        },
        title = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = step.badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = step.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center,
                )
            }
        },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = step.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    steps.indices.forEach { idx ->
                        val active = idx == stepIdx
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(if (active) 24.dp else 8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                ),
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (stepIdx < steps.lastIndex) {
                Button(onClick = { stepIdx += 1 }) {
                    Text("Next")
                }
            } else {
                Button(
                    onClick = {
                        onComplete()
                        onOpenSources()
                    },
                ) {
                    Text("Add Sources")
                }
            }
        },
        dismissButton = {
            if (stepIdx < steps.lastIndex) {
                TextButton(onClick = onComplete) {
                    Text("Skip")
                }
            } else {
                TextButton(onClick = onComplete) {
                    Text("Start Reading")
                }
            }
        },
    )
}

internal fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

private fun formatDate(epochMs: Long): String =
    SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(epochMs))

internal fun shareDebugReportIntent(report: String): Intent =
    Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Komnibus Debug Report")
        putExtra(Intent.EXTRA_TEXT, report)
    }
