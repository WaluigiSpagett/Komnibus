package app.komibus.feature.pulllist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.komibus.core.database.dao.PullListDao
import app.komibus.core.database.entity.toDomain
import app.komibus.core.database.entity.toEntity
import app.komibus.core.model.PullReleaseItem
import app.komibus.core.model.PullRule
import app.komibus.core.model.PullRuleKind
import app.komibus.core.ui.components.HalftoneDotBackdrop
import app.komibus.core.ui.components.KomibusEmptyStateCard
import app.komibus.core.ui.components.KomibusPageTitleBadge
import app.komibus.core.ui.components.SectionHeader
import app.komibus.engine.metadata.BuiltInCalendarFetcher
import app.komibus.engine.metadata.CommunityRepoSyncEngine
import app.komibus.engine.resolver.ResolvedIssueCandidate
import app.komibus.engine.resolver.SmartSourceResolver
import coil3.compose.AsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject

enum class PullListTab {
    RELEASES,
    RULES,
}

enum class CalendarFilter(val label: String) {
    ALL("All"),
    THIS_WEEK("This Week"),
    NEXT_WEEK("Next Week"),
    COMICS("Comics"),
    MANGA("Manga"),
    MY_PULLS("My Pulls"),
}

data class PullListUiState(
    val selectedTab: PullListTab = PullListTab.RELEASES,
    val selectedFilter: CalendarFilter = CalendarFilter.ALL,
    val searchQuery: String = "",
    val rules: List<PullRule> = emptyList(),
    val releases: List<PullReleaseItem> = emptyList(),
    val isSyncing: Boolean = false,
) {
    val visibleReleases: List<PullReleaseItem>
        get() {
            val today = LocalDate.now()
            val thisWed = BuiltInCalendarFetcher.computeCurrentNcbdWednesday(today).toString()
            val nextWed = BuiltInCalendarFetcher.computeCurrentNcbdWednesday(today).plusWeeks(1).toString()
            val q = searchQuery.trim().lowercase()

            return releases.asSequence()
                .filter { item ->
                    when (selectedFilter) {
                        CalendarFilter.ALL -> true
                        CalendarFilter.THIS_WEEK -> item.releaseDateIso == thisWed
                        CalendarFilter.NEXT_WEEK -> item.releaseDateIso >= nextWed
                        CalendarFilter.COMICS -> !item.id.startsWith("anilist-")
                        CalendarFilter.MANGA -> item.id.startsWith("anilist-")
                        CalendarFilter.MY_PULLS -> item.matchedRuleId != null
                    }
                }
                .filter { item ->
                    if (q.isEmpty()) true else {
                        item.title.lowercase().contains(q) ||
                            item.canonical.seriesTitle.lowercase().contains(q) ||
                            (item.canonical.publisher?.lowercase()?.contains(q) == true) ||
                            item.releaseDateIso.contains(q)
                    }
                }
                .toList()
        }
}

data class ResolveSheetState(
    val release: PullReleaseItem? = null,
    val isResolving: Boolean = false,
    val candidates: List<ResolvedIssueCandidate> = emptyList(),
)

@HiltViewModel
class PullListViewModel @Inject constructor(
    private val pullListDao: PullListDao,
    private val syncEngine: CommunityRepoSyncEngine,
    private val resolver: SmartSourceResolver,
) : ViewModel() {

    private val selectedTab = MutableStateFlow(PullListTab.RELEASES)
    private val selectedFilter = MutableStateFlow(CalendarFilter.ALL)
    private val searchQuery = MutableStateFlow("")
    private val isSyncing = MutableStateFlow(false)

    private val filterInputs = combine(selectedTab, selectedFilter, searchQuery) { tab, filter, q ->
        Triple(tab, filter, q)
    }

    val uiState: StateFlow<PullListUiState> = combine(
        filterInputs,
        pullListDao.observeRules(),
        pullListDao.observeReleases(),
        isSyncing,
    ) { (tab, filter, q), rules, releases, syncing ->
        PullListUiState(
            selectedTab = tab,
            selectedFilter = filter,
            searchQuery = q,
            rules = rules.map { it.toDomain() },
            releases = releases.map { it.toDomain() },
            isSyncing = syncing,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PullListUiState())

    private val _resolveState = MutableStateFlow(ResolveSheetState())
    val resolveState: StateFlow<ResolveSheetState> = _resolveState.asStateFlow()
    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()
    private var resolveJob: Job? = null

    init {
        viewModelScope.launch {
            val existing = pullListDao.observeReleases().first()
            if (existing.isEmpty()) {
                syncMetadataRepos(silentIfEmpty = true)
            }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun selectTab(tab: PullListTab) {
        selectedTab.value = tab
    }

    fun selectFilter(filter: CalendarFilter) {
        selectedFilter.value = filter
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun syncMetadataRepos(silentIfEmpty: Boolean = false) {
        if (isSyncing.value) return
        viewModelScope.launch {
            isSyncing.value = true
            runCatching { syncEngine.syncMetadataRepos() }
                .onSuccess { count ->
                    if (count > 0) {
                        _statusMessage.value = "Updated $count upcoming comic & manga releases."
                    } else if (!silentIfEmpty) {
                        _statusMessage.value = "Could not reach live calendar feeds. Check your connection."
                    }
                }
                .onFailure { err ->
                    if (!silentIfEmpty) {
                        _statusMessage.value = "Calendar sync failed: ${err.message}"
                    }
                }
            isSyncing.value = false
        }
    }

    fun quickToggleFollowSeries(release: PullReleaseItem) {
        val series = release.canonical.seriesTitle.trim()
        if (series.isEmpty()) return
        viewModelScope.launch {
            val rules = pullListDao.observeRules().first()
            val existing = rules.firstOrNull {
                it.kind == PullRuleKind.SERIES && it.targetKey.equals(series, ignoreCase = true)
            }
            if (existing != null) {
                pullListDao.deleteRule(existing.id)
                runCatching { syncEngine.rematchCachedReleases() }
                _statusMessage.value = "Unfollowed $series"
            } else {
                pullListDao.upsertRule(
                    PullRule(
                        id = UUID.randomUUID().toString(),
                        kind = PullRuleKind.SERIES,
                        targetKey = series.lowercase(),
                        displayName = series,
                        autoDownload = false,
                        createdAtEpochMs = System.currentTimeMillis(),
                    ).toEntity(),
                )
                runCatching { syncEngine.rematchCachedReleases() }
                _statusMessage.value = "Following $series in your Pull List"
            }
        }
    }

    fun addRule(kind: PullRuleKind, target: String, autoDownload: Boolean) {
        val cleaned = target.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            pullListDao.upsertRule(
                PullRule(
                    id = UUID.randomUUID().toString(),
                    kind = kind,
                    targetKey = cleaned.lowercase(),
                    displayName = cleaned,
                    autoDownload = autoDownload,
                    createdAtEpochMs = System.currentTimeMillis(),
                ).toEntity(),
            )
            runCatching { syncEngine.rematchCachedReleases() }
            _statusMessage.value = "Now following \"$cleaned\""
        }
    }

    fun deleteRule(ruleId: String) {
        viewModelScope.launch {
            pullListDao.deleteRule(ruleId)
            runCatching { syncEngine.rematchCachedReleases() }
        }
    }

    fun resolveRelease(release: PullReleaseItem) {
        resolveJob?.cancel()
        _resolveState.value = ResolveSheetState(release = release, isResolving = true)
        resolveJob = viewModelScope.launch {
            val matches = runCatching { resolver.resolve(release.canonical) }.getOrDefault(emptyList())
            _resolveState.value = ResolveSheetState(
                release = release,
                isResolving = false,
                candidates = matches,
            )
        }
    }

    fun dismissResolve() {
        resolveJob?.cancel()
        _resolveState.value = ResolveSheetState()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullListScreen(
    onOpenExtensions: () -> Unit,
    onOpenWorkDetail: (sourceId: String, workKey: String) -> Unit = { _, _ -> },
    viewModel: PullListViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resolveState by viewModel.resolveState.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showAddRuleDialog by remember { mutableStateOf(false) }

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
                title = { KomibusPageTitleBadge(title = "Pull List", tag = "NCBD") },
                actions = {
                    IconButton(onClick = { viewModel.syncMetadataRepos(silentIfEmpty = false) }, enabled = !state.isSyncing) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh upcoming calendar")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddRuleDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Follow series, character, or creator")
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
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = state.selectedTab == PullListTab.RELEASES,
                        onClick = { viewModel.selectTab(PullListTab.RELEASES) },
                        label = { Text("Calendar (${state.releases.size})") },
                    )
                }
                item {
                    FilterChip(
                        selected = state.selectedTab == PullListTab.RULES,
                        onClick = { viewModel.selectTab(PullListTab.RULES) },
                        label = { Text("Following (${state.rules.size})") },
                    )
                }
            }

            when (state.selectedTab) {
                PullListTab.RELEASES -> {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = viewModel::updateSearchQuery,
                        placeholder = { Text("Search upcoming comics, manga, DC, Marvel...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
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

                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(CalendarFilter.entries, key = { it.name }) { filter ->
                            FilterChip(
                                selected = state.selectedFilter == filter,
                                onClick = { viewModel.selectFilter(filter) },
                                label = { Text(filter.label) },
                            )
                        }
                    }

                    if (state.isSyncing && state.releases.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(36.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = "Fetching live NCBD comic & manga releases...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        val items = state.visibleReleases
                        if (items.isEmpty()) {
                            if (state.releases.isEmpty()) {
                                KomibusEmptyStateCard(
                                    icon = Icons.Rounded.CalendarMonth,
                                    title = "Live comic & manga release calendar",
                                    description = "Fetch this week's & next week's New Comic Book Day drops plus trending releasing manga — no setup or API keys required.",
                                    ctaLabel = "Fetch Live Calendar",
                                    onCtaClick = { viewModel.syncMetadataRepos(silentIfEmpty = false) },
                                    modifier = Modifier.padding(top = 12.dp),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(32.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (state.selectedFilter == CalendarFilter.MY_PULLS) {
                                            "No releases match your Followed list yet. Tap the bookmark icon on any comic to follow it."
                                        } else {
                                            "No releases match this filter."
                                        },
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(bottom = 88.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                items(items, key = { it.id }) { release ->
                                    val isPulled = release.matchedRuleId != null
                                    ListItem(
                                        modifier = Modifier.clickable { viewModel.resolveRelease(release) },
                                        leadingContent = {
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 44.dp, height = 64.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (!release.coverUrl.isNullOrBlank()) {
                                                    AsyncImage(
                                                        model = release.coverUrl,
                                                        contentDescription = release.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                } else {
                                                    Icon(
                                                        Icons.Rounded.AutoStories,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                }
                                            }
                                        },
                                        headlineContent = {
                                            Text(
                                                text = release.title,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        supportingContent = {
                                            Text(
                                                listOfNotNull(
                                                    release.canonical.publisher,
                                                    release.releaseDateIso,
                                                ).joinToString(" • "),
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                        },
                                        trailingContent = {
                                            IconButton(onClick = { viewModel.quickToggleFollowSeries(release) }) {
                                                Icon(
                                                    imageVector = if (isPulled) {
                                                        Icons.Rounded.BookmarkAdded
                                                    } else {
                                                        Icons.Rounded.BookmarkAdd
                                                    },
                                                    contentDescription = if (isPulled) "Following" else "Follow series",
                                                    tint = if (isPulled) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                PullListTab.RULES -> {
                    if (state.rules.isEmpty()) {
                        KomibusEmptyStateCard(
                            icon = Icons.Rounded.NotificationsActive,
                            title = "Not following anything yet",
                            description = "Tap the bookmark icon on any comic in the Calendar tab, or tap + to follow a series, character, creator, or publisher.",
                            ctaLabel = "Add Pull Rule",
                            onCtaClick = { showAddRuleDialog = true },
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 88.dp),
                        ) {
                            item { SectionHeader(title = "Followed Series, Characters & Creators") }
                            items(state.rules, key = { it.id }) { rule ->
                                ListItem(
                                    headlineContent = { Text(rule.displayName, fontWeight = FontWeight.SemiBold) },
                                    supportingContent = {
                                        Text(
                                            buildString {
                                                append(rule.kind.name)
                                                if (rule.autoDownload) append(" • Auto-Download")
                                            },
                                        )
                                    },
                                    trailingContent = {
                                        IconButton(onClick = { viewModel.deleteRule(rule.id) }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Unfollow")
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

    if (resolveState.release != null) {
        ModalBottomSheet(onDismissRequest = viewModel::dismissResolve) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = resolveState.release?.title.orEmpty(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                when {
                    resolveState.isResolving -> {
                        CircularProgressIndicator(modifier = Modifier.padding(16.dp))
                    }
                    resolveState.candidates.isEmpty() -> {
                        Text(
                            text = "No matching issue found across your enabled local or extension sources yet. You can follow this series with the bookmark icon or add more sources.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 24.dp),
                        )
                    }
                    else -> {
                        resolveState.candidates.forEach { candidate ->
                            ListItem(
                                modifier = Modifier.clickable {
                                    viewModel.dismissResolve()
                                    onOpenWorkDetail(candidate.sourceId, candidate.workKey)
                                },
                                headlineContent = { Text(candidate.entryTitle, fontWeight = FontWeight.SemiBold) },
                                supportingContent = {
                                    Text("${candidate.sourceName} • ${candidate.workTitle} (${(candidate.confidence * 100).toInt()}% match)")
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddRuleDialog) {
        AddPullRuleDialog(
            onDismiss = { showAddRuleDialog = false },
            onConfirm = { kind, target, autoDownload ->
                viewModel.addRule(kind, target, autoDownload)
                showAddRuleDialog = false
            },
        )
    }
}

@Composable
private fun AddPullRuleDialog(
    onDismiss: () -> Unit,
    onConfirm: (PullRuleKind, String, Boolean) -> Unit,
) {
    var selectedKind by remember { mutableStateOf(PullRuleKind.SERIES) }
    var target by remember { mutableStateOf("") }
    var autoDownload by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to Pull List") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(PullRuleKind.SERIES, PullRuleKind.CHARACTER).forEach { kind ->
                        FilterChip(
                            selected = selectedKind == kind,
                            onClick = { selectedKind = kind },
                            label = { Text(kind.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(PullRuleKind.CREATOR, PullRuleKind.PUBLISHER).forEach { kind ->
                        FilterChip(
                            selected = selectedKind == kind,
                            onClick = { selectedKind = kind },
                            label = { Text(kind.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it },
                    label = { Text("Name (e.g. Absolute Batman, Jonathan Hickman)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Auto-download when available")
                    Switch(checked = autoDownload, onCheckedChange = { autoDownload = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = target.isNotBlank(),
                onClick = { onConfirm(selectedKind, target, autoDownload) },
            ) {
                Text("Follow")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
