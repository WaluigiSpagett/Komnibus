package app.komnibus.feature.home

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import app.komnibus.core.model.NoteColorPalette
import app.komnibus.core.model.NotesPartyMembership
import app.komnibus.core.model.PartyMemberProfile
import app.komnibus.core.model.SharedSourceInvite
import app.komnibus.engine.notes.PartyInvitePayload
import app.komnibus.engine.notes.PartyQrCodec
import app.komnibus.engine.notes.PartyRosterMemberUi
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class PartyTab(val label: String) {
    CREATE("Create"),
    JOIN("Join"),
    REJOIN("Rejoin"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NotesPartySheet(
    activeParty: NotesPartyMembership?,
    syncedComicCount: Int,
    totalNoteCount: Int,
    isBusy: Boolean,
    statusMessage: String?,
    pendingInviteUri: String? = null,
    availableSharedSources: List<SharedSourceInvite>,
    partyAlertsEnabled: Boolean = true,
    hasNotificationPermission: Boolean = true,
    rosterMembers: List<PartyRosterMemberUi> = emptyList(),
    activityFeed: List<PartyActivityCardData> = emptyList(),
    sharedPartnerProgress: List<PartnerProgressCardData> = emptyList(),
    allPartnerProgress: List<PartnerProgressCardData> = emptyList(),
    onDismiss: () -> Unit,
    onCreateParty: (
        partyName: String,
        displayName: String,
        colorHex: Long,
        repoSpec: String,
        githubToken: String,
        includeSharedSources: Boolean,
    ) -> Unit,
    onJoinParty: (
        inviteInput: String,
        displayName: String,
        colorHex: Long,
        tokenOverride: String,
    ) -> Unit,
    onRejoinParty: (
        repoSpec: String,
        githubToken: String,
        rejoinCode: String,
    ) -> Unit,
    onSyncNow: () -> Unit,
    onUpdatePartyToken: (String) -> Unit = {},
    onTogglePartyAlerts: (Boolean) -> Unit = {},
    onPermissionResult: (Boolean) -> Unit = {},
    onSendTestAlert: () -> Unit = {},
    onMarkAllActivityRead: () -> Unit = {},
    onActivityClick: (PartyActivityCardData) -> Unit = {},
    onPartnerProgressClick: (PartnerProgressCardData) -> Unit = {},
    onLeaveParty: () -> Unit,
    onConsumePendingInvite: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.Group,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Comic Notes Party",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            if (activeParty != null) {
                ActivePartyDashboard(
                    party = activeParty,
                    syncedComicCount = syncedComicCount,
                    totalNoteCount = totalNoteCount,
                    isBusy = isBusy,
                    partyAlertsEnabled = partyAlertsEnabled,
                    hasNotificationPermission = hasNotificationPermission,
                    rosterMembers = rosterMembers,
                    activityFeed = activityFeed,
                    sharedPartnerProgress = sharedPartnerProgress,
                    allPartnerProgress = allPartnerProgress,
                    fmt = fmt,
                    onSyncNow = onSyncNow,
                    onUpdatePartyToken = onUpdatePartyToken,
                    onTogglePartyAlerts = onTogglePartyAlerts,
                    onPermissionResult = onPermissionResult,
                    onSendTestAlert = onSendTestAlert,
                    onMarkAllActivityRead = onMarkAllActivityRead,
                    onActivityClick = onActivityClick,
                    onPartnerProgressClick = onPartnerProgressClick,
                    onLeaveParty = onLeaveParty,
                    onShareQr = { includeRejoinCode ->
                        scope.launch {
                            val payload = PartyInvitePayload(
                                partyId = activeParty.partyId,
                                partyName = activeParty.partyName,
                                repoOwner = activeParty.repoOwner,
                                repoName = activeParty.repoName,
                                branch = activeParty.branch,
                                token = activeParty.githubToken,
                                rejoinCode = if (includeRejoinCode) activeParty.rejoinCode else null,
                                sharedSources = activeParty.sharedSources,
                            )
                            val uri = PartyQrCodec.encodeInviteUri(payload)
                            shareQrBitmap(
                                context = context,
                                uri = uri,
                                fileName = if (includeRejoinCode) "komnibus_recovery_${activeParty.rejoinCode}.png" else "komnibus_party_invite.png",
                                title = if (includeRejoinCode) "Save My Komnibus Recovery QR" else "Share Komnibus Party QR",
                            )
                        }
                    },
                )
            } else {
                var selectedTab by remember(pendingInviteUri) {
                    mutableStateOf(if (!pendingInviteUri.isNullOrBlank()) PartyTab.JOIN else PartyTab.CREATE)
                }
                Text(
                    text = "Share translucent sticky notes, replies & reactions across every comic using your own private GitHub repo. Zero developer servers, zero modified CBZ/PDF files.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PartyTab.entries.forEach { tab ->
                        FilterChip(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            label = { Text(tab.label, maxLines = 1) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                when (selectedTab) {
                    PartyTab.CREATE -> {
                        var partyName by remember { mutableStateOf("Reading Club") }
                        var displayName by remember { mutableStateOf("") }
                        var repoSpec by remember { mutableStateOf("") }
                        var token by remember { mutableStateOf("") }
                        var selectedColor by remember { mutableLongStateOf(NoteColorPalette.HERO_RED) }
                        var includeSources by remember { mutableStateOf(availableSharedSources.isNotEmpty()) }

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "Quick Setup (1 private repo for ALL comics)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "1. Create a private GitHub repo (e.g. komnibus-notes).\n2. Create a Fine-Grained Token scoped ONLY to that repo with Contents: Read & write.\n3. Paste owner/repo & token below — your token is NEVER committed to GitHub.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        OutlinedTextField(
                            value = partyName,
                            onValueChange = { partyName = it },
                            label = { Text("Party name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = { Text("Your display name") },
                            placeholder = { Text("Alex") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        NoteColorPickerRow(selectedColor = selectedColor, onSelect = { selectedColor = it })
                        OutlinedTextField(
                            value = repoSpec,
                            onValueChange = { repoSpec = it },
                            label = { Text("GitHub repo (owner/repo)") },
                            placeholder = { Text("username/komnibus-notes") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = token,
                            onValueChange = { token = it },
                            label = { Text("Fine-grained GitHub token") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (availableSharedSources.isNotEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { includeSources = !includeSources },
                            ) {
                                Checkbox(checked = includeSources, onCheckedChange = { includeSources = it })
                                Text(
                                    text = "Include ${availableSharedSources.size} subscribed source(s) in invite QR",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        Button(
                            enabled = !isBusy && displayName.isNotBlank() && repoSpec.contains("/") && token.isNotBlank(),
                            onClick = {
                                onCreateParty(
                                    partyName.ifBlank { "Reading Club" }.trim(),
                                    displayName.trim(),
                                    selectedColor,
                                    repoSpec.trim(),
                                    token.trim(),
                                    includeSources,
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Verify & Create Party")
                            }
                        }
                    }

                    PartyTab.JOIN -> {
                        var inviteInput by remember(pendingInviteUri) {
                            mutableStateOf(pendingInviteUri.orEmpty())
                        }
                        var displayName by remember { mutableStateOf("") }
                        var tokenOverride by remember { mutableStateOf("") }
                        var selectedColor by remember { mutableLongStateOf(NoteColorPalette.MIDNIGHT_BLUE) }

                        val qrImagePicker = rememberLauncherForActivityResult(
                            ActivityResultContracts.GetContent(),
                        ) { uri: Uri? ->
                            if (uri != null) {
                                runCatching {
                                    context.contentResolver.openInputStream(uri)?.use { stream ->
                                        val bmp = BitmapFactory.decodeStream(stream)
                                            ?: error("Could not decode image")
                                        PartyQrCodec.decodeQrFromBitmap(bmp).getOrThrow()
                                    } ?: error("Could not read image")
                                }.onSuccess { decoded ->
                                    inviteInput = decoded
                                    Toast.makeText(context, "Party QR decoded!", Toast.LENGTH_SHORT).show()
                                }.onFailure {
                                    Toast.makeText(context, "No valid Komnibus QR found in that image.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }

                        var showCameraScanner by remember { mutableStateOf(false) }
                        if (showCameraScanner) {
                            CameraQrScannerDialog(
                                title = "Scan Party Invite QR",
                                onQrDecoded = { text ->
                                    inviteInput = text
                                    showCameraScanner = false
                                    Toast.makeText(context, "Party QR scanned!", Toast.LENGTH_SHORT).show()
                                },
                                onDismiss = { showCameraScanner = false },
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { showCameraScanner = true },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Scan QR", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { qrImagePicker.launch("image/*") },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Pick Image", maxLines = 1)
                            }
                        }
                        OutlinedTextField(
                            value = inviteInput,
                            onValueChange = { inviteInput = it },
                            label = { Text("Invite link (app.komnibus://notes/join?...)") },
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = { Text("Your display name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        NoteColorPickerRow(selectedColor = selectedColor, onSelect = { selectedColor = it })
                        OutlinedTextField(
                            value = tokenOverride,
                            onValueChange = { tokenOverride = it },
                            label = { Text("Own GitHub token (optional collaborator override)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            enabled = !isBusy && inviteInput.isNotBlank() && displayName.isNotBlank(),
                            onClick = {
                                onConsumePendingInvite()
                                onJoinParty(
                                    inviteInput.trim(),
                                    displayName.trim(),
                                    selectedColor,
                                    tokenOverride.trim(),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Join Party")
                            }
                        }
                    }

                    PartyTab.REJOIN -> {
                        var repoSpec by remember { mutableStateOf("") }
                        var token by remember { mutableStateOf("") }
                        var rejoinCode by remember { mutableStateOf("") }

                        val recoveryQrPicker = rememberLauncherForActivityResult(
                            ActivityResultContracts.GetContent(),
                        ) { uri: Uri? ->
                            if (uri != null) {
                                runCatching {
                                    context.contentResolver.openInputStream(uri)?.use { stream ->
                                        val bmp = BitmapFactory.decodeStream(stream)
                                            ?: error("Could not decode image")
                                        val raw = PartyQrCodec.decodeQrFromBitmap(bmp).getOrThrow()
                                        PartyQrCodec.decodeInviteUri(raw).getOrThrow()
                                    } ?: error("Could not read image")
                                }.onSuccess { payload ->
                                    repoSpec = "${payload.repoOwner}/${payload.repoName}"
                                    if (payload.token.isNotBlank()) token = payload.token
                                    if (!payload.rejoinCode.isNullOrBlank()) rejoinCode = payload.rejoinCode!!
                                    Toast.makeText(context, "Recovery QR loaded!", Toast.LENGTH_SHORT).show()
                                }.onFailure {
                                    Toast.makeText(context, "Could not read recovery QR.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }

                        Text(
                            text = "Reinstalled Komnibus or got a new phone? Load your saved Recovery QR or enter your repo + personal Rejoin Code to reclaim your exact author identity and notes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = { recoveryQrPicker.launch("image/*") },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Load Personal Recovery QR")
                        }
                        OutlinedTextField(
                            value = repoSpec,
                            onValueChange = { repoSpec = it },
                            label = { Text("GitHub repo (owner/repo)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = token,
                            onValueChange = { token = it },
                            label = { Text("GitHub token") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = rejoinCode,
                            onValueChange = { rejoinCode = it.uppercase() },
                            label = { Text("Your Rejoin Code (e.g. READER-4829)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            enabled = !isBusy && repoSpec.contains("/") && token.isNotBlank() && rejoinCode.isNotBlank(),
                            onClick = { onRejoinParty(repoSpec.trim(), token.trim(), rejoinCode.trim().uppercase()) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Rejoin & Download Notes")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivePartyDashboard(
    party: NotesPartyMembership,
    syncedComicCount: Int,
    totalNoteCount: Int,
    isBusy: Boolean,
    partyAlertsEnabled: Boolean,
    hasNotificationPermission: Boolean,
    rosterMembers: List<PartyRosterMemberUi>,
    activityFeed: List<PartyActivityCardData>,
    sharedPartnerProgress: List<PartnerProgressCardData>,
    allPartnerProgress: List<PartnerProgressCardData>,
    fmt: SimpleDateFormat,
    onSyncNow: () -> Unit,
    onUpdatePartyToken: (String) -> Unit = {},
    onTogglePartyAlerts: (Boolean) -> Unit,
    onPermissionResult: (Boolean) -> Unit,
    onSendTestAlert: () -> Unit,
    onMarkAllActivityRead: () -> Unit,
    onActivityClick: (PartyActivityCardData) -> Unit,
    onPartnerProgressClick: (PartnerProgressCardData) -> Unit,
    onLeaveParty: () -> Unit,
    onShareQr: (includeRejoinCode: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val tokenMissing = party.githubToken.isBlank()
    var showTokenEditor by remember(party.partyId, tokenMissing) { mutableStateOf(tokenMissing) }
    var tokenInput by remember(party.partyId) { mutableStateOf("") }
    var showTokenQrScanner by remember { mutableStateOf(false) }

    val inviteUri = remember(party) {
        if (tokenMissing) {
            null
        } else {
            PartyQrCodec.encodeInviteUri(
                PartyInvitePayload(
                    partyId = party.partyId,
                    partyName = party.partyName,
                    repoOwner = party.repoOwner,
                    repoName = party.repoName,
                    branch = party.branch,
                    token = party.githubToken,
                    sharedSources = party.sharedSources,
                ),
            )
        }
    }
    val qrBitmap = remember(inviteUri) {
        inviteUri?.let { uri -> runCatching { PartyQrCodec.renderQrBitmap(uri, 384) }.getOrNull() }
    }

    if (showTokenQrScanner) {
        CameraQrScannerDialog(
            title = "Scan Party QR to Restore Token",
            onQrDecoded = { scanned ->
                showTokenQrScanner = false
                tokenInput = scanned
                onUpdatePartyToken(scanned)
                showTokenEditor = false
            },
            onDismiss = { showTokenQrScanner = false },
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color(party.pinColorHex).copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(Color(party.pinColorHex)),
                )
                Text(
                    text = party.partyName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                )
            }
            Text(
                text = "Repo: ${party.repoOwner}/${party.repoName} (${party.branch})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "You: ${party.displayName} • $totalNoteCount notes across $syncedComicCount comic(s)",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = party.lastSyncedAtEpochMs?.let { "Last synced: ${fmt.format(Date(it))}" }
                    ?: "Syncs automatically when you open Komnibus or finish reading.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    // Missing/Rotate GitHub Token Card
    if (tokenMissing) {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "GitHub token missing on this device",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = "Paste your fine-grained GitHub token or scan your Party QR to finish connecting without leaving your party.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }

    if (showTokenEditor) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(
                1.dp,
                if (tokenMissing) MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                else MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (tokenMissing) "Finish Connecting Party" else "Update GitHub Token",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                OutlinedTextField(
                    value = tokenInput,
                    onValueChange = { tokenInput = it },
                    label = { Text("GitHub token or Party invite link") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = { showTokenQrScanner = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Scan QR", maxLines = 1)
                    }
                    Button(
                        enabled = !isBusy && tokenInput.isNotBlank(),
                        onClick = {
                            onUpdatePartyToken(tokenInput)
                            tokenInput = ""
                            if (!tokenMissing) showTokenEditor = false
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Save & Sync", maxLines = 1)
                    }
                }
            }
        }
    }

    // Rejoin Code Card
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = "YOUR PERSONAL REJOIN CODE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = party.rejoinCode,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                )
            }
            IconButton(
                onClick = {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("Komnibus Rejoin Code", party.rejoinCode))
                    Toast.makeText(context, "Copied ${party.rejoinCode}", Toast.LENGTH_SHORT).show()
                },
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy rejoin code")
            }
        }
    }

    // Live Partner Invite QR
    if (qrBitmap != null) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                color = Color.White,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Image(
                    bitmap = qrBitmap.asImageBitmap(),
                    contentDescription = "Party Invite QR Code",
                    modifier = Modifier
                        .size(176.dp)
                        .padding(8.dp),
                )
            }
            Text(
                text = "Partner can pick this QR screenshot or scan it to join your party (no GitHub account needed).",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            enabled = !isBusy && !tokenMissing,
            onClick = onSyncNow,
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (isBusy) "Syncing…" else "Sync Now", maxLines = 1)
        }
        OutlinedButton(
            enabled = !tokenMissing,
            onClick = { onShareQr(false) },
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Share QR", maxLines = 1)
        }
    }

    OutlinedButton(
        enabled = !tokenMissing,
        onClick = { onShareQr(true) },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("Save Personal Recovery QR")
    }

    if (!tokenMissing) {
        OutlinedButton(
            enabled = !isBusy,
            onClick = { showTokenEditor = !showTokenEditor },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(if (showTokenEditor) "Hide Token Editor" else "Update GitHub Token")
        }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        onPermissionResult(granted)
        if (granted) {
            onTogglePartyAlerts(true)
        } else {
            val activity = context as? android.app.Activity
            val permanentlyDenied = activity != null &&
                !androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            if (permanentlyDenied) {
                runCatching {
                    val intent = Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                    context.startActivity(intent)
                }
            }
        }
    }

    // In-app Party Activity / Alerts Inbox
    if (activityFeed.isNotEmpty()) {
        val unreadCount = activityFeed.count { !it.item.isRead }
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(12.dp),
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
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = if (unreadCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (unreadCount > 0) "Party Activity ($unreadCount new)" else "Recent Party Activity",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (unreadCount > 0) {
                        TextButton(onClick = onMarkAllActivityRead) {
                            Text("Mark all read", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                activityFeed.take(6).forEach { entry ->
                    val act = entry.item
                    Surface(
                        color = if (!act.isRead) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLowest
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onActivityClick(entry) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (!act.isRead) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 5.dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = act.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (!act.isRead) FontWeight.Bold else FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = formatRelativeTime(act.createdAtEpochMs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = act.body,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Upgraded Party Reading Progress & Roster Card
    if (rosterMembers.isNotEmpty() || allPartnerProgress.isNotEmpty()) {
        var showAllReading by remember(sharedPartnerProgress.isEmpty()) {
            mutableStateOf(sharedPartnerProgress.isEmpty())
        }
        val visibleProgress = if (showAllReading) allPartnerProgress else sharedPartnerProgress

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Party Progress & Roster (${rosterMembers.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                if (rosterMembers.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rosterMembers.forEach { member ->
                            Surface(
                                color = Color(member.pinColorHex).copy(alpha = 0.14f),
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, Color(member.pinColorHex).copy(alpha = 0.45f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(Color(member.pinColorHex)),
                                    )
                                    Text(
                                        text = member.displayName + if (member.isMe) " (You)" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
                if (allPartnerProgress.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !showAllReading,
                            onClick = { showAllReading = false },
                            label = { Text("Library & Started (${sharedPartnerProgress.size})", maxLines = 1) },
                        )
                        FilterChip(
                            selected = showAllReading,
                            onClick = { showAllReading = true },
                            label = { Text("All Reading (${allPartnerProgress.size})", maxLines = 1) },
                        )
                    }
                }
                if (visibleProgress.isEmpty()) {
                    Text(
                        text = if (!showAllReading && allPartnerProgress.isNotEmpty()) {
                            "No overlapping series in your library yet — switch to \"All Reading\" to see what they've read."
                        } else {
                            "No partner reading progress synced yet. Progress uploads automatically when you read or close an issue."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    visibleProgress.forEach { card ->
                        val p = card.progress
                        val latest = p.latestIssue
                        val progressFraction = when {
                            latest.isRead -> 1f
                            latest.totalPages > 0 -> ((latest.maxPageRead + 1f) / latest.totalPages).coerceIn(0f, 1f)
                            else -> 0f
                        }
                        val statusText = if (latest.isRead) {
                            "${latest.issueLabel} • Finished"
                        } else if (latest.totalPages > 0) {
                            "${latest.issueLabel} • p.${latest.maxPageRead + 1}/${latest.totalPages}"
                        } else {
                            "${latest.issueLabel} • p.${latest.maxPageRead + 1}"
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(p.pinColorHex).copy(alpha = 0.25f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPartnerProgressClick(card) },
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(Color(p.pinColorHex)),
                                        )
                                        Text(
                                            text = p.displayName,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(p.pinColorHex),
                                            maxLines = 1,
                                        )
                                    }
                                    Text(
                                        text = formatRelativeTime(p.lastUpdatedEpochMs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = p.seriesTitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = buildString {
                                        append(statusText)
                                        if (p.completedIssueCount > 0) {
                                            append(" • ${p.completedIssueCount} finished")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (progressFraction > 0f) {
                                    LinearProgressIndicator(
                                        progress = { progressFraction },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(999.dp)),
                                        color = Color(p.pinColorHex),
                                        trackColor = Color(p.pinColorHex).copy(alpha = 0.16f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Spoiler-free partner read-ahead & note notifications
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Read-Ahead & Note Alerts",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Spoiler-free alerts for new sticky notes, replies, reactions, and read-ahead.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = partyAlertsEnabled,
                    onCheckedChange = { enable ->
                        if (enable && !hasNotificationPermission) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            onTogglePartyAlerts(enable)
                        }
                    },
                )
            }
            if (partyAlertsEnabled && !hasNotificationPermission) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Android notification permission is currently off — system alerts won't appear until allowed.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Button(
                            onClick = { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Allow System Notifications", maxLines = 1)
                        }
                    }
                }
            }
            if (partyAlertsEnabled && hasNotificationPermission) {
                TextButton(onClick = onSendTestAlert) {
                    Text("Send Test Alert", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        TextButton(onClick = onLeaveParty) {
            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
            Spacer(modifier = Modifier.width(6.dp))
            Text("Disconnect Party (notes stay local)", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun NoteColorPickerRow(
    selectedColor: Long,
    onSelect: (Long) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Pin color:",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
        )
        NoteColorPalette.all.forEach { (_, hex) ->
            val selected = hex == selectedColor
            Box(
                modifier = Modifier
                    .size(if (selected) 30.dp else 24.dp)
                    .clip(CircleShape)
                    .background(Color(hex))
                    .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.7f),
                        shape = CircleShape,
                    )
                    .clickable { onSelect(hex) },
            )
        }
    }
}

internal fun formatRelativeTime(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    val diffMs = (System.currentTimeMillis() - epochMs).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    val hours = diffMs / 3_600_000L
    val days = diffMs / 86_400_000L
    return when {
        mins < 1L -> "Just now"
        mins < 60L -> "${mins}m ago"
        hours < 24L -> "${hours}h ago"
        days < 14L -> "${days}d ago"
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(epochMs))
    }
}

private fun shareQrBitmap(
    context: Context,
    uri: String,
    fileName: String,
    title: String,
) {
    runCatching {
        val bmp = PartyQrCodec.renderQrBitmap(uri, 512)
        val dir = File(context.cacheDir, "backups").apply { mkdirs() }
        val file = File(dir, fileName)
        FileOutputStream(file).use { out ->
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
        val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_TEXT, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(sendIntent, title))
    }.onFailure { err ->
        Toast.makeText(context, "Could not share QR: ${err.message}", Toast.LENGTH_SHORT).show()
    }
}
