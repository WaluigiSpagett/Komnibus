package app.komnibus.feature.pulllist

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import app.komnibus.core.database.dao.PullListDao
import app.komnibus.core.database.entity.toDomain
import app.komnibus.core.database.entity.toEntity
import app.komnibus.core.datastore.UserPreferencesRepository
import app.komnibus.core.model.PullReleaseItem
import app.komnibus.core.model.PullRule
import app.komnibus.core.model.PullRuleKind
import app.komnibus.core.ui.components.ComicPaperBackdrop
import app.komnibus.core.ui.components.HalftoneDotBackdrop
import app.komnibus.core.ui.components.HalftoneFadeDirection
import app.komnibus.core.ui.components.KomnibusEmptyStateCard
import app.komnibus.core.ui.components.KomnibusPageTitleBadge
import app.komnibus.core.ui.components.SectionHeader
import app.komnibus.engine.metadata.BuiltInCalendarFetcher
import app.komnibus.engine.metadata.CommunityRepoSyncEngine
import app.komnibus.engine.metadata.ReleaseNotificationManager
import app.komnibus.engine.resolver.ResolvedIssueCandidate
import app.komnibus.engine.resolver.SmartSourceResolver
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
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

enum class PullListTab {
    RELEASES,
    RULES,
}

enum class CalendarFilter(val label: String) {
    ALL("All Year"),
    THIS_WEEK("This Week"),
    NEXT_WEEK("Next Week"),
    COMICS("Comics"),
    MANGA("Manga"),
    MY_PULLS("My Pulls"),
    ALERTS("Alerts"),
}

data class PullListUiState(
    val selectedTab: PullListTab = PullListTab.RELEASES,
    val selectedFilter: CalendarFilter = CalendarFilter.ALL,
    val selectedMonthIso: String? = null, // e.g. "2027-01"
    val searchQuery: String = "",
    val rules: List<PullRule> = emptyList(),
    val releases: List<PullReleaseItem> = emptyList(),
    val isSyncing: Boolean = false,
    val releaseAlertsEnabled: Boolean = false,
    val alertedReleaseIds: Set<String> = emptySet(),
) {
    val availableMonths: List<String>
        get() {
            val minMonth = YearMonth.now().toString()
            return releases
                .asSequence()
                .mapNotNull { it.releaseDateIso.take(7).takeIf { ym -> ym.length == 7 && ym[4] == '-' && ym >= minMonth } }
                .distinct()
                .sorted()
                .toList()
        }

    val visibleReleases: List<PullReleaseItem>
        get() {
            val today = LocalDate.now()
            val thisWed = BuiltInCalendarFetcher.computeCurrentNcbdWednesday(today).toString()
            val nextWed = BuiltInCalendarFetcher.computeCurrentNcbdWednesday(today).plusWeeks(1).toString()
            val q = searchQuery.trim().lowercase()

            return releases.asSequence()
                .filter { item ->
                    selectedMonthIso == null || item.releaseDateIso.startsWith(selectedMonthIso)
                }
                .filter { item ->
                    when (selectedFilter) {
                        CalendarFilter.ALL -> true
                        CalendarFilter.THIS_WEEK -> {
                            val d = runCatching { LocalDate.parse(item.releaseDateIso.take(10)) }.getOrNull()
                            val base = BuiltInCalendarFetcher.computeCurrentNcbdWednesday(today)
                            d != null && java.time.temporal.ChronoUnit.DAYS.between(base, d) in -3L..3L
                        }
                        CalendarFilter.NEXT_WEEK -> {
                            val d = runCatching { LocalDate.parse(item.releaseDateIso.take(10)) }.getOrNull()
                            val base = BuiltInCalendarFetcher.computeCurrentNcbdWednesday(today).plusWeeks(1)
                            d != null && java.time.temporal.ChronoUnit.DAYS.between(base, d) in -3L..3L
                        }
                        CalendarFilter.COMICS -> !item.id.startsWith("anilist-")
                        CalendarFilter.MANGA -> item.id.startsWith("anilist-")
                        CalendarFilter.MY_PULLS -> item.matchedRuleId != null
                        CalendarFilter.ALERTS -> item.id in alertedReleaseIds || item.matchedRuleId != null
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
                // Sort chronologically ascending (soonest upcoming drops first!)
                .sortedWith(compareBy<PullReleaseItem> { it.releaseDateIso }.thenBy { it.title.lowercase() })
                .toList()
        }

    val groupedByDate: List<Pair<String, List<PullReleaseItem>>>
        get() = visibleReleases.groupBy { it.releaseDateIso }.entries.map { it.key to it.value }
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
    private val preferencesRepository: UserPreferencesRepository,
    private val notificationManager: ReleaseNotificationManager,
) : ViewModel() {

    private val selectedTab = MutableStateFlow(PullListTab.RELEASES)
    private val selectedFilter = MutableStateFlow(CalendarFilter.ALL)
    private val selectedMonthIso = MutableStateFlow<String?>(null)
    private val searchQuery = MutableStateFlow("")
    private val isSyncing = MutableStateFlow(false)

    private data class FilterInputs(
        val tab: PullListTab,
        val filter: CalendarFilter,
        val monthIso: String?,
        val query: String,
    )

    private val filterInputs = combine(selectedTab, selectedFilter, selectedMonthIso, searchQuery) { tab, filter, month, q ->
        FilterInputs(tab, filter, month, q)
    }

    val uiState: StateFlow<PullListUiState> = combine(
        filterInputs,
        pullListDao.observeRules(),
        pullListDao.observeReleases(),
        isSyncing,
        preferencesRepository.preferences,
    ) { filters, rules, releases, syncing, prefs ->
        PullListUiState(
            selectedTab = filters.tab,
            selectedFilter = filters.filter,
            selectedMonthIso = filters.monthIso,
            searchQuery = filters.query,
            rules = rules.map { it.toDomain() },
            releases = releases.map { it.toDomain() },
            isSyncing = syncing,
            releaseAlertsEnabled = prefs.releaseAlertsEnabled,
            alertedReleaseIds = prefs.alertedReleaseIds,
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
            // Auto-fetch full-year calendar if empty or only holding the old 2-week set
            val months = existing.mapNotNull { it.releaseDateIso.take(7) }.distinct()
            if (existing.isEmpty() || months.size <= 1) {
                syncMetadataRepos(silentIfEmpty = true)
            }
        }
    }

    fun hasNotificationPermission(): Boolean = notificationManager.hasNotificationPermission()

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun selectTab(tab: PullListTab) {
        selectedTab.value = tab
    }

    fun selectFilter(filter: CalendarFilter) {
        selectedFilter.value = filter
        if (filter == CalendarFilter.THIS_WEEK || filter == CalendarFilter.NEXT_WEEK) {
            selectedMonthIso.value = null
        }
    }

    fun selectMonth(monthIso: String?) {
        selectedMonthIso.value = monthIso
        if (monthIso != null && (selectedFilter.value == CalendarFilter.THIS_WEEK || selectedFilter.value == CalendarFilter.NEXT_WEEK)) {
            selectedFilter.value = CalendarFilter.ALL
        }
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
                        _statusMessage.value = "Loaded $count solicited releases across the year."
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

    fun setReleaseAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            notificationManager.setAlertsEnabled(enabled)
            _statusMessage.value = if (enabled) {
                "Release-day notifications enabled!"
            } else {
                "Release-day notifications paused."
            }
        }
    }

    fun sendTestNotification() {
        val posted = notificationManager.sendTestNotification()
        _statusMessage.value = if (posted) {
            "Test notification sent!"
        } else {
            "Notification permission not granted yet."
        }
    }

    fun toggleReleaseAlert(release: PullReleaseItem) {
        viewModelScope.launch {
            val added = preferencesRepository.toggleAlertedRelease(release.id)
            if (added && !uiState.value.releaseAlertsEnabled) {
                notificationManager.setAlertsEnabled(true)
            }
            _statusMessage.value = if (added) {
                "Release alert set for ${release.title} (${release.releaseDateIso})"
            } else {
                "Removed release alert for ${release.title}"
            }
        }
    }

    fun quickToggleFollowSeries(release: PullReleaseItem) {
        val series = release.canonical.seriesTitle.trim()
        if (series.isEmpty()) return
        viewModelScope.launch {
            val rules = pullListDao.observeRules().first()
            val existing = rules.firstOrNull { rule ->
                (release.matchedRuleId != null && rule.id == release.matchedRuleId) ||
                    (rule.kind == PullRuleKind.SERIES && rule.targetKey.equals(series, ignoreCase = true))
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
            val matches = try {
                resolver.resolve(release.canonical)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
                emptyList()
            }
            if (_resolveState.value.release?.id == release.id) {
                _resolveState.value = ResolveSheetState(
                    release = release,
                    isResolving = false,
                    candidates = matches,
                )
            }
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
    var showAlertsSheet by remember { mutableStateOf(false) }
    var pendingAlertRelease by remember { mutableStateOf<PullReleaseItem?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.setReleaseAlertsEnabled(true)
            pendingAlertRelease?.let { rel ->
                viewModel.toggleReleaseAlert(rel)
                pendingAlertRelease = null
            }
        } else {
            pendingAlertRelease = null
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
                title = { KomnibusPageTitleBadge(title = "Pull List", tag = "WEEKLY") },
                actions = {
                    IconButton(onClick = { showAlertsSheet = true }) {
                        Icon(
                            imageVector = if (state.releaseAlertsEnabled) {
                                Icons.Rounded.NotificationsActive
                            } else {
                                Icons.Rounded.NotificationsNone
                            },
                            contentDescription = "Release Alerts",
                            tint = if (state.releaseAlertsEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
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
                            placeholder = {
                                Text(
                                    text = "Search upcoming comics, manga, DC, Marvel...",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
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
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(CalendarFilter.entries, key = { it.name }) { filter ->
                                FilterChip(
                                    selected = state.selectedFilter == filter && state.selectedMonthIso == null,
                                    onClick = { viewModel.selectFilter(filter) },
                                    label = { Text(filter.label) },
                                )
                            }
                        }

                        // Jump-to-Month pills across the full year!
                        if (state.availableMonths.size > 1) {
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                item {
                                    FilterChip(
                                        selected = state.selectedMonthIso == null,
                                        onClick = { viewModel.selectMonth(null) },
                                        label = { Text("All Months") },
                                    )
                                }
                                items(state.availableMonths, key = { it }) { ym ->
                                    FilterChip(
                                        selected = state.selectedMonthIso == ym,
                                        onClick = { viewModel.selectMonth(ym) },
                                        label = { Text(formatMonthLabel(ym)) },
                                    )
                                }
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
                                        text = "Fetching solicited releases across the year...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        } else {
                            val grouped = state.groupedByDate
                            if (grouped.isEmpty()) {
                                if (state.releases.isEmpty()) {
                                    KomnibusEmptyStateCard(
                                        icon = Icons.Rounded.CalendarMonth,
                                        title = "Full-year comic & manga release calendar",
                                        description = "Fetch all known New Comic Book Day drops across the year plus upcoming & releasing manga — with release-day alerts.",
                                        ctaLabel = "Fetch Yearly Calendar",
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
                                            text = "No releases match this filter yet.",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            } else {
                                LazyColumn(
                                    contentPadding = PaddingValues(bottom = 88.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    if (state.isSyncing) {
                                        item {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                                Text(
                                                    text = "Loading additional solicited months...",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                    grouped.forEach { (dateIso, dateItems) ->
                                        item(key = "hdr_$dateIso") {
                                            SectionHeader(title = "${formatDateHeading(dateIso)} (${dateItems.size})")
                                        }
                                        items(dateItems, key = { it.id }) { release ->
                                            val isPulled = release.matchedRuleId != null
                                            val isAlerted = release.id in state.alertedReleaseIds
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
                                                        text = listOfNotNull(
                                                            release.canonical.publisher,
                                                            release.releaseDateIso,
                                                        ).joinToString(" • "),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                },
                                                trailingContent = {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        IconButton(
                                                            onClick = {
                                                                if (!isAlerted && !viewModel.hasNotificationPermission()) {
                                                                    pendingAlertRelease = release
                                                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                                } else {
                                                                    viewModel.toggleReleaseAlert(release)
                                                                }
                                                            },
                                                        ) {
                                                            Icon(
                                                                imageVector = if (isAlerted) {
                                                                    Icons.Rounded.NotificationsActive
                                                                } else {
                                                                    Icons.Rounded.NotificationsNone
                                                                },
                                                                contentDescription = if (isAlerted) "Alert armed" else "Notify on release day",
                                                                tint = if (isAlerted) {
                                                                    MaterialTheme.colorScheme.primary
                                                                } else {
                                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                                },
                                                            )
                                                        }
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
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    PullListTab.RULES -> {
                        if (state.rules.isEmpty()) {
                            KomnibusEmptyStateCard(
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
                                        headlineContent = {
                                            Text(
                                                text = rule.displayName,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        supportingContent = {
                                            Text(
                                                text = buildString {
                                                    append(rule.kind.name)
                                                    if (rule.autoDownload) append(" • Auto-Download")
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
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

    if (showAlertsSheet) {
        ModalBottomSheet(onDismissRequest = { showAlertsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Release-Day Notifications",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Get notified automatically on release day whenever a followed series or individually-belled comic drops.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Daily Release Alerts", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "${state.rules.size} followed rule(s) • ${state.alertedReleaseIds.size} individual alert(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.releaseAlertsEnabled,
                        onCheckedChange = { enable ->
                            if (enable && !viewModel.hasNotificationPermission()) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.setReleaseAlertsEnabled(enable)
                            }
                        },
                    )
                }
                OutlinedButton(
                    onClick = {
                        if (!viewModel.hasNotificationPermission()) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            viewModel.sendTestNotification()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Send Test Notification")
                }
                Spacer(modifier = Modifier.height(16.dp))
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
                            text = "No matching issue found across your enabled local or extension sources yet. Tap the bell icon to get notified on release day!",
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
                                        text = "${candidate.sourceName} • ${candidate.workTitle} (${(candidate.confidence * 100).toInt()}% match)",
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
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

private val MONTH_CHIP_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)
private val DATE_HEADER_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.US)

private fun formatMonthLabel(ymIso: String): String = runCatching {
    YearMonth.parse(ymIso).format(MONTH_CHIP_FMT)
}.getOrDefault(ymIso)

private fun formatDateHeading(dateIso: String): String = runCatching {
    val date = LocalDate.parse(dateIso)
    val today = LocalDate.now()
    val thisWed = BuiltInCalendarFetcher.computeCurrentNcbdWednesday(today)
    val nextWed = thisWed.plusWeeks(1)
    val base = date.format(DATE_HEADER_FMT)
    when (date) {
        thisWed -> "$base • This Week"
        nextWed -> "$base • Next Week"
        else -> base
    }
}.getOrDefault(dateIso)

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
                    label = { Text("Series, Character, or Creator", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    placeholder = { Text("e.g. Absolute Batman, Hickman", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Auto-download when available",
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                    )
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
