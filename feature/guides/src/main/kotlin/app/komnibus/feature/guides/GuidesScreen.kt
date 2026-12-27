package app.komnibus.feature.guides

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveDone
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.komnibus.core.database.dao.ReadingGuideDao
import app.komnibus.core.database.entity.toDomain
import app.komnibus.core.model.AppVisualStyle
import app.komnibus.core.model.GuideItemTier
import app.komnibus.core.model.ReadingGuide
import app.komnibus.core.model.ReadingGuideItem
import app.komnibus.core.model.stableEntryId
import app.komnibus.core.model.stableWorkId
import app.komnibus.core.ui.components.ComicPaperBackdrop
import app.komnibus.core.ui.components.HalftoneDotBackdrop
import app.komnibus.core.ui.components.HalftoneFadeDirection
import app.komnibus.core.ui.components.KomnibusEmptyStateCard
import app.komnibus.core.ui.components.KomnibusPageTitleBadge
import app.komnibus.core.ui.components.SectionHeader
import app.komnibus.core.ui.components.comicPanelFrameShadow
import app.komnibus.core.ui.theme.LocalKomnibusIsDark
import app.komnibus.core.ui.theme.LocalKomnibusStyle
import app.komnibus.engine.metadata.BuiltInGuidesDirectory
import app.komnibus.engine.metadata.CommunityRepoSyncEngine
import app.komnibus.engine.metadata.GuideDirectoryEntry
import app.komnibus.engine.resolver.GuideCoverResolver
import app.komnibus.engine.resolver.ResolvedIssueCandidate
import app.komnibus.engine.resolver.SmartSourceResolver
import coil3.compose.AsyncImage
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
    CATALOG,
    MY_GUIDES,
}

data class CatalogFolderSummary(
    val name: String,
    val count: Int,
)

data class GuidesCatalogUiState(
    val selectedTab: GuidesTab = GuidesTab.CATALOG,
    val catalogEntries: List<GuideDirectoryEntry> = emptyList(),
    val isLoadingCatalog: Boolean = false,
    val catalogError: String? = null,
    val searchQuery: String = "",
    val selectedVibe: String = "All Runs",
    val spotlightIndex: Int = 0,
    val coversByGuideId: Map<String, String> = emptyMap(),
    // Hierarchical drill-down browser state: Publisher -> Section -> Subgroup/Character
    val browsePublisher: String? = null,
    val browseSection: String? = null,
    val browseSubgroup: String? = null,
    val importingIds: Set<String> = emptySet(),
) {
    val curatedEditorialRuns: List<GuideDirectoryEntry>
        get() = catalogEntries.filter { it.isCuratedOffline }

    val moviePrepGuides: List<GuideDirectoryEntry>
        get() = curatedEditorialRuns.filter { it.isMovieGuide }

    val filteredEditorialRuns: List<GuideDirectoryEntry>
        get() = if (selectedVibe == "All Runs") {
            curatedEditorialRuns
        } else {
            curatedEditorialRuns.filter { it.vibeTag.equals(selectedVibe, ignoreCase = true) }
        }

    val activeSpotlight: GuideDirectoryEntry?
        get() {
            val pool = curatedEditorialRuns
            if (pool.isEmpty()) return null
            return pool[spotlightIndex.mod(pool.size)]
        }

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
                        entry.vibeTag.lowercase().contains(q) ||
                        entry.whyRead.lowercase().contains(q) ||
                        (entry.movieReleaseBadge?.lowercase()?.contains(q) == true) ||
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
    private val guideCoverResolver: GuideCoverResolver,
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
        prefetchCuratedCovers()
    }

    private fun prefetchCuratedCovers() {
        viewModelScope.launch {
            val curated = builtInDirectory.getCuratedOfflineEntries()
            for (entry in curated) {
                val query = entry.coverSearchQuery.ifBlank { entry.subgroup.ifBlank { entry.title } }
                val cover = guideCoverResolver.resolveCoverForSeries(query)
                if (!cover.isNullOrBlank()) {
                    _catalogState.update { st ->
                        st.copy(coversByGuideId = st.coversByGuideId + (entry.id to cover))
                    }
                }
            }
        }
    }

    fun ensureSavedGuideCover(guideId: String) {
        viewModelScope.launch {
            guideCoverResolver.ensureGuideCover(guideId)
        }
    }

    fun selectTab(tab: GuidesTab) {
        _catalogState.update { it.copy(selectedTab = tab) }
        if (tab == GuidesTab.CATALOG && !remoteLoaded && !_catalogState.value.isLoadingCatalog) {
            loadCatalog(forceRefresh = false)
        }
    }

    fun selectVibe(vibe: String) {
        _catalogState.update { it.copy(selectedVibe = vibe) }
    }

    fun cycleSpotlight() {
        _catalogState.update { it.copy(spotlightIndex = it.spotlightIndex + 1) }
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
                            catalogError = "Offline mode (showing curated staff-pick runs): ${err.message}",
                        )
                    }
                }
        }
    }

    fun importCatalogEntry(entry: GuideDirectoryEntry, onImported: ((String) -> Unit)? = null) {
        if (entry.id in _catalogState.value.importingIds) return
        viewModelScope.launch {
            _catalogState.update { it.copy(importingIds = it.importingIds + entry.id) }
            val prefetchedCover = _catalogState.value.coversByGuideId[entry.id]
            builtInDirectory.importEntry(entry, resolvedCoverUrl = prefetchedCover)
                .onSuccess { guideId ->
                    _statusMessage.value = "Added \"${entry.title}\" to My Guides"
                    viewModelScope.launch { guideCoverResolver.ensureGuideCover(guideId) }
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
            prefetchCuratedCovers()
            _statusMessage.value = if (repoCount > 0) {
                "Synced $repoCount custom guide(s) & refreshed built-in catalog."
            } else {
                "Refreshed 1,700+ Reading Guides catalog."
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
                builtInDirectory.importRawCbl(trimmed, fallbackTitle = fallbackName).map { guideId ->
                    viewModelScope.launch { guideCoverResolver.ensureGuideCover(guideId) }
                    1
                }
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

    val canStepBackInGuides = catalogState.searchQuery.isNotBlank() ||
        (catalogState.selectedTab == GuidesTab.CATALOG && catalogState.browsePublisher != null) ||
        catalogState.selectedTab == GuidesTab.MY_GUIDES

    BackHandler(enabled = canStepBackInGuides) {
        when {
            catalogState.searchQuery.isNotBlank() -> viewModel.updateSearchQuery("")
            catalogState.selectedTab == GuidesTab.CATALOG && catalogState.browsePublisher != null -> {
                viewModel.browseBackOneLevel()
            }
            catalogState.selectedTab == GuidesTab.MY_GUIDES -> viewModel.selectTab(GuidesTab.CATALOG)
        }
    }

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
                title = { KomnibusPageTitleBadge(title = "Guides", tag = "DISCOVER") },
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
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FilterChip(
                            selected = catalogState.selectedTab == GuidesTab.CATALOG,
                            onClick = { viewModel.selectTab(GuidesTab.CATALOG) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Explore, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("Discover Runs (${catalogState.catalogEntries.size})") },
                        )
                    }
                    item {
                        FilterChip(
                            selected = catalogState.selectedTab == GuidesTab.MY_GUIDES,
                            onClick = { viewModel.selectTab(GuidesTab.MY_GUIDES) },
                            label = { Text("My Guides (${guides.size})") },
                        )
                    }
                }

                when (catalogState.selectedTab) {
                    GuidesTab.MY_GUIDES -> {
                        if (guides.isEmpty()) {
                            KomnibusEmptyStateCard(
                                icon = Icons.Rounded.Map,
                                title = "No saved reading guides yet",
                                description = "Pick a staff-pick run from Discover Runs, browse 1,700+ reading orders, or import a .cbl file.",
                                ctaLabel = "Discover Runs",
                                onCtaClick = { viewModel.selectTab(GuidesTab.CATALOG) },
                                modifier = Modifier.padding(top = 16.dp),
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(guides, key = { it.id }) { guide ->
                                    LaunchedEffect(guide.id, guide.coverUrl) {
                                        if (guide.coverUrl.isNullOrBlank()) {
                                            viewModel.ensureSavedGuideCover(guide.id)
                                        }
                                    }
                                    val isHero = LocalKomnibusStyle.current == AppVisualStyle.COMIC_HERO
                                    val isDark = LocalKomnibusIsDark.current
                                    Card(
                                        shape = RoundedCornerShape(14.dp),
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
                                            .comicPanelFrameShadow(cornerRadius = 14.dp, offsetDp = 3.dp)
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
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(14.dp),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .width(66.dp)
                                                        .height(98.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.MenuBook,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(26.dp),
                                                    )
                                                    if (!guide.coverUrl.isNullOrBlank()) {
                                                        AsyncImage(
                                                            model = guide.coverUrl,
                                                            contentDescription = guide.title,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize(),
                                                        )
                                                    }
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Text(
                                                            text = guide.title,
                                                            style = MaterialTheme.typography.titleMedium,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f),
                                                        )
                                                        IconButton(
                                                            onClick = { viewModel.togglePin(guide) },
                                                            modifier = Modifier.size(34.dp),
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.PushPin,
                                                                contentDescription = if (guide.isPinned) "Unpin" else "Pin to Home",
                                                                tint = if (guide.isPinned) {
                                                                    MaterialTheme.colorScheme.primary
                                                                } else {
                                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                                },
                                                                modifier = Modifier.size(19.dp),
                                                            )
                                                        }
                                                        IconButton(
                                                            onClick = { viewModel.deleteGuide(guide) },
                                                            modifier = Modifier.size(34.dp),
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.DeleteOutline,
                                                                contentDescription = "Remove guide",
                                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                modifier = Modifier.size(19.dp),
                                                            )
                                                        }
                                                    }
                                                    guide.subtitle?.substringBefore("\n\n")?.let { lead ->
                                                        Text(
                                                            text = lead,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.height(8.dp))
                                                    Text(
                                                        text = "${guide.completedItems} / ${guide.totalItems} read • ${(guide.progressFraction * 100).toInt()}%",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                    LinearProgressIndicator(
                                                        progress = { guide.progressFraction },
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(top = 5.dp),
                                                    )
                                                }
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
                            placeholder = {
                                Text(
                                    text = "Search Doomsday, Hickman, Batman, Supergirl, noir...",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (catalogState.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                        )

                        if (catalogState.isLoadingCatalog) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }

                        catalogState.catalogError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                            )
                        }

                        if (catalogState.searchQuery.isNotBlank()) {
                            val matches = catalogState.searchResults
                            if (matches.isEmpty()) {
                                KomnibusEmptyStateCard(
                                    icon = Icons.Rounded.Search,
                                    title = "No matching guides found",
                                    description = "Try searching a character name (Batman, Daredevil), vibe (noir, cosmic), or event (Civil War, Secret Wars).",
                                    modifier = Modifier.padding(top = 12.dp),
                                )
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
                            CatalogHierarchyBrowser(
                                state = catalogState,
                                importedGuideIds = importedGuideIds,
                                onSelectVibe = viewModel::selectVibe,
                                onCycleSpotlight = viewModel::cycleSpotlight,
                                onOpenPublisher = viewModel::openPublisher,
                                onOpenSection = viewModel::openSection,
                                onOpenSubgroup = viewModel::openSubgroup,
                                onBackRoot = viewModel::browseBackToRoot,
                                onBackLevel = viewModel::browseBackOneLevel,
                                onAddGuide = { entry -> viewModel.importCatalogEntry(entry) },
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
            title = { Text("Import Reading Guide (.cbl or JSON)") },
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
    onSelectVibe: (String) -> Unit,
    onCycleSpotlight: () -> Unit,
    onOpenPublisher: (String) -> Unit,
    onOpenSection: (String) -> Unit,
    onOpenSubgroup: (String) -> Unit,
    onBackRoot: () -> Unit,
    onBackLevel: () -> Unit,
    onAddGuide: (GuideDirectoryEntry) -> Unit,
    onOpenGuide: (String) -> Unit,
) {
    val isHero = LocalKomnibusStyle.current == AppVisualStyle.COMIC_HERO
    val isDark = LocalKomnibusIsDark.current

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
            // LEVEL 0: Editorial Discovery Magazine Home
            state.browsePublisher == null -> {
                // 1. Hero Spotlight Banner ("Not sure what to read next?")
                state.activeSpotlight?.let { spotlight ->
                    item(key = "spotlight_${spotlight.id}") {
                        SpotlightHeroBanner(
                            entry = spotlight,
                            coverUrl = state.coversByGuideId[spotlight.id],
                            isAdded = spotlight.id in importedGuideIds,
                            isImporting = spotlight.id in state.importingIds,
                            onPrimaryAction = {
                                if (spotlight.id in importedGuideIds) onOpenGuide(spotlight.id) else onAddGuide(spotlight)
                            },
                            onNextPick = onCycleSpotlight,
                        )
                    }
                }

                // 1b. Dedicated Upcoming Movie Prep & Screen-to-Page Carousel
                if (state.moviePrepGuides.isNotEmpty()) {
                    item {
                        SectionHeader(title = "Read Before the Movie")
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(state.moviePrepGuides, key = { "movie_${it.id}" }) { entry ->
                                EditorialGuideCard(
                                    entry = entry,
                                    coverUrl = state.coversByGuideId[entry.id],
                                    isAdded = entry.id in importedGuideIds,
                                    isImporting = entry.id in state.importingIds,
                                    onClick = {
                                        if (entry.id in importedGuideIds) onOpenGuide(entry.id) else onAddGuide(entry)
                                    },
                                )
                            }
                        }
                    }
                }

                // 2. Pick a Vibe / Mood Shelf
                item {
                    SectionHeader(title = "Browse Runs by Vibe")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(BuiltInGuidesDirectory.VIBE_FILTERS, key = { it }) { vibe ->
                            FilterChip(
                                selected = state.selectedVibe == vibe,
                                onClick = { onSelectVibe(vibe) },
                                label = { Text(vibe) },
                            )
                        }
                    }
                }

                // 3. Rich Editorial Run Cards with Cover Art & "Why You Should Read It"
                val editorialRuns = state.filteredEditorialRuns
                if (editorialRuns.isNotEmpty()) {
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(editorialRuns, key = { it.id }) { entry ->
                                EditorialGuideCard(
                                    entry = entry,
                                    coverUrl = state.coversByGuideId[entry.id],
                                    isAdded = entry.id in importedGuideIds,
                                    isImporting = entry.id in state.importingIds,
                                    onClick = {
                                        if (entry.id in importedGuideIds) onOpenGuide(entry.id) else onAddGuide(entry)
                                    },
                                )
                            }
                        }
                    }
                }

                // 4. Publisher Directory with Editorial Descriptions
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    SectionHeader(title = "Explore by Publisher (${state.catalogEntries.size})")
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
                                description = BuiltInGuidesDirectory.publisherEditorialPitch(pub.name),
                                accentColor = Color(BuiltInGuidesDirectory.publisherAccentColor(pub.name)),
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

            // LEVEL 1: Inside Publisher -> Category Sections
            state.browseSection == null -> {
                item { SectionHeader(title = "${state.browsePublisher} Collections") }
                items(state.sectionSummariesForPublisher, key = { it.name }) { sec ->
                    val icon = when (sec.name) {
                        "Movie Prep" -> Icons.Rounded.Movie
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

            // LEVEL 2: Inside Publisher + Section -> Character/Subgroup Directory
            state.browseSubgroup == null && state.subgroupSummariesForSection.size > 1 -> {
                item { SectionHeader(title = "${state.browsePublisher} • ${state.browseSection}") }
                items(state.subgroupSummariesForSection, key = { it.name }) { sub ->
                    ListItem(
                        modifier = Modifier.clickable { onOpenSubgroup(sub.name) },
                        leadingContent = {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        },
                        headlineContent = { Text(sub.name, fontWeight = FontWeight.SemiBold) },
                        supportingContent = { Text("${sub.count} reading guides") },
                        trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                    )
                }
            }

            // LEVEL 3: Leaf Guide List
            else -> {
                val heading = listOfNotNull(state.browsePublisher, state.browseSection, state.browseSubgroup).joinToString(" › ")
                val leaf = state.activeLeafGuides
                item { SectionHeader(title = "$heading (${leaf.size})") }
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
private fun SpotlightHeroBanner(
    entry: GuideDirectoryEntry,
    coverUrl: String?,
    isAdded: Boolean,
    isImporting: Boolean,
    onPrimaryAction: () -> Unit,
    onNextPick: () -> Unit,
) {
    val isHero = LocalKomnibusStyle.current == AppVisualStyle.COMIC_HERO
    val accent = Color(entry.accentColorHex)

    Card(
        shape = RoundedCornerShape(16.dp),
        border = if (isHero) BorderStroke(1.8.dp, accent.copy(alpha = 0.85f)) else null,
        elevation = CardDefaults.cardElevation(defaultElevation = if (isHero) 5.dp else 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .comicPanelFrameShadow(cornerRadius = 16.dp, offsetDp = 4.dp)
            .clickable(onClick = onPrimaryAction),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (!coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .blur(20.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle),
                )
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xF0070910),
                                Color(0xD80B0F1A),
                                accent.copy(alpha = 0.42f),
                            ),
                        ),
                    ),
            )
            HalftoneDotBackdrop(
                modifier = Modifier.matchParentSize(),
                dotColor = accent.copy(alpha = 0.24f),
                spacingDp = 11f,
                fadeDirection = HalftoneFadeDirection.CORNER_RADIAL,
                maxDotRadiusDp = 1.9f,
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = Color(0xFFFFCC00),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, Color(0xFF101218)),
                        ) {
                            Text(
                                text = entry.movieReleaseBadge ?: "STAFF PICK",
                                color = Color(0xFF101218),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                        Surface(
                            color = accent.copy(alpha = 0.30f),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.7f)),
                            modifier = Modifier.weight(1f, fill = false),
                        ) {
                            Text(
                                text = "${entry.publisher.uppercase()} • ${entry.vibeTag.uppercase()}",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Surface(
                        onClick = onNextPick,
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Shuffle,
                                contentDescription = "Next staff pick",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "NEXT",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .width(92.dp)
                            .height(138.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(accent.copy(alpha = 0.28f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!coverUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = coverUrl,
                                contentDescription = entry.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = listOfNotNull(
                            entry.eraLabel,
                            entry.issueCountHint?.let { "$it key issues" },
                        ).joinToString(" • ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFFFD54F),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            text = entry.subtitle.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.86f),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (entry.whyRead.isNotBlank()) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.42f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "WHY YOU SHOULD READ IT",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.8.sp,
                                color = Color(0xFFFFCC00),
                            )
                            Text(
                                text = entry.whyRead,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.90f),
                                maxLines = 5,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Button(
                    onClick = onPrimaryAction,
                    enabled = !isImporting,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isImporting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Icon(
                            imageVector = if (isAdded) Icons.Rounded.PlayArrow else Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isAdded) "OPEN READING GUIDE" else "ADD TO MY GUIDES & START",
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorialGuideCard(
    entry: GuideDirectoryEntry,
    coverUrl: String?,
    isAdded: Boolean,
    isImporting: Boolean,
    onClick: () -> Unit,
) {
    val isHero = LocalKomnibusStyle.current == AppVisualStyle.COMIC_HERO
    val isDark = LocalKomnibusIsDark.current
    val accent = Color(entry.accentColorHex)

    Card(
        shape = RoundedCornerShape(14.dp),
        border = if (isHero) {
            BorderStroke(
                1.5.dp,
                if (isDark) accent.copy(alpha = 0.65f) else Color(0xFF161922),
            )
        } else {
            null
        },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .width(292.dp)
            .heightIn(min = 276.dp)
            .comicPanelFrameShadow(cornerRadius = 14.dp, offsetDp = 3.dp)
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top Hero Banner Strip with Cover Art + Blurred Backdrop + Halftone
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(106.dp),
            ) {
                if (!coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = coverUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(14.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xE0070910),
                                    accent.copy(alpha = 0.62f),
                                ),
                            ),
                        ),
                )
                HalftoneDotBackdrop(
                    modifier = Modifier.fillMaxSize(),
                    dotColor = Color.White.copy(alpha = 0.16f),
                    spacingDp = 9f,
                    fadeDirection = HalftoneFadeDirection.CORNER_RADIAL,
                    maxDotRadiusDp = 1.6f,
                )
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .aspectRatio(0.67f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!coverUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = coverUrl,
                                contentDescription = entry.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                Icons.Rounded.MenuBook,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                color = accent,
                                shape = RoundedCornerShape(4.dp),
                            ) {
                                Text(
                                    text = entry.publisher.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                )
                            }
                            if (!entry.movieReleaseBadge.isNullOrBlank()) {
                                Surface(
                                    color = Color(0xFFFFCC00),
                                    shape = RoundedCornerShape(4.dp),
                                ) {
                                    Text(
                                        text = entry.movieReleaseBadge.orEmpty(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Black,
                                        color = Color(0xFF101218),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                    )
                                }
                            } else {
                                entry.eraLabel?.let { era ->
                                    Text(
                                        text = era,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.85f),
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Bottom Editorial Pitch Body with subtle halftone
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 170.dp),
            ) {
                HalftoneDotBackdrop(
                    modifier = Modifier.matchParentSize(),
                    dotColor = accent.copy(alpha = if (isDark) 0.13f else 0.08f),
                    spacingDp = 10f,
                    fadeDirection = HalftoneFadeDirection.CORNER_RADIAL,
                    maxDotRadiusDp = 1.5f,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 170.dp)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "WHY READ IT",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.7.sp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = entry.whyRead.ifBlank { entry.subtitle.orEmpty() },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = listOfNotNull(
                                entry.vibeTag,
                                entry.issueCountHint?.let { "$it issues" },
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (isImporting) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text(
                                text = if (isAdded) "OPEN →" else "+ ADD RUN",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogFolderCard(
    title: String,
    countLabel: String,
    description: String,
    accentColor: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isHero = LocalKomnibusStyle.current == AppVisualStyle.COMIC_HERO
    val isDark = LocalKomnibusIsDark.current
    Card(
        shape = RoundedCornerShape(12.dp),
        border = if (isHero) {
            BorderStroke(1.4.dp, if (isDark) MaterialTheme.colorScheme.outline else Color(0xFF161922))
        } else {
            null
        },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
            .heightIn(min = 126.dp)
            .comicPanelFrameShadow(cornerRadius = 12.dp, offsetDp = 3.dp)
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            HalftoneDotBackdrop(
                modifier = Modifier.matchParentSize(),
                dotColor = accentColor.copy(alpha = if (isDark) 0.18f else 0.11f),
                spacingDp = 9f,
                fadeDirection = HalftoneFadeDirection.CORNER_RADIAL,
                maxDotRadiusDp = 1.5f,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 126.dp)
                    .padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .height(16.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(accentColor),
                        )
                        Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(18.dp))
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = description,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = countLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = entry.whyRead.ifBlank { entry.subtitle ?: "${entry.publisher} • ${entry.category}" },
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
    private val guideCoverResolver: GuideCoverResolver,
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
        viewModelScope.launch {
            guideCoverResolver.ensureGuideCover(guideId)
        }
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

    fun markAllCompleted(guideId: String, completed: Boolean) {
        viewModelScope.launch {
            readingGuideDao.setAllItemsCompleted(guideId, completed)
            readingGuideDao.recomputeProgress(guideId)
        }
    }

    fun exportGuideCbl(): Pair<String, String>? {
        val state = uiState.value
        val guide = state.guide ?: return null
        val xml = app.komnibus.engine.metadata.ReadingGuideExporter.exportToCblXml(guide, state.items)
        val safeName = guide.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "guide" }
        return "$safeName.cbl" to xml
    }

    fun exportGuideJson(): Pair<String, String>? {
        val state = uiState.value
        val guide = state.guide ?: return null
        val jsonText = app.komnibus.engine.metadata.ReadingGuideExporter.exportToJson(guide, state.items)
        val safeName = guide.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "guide" }
        return "$safeName.json" to jsonText
    }

    fun bindChosenIssue(guideId: String, itemId: String, workId: String, entryId: String, coverUrl: String?) {
        viewModelScope.launch {
            readingGuideDao.bindEntry(itemId, entryId)
            guideCoverResolver.bindCoverFromWorkIfMissing(guideId, workId, fallbackCoverUrl = coverUrl)
        }
    }

    fun resolveItem(item: ReadingGuideItem) {
        resolveJob?.cancel()
        _resolveState.value = GuideResolveSheetState(item = item, isResolving = true)
        resolveJob = viewModelScope.launch {
            val matches = try {
                resolver.resolve(item.canonical)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
                emptyList()
            }
            if (_resolveState.value.item?.id == item.id) {
                _resolveState.value = GuideResolveSheetState(
                    item = item,
                    isResolving = false,
                    candidates = matches,
                )
            }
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
        workKey: String?,
        workTitle: String?,
        coverUrl: String?,
    ) -> Unit,
    viewModel: GuideDetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(guideId) { viewModel.load(guideId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resolveState by viewModel.resolveState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showExportDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = { Text(state.guide?.title ?: "Reading Guide", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    state.guide?.let { guide ->
                        val allRead = guide.totalItems > 0 && guide.completedItems >= guide.totalItems
                        IconButton(onClick = { viewModel.markAllCompleted(guide.id, completed = !allRead) }) {
                            Icon(
                                imageVector = if (allRead) Icons.Rounded.RemoveDone else Icons.Rounded.DoneAll,
                                contentDescription = if (allRead) "Reset guide progress" else "Mark all issues read",
                            )
                        }
                        IconButton(onClick = { showExportDialog = true }) {
                            Icon(Icons.Rounded.Share, contentDescription = "Export or share guide")
                        }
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
                        val isHero = LocalKomnibusStyle.current == AppVisualStyle.COMIC_HERO
                        val isDark = LocalKomnibusIsDark.current
                        val hasCover = !guide.coverUrl.isNullOrBlank()
                        val parts = guide.subtitle.orEmpty().split("\n\nWhy Read It:", limit = 2)
                        val leadText = parts.firstOrNull()?.trim().orEmpty()
                        val whyReadText = parts.getOrNull(1)?.trim().orEmpty()

                        Card(
                            shape = RoundedCornerShape(16.dp),
                            border = if (isHero) {
                                BorderStroke(1.6.dp, if (isDark) MaterialTheme.colorScheme.outline else Color(0xFF161922))
                            } else {
                                null
                            },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                                .comicPanelFrameShadow(cornerRadius = 16.dp, offsetDp = 4.dp),
                        ) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (hasCover && isHero) {
                                    AsyncImage(
                                        model = guide.coverUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .matchParentSize()
                                            .blur(20.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .background(
                                                Brush.verticalGradient(
                                                    colors = listOf(
                                                        Color(0xE8070910),
                                                        Color(0xF20B0F1A),
                                                    ),
                                                ),
                                            ),
                                    )
                                }
                                HalftoneDotBackdrop(
                                    modifier = Modifier.matchParentSize(),
                                    dotColor = if (hasCover && isHero) {
                                        Color.White.copy(alpha = 0.12f)
                                    } else {
                                        MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.16f else 0.11f)
                                    },
                                    spacingDp = 10f,
                                    fadeDirection = HalftoneFadeDirection.CORNER_RADIAL,
                                    maxDotRadiusDp = 1.6f,
                                )
                                val fg = if (hasCover && isHero) Color.White else MaterialTheme.colorScheme.onSurface
                                val subFg = if (hasCover && isHero) Color.White.copy(alpha = 0.82f) else MaterialTheme.colorScheme.onSurfaceVariant

                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(86.dp)
                                                .height(128.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.MenuBook,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(30.dp),
                                            )
                                            if (hasCover) {
                                                AsyncImage(
                                                    model = guide.coverUrl,
                                                    contentDescription = guide.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            }
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = guide.title,
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Black,
                                                color = fg,
                                            )
                                            if (leadText.isNotBlank()) {
                                                Text(
                                                    text = leadText,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = subFg,
                                                )
                                            }
                                        }
                                    }

                                    if (whyReadText.isNotBlank()) {
                                        Surface(
                                            color = if (hasCover && isHero) Color.Black.copy(alpha = 0.36f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                            shape = RoundedCornerShape(10.dp),
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                            ) {
                                                Text(
                                                    text = "WHY YOU SHOULD READ IT",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Black,
                                                    color = if (hasCover && isHero) Color(0xFFFFCC00) else MaterialTheme.colorScheme.primary,
                                                    letterSpacing = 0.7.sp,
                                                )
                                                Text(
                                                    text = whyReadText,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = fg,
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${guide.completedItems} of ${guide.totalItems} read • ${(guide.progressFraction * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = fg,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        FilterChip(
                                            selected = state.coreOnly,
                                            onClick = viewModel::toggleCoreOnly,
                                            label = { Text("Core Only", maxLines = 1, softWrap = false) },
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { guide.progressFraction },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    val nextUnread = state.visibleItems.firstOrNull { !it.isCompleted }
                                    if (nextUnread != null) {
                                        Button(
                                            onClick = { viewModel.resolveItem(nextUnread) },
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (guide.completedItems == 0) {
                                                    "Start: ${nextUnread.canonical.seriesTitle} #${nextUnread.canonical.issueNumber}"
                                                } else {
                                                    "Continue: ${nextUnread.canonical.seriesTitle} #${nextUnread.canonical.issueNumber}"
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                items(state.visibleItems, key = { it.id }) { item ->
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
                                text = "${item.orderIndex}. ${item.canonical.seriesTitle} #${item.canonical.issueNumber}",
                                fontWeight = if (item.tier == GuideItemTier.CORE) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                        supportingContent = {
                            Column {
                                Text(
                                    text = listOfNotNull(
                                        item.tier.name,
                                        item.canonical.startYear?.toString(),
                                        item.canonical.publisher,
                                    ).joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                )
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

    if (showExportDialog && state.guide != null) {
        val guideTitle = state.guide!!.title
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text("Export Reading Guide") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Share \"$guideTitle\" as a standard ComicRack .cbl XML list or portable Komnibus JSON.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = {
                            showExportDialog = false
                            viewModel.exportGuideCbl()?.let { (name, xml) ->
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/xml"
                                    putExtra(Intent.EXTRA_SUBJECT, name)
                                    putExtra(Intent.EXTRA_TEXT, xml)
                                }
                                runCatching { context.startActivity(Intent.createChooser(intent, "Export $name")) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Share as .cbl (XML)")
                    }
                    OutlinedButton(
                        onClick = {
                            showExportDialog = false
                            viewModel.exportGuideJson()?.let { (name, jsonText) ->
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/json"
                                    putExtra(Intent.EXTRA_SUBJECT, name)
                                    putExtra(Intent.EXTRA_TEXT, jsonText)
                                }
                                runCatching { context.startActivity(Intent.createChooser(intent, "Export $name")) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Share as .json")
                    }
                    TextButton(
                        onClick = {
                            showExportDialog = false
                            viewModel.exportGuideCbl()?.let { (name, xml) ->
                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cb?.setPrimaryClip(ClipData.newPlainText(name, xml))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Copy .cbl XML to Clipboard")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showExportDialog = false }) {
                    Text("Close")
                }
            },
        )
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
                                    viewModel.bindChosenIssue(
                                        guideId = guideId,
                                        itemId = activeItem.id,
                                        workId = resolvedWorkId,
                                        entryId = resolvedEntryId,
                                        coverUrl = candidate.coverUrl,
                                    )
                                    onOpenReader(
                                        candidate.sourceId,
                                        resolvedWorkId,
                                        resolvedEntryId,
                                        candidate.entryKey,
                                        candidate.entryTitle,
                                        guideId,
                                        activeItem.id,
                                        candidate.workKey,
                                        candidate.workTitle,
                                        candidate.coverUrl,
                                    )
                                },
                                headlineContent = {
                                    Text(
                                        text = candidate.entryTitle,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                supportingContent = {
                                    Text(
                                        text = "${candidate.sourceName} • ${candidate.workTitle}",
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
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
