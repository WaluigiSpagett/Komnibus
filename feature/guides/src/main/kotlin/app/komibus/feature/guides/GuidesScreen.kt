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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import app.komibus.core.ui.components.ComicPaperBackdrop
import app.komibus.core.ui.components.HalftoneDotBackdrop
import app.komibus.core.ui.components.HalftoneFadeDirection
import app.komibus.core.ui.components.KomibusEmptyStateCard
import app.komibus.core.ui.components.KomibusPageTitleBadge
import app.komibus.core.ui.components.SectionHeader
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

data class CatalogFolderSummary(
    val name: String,
    val count: Int,
)

data class GuidesCatalogUiState(
    val selectedTab: GuidesTab = GuidesTab.MY_GUIDES,
    val catalogEntries: List<GuideDirectoryEntry> = emptyList(),
    val isLoadingCatalog: Boolean = false,
    val catalogError: String? = null,
    val searchQuery: String = "",
    // Hierarchical drill-down browser state: Publisher -> Section -> Subgroup/Character
    val browsePublisher: String? = null,
    val browseSection: String? = null,
    val browseSubgroup: String? = null,
    val importingIds: Set<String> = emptySet(),
) {
    val featuredCharacterHistories: List<GuideDirectoryEntry>
        get() = catalogEntries.filter { it.isCuratedOffline && it.isCharacterHistory }

    val publisherSummaries: List<CatalogFolderSummary>
        get() = catalogEntries
            .groupingBy { it.publisher }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { CatalogFolderSummary(it.key, it.value) }

    val sectionSummariesForPublisher: List<CatalogFolderSummary>
        get() {
            val pub = browsePublisher ?: return emptyList()
            return catalogEntries
                .filter { it.publisher.equals(pub, ignoreCase = true) }
                .groupingBy { it.section }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .map { CatalogFolderSummary(it.key, it.value) }
        }

    val subgroupSummariesForSection: List<CatalogFolderSummary>
        get() {
            val pub = browsePublisher ?: return emptyList()
            val sec = browseSection ?: return emptyList()
            return catalogEntries
                .filter {
                    it.publisher.equals(pub, ignoreCase = true) &&
                        it.section.equals(sec, ignoreCase = true) &&
                        it.subgroup.isNotBlank()
                }
                .groupingBy { it.subgroup }
                .eachCount()
                .entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
                .map { CatalogFolderSummary(it.key, it.value) }
        }

    val activeLeafGuides: List<GuideDirectoryEntry>
        get() {
            val pub = browsePublisher ?: return emptyList()
            val sec = browseSection ?: return emptyList()
            val sub = browseSubgroup
            return catalogEntries.filter { entry ->
                entry.publisher.equals(pub, ignoreCase = true) &&
                    entry.section.equals(sec, ignoreCase = true) &&
                    (sub == null || entry.subgroup.equals(sub, ignoreCase = true))
            }
        }

    val searchResults: List<GuideDirectoryEntry>
        get() {
            val q = searchQuery.trim().lowercase()
            if (q.isEmpty()) return emptyList()
            return catalogEntries.asSequence()
                .filter { entry ->
                    entry.title.lowercase().contains(q) ||
                        entry.publisher.lowercase().contains(q) ||
                        entry.section.lowercase().contains(q) ||
                        entry.subgroup.lowercase().contains(q) ||
                        entry.category.lowercase().contains(q) ||
                        (entry.subtitle?.lowercase()?.contains(q) == true)
                }
                .take(180)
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

    fun openPublisher(publisher: String) {
        _catalogState.update {
            it.copy(browsePublisher = publisher, browseSection = null, browseSubgroup = null)
        }
    }

    fun openSection(section: String) {
        _catalogState.update {
            it.copy(browseSection = section, browseSubgroup = null)
        }
    }

    fun openSubgroup(subgroup: String) {
        _catalogState.update { it.copy(browseSubgroup = subgroup) }
    }

    fun browseBackToRoot() {
        _catalogState.update {
            it.copy(browsePublisher = null, browseSection = null, browseSubgroup = null)
        }
    }

    fun browseBackOneLevel() {
        _catalogState.update { state ->
            when {
                state.browseSubgroup != null -> state.copy(browseSubgroup = null)
                state.browseSection != null -> state.copy(browseSection = null)
                state.browsePublisher != null -> state.copy(browsePublisher = null)
                else -> state
            }
        }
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
                            catalogError = "Offline mode (showing curated character histories & events): ${err.message}",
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
            ComicPaperBackdrop(topHeightDp = 200f)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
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
                                Text(if (total > 50) "Browse Catalog ($total)" else "Browse Catalog")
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
                                    title = "Character histories & 1,700+ reading orders",
                                    description = "Browse by Publisher, Character History, Major Event, Team, or Creator Run — or import any ComicRack .cbl file.",
                                    ctaLabel = "Open Guide Browser",
                                    onCtaClick = { viewModel.selectTab(GuidesTab.CATALOG) },
                                )
                                TextButton(
                                    onClick = viewModel::loadSampleGuide,
                                    modifier = Modifier.align(Alignment.CenterHorizontally),
                                ) {
                                    Text("Or Quick-Add Spider-Man Complete History →")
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
                                        Box(modifier = Modifier.fillMaxWidth()) {
                                            HalftoneDotBackdrop(
                                                modifier = Modifier.matchParentSize(),
                                                dotColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.14f else 0.10f),
                                                spacingDp = 10f,
                                                fadeDirection = HalftoneFadeDirection.CORNER_RADIAL,
                                                maxDotRadiusDp = 1.6f,
                                            )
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
                    }

                    GuidesTab.CATALOG -> {
                        OutlinedTextField(
                            value = catalogState.searchQuery,
                            onValueChange = viewModel::updateSearchQuery,
                            placeholder = { Text("Search Spider-Man, Batman, X-Men, Civil War...") },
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
                                    text = "Indexing 1,700+ reading orders & character histories...",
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

                        if (catalogState.searchQuery.isNotBlank()) {
                            // Direct global search across all 1,700+ guides
                            val matches = catalogState.searchResults
                            if (matches.isEmpty()) {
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
                                    item { SectionHeader(title = "Search Results (${matches.size})") }
                                    items(matches, key = { it.id }) { entry ->
                                        CatalogEntryRow(
                                            entry = entry,
                                            isAdded = entry.id in importedGuideIds,
                                            isImporting = entry.id in catalogState.importingIds,
                                            onAdd = { viewModel.importCatalogEntry(entry) },
                                            onOpen = { onOpenGuideDetail(entry.id) },
                                        )
                                    }
                                }
                            }
                        } else {
                            // Structured Hierarchical Reading Guide Browser!
                            CatalogHierarchyBrowser(
                                state = catalogState,
                                importedGuideIds = importedGuideIds,
                                onOpenPublisher = viewModel::openPublisher,
                                onOpenSection = viewModel::openSection,
                                onOpenSubgroup = viewModel::openSubgroup,
                                onBackRoot = viewModel::browseBackToRoot,
                                onBackLevel = viewModel::browseBackOneLevel,
                                onAddGuide = viewModel::importCatalogEntry,
                                onOpenGuide = onOpenGuideDetail,
                            )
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
                        onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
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

@Composable
private fun CatalogHierarchyBrowser(
    state: GuidesCatalogUiState,
    importedGuideIds: Set<String>,
    onOpenPublisher: (String) -> Unit,
    onOpenSection: (String) -> Unit,
    onOpenSubgroup: (String) -> Unit,
    onBackRoot: () -> Unit,
    onBackLevel: () -> Unit,
    onAddGuide: (GuideDirectoryEntry) -> Unit,
    onOpenGuide: (String) -> Unit,
) {
    val isHero = LocalKomibusStyle.current == AppVisualStyle.COMIC_HERO
    val isDark = LocalKomibusIsDark.current

    // Breadcrumb Navigation Bar when drilled into a publisher/section/character
    if (state.browsePublisher != null) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item {
                FilterChip(
                    selected = false,
                    onClick = onBackRoot,
                    leadingIcon = {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("All Publishers") },
                )
            }
            item {
                FilterChip(
                    selected = state.browseSection == null,
                    onClick = { onOpenPublisher(state.browsePublisher) },
                    label = { Text(state.browsePublisher) },
                )
            }
            state.browseSection?.let { sec ->
                item {
                    FilterChip(
                        selected = state.browseSubgroup == null,
                        onClick = { onOpenSection(sec) },
                        label = { Text(sec) },
                    )
                }
            }
            state.browseSubgroup?.let { sub ->
                item {
                    FilterChip(
                        selected = true,
                        onClick = onBackLevel,
                        label = { Text(sub) },
                    )
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 88.dp),
    ) {
        when {
            // LEVEL 0: Catalog Home — Complete Character Histories + Publisher Grid
            state.browsePublisher == null -> {
                if (state.featuredCharacterHistories.isNotEmpty()) {
                    item {
                        SectionHeader(title = "Complete Character Histories")
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(state.featuredCharacterHistories, key = { it.id }) { entry ->
                                val isAdded = entry.id in importedGuideIds
                                val isImporting = entry.id in state.importingIds
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    border = if (isHero) {
                                        BorderStroke(
                                            1.5.dp,
                                            if (isDark) MaterialTheme.colorScheme.outline else Color(0xFF161922),
                                        )
                                    } else {
                                        null
                                    },
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier
                                        .width(260.dp)
                                        .height(176.dp)
                                        .comicPanelFrameShadow(cornerRadius = 12.dp, offsetDp = 3.dp)
                                        .clickable {
                                            if (isAdded) onOpenGuide(entry.id) else onAddGuide(entry)
                                        },
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        HalftoneDotBackdrop(
                                            modifier = Modifier.fillMaxSize(),
                                            dotColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.17f else 0.12f),
                                            spacingDp = 10f,
                                            fadeDirection = HalftoneFadeDirection.CORNER_RADIAL,
                                            maxDotRadiusDp = 1.7f,
                                        )
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(14.dp),
                                            verticalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Surface(
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    shape = RoundedCornerShape(4.dp),
                                                ) {
                                                    Text(
                                                        text = entry.publisher.uppercase(),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Black,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    )
                                                }
                                                entry.issueCountHint?.let { cnt ->
                                                    Text(
                                                        text = "$cnt key issues",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                            Text(
                                                text = entry.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.ExtraBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = entry.subtitle.orEmpty(),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End,
                                        ) {
                                            if (isImporting) {
                                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                            } else if (isAdded) {
                                                Text(
                                                    text = "OPEN GUIDE →",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Black,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            } else {
                                                Text(
                                                    text = "+ ADD HISTORY",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Black,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                        }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    SectionHeader(title = "Browse by Publisher (${state.catalogEntries.size})")
                }

                val rows = state.publisherSummaries.chunked(2)
                items(rows, key = { pair -> pair.joinToString("_") { it.name } }) { rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowItems.forEach { pub ->
                            CatalogFolderCard(
                                title = pub.name,
                                countLabel = "${pub.count} guides",
                                icon = Icons.Rounded.MenuBook,
                                onClick = { onOpenPublisher(pub.name) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // LEVEL 1: Inside Publisher -> Category Sections (Character Histories, Major Events, Teams, Master Orders, Creator Runs)
            state.browseSection == null -> {
                item { SectionHeader(title = "${state.browsePublisher} Collections") }
                items(state.sectionSummariesForPublisher, key = { it.name }) { sec ->
                    val icon = when (sec.name) {
                        "Character Histories" -> Icons.Rounded.Person
                        "Teams" -> Icons.Rounded.Groups
                        "Major Events" -> Icons.Rounded.AutoAwesome
                        else -> Icons.Rounded.MenuBook
                    }
                    ListItem(
                        modifier = Modifier.clickable { onOpenSection(sec.name) },
                        leadingContent = {
                            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        },
                        headlineContent = { Text(sec.name, fontWeight = FontWeight.Bold) },
                        supportingContent = { Text("${sec.count} reading guides") },
                        trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                    )
                }
            }

            // LEVEL 2: Inside Section -> Character / Subgroup folders if multiple exist, otherwise direct guide list!
            state.browseSubgroup == null && state.subgroupSummariesForSection.size > 1 -> {
                item {
                    SectionHeader(title = "${state.browsePublisher} • ${state.browseSection}")
                }
                items(state.subgroupSummariesForSection, key = { it.name }) { sub ->
                    ListItem(
                        modifier = Modifier.clickable { onOpenSubgroup(sub.name) },
                        leadingContent = {
                            Icon(
                                imageVector = if (state.browseSection == "Character Histories") {
                                    Icons.Rounded.Person
                                } else {
                                    Icons.Rounded.MenuBook
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        headlineContent = { Text(sub.name, fontWeight = FontWeight.SemiBold) },
                        supportingContent = { Text("${sub.count} guide(s)") },
                        trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                    )
                }
                // Also display any direct guides in this section with no subgroup
                val ungrouped = state.activeLeafGuides.filter { it.subgroup.isBlank() }
                if (ungrouped.isNotEmpty()) {
                    item { SectionHeader(title = "General Guides (${ungrouped.size})") }
                    items(ungrouped, key = { it.id }) { entry ->
                        CatalogEntryRow(
                            entry = entry,
                            isAdded = entry.id in importedGuideIds,
                            isImporting = entry.id in state.importingIds,
                            onAdd = { onAddGuide(entry) },
                            onOpen = { onOpenGuide(entry.id) },
                        )
                    }
                }
            }

            // LEVEL 3: Leaf Guide List for selected Publisher / Section / Character
            else -> {
                val leaf = state.activeLeafGuides
                item {
                    val heading = listOfNotNull(state.browseSubgroup, state.browseSection).firstOrNull() ?: "Guides"
                    SectionHeader(title = "$heading (${leaf.size})")
                }
                items(leaf, key = { it.id }) { entry ->
                    CatalogEntryRow(
                        entry = entry,
                        isAdded = entry.id in importedGuideIds,
                        isImporting = entry.id in state.importingIds,
                        onAdd = { onAddGuide(entry) },
                        onOpen = { onOpenGuide(entry.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CatalogFolderCard(
    title: String,
    countLabel: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isHero = LocalKomibusStyle.current == AppVisualStyle.COMIC_HERO
    val isDark = LocalKomibusIsDark.current
    Card(
        shape = RoundedCornerShape(12.dp),
        border = if (isHero) {
            BorderStroke(1.4.dp, if (isDark) MaterialTheme.colorScheme.outline else Color(0xFF161922))
        } else {
            null
        },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
            .height(92.dp)
            .comicPanelFrameShadow(cornerRadius = 12.dp, offsetDp = 3.dp)
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            HalftoneDotBackdrop(
                modifier = Modifier.fillMaxSize(),
                dotColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.15f else 0.10f),
                spacingDp = 9f,
                fadeDirection = HalftoneFadeDirection.CORNER_RADIAL,
                maxDotRadiusDp = 1.5f,
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = countLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun CatalogEntryRow(
    entry: GuideDirectoryEntry,
    isAdded: Boolean,
    isImporting: Boolean,
    onAdd: () -> Unit,
    onOpen: () -> Unit,
) {
    ListItem(
        modifier = Modifier.clickable {
            if (isAdded) onOpen() else onAdd()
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
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                }
                isAdded -> {
                    FilledTonalButton(
                        onClick = onOpen,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Open")
                    }
                }
                else -> {
                    OutlinedButton(
                        onClick = onAdd,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add")
                    }
                }
            }
        },
    )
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
        Box(modifier = Modifier.fillMaxSize()) {
            ComicPaperBackdrop(topHeightDp = 180f)
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(bottom = 32.dp),
            ) {
                state.guide?.let { guide ->
                    item {
                        val isHero = LocalKomibusStyle.current == AppVisualStyle.COMIC_HERO
                        val isDark = LocalKomibusIsDark.current
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            border = if (isHero) {
                                BorderStroke(1.5.dp, if (isDark) MaterialTheme.colorScheme.outline else Color(0xFF161922))
                            } else {
                                null
                            },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                                .comicPanelFrameShadow(cornerRadius = 14.dp, offsetDp = 3.dp),
                        ) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                HalftoneDotBackdrop(
                                    modifier = Modifier.matchParentSize(),
                                    dotColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.16f else 0.11f),
                                    spacingDp = 10f,
                                    fadeDirection = HalftoneFadeDirection.CORNER_RADIAL,
                                    maxDotRadiusDp = 1.6f,
                                )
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
