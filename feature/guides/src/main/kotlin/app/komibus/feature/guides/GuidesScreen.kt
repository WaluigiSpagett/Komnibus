package app.komibus.feature.guides

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import app.komibus.core.database.dao.ReadingGuideDao
import app.komibus.core.database.entity.toDomain
import app.komibus.core.model.AppVisualStyle
import app.komibus.core.model.GuideItemTier
import app.komibus.core.model.ReadingGuide
import app.komibus.core.model.ReadingGuideItem
import app.komibus.core.model.stableEntryId
import app.komibus.core.model.stableWorkId
import app.komibus.core.ui.components.HalftoneDotBackdrop
import app.komibus.core.ui.components.KomibusEmptyStateCard
import app.komibus.core.ui.components.KomibusPageTitleBadge
import app.komibus.core.ui.components.comicPanelFrameShadow
import app.komibus.core.ui.theme.LocalKomibusIsDark
import app.komibus.core.ui.theme.LocalKomibusStyle
import app.komibus.engine.metadata.BuiltInGuidesDirectory
import app.komibus.engine.metadata.CommunityRepoSyncEngine
import app.komibus.engine.metadata.GuideDirectoryEntry
import app.komibus.engine.resolver.ResolvedIssueCandidate
import app.komibus.engine.resolver.SmartSourceResolver
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class GuidesTab {
    MY_GUIDES,
    CATALOG,
}

data class GuidesCatalogUiState(
    val selectedTab: GuidesTab = GuidesTab.MY_GUIDES,
    val catalogEntries: List<GuideDirectoryEntry> = emptyList(),
    val isLoadingCatalog: Boolean = false,
    val catalogError: String? = null,
    val searchQuery: String = "",
    val selectedPublisher: String? = null,
    val importingIds: Set<String> = emptySet(),
) {
    val publishers: List<String>
        get() = catalogEntries
            .groupingBy { it.publisher }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(10)

    val filteredCatalog: List<GuideDirectoryEntry>
        get() {
            val q = searchQuery.trim().lowercase()
            return catalogEntries.asSequence()
                .filter { entry ->
                    selectedPublisher == null || entry.publisher.equals(selectedPublisher, ignoreCase = true)
                }
                .filter { entry ->
                    if (q.isEmpty()) true else {
                        entry.title.lowercase().contains(q) ||
                            entry.publisher.lowercase().contains(q) ||
                            entry.category.lowercase().contains(q) ||
                            (entry.subtitle?.lowercase()?.contains(q) == true)
                    }
                }
                .take(if (q.isEmpty()) 120 else 200)
                .toList()
        }
}

@HiltViewModel
class GuidesViewModel @Inject constructor(
    private val readingGuideDao: ReadingGuideDao,
    private val syncEngine: CommunityRepoSyncEngine,
    private val builtInDirectory: BuiltInGuidesDirectory,
) : ViewModel() {
    val guides: StateFlow<List<ReadingGuide>> = readingGuideDao.observeGuides()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _catalogState = MutableStateFlow(
        GuidesCatalogUiState(catalogEntries = builtInDirectory.getCuratedOfflineEntries()),
    )
    val catalogState: StateFlow<GuidesCatalogUiState> = _catalogState.asStateFlow()

    private val _importError = MutableStateFlow<String?>(null)
    val importError: StateFlow<String?> = _importError.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private var remoteLoaded = false

    init {
        loadCatalog(forceRefresh = false)
    }

    fun selectTab(tab: GuidesTab) {
        _catalogState.update { it.copy(selectedTab = tab) }
        if (tab == GuidesTab.CATALOG && !remoteLoaded && !_catalogState.value.isLoadingCatalog) {
            loadCatalog(forceRefresh = false)
        }
    }

    fun updateSearchQuery(query: String) {
        _catalogState.update { it.copy(searchQuery = query) }
    }

    fun selectPublisher(publisher: String?) {
        _catalogState.update { it.copy(selectedPublisher = publisher) }
    }

    fun loadCatalog(forceRefresh: Boolean = false) {
        if (_catalogState.value.isLoadingCatalog) return
        viewModelScope.launch {
            _catalogState.update { it.copy(isLoadingCatalog = true, catalogError = null) }
            builtInDirectory.loadDirectory(forceRefresh = forceRefresh)
                .onSuccess { entries ->
                    remoteLoaded = true
                    _catalogState.update {
                        it.copy(
                            catalogEntries = entries,
                            isLoadingCatalog = false,
                            catalogError = null,
                        )
                    }
                }
                .onFailure { err ->
                    _catalogState.update {
                        it.copy(
                            isLoadingCatalog = false,
                            catalogError = "Offline mode (showing curated starters): ${err.message}",
                        )
                    }
                }
        }
    }

    fun importCatalogEntry(entry: GuideDirectoryEntry, onImported: ((String) -> Unit)? = null) {
        if (entry.id in _catalogState.value.importingIds) return
        viewModelScope.launch {
            _catalogState.update { it.copy(importingIds = it.importingIds + entry.id) }
            builtInDirectory.importEntry(entry)
                .onSuccess { guideId ->
                    _statusMessage.value = "Added \"${entry.title}\" to My Guides"
                    onImported?.invoke(guideId)
                }
                .onFailure { err ->
                    _statusMessage.value = "Could not import \"${entry.title}\": ${err.message}"
                }
            _catalogState.update { it.copy(importingIds = it.importingIds - entry.id) }
        }
    }

    fun clearImportError() {
        _importError.value = null
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun syncRepos() {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            val repoCount = runCatching { syncEngine.syncReadingGuideRepos() }.getOrDefault(0)
            loadCatalog(forceRefresh = true)
            _statusMessage.value = if (repoCount > 0) {
                "Synced $repoCount custom guide(s) & refreshed built-in catalog."
            } else {
                "Refreshed built-in 1,700+ Reading Guides catalog."
            }
            _isSyncing.value = false
        }
    }

    fun togglePin(guide: ReadingGuide) {
        viewModelScope.launch {
            readingGuideDao.setPinned(guide.id, !guide.isPinned)
        }
    }

    fun deleteGuide(guide: ReadingGuide) {
        viewModelScope.launch {
            readingGuideDao.deleteGuide(guide.id)
            _statusMessage.value = "Removed \"${guide.title}\""
        }
    }

    fun importRawText(rawText: String, fallbackName: String = "Imported Guide", onSuccess: () -> Unit) {
        viewModelScope.launch {
            _importError.value = null
            val trimmed = rawText.trimStart('\uFEFF').trim()
            val result = if (trimmed.startsWith("<")) {
                builtInDirectory.importRawCbl(trimmed, fallbackTitle = fallbackName).map { 1 }
            } else {
                syncEngine.importGuideJson(trimmed)
            }
            result
                .onSuccess {
                    _statusMessage.value = "Reading guide imported!"
                    onSuccess()
                }
                .onFailure { _importError.value = it.message ?: "Invalid Reading Guide JSON or .cbl XML" }
        }
    }

    fun importFromUri(context: android.content.Context, uri: Uri, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _importError.value = null
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "Reading Guide"
                    val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Unable to read selected file.")
                    fileName to content
                }
            }
            loaded
                .onSuccess { (fileName, content) ->
                    importRawText(content, fallbackName = fileName, onSuccess = onSuccess)
                }
                .onFailure { err ->
                    _importError.value = err.message ?: "Could not open file."
                }
        }
    }

    fun loadSampleGuide() {
        val sample = builtInDirectory.getCuratedOfflineEntries().firstOrNull() ?: return
        importCatalogEntry(sample)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuidesScreen(
    onOpenExtensions: () -> Unit,
    onOpenGuideDetail: (guideId: String) -> Unit = {},
    viewModel: GuidesViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val guides by viewModel.guides.collectAsStateWithLifecycle()
    val catalogState by viewModel.catalogState.collectAsStateWithLifecycle()
    val importError by viewModel.importError.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showImportDialog by remember { mutableStateOf(false) }

    val importedGuideIds = remember(guides) { guides.map { it.id }.toSet() }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importFromUri(context, uri) {
                showImportDialog = false
            }
        }
    }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = { KomibusPageTitleBadge(title = "Guides", tag = "1,700+") },
                actions = {
                    IconButton(onClick = viewModel::syncRepos, enabled = !isSyncing) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh guides catalog")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showImportDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Import .cbl or JSON reading guide")
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            HalftoneDotBackdrop(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
            // Top segmented tab chips: My Guides vs Browse 1,700+ Catalog
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = catalogState.selectedTab == GuidesTab.MY_GUIDES,
                        onClick = { viewModel.selectTab(GuidesTab.MY_GUIDES) },
                        label = { Text("My Guides (${guides.size})") },
                    )
                }
                item {
                    FilterChip(
                        selected = catalogState.selectedTab == GuidesTab.CATALOG,
                        onClick = { viewModel.selectTab(GuidesTab.CATALOG) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Explore,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = {
                            val total = catalogState.catalogEntries.size
                            Text(
                                if (total > 50) "Browse Catalog ($total)" else "Browse Catalog",
                            )
                        },
                    )
                }
            }

            when (catalogState.selectedTab) {
                GuidesTab.MY_GUIDES -> {
                    if (guides.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            KomibusEmptyStateCard(
                                icon = Icons.Rounded.Map,
                                title = "1,700+ cross-series reading orders",
                                description = "Browse built-in Marvel, DC, Image, and Indie reading orders, import any ComicRack .cbl file, or paste JSON. Komibus resolves each issue across your sources.",
                                ctaLabel = "Browse Reading Guides Catalog",
                                onCtaClick = { viewModel.selectTab(GuidesTab.CATALOG) },
                            )
                            TextButton(
                                onClick = viewModel::loadSampleGuide,
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                            ) {
                                Text("Or Quick-Add House of X / Powers of X →")
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(guides, key = { it.id }) { guide ->
                                val isHero = LocalKomibusStyle.current == AppVisualStyle.COMIC_HERO
                                val isDark = LocalKomibusIsDark.current
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    border = if (isHero) {
                                        BorderStroke(
                                            width = 1.5.dp,
                                            color = if (isDark) MaterialTheme.colorScheme.outline else Color(0xFF161922),
                                        )
                                    } else {
                                        null
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .comicPanelFrameShadow(cornerRadius = 12.dp, offsetDp = 3.dp)
                                        .clickable { onOpenGuideDetail(guide.id) },
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = guide.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.weight(1f),
                                            )
                                            IconButton(onClick = { viewModel.togglePin(guide) }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PushPin,
                                                    contentDescription = if (guide.isPinned) "Unpin" else "Pin to Home",
                                                    tint = if (guide.isPinned) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                )
                                            }
                                            IconButton(onClick = { viewModel.deleteGuide(guide) }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                    contentDescription = "Remove guide",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        guide.subtitle?.let {
                                            Text(
                                                text = it,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = "${guide.completedItems} / ${guide.totalItems} issues read",
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                        LinearProgressIndicator(
                                            progress = { guide.progressFraction },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                GuidesTab.CATALOG -> {
                    OutlinedTextField(
                        value = catalogState.searchQuery,
                        onValueChange = viewModel::updateSearchQuery,
                        placeholder = { Text("Search Spider-Man, Batman, Civil War, X-Men...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (catalogState.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    )

                    if (catalogState.publishers.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            item {
                                FilterChip(
                                    selected = catalogState.selectedPublisher == null,
                                    onClick = { viewModel.selectPublisher(null) },
                                    label = { Text("All Publishers") },
                                )
                            }
                            items(catalogState.publishers, key = { it }) { pub ->
                                FilterChip(
                                    selected = catalogState.selectedPublisher == pub,
                                    onClick = { viewModel.selectPublisher(pub) },
                                    label = { Text(pub) },
                                )
                            }
                        }
                    }

                    if (catalogState.isLoadingCatalog) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(
                                text = "Loading 1,700+ community reading orders...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else if (catalogState.catalogError != null) {
                        Text(
                            text = catalogState.catalogError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }

                    val filtered = catalogState.filteredCatalog
                    if (filtered.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "No reading guides matched \"${catalogState.searchQuery}\".",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 88.dp),
                        ) {
                            items(filtered, key = { it.id }) { entry ->
                                val isAdded = entry.id in importedGuideIds
                                val isImporting = entry.id in catalogState.importingIds
                                ListItem(
                                    modifier = Modifier.clickable {
                                        if (isAdded) {
                                            onOpenGuideDetail(entry.id)
                                        } else {
                                            viewModel.importCatalogEntry(entry)
                                        }
                                    },
                                    headlineContent = {
                                        Text(
                                            text = entry.title,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    supportingContent = {
                                        Text(
                                            text = entry.subtitle ?: "${entry.publisher} • ${entry.category}",
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    trailingContent = {
                                        when {
                                            isImporting -> {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(22.dp),
                                                    strokeWidth = 2.dp,
                                                )
                                            }
                                            isAdded -> {
                                                FilledTonalButton(
                                                    onClick = { onOpenGuideDetail(entry.id) },
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.CheckCircle,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Open")
                                                }
                                            }
                                            else -> {
                                                OutlinedButton(
                                                    onClick = { viewModel.importCatalogEntry(entry) },
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Add,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Add")
                                                }
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        }
    }

    if (showImportDialog) {
        var rawInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                viewModel.clearImportError()
                showImportDialog = false
            },
            title = { Text("Import Reading Guide") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = {
                            filePickerLauncher.launch(arrayOf("*/*"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Pick .cbl or .json File")
                    }
                    OutlinedTextField(
                        value = rawInput,
                        onValueChange = { rawInput = it },
                        label = { Text("Or paste Reading Guide JSON / .cbl XML") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (importError != null) {
                        Text(
                            text = importError.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(
                        onClick = {
                            showImportDialog = false
                            onOpenExtensions()
                        },
                    ) {
                        Text("Manage Custom Reading Guide Repos →")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = rawInput.isNotBlank(),
                    onClick = { viewModel.importRawText(rawInput) { showImportDialog = false } },
                ) {
                    Text("Import")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.clearImportError()
                        showImportDialog = false
                    },
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

data class GuideDetailUiState(
    val guide: ReadingGuide? = null,
    val items: List<ReadingGuideItem> = emptyList(),
    val coreOnly: Boolean = false,
) {
    val visibleItems: List<ReadingGuideItem>
        get() = if (coreOnly) items.filter { it.tier == GuideItemTier.CORE } else items
}

data class GuideResolveSheetState(
    val item: ReadingGuideItem? = null,
    val isResolving: Boolean = false,
    val candidates: List<ResolvedIssueCandidate> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GuideDetailViewModel @Inject constructor(
    private val readingGuideDao: ReadingGuideDao,
    private val resolver: SmartSourceResolver,
) : ViewModel() {

    private val guideIdFlow = MutableStateFlow<String?>(null)
    private val coreOnlyFlow = MutableStateFlow(false)

    val uiState: StateFlow<GuideDetailUiState> = combine(
        guideIdFlow.flatMapLatest { id -> if (id == null) flowOf(null) else readingGuideDao.observeGuide(id) },
        guideIdFlow.flatMapLatest { id -> if (id == null) flowOf(emptyList()) else readingGuideDao.observeGuideItems(id) },
        coreOnlyFlow,
    ) { guideEntity, itemEntities, coreOnly ->
        GuideDetailUiState(
            guide = guideEntity?.toDomain(),
            items = itemEntities.map { it.toDomain() },
            coreOnly = coreOnly,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GuideDetailUiState())

    private val _resolveState = MutableStateFlow(GuideResolveSheetState())
    val resolveState: StateFlow<GuideResolveSheetState> = _resolveState.asStateFlow()
    private var resolveJob: Job? = null

    fun load(guideId: String) {
        guideIdFlow.value = guideId
    }

    fun toggleCoreOnly() {
        coreOnlyFlow.value = !coreOnlyFlow.value
    }

    fun toggleItemCompleted(item: ReadingGuideItem) {
        viewModelScope.launch {
            readingGuideDao.setItemCompleted(item.id, !item.isCompleted)
            readingGuideDao.recomputeProgress(item.guideId)
        }
    }

    fun resolveItem(item: ReadingGuideItem) {
        resolveJob?.cancel()
        _resolveState.value = GuideResolveSheetState(item = item, isResolving = true)
        resolveJob = viewModelScope.launch {
            val matches = runCatching { resolver.resolve(item.canonical) }.getOrDefault(emptyList())
            _resolveState.value = GuideResolveSheetState(
                item = item,
                isResolving = false,
                candidates = matches,
            )
        }
    }

    fun dismissResolve() {
        resolveJob?.cancel()
        _resolveState.value = GuideResolveSheetState()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuideDetailScreen(
    guideId: String,
    onBack: () -> Unit,
    onOpenWorkDetail: (sourceId: String, workKey: String) -> Unit,
    onOpenReader: (
        sourceId: String,
        workId: String,
        entryId: String,
        entryKey: String,
        title: String,
        guideId: String?,
        guideItemId: String?,
    ) -> Unit,
    viewModel: GuideDetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(guideId) { viewModel.load(guideId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resolveState by viewModel.resolveState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.guide?.title ?: "Reading Guide", maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            state.guide?.let { guide ->
                item {
                    Column(modifier = Modifier.padding(16.dp)) {
                        guide.subtitle?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${guide.completedItems} of ${guide.totalItems} issues read",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            FilterChip(
                                selected = state.coreOnly,
                                onClick = viewModel::toggleCoreOnly,
                                label = { Text("Core Only") },
                            )
                        }
                        LinearProgressIndicator(
                            progress = { guide.progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                        )
                        val nextUnread = state.visibleItems.firstOrNull { !it.isCompleted }
                        if (nextUnread != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = { viewModel.resolveItem(nextUnread) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                                Text(
                                    text = if (guide.completedItems == 0) {
                                        "Start Event: ${nextUnread.canonical.seriesTitle} #${nextUnread.canonical.issueNumber}"
                                    } else {
                                        "Continue: ${nextUnread.canonical.seriesTitle} #${nextUnread.canonical.issueNumber}"
                                    },
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            items(state.visibleItems, key = { it.id }) { item ->
                val title = "${item.canonical.seriesTitle} #${item.canonical.issueNumber}"
                ListItem(
                    modifier = Modifier.clickable { viewModel.resolveItem(item) },
                    leadingContent = {
                        Checkbox(
                            checked = item.isCompleted,
                            onCheckedChange = { viewModel.toggleItemCompleted(item) },
                        )
                    },
                    headlineContent = {
                        Text(
                            text = "${item.orderIndex}. $title",
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    supportingContent = {
                        Column {
                            val meta = listOfNotNull(
                                item.tier.name,
                                item.canonical.publisher,
                                item.canonical.startYear?.toString(),
                            ).joinToString(" • ")
                            Text(meta, style = MaterialTheme.typography.bodySmall)
                            item.note?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    trailingContent = {
                        IconButton(onClick = { viewModel.resolveItem(item) }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Find across sources")
                        }
                    },
                )
            }
        }
    }

    if (resolveState.item != null) {
        val activeItem = resolveState.item!!
        ModalBottomSheet(onDismissRequest = viewModel::dismissResolve) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${activeItem.canonical.seriesTitle} #${activeItem.canonical.issueNumber}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                when {
                    resolveState.isResolving -> {
                        CircularProgressIndicator(modifier = Modifier.padding(16.dp))
                    }
                    resolveState.candidates.isEmpty() -> {
                        Text(
                            text = "No matching issue found in your local files or enabled sources. Add a folder, Komga/OPDS server, or extension source that carries this title.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 24.dp),
                        )
                    }
                    else -> {
                        resolveState.candidates.forEach { candidate ->
                            ListItem(
                                modifier = Modifier.clickable {
                                    viewModel.dismissResolve()
                                    val resolvedWorkId = candidate.existingWorkId
                                        ?: stableWorkId(candidate.sourceId, candidate.workKey)
                                    val resolvedEntryId = candidate.existingEntryId
                                        ?: stableEntryId(resolvedWorkId, candidate.entryKey)
                                    onOpenReader(
                                        candidate.sourceId,
                                        resolvedWorkId,
                                        resolvedEntryId,
                                        candidate.entryKey,
                                        candidate.entryTitle,
                                        guideId,
                                        activeItem.id,
                                    )
                                },
                                headlineContent = { Text(candidate.entryTitle, fontWeight = FontWeight.SemiBold) },
                                supportingContent = {
                                    Text("${candidate.sourceName} • ${candidate.workTitle}")
                                },
                                trailingContent = {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(6.dp),
                                    ) {
                                        Text(
                                            text = "${(candidate.confidence * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                },
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }
        }
    }
}
