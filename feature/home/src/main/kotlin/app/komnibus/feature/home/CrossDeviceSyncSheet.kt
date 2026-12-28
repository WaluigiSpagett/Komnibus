package app.komnibus.feature.home

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.komnibus.engine.notes.PartyQrCodec
import app.komnibus.engine.sync.ActiveWifiSyncSession
import app.komnibus.engine.sync.AutoSyncOffer
import app.komnibus.engine.sync.WifiSyncSummary
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrossDeviceSyncSheet(
    initialRepo: String,
    initialToken: String,
    initialSubfolder: String,
    initialAutoEnabled: Boolean,
    lastSyncedAtEpochMs: Long,
    partyRepoHint: String? = null,
    partyTokenHint: String? = null,
    onSaveAndSyncGitHub: suspend (repo: String, token: String, subfolder: String, autoEnabled: Boolean) -> Result<String>,
    onStartWifiHost: suspend (onPeerSynced: (WifiSyncSummary) -> Unit) -> Result<ActiveWifiSyncSession>,
    onScanWifiQrPayload: suspend (String) -> Result<WifiSyncSummary>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tabIndex by remember { mutableIntStateOf(0) }

    var repo by remember(initialRepo) { mutableStateOf(initialRepo) }
    var token by remember(initialToken) { mutableStateOf(initialToken) }
    var subfolder by remember(initialSubfolder) { mutableStateOf(initialSubfolder.ifBlank { "komnibus-sync" }) }
    var autoEnabled by remember(initialAutoEnabled) { mutableStateOf(initialAutoEnabled) }
    var isWorking by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }

    var activeHostSession by remember { mutableStateOf<ActiveWifiSyncSession?>(null) }
    var showQrScanner by remember { mutableStateOf(false) }
    var pendingAutoSyncOffer by remember { mutableStateOf<AutoSyncOffer?>(null) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) showQrScanner = true
        else statusText = "Camera permission denied — grant it to scan a Wi-Fi Sync QR."
    }

    DisposableEffect(activeHostSession) {
        val current = activeHostSession
        onDispose { current?.stop?.invoke() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp),
        ) {
            Text(
                text = "Cross-Device Sync",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            Text(
                text = "Two-way progress, bookmarks, shelves & metadata sync. Locked hidden shelves & raw tokens are never uploaded.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
            )
            Spacer(Modifier.height(8.dp))
            TabRow(selectedTabIndex = tabIndex) {
                Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("GitHub Repo") })
                Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("Wi-Fi QR") })
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (isWorking) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (!statusText.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = statusText.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                if (tabIndex == 0) {
                    if (!partyRepoHint.isNullOrBlank() && !partyTokenHint.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = {
                                repo = partyRepoHint
                                token = partyTokenHint
                                subfolder = "komnibus-sync"
                                statusText = "Filled Notes Party repo. Tip: use a personal private repo if sharing your party repo with someone else."
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Use Notes Party Repo ($partyRepoHint)")
                        }
                    }
                    OutlinedTextField(
                        value = repo,
                        onValueChange = { repo = it },
                        label = { Text("Private Repo (owner/repo)") },
                        placeholder = { Text("username/komnibus-sync") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("Fine-Grained PAT (Contents: Read & write)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = subfolder,
                        onValueChange = { subfolder = it },
                        label = { Text("Repo Subfolder") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Sync on Open & Close", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Paused automatically in Incognito Mode (5-min cooldown).",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = autoEnabled, onCheckedChange = { autoEnabled = it })
                    }
                    if (lastSyncedAtEpochMs > 0L) {
                        val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
                        Text(
                            text = "Last synced: ${fmt.format(Date(lastSyncedAtEpochMs))}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(
                        enabled = !isWorking && repo.isNotBlank() && token.isNotBlank(),
                        onClick = {
                            scope.launch {
                                isWorking = true
                                statusText = "Syncing with GitHub…"
                                onSaveAndSyncGitHub(repo, token, subfolder, autoEnabled)
                                    .onSuccess { msg -> statusText = msg }
                                    .onFailure { err -> statusText = "Sync failed: ${err.message}" }
                                isWorking = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save & Sync Now")
                    }
                } else {
                    Text(
                        text = "Instant zero-account sync between your phone & tablet on the same Wi-Fi. Furthest page & latest status win.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            enabled = !isWorking,
                            onClick = {
                                scope.launch {
                                    isWorking = true
                                    activeHostSession?.stop?.invoke()
                                    onStartWifiHost { res ->
                                        scope.launch {
                                            activeHostSession = null
                                            statusText = "Merged ${res.summary.worksCount} series & ${res.summary.entriesCount} entries over Wi-Fi."
                                            if (res.autoSyncOffer != null) {
                                                pendingAutoSyncOffer = res.autoSyncOffer
                                            }
                                        }
                                    }
                                        .onSuccess { session ->
                                            activeHostSession = session
                                            statusText = "Scan this QR on your other device to merge both libraries."
                                        }
                                        .onFailure { err ->
                                            statusText = "Could not start Wi-Fi host: ${err.message}"
                                        }
                                    isWorking = false
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Host QR")
                        }
                        OutlinedButton(
                            enabled = !isWorking,
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) showQrScanner = true
                                else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Scan QR")
                        }
                    }

                    activeHostSession?.let { session ->
                        val bitmap = remember(session.qrPayload) {
                            PartyQrCodec.renderQrBitmap(session.qrPayload, 520)
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Listening on local Wi-Fi", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                }
                                if (bitmap != null) {
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = "Wi-Fi Sync QR Code",
                                        modifier = Modifier.size(210.dp),
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        session.stop()
                                        activeHostSession = null
                                    },
                                ) {
                                    Text("Stop Hosting")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQrScanner) {
        CameraQrScannerDialog(
            onQrDecoded = { raw ->
                showQrScanner = false
                scope.launch {
                    isWorking = true
                    statusText = "Merging with host device over Wi-Fi…"
                    onScanWifiQrPayload(raw)
                        .onSuccess { res ->
                            statusText = "Merged ${res.summary.worksCount} series & ${res.summary.entriesCount} entries over Wi-Fi."
                            if (res.autoSyncOffer != null) {
                                pendingAutoSyncOffer = res.autoSyncOffer
                            }
                        }
                        .onFailure { err -> statusText = "Wi-Fi sync failed: ${err.message}" }
                    isWorking = false
                }
            },
            onDismiss = { showQrScanner = false },
        )
    }

    pendingAutoSyncOffer?.let { offer ->
        AlertDialog(
            onDismissRequest = { pendingAutoSyncOffer = null },
            title = { Text("Enable Cross-Device Auto-Sync?") },
            text = {
                Text("GitHub repo ${offer.repo} is already connected via your Notes Party or sync setup. Enable automatic background cross-device sync using this repo?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingAutoSyncOffer = null
                        repo = offer.repo
                        token = offer.token
                        subfolder = offer.subfolder
                        autoEnabled = true
                        scope.launch {
                            isWorking = true
                            statusText = "Enabling cross-device auto-sync with ${offer.repo}…"
                            onSaveAndSyncGitHub(offer.repo, offer.token, offer.subfolder, true)
                                .onSuccess { msg -> statusText = "Auto-sync enabled. $msg" }
                                .onFailure { err -> statusText = "Could not enable auto-sync: ${err.message}" }
                            isWorking = false
                        }
                    },
                ) {
                    Text("Enable Auto-Sync")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingAutoSyncOffer = null }) {
                    Text("Not Now")
                }
            },
        )
    }
}
