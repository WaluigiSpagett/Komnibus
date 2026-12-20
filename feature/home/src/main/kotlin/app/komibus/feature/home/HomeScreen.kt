package app.komibus.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.komibus.core.database.dao.EntryDao
import app.komibus.core.database.dao.PullListDao
import app.komibus.core.database.dao.ReadingGuideDao
import app.komibus.core.database.dao.WorkDao
import app.komibus.core.database.entity.toDomain
import app.komibus.core.datastore.UserPreferences
import app.komibus.core.datastore.UserPreferencesRepository
import app.komibus.core.model.AppVisualStyle
import app.komibus.core.model.ComicFormat
import app.komibus.core.model.DarkThemePalette
import app.komibus.core.model.DownloadState
import app.komibus.core.model.Entry
import app.komibus.core.model.LightThemePalette
import app.komibus.core.model.PullReleaseItem
import app.komibus.core.model.ReadingGuide
import app.komibus.core.model.ThemeColorMode
import app.komibus.core.model.Work
import app.komibus.core.network.NetworkConnectivityObserver
import app.komibus.core.ui.components.AppearanceBottomSheet
import app.komibus.core.ui.components.ComicPaperBackdrop
import app.komibus.core.ui.components.ComicPosterCard
import app.komibus.core.ui.components.HalftoneDotBackdrop
import app.komibus.core.ui.components.HalftoneFadeDirection
import app.komibus.core.ui.components.HeroContinueCard
import app.komibus.core.ui.components.comicPanelFrameShadow
import app.komibus.core.ui.theme.LocalKomibusIsDark
import app.komibus.core.ui.theme.LocalKomibusStyle
import app.komibus.core.ui.components.KomibusBrandWordmark
import app.komibus.core.ui.components.KomibusEmptyStateCard
import app.komibus.core.ui.components.SectionHeader
import app.komibus.engine.resolver.GuideCoverResolver
import app.komibus.source.api.SourceCapability
import app.komibus.source.api.SourceRegistry
import app.komibus.source.api.WorkStub
import coil3.compose.AsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

data class ContinueReadingItem(
    val entry: Entry,
    val sourceId: String,
    val workTitle: String,
    val coverUrl: String?,
    val guideId: String? = null,
    val guideItemId: String? = null,
    val guideTitle: String? = null,
)

data class HomeUiState(
    val continueReading: List<ContinueReadingItem> = emptyList(),
    val pullDrops: List<PullReleaseItem> = emptyList(),
    val pinnedGuides: List<ReadingGuide> = emptyList(),
    val discoveredWorks: List<WorkStub> = emptyList(),
    val activeSourceCount: Int = 0,
    val isOffline: Boolean = false,
    val preferences: UserPreferences = UserPreferences(),
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val entryDao: EntryDao,
    private val workDao: WorkDao,
    pullListDao: PullListDao,
    readingGuideDao: ReadingGuideDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val sourceRegistry: SourceRegistry,
    private val guideCoverResolver: GuideCoverResolver,
    connectivityObserver: NetworkConnectivityObserver,
) : ViewModel() {

    private val discoveredWorks = MutableStateFlow<List<WorkStub>>(emptyList())

    init {
        viewModelScope.launch {
            sourceRegistry.sources.collectLatest { sources ->
                val aggregated = coroutineScope {
                    sources.take(5).map { src ->
                        async { runCatching { src.getPopular(1).items.take(8) }.getOrDefault(emptyList()) }
                    }.awaitAll().flatten()
                }
                discoveredWorks.value = aggregated.distinctBy { it.sourceId to it.sourceKey }
            }
        }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        entryDao.observeContinueReading(),
        workDao.observeAll(),
        pullListDao.observeReleases(),
        combine(
            readingGuideDao.observePinnedGuides(),
            readingGuideDao.observeGuides(),
            readingGuideDao.observeBoundGuideItems(),
        ) { pinned, allGuides, boundItems -> Triple(pinned, allGuides, boundItems) },
        combine(
            sourceRegistry.sources,
            discoveredWorks,
            preferencesRepository.preferences,
            connectivityObserver.isOnline,
        ) { s, d, prefs, online -> listOf(s, d, prefs, online) },
    ) { entries, libraryWorks, releases, (pinnedGuides, allGuides, boundItems), meta ->
        @Suppress("UNCHECKED_CAST")
        val activeSources = meta[0] as List<app.komibus.source.api.ComicSource>
        @Suppress("UNCHECKED_CAST")
        val discovered = meta[1] as List<WorkStub>
        val prefs = meta[2] as UserPreferences
        val isOnline = meta[3] as Boolean
        val sourceCount = activeSources.size
        val localSourceIds = activeSources
            .filter { SourceCapability.OFFLINE_LOCAL in it.capabilities }
            .map { it.id }
            .toSet()

        val worksById: Map<String, Work> = libraryWorks.associate { it.id to it.toDomain() }
        val guidesById = allGuides.associate { it.id to it.toDomain() }
        val boundByEntryId = boundItems.mapNotNull { item ->
            item.boundEntryId?.let { entryId -> entryId to item }
        }.toMap()
        val pullItems = selectHomePullHighlights(releases.map { it.toDomain() })

        val allContinueItems = entries.mapNotNull { e ->
            val domainEntry = e.toDomain()
            val work = worksById[domainEntry.workId] ?: return@mapNotNull null
            val boundGuideItem = boundByEntryId[domainEntry.id]
            val parentGuide = boundGuideItem?.let { guidesById[it.guideId] }
            val effectiveCover = work.coverUrl?.takeIf { it.isNotBlank() }
                ?: parentGuide?.coverUrl?.takeIf { it.isNotBlank() }
            ContinueReadingItem(
                entry = domainEntry,
                sourceId = work.sourceId,
                workTitle = work.title,
                coverUrl = effectiveCover,
                guideId = parentGuide?.id,
                guideItemId = boundGuideItem?.id,
                guideTitle = parentGuide?.title,
            )
        }
        val visibleContinue = if (isOnline) {
            allContinueItems
        } else {
            allContinueItems.filter { item ->
                item.entry.downloadState == DownloadState.DOWNLOADED ||
                    item.sourceId in localSourceIds ||
                    item.sourceId.startsWith("local:")
            }
        }
        val visibleDiscovered = if (isOnline) {
            discovered
        } else {
            discovered.filter { it.sourceId in localSourceIds || it.sourceId.startsWith("local:") }
        }

        HomeUiState(
            continueReading = visibleContinue,
            pullDrops = if (isOnline) pullItems else emptyList(),
            pinnedGuides = pinnedGuides.map { it.toDomain() },
            discoveredWorks = visibleDiscovered,
            activeSourceCount = sourceCount,
            isOffline = !isOnline,
            preferences = prefs,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun setVisualStyle(style: AppVisualStyle) {
        viewModelScope.launch { preferencesRepository.setVisualStyle(style) }
    }

    fun setThemeColorMode(mode: ThemeColorMode) {
        viewModelScope.launch { preferencesRepository.setThemeColorMode(mode) }
    }

    fun setLightThemePalette(palette: LightThemePalette) {
        viewModelScope.launch { preferencesRepository.setLightThemePalette(palette) }
    }

    fun setDarkThemePalette(palette: DarkThemePalette) {
        viewModelScope.launch { preferencesRepository.setDarkThemePalette(palette) }
    }

    fun setUseDynamicColor(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setUseDynamicColor(enabled) }
    }

    fun dismissContinueReading(entryId: String) {
        viewModelScope.launch { entryDao.setLastReadAt(entryId, null) }
    }

    fun restoreContinueReading(entryId: String, timestampMs: Long) {
        viewModelScope.launch { entryDao.setLastReadAt(entryId, timestampMs) }
    }

    fun ensureGuideCover(guideId: String) {
        viewModelScope.launch { guideCoverResolver.ensureGuideCover(guideId) }
    }

    fun ensureContinueReadingCover(item: ContinueReadingItem) {
        if (!item.coverUrl.isNullOrBlank()) return
        viewModelScope.launch {
            val fromGuide = item.guideId?.let { runCatching { guideCoverResolver.ensureGuideCover(it) }.getOrNull() }
            val resolved = fromGuide?.takeIf { it.isNotBlank() }
                ?: runCatching { guideCoverResolver.resolveCoverForSeries(item.workTitle) }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                ?: runCatching { guideCoverResolver.resolveCoverForSeries(item.entry.title.substringBefore('#').trim()) }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
            if (!resolved.isNullOrBlank()) {
                runCatching { workDao.updateCoverUrl(item.entry.workId, resolved) }
                item.guideId?.let { gid ->
                    runCatching { guideCoverResolver.bindCoverFromWorkIfMissing(gid, item.entry.workId, resolved) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenExtensions: () -> Unit,
    onOpenGuides: () -> Unit,
    onOpenPullList: () -> Unit = {},
    onOpenGlobalSearch: () -> Unit = {},
    onOpenGuideDetail: (guideId: String) -> Unit = {},
    onOpenWorkDetail: (sourceId: String, workKey: String) -> Unit = { _, _ -> },
    onResumeEntry: (
        sourceId: String,
        workId: String,
        entryId: String,
        entryKey: String,
        title: String,
        guideId: String?,
        guideItemId: String?,
        coverUrl: String?,
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showAppearanceSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    fun dismissContinueItem(item: ContinueReadingItem) {
        val prevTs = item.entry.lastReadAtEpochMs ?: System.currentTimeMillis()
        viewModel.dismissContinueReading(item.entry.id)
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val res = snackbarHostState.showSnackbar(
                message = "Removed \"${item.workTitle}\" from Continue Reading",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short,
            )
            if (res == SnackbarResult.ActionPerformed) {
                viewModel.restoreContinueReading(item.entry.id, prevTs)
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = { KomibusBrandWordmark() },
                actions = {
                    IconButton(onClick = onOpenGlobalSearch) {
                        Icon(Icons.Rounded.Search, contentDescription = "Global Search")
                    }
                    IconButton(onClick = { showAppearanceSheet = true }) {
                        Icon(Icons.Rounded.Palette, contentDescription = "Appearance and Style")
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            // Full-canvas comic paper halftone texture + masthead/footer washes in Comic Hero style
            ComicPaperBackdrop()

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (state.isOffline) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "Offline Mode — showing downloaded & local comics",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                item {
                    SectionHeader(title = "Continue Reading")
                    if (state.continueReading.isEmpty()) {
                        KomibusEmptyStateCard(
                            icon = Icons.Rounded.AutoStories,
                            title = "Your reading desk is clear",
                            description = "Connect a local comic folder, Komga/Kavita server, or extension repository to start reading.",
                            ctaLabel = "Add Sources & Repos",
                            onCtaClick = onOpenExtensions,
                        )
                    } else if (state.continueReading.size == 1) {
                        val item = state.continueReading.first()
                        LaunchedEffect(item.entry.id, item.coverUrl) {
                            if (item.coverUrl.isNullOrBlank()) {
                                viewModel.ensureContinueReadingCover(item)
                            }
                        }
                        val pageLabel = if (item.entry.totalPages > 0) {
                            "Page ${item.entry.lastPageRead + 1} of ${item.entry.totalPages}"
                        } else {
                            "In progress"
                        }
                        HeroContinueCard(
                            workTitle = item.workTitle,
                            entryTitle = item.entry.title,
                            coverUrl = item.coverUrl,
                            progressFraction = item.entry.progressFraction,
                            pageSummary = pageLabel,
                            badgeLabel = item.guideTitle?.let { "ORDER • $it" },
                            onClick = {
                                onResumeEntry(
                                    item.sourceId,
                                    item.entry.workId,
                                    item.entry.id,
                                    item.entry.sourceKey,
                                    item.entry.title,
                                    item.guideId,
                                    item.guideItemId,
                                    item.coverUrl,
                                )
                            },
                            onDismiss = { dismissContinueItem(item) },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(state.continueReading, key = { it.entry.id }) { item ->
                                LaunchedEffect(item.entry.id, item.coverUrl) {
                                    if (item.coverUrl.isNullOrBlank()) {
                                        viewModel.ensureContinueReadingCover(item)
                                    }
                                }
                                val pageLabel = if (item.entry.totalPages > 0) {
                                    "Page ${item.entry.lastPageRead + 1}/${item.entry.totalPages}"
                                } else {
                                    "In progress"
                                }
                                HeroContinueCard(
                                    workTitle = item.workTitle,
                                    entryTitle = item.entry.title,
                                    coverUrl = item.coverUrl,
                                    progressFraction = item.entry.progressFraction,
                                    pageSummary = pageLabel,
                                    badgeLabel = item.guideTitle?.let { "ORDER • $it" },
                                    onClick = {
                                        onResumeEntry(
                                            item.sourceId,
                                            item.entry.workId,
                                            item.entry.id,
                                            item.entry.sourceKey,
                                            item.entry.title,
                                            item.guideId,
                                            item.guideItemId,
                                            item.coverUrl,
                                        )
                                    },
                                    onDismiss = { dismissContinueItem(item) },
                                    modifier = Modifier.width(328.dp),
                                )
                            }
                        }
                    }
                }

                if (state.pullDrops.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = "This Week on Your Pull List",
                            actionLabel = "Calendar",
                            onActionClick = onOpenPullList,
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(state.pullDrops, key = { it.id }) { drop ->
                                ComicPosterCard(
                                    title = drop.title,
                                    subtitle = drop.releaseDateIso,
                                    coverUrl = drop.coverUrl,
                                    badge = if (drop.matchedRuleId != null) "PULLED" else null,
                                    onClick = onOpenPullList,
                                    modifier = Modifier.width(142.dp),
                                )
                            }
                        }
                    }
                }

                item {
                    SectionHeader(
                        title = "From Your Sources (${state.activeSourceCount})",
                        actionLabel = "Manage",
                        onActionClick = onOpenExtensions,
                    )
                    if (state.discoveredWorks.isEmpty()) {
                        KomibusEmptyStateCard(
                            icon = Icons.Rounded.Extension,
                            title = "Clean-room by design",
                            description = "Komibus ships with zero bundled third-party sources. Add local folders, self-hosted OPDS/Komga/Kavita servers, Mihon repos, or QuickJS plugins anytime.",
                        )
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(state.discoveredWorks, key = { "${it.sourceId}::${it.sourceKey}" }) { stub ->
                                ComicPosterCard(
                                    title = stub.title,
                                    subtitle = stub.sourceId.substringBefore(':').uppercase(),
                                    coverUrl = stub.coverUrl,
                                    badge = stub.formatHint.shortBadge(),
                                    onClick = { onOpenWorkDetail(stub.sourceId, stub.sourceKey) },
                                    modifier = Modifier.width(146.dp),
                                )
                            }
                        }
                    }
                }

                item {
                    SectionHeader(
                        title = "Active Reading Guides",
                        actionLabel = "All Guides",
                        onActionClick = onOpenGuides,
                    )
                    if (state.pinnedGuides.isEmpty()) {
                        KomibusEmptyStateCard(
                            icon = Icons.Rounded.Explore,
                            title = "No pinned reading guides yet",
                            description = "Import community event reading orders and Komibus will resolve each issue across your local files and installed sources.",
                            ctaLabel = "Browse Guides",
                            onCtaClick = onOpenGuides,
                        )
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(state.pinnedGuides, key = { it.id }) { guide ->
                                LaunchedEffect(guide.id, guide.coverUrl) {
                                    if (guide.coverUrl.isNullOrBlank()) {
                                        viewModel.ensureGuideCover(guide.id)
                                    }
                                }
                                val isHero = LocalKomibusStyle.current == AppVisualStyle.COMIC_HERO
                                val isDark = LocalKomibusIsDark.current
                                val hasCover = !guide.coverUrl.isNullOrBlank()
                                val textColor = if (hasCover && isHero) Color.White else MaterialTheme.colorScheme.onSurface
                                val subColor = if (hasCover && isHero) Color.White.copy(alpha = 0.80f) else MaterialTheme.colorScheme.onSurfaceVariant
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
                                    modifier = Modifier
                                        .width(284.dp)
                                        .heightIn(min = 132.dp)
                                        .comicPanelFrameShadow(cornerRadius = 12.dp, offsetDp = 3.dp)
                                        .clickable { onOpenGuideDetail(guide.id) },
                                ) {
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        if (hasCover && isHero) {
                                            AsyncImage(
                                                model = guide.coverUrl,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .matchParentSize()
                                                    .blur(16.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle),
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .matchParentSize()
                                                    .background(
                                                        Brush.horizontalGradient(
                                                            colors = listOf(
                                                                Color(0xE8070910),
                                                                Color(0xD2070910),
                                                                Color(0xAA070910),
                                                            ),
                                                        ),
                                                    ),
                                            )
                                        }
                                        HalftoneDotBackdrop(
                                            modifier = Modifier.matchParentSize(),
                                            dotColor = if (hasCover && isHero) {
                                                Color.White.copy(alpha = 0.11f)
                                            } else {
                                                MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.16f else 0.11f)
                                            },
                                            spacingDp = 10f,
                                            fadeDirection = HalftoneFadeDirection.CORNER_RADIAL,
                                            maxDotRadiusDp = 1.6f,
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .height(108.dp)
                                                    .aspectRatio(0.67f)
                                                    .clip(RoundedCornerShape(7.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Explore,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(26.dp),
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
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 108.dp),
                                                verticalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    text = guide.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = textColor,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Column {
                                                    Text(
                                                        text = "${guide.completedItems} / ${guide.totalItems} issues",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = subColor,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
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
                    }
                }
            }
        }
    }

    if (showAppearanceSheet) {
        AppearanceBottomSheet(
            visualStyle = state.preferences.visualStyle,
            themeColorMode = state.preferences.themeColorMode,
            lightThemePalette = state.preferences.lightThemePalette,
            darkThemePalette = state.preferences.darkThemePalette,
            useDynamicColor = state.preferences.useDynamicColor,
            onSelectVisualStyle = viewModel::setVisualStyle,
            onSelectColorMode = viewModel::setThemeColorMode,
            onSelectLightPalette = viewModel::setLightThemePalette,
            onSelectDarkPalette = viewModel::setDarkThemePalette,
            onToggleDynamicColor = viewModel::setUseDynamicColor,
            onDismiss = { showAppearanceSheet = false },
        )
    }
}

private fun ComicFormat.shortBadge(): String = when (this) {
    ComicFormat.WESTERN_COMIC -> "Comic"
    ComicFormat.MANGA -> "Manga"
    ComicFormat.WEBTOON -> "Webtoon"
}

private val POPULAR_BIG_TWO_KEYWORDS = listOf(
    "batman", "superman", "wonder woman", "spider-man", "spiderman", "x-men", "avengers",
    "absolute ", "ultimate ", "daredevil", "wolverine", "fantastic four", "justice league",
    "flash", "green lantern", "nightwing", "venom", "deadpool", "captain america", "iron man",
    "thor", "hulk", "supergirl", "titans", "world's finest", "detective comics", "action comics",
    "catwoman", "batgirl", "batwoman", "robin", "joker", "harley quinn", "ghost rider", "punisher",
    "moon knight", "doctor strange", "scarlet witch", "miles morales", "invincible", "spawn",
)

private fun selectHomePullHighlights(releases: List<PullReleaseItem>): List<PullReleaseItem> {
    if (releases.isEmpty()) return emptyList()
    val today = LocalDate.now()
    val daysSinceWed = (today.dayOfWeek.value - DayOfWeek.WEDNESDAY.value + 7) % 7
    val thisWed = today.minusDays(daysSinceWed.toLong())

    fun parseDate(iso: String): LocalDate? = runCatching { LocalDate.parse(iso.take(10)) }.getOrNull()

    val thisWeekWindow = releases.filter { rel ->
        if (rel.matchedRuleId != null) return@filter true
        val d = parseDate(rel.releaseDateIso) ?: return@filter false
        val diff = ChronoUnit.DAYS.between(thisWed, d)
        diff in -3L..7L
    }
    val nearTermWindow = if (thisWeekWindow.size >= 6) {
        thisWeekWindow
    } else {
        releases.filter { rel ->
            if (rel.matchedRuleId != null) return@filter true
            val d = parseDate(rel.releaseDateIso) ?: return@filter false
            val diff = ChronoUnit.DAYS.between(today, d)
            diff in -7L..35L
        }.ifEmpty { releases }
    }

    return nearTermWindow
        .sortedByDescending { rel ->
            var score = 0
            if (rel.matchedRuleId != null) score += 1000
            if (!rel.coverUrl.isNullOrBlank()) score += 250

            val pub = rel.canonical.publisher.orEmpty().lowercase()
            val isDcOrMarvel = pub.contains("dc") || pub.contains("marvel")
            if (isDcOrMarvel) {
                score += 220
            } else if (pub.contains("image") || pub.contains("dark horse") || pub.contains("boom") || pub.contains("idw")) {
                score += 40
            }

            val titleLower = rel.title.lowercase()
            if (POPULAR_BIG_TWO_KEYWORDS.any { kw -> titleLower.contains(kw) }) {
                score += 120
            }
            if (rel.canonical.issueNumber.trim() == "1") {
                score += 25
            }

            val d = parseDate(rel.releaseDateIso)
            if (d != null) {
                val dist = kotlin.math.abs(ChronoUnit.DAYS.between(thisWed, d)).coerceAtMost(60L).toInt()
                score += (60 - dist)
            }
            score
        }
        .take(12)
}
