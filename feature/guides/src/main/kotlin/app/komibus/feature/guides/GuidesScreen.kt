package app.komibus.feature.guides

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.komibus.core.database.dao.ReadingGuideDao
import app.komibus.core.database.entity.toDomain
import app.komibus.core.model.GuideItemTier
import app.komibus.core.model.ReadingGuide
import app.komibus.core.model.ReadingGuideItem
import app.komibus.core.model.stableEntryId
import app.komibus.core.model.stableWorkId
import app.komibus.core.ui.components.KomibusEmptyStateCard
import app.komibus.engine.metadata.CommunityRepoSyncEngine
import app.komibus.engine.resolver.ResolvedIssueCandidate
import app.komibus.engine.resolver.SmartSourceResolver
import dagger.hilt.android.lifecycle.HiltViewModel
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
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class GuidesViewModel @Inject constructor(
    private val readingGuideDao: ReadingGuideDao,
    private val syncEngine: CommunityRepoSyncEngine,
) : ViewModel() {
    val guides: StateFlow<List<ReadingGuide>> = readingGuideDao.observeGuides()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _importError = MutableStateFlow<String?>(null)
    val importError: StateFlow<String?> = _importError.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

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
            runCatching { syncEngine.syncReadingGuideRepos() }
                .onSuccess { count ->
                    _statusMessage.value = if (count > 0) {
                        "Synced $count reading guide(s)."
                    } else {
                        "No reading guide repositories configured. Tap + or add a repo in Sources."
                    }
                }
                .onFailure { err ->
                    _statusMessage.value = "Sync failed: ${err.message ?: "Unknown error"}"
                }
            _isSyncing.value = false
        }
    }

    fun togglePin(guide: ReadingGuide) {
        viewModelScope.launch {
            readingGuideDao.setPinned(guide.id, !guide.isPinned)
        }
    }

    fun importJson(rawJson: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _importError.value = null
            syncEngine.importGuideJson(rawJson)
                .onSuccess { onSuccess() }
                .onFailure { _importError.value = it.message ?: "Invalid Reading Guide JSON" }
        }
    }

    fun loadSampleGuide() {
        importJson(SAMPLE_EVENT_GUIDE_JSON) {}
    }

    companion object {
        internal val SAMPLE_EVENT_GUIDE_JSON = """
            {
              "schemaVersion": 1,
              "id": "guide-krakoa-dawn-sample",
              "title": "House of X / Powers of X",
              "subtitle": "Classic alternating cross-series reading order — resolves each issue across your local files & sources",
              "tags": ["Event", "X-Men", "Sci-Fi"],
              "items": [
                {
                  "order": 1,
                  "tier": "CORE",
                  "canonical": {
                    "seriesTitle": "House of X",
                    "publisher": "Marvel",
                    "startYear": 2019,
                    "issueNumber": "1"
                  },
                  "note": "Start here — introduces Krakoa and the new status quo."
                },
                {
                  "order": 2,
                  "tier": "CORE",
                  "canonical": {
                    "seriesTitle": "Powers of X",
                    "publisher": "Marvel",
                    "startYear": 2019,
                    "issueNumber": "1"
                  },
                  "note": "Jumps across four timelines (Year 1, 10, 100, and 1000)."
                },
                {
                  "order": 3,
                  "tier": "CORE",
                  "canonical": {
                    "seriesTitle": "House of X",
                    "publisher": "Marvel",
                    "startYear": 2019,
                    "issueNumber": "2"
                  },
                  "note": "The Many Lives of Moira X."
                },
                {
                  "order": 4,
                  "tier": "CORE",
                  "canonical": {
                    "seriesTitle": "Powers of X",
                    "publisher": "Marvel",
                    "startYear": 2019,
                    "issueNumber": "2"
                  },
                  "note": "Connects Krakoa's mission to the Year 100 timeline."
                },
                {
                  "order": 5,
                  "tier": "TIE_IN",
                  "canonical": {
                    "seriesTitle": "Powers of X",
                    "publisher": "Marvel",
                    "startYear": 2019,
                    "issueNumber": "3"
                  },
                  "note": "Optional deeper timeline dive before House of X #3."
                },
                {
                  "order": 6,
                  "tier": "CORE",
                  "canonical": {
                    "seriesTitle": "House of X",
                    "publisher": "Marvel",
                    "startYear": 2019,
                    "issueNumber": "3"
                  },
                  "note": "The Mother Mold strike team launches."
                }
              ]
            }
        """.trimIndent()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuidesScreen(
    onOpenExtensions: () -> Unit,
    onOpenGuideDetail: (guideId: String) -> Unit = {},
    viewModel: GuidesViewModel = hiltViewModel(),
) {
    val guides by viewModel.guides.collectAsStateWithLifecycle()
    val importError by viewModel.importError.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showImportDialog by remember { mutableStateOf(false) }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Reading Guides", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = viewModel::syncRepos, enabled = !isSyncing) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Sync reading guide repos")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showImportDialog = true }) {
                Icon(Icons.Rounded.Add, contentDescription = "Import Reading Guide JSON")
            }
        },
    ) { innerPadding ->
        if (guides.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (importError != null) {
                    Text(
                        text = importError.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
                KomibusEmptyStateCard(
                    icon = Icons.Rounded.Map,
                    title = "Cross-series reading orders",
                    description = "Load a sample event guide in 1 tap, subscribe to a Reading Guide repo, or tap + to paste any JSON reading order. Komibus resolves each issue across your sources.",
                    ctaLabel = "Load Sample Event Guide",
                    onCtaClick = viewModel::loadSampleGuide,
                )
                TextButton(
                    onClick = onOpenExtensions,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Text("Or Subscribe to a Reading Guide Repo →")
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(guides, key = { it.id }) { guide ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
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
                            }
                            guide.subtitle?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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

    if (showImportDialog) {
        var jsonInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                viewModel.clearImportError()
                showImportDialog = false
            },
            title = { Text("Import Reading Guide JSON") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = jsonInput,
                        onValueChange = { jsonInput = it },
                        label = { Text("Paste portable Reading Guide JSON") },
                        minLines = 5,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (importError != null) {
                        Text(
                            text = importError.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = jsonInput.isNotBlank(),
                    onClick = { viewModel.importJson(jsonInput) { showImportDialog = false } },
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
