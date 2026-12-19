package app.komibus.feature.extensions

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.komibus.core.database.dao.SubscribedRepoDao
import app.komibus.core.database.entity.toDomain
import app.komibus.core.database.entity.toEntity
import app.komibus.core.model.RepoKind
import app.komibus.core.model.SubscribedRepo
import app.komibus.core.ui.components.KomibusEmptyStateCard
import app.komibus.core.ui.components.SectionHeader
import app.komibus.engine.sync.KomibusSyncManager
import app.komibus.engine.sync.WebDavConfig
import app.komibus.source.api.ComicSource
import app.komibus.source.api.ExtensionPackage
import app.komibus.source.api.SourceRegistry
import app.komibus.source.api.WorkStub
import app.komibus.source.local.LocalSourceDriver
import app.komibus.source.mihon.MihonSourceDriver
import app.komibus.source.mihon.UntrustedMihonApk
import app.komibus.source.quickjs.QuickJsSourceDriver
import app.komibus.source.selfhosted.SelfHostedKind
import app.komibus.source.selfhosted.SelfHostedSourceDriver
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class ExtensionsUiState(
    val repos: List<SubscribedRepo> = emptyList(),
    val sources: List<ComicSource> = emptyList(),
    val untrustedMihonApks: List<UntrustedMihonApk> = emptyList(),
    val availableMihonApks: List<ExtensionPackage> = emptyList(),
    val availableQuickJsPlugins: List<ExtensionPackage> = emptyList(),
    val isRefreshing: Boolean = false,
)

data class BrowseCatalogState(
    val source: ComicSource? = null,
    val isLoading: Boolean = false,
    val items: List<WorkStub> = emptyList(),
    val error: String? = null,
)

@HiltViewModel
class ExtensionsViewModel @Inject constructor(
    private val repoDao: SubscribedRepoDao,
    private val localSourceDriver: LocalSourceDriver,
    private val selfHostedSourceDriver: SelfHostedSourceDriver,
    private val mihonSourceDriver: MihonSourceDriver,
    private val quickJsSourceDriver: QuickJsSourceDriver,
    private val sourceRegistry: SourceRegistry,
    private val syncManager: KomibusSyncManager,
) : ViewModel() {

    private val isRefreshing = MutableStateFlow(false)
    private val _syncMessage = MutableStateFlow<String?>(null)
    val syncMessage: StateFlow<String?> = _syncMessage.asStateFlow()
    val webDavConfig: StateFlow<WebDavConfig> = syncManager.webDavConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WebDavConfig())

    val uiState: StateFlow<ExtensionsUiState> = combine(
        repoDao.observeAll(),
        sourceRegistry.sources,
        combine(mihonSourceDriver.untrustedApks, mihonSourceDriver.availableExtensions) { u, a -> u to a },
        quickJsSourceDriver.availableExtensions,
        isRefreshing,
    ) { repos, sources, (untrusted, availableMihon), availableJs, refreshing ->
        ExtensionsUiState(
            repos = repos.map { it.toDomain() },
            sources = sources,
            untrustedMihonApks = untrusted,
            availableMihonApks = availableMihon,
            availableQuickJsPlugins = availableJs,
            isRefreshing = refreshing,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExtensionsUiState())

    private val _browseState = MutableStateFlow(BrowseCatalogState())
    val browseState: StateFlow<BrowseCatalogState> = _browseState.asStateFlow()

    fun refreshAll() {
        viewModelScope.launch {
            isRefreshing.value = true
            runCatching {
                mihonSourceDriver.scanInstalledApks()
                sourceRegistry.refreshAllRepos()
            }
            isRefreshing.value = false
        }
    }

    fun trustMihonApk(apk: UntrustedMihonApk) {
        viewModelScope.launch {
            mihonSourceDriver.trustApk(apk.packageName, apk.signatureSha256)
        }
    }

    fun installQuickJsPlugin(pkg: ExtensionPackage) {
        viewModelScope.launch {
            quickJsSourceDriver.installExtension(pkg)
        }
    }

    fun installMihonApk(pkg: ExtensionPackage) {
        viewModelScope.launch {
            mihonSourceDriver.installExtension(pkg)
                .onFailure { _syncMessage.value = "Mihon APK install failed: ${it.message}" }
        }
    }

    fun addLocalFolder(uri: Uri) {
        viewModelScope.launch {
            localSourceDriver.addSafFolder(uri, label = null)
        }
    }

    fun addSelfHostedServer(
        name: String,
        kind: SelfHostedKind,
        baseUrl: String,
        username: String,
        passwordOrApiKey: String,
    ) {
        viewModelScope.launch {
            selfHostedSourceDriver.addServer(name, kind, baseUrl, username, passwordOrApiKey)
        }
    }

    fun browseSource(source: ComicSource) {
        _browseState.value = BrowseCatalogState(source = source, isLoading = true)
        viewModelScope.launch {
            runCatching { source.getPopular(page = 1).items }
                .onSuccess { works ->
                    _browseState.value = BrowseCatalogState(source = source, isLoading = false, items = works)
                }
                .onFailure { err ->
                    _browseState.value = BrowseCatalogState(
                        source = source,
                        isLoading = false,
                        error = err.message ?: "Failed to load catalog",
                    )
                }
        }
    }

    fun dismissBrowse() {
        _browseState.value = BrowseCatalogState()
    }

    fun addRepo(kind: RepoKind, name: String, url: String) {
        val trimmedUrl = url.trim()
        if (trimmedUrl.isEmpty()) return
        val displayName = name.trim().ifEmpty { trimmedUrl }
        viewModelScope.launch {
            repoDao.upsert(
                SubscribedRepo(
                    id = UUID.randomUUID().toString(),
                    kind = kind,
                    name = displayName,
                    indexUrl = trimmedUrl,
                    enabled = true,
                ).toEntity(),
            )
            refreshAll()
        }
    }

    fun removeRepo(repoId: String) {
        viewModelScope.launch {
            repoDao.delete(repoId)
        }
    }

    fun exportSnapshot(uri: Uri) {
        viewModelScope.launch {
            syncManager.exportSnapshotToUri(uri)
                .onSuccess { _syncMessage.value = "Exported ${it.worksCount} works, ${it.entriesCount} entries, ${it.guidesCount} guides." }
                .onFailure { _syncMessage.value = "Export failed: ${it.message}" }
        }
    }

    fun importSnapshot(uri: Uri) {
        viewModelScope.launch {
            syncManager.importSnapshotFromUri(uri)
                .onSuccess { _syncMessage.value = "Merged snapshot (${it.worksCount} works, ${it.entriesCount} entries)." }
                .onFailure { _syncMessage.value = "Import failed: ${it.message}" }
        }
    }

    fun importMihonBackup(uri: Uri) {
        viewModelScope.launch {
            syncManager.importMihonBackupFromUri(uri)
                .onSuccess { _syncMessage.value = "Imported Mihon backup: ${it.worksCount} series, ${it.entriesCount} chapters." }
                .onFailure { _syncMessage.value = "Mihon import failed: ${it.message}" }
        }
    }

    fun saveAndSyncWebDav(endpoint: String, username: String, password: String) {
        viewModelScope.launch {
            syncManager.saveWebDavConfig(WebDavConfig(endpoint.trim(), username.trim(), password))
            _syncMessage.value = "Syncing with WebDAV..."
            syncManager.syncWithWebDav()
                .onSuccess { _syncMessage.value = "WebDAV sync complete (${it.worksCount} works, ${it.entriesCount} entries)." }
                .onFailure { _syncMessage.value = "WebDAV sync failed: ${it.message}" }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtensionsScreen(
    onOpenWorkDetail: (sourceId: String, workKey: String) -> Unit = { _, _ -> },
    onOpenSourceBrowse: (sourceId: String) -> Unit = {},
    viewModel: ExtensionsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val browseState by viewModel.browseState.collectAsStateWithLifecycle()
    val syncMessage by viewModel.syncMessage.collectAsStateWithLifecycle()
    val webDavConfig by viewModel.webDavConfig.collectAsStateWithLifecycle()

    var showAddRepoDialog by remember { mutableStateOf(false) }
    var showAddServerDialog by remember { mutableStateOf(false) }
    var showSyncSheet by remember { mutableStateOf(false) }

    val exportSnapshotLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> if (uri != null) viewModel.exportSnapshot(uri) }

    val importSnapshotLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) viewModel.importSnapshot(uri) }

    val importTachibkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) viewModel.importMihonBackup(uri) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            viewModel.addLocalFolder(treeUri)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sources & Repos", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { showSyncSheet = true }) {
                        Icon(Icons.Rounded.CloudSync, contentDescription = "Sync and Backups")
                    }
                    IconButton(onClick = viewModel::refreshAll, enabled = !state.isRefreshing) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Sync repositories")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddRepoDialog = true }) {
                Icon(Icons.Rounded.Add, contentDescription = "Add Repo URL")
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = { folderPicker.launch(null) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Folder")
                    }
                    FilledTonalButton(
                        onClick = { showAddServerDialog = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Cloud, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Komga / OPDS")
                    }
                }
            }

            item {
                SectionHeader(title = "Active Sources (${state.sources.size})")
            }

            items(state.sources, key = { it.id }) { source ->
                ListItem(
                    modifier = Modifier.clickable { onOpenSourceBrowse(source.id) },
                    leadingContent = {
                        Icon(
                            imageVector = when (source.driverId) {
                                LocalSourceDriver.DRIVER_ID -> Icons.Rounded.Folder
                                SelfHostedSourceDriver.DRIVER_ID -> Icons.Rounded.Cloud
                                else -> Icons.Rounded.Extension
                            },
                            contentDescription = null,
                        )
                    },
                    headlineContent = { Text(source.name, fontWeight = FontWeight.SemiBold) },
                    supportingContent = { Text("${source.driverId.uppercase()} • Tap to browse catalog") },
                    trailingContent = {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = "Browse")
                    },
                )
            }

            if (state.untrustedMihonApks.isNotEmpty()) {
                item {
                    SectionHeader(title = "Pending Mihon Extension APKs (${state.untrustedMihonApks.size})")
                }
                items(state.untrustedMihonApks, key = { it.packageName }) { apk ->
                    ListItem(
                        leadingContent = { Icon(Icons.Rounded.VerifiedUser, contentDescription = null) },
                        headlineContent = { Text(apk.label, fontWeight = FontWeight.SemiBold) },
                        supportingContent = { Text("${apk.packageName} • SHA-256: ${apk.signatureSha256.take(12)}…") },
                        trailingContent = {
                            FilledTonalButton(onClick = { viewModel.trustMihonApk(apk) }) {
                                Text("Trust")
                            }
                        },
                    )
                }
            }

            if (state.availableQuickJsPlugins.isNotEmpty()) {
                item {
                    SectionHeader(title = "Available QuickJS Plugins (${state.availableQuickJsPlugins.size})")
                }
                items(state.availableQuickJsPlugins, key = { it.id }) { pkg ->
                    ListItem(
                        headlineContent = { Text(pkg.name, fontWeight = FontWeight.SemiBold) },
                        supportingContent = { Text("v${pkg.versionName} • ${pkg.languages.joinToString(", ")}") },
                        trailingContent = {
                            IconButton(onClick = { viewModel.installQuickJsPlugin(pkg) }) {
                                Icon(Icons.Rounded.Download, contentDescription = "Install QuickJS plugin")
                            }
                        },
                    )
                }
            }

            if (state.availableMihonApks.isNotEmpty()) {
                item {
                    SectionHeader(title = "Available Mihon APK Extensions (${state.availableMihonApks.size})")
                }
                items(state.availableMihonApks.take(40), key = { it.id }) { pkg ->
                    ListItem(
                        headlineContent = { Text(pkg.name, fontWeight = FontWeight.SemiBold) },
                        supportingContent = { Text("v${pkg.versionName} • ${pkg.languages.joinToString(", ")}") },
                        trailingContent = {
                            IconButton(onClick = { viewModel.installMihonApk(pkg) }) {
                                Icon(Icons.Rounded.Download, contentDescription = "Download and install Mihon APK")
                            }
                        },
                    )
                }
            }

            item {
                SectionHeader(title = "Subscribed Open Repositories")
                if (state.repos.isEmpty()) {
                    KomibusEmptyStateCard(
                        icon = Icons.Rounded.Hub,
                        title = "No repositories added yet",
                        description = "Add Mihon APK repos, QuickJS plugin repos, Community Metadata & Calendar feeds, or Reading Guide packs using the + button.",
                        ctaLabel = "Add Repository URL",
                        onCtaClick = { showAddRepoDialog = true },
                    )
                }
            }

            items(state.repos, key = { it.id }) { repo ->
                ListItem(
                    headlineContent = { Text(repo.name) },
                    supportingContent = { Text("${repo.kind.label()} • ${repo.indexUrl}") },
                    trailingContent = {
                        IconButton(onClick = { viewModel.removeRepo(repo.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove repo")
                        }
                    },
                )
            }
        }
    }

    if (browseState.source != null) {
        ModalBottomSheet(onDismissRequest = viewModel::dismissBrowse) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = browseState.source?.name.orEmpty(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                when {
                    browseState.isLoading -> {
                        CircularProgressIndicator(modifier = Modifier.padding(24.dp))
                    }
                    browseState.error != null -> {
                        Text(
                            text = browseState.error.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(bottom = 24.dp),
                        )
                    }
                    browseState.items.isEmpty() -> {
                        Text(
                            text = "No comics found in this source yet. Drop .cbz or .pdf files into the folder or verify server credentials.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 24.dp),
                        )
                    }
                    else -> {
                        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                            items(browseState.items, key = { it.sourceKey }) { stub ->
                                ListItem(
                                    modifier = Modifier.clickable {
                                        viewModel.dismissBrowse()
                                        onOpenWorkDetail(stub.sourceId, stub.sourceKey)
                                    },
                                    headlineContent = { Text(stub.title) },
                                    trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddServerDialog) {
        AddSelfHostedServerDialog(
            onDismiss = { showAddServerDialog = false },
            onConfirm = { name, kind, url, user, pass ->
                viewModel.addSelfHostedServer(name, kind, url, user, pass)
                showAddServerDialog = false
            },
        )
    }

    if (showSyncSheet) {
        var webDavUrl by remember(webDavConfig) { mutableStateOf(webDavConfig.endpointUrl) }
        var webDavUser by remember(webDavConfig) { mutableStateOf(webDavConfig.username) }
        var webDavPass by remember(webDavConfig) { mutableStateOf(webDavConfig.password) }

        ModalBottomSheet(onDismissRequest = { showSyncSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Sync, Backups & Migration", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (syncMessage != null) {
                    Text(
                        text = syncMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                FilledTonalButton(
                    onClick = { importTachibkLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Import Mihon / Tachiyomi Backup (.tachibk)")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = { exportSnapshotLauncher.launch("komibus_backup.json") },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Export Snapshot")
                    }
                    FilledTonalButton(
                        onClick = { importSnapshotLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Import Snapshot")
                    }
                }
                Text(
                    text = "BYO WebDAV / Nextcloud Sync",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 6.dp),
                )
                OutlinedTextField(
                    value = webDavUrl,
                    onValueChange = { webDavUrl = it },
                    label = { Text("WebDAV Folder URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = webDavUser,
                    onValueChange = { webDavUser = it },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = webDavPass,
                    onValueChange = { webDavPass = it },
                    label = { Text("Password / App Token") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FilledTonalButton(
                    enabled = webDavUrl.isNotBlank(),
                    onClick = { viewModel.saveAndSyncWebDav(webDavUrl, webDavUser, webDavPass) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp),
                ) {
                    Text("Save & Sync Now (Max-Progress Merge)")
                }
            }
        }
    }

    if (showAddRepoDialog) {
        AddRepoDialog(
            onDismiss = { showAddRepoDialog = false },
            onConfirm = { kind, name, url ->
                viewModel.addRepo(kind, name, url)
                showAddRepoDialog = false
            },
        )
    }
}

private fun RepoKind.label(): String = when (this) {
    RepoKind.MIHON_EXTENSIONS -> "Mihon APK Repo"
    RepoKind.QUICKJS_EXTENSIONS -> "QuickJS Plugin Repo"
    RepoKind.COMMUNITY_METADATA -> "Metadata & Calendar Repo"
    RepoKind.READING_GUIDES -> "Reading Guides Repo"
}

@Composable
private fun AddSelfHostedServerDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, SelfHostedKind, String, String, String) -> Unit,
) {
    var kind by remember { mutableStateOf(SelfHostedKind.KOMGA) }
    var name by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Connect Self-Hosted Server") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = kind == SelfHostedKind.KOMGA,
                        onClick = { kind = SelfHostedKind.KOMGA },
                        label = { Text("Komga") },
                    )
                    FilterChip(
                        selected = kind == SelfHostedKind.OPDS,
                        onClick = { kind = SelfHostedKind.OPDS },
                        label = { Text("OPDS / Kavita") },
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Server Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL (http://... or https://...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username (leave blank for Komga API Key)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = secret,
                    onValueChange = { secret = it },
                    label = { Text("Password or API Key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = baseUrl.isNotBlank(),
                onClick = { onConfirm(name, kind, baseUrl, username, secret) },
            ) {
                Text("Connect")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun AddRepoDialog(
    onDismiss: () -> Unit,
    onConfirm: (RepoKind, String, String) -> Unit,
) {
    var selectedKind by remember { mutableStateOf(RepoKind.QUICKJS_EXTENSIONS) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Open Repository") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RepoKind.entries.forEach { kind ->
                    FilterChip(
                        selected = selectedKind == kind,
                        onClick = { selectedKind = kind },
                        label = { Text(kind.label()) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Repository Index URL (https://...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = url.isNotBlank(),
                onClick = { onConfirm(selectedKind, name, url) },
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
