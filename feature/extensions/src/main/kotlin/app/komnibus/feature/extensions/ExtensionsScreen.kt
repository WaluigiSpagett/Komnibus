package app.komnibus.feature.extensions

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.core.content.FileProvider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.komnibus.core.database.dao.SubscribedRepoDao
import app.komnibus.core.database.entity.toDomain
import app.komnibus.core.database.entity.toEntity
import app.komnibus.core.model.RepoKind
import app.komnibus.core.model.SubscribedRepo
import app.komnibus.core.ui.components.ComicPaperBackdrop
import app.komnibus.core.ui.components.HalftoneDotBackdrop
import app.komnibus.core.ui.components.HalftoneFadeDirection
import app.komnibus.core.ui.components.KomnibusEmptyStateCard
import app.komnibus.core.ui.components.KomnibusPageTitleBadge
import app.komnibus.core.ui.components.SectionHeader
import app.komnibus.engine.sync.GoogleDriveConfig
import app.komnibus.engine.sync.KomnibusSyncManager
import app.komnibus.engine.sync.WebDavConfig
import app.komnibus.source.api.ComicSource
import app.komnibus.source.api.ExtensionPackage
import app.komnibus.source.api.SourceRegistry
import app.komnibus.source.local.LocalSourceDriver
import app.komnibus.source.mihon.MihonSourceDriver
import app.komnibus.source.mihon.UntrustedMihonApk
import app.komnibus.source.quickjs.QuickJsSourceDriver
import app.komnibus.source.selfhosted.SelfHostedKind
import app.komnibus.source.selfhosted.SelfHostedSourceDriver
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

@HiltViewModel
class ExtensionsViewModel @Inject constructor(
    private val repoDao: SubscribedRepoDao,
    private val localSourceDriver: LocalSourceDriver,
    private val selfHostedSourceDriver: SelfHostedSourceDriver,
    private val mihonSourceDriver: MihonSourceDriver,
    private val quickJsSourceDriver: QuickJsSourceDriver,
    private val sourceRegistry: SourceRegistry,
    private val syncManager: KomnibusSyncManager,
) : ViewModel() {

    private val isRefreshing = MutableStateFlow(false)
    private val _syncMessage = MutableStateFlow<String?>(null)
    val syncMessage: StateFlow<String?> = _syncMessage.asStateFlow()
    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()
    private val _isSyncBusy = MutableStateFlow(false)
    val isSyncBusy: StateFlow<Boolean> = _isSyncBusy.asStateFlow()
    val webDavConfig: StateFlow<WebDavConfig> = syncManager.webDavConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WebDavConfig())
    val googleDriveConfig: StateFlow<GoogleDriveConfig> = syncManager.googleDriveConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GoogleDriveConfig())
    val mihonRepoError: StateFlow<String?> = mihonSourceDriver.lastRepoError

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

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun refreshAll() {
        viewModelScope.launch {
            isRefreshing.value = true
            runCatching {
                mihonSourceDriver.scanInstalledApks()
                sourceRegistry.refreshAllRepos()
            }.onFailure { err ->
                _snackbarMessage.value = "Refresh failed: ${err.message}"
            }
            isRefreshing.value = false
        }
    }

    fun rescanInstalledApks() {
        viewModelScope.launch {
            runCatching { mihonSourceDriver.scanInstalledApks() }
        }
    }

    fun trustMihonApk(apk: UntrustedMihonApk) {
        viewModelScope.launch {
            mihonSourceDriver.trustApk(apk.packageName, apk.signatureSha256)
            _snackbarMessage.value = "Trusted ${apk.label}"
        }
    }

    fun trustAllMihonApks() {
        viewModelScope.launch {
            val pending = mihonSourceDriver.untrustedApks.value
            for (apk in pending) {
                mihonSourceDriver.trustApk(apk.packageName, apk.signatureSha256)
            }
            if (pending.isNotEmpty()) {
                _snackbarMessage.value = "Trusted ${pending.size} Mihon extension(s)"
            }
        }
    }

    fun installQuickJsPlugin(pkg: ExtensionPackage) {
        viewModelScope.launch {
            quickJsSourceDriver.installExtension(pkg)
                .onSuccess { _snackbarMessage.value = "Installed ${pkg.name}" }
                .onFailure { _snackbarMessage.value = "Install failed: ${it.message}" }
        }
    }

    fun installMihonApk(pkg: ExtensionPackage) {
        viewModelScope.launch {
            _snackbarMessage.value = "Downloading ${pkg.name}..."
            mihonSourceDriver.installExtension(pkg)
                .onFailure { _snackbarMessage.value = "Mihon APK install failed: ${it.message}" }
        }
    }

    fun canRemoveSource(source: ComicSource): Boolean = when (source.driverId) {
        LocalSourceDriver.DRIVER_ID -> source.id != "local:default"
        SelfHostedSourceDriver.DRIVER_ID, QuickJsSourceDriver.DRIVER_ID, MihonSourceDriver.DRIVER_ID -> true
        else -> false
    }

    fun getMihonPackageName(source: ComicSource): String? =
        mihonSourceDriver.getPackageNameForSource(source.id)

    fun hideMihonSource(source: ComicSource) {
        viewModelScope.launch {
            if (mihonSourceDriver.revokeTrustForSource(source.id)) {
                _snackbarMessage.value = "Hidden ${source.name} from Active Sources"
            } else {
                _snackbarMessage.value = "Unable to hide ${source.name}"
            }
        }
    }

    fun uninstallMihonSource(source: ComicSource) {
        viewModelScope.launch {
            mihonSourceDriver.uninstallSourceApk(source.id)
                .onSuccess { _snackbarMessage.value = "Launching uninstall for ${source.name}" }
                .onFailure { err -> _snackbarMessage.value = "Uninstall failed: ${err.message}" }
        }
    }

    fun removeSource(source: ComicSource) {
        viewModelScope.launch {
            runCatching {
                when (source.driverId) {
                    LocalSourceDriver.DRIVER_ID -> localSourceDriver.removeFolder(source.id.removePrefix("local:"))
                    SelfHostedSourceDriver.DRIVER_ID -> selfHostedSourceDriver.removeServer(source.id.substringAfterLast(":"))
                    QuickJsSourceDriver.DRIVER_ID -> quickJsSourceDriver.uninstallExtension(source.id).getOrThrow()
                    MihonSourceDriver.DRIVER_ID -> mihonSourceDriver.uninstallSourceApk(source.id).getOrThrow()
                }
            }.onSuccess {
                _snackbarMessage.value = "Removed ${source.name}"
            }.onFailure { err ->
                _snackbarMessage.value = "Unable to remove ${source.name}: ${err.message}"
            }
        }
    }

    fun addLocalFolder(uri: Uri) {
        viewModelScope.launch {
            runCatching { localSourceDriver.addSafFolder(uri, label = null) }
                .onSuccess { _snackbarMessage.value = "Added local comic folder" }
                .onFailure { _snackbarMessage.value = "Failed to add folder: ${it.message}" }
        }
    }

    fun addSelfHostedServer(
        name: String,
        kind: SelfHostedKind,
        baseUrl: String,
        username: String,
        passwordOrApiKey: String,
    ) {
        val cleanUrl = baseUrl.trim()
        if (!cleanUrl.startsWith("http://", ignoreCase = true) && !cleanUrl.startsWith("https://", ignoreCase = true)) {
            _snackbarMessage.value = "Server URL must start with http:// or https://"
            return
        }
        viewModelScope.launch {
            selfHostedSourceDriver.addServer(name, kind, cleanUrl, username, passwordOrApiKey)
            _snackbarMessage.value = "Connected ${name.trim().ifEmpty { cleanUrl }}"
        }
    }

    fun addRepo(kind: RepoKind, name: String, url: String) {
        val trimmedUrl = url.trim()
        if (!trimmedUrl.startsWith("http://", ignoreCase = true) && !trimmedUrl.startsWith("https://", ignoreCase = true)) {
            _snackbarMessage.value = "Repository URL must start with http:// or https://"
            return
        }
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
            _snackbarMessage.value = "Added $displayName — syncing..."
            refreshAll()
        }
    }

    fun removeRepo(repoId: String) {
        viewModelScope.launch {
            repoDao.delete(repoId)
            _snackbarMessage.value = "Removed repository"
            refreshAll()
        }
    }

    fun exportSnapshot(uri: Uri) {
        viewModelScope.launch {
            _isSyncBusy.value = true
            syncManager.exportSnapshotToUri(uri)
                .onSuccess { _syncMessage.value = "Exported ${it.worksCount} works, ${it.entriesCount} entries, ${it.guidesCount} guides." }
                .onFailure { _syncMessage.value = "Export failed: ${it.message}" }
            _isSyncBusy.value = false
        }
    }

    fun importSnapshot(uri: Uri) {
        viewModelScope.launch {
            _isSyncBusy.value = true
            syncManager.importSnapshotFromUri(uri)
                .onSuccess { _syncMessage.value = "Merged snapshot (${it.worksCount} works, ${it.entriesCount} entries)." }
                .onFailure { _syncMessage.value = "Import failed: ${it.message}" }
            _isSyncBusy.value = false
        }
    }

    fun importMihonBackup(uri: Uri) {
        viewModelScope.launch {
            _isSyncBusy.value = true
            syncManager.importMihonBackupFromUri(uri)
                .onSuccess {
                    val repoPart = if (it.reposCount > 0) ", ${it.reposCount} extension repos" else ""
                    _syncMessage.value = "Imported Tachiyomi/Mihon backup: ${it.worksCount} series, ${it.entriesCount} chapters$repoPart."
                    refreshAll()
                }
                .onFailure { _syncMessage.value = "Mihon import failed: ${it.message}" }
            _isSyncBusy.value = false
        }
    }

    fun exportMihonBackup(uri: Uri) {
        viewModelScope.launch {
            _isSyncBusy.value = true
            syncManager.exportMihonBackupToUri(uri)
                .onSuccess { _syncMessage.value = "Exported .tachibk backup (${it.worksCount} series, ${it.entriesCount} chapters)." }
                .onFailure { _syncMessage.value = ".tachibk export failed: ${it.message}" }
            _isSyncBusy.value = false
        }
    }

    fun prepareSaveToGoogleDrive(onFileReady: (java.io.File) -> Unit) {
        viewModelScope.launch {
            _isSyncBusy.value = true
            syncManager.prepareShareableTachibkFile()
                .onSuccess { file ->
                    _syncMessage.value = "Prepared ${file.name} — choose Google Drive to save."
                    onFileReady(file)
                }
                .onFailure { _syncMessage.value = "Failed to prepare backup: ${it.message}" }
            _isSyncBusy.value = false
        }
    }

    fun updateDailyBackup(
        dailyEnabled: Boolean? = null,
        includeTachibk: Boolean? = null,
        includeKomnibusJson: Boolean? = null,
        retentionCount: Int? = null,
        localSafFolderUri: String? = null,
        clientId: String? = null,
    ) {
        viewModelScope.launch {
            syncManager.updateDailyBackupSettings(
                dailyEnabled = dailyEnabled,
                includeTachibk = includeTachibk,
                includeKomnibusJson = includeKomnibusJson,
                retentionCount = retentionCount,
                localSafFolderUri = localSafFolderUri,
                clientId = clientId,
            )
        }
    }

    fun runDailyBackupNow() {
        viewModelScope.launch {
            _isSyncBusy.value = true
            _syncMessage.value = "Running backup..."
            syncManager.runDailyBackupNow()
                .onSuccess { res -> _syncMessage.value = res.summaryMessage() }
                .onFailure { _syncMessage.value = "Backup failed: ${it.message}" }
            _isSyncBusy.value = false
        }
    }

    fun saveAndSyncWebDav(endpoint: String, username: String, password: String) {
        viewModelScope.launch {
            _isSyncBusy.value = true
            syncManager.saveWebDavConfig(WebDavConfig(endpoint.trim(), username.trim(), password))
            _syncMessage.value = "Syncing with WebDAV..."
            syncManager.syncWithWebDav()
                .onSuccess { _syncMessage.value = "WebDAV sync complete (${it.worksCount} works, ${it.entriesCount} entries)." }
                .onFailure { _syncMessage.value = "WebDAV sync failed: ${it.message}" }
            _isSyncBusy.value = false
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
    val syncMessage by viewModel.syncMessage.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val isSyncBusy by viewModel.isSyncBusy.collectAsStateWithLifecycle()
    val webDavConfig by viewModel.webDavConfig.collectAsStateWithLifecycle()
    val driveConfig by viewModel.googleDriveConfig.collectAsStateWithLifecycle()
    val mihonRepoError by viewModel.mihonRepoError.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbar()
    }

    var showAddRepoDialog by remember { mutableStateOf(false) }
    var showAddServerDialog by remember { mutableStateOf(false) }
    var showSyncSheet by remember { mutableStateOf(false) }
    var pendingRemoveSource by remember { mutableStateOf<ComicSource?>(null) }
    var extensionSearchQuery by remember { mutableStateOf("") }
    var englishOnlyExtensions by remember { mutableStateOf(true) }
    var hideNsfwExtensions by remember { mutableStateOf(true) }
    var englishOnlyActiveSources by remember { mutableStateOf(true) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.rescanInstalledApks()
    }

    val exportSnapshotLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> if (uri != null) viewModel.exportSnapshot(uri) }

    val exportTachibkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri -> if (uri != null) viewModel.exportMihonBackup(uri) }

    val importSnapshotLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) viewModel.importSnapshot(uri) }

    val importTachibkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) viewModel.importMihonBackup(uri) }

    val backupFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            viewModel.updateDailyBackup(dailyEnabled = true, localSafFolderUri = treeUri.toString())
        }
    }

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
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = { KomnibusPageTitleBadge(title = "Sources", tag = "HUB") },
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
            FloatingActionButton(
                onClick = { showAddRepoDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add Repo URL")
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            ComicPaperBackdrop(topHeightDp = 200f)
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
                        Text("Add Folder", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalButton(
                        onClick = { showAddServerDialog = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Cloud, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Komga / OPDS", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            if (mihonRepoError != null) {
                item {
                    Text(
                        text = mihonRepoError.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }

            if (state.untrustedMihonApks.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Pending Extensions (${state.untrustedMihonApks.size})",
                        actionLabel = if (state.untrustedMihonApks.size > 1) "Trust All" else null,
                        onActionClick = if (state.untrustedMihonApks.size > 1) viewModel::trustAllMihonApks else null,
                    )
                }
                items(state.untrustedMihonApks, key = { it.packageName }) { apk ->
                    ListItem(
                        leadingContent = { Icon(Icons.Rounded.VerifiedUser, contentDescription = null) },
                        headlineContent = {
                            Text(apk.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        supportingContent = {
                            Text(
                                text = "${apk.packageName} • SHA-256: ${apk.signatureSha256.take(12)}…",
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = {
                            FilledTonalButton(onClick = { viewModel.trustMihonApk(apk) }) {
                                Text("Trust", maxLines = 1, softWrap = false)
                            }
                        },
                    )
                }
            }

            val visibleActiveSources = if (englishOnlyActiveSources && state.sources.size > 8) {
                state.sources.filter {
                    it.language.equals("en", ignoreCase = true) ||
                        it.language.equals("all", ignoreCase = true) ||
                        it.driverId != MihonSourceDriver.DRIVER_ID
                }
            } else {
                state.sources
            }

            item {
                SectionHeader(title = "Active Sources (${visibleActiveSources.size})")
                if (state.sources.size > 8) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            FilterChip(
                                selected = englishOnlyActiveSources,
                                onClick = { englishOnlyActiveSources = true },
                                label = { Text("English & All") },
                            )
                        }
                        item {
                            FilterChip(
                                selected = !englishOnlyActiveSources,
                                onClick = { englishOnlyActiveSources = false },
                                label = { Text("All Languages (${state.sources.size})") },
                            )
                        }
                    }
                }
            }

            items(visibleActiveSources, key = { it.id }) { source ->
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
                    headlineContent = {
                        Text(source.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    supportingContent = {
                        Text("${source.driverId.uppercase()} • Tap to browse catalog", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (viewModel.canRemoveSource(source)) {
                                IconButton(onClick = { pendingRemoveSource = source }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove ${source.name}")
                                }
                            }
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Browse")
                        }
                    },
                )
            }

            if (state.availableQuickJsPlugins.isNotEmpty()) {
                item {
                    SectionHeader(title = "Available QuickJS Plugins (${state.availableQuickJsPlugins.size})")
                }
                items(state.availableQuickJsPlugins, key = { it.id }) { pkg ->
                    ListItem(
                        headlineContent = {
                            Text(pkg.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        supportingContent = {
                            Text(
                                text = "v${pkg.versionName} • ${formatLanguageSummary(pkg.languages)}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = {
                            IconButton(onClick = { viewModel.installQuickJsPlugin(pkg) }) {
                                Icon(Icons.Rounded.Download, contentDescription = "Install QuickJS plugin")
                            }
                        },
                    )
                }
            }

            if (state.availableMihonApks.isNotEmpty()) {
                val filteredMihon = state.availableMihonApks.filter { pkg ->
                    val nsfwOk = !hideNsfwExtensions || !pkg.isNsfw
                    val langOk = !englishOnlyExtensions || pkg.languages.any {
                        it.equals("en", ignoreCase = true) || it.equals("all", ignoreCase = true)
                    }
                    val queryOk = extensionSearchQuery.isBlank() ||
                        pkg.name.contains(extensionSearchQuery, ignoreCase = true) ||
                        pkg.id.contains(extensionSearchQuery, ignoreCase = true)
                    nsfwOk && langOk && queryOk
                }
                item {
                    SectionHeader(title = "Available Mihon Extensions (${filteredMihon.size})")
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = extensionSearchQuery,
                            onValueChange = { extensionSearchQuery = it },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            placeholder = { Text("Search extensions to install...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = englishOnlyExtensions,
                                    onClick = { englishOnlyExtensions = true },
                                    label = { Text("English & All") },
                                )
                            }
                            item {
                                FilterChip(
                                    selected = !englishOnlyExtensions,
                                    onClick = { englishOnlyExtensions = false },
                                    label = { Text("All Languages") },
                                )
                            }
                            item {
                                FilterChip(
                                    selected = hideNsfwExtensions,
                                    onClick = { hideNsfwExtensions = !hideNsfwExtensions },
                                    label = { Text(if (hideNsfwExtensions) "Hide 18+" else "Showing 18+") },
                                )
                            }
                        }
                    }
                }
                items(filteredMihon.take(80), key = { it.id }) { pkg ->
                    ListItem(
                        headlineContent = {
                            Text(pkg.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        supportingContent = {
                            Text(
                                text = "v${pkg.versionName} • ${formatLanguageSummary(pkg.languages)}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = {
                            IconButton(onClick = { viewModel.installMihonApk(pkg) }) {
                                Icon(Icons.Rounded.Download, contentDescription = "Download and install Mihon APK")
                            }
                        },
                    )
                }
                if (filteredMihon.size > 80) {
                    item {
                        Text(
                            text = "Showing first 80 of ${filteredMihon.size} extensions — type in the search box above to find more.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            item {
                SectionHeader(title = "Subscribed Open Repositories")
                if (state.repos.isEmpty()) {
                    KomnibusEmptyStateCard(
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
                    headlineContent = { Text(repo.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Text("${repo.kind.label()} • ${repo.indexUrl}", maxLines = 2, overflow = TextOverflow.Ellipsis)
                    },
                    trailingContent = {
                        IconButton(onClick = { viewModel.removeRepo(repo.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove repo")
                        }
                    },
                )
            }
        }
        }
    }

    pendingRemoveSource?.let { sourceToRemove ->
        val isMihon = sourceToRemove.driverId == MihonSourceDriver.DRIVER_ID
        val mihonPkg = if (isMihon) viewModel.getMihonPackageName(sourceToRemove) else null
        AlertDialog(
            onDismissRequest = { pendingRemoveSource = null },
            title = { Text(if (isMihon) "Remove ${sourceToRemove.name}?" else "Remove Source?") },
            text = {
                Text(
                    if (isMihon) {
                        "Choose whether to hide this extension inside Komnibus (revokes trust without uninstalling from Android) or completely uninstall its Android APK${mihonPkg?.let { " ($it)" }.orEmpty()}."
                    } else {
                        "Remove \"${sourceToRemove.name}\" from your active sources? Comics already saved in your Library stay safe and can be migrated to another source anytime."
                    },
                )
            },
            confirmButton = {
                if (isMihon) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                viewModel.hideMihonSource(sourceToRemove)
                                pendingRemoveSource = null
                            },
                        ) {
                            Text("Hide")
                        }
                        TextButton(
                            onClick = {
                                viewModel.uninstallMihonSource(sourceToRemove)
                                pendingRemoveSource = null
                            },
                        ) {
                            Text("Uninstall APK", color = MaterialTheme.colorScheme.error)
                        }
                    }
                } else {
                    TextButton(
                        onClick = {
                            viewModel.removeSource(sourceToRemove)
                            pendingRemoveSource = null
                        },
                    ) {
                        Text("Remove", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoveSource = null }) {
                    Text("Cancel")
                }
            },
        )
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
        var showAdvancedSync by remember { mutableStateOf(false) }

        ModalBottomSheet(onDismissRequest = { showSyncSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Backups & Migration", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (syncMessage != null) {
                    Text(
                        text = syncMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                // 1. Tachiyomi / Mihon Carry-Over
                Text(
                    text = "Tachiyomi / Mihon Backups (.tachibk)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Carries over your library, chapter progress, reading history, categories, and Mihon extension repos.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        enabled = !isSyncBusy,
                        onClick = { importTachibkLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Import .tachibk", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalButton(
                        enabled = !isSyncBusy,
                        onClick = { exportTachibkLauncher.launch("komnibus_backup.tachibk") },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Export .tachibk", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                // 2. Simple Google Drive & Daily Backups (zero OAuth Client ID setup!)
                Text(
                    text = "Google Drive & Daily Backups",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Android Google Cloud Backup: Enabled",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Your library & reading progress automatically back up to your Google account via Android Backup — no extra sign-in needed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Button(
                    enabled = !isSyncBusy,
                    onClick = {
                        viewModel.prepareSaveToGoogleDrive { file ->
                            val uri = FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                file,
                            )
                            val driveIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/octet-stream"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                putExtra(Intent.EXTRA_SUBJECT, file.name)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                setPackage("com.google.android.apps.docs")
                            }
                            val launchedDrive = runCatching {
                                if (driveIntent.resolveActivity(context.packageManager) != null) {
                                    context.startActivity(driveIntent)
                                    true
                                } else {
                                    false
                                }
                            }.getOrDefault(false)
                            if (!launchedDrive) {
                                val chooser = Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).apply {
                                        type = "application/octet-stream"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        putExtra(Intent.EXTRA_SUBJECT, file.name)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    },
                                    "Save Backup to Google Drive",
                                )
                                runCatching { context.startActivity(chooser) }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Cloud, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save .tachibk Directly to Google Drive", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Daily Auto-Backup Folder (Every 24h)", fontWeight = FontWeight.Medium)
                        Text(
                            text = if (driveConfig.lastBackupSummary.isNotBlank()) {
                                driveConfig.lastBackupSummary
                            } else if (driveConfig.localSafFolderUri.isNotBlank()) {
                                "Daily .tachibk backups scheduled to your selected folder"
                            } else {
                                "Pick any folder on your phone (or Drive-synced folder) for automatic daily .tachibk copies"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = driveConfig.dailyBackupEnabled,
                        enabled = driveConfig.hasAnyDailyDestination,
                        onCheckedChange = { viewModel.updateDailyBackup(dailyEnabled = it) },
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        enabled = !isSyncBusy,
                        onClick = { backupFolderPicker.launch(null) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = if (driveConfig.localSafFolderUri.isNotBlank()) "Change Folder" else "Pick Daily Folder",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (driveConfig.hasAnyDailyDestination) {
                        Button(
                            enabled = !isSyncBusy,
                            onClick = viewModel::runDailyBackupNow,
                        ) {
                            Text("Back Up Now", maxLines = 1, softWrap = false)
                        }
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    items(listOf(3, 7, 14, 30)) { days ->
                        FilterChip(
                            selected = driveConfig.retentionCount == days,
                            onClick = { viewModel.updateDailyBackup(retentionCount = days) },
                            label = { Text("Keep ${days}d") },
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                // 3. Collapsible Advanced Sync (JSON snapshots + WebDAV/Nextcloud)
                TextButton(
                    onClick = { showAdvancedSync = !showAdvancedSync },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (showAdvancedSync) "Hide Advanced Sync (JSON & WebDAV)" else "Advanced: JSON Snapshots & WebDAV Sync")
                }

                if (showAdvancedSync) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FilledTonalButton(
                            enabled = !isSyncBusy,
                            onClick = { exportSnapshotLauncher.launch("komnibus_backup.json") },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Export JSON", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        FilledTonalButton(
                            enabled = !isSyncBusy,
                            onClick = { importSnapshotLauncher.launch(arrayOf("application/json", "*/*")) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Import JSON", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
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
                        enabled = webDavUrl.isNotBlank() && !isSyncBusy,
                        onClick = { viewModel.saveAndSyncWebDav(webDavUrl, webDavUser, webDavPass) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp),
                    ) {
                        Text("Save & Sync WebDAV Now")
                    }
                } else {
                    Spacer(modifier = Modifier.padding(bottom = 16.dp))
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

private fun formatLanguageSummary(languages: List<String>): String {
    val clean = languages.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    if (clean.isEmpty()) return "all"
    return if (clean.size <= 3) clean.joinToString(", ") else "${clean.take(3).joinToString(", ")} +${clean.size - 3}"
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
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = kind == SelfHostedKind.KOMGA,
                        onClick = { kind = SelfHostedKind.KOMGA },
                        label = { Text("Komga", maxLines = 1, softWrap = false) },
                    )
                    FilterChip(
                        selected = kind == SelfHostedKind.OPDS,
                        onClick = { kind = SelfHostedKind.OPDS },
                        label = { Text("OPDS / Kavita", maxLines = 1, softWrap = false) },
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Server Name", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL (https://...)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username (blank for API Key)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = secret,
                    onValueChange = { secret = it },
                    label = { Text("Password or API Key", maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RepoKind.entries.forEach { kind ->
                    FilterChip(
                        selected = selectedKind == kind,
                        onClick = { selectedKind = kind },
                        label = { Text(kind.label(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name (optional)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Repository Index URL", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    placeholder = { Text("https://...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
