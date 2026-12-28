package app.komnibus.feature.reader

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import app.komnibus.core.ui.components.HalftoneDotBackdrop
import app.komnibus.core.ui.components.HalftoneFadeDirection
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalConfiguration
import app.komnibus.core.model.ReaderTapAction
import app.komnibus.core.model.ReaderTapZoneMode
import app.komnibus.core.model.resolveReaderTapAction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.komnibus.core.database.dao.EntryDao
import app.komnibus.core.database.dao.NotesDao
import app.komnibus.core.database.dao.ReadingGuideDao
import app.komnibus.core.database.dao.WorkDao
import app.komnibus.core.database.entity.NotePageOffsetEntity
import app.komnibus.core.database.entity.NoteReactionEntity
import app.komnibus.core.database.entity.NoteReplyEntity
import app.komnibus.core.database.entity.PageNoteEntity
import app.komnibus.core.database.entity.toDomain
import app.komnibus.core.database.entity.toEntity
import app.komnibus.core.datastore.ReadingStatsStore
import app.komnibus.core.datastore.UserPreferencesRepository
import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.ComicFormatClassifier
import app.komnibus.core.model.DownloadState
import app.komnibus.core.model.InkStroke
import app.komnibus.core.model.NoteColorPalette
import app.komnibus.core.model.NoteThread
import app.komnibus.core.model.StickyNoteVisibilityMode
import app.komnibus.engine.notes.ComicIdentityResolver
import app.komnibus.engine.notes.NotesSyncCoordinator
import app.komnibus.engine.notes.NotesSyncStatus
import app.komnibus.engine.notes.PageImageRectMapper
import app.komnibus.engine.notes.PageVisualHasher
import app.komnibus.engine.notes.VisualAlignmentResult
import app.komnibus.feature.reader.notes.CreateStickyNoteSheet
import app.komnibus.feature.reader.notes.InlineStylusDraft
import app.komnibus.feature.reader.notes.NoteThreadSheet
import app.komnibus.feature.reader.notes.ReaderNotesOverlay
import java.util.UUID
import app.komnibus.core.model.Entry
import app.komnibus.core.model.EntryType
import app.komnibus.core.model.PanelBox
import app.komnibus.core.model.PublicationStatus
import app.komnibus.core.model.ReaderColorFilter
import app.komnibus.core.model.ReadingGuideItem
import app.komnibus.core.model.ReadingMode
import app.komnibus.core.model.Work
import app.komnibus.core.model.stableEntryId
import app.komnibus.core.model.stableWorkId
import app.komnibus.engine.downloader.KomnibusDownloadManager
import androidx.compose.ui.graphics.FilterQuality
import app.komnibus.engine.reader.DecodedPage
import app.komnibus.engine.reader.NormalizedCropRect
import app.komnibus.engine.reader.PageBitmapPipeline
import app.komnibus.engine.reader.crispInkEffect
import app.komnibus.engine.smartpanel.PanelAiUpscaler
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import app.komnibus.engine.reader.PageDimensions
import app.komnibus.engine.reader.HardwareKeyAction
import app.komnibus.engine.reader.PageSpreadPlanner
import app.komnibus.engine.reader.ReaderHardwareKeyMapper
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.compose.ui.platform.LocalDensity
import app.komnibus.engine.reader.ReaderSpread
import app.komnibus.engine.reader.pageCurlEffect
import app.komnibus.engine.resolver.GuideCoverResolver
import app.komnibus.engine.resolver.ResolvedIssueCandidate
import app.komnibus.engine.resolver.SmartSourceResolver
import app.komnibus.engine.smartpanel.HybridSmartPanelEngine
import app.komnibus.engine.smartpanel.MlModelStatus
import app.komnibus.engine.smartpanel.SmartPanelCameraPose
import app.komnibus.engine.smartpanel.SmartPanelNavigationPlanner
import app.komnibus.engine.smartpanel.SmartPanelStepResult
import app.komnibus.engine.smartpanel.SmartPanelStop
import app.komnibus.source.api.ComicSource
import app.komnibus.source.api.EntryStub
import app.komnibus.source.api.FilterList
import app.komnibus.source.api.ImageStream
import app.komnibus.source.api.PageSource
import app.komnibus.source.api.PagedResult
import app.komnibus.source.api.SourceCapability
import app.komnibus.source.api.ProgressSyncSource
import app.komnibus.source.api.SourceRegistry
import app.komnibus.source.api.WorkDetails
import app.komnibus.source.api.WorkStub
import app.komnibus.source.local.CbzArchiveReader
import java.io.File
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt

data class GuideEventContext(
    val guideId: String,
    val guideTitle: String,
    val currentItem: ReadingGuideItem,
    val nextItem: ReadingGuideItem?,
    val currentStepNumber: Int,
    val totalSteps: Int,
    val isResolvingNext: Boolean = false,
    val nextCandidate: ResolvedIssueCandidate? = null,
    val nextResolveAttempted: Boolean = false,
)

data class ReaderUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val sourceId: String = "",
    val workId: String = "",
    val activeEntryId: String = "",
    val title: String = "",
    val pages: List<PageSource> = emptyList(),
    val currentPageIndex: Int = 0,
    val scrollSyncToken: Int = 0,
    val currentPanelIndex: Int = 0,
    val initialPanelIndex: Int = 0,
    val activePagePanelCount: Int = 0,
    val readingMode: ReadingMode = ReadingMode.SINGLE_PAGE_LTR,
    val pageCurlEnabled: Boolean = true,
    val autoDetectSpreads: Boolean = true,
    val keepScreenOn: Boolean = true,
    val volumeKeyNavigation: Boolean = false,
    val hardwareKeyNavEnabled: Boolean = true,
    val hardwareKeyInvertDirection: Boolean = false,
    val eInkModeEnabled: Boolean = false,
    val cropBorders: Boolean = false,
    val cropGeneration: Int = 0,
    val colorFilter: ReaderColorFilter = ReaderColorFilter.NONE,
    val brightnessDim: Float = 0f,
    val hardwareBrightness: Float = -1f,
    val spreadSoloCoverPage: Boolean = true,
    val incognitoMode: Boolean = false,
    val smartPanelMlEnabled: Boolean = false,
    val crispInkShaderEnabled: Boolean = false,
    val panelAiUpscaleEnabled: Boolean = false,
    val tapZoneMode: ReaderTapZoneMode = ReaderTapZoneMode.STANDARD,
    val autoLandscapeSpread: Boolean = true,
    val isLandscape: Boolean = false,
    val webtoonAutoScrollSpeed: Float = 1.0f,
    val bookmarkedPages: Set<Int> = emptySet(),
    val previousEntry: Entry? = null,
    val nextEntry: Entry? = null,
    val guideContext: GuideEventContext? = null,
    val showEndOfIssueBanner: Boolean = false,
    val dimensionsByPage: Map<Int, PageDimensions> = emptyMap(),
    val cropRectsByPage: Map<Int, NormalizedCropRect> = emptyMap(),
    val noteThreads: List<NoteThread> = emptyList(),
    val stickyNoteVisibilityMode: StickyNoteVisibilityMode = StickyNoteVisibilityMode.FULL_STICKIES,
    val activePartyId: String? = null,
    val myAuthorId: String = "local-reader",
    val myDisplayName: String = "You",
    val myPinColorHex: Long = NoteColorPalette.HERO_RED,
    val notePageOffset: Int = 0,
    val autoOffsetSuggestion: Int? = null,
    val notesSyncStatusText: String? = null,
    val highlightNoteId: String? = null,
    val pageVisualHashes: Map<Int, Long> = emptyMap(),
    val activeFileFingerprint: String? = null,
) {
    val isOnLastPage: Boolean
        get() = pages.isNotEmpty() && currentPageIndex >= pages.lastIndex

    private val effectiveSpreadMode: ReadingMode
        get() = when {
            isLandscape && autoLandscapeSpread && readingMode == ReadingMode.SINGLE_PAGE_LTR ->
                ReadingMode.TWO_PAGE_SPREAD_LTR
            isLandscape && autoLandscapeSpread && readingMode == ReadingMode.SINGLE_PAGE_RTL ->
                ReadingMode.TWO_PAGE_SPREAD_RTL
            else -> readingMode
        }

    val spreads: List<ReaderSpread>
        get() = PageSpreadPlanner.plan(
            pageCount = pages.size,
            mode = effectiveSpreadMode,
            dimensionsByPage = dimensionsByPage,
            autoDetectSpreads = autoDetectSpreads,
            soloCoverPage = spreadSoloCoverPage,
        )
}

private val ReaderHudAccent = Color(0xFF38BDF8)

@HiltViewModel
class ReaderViewModel @Inject constructor(
    private val sourceRegistry: SourceRegistry,
    private val workDao: WorkDao,
    private val entryDao: EntryDao,
    private val readingGuideDao: ReadingGuideDao,
    private val smartSourceResolver: SmartSourceResolver,
    private val guideCoverResolver: GuideCoverResolver,
    private val preferencesRepository: UserPreferencesRepository,
    private val readingStatsStore: ReadingStatsStore,
    private val downloadManager: KomnibusDownloadManager,
    private val smartPanelEngine: HybridSmartPanelEngine,
    private val panelAiUpscaler: PanelAiUpscaler,
    private val notesDao: NotesDao,
    private val notesSyncCoordinator: NotesSyncCoordinator,
    private val comicIdentityResolver: ComicIdentityResolver,
    private val pageVisualHasher: PageVisualHasher,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private val _smartPanelStepEvents = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val smartPanelStepEvents: SharedFlow<Int> = _smartPanelStepEvents.asSharedFlow()

    val mlModelStatus: StateFlow<MlModelStatus> = smartPanelEngine.mlModelStatus
    val upscalerModelStatus: StateFlow<MlModelStatus> = panelAiUpscaler.status

    var pipeline: PageBitmapPipeline? = null
        private set

    private var activeEntryId: String? = null
    private var activeSourceId: String? = null
    private var activeEntryKey: String? = null
    private var activeCanonicalIssueKey: String = ""
    private var activeComicSlug: String = ""
    private var activeFileFingerprint: String? = null
    private var activeSeriesTitle: String = ""
    private var activeIssueLabel: String = ""
    private var openJob: Job? = null
    private var progressSyncJob: Job? = null
    private var notesObserveJob: Job? = null
    private var notesTickerJob: Job? = null
    private var completedGuideItemIds = mutableSetOf<String>()
    private val visitedPagesInSession = mutableSetOf<Int>()
    private var finishedIssueRecordedInSession = false

    fun open(
        sourceId: String,
        workId: String,
        entryId: String,
        entryKey: String,
        title: String,
        guideId: String? = null,
        guideItemId: String? = null,
        workKey: String? = null,
        workTitle: String? = null,
        coverUrl: String? = null,
        initialPageIndex: Int? = null,
        highlightNoteId: String? = null,
    ) {
        if (activeEntryId == entryId && pipeline != null && _uiState.value.guideContext?.currentItem?.id == guideItemId) return
        if (finishedIssueRecordedInSession && _uiState.value.workId.isNotBlank()) {
            val prevWorkId = _uiState.value.workId
            val prevSrcId = activeSourceId
            viewModelScope.launch { triggerAutoCleanupIfRead(prevWorkId, prevSrcId) }
        }
        visitedPagesInSession.clear()
        finishedIssueRecordedInSession = false
        openJob?.cancel()
        activeEntryId = entryId
        activeSourceId = sourceId
        activeEntryKey = entryKey
        pipeline?.clear()
        pipeline = null

        openJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    error = null,
                    sourceId = sourceId,
                    workId = workId,
                    activeEntryId = entryId,
                    title = title,
                    pages = emptyList(),
                    currentPageIndex = 0,
                    currentPanelIndex = 0,
                    initialPanelIndex = 0,
                    activePagePanelCount = 0,
                    showEndOfIssueBanner = false,
                    dimensionsByPage = emptyMap(),
                    cropRectsByPage = emptyMap(),
                )
            }
            val offlineArchive = downloadManager.getOfflineArchive(workId, entryId)
            val source: ComicSource? = if (offlineArchive != null) {
                OfflineCbzSource(offlineArchive)
            } else {
                sourceRegistry.getSourceById(sourceId)
            }
            if (source == null) {
                _uiState.update { it.copy(isLoading = false, error = "Source '$sourceId' unavailable.") }
                return@launch
            }

            runCatching {
                val prefs = preferencesRepository.preferences.first()
                val guideCtx = if (guideId != null && guideItemId != null) {
                    loadGuideEventContext(guideId, guideItemId, entryId)
                } else {
                    null
                }
                var work = workDao.observeWork(workId).firstOrNull()
                val preferredWorkTitle = workTitle?.takeIf { it.isNotBlank() } ?: title.ifBlank { "Untitled Issue" }
                val preferredWorkKey = workKey?.takeIf { it.isNotBlank() } ?: entryKey
                val localDetails = if (work == null && SourceCapability.OFFLINE_LOCAL in source.capabilities) {
                    runCatching { source.getWorkDetails(preferredWorkKey) }.getOrNull()
                } else {
                    null
                }
                val preferredCover = coverUrl?.takeIf { it.isNotBlank() }
                    ?: localDetails?.coverUrl?.takeIf { it.isNotBlank() }
                val inferredPublisher = localDetails?.publisher
                    ?: guideCtx?.currentItem?.canonical?.publisher
                if (work == null) {
                    val now = System.currentTimeMillis()
                    val defaultFormat = localDetails?.formatHint ?: ComicFormatClassifier.classify(
                        sourceName = source.name,
                        title = "$preferredWorkTitle $title",
                        publisher = inferredPublisher,
                        genres = localDetails?.genres.orEmpty(),
                        summary = localDetails?.summary,
                    )
                    val stubWork = Work(
                        id = workId,
                        sourceId = sourceId,
                        sourceKey = preferredWorkKey,
                        title = localDetails?.title?.takeIf { it.isNotBlank() } ?: preferredWorkTitle,
                        coverUrl = preferredCover,
                        publisher = inferredPublisher,
                        format = defaultFormat,
                        status = localDetails?.status ?: PublicationStatus.UNKNOWN,
                        inLibrary = false,
                        addedAtEpochMs = now,
                        updatedAtEpochMs = now,
                    ).toEntity()
                    workDao.insertIfMissing(stubWork)
                    work = workDao.observeWork(workId).firstOrNull() ?: stubWork
                } else {
                    if (work.coverUrl.isNullOrBlank() && preferredCover != null) {
                        runCatching { workDao.updateCoverUrl(work.id, preferredCover) }
                        work = work.copy(coverUrl = preferredCover)
                    }
                    val isLocalSrc = sourceId.startsWith("local:") ||
                        source.capabilities.contains(app.komnibus.source.api.SourceCapability.OFFLINE_LOCAL)
                    if (!isLocalSrc && work.format == ComicFormat.MANGA && work.readingModeOverride == null) {
                        // Auto-correct legacy online default-MANGA records so Western comics & Webtoons swipe the right way
                        val reclassified = ComicFormatClassifier.classify(
                            sourceName = source.name,
                            title = "${work.title} $title",
                            publisher = work.publisher ?: inferredPublisher,
                            genres = work.genres,
                            summary = work.summary,
                        )
                        if (reclassified != ComicFormat.MANGA) {
                            workDao.updateFormat(work.id, reclassified)
                            work = work.copy(format = reclassified)
                        }
                    }
                }
                if (work.coverUrl.isNullOrBlank()) {
                    val targetWorkId = work.id
                    val targetTitle = work.title
                    viewModelScope.launch {
                        val fallback = guideId?.let { runCatching { guideCoverResolver.ensureGuideCover(it) }.getOrNull() }
                            ?.takeIf { it.isNotBlank() }
                            ?: runCatching { guideCoverResolver.resolveCoverForSeries(targetTitle) }.getOrNull()
                                ?.takeIf { it.isNotBlank() }
                        if (!fallback.isNullOrBlank()) {
                            runCatching { workDao.updateCoverUrl(targetWorkId, fallback) }
                            if (guideId != null) {
                                runCatching { guideCoverResolver.bindCoverFromWorkIfMissing(guideId, targetWorkId, fallback) }
                            }
                        }
                    }
                } else if (guideId != null) {
                    val effectiveCover = work.coverUrl
                    val targetWorkId = work.id
                    viewModelScope.launch {
                        runCatching { guideCoverResolver.bindCoverFromWorkIfMissing(guideId, targetWorkId, effectiveCover) }
                    }
                }
                if (entryDao.getById(entryId) == null) {
                    entryDao.insertIfMissing(
                        Entry(
                            id = entryId,
                            workId = workId,
                            sourceKey = entryKey,
                            title = title.ifBlank { "Issue" },
                            type = EntryType.ISSUE,
                            downloadState = DownloadState.NOT_DOWNLOADED,
                        ).toEntity(),
                    )
                }

                val siblings = entryDao.observeEntriesForWork(workId).first().map { it.toDomain() }
                val siblingIdx = siblings.indexOfFirst { it.id == entryId }
                val prevEntry = if (siblingIdx > 0) siblings[siblingIdx - 1] else null
                val nextEntry = if (siblingIdx >= 0 && siblingIdx + 1 < siblings.size) siblings[siblingIdx + 1] else null

                val savedEntry = entryDao.getById(entryId)
                val mode = work.readingModeOverride ?: when (work.format) {
                    ComicFormat.MANGA -> prefs.defaultMangaReadingMode
                    ComicFormat.WEBTOON -> ReadingMode.WEBTOON_VERTICAL
                    else -> prefs.defaultWesternReadingMode
                }
                val pageList = source.getPageList(entryKey)
                val resumePage = (initialPageIndex ?: savedEntry?.lastPageRead ?: 0)
                    .coerceIn(0, (pageList.size - 1).coerceAtLeast(0))
                val resumePanel = if (initialPageIndex == null && mode.isSmartPanel) {
                    (savedEntry?.lastPanelIndex ?: 0).coerceAtLeast(0)
                } else {
                    0
                }
                val newPipeline = PageBitmapPipeline(
                    source = source,
                    pages = pageList,
                    scope = viewModelScope,
                    cropBorders = prefs.cropBorders,
                )
                pipeline = newPipeline
                newPipeline.prefetchAround(resumePage, radius = 2, sliceForWebtoon = mode.isVertical)

                val plannedSpreads = PageSpreadPlanner.plan(
                    pageCount = pageList.size,
                    mode = mode,
                    dimensionsByPage = emptyMap(),
                    autoDetectSpreads = prefs.autoDetectSpreads,
                    soloCoverPage = prefs.spreadSoloCoverPage,
                )
                val onFinalPage = isSpreadAtEnd(pageList.size, resumePage, mode, plannedSpreads)
                val showBannerNow = onFinalPage && !mode.isSmartPanel && (guideCtx != null || nextEntry != null)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        pages = pageList,
                        currentPageIndex = resumePage,
                        currentPanelIndex = resumePanel,
                        initialPanelIndex = resumePanel,
                        scrollSyncToken = it.scrollSyncToken + 1,
                        readingMode = mode,
                        pageCurlEnabled = prefs.pageCurlEnabled,
                        autoDetectSpreads = prefs.autoDetectSpreads,
                        keepScreenOn = prefs.keepScreenOn,
                        volumeKeyNavigation = prefs.volumeKeyNavigation,
                        hardwareKeyNavEnabled = prefs.hardwareKeyNavEnabled,
                        hardwareKeyInvertDirection = prefs.hardwareKeyInvertDirection,
                        eInkModeEnabled = prefs.eInkModeEnabled,
                        cropBorders = prefs.cropBorders,
                        colorFilter = prefs.readerColorFilter,
                        brightnessDim = prefs.readerBrightnessDim,
                        hardwareBrightness = prefs.readerHardwareBrightness,
                        spreadSoloCoverPage = prefs.spreadSoloCoverPage,
                        incognitoMode = prefs.incognitoMode,
                        smartPanelMlEnabled = prefs.smartPanelMlEnabled,
                        crispInkShaderEnabled = prefs.crispInkShaderEnabled,
                        panelAiUpscaleEnabled = prefs.panelAiUpscaleEnabled,
                        tapZoneMode = prefs.readerTapZoneMode,
                        autoLandscapeSpread = prefs.autoLandscapeSpread,
                        webtoonAutoScrollSpeed = prefs.webtoonAutoScrollSpeed,
                        bookmarkedPages = prefs.pageBookmarks[entryId] ?: emptySet(),
                        stickyNoteVisibilityMode = prefs.stickyNoteVisibilityMode,
                        highlightNoteId = highlightNoteId,
                        previousEntry = prevEntry,
                        nextEntry = nextEntry,
                        guideContext = guideCtx,
                        showEndOfIssueBanner = showBannerNow,
                    )
                }
                // Bind Shared Non-Destructive Page Notes (non-blocking)
                activeSeriesTitle = work.title
                activeIssueLabel = savedEntry?.title?.ifBlank { title } ?: title
                activeCanonicalIssueKey = comicIdentityResolver.computeCanonicalIssueKey(
                    seriesTitle = work.title,
                    entryTitle = activeIssueLabel,
                    issueNumber = savedEntry?.number,
                )
                val cleanLocalPath = entryKey.removePrefix("fs:").substringBefore("::")
                val localFileCandidate = offlineArchive
                    ?: File(entryKey).takeIf { it.exists() && it.isFile }
                    ?: File(cleanLocalPath).takeIf { cleanLocalPath.isNotBlank() && it.exists() && it.isFile }
                activeFileFingerprint = localFileCandidate?.let { comicIdentityResolver.computeFastFileFingerprint(it) }
                activeComicSlug = comicIdentityResolver.computeComicSlug(activeCanonicalIssueKey, activeFileFingerprint)
                startNotesSession(entryId, activeCanonicalIssueKey, activeFileFingerprint)
                if (pageList.isNotEmpty() && !prefs.incognitoMode) {
                    val markReadOnOpen = onFinalPage && !mode.isSmartPanel && pageList.size > 1
                    entryDao.updateProgress(
                        entryId = entryId,
                        page = resumePage,
                        totalPages = pageList.size,
                        panelIndex = resumePanel,
                        isRead = markReadOnOpen,
                        timestampMs = System.currentTimeMillis(),
                    )
                    if (markReadOnOpen) {
                        finishedIssueRecordedInSession = true
                        markActiveGuideStepCompleted()
                    }
                    if (guideCtx?.nextItem != null && resumePage >= (pageList.lastIndex - 1).coerceAtLeast(0)) {
                        resolveNextGuideStep()
                    }
                } else if (pageList.isNotEmpty() && guideCtx?.nextItem != null && resumePage >= (pageList.lastIndex - 1).coerceAtLeast(0)) {
                    resolveNextGuideStep()
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message ?: "Unable to open issue.") }
            }
        }
    }

    private fun isSpreadAtEnd(
        totalPages: Int,
        pageIndex: Int,
        mode: ReadingMode,
        spreads: List<ReaderSpread>,
    ): Boolean {
        if (totalPages <= 0) return false
        if (pageIndex >= totalPages - 1) return true
        if (mode.isVertical || mode.isSmartPanel || spreads.isEmpty()) return false
        val spreadIdx = PageSpreadPlanner.spreadIndexForPage(spreads, pageIndex)
        val active = spreads.getOrNull(spreadIdx) ?: return false
        return (active.visualPageIndices.maxOrNull() ?: pageIndex) >= totalPages - 1
    }

    private suspend fun loadGuideEventContext(
        guideId: String,
        guideItemId: String,
        entryId: String,
    ): GuideEventContext? {
        val guide = readingGuideDao.observeGuide(guideId).firstOrNull()?.toDomain() ?: return null
        val orderedItems = readingGuideDao.observeGuideItems(guideId).first().map { it.toDomain() }
        val idx = orderedItems.indexOfFirst { it.id == guideItemId }
        if (idx < 0) return null
        runCatching { readingGuideDao.bindEntry(guideItemId, entryId) }
        return GuideEventContext(
            guideId = guide.id,
            guideTitle = guide.title,
            currentItem = orderedItems[idx],
            nextItem = orderedItems.getOrNull(idx + 1),
            currentStepNumber = idx + 1,
            totalSteps = orderedItems.size,
        )
    }

    private fun markActiveGuideStepCompleted() {
        val ctx = _uiState.value.guideContext ?: return
        if (!completedGuideItemIds.add(ctx.currentItem.id)) return
        viewModelScope.launch {
            runCatching {
                readingGuideDao.setItemCompleted(ctx.currentItem.id, true)
                readingGuideDao.recomputeProgress(ctx.guideId)
            }
        }
    }

    fun resolveNextGuideStep(force: Boolean = false) {
        val ctx = _uiState.value.guideContext ?: return
        val next = ctx.nextItem ?: return
        if (!force && (ctx.isResolvingNext || ctx.nextResolveAttempted)) return

        _uiState.update { state ->
            state.copy(
                guideContext = state.guideContext?.copy(
                    isResolvingNext = true,
                    nextResolveAttempted = true,
                ),
            )
        }
        viewModelScope.launch {
            val best = runCatching { smartSourceResolver.resolve(next.canonical).firstOrNull() }.getOrNull()
            _uiState.update { state ->
                val cur = state.guideContext ?: return@update state
                if (cur.nextItem?.id != next.id) return@update state
                state.copy(
                    guideContext = cur.copy(
                        isResolvingNext = false,
                        nextCandidate = best,
                        nextResolveAttempted = true,
                    ),
                )
            }
        }
    }

    fun openNextInEvent() {
        val ctx = _uiState.value.guideContext ?: return
        val nextItem = ctx.nextItem ?: return
        val candidate = ctx.nextCandidate ?: return
        markActiveGuideStepCompleted()
        val resolvedWorkId = candidate.existingWorkId ?: stableWorkId(candidate.sourceId, candidate.workKey)
        val resolvedEntryId = candidate.existingEntryId ?: stableEntryId(resolvedWorkId, candidate.entryKey)
        open(
            sourceId = candidate.sourceId,
            workId = resolvedWorkId,
            entryId = resolvedEntryId,
            entryKey = candidate.entryKey,
            title = candidate.entryTitle,
            guideId = ctx.guideId,
            guideItemId = nextItem.id,
            workKey = candidate.workKey,
            workTitle = candidate.workTitle,
            coverUrl = candidate.coverUrl,
        )
    }

    fun dismissEndOfIssueBanner() {
        _uiState.update { it.copy(showEndOfIssueBanner = false) }
    }

    suspend fun loadDecodedPage(pageIndex: Int): DecodedPage? {
        val pipe = pipeline ?: return null
        val isVertical = _uiState.value.readingMode.isVertical
        val decoded = pipe.loadPage(pageIndex, sliceForWebtoon = isVertical)
        if (decoded != null) {
            _uiState.update { state ->
                val dimsSame = state.dimensionsByPage[pageIndex] == decoded.dimensions
                val cropSame = state.cropRectsByPage[pageIndex] == decoded.cropRect
                if (dimsSame && cropSame) {
                    state
                } else {
                    state.copy(
                        dimensionsByPage = state.dimensionsByPage + (pageIndex to decoded.dimensions),
                        cropRectsByPage = state.cropRectsByPage + (pageIndex to decoded.cropRect),
                    )
                }
            }
        }
        return decoded
    }

    suspend fun loadPanelsForPage(pageIndex: Int, decoded: DecodedPage, isRtl: Boolean): List<PanelBox> {
        val entryId = activeEntryId ?: return emptyList()
        val bmp = decoded.slices.firstOrNull() ?: return emptyList()
        return smartPanelEngine.detectPanels(entryId, pageIndex, bmp, isRtl, cropBorders = _uiState.value.cropBorders)
    }

    fun onPanelStateUpdated(panelIndex: Int, totalPanels: Int, allowCompletion: Boolean = true) {
        val state = _uiState.value
        val page = state.currentPageIndex
        val totalPages = state.pages.size
        val finishedFinalPanel = allowCompletion &&
            totalPages > 0 &&
            page >= totalPages - 1 &&
            panelIndex >= (totalPanels - 1).coerceAtLeast(0)
        _uiState.update {
            it.copy(
                currentPanelIndex = panelIndex,
                activePagePanelCount = totalPanels,
                showEndOfIssueBanner = if (finishedFinalPanel && (it.guideContext != null || it.nextEntry != null)) {
                    true
                } else {
                    it.showEndOfIssueBanner
                },
            )
        }
        if (finishedFinalPanel && !_uiState.value.incognitoMode) {
            finishedIssueRecordedInSession = true
            markActiveGuideStepCompleted()
        }
        val entryId = activeEntryId ?: return
        if (totalPages <= 0) return
        if (!_uiState.value.incognitoMode) {
            viewModelScope.launch {
                entryDao.updateProgress(
                    entryId = entryId,
                    page = page,
                    totalPages = totalPages,
                    panelIndex = panelIndex,
                    isRead = finishedFinalPanel,
                    timestampMs = System.currentTimeMillis(),
                )
            }
            scheduleRemoteProgressSync(page, totalPages, finishedFinalPanel)
        }
    }

    private suspend fun triggerAutoCleanupIfRead(workId: String, sourceId: String?) {
        if (workId.isBlank()) return
        val isLocal = sourceId?.startsWith("local:") == true ||
            (sourceId != null && sourceRegistry.getSourceById(sourceId)?.capabilities?.contains(app.komnibus.source.api.SourceCapability.OFFLINE_LOCAL) == true)
        downloadManager.autoCleanupReadDownloadsIfEnabled(
            workId = workId,
            isLocalOfflineSource = isLocal,
        )
    }

    private fun scheduleRemoteProgressSync(page: Int, totalPages: Int, isCompleted: Boolean) {
        val srcId = activeSourceId ?: return
        val eKey = activeEntryKey ?: return
        val syncSource = sourceRegistry.getSourceById(srcId) as? ProgressSyncSource ?: return
        progressSyncJob?.cancel()
        progressSyncJob = viewModelScope.launch {
            kotlinx.coroutines.delay(if (isCompleted) 0L else 800L)
            runCatching { syncSource.syncReadProgress(eKey, page, totalPages, isCompleted) }
        }
    }

    fun onPageSelected(pageIndex: Int, fromExternalControl: Boolean = false) {
        val current = _uiState.value
        val total = current.pages.size
        if (total <= 0) return
        val clamped = pageIndex.coerceIn(0, total - 1)
        val reachedLast = isSpreadAtEnd(total, clamped, current.readingMode, current.spreads)
        val showBannerNow = reachedLast &&
            !current.readingMode.isSmartPanel &&
            (current.guideContext != null || current.nextEntry != null)
        _uiState.update { state ->
            state.copy(
                currentPageIndex = clamped,
                scrollSyncToken = if (fromExternalControl) state.scrollSyncToken + 1 else state.scrollSyncToken,
                currentPanelIndex = 0,
                showEndOfIssueBanner = showBannerNow,
            )
        }
        pipeline?.prefetchAround(clamped, radius = 2, sliceForWebtoon = _uiState.value.readingMode.isVertical)

        if (reachedLast && !current.readingMode.isSmartPanel && !current.incognitoMode) {
            markActiveGuideStepCompleted()
        }
        if (clamped >= (total - 2).coerceAtLeast(0) && _uiState.value.guideContext?.nextItem != null) {
            resolveNextGuideStep()
        }

        val entryId = activeEntryId ?: return
        val isCompleted = reachedLast && !current.readingMode.isSmartPanel
        if (!current.incognitoMode) {
            val nowMs = System.currentTimeMillis()
            viewModelScope.launch {
                entryDao.updateProgress(
                    entryId = entryId,
                    page = clamped,
                    totalPages = total,
                    panelIndex = 0,
                    isRead = isCompleted,
                    timestampMs = nowMs,
                )
            }
            val isNewPageVisit = visitedPagesInSession.add(clamped)
            val isFirstCompletion = isCompleted && !finishedIssueRecordedInSession
            if (isFirstCompletion) finishedIssueRecordedInSession = true
            if (isNewPageVisit || isFirstCompletion) {
                readingStatsStore.recordPageTurn(
                    entryId = entryId,
                    workId = current.workId,
                    sourceId = current.sourceId,
                    workKey = activeEntryKey ?: current.workId,
                    workTitle = activeSeriesTitle.ifBlank { current.title },
                    entryTitle = activeIssueLabel.ifBlank { current.title },
                    entryKey = activeEntryKey ?: entryId,
                    coverUrl = null,
                    pageIndex = clamped,
                    totalPages = total,
                    finishedIssue = isFirstCompletion,
                    timestampMs = nowMs,
                )
            }
            scheduleRemoteProgressSync(clamped, total, isCompleted)
        }
    }

    fun stepPageByVolume(forward: Boolean) {
        val state = _uiState.value
        if (state.pages.isEmpty()) return
        if (state.readingMode.isSmartPanel) {
            _smartPanelStepEvents.tryEmit(if (forward) 1 else -1)
            return
        }
        if (!state.readingMode.isVertical && state.spreads.isNotEmpty()) {
            val idx = PageSpreadPlanner.spreadIndexForPage(state.spreads, state.currentPageIndex)
            val targetSpread = state.spreads.getOrNull(if (forward) idx + 1 else idx - 1) ?: return
            onPageSelected(targetSpread.primaryPageIndex, fromExternalControl = true)
        } else {
            val target = if (forward) state.currentPageIndex + 1 else state.currentPageIndex - 1
            onPageSelected(target, fromExternalControl = true)
        }
    }

    fun setReadingMode(mode: ReadingMode) {
        val previous = _uiState.value.readingMode
        val verticalChanged = previous.isVertical != mode.isVertical
        if (verticalChanged) {
            pipeline?.invalidatePages()
        }
        _uiState.update { state ->
            val nextSpreads = PageSpreadPlanner.plan(
                pageCount = state.pages.size,
                mode = mode,
                dimensionsByPage = state.dimensionsByPage,
                autoDetectSpreads = state.autoDetectSpreads,
                soloCoverPage = state.spreadSoloCoverPage,
            )
            val atEnd = isSpreadAtEnd(state.pages.size, state.currentPageIndex, mode, nextSpreads)
            state.copy(
                readingMode = mode,
                cropGeneration = if (verticalChanged) state.cropGeneration + 1 else state.cropGeneration,
                scrollSyncToken = state.scrollSyncToken + 1,
                showEndOfIssueBanner = atEnd && !mode.isSmartPanel && (state.guideContext != null || state.nextEntry != null),
            )
        }
        if (verticalChanged) {
            pipeline?.prefetchAround(_uiState.value.currentPageIndex, radius = 2, sliceForWebtoon = mode.isVertical)
        }
        val wid = _uiState.value.workId
        if (wid.isNotBlank()) {
            viewModelScope.launch {
                runCatching { workDao.updateReadingModeOverride(wid, mode) }
            }
        }
    }

    fun toggleSmartPanelMode() {
        val current = _uiState.value.readingMode
        val next = when (current) {
            ReadingMode.SMART_PANEL_LTR -> ReadingMode.SINGLE_PAGE_LTR
            ReadingMode.SMART_PANEL_RTL -> ReadingMode.SINGLE_PAGE_RTL
            ReadingMode.SINGLE_PAGE_RTL, ReadingMode.TWO_PAGE_SPREAD_RTL -> ReadingMode.SMART_PANEL_RTL
            else -> ReadingMode.SMART_PANEL_LTR
        }
        setReadingMode(next)
    }

    fun toggleHorizontalDirection() {
        val current = _uiState.value.readingMode
        val flipped = when (current) {
            ReadingMode.SINGLE_PAGE_LTR -> ReadingMode.SINGLE_PAGE_RTL
            ReadingMode.SINGLE_PAGE_RTL -> ReadingMode.SINGLE_PAGE_LTR
            ReadingMode.TWO_PAGE_SPREAD_LTR -> ReadingMode.TWO_PAGE_SPREAD_RTL
            ReadingMode.TWO_PAGE_SPREAD_RTL -> ReadingMode.TWO_PAGE_SPREAD_LTR
            ReadingMode.SMART_PANEL_LTR -> ReadingMode.SMART_PANEL_RTL
            ReadingMode.SMART_PANEL_RTL -> ReadingMode.SMART_PANEL_LTR
            ReadingMode.WEBTOON_VERTICAL -> ReadingMode.SINGLE_PAGE_LTR
        }
        setReadingMode(flipped)
    }

    fun setPageCurlEnabled(enabled: Boolean) {
        _uiState.update { it.copy(pageCurlEnabled = enabled) }
        viewModelScope.launch { preferencesRepository.setPageCurlEnabled(enabled) }
    }

    fun setAutoDetectSpreads(enabled: Boolean) {
        _uiState.update { it.copy(autoDetectSpreads = enabled) }
        viewModelScope.launch { preferencesRepository.setAutoDetectSpreads(enabled) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        _uiState.update { it.copy(keepScreenOn = enabled) }
        viewModelScope.launch { preferencesRepository.setKeepScreenOn(enabled) }
    }

    suspend fun loadThumbnail(pageIndex: Int): android.graphics.Bitmap? =
        pipeline?.loadThumbnail(pageIndex)

    fun setCropBorders(enabled: Boolean) {
        pipeline?.let { pipe ->
            pipe.cropBorders = enabled
            pipe.invalidatePages()
        }
        _uiState.update {
            it.copy(
                cropBorders = enabled,
                cropGeneration = it.cropGeneration + 1,
                dimensionsByPage = emptyMap(),
                cropRectsByPage = emptyMap(),
                pageVisualHashes = emptyMap(),
                autoOffsetSuggestion = null,
            )
        }
        viewModelScope.launch { smartPanelEngine.clearCache() }
        pipeline?.prefetchAround(_uiState.value.currentPageIndex, radius = 2, sliceForWebtoon = _uiState.value.readingMode.isVertical)
        viewModelScope.launch { preferencesRepository.setCropBorders(enabled) }
    }

    fun setColorFilter(filter: ReaderColorFilter) {
        _uiState.update { it.copy(colorFilter = filter) }
        viewModelScope.launch { preferencesRepository.setReaderColorFilter(filter) }
    }

    fun setBrightnessDim(dim: Float) {
        val clamped = dim.coerceIn(0f, 0.75f)
        _uiState.update { it.copy(brightnessDim = clamped) }
        viewModelScope.launch { preferencesRepository.setReaderBrightnessDim(clamped) }
    }

    fun setTapZoneMode(mode: ReaderTapZoneMode) {
        _uiState.update { it.copy(tapZoneMode = mode) }
        viewModelScope.launch { preferencesRepository.setReaderTapZoneMode(mode) }
    }

    fun setAutoLandscapeSpread(enabled: Boolean) {
        _uiState.update { it.copy(autoLandscapeSpread = enabled) }
        viewModelScope.launch { preferencesRepository.setAutoLandscapeSpread(enabled) }
    }

    fun setLandscapeLayout(isLandscape: Boolean) {
        if (_uiState.value.isLandscape != isLandscape) {
            _uiState.update { it.copy(isLandscape = isLandscape) }
        }
    }

    fun setWebtoonAutoScrollSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.4f, 2.5f)
        _uiState.update { it.copy(webtoonAutoScrollSpeed = clamped) }
        viewModelScope.launch { preferencesRepository.setWebtoonAutoScrollSpeed(clamped) }
    }

    fun toggleBookmarkCurrentPage() {
        val entryId = activeEntryId ?: return
        val page = _uiState.value.currentPageIndex
        viewModelScope.launch {
            val added = preferencesRepository.togglePageBookmark(entryId, page)
            _uiState.update { st ->
                val next = if (added) st.bookmarkedPages + page else st.bookmarkedPages - page
                st.copy(bookmarkedPages = next)
            }
        }
    }

    fun setSmartPanelMlEnabled(enabled: Boolean) {
        _uiState.update { it.copy(smartPanelMlEnabled = enabled) }
        viewModelScope.launch {
            preferencesRepository.setSmartPanelMlEnabled(enabled)
            smartPanelEngine.clearCache()
            _uiState.update { it.copy(cropGeneration = it.cropGeneration + 1) }
        }
    }

    fun downloadMlModel(url: String) {
        viewModelScope.launch {
            val res = smartPanelEngine.downloadMlModel(url)
            if (res.isSuccess) {
                _uiState.update { it.copy(smartPanelMlEnabled = true, cropGeneration = it.cropGeneration + 1) }
            }
        }
    }

    fun deleteMlModel() {
        viewModelScope.launch {
            smartPanelEngine.deleteMlModel()
            _uiState.update { it.copy(smartPanelMlEnabled = false, cropGeneration = it.cropGeneration + 1) }
        }
    }

    fun setCrispInkShaderEnabled(enabled: Boolean) {
        _uiState.update { it.copy(crispInkShaderEnabled = enabled) }
        viewModelScope.launch { preferencesRepository.setCrispInkShaderEnabled(enabled) }
    }

    fun setPanelAiUpscaleEnabled(enabled: Boolean) {
        _uiState.update { it.copy(panelAiUpscaleEnabled = enabled) }
        if (!enabled) panelAiUpscaler.clearCache()
        viewModelScope.launch { preferencesRepository.setPanelAiUpscaleEnabled(enabled) }
    }

    fun downloadUpscalerModel(
        url: String = PanelAiUpscaler.DEFAULT_MODEL_URL,
        expectedSha256: String? = PanelAiUpscaler.DEFAULT_MODEL_SHA256,
    ) {
        viewModelScope.launch {
            val res = panelAiUpscaler.downloadModel(url, expectedSha256)
            if (res.isSuccess) {
                preferencesRepository.setPanelAiUpscaleEnabled(true)
                _uiState.update { it.copy(panelAiUpscaleEnabled = true) }
            }
        }
    }

    fun deleteUpscalerModel() {
        viewModelScope.launch {
            panelAiUpscaler.deleteModel()
            preferencesRepository.setPanelAiUpscaleEnabled(false)
            _uiState.update { it.copy(panelAiUpscaleEnabled = false) }
        }
    }

    suspend fun enhancePanelBitmap(
        pageIndex: Int,
        decoded: DecodedPage,
        panelIndex: Int,
        box: PanelBox,
    ): Pair<android.graphics.Bitmap, String>? {
        val baseBmp = decoded.slices.firstOrNull() ?: return null
        if (decoded.rawWidth > decoded.dimensions.width + 8) {
            pipeline?.loadNativeRegion(pageIndex, box.left, box.top, box.right, box.bottom)?.let { region ->
                return region to "HD"
            }
        }
        val state = _uiState.value
        if (state.panelAiUpscaleEnabled && panelAiUpscaler.isModelInstalled) {
            val key = "${activeEntryId}:${pageIndex}:${panelIndex}:${state.cropGeneration}"
            panelAiUpscaler.upscalePanel(key, baseBmp, box)?.let { upscaled ->
                return upscaled to "AI HD"
            }
        }
        return null
    }

    fun setVolumeKeyNavigation(enabled: Boolean) {
        _uiState.update { it.copy(volumeKeyNavigation = enabled) }
        viewModelScope.launch { preferencesRepository.setVolumeKeyNavigation(enabled) }
    }

    fun setHardwareKeyNavEnabled(enabled: Boolean) {
        _uiState.update { it.copy(hardwareKeyNavEnabled = enabled) }
        viewModelScope.launch { preferencesRepository.setHardwareKeyNavEnabled(enabled) }
    }

    fun setHardwareKeyInvertDirection(invert: Boolean) {
        _uiState.update { it.copy(hardwareKeyInvertDirection = invert) }
        viewModelScope.launch { preferencesRepository.setHardwareKeyInvertDirection(invert) }
    }

    fun setEInkModeEnabled(enabled: Boolean) {
        _uiState.update { it.copy(eInkModeEnabled = enabled) }
        viewModelScope.launch { preferencesRepository.setEInkModeEnabled(enabled) }
    }

    fun setSpreadSoloCoverPage(solo: Boolean) {
        _uiState.update { it.copy(spreadSoloCoverPage = solo) }
        viewModelScope.launch { preferencesRepository.setSpreadSoloCoverPage(solo) }
    }

    fun setHardwareBrightness(brightness: Float) {
        val norm = if (brightness < 0f) -1f else brightness.coerceIn(0.05f, 1.0f)
        _uiState.update { it.copy(hardwareBrightness = norm) }
        viewModelScope.launch { preferencesRepository.setReaderHardwareBrightness(norm) }
    }

    fun saveCurrentPageToGallery(context: android.content.Context) {
        val pageIdx = _uiState.value.currentPageIndex
        val titleSafe = _uiState.value.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32).ifBlank { "komnibus" }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val bmp = pipeline?.let { runCatching { it.loadPage(pageIdx, sliceForWebtoon = false) }.getOrNull() }?.slices?.firstOrNull()
            if (bmp == null) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    android.widget.Toast.makeText(context, "Page image not ready yet.", android.widget.Toast.LENGTH_SHORT).show()
                }
                return@launch
            }
            val saved = runCatching {
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "${titleSafe}_p${pageIdx + 1}.png")
                    put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Komnibus")
                }
                val uri = context.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("MediaStore insert returned null")
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                }
            }.isSuccess
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                android.widget.Toast.makeText(
                    context,
                    if (saved) "Saved page ${pageIdx + 1} to Pictures/Komnibus" else "Could not save page image.",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    fun shareCurrentPageImage(context: android.content.Context) {
        val pageIdx = _uiState.value.currentPageIndex
        val titleSafe = _uiState.value.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32).ifBlank { "komnibus" }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val bmp = pipeline?.let { runCatching { it.loadPage(pageIdx, sliceForWebtoon = false) }.getOrNull() }?.slices?.firstOrNull()
                ?: return@launch
            val file = runCatching {
                val dir = File(context.cacheDir, "backups").apply { mkdirs() }
                File(dir, "${titleSafe}_p${pageIdx + 1}.png").also { f ->
                    java.io.FileOutputStream(f).use { out -> bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out) }
                }
            }.getOrNull() ?: return@launch
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                runCatching {
                    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(android.content.Intent.EXTRA_STREAM, uri)
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(android.content.Intent.createChooser(send, "Share Page ${pageIdx + 1}"))
                }
            }
        }
    }

    private fun startNotesSession(entryId: String, canonicalIssueKey: String, fileFingerprint: String?) {
        notesObserveJob?.cancel()
        notesTickerJob?.cancel()
        _uiState.update { it.copy(activeFileFingerprint = fileFingerprint) }

        notesObserveJob = viewModelScope.launch {
            launch {
                notesDao.observeActiveParty().collect { party ->
                    _uiState.update {
                        it.copy(
                            activePartyId = party?.partyId,
                            myAuthorId = party?.authorId ?: "local-reader",
                            myDisplayName = party?.displayName ?: "You",
                            myPinColorHex = party?.pinColorHex ?: NoteColorPalette.HERO_RED,
                        )
                    }
                }
            }
            launch {
                notesSyncCoordinator.status.collect { status ->
                    val label = when (status) {
                        NotesSyncStatus.Idle -> null
                        NotesSyncStatus.Syncing -> "Syncing party notes…"
                        is NotesSyncStatus.Synced -> "Notes synced"
                        is NotesSyncStatus.Error -> status.message
                    }
                    _uiState.update { it.copy(notesSyncStatusText = label) }
                }
            }
            launch {
                notesDao.observePageOffset(entryId).collect { offsetRow ->
                    _uiState.update { it.copy(notePageOffset = offsetRow?.pageOffset ?: 0) }
                }
            }
            launch {
                kotlinx.coroutines.flow.combine(
                    notesDao.observeNotesForIssue(canonicalIssueKey, fileFingerprint),
                    notesDao.observeAllActiveReplies(),
                    notesDao.observeAllActiveReactions(),
                ) { notes, replies, reactions ->
                    val repliesByNote = replies.groupBy { it.noteId }
                    val reactionsByNote = reactions.groupBy { it.noteId }
                    notes.map { n ->
                        NoteThread(
                            note = n.toDomain(),
                            replies = repliesByNote[n.id].orEmpty().map { it.toDomain() },
                            reactions = reactionsByNote[n.id].orEmpty().map { it.toDomain() },
                        )
                    }
                }.collect { threads ->
                    _uiState.update { it.copy(noteThreads = threads) }
                }
            }
        }

        // Session-based sync: pull on comic open, check every 2 minutes while reading
        notesTickerJob = viewModelScope.launch {
            if (notesDao.getActiveParty() != null) {
                notesSyncCoordinator.syncOnComicOpen()
            }
            while (true) {
                kotlinx.coroutines.delay(120_000L)
                if (notesDao.getActiveParty() != null) {
                    notesSyncCoordinator.syncNow(minIntervalMs = 90_000L, scheduleRetryOnFailure = false)
                }
            }
        }
    }

    fun onReaderSessionPaused() {
        val state = _uiState.value
        val finishedNow = finishedIssueRecordedInSession
        val activeWorkId = state.workId
        val activeSrcId = activeSourceId
        viewModelScope.launch {
            if (finishedNow && activeWorkId.isNotBlank() && !state.incognitoMode) {
                triggerAutoCleanupIfRead(workId = activeWorkId, sourceId = activeSrcId)
            }
            if (notesDao.getActiveParty() != null) {
                notesSyncCoordinator.syncOnSessionEnd()
            }
        }
    }

    fun recordPageVisualHash(pageIndex: Int, page: DecodedPage) {
        if (_uiState.value.pageVisualHashes.containsKey(pageIndex)) return
        val bmp = page.slices.firstOrNull() ?: return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            val hash = runCatching { pageVisualHasher.computeFullPageDHashOrNull(bmp) }.getOrNull() ?: return@launch
            _uiState.update { st ->
                val updatedHashes = st.pageVisualHashes + (pageIndex to hash)
                var suggestion: Int? = st.autoOffsetSuggestion
                if (st.notePageOffset == 0) {
                    val partnerNotes = st.noteThreads.map { it.note }.filter { it.authorId != st.myAuthorId && it.pageVisualHash != null }
                    for (note in partnerNotes) {
                        val res = PageVisualHasher.resolveNotePageAlignment(note, note.pageIndex, updatedHashes)
                        if (res is VisualAlignmentResult.MatchedShifted) {
                            suggestion = res.offset
                            break
                        }
                    }
                }
                st.copy(pageVisualHashes = updatedHashes, autoOffsetSuggestion = suggestion)
            }
        }
    }

    fun createStickyNote(
        pageIndex: Int,
        xNorm: Float,
        yNorm: Float,
        body: String,
        inkStrokes: List<InkStroke> = emptyList(),
    ) {
        val st = _uiState.value
        val now = System.currentTimeMillis()
        val cropRect = st.cropRectsByPage[pageIndex] ?: NormalizedCropRect()
        val (rawX, rawY) = cropRect.toUncropped(xNorm, yNorm)
        val clamped = PageImageRectMapper.clampStickyPosition(rawX, rawY)
        val partyId = st.activePartyId ?: "local-party"
        val noteId = UUID.randomUUID().toString()
        val slug = activeComicSlug.ifBlank {
            comicIdentityResolver.computeComicSlug(activeCanonicalIssueKey.ifBlank { st.workId }, activeFileFingerprint)
        }
        val issueKey = activeCanonicalIssueKey.ifBlank { st.workId }
        val storedPageIndex = (pageIndex - st.notePageOffset).coerceAtLeast(0)

        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val decoded = pipeline?.let { runCatching { it.loadPage(pageIndex, sliceForWebtoon = false) }.getOrNull() }
            val bmp = decoded?.slices?.firstOrNull()
            val pageHash = st.pageVisualHashes[pageIndex]
                ?: bmp?.let { runCatching { pageVisualHasher.computeFullPageDHashOrNull(it) }.getOrNull() }
            val patchHash = bmp?.let { runCatching { pageVisualHasher.computePatchDHash(it, clamped.x, clamped.y) }.getOrNull() }

            val entity = PageNoteEntity(
                id = noteId,
                partyId = partyId,
                comicSlug = slug,
                canonicalIssueKey = issueKey,
                fileFingerprint = activeFileFingerprint,
                seriesTitle = activeSeriesTitle.ifBlank { st.title },
                issueLabel = activeIssueLabel.ifBlank { st.title },
                pageIndex = storedPageIndex,
                xNorm = clamped.x,
                yNorm = clamped.y,
                widthNorm = 0.44f,
                pageVisualHash = pageHash,
                patchVisualHash = patchHash,
                authorId = st.myAuthorId,
                authorName = st.myDisplayName,
                authorColorHex = st.myPinColorHex,
                body = body.trim(),
                inkStrokes = inkStrokes,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
                deletedAtEpochMs = null,
            )
            notesDao.upsertNote(entity)
            if (st.activePartyId != null) {
                notesSyncCoordinator.syncNow(minIntervalMs = 2_000L, scheduleRetryOnFailure = true)
            }
        }
    }

    fun updateStickyNote(noteId: String, newBody: String) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val existing = notesDao.getNoteById(noteId) ?: return@launch
            notesDao.upsertNote(
                existing.copy(body = newBody.trim(), updatedAtEpochMs = System.currentTimeMillis()),
            )
        }
    }

    fun moveStickyNote(noteId: String, xNorm: Float, yNorm: Float) {
        val clamped = PageImageRectMapper.clampStickyPosition(xNorm, yNorm)
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val existing = notesDao.getNoteById(noteId) ?: return@launch
            notesDao.upsertNote(
                existing.copy(xNorm = clamped.x, yNorm = clamped.y, updatedAtEpochMs = System.currentTimeMillis()),
            )
        }
    }

    fun deleteStickyNote(noteId: String) {
        val now = System.currentTimeMillis()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val existing = notesDao.getNoteById(noteId) ?: return@launch
            notesDao.upsertNote(existing.copy(updatedAtEpochMs = now, deletedAtEpochMs = now))
            if (_uiState.value.activePartyId != null) {
                notesSyncCoordinator.syncNow(minIntervalMs = 2_000L, scheduleRetryOnFailure = true)
            }
        }
    }

    fun addNoteReply(noteId: String, body: String) {
        val st = _uiState.value
        val now = System.currentTimeMillis()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val parent = notesDao.getNoteById(noteId) ?: return@launch
            notesDao.upsertReply(
                NoteReplyEntity(
                    id = UUID.randomUUID().toString(),
                    noteId = noteId,
                    partyId = parent.partyId,
                    comicSlug = parent.comicSlug,
                    authorId = st.myAuthorId,
                    authorName = st.myDisplayName,
                    authorColorHex = st.myPinColorHex,
                    body = body.trim(),
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now,
                    deletedAtEpochMs = null,
                ),
            )
            if (st.activePartyId != null) {
                notesSyncCoordinator.syncNow(minIntervalMs = 2_000L, scheduleRetryOnFailure = true)
            }
        }
    }

    fun deleteNoteReply(replyId: String) {
        val now = System.currentTimeMillis()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val existing = notesDao.getReplyById(replyId) ?: return@launch
            notesDao.upsertReply(existing.copy(updatedAtEpochMs = now, deletedAtEpochMs = now))
        }
    }

    fun toggleNoteReaction(noteId: String, emoji: String) {
        val st = _uiState.value
        val now = System.currentTimeMillis()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val parent = notesDao.getNoteById(noteId) ?: return@launch
            val existing = notesDao.getReaction(noteId, st.myAuthorId, emoji)
            val nextRemoved = if (existing == null) false else !existing.removed
            notesDao.upsertReaction(
                NoteReactionEntity(
                    noteId = noteId,
                    partyId = parent.partyId,
                    comicSlug = parent.comicSlug,
                    authorId = st.myAuthorId,
                    authorName = st.myDisplayName,
                    emoji = emoji,
                    updatedAtEpochMs = now,
                    removed = nextRemoved,
                ),
            )
            if (st.activePartyId != null) {
                notesSyncCoordinator.syncNow(minIntervalMs = 2_000L, scheduleRetryOnFailure = true)
            }
        }
    }

    fun cycleStickyNoteVisibility() {
        val next = when (_uiState.value.stickyNoteVisibilityMode) {
            StickyNoteVisibilityMode.FULL_STICKIES -> StickyNoteVisibilityMode.COLLAPSED_PINS
            StickyNoteVisibilityMode.COLLAPSED_PINS -> StickyNoteVisibilityMode.HIDDEN
            StickyNoteVisibilityMode.HIDDEN -> StickyNoteVisibilityMode.FULL_STICKIES
        }
        _uiState.update { it.copy(stickyNoteVisibilityMode = next) }
        viewModelScope.launch { preferencesRepository.setStickyNoteVisibilityMode(next) }
    }

    fun adjustNotePageOffset(delta: Int) {
        val entryId = activeEntryId ?: return
        val next = (_uiState.value.notePageOffset + delta).coerceIn(-5, 5)
        _uiState.update { it.copy(notePageOffset = next, autoOffsetSuggestion = null) }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            notesDao.upsertPageOffset(NotePageOffsetEntity(entryId, next, System.currentTimeMillis()))
        }
    }

    fun applyAutoOffsetSuggestion() {
        val suggestion = _uiState.value.autoOffsetSuggestion ?: return
        adjustNotePageOffset(suggestion - _uiState.value.notePageOffset)
    }

    fun dismissAutoOffsetSuggestion() {
        _uiState.update { it.copy(autoOffsetSuggestion = null) }
    }

    fun openSibling(entry: Entry) {
        val st = _uiState.value
        open(
            sourceId = st.sourceId,
            workId = st.workId,
            entryId = entry.id,
            entryKey = entry.sourceKey,
            title = entry.title,
        )
    }

    override fun onCleared() {
        notesObserveJob?.cancel()
        notesTickerJob?.cancel()
        pipeline?.clear()
        panelAiUpscaler.clearCache()
        super.onCleared()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderScreen(
    sourceId: String,
    workId: String,
    entryId: String,
    entryKey: String,
    title: String,
    guideId: String? = null,
    guideItemId: String? = null,
    workKey: String? = null,
    workTitle: String? = null,
    coverUrl: String? = null,
    initialPageIndex: Int? = null,
    highlightNoteId: String? = null,
    onReaderClosed: () -> Unit = {},
    onBack: () -> Unit,
    viewModel: ReaderViewModel = hiltViewModel(),
) {
    DisposableEffect(Unit) {
        onDispose { onReaderClosed() }
    }
    LaunchedEffect(sourceId, workId, entryId, entryKey, guideId, guideItemId, workKey, workTitle, coverUrl, initialPageIndex, highlightNoteId) {
        viewModel.open(
            sourceId = sourceId,
            workId = workId,
            entryId = entryId,
            entryKey = entryKey,
            title = title,
            guideId = guideId,
            guideItemId = guideItemId,
            workKey = workKey,
            workTitle = workTitle,
            coverUrl = coverUrl,
            initialPageIndex = initialPageIndex,
            highlightNoteId = highlightNoteId,
        )
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val mlModelStatus by viewModel.mlModelStatus.collectAsStateWithLifecycle()
    val upscalerModelStatus by viewModel.upscalerModelStatus.collectAsStateWithLifecycle()
    var showHud by remember { mutableStateOf(true) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var webtoonAutoScrollActive by remember(state.activeEntryId) { mutableStateOf(false) }
    var placingStickyMode by remember(state.activeEntryId) { mutableStateOf(false) }
    var pendingStickyDraft by remember(state.activeEntryId) { mutableStateOf<Triple<Int, Float, Float>?>(null) }
    var pendingInlineStylusDraft by remember(state.activeEntryId) { mutableStateOf<InlineStylusDraft?>(null) }
    var activeNoteThreadId by remember(state.activeEntryId, state.highlightNoteId) { mutableStateOf(state.highlightNoteId) }
    val handleCreateNoteAt: (Int, Float, Float, Boolean) -> Unit = { pageIdx, nx, ny, isStylus ->
        placingStickyMode = false
        if (isStylus) {
            pendingStickyDraft = null
            pendingInlineStylusDraft = InlineStylusDraft(pageIdx, nx, ny)
        } else {
            pendingInlineStylusDraft = null
            pendingStickyDraft = Triple(pageIdx, nx, ny)
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                viewModel.onReaderSessionPaused()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onReaderSessionPaused()
        }
    }

    val config = LocalConfiguration.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val isLandscape = config.screenWidthDp > config.screenHeightDp * 1.15f
    LaunchedEffect(isLandscape) {
        viewModel.setLandscapeLayout(isLandscape)
    }

    val view = LocalView.current
    DisposableEffect(state.keepScreenOn, state.hardwareBrightness, view) {
        val window = (view.context as? Activity)?.window
        if (state.keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        window?.attributes = window?.attributes?.apply {
            screenBrightness = if (state.hardwareBrightness < 0f) {
                WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            } else {
                state.hardwareBrightness.coerceIn(0.05f, 1.0f)
            }
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window?.attributes = window?.attributes?.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }

    val density = LocalDensity.current
    val activity = context as? android.app.Activity
    var hingeGutterDp by remember { mutableStateOf(0.dp) }
    LaunchedEffect(activity) {
        if (activity == null) return@LaunchedEffect
        WindowInfoTracker.getOrCreate(activity)
            .windowLayoutInfo(activity)
            .collect { info ->
                val fold = info.displayFeatures
                    .filterIsInstance<FoldingFeature>()
                    .firstOrNull { it.orientation == FoldingFeature.Orientation.VERTICAL }
                hingeGutterDp = if (fold != null) {
                    val rawPx = fold.bounds.width().coerceAtLeast(0)
                    with(density) { (if (rawPx > 0) rawPx.toDp() else 16.dp) }
                } else {
                    0.dp
                }
            }
    }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(state.volumeKeyNavigation, state.hardwareKeyNavEnabled) {
        if (state.volumeKeyNavigation || state.hardwareKeyNavEnabled) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    val effectivePageCurl = state.pageCurlEnabled && !state.eInkModeEnabled
    val effectiveColorFilter = if (state.eInkModeEnabled && state.colorFilter == ReaderColorFilter.NONE) {
        ReaderColorFilter.HIGH_CONTRAST
    } else {
        state.colorFilter
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    when (
                        ReaderHardwareKeyMapper.mapKeyCode(
                            nativeKeyCode = keyEvent.nativeKeyEvent.keyCode,
                            isRtl = state.readingMode.isRtl,
                            volumeKeyNavEnabled = state.volumeKeyNavigation,
                            hardwareKeyNavEnabled = state.hardwareKeyNavEnabled,
                            invertDirection = state.hardwareKeyInvertDirection,
                        )
                    ) {
                        HardwareKeyAction.NEXT -> {
                            viewModel.stepPageByVolume(forward = true)
                            true
                        }
                        HardwareKeyAction.PREV -> {
                            viewModel.stepPageByVolume(forward = false)
                            true
                        }
                        HardwareKeyAction.TOGGLE_HUD -> {
                            showHud = !showHud
                            true
                        }
                        HardwareKeyAction.NONE -> false
                    }
                } else {
                    false
                }
            },
    ) {
        when {
            state.isLoading -> {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
            state.error != null -> {
                Text(
                    text = state.error ?: "Reader error",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                )
            }
            state.pages.isEmpty() -> {
                Text(
                    text = "No readable pages found in this issue.",
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            state.readingMode.isVertical -> {
                WebtoonVerticalReader(
                    entryId = state.activeEntryId,
                    pageCount = state.pages.size,
                    currentPageIndex = state.currentPageIndex,
                    scrollSyncToken = state.scrollSyncToken,
                    cropGeneration = state.cropGeneration,
                    colorFilter = effectiveColorFilter.toComposeColorFilter(),
                    crispInkEnabled = state.crispInkShaderEnabled,
                    autoScrollActive = webtoonAutoScrollActive,
                    autoScrollSpeed = state.webtoonAutoScrollSpeed,
                    onStopAutoScroll = { webtoonAutoScrollActive = false },
                    noteThreads = state.noteThreads,
                    notePageOffset = state.notePageOffset,
                    pageVisualHashes = state.pageVisualHashes,
                    activeFileFingerprint = state.activeFileFingerprint,
                    visibilityMode = state.stickyNoteVisibilityMode,
                    myAuthorId = state.myAuthorId,
                    highlightNoteId = state.highlightNoteId,
                    onOpenThread = { activeNoteThreadId = it.note.id },
                    onMoveNote = viewModel::moveStickyNote,
                    onPageDecoded = viewModel::recordPageVisualHash,
                    placingStickyMode = placingStickyMode,
                    inlineStylusDraft = pendingInlineStylusDraft,
                    myDisplayName = state.myDisplayName,
                    myPinColorHex = state.myPinColorHex,
                    onSaveInlineStylusDraft = { pageIdx, nx, ny, strokes ->
                        viewModel.createStickyNote(pageIndex = pageIdx, xNorm = nx, yNorm = ny, body = "", inkStrokes = strokes)
                        pendingInlineStylusDraft = null
                    },
                    onDismissInlineStylusDraft = { pendingInlineStylusDraft = null },
                    onPlaceStickyNote = handleCreateNoteAt,
                    onLongPressCreate = handleCreateNoteAt,
                    loadPage = viewModel::loadDecodedPage,
                    onCurrentPageChanged = { page -> viewModel.onPageSelected(page, fromExternalControl = false) },
                    onToggleHud = { showHud = !showHud },
                )
            }
            state.readingMode.isSmartPanel -> {
                SmartPanelGuidedReader(
                    pageCount = state.pages.size,
                    currentPageIndex = state.currentPageIndex,
                    initialPanelIndex = state.initialPanelIndex,
                    isRtl = state.readingMode.isRtl,
                    tapZoneMode = state.tapZoneMode,
                    cropGeneration = state.cropGeneration,
                    colorFilter = effectiveColorFilter.toComposeColorFilter(),
                    crispInkEnabled = state.crispInkShaderEnabled,
                    panelAiUpscaleEnabled = state.panelAiUpscaleEnabled,
                    showFloatingPill = !showHud && !state.showEndOfIssueBanner,
                    hardwareStepEvents = viewModel.smartPanelStepEvents,
                    enhancePanel = viewModel::enhancePanelBitmap,
                    noteThreads = state.noteThreads,
                    notePageOffset = state.notePageOffset,
                    pageVisualHashes = state.pageVisualHashes,
                    activeFileFingerprint = state.activeFileFingerprint,
                    visibilityMode = state.stickyNoteVisibilityMode,
                    myAuthorId = state.myAuthorId,
                    highlightNoteId = state.highlightNoteId,
                    onOpenThread = { activeNoteThreadId = it.note.id },
                    onMoveNote = viewModel::moveStickyNote,
                    onPageDecoded = viewModel::recordPageVisualHash,
                    placingStickyMode = placingStickyMode,
                    inlineStylusDraft = pendingInlineStylusDraft,
                    myDisplayName = state.myDisplayName,
                    myPinColorHex = state.myPinColorHex,
                    onSaveInlineStylusDraft = { pageIdx, nx, ny, strokes ->
                        viewModel.createStickyNote(pageIndex = pageIdx, xNorm = nx, yNorm = ny, body = "", inkStrokes = strokes)
                        pendingInlineStylusDraft = null
                    },
                    onDismissInlineStylusDraft = { pendingInlineStylusDraft = null },
                    onPlaceStickyNote = handleCreateNoteAt,
                    onLongPressCreate = handleCreateNoteAt,
                    loadPage = viewModel::loadDecodedPage,
                    loadPanels = viewModel::loadPanelsForPage,
                    onPageSelected = { page -> viewModel.onPageSelected(page, fromExternalControl = false) },
                    onPanelChanged = viewModel::onPanelStateUpdated,
                    onToggleHud = { showHud = !showHud },
                )
            }
            else -> {
                PagedSpreadReader(
                    spreads = state.spreads,
                    currentPageIndex = state.currentPageIndex,
                    isRtl = state.readingMode.isRtl,
                    tapZoneMode = state.tapZoneMode,
                    pageCurlEnabled = effectivePageCurl,
                    eInkModeEnabled = state.eInkModeEnabled,
                    hingeGutterDp = hingeGutterDp,
                    dimensionsByPage = state.dimensionsByPage,
                    cropGeneration = state.cropGeneration,
                    colorFilter = effectiveColorFilter.toComposeColorFilter(),
                    crispInkEnabled = state.crispInkShaderEnabled,
                    noteThreads = state.noteThreads,
                    notePageOffset = state.notePageOffset,
                    pageVisualHashes = state.pageVisualHashes,
                    activeFileFingerprint = state.activeFileFingerprint,
                    visibilityMode = state.stickyNoteVisibilityMode,
                    myAuthorId = state.myAuthorId,
                    highlightNoteId = state.highlightNoteId,
                    onOpenThread = { activeNoteThreadId = it.note.id },
                    onMoveNote = viewModel::moveStickyNote,
                    onPageDecoded = viewModel::recordPageVisualHash,
                    placingStickyMode = placingStickyMode,
                    inlineStylusDraft = pendingInlineStylusDraft,
                    myDisplayName = state.myDisplayName,
                    myPinColorHex = state.myPinColorHex,
                    onSaveInlineStylusDraft = { pageIdx, nx, ny, strokes ->
                        viewModel.createStickyNote(pageIndex = pageIdx, xNorm = nx, yNorm = ny, body = "", inkStrokes = strokes)
                        pendingInlineStylusDraft = null
                    },
                    onDismissInlineStylusDraft = { pendingInlineStylusDraft = null },
                    onPlaceStickyNote = handleCreateNoteAt,
                    onLongPressCreate = handleCreateNoteAt,
                    loadPage = viewModel::loadDecodedPage,
                    onPageSelected = { page -> viewModel.onPageSelected(page, fromExternalControl = false) },
                    onToggleHud = { showHud = !showHud },
                )
            }
        }

        // Night dimmer overlay sits above comic pages and below HUD controls
        if (state.brightnessDim > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = state.brightnessDim)),
            )
        }

        // Top HUD (dark scrim extends cleanly behind the status bar)
        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(tween(110)),
            exit = fadeOut(tween(90)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                TopAppBar(
                    modifier = Modifier.statusBarsPadding(),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = Color.White,
                        navigationIconContentColor = Color.White,
                        actionIconContentColor = Color.White,
                    ),
                title = {
                    Column {
                        Text(
                            text = state.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        val subtitle = state.guideContext?.let { ctx ->
                            "EVENT ${ctx.currentStepNumber}/${ctx.totalSteps} • ${ctx.guideTitle}"
                        } ?: state.readingMode.displayLabel()
                        Text(
                            text = subtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.guideContext != null) {
                                ReaderHudAccent
                            } else {
                                Color.White.copy(alpha = 0.78f)
                            },
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    val isPanelMode = state.readingMode.isSmartPanel
                    Surface(
                        color = if (isPanelMode) ReaderHudAccent else Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, ReaderHudAccent.copy(alpha = 0.8f)),
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .clickable(onClick = viewModel::toggleSmartPanelMode),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = "Toggle Auto-Zoom Panels",
                                tint = if (isPanelMode) Color(0xFF04121F) else ReaderHudAccent,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "PANELS",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Black,
                                color = if (isPanelMode) Color(0xFF04121F) else ReaderHudAccent,
                            )
                        }
                    }
                    val dirLabel = when {
                        state.readingMode.isVertical -> "↓ STRIP"
                        state.readingMode.isRtl -> "← RTL"
                        else -> "LTR →"
                    }
                    Surface(
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, ReaderHudAccent.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .clickable(onClick = viewModel::toggleHorizontalDirection),
                    ) {
                        Text(
                            text = dirLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            color = ReaderHudAccent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        )
                    }
                    val isBookmarked = state.currentPageIndex in state.bookmarkedPages
                    IconButton(onClick = {
                        placingStickyMode = !placingStickyMode
                        if (placingStickyMode) showHud = false
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.NoteAdd,
                            contentDescription = "Drop sticky note",
                            tint = if (placingStickyMode) Color(0xFFFBBF24) else Color.White,
                        )
                    }
                    IconButton(onClick = viewModel::toggleBookmarkCurrentPage) {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = if (isBookmarked) "Remove bookmark" else "Bookmark page",
                            tint = if (isBookmarked) Color(0xFFFFCC00) else Color.White,
                        )
                    }
                    if (state.readingMode.isVertical) {
                        IconButton(onClick = { webtoonAutoScrollActive = !webtoonAutoScrollActive }) {
                            Icon(
                                imageVector = if (webtoonAutoScrollActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (webtoonAutoScrollActive) "Pause auto-scroll" else "Start auto-scroll",
                                tint = if (webtoonAutoScrollActive) ReaderHudAccent else Color.White,
                            )
                        }
                    }
                    IconButton(onClick = { showSettingsSheet = true }) {
                        Icon(Icons.Rounded.Tune, contentDescription = "Reader Settings")
                    }
                },
                )
            }
        }

        // Placement crosshair hint banner when user tapped "+ Sticky Note"
        AnimatedVisibility(
            visible = placingStickyMode,
            enter = fadeIn(tween(110)),
            exit = fadeOut(tween(90)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 12.dp),
        ) {
            Surface(
                color = Color(0xE614181F),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.5.dp, Color(0xFFFBBF24)),
                modifier = Modifier.clickable { placingStickyMode = false },
            ) {
                Text(
                    text = "Tap anywhere on the page to pin a sticky note • Tap here to cancel",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        // Auto-offset alignment suggestion banner when dHash matches a shifted edition (±1/±2 pages)
        AnimatedVisibility(
            visible = state.autoOffsetSuggestion != null && !placingStickyMode,
            enter = fadeIn(tween(110)),
            exit = fadeOut(tween(90)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = if (showHud) 68.dp else 12.dp),
        ) {
            val shift = state.autoOffsetSuggestion ?: 0
            Surface(
                color = Color(0xEB0F172A),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, ReaderHudAccent.copy(alpha = 0.8f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Partner notes match ${if (shift > 0) "+$shift" else shift} page",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Surface(
                        color = ReaderHudAccent,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable(onClick = viewModel::applyAutoOffsetSuggestion),
                    ) {
                        Text(
                            text = "Align",
                            color = Color(0xFF04121F),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Text(
                        text = "Dismiss",
                        color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.clickable(onClick = viewModel::dismissAutoOffsetSuggestion),
                    )
                }
            }
        }

        // Stacked Bottom Controls: End-of-Issue Transition Card cleanly above Bottom Scrubber HUD
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AnimatedVisibility(
                visible = state.showEndOfIssueBanner && (state.guideContext != null || state.nextEntry != null),
                enter = fadeIn(tween(130)),
                exit = fadeOut(tween(90)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .then(
                        if (showHud && state.pages.isNotEmpty()) {
                            Modifier
                        } else {
                            Modifier
                                .navigationBarsPadding()
                                .padding(bottom = 24.dp)
                        },
                    ),
            ) {
                EndOfIssueTransitionCard(
                    guideContext = state.guideContext,
                    nextEntry = state.nextEntry,
                    onOpenNextInEvent = viewModel::openNextInEvent,
                    onRetryResolve = { viewModel.resolveNextGuideStep(force = true) },
                    onOpenNextSibling = { entry -> viewModel.openSibling(entry) },
                    onBackToGuide = onBack,
                    onDismiss = viewModel::dismissEndOfIssueBanner,
                )
            }

            AnimatedVisibility(
                visible = showHud && state.pages.isNotEmpty(),
                enter = fadeIn(tween(110)),
                exit = fadeOut(tween(90)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.82f),
                    contentColor = Color.White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (state.readingMode.isSmartPanel && state.activePagePanelCount > 0) {
                                    "Page ${state.currentPageIndex + 1} / ${state.pages.size}  •  Panel ${state.currentPanelIndex + 1} / ${state.activePagePanelCount}"
                                } else {
                                    "Page ${state.currentPageIndex + 1} / ${state.pages.size}"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (state.noteThreads.isNotEmpty()) {
                                val visLabel = when (state.stickyNoteVisibilityMode) {
                                    StickyNoteVisibilityMode.FULL_STICKIES -> "STICKIES ${state.noteThreads.size}"
                                    StickyNoteVisibilityMode.COLLAPSED_PINS -> "PINS ${state.noteThreads.size}"
                                    StickyNoteVisibilityMode.HIDDEN -> "NOTES OFF"
                                }
                                Surface(
                                    color = when (state.stickyNoteVisibilityMode) {
                                        StickyNoteVisibilityMode.FULL_STICKIES -> Color(0xFFFBBF24).copy(alpha = 0.22f)
                                        StickyNoteVisibilityMode.COLLAPSED_PINS -> ReaderHudAccent.copy(alpha = 0.20f)
                                        StickyNoteVisibilityMode.HIDDEN -> Color.White.copy(alpha = 0.12f)
                                    },
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        when (state.stickyNoteVisibilityMode) {
                                            StickyNoteVisibilityMode.FULL_STICKIES -> Color(0xFFFBBF24)
                                            StickyNoteVisibilityMode.COLLAPSED_PINS -> ReaderHudAccent
                                            StickyNoteVisibilityMode.HIDDEN -> Color.White.copy(alpha = 0.35f)
                                        },
                                    ),
                                    modifier = Modifier.clickable(onClick = viewModel::cycleStickyNoteVisibility),
                                ) {
                                    Text(
                                        text = visLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Black,
                                        color = when (state.stickyNoteVisibilityMode) {
                                            StickyNoteVisibilityMode.FULL_STICKIES -> Color(0xFFFDE68A)
                                            StickyNoteVisibilityMode.COLLAPSED_PINS -> ReaderHudAccent
                                            StickyNoteVisibilityMode.HIDDEN -> Color.White.copy(alpha = 0.7f)
                                        },
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    )
                                }
                            }
                            if (state.readingMode.isSmartPanel) {
                                Text(
                                    text = "Smart Panel",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ReaderHudAccent,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            } else if (effectivePageCurl && !state.readingMode.isVertical) {
                                Text(
                                    text = "AGSL Curl Active",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ReaderHudAccent,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        PageThumbnailScrubberStrip(
                            entryId = state.activeEntryId,
                            cropGeneration = state.cropGeneration,
                            pageCount = state.pages.size,
                            currentPageIndex = state.currentPageIndex,
                            bookmarkedPages = state.bookmarkedPages,
                            loadThumbnail = viewModel::loadThumbnail,
                            onSelectPage = { page -> viewModel.onPageSelected(page, fromExternalControl = true) },
                        )
                        if (state.pages.size > 1) {
                            Slider(
                                value = state.currentPageIndex.toFloat(),
                                onValueChange = { viewModel.onPageSelected(it.roundToInt(), fromExternalControl = true) },
                                valueRange = 0f..state.pages.lastIndex.toFloat(),
                            )
                        }
                        if (state.previousEntry != null || state.nextEntry != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (state.previousEntry != null) {
                                    IconButton(onClick = { viewModel.openSibling(state.previousEntry!!) }) {
                                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous Issue", tint = Color.White)
                                    }
                                } else {
                                    Spacer(modifier = Modifier.height(1.dp))
                                }
                                if (state.nextEntry != null) {
                                    androidx.compose.material3.TextButton(
                                        onClick = { viewModel.openSibling(state.nextEntry!!) },
                                        modifier = Modifier.weight(1f, fill = false),
                                    ) {
                                        Text(
                                            text = "Next: ${state.nextEntry!!.title}",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = Color.White,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next Issue", tint = Color.White)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val draft = pendingStickyDraft
    if (draft != null) {
        CreateStickyNoteSheet(
            pageNumber = draft.first + 1,
            authorName = state.myDisplayName,
            authorColorHex = state.myPinColorHex,
            onDismiss = { pendingStickyDraft = null },
            onSave = { body, strokes ->
                viewModel.createStickyNote(draft.first, draft.second, draft.third, body, strokes)
                pendingStickyDraft = null
            },
        )
    }

    val openThread = activeNoteThreadId?.let { id -> state.noteThreads.firstOrNull { it.note.id == id } }
    if (openThread != null) {
        NoteThreadSheet(
            thread = openThread,
            myAuthorId = state.myAuthorId,
            currentPageOffset = state.notePageOffset,
            syncStatusText = state.notesSyncStatusText,
            onDismiss = { activeNoteThreadId = null },
            onEditNote = viewModel::updateStickyNote,
            onDeleteNote = viewModel::deleteStickyNote,
            onAddReply = viewModel::addNoteReply,
            onDeleteReply = viewModel::deleteNoteReply,
            onToggleReaction = viewModel::toggleNoteReaction,
            onAdjustPageOffset = viewModel::adjustNotePageOffset,
        )
    }

    if (showSettingsSheet) {
        ModalBottomSheet(onDismissRequest = { showSettingsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Reading Mode", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val modes = listOf(
                    ReadingMode.SINGLE_PAGE_LTR,
                    ReadingMode.SINGLE_PAGE_RTL,
                    ReadingMode.TWO_PAGE_SPREAD_LTR,
                    ReadingMode.TWO_PAGE_SPREAD_RTL,
                    ReadingMode.SMART_PANEL_LTR,
                    ReadingMode.SMART_PANEL_RTL,
                    ReadingMode.WEBTOON_VERTICAL,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    modes.forEach { mode ->
                        FilterChip(
                            selected = state.readingMode == mode,
                            onClick = { viewModel.setReadingMode(mode) },
                            label = { Text(mode.displayLabel()) },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "GPU Page-Curl Transition (AGSL)",
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                    )
                    Switch(
                        checked = state.pageCurlEnabled,
                        onCheckedChange = viewModel::setPageCurlEnabled,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Auto-Detect Double-Page Splashes",
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                    )
                    Switch(
                        checked = state.autoDetectSpreads,
                        onCheckedChange = viewModel::setAutoDetectSpreads,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Separate Cover Page in Spreads",
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                    )
                    Switch(
                        checked = state.spreadSoloCoverPage,
                        onCheckedChange = viewModel::setSpreadSoloCoverPage,
                    )
                }

                val ctx = androidx.compose.ui.platform.LocalContext.current
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (state.hardwareBrightness < 0f) {
                                "Screen Brightness (System Auto)"
                            } else {
                                "Screen Brightness (${(state.hardwareBrightness * 100).roundToInt()}%)"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (state.hardwareBrightness >= 0f) {
                            androidx.compose.material3.TextButton(onClick = { viewModel.setHardwareBrightness(-1f) }) {
                                Text("Auto")
                            }
                        }
                    }
                    Slider(
                        value = if (state.hardwareBrightness < 0f) 0.5f else state.hardwareBrightness,
                        onValueChange = { viewModel.setHardwareBrightness(it) },
                        valueRange = 0.05f..1.0f,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { viewModel.saveCurrentPageToGallery(ctx) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Save Page", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { viewModel.shareCurrentPageImage(ctx) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Share Page", maxLines = 1)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Auto 2-Page Spread in Landscape",
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                    )
                    Switch(
                        checked = state.autoLandscapeSpread,
                        onCheckedChange = viewModel::setAutoLandscapeSpread,
                    )
                }

                Text("Tap Zones", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(ReaderTapZoneMode.entries) { mode ->
                        FilterChip(
                            selected = state.tapZoneMode == mode,
                            onClick = { viewModel.setTapZoneMode(mode) },
                            label = {
                                Text(
                                    when (mode) {
                                        ReaderTapZoneMode.STANDARD -> "Standard"
                                        ReaderTapZoneMode.EDGE_ONLY -> "Edges"
                                        ReaderTapZoneMode.L_SHAPED -> "L-Shape"
                                        ReaderTapZoneMode.DISABLED -> "Off"
                                    },
                                )
                            },
                        )
                    }
                }

                if (state.readingMode.isVertical) {
                    Text("Auto-Scroll Speed", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(0.55f to "Slow", 1.0f to "Medium", 1.8f to "Fast").forEach { (spd, label) ->
                            FilterChip(
                                selected = abs(state.webtoonAutoScrollSpeed - spd) < 0.2f,
                                onClick = { viewModel.setWebtoonAutoScrollSpeed(spd) },
                                label = { Text(label) },
                            )
                        }
                    }
                }

                if (state.bookmarkedPages.isNotEmpty()) {
                    Text("Bookmarked Pages", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(state.bookmarkedPages.sorted()) { pageIdx ->
                            FilterChip(
                                selected = pageIdx == state.currentPageIndex,
                                onClick = {
                                    viewModel.onPageSelected(pageIdx, fromExternalControl = true)
                                    showSettingsSheet = false
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Bookmark,
                                        contentDescription = null,
                                        tint = Color(0xFFFFCC00),
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = { Text("Page ${pageIdx + 1}") },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Keep Screen Awake While Reading",
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                    )
                    Switch(
                        checked = state.keepScreenOn,
                        onCheckedChange = viewModel::setKeepScreenOn,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Volume Keys Turn Pages",
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                    )
                    Switch(
                        checked = state.volumeKeyNavigation,
                        onCheckedChange = viewModel::setVolumeKeyNavigation,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Bluetooth / Keyboard / Gamepad Controls",
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                    )
                    Switch(
                        checked = state.hardwareKeyNavEnabled,
                        onCheckedChange = viewModel::setHardwareKeyNavEnabled,
                    )
                }

                if (state.volumeKeyNavigation || state.hardwareKeyNavEnabled) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Invert Hardware Key Direction",
                            modifier = Modifier.weight(1f).padding(end = 12.dp),
                        )
                        Switch(
                            checked = state.hardwareKeyInvertDirection,
                            onCheckedChange = viewModel::setHardwareKeyInvertDirection,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "E-Ink Display Mode (Zero Animations)",
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                    )
                    Switch(
                        checked = state.eInkModeEnabled,
                        onCheckedChange = viewModel::setEInkModeEnabled,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Auto-Crop Uniform Page Margins",
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                    )
                    Switch(
                        checked = state.cropBorders,
                        onCheckedChange = viewModel::setCropBorders,
                    )
                }

                Text("Color Filter", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(ReaderColorFilter.entries) { filter ->
                        FilterChip(
                            selected = state.colorFilter == filter,
                            onClick = { viewModel.setColorFilter(filter) },
                            label = { Text(filter.shortLabel()) },
                        )
                    }
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Night Brightness Dimmer")
                        Text(
                            text = "${(state.brightnessDim * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Slider(
                        value = state.brightnessDim,
                        onValueChange = viewModel::setBrightnessDim,
                        valueRange = 0f..0.75f,
                    )
                }

                HorizontalDivider()
                Text(
                    text = "Smart Panel Neural Detector (YOLO13n + Hybrid CV)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                var modelUrlInput by remember { mutableStateOf("") }
                when (val ml = mlModelStatus) {
                    is MlModelStatus.NotInstalled -> {
                        Text(
                            text = "Bundled YOLO13n neural detector with pixel-gutter CV refinement is active. Optionally install a custom .onnx model.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = modelUrlInput,
                            onValueChange = { modelUrlInput = it },
                            label = { Text("ONNX Model URL (.onnx)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            enabled = modelUrlInput.isNotBlank(),
                            onClick = { viewModel.downloadMlModel(modelUrlInput) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Download & Verify ONNX Model")
                        }
                    }
                    is MlModelStatus.Downloading -> {
                        Text(
                            text = "Downloading ONNX model... ${(ml.progressFraction * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        LinearProgressIndicator(
                            progress = { ml.progressFraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    is MlModelStatus.Installed -> {
                        val mb = "%.1f MB".format(ml.fileSizeBytes / (1024f * 1024f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Use ONNX ML for Borderless Pages")
                                Text(
                                    text = "Model installed ($mb)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Switch(
                                checked = state.smartPanelMlEnabled,
                                onCheckedChange = viewModel::setSmartPanelMlEnabled,
                            )
                        }
                        OutlinedButton(
                            onClick = viewModel::deleteMlModel,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Remove ONNX Model")
                        }
                    }
                    is MlModelStatus.Error -> {
                        Text(
                            text = ml.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        OutlinedTextField(
                            value = modelUrlInput,
                            onValueChange = { modelUrlInput = it },
                            label = { Text("ONNX Model URL (.onnx)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            enabled = modelUrlInput.isNotBlank(),
                            onClick = { viewModel.downloadMlModel(modelUrlInput) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Retry Download")
                        }
                    }
                }

                HorizontalDivider()
                Text(
                    text = "Zoom Sharpness & AI Upscaling",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Crisp Ink GPU Sharpening (AGSL)")
                        Text(
                            text = "Instant 60fps ink & text sharpening across all modes (0 MB)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.crispInkShaderEnabled,
                        onCheckedChange = viewModel::setCrispInkShaderEnabled,
                    )
                }

                var upscalerUrlInput by remember { mutableStateOf("") }
                var showCustomUpscalerUrl by remember { mutableStateOf(false) }
                when (val up = upscalerModelStatus) {
                    is MlModelStatus.NotInstalled -> {
                        Text(
                            text = "Optional on-demand upscaler for low-res web scans (${PanelAiUpscaler.DEFAULT_MODEL_NAME}). Native HD comics already decode at full 4K resolution.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = { viewModel.downloadUpscalerModel() },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Download AI Upscaler (2.4 MB)")
                        }
                        TextButton(
                            onClick = { showCustomUpscalerUrl = !showCustomUpscalerUrl },
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            Text(if (showCustomUpscalerUrl) "Hide custom URL" else "Use custom .onnx URL")
                        }
                        if (showCustomUpscalerUrl) {
                            OutlinedTextField(
                                value = upscalerUrlInput,
                                onValueChange = { upscalerUrlInput = it },
                                label = { Text("Custom Upscaler URL (.onnx)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedButton(
                                enabled = upscalerUrlInput.isNotBlank(),
                                onClick = { viewModel.downloadUpscalerModel(upscalerUrlInput, expectedSha256 = null) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Download Custom Upscaler")
                            }
                        }
                    }
                    is MlModelStatus.Downloading -> {
                        Text(
                            text = "Downloading AI upscaler... ${(up.progressFraction * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        LinearProgressIndicator(
                            progress = { up.progressFraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    is MlModelStatus.Installed -> {
                        val mb = "%.1f MB".format(up.fileSizeBytes / (1024f * 1024f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("AI Upscale Zoomed Panels")
                                Text(
                                    text = "Model installed ($mb) • runs on low-res panels only",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Switch(
                                checked = state.panelAiUpscaleEnabled,
                                onCheckedChange = viewModel::setPanelAiUpscaleEnabled,
                            )
                        }
                        OutlinedButton(
                            onClick = viewModel::deleteUpscalerModel,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Remove Upscaler Model")
                        }
                    }
                    is MlModelStatus.Error -> {
                        Text(
                            text = up.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Button(
                            onClick = { viewModel.downloadUpscalerModel() },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Retry Default Download (2.4 MB)")
                        }
                        OutlinedTextField(
                            value = upscalerUrlInput,
                            onValueChange = { upscalerUrlInput = it },
                            label = { Text("Custom Upscaler URL (.onnx)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (upscalerUrlInput.isNotBlank()) {
                            OutlinedButton(
                                onClick = { viewModel.downloadUpscalerModel(upscalerUrlInput, expectedSha256 = null) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Download Custom Upscaler")
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun PagedSpreadReader(
    spreads: List<ReaderSpread>,
    currentPageIndex: Int,
    isRtl: Boolean,
    tapZoneMode: ReaderTapZoneMode,
    pageCurlEnabled: Boolean,
    eInkModeEnabled: Boolean = false,
    hingeGutterDp: androidx.compose.ui.unit.Dp = 0.dp,
    dimensionsByPage: Map<Int, PageDimensions> = emptyMap(),
    cropGeneration: Int,
    colorFilter: ColorFilter?,
    crispInkEnabled: Boolean = false,
    noteThreads: List<NoteThread> = emptyList(),
    notePageOffset: Int = 0,
    pageVisualHashes: Map<Int, Long> = emptyMap(),
    activeFileFingerprint: String? = null,
    visibilityMode: StickyNoteVisibilityMode = StickyNoteVisibilityMode.FULL_STICKIES,
    myAuthorId: String = "local-reader",
    highlightNoteId: String? = null,
    onOpenThread: (NoteThread) -> Unit = {},
    onMoveNote: (String, Float, Float) -> Unit = { _, _, _ -> },
    onPageDecoded: (Int, DecodedPage) -> Unit = { _, _ -> },
    placingStickyMode: Boolean = false,
    inlineStylusDraft: InlineStylusDraft? = null,
    myDisplayName: String = "You",
    myPinColorHex: Long = NoteColorPalette.HERO_RED,
    onSaveInlineStylusDraft: (Int, Float, Float, List<InkStroke>) -> Unit = { _, _, _, _ -> },
    onDismissInlineStylusDraft: () -> Unit = {},
    onPlaceStickyNote: (Int, Float, Float, Boolean) -> Unit = { _, _, _, _ -> },
    onLongPressCreate: (Int, Float, Float, Boolean) -> Unit = { _, _, _, _ -> },
    loadPage: suspend (Int) -> DecodedPage?,
    onPageSelected: (Int) -> Unit,
    onToggleHud: () -> Unit,
) {
    if (spreads.isEmpty()) return
    val currentSpreadIdx = PageSpreadPlanner.spreadIndexForPage(spreads, currentPageIndex)
    val activeSpread = spreads[currentSpreadIdx]
    val nextSpread = spreads.getOrNull(currentSpreadIdx + 1)

    val scope = rememberCoroutineScope()
    val curlProgress = remember { Animatable(0f) }
    var isAnimatingCurl by remember { mutableStateOf(false) }
    var targetZoom by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(currentSpreadIdx) {
        targetZoom = 1f
        panOffset = Offset.Zero
    }
    val animatedZoom by animateFloatAsState(
        targetValue = targetZoom,
        animationSpec = if (eInkModeEnabled) tween(0) else spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessHigh),
        label = "pageZoom",
    )

    val latestSpreads by rememberUpdatedState(spreads)
    val latestSpreadIdx by rememberUpdatedState(currentSpreadIdx)
    val latestIsRtl by rememberUpdatedState(isRtl)
    val latestTapZoneMode by rememberUpdatedState(tapZoneMode)
    val latestCurlEnabled by rememberUpdatedState(pageCurlEnabled)
    val latestOnPageSelected by rememberUpdatedState(onPageSelected)
    val latestOnToggleHud by rememberUpdatedState(onToggleHud)

    fun goNext() {
        if (isAnimatingCurl) return
        val next = latestSpreads.getOrNull(latestSpreadIdx + 1) ?: return
        if (latestCurlEnabled) {
            isAnimatingCurl = true
            scope.launch {
                try {
                    curlProgress.animateTo(1f, animationSpec = tween(145))
                    latestOnPageSelected(next.primaryPageIndex)
                    curlProgress.snapTo(0f)
                } finally {
                    isAnimatingCurl = false
                }
            }
        } else {
            latestOnPageSelected(next.primaryPageIndex)
        }
    }

    fun goPrev() {
        if (isAnimatingCurl) return
        val prev = latestSpreads.getOrNull(latestSpreadIdx - 1) ?: return
        scope.launch { curlProgress.snapTo(0f) }
        latestOnPageSelected(prev.primaryPageIndex)
    }

    val density = LocalDensity.current
    val gapPx = with(density) { if (hingeGutterDp > 0.dp) hingeGutterDp.toPx() else 2.dp.toPx() }
    val dimPairs = remember(dimensionsByPage) {
        dimensionsByPage.mapValues { it.value.width to it.value.height }
    }
    val latestLongPress by rememberUpdatedState(onLongPressCreate)
    val latestPlacingStickyMode by rememberUpdatedState(placingStickyMode)
    val latestOnPlaceStickyNote by rememberUpdatedState(onPlaceStickyNote)
    val latestHasInlineStylusDraft by rememberUpdatedState(inlineStylusDraft != null)
    var lastDownWasStylus by remember { mutableStateOf(false) }
    val latestDimPairs by rememberUpdatedState(dimPairs)
    val latestGapPx by rememberUpdatedState(gapPx)
    val latestAnimatedZoom by rememberUpdatedState(animatedZoom)
    val latestPanOffset by rememberUpdatedState(panOffset)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                trackStylusGesture { lastDownWasStylus = it }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { tapOffset ->
                        if (latestPlacingStickyMode || latestHasInlineStylusDraft) return@detectTapGestures
                        if (targetZoom > 1.05f) {
                            targetZoom = 1f
                            panOffset = Offset.Zero
                        } else {
                            val newZoom = 2.4f
                            val maxX = (size.width * (newZoom - 1f)) * 0.5f
                            val maxY = (size.height * (newZoom - 1f)) * 0.5f
                            val dx = ((size.width * 0.5f - tapOffset.x) * (newZoom - 1f)).coerceIn(-maxX, maxX)
                            val dy = ((size.height * 0.5f - tapOffset.y) * (newZoom - 1f)).coerceIn(-maxY, maxY)
                            targetZoom = newZoom
                            panOffset = Offset(dx, dy)
                        }
                    },
                    onLongPress = { tapOffset ->
                        if (latestHasInlineStylusDraft) return@detectTapGestures
                        val curPages = latestSpreads.getOrNull(latestSpreadIdx)?.visualPageIndices.orEmpty()
                        val mapped = PageImageRectMapper.spreadViewportToPageNormalized(
                            viewportX = tapOffset.x,
                            viewportY = tapOffset.y,
                            containerWidth = size.width.toFloat(),
                            containerHeight = size.height.toFloat(),
                            visualPageIndices = curPages,
                            dimensionsByPage = latestDimPairs,
                            gapPx = latestGapPx,
                            scale = latestAnimatedZoom,
                            translationX = latestPanOffset.x,
                            translationY = latestPanOffset.y,
                        )
                        if (mapped != null) {
                            latestLongPress(mapped.first, mapped.second.x, mapped.second.y, lastDownWasStylus)
                        }
                    },
                    onTap = { tapOffset ->
                        if (latestHasInlineStylusDraft) return@detectTapGestures
                        if (latestPlacingStickyMode) {
                            val curPages = latestSpreads.getOrNull(latestSpreadIdx)?.visualPageIndices.orEmpty()
                            val mapped = PageImageRectMapper.spreadViewportToPageNormalized(
                                viewportX = tapOffset.x,
                                viewportY = tapOffset.y,
                                containerWidth = size.width.toFloat(),
                                containerHeight = size.height.toFloat(),
                                visualPageIndices = curPages,
                                dimensionsByPage = latestDimPairs,
                                gapPx = latestGapPx,
                                scale = latestAnimatedZoom,
                                translationX = latestPanOffset.x,
                                translationY = latestPanOffset.y,
                            )
                            if (mapped != null) {
                                latestOnPlaceStickyNote(mapped.first, mapped.second.x, mapped.second.y, lastDownWasStylus)
                            }
                            return@detectTapGestures
                        }
                        val xFrac = tapOffset.x / size.width.toFloat().coerceAtLeast(1f)
                        val yFrac = tapOffset.y / size.height.toFloat().coerceAtLeast(1f)
                        when (resolveReaderTapAction(xFrac, yFrac, latestIsRtl, latestTapZoneMode)) {
                            ReaderTapAction.PREV -> goPrev()
                            ReaderTapAction.NEXT -> goNext()
                            ReaderTapAction.TOGGLE_HUD -> latestOnToggleHud()
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var dragAccumX = 0f
                    var didHorizontalSwipe = false
                    var didTransform = false
                    val touchSlop = viewConfiguration.touchSlop

                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()

                        if (latestHasInlineStylusDraft) continue
                        if (pressedCount >= 2 || targetZoom > 1.02f) {
                            // Multi-touch pinch or zoomed pan
                            if (abs(zoomChange - 1f) > 0.005f || panChange != Offset.Zero) {
                                didTransform = true
                                val nextZoom = (targetZoom * zoomChange).coerceIn(1f, 4.5f)
                                targetZoom = nextZoom
                                panOffset = if (nextZoom > 1.02f) {
                                    val maxX = (size.width * (nextZoom - 1f)) * 0.5f
                                    val maxY = (size.height * (nextZoom - 1f)) * 0.5f
                                    Offset(
                                        x = (panOffset.x + panChange.x).coerceIn(-maxX, maxX),
                                        y = (panOffset.y + panChange.y).coerceIn(-maxY, maxY),
                                    )
                                } else {
                                    Offset.Zero
                                }
                                event.changes.forEach { if (it.pressed) it.consume() }
                            }
                        } else if (pressedCount == 1 && !didTransform && !isAnimatingCurl) {
                            // Unzoomed 1-finger horizontal drag drives AGSL page curl & page turn (skip if child sticky note consumed drag)
                            if (event.changes.any { it.isConsumed }) continue
                            dragAccumX += panChange.x
                            if (!didHorizontalSwipe && abs(dragAccumX) > touchSlop) {
                                didHorizontalSwipe = true
                            }
                            if (didHorizontalSwipe) {
                                event.changes.forEach { it.consume() }
                                if (latestCurlEnabled) {
                                    val directional = if (latestIsRtl) dragAccumX else -dragAccumX
                                    val hasNext = latestSpreads.getOrNull(latestSpreadIdx + 1) != null
                                    if (directional > 0f && hasNext) {
                                        val p = (directional / (size.width * 0.72f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                                        scope.launch { curlProgress.snapTo(p) }
                                    } else {
                                        scope.launch { curlProgress.snapTo(0f) }
                                    }
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (didHorizontalSwipe && !didTransform) {
                        val directional = if (latestIsRtl) dragAccumX else -dragAccumX
                        val threshold = size.width * 0.18f
                        when {
                            directional > threshold -> goNext()
                            directional < -threshold -> goPrev()
                            else -> scope.launch { curlProgress.animateTo(0f, tween(95)) }
                        }
                    }
                }
            },
    ) {
        // Underlying next spread revealed underneath the AGSL page curl
        if (pageCurlEnabled && nextSpread != null && curlProgress.value > 0.001f) {
            SpreadContentView(
                spread = nextSpread,
                hingeGutterDp = hingeGutterDp,
                cropGeneration = cropGeneration,
                colorFilter = colorFilter,
                crispInkEnabled = crispInkEnabled,
                loadPage = loadPage,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Active spread with GPU page curl + bounded pinch/double-tap zoom
        SpreadContentView(
            spread = activeSpread,
            hingeGutterDp = hingeGutterDp,
            cropGeneration = cropGeneration,
            colorFilter = colorFilter,
            crispInkEnabled = crispInkEnabled,
            noteThreads = noteThreads,
            notePageOffset = notePageOffset,
            pageVisualHashes = pageVisualHashes,
            activeFileFingerprint = activeFileFingerprint,
            visibilityMode = visibilityMode,
            myAuthorId = myAuthorId,
            highlightNoteId = highlightNoteId,
            onOpenThread = onOpenThread,
            onMoveNote = onMoveNote,
            onPageDecoded = onPageDecoded,
            onLongPressCreate = onLongPressCreate,
            inlineStylusDraft = inlineStylusDraft,
            myDisplayName = myDisplayName,
            myPinColorHex = myPinColorHex,
            onSaveInlineStylusDraft = onSaveInlineStylusDraft,
            onDismissInlineStylusDraft = onDismissInlineStylusDraft,
            loadPage = loadPage,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = animatedZoom
                    scaleY = animatedZoom
                    translationX = panOffset.x
                    translationY = panOffset.y
                }
                .then(
                    if (pageCurlEnabled) {
                        Modifier.pageCurlEffect(
                            progress = curlProgress.value,
                            curlFromRight = !isRtl,
                        )
                    } else {
                        Modifier
                    },
                ),
        )
    }
}

private sealed interface PageDecodeState {
    data object Loading : PageDecodeState
    data class Loaded(val page: DecodedPage) : PageDecodeState
    data object Failed : PageDecodeState
}

@Composable
private fun SpreadContentView(
    spread: ReaderSpread,
    hingeGutterDp: androidx.compose.ui.unit.Dp = 0.dp,
    cropGeneration: Int,
    colorFilter: ColorFilter?,
    crispInkEnabled: Boolean = false,
    noteThreads: List<NoteThread> = emptyList(),
    notePageOffset: Int = 0,
    pageVisualHashes: Map<Int, Long> = emptyMap(),
    activeFileFingerprint: String? = null,
    visibilityMode: StickyNoteVisibilityMode = StickyNoteVisibilityMode.FULL_STICKIES,
    myAuthorId: String = "local-reader",
    highlightNoteId: String? = null,
    onOpenThread: (NoteThread) -> Unit = {},
    onMoveNote: (String, Float, Float) -> Unit = { _, _, _ -> },
    onPageDecoded: (Int, DecodedPage) -> Unit = { _, _ -> },
    onLongPressCreate: (Int, Float, Float, Boolean) -> Unit = { _, _, _, _ -> },
    inlineStylusDraft: InlineStylusDraft? = null,
    myDisplayName: String = "You",
    myPinColorHex: Long = NoteColorPalette.HERO_RED,
    onSaveInlineStylusDraft: (Int, Float, Float, List<InkStroke>) -> Unit = { _, _, _, _ -> },
    onDismissInlineStylusDraft: () -> Unit = {},
    loadPage: suspend (Int) -> DecodedPage?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.background(Color.Black),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        spread.visualPageIndices.forEachIndexed { idx, pageIdx ->
            if (idx == 1) {
                if (hingeGutterDp > 0.dp) {
                    Spacer(modifier = Modifier.width(hingeGutterDp))
                } else {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(Color.Black.copy(alpha = 0.55f)),
                    )
                }
            }
            var retryToken by remember(pageIdx, cropGeneration) { mutableIntStateOf(0) }
            var loadState by remember(pageIdx, cropGeneration, retryToken) {
                mutableStateOf<PageDecodeState>(PageDecodeState.Loading)
            }
            LaunchedEffect(pageIdx, cropGeneration, retryToken) {
                loadState = PageDecodeState.Loading
                val result = loadPage(pageIdx)
                loadState = if (result != null && result.slices.isNotEmpty()) {
                    onPageDecoded(pageIdx, result)
                    PageDecodeState.Loaded(result)
                } else {
                    PageDecodeState.Failed
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                when (val s = loadState) {
                    is PageDecodeState.Loading -> CircularProgressIndicator()
                    is PageDecodeState.Loaded -> {
                        val bmp = s.page.slices.first()
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Page ${pageIdx + 1}",
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.High,
                            colorFilter = colorFilter,
                            modifier = Modifier
                                .fillMaxSize()
                                .crispInkEffect(enabled = crispInkEnabled),
                        )
                        val pageNotes = noteThreads.filter { (it.note.pageIndex + notePageOffset) == pageIdx }
                        val pageInlineDraft = inlineStylusDraft?.takeIf { it.pageIndex == pageIdx }
                        if (pageNotes.isNotEmpty() || pageInlineDraft != null) {
                            val cropRect = s.page.cropRect
                            val (matched, unmatched) = pageNotes.partition { t ->
                                PageVisualHasher.isNoteTrustedForPage(
                                    note = t.note,
                                    currentPageIndex = pageIdx,
                                    pageHashes = pageVisualHashes,
                                    myAuthorId = myAuthorId,
                                    activeFileFingerprint = activeFileFingerprint,
                                )
                            }
                            val displayMatched = if (cropRect.isUncropped) matched else matched.map { t ->
                                val (cx, cy) = cropRect.toCropped(t.note.xNorm, t.note.yNorm)
                                t.copy(note = t.note.copy(xNorm = cx.coerceIn(0f, 1f), yNorm = cy.coerceIn(0f, 1f)))
                            }
                            ReaderNotesOverlay(
                                threads = displayMatched,
                                unmatchedThreads = unmatched,
                                visibilityMode = visibilityMode,
                                myAuthorId = myAuthorId,
                                imageWidth = bmp.width,
                                imageHeight = bmp.height,
                                highlightedNoteId = highlightNoteId,
                                inlineStylusDraft = pageInlineDraft,
                                myDisplayName = myDisplayName,
                                myPinColorHex = myPinColorHex,
                                onSaveInlineStylusDraft = { nx, ny, strokes ->
                                    onSaveInlineStylusDraft(pageIdx, nx, ny, strokes)
                                },
                                onDismissInlineStylusDraft = onDismissInlineStylusDraft,
                                onOpenThread = onOpenThread,
                                onMoveNote = { id, nx, ny ->
                                    val (ux, uy) = cropRect.toUncropped(nx, ny)
                                    onMoveNote(id, ux, uy)
                                },
                            )
                        }
                    }
                    is PageDecodeState.Failed -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Page ${pageIdx + 1} failed to load", color = Color.White.copy(alpha = 0.8f))
                            OutlinedButton(onClick = { retryToken += 1 }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry", color = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WebtoonVerticalReader(
    entryId: String,
    pageCount: Int,
    currentPageIndex: Int,
    scrollSyncToken: Int,
    cropGeneration: Int,
    colorFilter: ColorFilter?,
    crispInkEnabled: Boolean = false,
    autoScrollActive: Boolean = false,
    autoScrollSpeed: Float = 1.0f,
    onStopAutoScroll: () -> Unit = {},
    noteThreads: List<NoteThread> = emptyList(),
    notePageOffset: Int = 0,
    pageVisualHashes: Map<Int, Long> = emptyMap(),
    activeFileFingerprint: String? = null,
    visibilityMode: StickyNoteVisibilityMode = StickyNoteVisibilityMode.FULL_STICKIES,
    myAuthorId: String = "local-reader",
    highlightNoteId: String? = null,
    onOpenThread: (NoteThread) -> Unit = {},
    onMoveNote: (String, Float, Float) -> Unit = { _, _, _ -> },
    onPageDecoded: (Int, DecodedPage) -> Unit = { _, _ -> },
    placingStickyMode: Boolean = false,
    inlineStylusDraft: InlineStylusDraft? = null,
    myDisplayName: String = "You",
    myPinColorHex: Long = NoteColorPalette.HERO_RED,
    onSaveInlineStylusDraft: (Int, Float, Float, List<InkStroke>) -> Unit = { _, _, _, _ -> },
    onDismissInlineStylusDraft: () -> Unit = {},
    onPlaceStickyNote: (Int, Float, Float, Boolean) -> Unit = { _, _, _, _ -> },
    onLongPressCreate: (Int, Float, Float, Boolean) -> Unit = { _, _, _, _ -> },
    loadPage: suspend (Int) -> DecodedPage?,
    onCurrentPageChanged: (Int) -> Unit,
    onToggleHud: () -> Unit,
) {
    val listState = remember(entryId) {
        androidx.compose.foundation.lazy.LazyListState(
            firstVisibleItemIndex = currentPageIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0)),
        )
    }
    LaunchedEffect(autoScrollActive, autoScrollSpeed) {
        if (!autoScrollActive) return@LaunchedEffect
        var lastFrameNs = 0L
        while (listState.canScrollForward) {
            withFrameNanos { frameNs ->
                if (lastFrameNs != 0L) {
                    val dtSec = ((frameNs - lastFrameNs) / 1_000_000_000f).coerceIn(0f, 0.08f)
                    listState.dispatchRawDelta(150f * autoScrollSpeed * dtSec)
                }
                lastFrameNs = frameNs
            }
        }
        onStopAutoScroll()
    }
    var targetZoom by remember(entryId) { mutableFloatStateOf(1f) }
    var panX by remember(entryId) { mutableFloatStateOf(0f) }
    val zoomScale by animateFloatAsState(
        targetValue = targetZoom,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessHigh),
        label = "webtoonZoom",
    )

    // Jump when the user scrubs the slider, taps a thumbnail, or presses volume keys
    LaunchedEffect(scrollSyncToken) {
        if (pageCount > 0) {
            val target = currentPageIndex.coerceIn(0, pageCount - 1)
            if (listState.firstVisibleItemIndex != target) {
                listState.scrollToItem(target)
            }
        }
    }

    // Track scroll progress without clobbering the resumed page on initial mount,
    // and report the final page when scrolled to the bottom even if the last strip is short.
    LaunchedEffect(listState, entryId, pageCount) {
        var initialized = false
        snapshotFlow {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val atBottom = !listState.canScrollForward && pageCount > 0 && lastVisible >= pageCount - 1
            if (atBottom) pageCount - 1 else listState.firstVisibleItemIndex
        }
            .distinctUntilChanged()
            .collect { reportedPage ->
                if (!initialized) {
                    initialized = true
                    if (reportedPage == currentPageIndex) return@collect
                }
                onCurrentPageChanged(reportedPage)
            }
    }

    val latestPlacingStickyMode by rememberUpdatedState(placingStickyMode)
    val latestHasInlineStylusDraft by rememberUpdatedState(inlineStylusDraft != null)
    var lastDownWasStylus by remember { mutableStateOf(false) }
    val latestOnPlaceStickyNote by rememberUpdatedState(onPlaceStickyNote)
    val latestOnLongPressCreate by rememberUpdatedState(onLongPressCreate)
    val latestZoomScale by rememberUpdatedState(zoomScale)
    val latestPanX by rememberUpdatedState(panX)
    val latestAutoScrollActive by rememberUpdatedState(autoScrollActive)
    val latestOnStopAutoScroll by rememberUpdatedState(onStopAutoScroll)
    val latestOnToggleHud by rememberUpdatedState(onToggleHud)

    LazyColumn(
        state = listState,
        userScrollEnabled = inlineStylusDraft == null,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = zoomScale
                scaleY = zoomScale
                translationX = panX
            }
            .pointerInput(entryId) {
                trackStylusGesture { lastDownWasStylus = it }
            }
            .pointerInput(entryId) {
                detectTapGestures(
                    onDoubleTap = { tap ->
                        if (latestPlacingStickyMode || latestHasInlineStylusDraft) return@detectTapGestures
                        if (targetZoom > 1.05f) {
                            targetZoom = 1f
                            panX = 0f
                        } else {
                            val newZoom = 2.0f
                            val maxX = (size.width * (newZoom - 1f)) * 0.5f
                            targetZoom = newZoom
                            panX = ((size.width * 0.5f - tap.x) * (newZoom - 1f)).coerceIn(-maxX, maxX)
                        }
                    },
                    onLongPress = { tap ->
                        if (latestHasInlineStylusDraft) return@detectTapGestures
                        val hitItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                            tap.y.toInt() in item.offset..(item.offset + item.size)
                        } ?: listState.layoutInfo.visibleItemsInfo.firstOrNull()
                        if (hitItem != null) {
                            val pt = PageImageRectMapper.webtoonViewportToPageNormalized(
                                viewportX = tap.x,
                                viewportY = tap.y,
                                containerWidth = size.width.toFloat(),
                                itemOffsetY = hitItem.offset.toFloat(),
                                itemHeightPx = hitItem.size.toFloat(),
                                scale = latestZoomScale,
                                translationX = latestPanX,
                            )
                            latestOnLongPressCreate(hitItem.index, pt.x, pt.y, lastDownWasStylus)
                        }
                    },
                    onTap = { tap ->
                        if (latestHasInlineStylusDraft) return@detectTapGestures
                        if (latestPlacingStickyMode) {
                            val hitItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                tap.y.toInt() in item.offset..(item.offset + item.size)
                            } ?: listState.layoutInfo.visibleItemsInfo.firstOrNull()
                            if (hitItem != null) {
                                val pt = PageImageRectMapper.webtoonViewportToPageNormalized(
                                    viewportX = tap.x,
                                    viewportY = tap.y,
                                    containerWidth = size.width.toFloat(),
                                    itemOffsetY = hitItem.offset.toFloat(),
                                    itemHeightPx = hitItem.size.toFloat(),
                                    scale = latestZoomScale,
                                    translationX = latestPanX,
                                )
                                latestOnPlaceStickyNote(hitItem.index, pt.x, pt.y, lastDownWasStylus)
                            }
                            return@detectTapGestures
                        }
                        if (latestAutoScrollActive) latestOnStopAutoScroll()
                        latestOnToggleHud()
                    },
                )
            }
            .pointerInput(entryId) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (targetZoom > 1.02f && event.changes.count { it.pressed } == 1) {
                            val dx = event.calculatePan().x
                            if (abs(dx) > 0.5f) {
                                val maxX = (size.width * (targetZoom - 1f)) * 0.5f
                                panX = (panX + dx).coerceIn(-maxX, maxX)
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        items((0 until pageCount).toList(), key = { it }) { pageIdx ->
            var retryToken by remember(pageIdx, cropGeneration) { mutableIntStateOf(0) }
            var loadState by remember(pageIdx, cropGeneration, retryToken) {
                mutableStateOf<PageDecodeState>(PageDecodeState.Loading)
            }
            LaunchedEffect(pageIdx, cropGeneration, retryToken) {
                loadState = PageDecodeState.Loading
                val result = loadPage(pageIdx)
                loadState = if (result != null && result.slices.isNotEmpty()) {
                    onPageDecoded(pageIdx, result)
                    PageDecodeState.Loaded(result)
                } else {
                    PageDecodeState.Failed
                }
            }
            when (val s = loadState) {
                is PageDecodeState.Loaded -> {
                    val pageNotes = noteThreads.filter { (it.note.pageIndex + notePageOffset) == pageIdx }
                    val totalBmpW = s.page.slices.first().width
                    val totalBmpH = s.page.slices.sumOf { it.height }
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            s.page.slices.forEach { slice ->
                                Image(
                                    bitmap = slice.asImageBitmap(),
                                    contentDescription = "Strip page ${pageIdx + 1}",
                                    contentScale = ContentScale.FillWidth,
                                    filterQuality = FilterQuality.High,
                                    colorFilter = colorFilter,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .crispInkEffect(enabled = crispInkEnabled),
                                )
                            }
                        }
                        val pageInlineDraft = inlineStylusDraft?.takeIf { it.pageIndex == pageIdx }
                        if (pageNotes.isNotEmpty() || pageInlineDraft != null) {
                            val (matched, unmatched) = pageNotes.partition { t ->
                                PageVisualHasher.isNoteTrustedForPage(
                                    note = t.note,
                                    currentPageIndex = pageIdx,
                                    pageHashes = pageVisualHashes,
                                    myAuthorId = myAuthorId,
                                    activeFileFingerprint = activeFileFingerprint,
                                )
                            }
                            ReaderNotesOverlay(
                                threads = matched,
                                unmatchedThreads = unmatched,
                                visibilityMode = visibilityMode,
                                myAuthorId = myAuthorId,
                                imageWidth = totalBmpW,
                                imageHeight = totalBmpH,
                                isFillWidthWebtoon = true,
                                highlightedNoteId = highlightNoteId,
                                inlineStylusDraft = pageInlineDraft,
                                myDisplayName = myDisplayName,
                                myPinColorHex = myPinColorHex,
                                onSaveInlineStylusDraft = { nx, ny, strokes ->
                                    onSaveInlineStylusDraft(pageIdx, nx, ny, strokes)
                                },
                                onDismissInlineStylusDraft = onDismissInlineStylusDraft,
                                onOpenThread = onOpenThread,
                                onMoveNote = onMoveNote,
                                modifier = Modifier.matchParentSize(),
                            )
                        }
                    }
                }
                is PageDecodeState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(360.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                is PageDecodeState.Failed -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Page ${pageIdx + 1} failed to load", color = Color.White.copy(alpha = 0.8f))
                            OutlinedButton(onClick = { retryToken += 1 }) {
                                Text("Retry", color = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartPanelGuidedReader(
    pageCount: Int,
    currentPageIndex: Int,
    initialPanelIndex: Int = 0,
    isRtl: Boolean,
    tapZoneMode: ReaderTapZoneMode,
    cropGeneration: Int,
    colorFilter: ColorFilter?,
    crispInkEnabled: Boolean = false,
    panelAiUpscaleEnabled: Boolean = false,
    showFloatingPill: Boolean,
    hardwareStepEvents: SharedFlow<Int>? = null,
    enhancePanel: suspend (Int, DecodedPage, Int, PanelBox) -> Pair<android.graphics.Bitmap, String>? = { _, _, _, _ -> null },
    noteThreads: List<NoteThread> = emptyList(),
    notePageOffset: Int = 0,
    pageVisualHashes: Map<Int, Long> = emptyMap(),
    activeFileFingerprint: String? = null,
    visibilityMode: StickyNoteVisibilityMode = StickyNoteVisibilityMode.FULL_STICKIES,
    myAuthorId: String = "local-reader",
    highlightNoteId: String? = null,
    onOpenThread: (NoteThread) -> Unit = {},
    onMoveNote: (String, Float, Float) -> Unit = { _, _, _ -> },
    onPageDecoded: (Int, DecodedPage) -> Unit = { _, _ -> },
    placingStickyMode: Boolean = false,
    inlineStylusDraft: InlineStylusDraft? = null,
    myDisplayName: String = "You",
    myPinColorHex: Long = NoteColorPalette.HERO_RED,
    onSaveInlineStylusDraft: (Int, Float, Float, List<InkStroke>) -> Unit = { _, _, _, _ -> },
    onDismissInlineStylusDraft: () -> Unit = {},
    onPlaceStickyNote: (Int, Float, Float, Boolean) -> Unit = { _, _, _, _ -> },
    onLongPressCreate: (Int, Float, Float, Boolean) -> Unit = { _, _, _, _ -> },
    loadPage: suspend (Int) -> DecodedPage?,
    loadPanels: suspend (Int, DecodedPage, Boolean) -> List<PanelBox>,
    onPageSelected: (Int) -> Unit,
    onPanelChanged: (panelIndex: Int, totalPanels: Int, allowCompletion: Boolean) -> Unit,
    onToggleHud: () -> Unit,
) {
    var retryToken by remember(currentPageIndex, cropGeneration) { mutableIntStateOf(0) }
    var loadState by remember(currentPageIndex, cropGeneration, retryToken) {
        mutableStateOf<PageDecodeState>(PageDecodeState.Loading)
    }
    var panels by remember(currentPageIndex, isRtl, cropGeneration, retryToken) { mutableStateOf<List<PanelBox>>(emptyList()) }
    var panelsLoadedForPage by remember(currentPageIndex, isRtl, cropGeneration, retryToken) { mutableIntStateOf(-1) }
    var stopIndex by rememberSaveable(currentPageIndex, isRtl, cropGeneration, retryToken) { mutableIntStateOf(0) }
    var lastStablePanelIndex by rememberSaveable(currentPageIndex) { mutableIntStateOf(-1) }
    var consumedInitialPanel by remember { mutableStateOf(false) }
    var startAtLastPanel by remember { mutableStateOf(false) }
    var manualOverview by remember(currentPageIndex) { mutableStateOf(false) }
    var mapJumpPanelIndex by remember(currentPageIndex) { mutableStateOf<Int?>(null) }
    var showPanelMapOverlay by remember { mutableStateOf(false) }
    var manualZoom by remember { mutableFloatStateOf(1f) }
    var manualPan by remember { mutableStateOf(Offset.Zero) }
    var enhancedPanel by remember(currentPageIndex, cropGeneration, panelAiUpscaleEnabled) {
        mutableStateOf<Triple<Int, android.graphics.Bitmap, String>?>(null)
    }
    LaunchedEffect(currentPageIndex, stopIndex, mapJumpPanelIndex) {
        manualZoom = 1f
        manualPan = Offset.Zero
    }
    var lastSnappedPage by remember { mutableIntStateOf(-1) }
    val scaleAnim = remember { Animatable(1f) }
    val txAnim = remember { Animatable(0f) }
    val tyAnim = remember { Animatable(0f) }

    LaunchedEffect(currentPageIndex, isRtl, cropGeneration, retryToken) {
        loadState = PageDecodeState.Loading
        val loaded = loadPage(currentPageIndex)
        if (loaded != null && loaded.slices.isNotEmpty()) {
            onPageDecoded(currentPageIndex, loaded)
            loadState = PageDecodeState.Loaded(loaded)
            val detected = loadPanels(currentPageIndex, loaded, isRtl)
            panels = detected
            panelsLoadedForPage = currentPageIndex
        } else {
            loadState = PageDecodeState.Failed
        }
    }

    // Background prefetch next page's panels so page turns feel instant
    LaunchedEffect(currentPageIndex, isRtl, cropGeneration, loadState is PageDecodeState.Loaded) {
        if (loadState is PageDecodeState.Loaded && currentPageIndex + 1 < pageCount) {
            runCatching {
                val nextDecoded = loadPage(currentPageIndex + 1)
                if (nextDecoded != null && nextDecoded.slices.isNotEmpty()) {
                    loadPanels(currentPageIndex + 1, nextDecoded, isRtl)
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        val loadedState = loadState
        if (loadedState is PageDecodeState.Loading) {
            CircularProgressIndicator()
            return@BoxWithConstraints
        }
        if (loadedState is PageDecodeState.Failed) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Page ${currentPageIndex + 1} failed to load", color = Color.White.copy(alpha = 0.8f))
                OutlinedButton(onClick = { retryToken += 1 }) {
                    Text("Retry", color = Color.White)
                }
            }
            return@BoxWithConstraints
        }
        val bmp = (loadedState as PageDecodeState.Loaded).page.slices.first()

        val viewW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val viewH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val imgAspect = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
        val viewAspect = viewW / viewH

        val fittedW = if (imgAspect > viewAspect) viewW else viewH * imgAspect
        val fittedH = if (imgAspect > viewAspect) viewW / imgAspect else viewH
        val leftOff = (viewW - fittedW) * 0.5f
        val topOff = (viewH - fittedH) * 0.5f

        val stops = remember(panels, bmp.width, bmp.height, viewW, viewH) {
            SmartPanelNavigationPlanner.planStops(
                panels = panels,
                imageWidth = bmp.width.toFloat(),
                imageHeight = bmp.height.toFloat(),
                viewportWidth = viewW,
                viewportHeight = viewH,
            )
        }

        var lastViewportKey by remember(currentPageIndex) { mutableStateOf(viewW.toInt() to viewH.toInt()) }
        LaunchedEffect(panelsLoadedForPage, currentPageIndex, stops) {
            if (panelsLoadedForPage != currentPageIndex) return@LaunchedEffect
            val curVp = viewW.toInt() to viewH.toInt()
            val isResize = curVp != lastViewportKey
            lastViewportKey = curVp
            when {
                startAtLastPanel -> {
                    stopIndex = stops.lastIndex
                    manualOverview = false
                    mapJumpPanelIndex = null
                    startAtLastPanel = false
                }
                !consumedInitialPanel && initialPanelIndex > 0 -> {
                    consumedInitialPanel = true
                    stopIndex = initialPanelIndex.coerceIn(0, stops.lastIndex)
                }
                isResize && lastStablePanelIndex >= 0 -> {
                    val exact = stops.indexOfFirst { it.panelIndex == lastStablePanelIndex }
                    val nearest = stops.indexOfLast { it.panelIndex <= lastStablePanelIndex }
                    stopIndex = when {
                        exact >= 0 -> exact
                        nearest >= 0 -> nearest
                        else -> stopIndex.coerceIn(0, stops.lastIndex)
                    }
                }
                else -> {
                    consumedInitialPanel = true
                    stopIndex = stopIndex.coerceIn(0, stops.lastIndex)
                }
            }
            lastStablePanelIndex = stops.getOrNull(stopIndex)?.panelIndex ?: -1
            onPanelChanged(stopIndex, stops.size, !isResize)
        }

        val latestCurrentPageIndex by rememberUpdatedState(currentPageIndex)
        val latestPageCount by rememberUpdatedState(pageCount)
        val latestStopIndex by rememberUpdatedState(stopIndex)
        val latestStops by rememberUpdatedState(stops)
        val latestPanels by rememberUpdatedState(panels)
        val latestIsRtl by rememberUpdatedState(isRtl)
        val latestTapZoneMode by rememberUpdatedState(tapZoneMode)
        val latestShowPanelMap by rememberUpdatedState(showPanelMapOverlay)
        val latestManualOverview by rememberUpdatedState(manualOverview)
        val latestMapJumpPanelIndex by rememberUpdatedState(mapJumpPanelIndex)
        val latestManualZoom by rememberUpdatedState(manualZoom)
        val latestPlacingStickyMode by rememberUpdatedState(placingStickyMode)
        val latestOnPlaceStickyNote by rememberUpdatedState(onPlaceStickyNote)
        val latestOnLongPressCreate by rememberUpdatedState(onLongPressCreate)
        val latestHasInlineStylusDraft by rememberUpdatedState(inlineStylusDraft != null)
        var lastDownWasStylus by remember { mutableStateOf(false) }
        val latestOnPageSelected by rememberUpdatedState(onPageSelected)
        val latestOnPanelChanged by rememberUpdatedState(onPanelChanged)
        val latestOnToggleHud by rememberUpdatedState(onToggleHud)
        val latestFittedW by rememberUpdatedState(fittedW)
        val latestFittedH by rememberUpdatedState(fittedH)
        val latestLeftOff by rememberUpdatedState(leftOff)
        val latestTopOff by rememberUpdatedState(topOff)
        val latestViewW by rememberUpdatedState(viewW)
        val latestViewH by rememberUpdatedState(viewH)
        val latestBmpW by rememberUpdatedState(bmp.width.toFloat())
        val latestBmpH by rememberUpdatedState(bmp.height.toFloat())

        fun applyStepResult(res: SmartPanelStepResult) {
            when (res) {
                is SmartPanelStepResult.MoveStop -> {
                    stopIndex = res.stopIndex
                    lastStablePanelIndex = latestStops.getOrNull(res.stopIndex)?.panelIndex ?: -1
                    latestOnPanelChanged(res.stopIndex, latestStops.size, true)
                }
                is SmartPanelStepResult.ChangePage -> {
                    startAtLastPanel = res.startAtLastStop
                    latestOnPageSelected(res.pageIndex)
                }
                SmartPanelStepResult.NoOp -> Unit
            }
        }

        fun stepForward(steps: Int = 1) {
            manualZoom = 1f
            manualPan = Offset.Zero
            if (latestShowPanelMap) {
                showPanelMapOverlay = false
                return
            }
            if (latestManualOverview) {
                manualOverview = false
                val curStop = latestStops.getOrNull(latestStopIndex)
                if (curStop is SmartPanelStop.FullPageOverview) {
                    applyStepResult(
                        SmartPanelNavigationPlanner.resolveStepNavigation(
                            currentPage = latestCurrentPageIndex,
                            pageCount = latestPageCount,
                            stopIndex = latestStopIndex,
                            stopCount = latestStops.size,
                            delta = 1,
                        ),
                    )
                }
                return
            }
            val jumped = latestMapJumpPanelIndex
            if (jumped != null) {
                val nextStopIdx = latestStops.indexOfFirst { it.panelIndex > jumped }
                mapJumpPanelIndex = null
                if (nextStopIdx >= 0) {
                    stopIndex = nextStopIdx
                    latestOnPanelChanged(nextStopIdx, latestStops.size, true)
                } else if (latestCurrentPageIndex + 1 < latestPageCount) {
                    startAtLastPanel = false
                    latestOnPageSelected(latestCurrentPageIndex + 1)
                }
                return
            }
            applyStepResult(
                SmartPanelNavigationPlanner.resolveStepNavigation(
                    currentPage = latestCurrentPageIndex,
                    pageCount = latestPageCount,
                    stopIndex = latestStopIndex,
                    stopCount = latestStops.size,
                    delta = steps.coerceAtLeast(1),
                ),
            )
        }

        fun stepBackward(steps: Int = 1) {
            manualZoom = 1f
            manualPan = Offset.Zero
            if (latestShowPanelMap) {
                showPanelMapOverlay = false
                return
            }
            val jumped = latestMapJumpPanelIndex
            if (jumped != null) {
                val prevStopIdx = latestStops.indexOfLast { it.panelIndex in 0 until jumped }
                mapJumpPanelIndex = null
                stopIndex = if (prevStopIdx >= 0) prevStopIdx else 0
                latestOnPanelChanged(stopIndex, latestStops.size, true)
                return
            }
            manualOverview = false
            applyStepResult(
                SmartPanelNavigationPlanner.resolveStepNavigation(
                    currentPage = latestCurrentPageIndex,
                    pageCount = latestPageCount,
                    stopIndex = latestStopIndex,
                    stopCount = latestStops.size,
                    delta = -steps.coerceAtLeast(1),
                ),
            )
        }

        LaunchedEffect(hardwareStepEvents) {
            hardwareStepEvents?.collect { delta ->
                if (delta > 0) stepForward(delta) else if (delta < 0) stepBackward(-delta)
            }
        }

        val activeStop = stops.getOrNull(stopIndex) ?: SmartPanelStop.FullPageOverview
        val isOverview = showPanelMapOverlay || manualOverview ||
            (mapJumpPanelIndex == null && activeStop is SmartPanelStop.FullPageOverview)
        val activePanelIndex = when {
            mapJumpPanelIndex != null -> mapJumpPanelIndex ?: -1
            activeStop is SmartPanelStop.Panel -> activeStop.panelIndex
            else -> -1
        }
        val targetPose = when {
            showPanelMapOverlay || manualOverview -> SmartPanelCameraPose.FULL_PAGE
            mapJumpPanelIndex != null -> {
                val box = panels.getOrNull(mapJumpPanelIndex ?: -1)
                if (box != null) {
                    SmartPanelNavigationPlanner.computeCameraPose(
                        panel = box,
                        imageWidth = bmp.width.toFloat(),
                        imageHeight = bmp.height.toFloat(),
                        viewportWidth = viewW,
                        viewportHeight = viewH,
                    )
                } else {
                    SmartPanelCameraPose.FULL_PAGE
                }
            }
            else -> activeStop.pose
        }
        val targetScale = targetPose.scale
        val targetTx = targetPose.tx
        val targetTy = targetPose.ty

        // Instant snap across page turns (no jarring cross-page whip); silky spring glide within a page
        val animSpec = spring<Float>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
        LaunchedEffect(currentPageIndex, panelsLoadedForPage, startAtLastPanel, stopIndex, manualOverview, showPanelMapOverlay, mapJumpPanelIndex, panels, targetScale, targetTx, targetTy) {
            manualZoom = 1f
            manualPan = Offset.Zero
            if (lastSnappedPage != currentPageIndex) {
                scaleAnim.snapTo(targetScale)
                txAnim.snapTo(targetTx)
                tyAnim.snapTo(targetTy)
                if (panelsLoadedForPage == currentPageIndex && !startAtLastPanel) {
                    lastSnappedPage = currentPageIndex
                }
            } else {
                launch { scaleAnim.animateTo(targetScale, animSpec) }
                launch { txAnim.animateTo(targetTx, animSpec) }
                launch { tyAnim.animateTo(targetTy, animSpec) }
            }
        }
        val scale = scaleAnim.value * manualZoom
        val tx = txAnim.value * manualZoom + manualPan.x
        val ty = tyAnim.value * manualZoom + manualPan.y
        val latestScale by rememberUpdatedState(scale)
        val latestTx by rememberUpdatedState(tx)
        val latestTy by rememberUpdatedState(ty)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    trackStylusGesture { lastDownWasStylus = it }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { tap ->
                            if (latestPlacingStickyMode || latestHasInlineStylusDraft) return@detectTapGestures
                            if (latestManualZoom > 1.05f) {
                                manualZoom = 1f
                                manualPan = Offset.Zero
                                return@detectTapGestures
                            }
                            if (latestShowPanelMap) {
                                showPanelMapOverlay = false
                                return@detectTapGestures
                            }
                            val xFrac = tap.x / size.width.toFloat().coerceAtLeast(1f)
                            val yFrac = tap.y / size.height.toFloat().coerceAtLeast(1f)
                            when (resolveReaderTapAction(xFrac, yFrac, latestIsRtl, latestTapZoneMode)) {
                                ReaderTapAction.PREV -> stepBackward(2)
                                ReaderTapAction.NEXT -> stepForward(2)
                                ReaderTapAction.TOGGLE_HUD -> manualOverview = !manualOverview
                            }
                        },
                        onLongPress = { tap ->
                            if (!latestShowPanelMap && !latestPlacingStickyMode && !latestHasInlineStylusDraft) {
                                val fitRect = PageImageRectMapper.computeFitRect(
                                    containerWidth = latestViewW,
                                    containerHeight = latestViewH,
                                    imageWidth = latestBmpW,
                                    imageHeight = latestBmpH,
                                )
                                val norm = PageImageRectMapper.viewportToNormalized(
                                    viewportX = tap.x,
                                    viewportY = tap.y,
                                    imageRect = fitRect,
                                    viewportWidth = latestViewW,
                                    viewportHeight = latestViewH,
                                    scale = latestScale,
                                    translationX = latestTx,
                                    translationY = latestTy,
                                )
                                if (norm != null) {
                                    latestOnLongPressCreate(latestCurrentPageIndex, norm.x, norm.y, lastDownWasStylus)
                                }
                            }
                        },
                        onTap = { tap ->
                            if (latestHasInlineStylusDraft) return@detectTapGestures
                            if (latestPlacingStickyMode) {
                                val fitRect = PageImageRectMapper.computeFitRect(
                                    containerWidth = latestViewW,
                                    containerHeight = latestViewH,
                                    imageWidth = latestBmpW,
                                    imageHeight = latestBmpH,
                                )
                                val norm = PageImageRectMapper.viewportToNormalized(
                                    viewportX = tap.x,
                                    viewportY = tap.y,
                                    imageRect = fitRect,
                                    viewportWidth = latestViewW,
                                    viewportHeight = latestViewH,
                                    scale = latestScale,
                                    translationX = latestTx,
                                    translationY = latestTy,
                                )
                                if (norm != null) {
                                    latestOnPlaceStickyNote(latestCurrentPageIndex, norm.x, norm.y, lastDownWasStylus)
                                }
                                return@detectTapGestures
                            }
                            // When Panel Map is active, tapping any numbered panel box zooms straight into it!
                            if (latestShowPanelMap && latestPanels.isNotEmpty()) {
                                val nx = ((tap.x - latestLeftOff) / latestFittedW).coerceIn(0f, 1f)
                                val ny = ((tap.y - latestTopOff) / latestFittedH).coerceIn(0f, 1f)
                                val hitIdx = latestPanels.indexOfFirst { box ->
                                    nx in box.left..box.right && ny in box.top..box.bottom
                                }
                                if (hitIdx >= 0) {
                                    val matchingStopIdx = latestStops.indexOfFirst { it.panelIndex == hitIdx }
                                    if (matchingStopIdx >= 0) {
                                        stopIndex = matchingStopIdx
                                        lastStablePanelIndex = hitIdx
                                        mapJumpPanelIndex = null
                                        latestOnPanelChanged(matchingStopIdx, latestStops.size, true)
                                    } else {
                                        lastStablePanelIndex = hitIdx
                                        mapJumpPanelIndex = hitIdx
                                    }
                                    showPanelMapOverlay = false
                                    manualOverview = false
                                    manualZoom = 1f
                                    manualPan = Offset.Zero
                                    return@detectTapGestures
                                }
                            }
                            if (latestManualZoom > 1.05f) {
                                latestOnToggleHud()
                                return@detectTapGestures
                            }
                            val xFrac = tap.x / size.width.toFloat().coerceAtLeast(1f)
                            val yFrac = tap.y / size.height.toFloat().coerceAtLeast(1f)
                            when (resolveReaderTapAction(xFrac, yFrac, latestIsRtl, latestTapZoneMode)) {
                                ReaderTapAction.PREV -> stepBackward(1)
                                ReaderTapAction.NEXT -> stepForward(1)
                                ReaderTapAction.TOGGLE_HUD -> latestOnToggleHud()
                            }
                        },
                    )
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var dragX = 0f
                        val slop = viewConfiguration.touchSlop
                        var swiped = false
                        var pinched = false
                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (latestHasInlineStylusDraft) continue
                            if (pressedCount >= 2 || latestManualZoom > 1.02f) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (abs(zoomChange - 1f) > 0.005f || panChange != Offset.Zero) {
                                    pinched = true
                                    val nextZoom = (latestManualZoom * zoomChange).coerceIn(1f, 4.5f)
                                    manualZoom = nextZoom
                                    manualPan = if (nextZoom > 1.02f) {
                                        val effScale = scaleAnim.value * nextZoom
                                        val maxPx = ((latestFittedW * effScale - size.width) * 0.5f).coerceAtLeast(0f) + abs(txAnim.value * nextZoom)
                                        val maxPy = ((latestFittedH * effScale - size.height) * 0.5f).coerceAtLeast(0f) + abs(tyAnim.value * nextZoom)
                                        Offset(
                                            x = (manualPan.x + panChange.x).coerceIn(-maxPx, maxPx),
                                            y = (manualPan.y + panChange.y).coerceIn(-maxPy, maxPy),
                                        )
                                    } else {
                                        Offset.Zero
                                    }
                                    event.changes.forEach { if (it.pressed) it.consume() }
                                }
                            } else if (pressedCount == 1) {
                                if (event.changes.any { it.isConsumed }) continue
                                dragX += event.calculatePan().x
                                if (!swiped && abs(dragX) > slop) {
                                    swiped = true
                                }
                                if (swiped) {
                                    event.changes.forEach { if (it.pressed) it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })

                        if (swiped && !pinched && latestManualZoom <= 1.02f && !latestPlacingStickyMode && !latestHasInlineStylusDraft) {
                            val directional = if (latestIsRtl) dragX else -dragX
                            val threshold = size.width * 0.14f
                            when {
                                directional > threshold -> stepForward(1)
                                directional < -threshold -> stepBackward(1)
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = tx
                        translationY = ty
                    },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Smart Panel Page ${currentPageIndex + 1}",
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.High,
                    colorFilter = colorFilter,
                    modifier = Modifier
                        .fillMaxSize()
                        .crispInkEffect(enabled = crispInkEnabled),
                )
                LaunchedEffect(currentPageIndex, activePanelIndex, panels, panelAiUpscaleEnabled, cropGeneration, isOverview) {
                    if (isOverview || activePanelIndex !in panels.indices) {
                        enhancedPanel = null
                        return@LaunchedEffect
                    }
                    val loadedPage = (loadState as? PageDecodeState.Loaded)?.page ?: return@LaunchedEffect
                    val box = panels[activePanelIndex]
                    val res = enhancePanel(currentPageIndex, loadedPage, activePanelIndex, box)
                    enhancedPanel = res?.let { (ebmp, tag) -> Triple(activePanelIndex, ebmp, tag) }
                    // Quietly prefetch the next panel stop into LRU cache
                    val nextPanelIdx = stops.getOrNull(stopIndex + 1)?.panelIndex ?: -1
                    if (nextPanelIdx in panels.indices) {
                        runCatching { enhancePanel(currentPageIndex, loadedPage, nextPanelIdx, panels[nextPanelIdx]) }
                    }
                }
                val activeEnhanced = enhancedPanel?.takeIf { it.first == activePanelIndex && !isOverview && !it.second.isRecycled }
                if (activeEnhanced != null) {
                    val box = panels.getOrNull(activePanelIndex)
                    if (box != null) {
                        val density = LocalDensity.current
                        val pLeftDp = with(density) { (leftOff + box.left * fittedW).toDp() }
                        val pTopDp = with(density) { (topOff + box.top * fittedH).toDp() }
                        val pWidthDp = with(density) { (box.width * fittedW).toDp() }
                        val pHeightDp = with(density) { (box.height * fittedH).toDp() }
                        Box(modifier = Modifier.fillMaxSize()) {
                            Image(
                                bitmap = activeEnhanced.second.asImageBitmap(),
                                contentDescription = "Enhanced panel ${activePanelIndex + 1}",
                                contentScale = ContentScale.FillBounds,
                                filterQuality = FilterQuality.High,
                                colorFilter = colorFilter,
                                modifier = Modifier
                                    .offset(x = pLeftDp, y = pTopDp)
                                    .size(width = pWidthDp, height = pHeightDp)
                                    .crispInkEffect(enabled = crispInkEnabled),
                            )
                        }
                    }
                }
                val panelPageNotes = noteThreads.filter { (it.note.pageIndex + notePageOffset) == currentPageIndex }
                val panelInlineDraft = inlineStylusDraft?.takeIf { it.pageIndex == currentPageIndex }
                if (panelPageNotes.isNotEmpty() || panelInlineDraft != null) {
                    val cropRect = (loadedState as PageDecodeState.Loaded).page.cropRect
                    val (matched, unmatched) = panelPageNotes.partition { t ->
                        PageVisualHasher.isNoteTrustedForPage(
                            note = t.note,
                            currentPageIndex = currentPageIndex,
                            pageHashes = pageVisualHashes,
                            myAuthorId = myAuthorId,
                            activeFileFingerprint = activeFileFingerprint,
                        )
                    }
                    val displayMatched = if (cropRect.isUncropped) matched else matched.map { t ->
                        val (cx, cy) = cropRect.toCropped(t.note.xNorm, t.note.yNorm)
                        t.copy(note = t.note.copy(xNorm = cx.coerceIn(0f, 1f), yNorm = cy.coerceIn(0f, 1f)))
                    }
                    ReaderNotesOverlay(
                        threads = displayMatched,
                        unmatchedThreads = unmatched,
                        visibilityMode = visibilityMode,
                        myAuthorId = myAuthorId,
                        imageWidth = bmp.width,
                        imageHeight = bmp.height,
                        highlightedNoteId = highlightNoteId,
                        inlineStylusDraft = panelInlineDraft,
                        myDisplayName = myDisplayName,
                        myPinColorHex = myPinColorHex,
                        onSaveInlineStylusDraft = { nx, ny, strokes ->
                            onSaveInlineStylusDraft(currentPageIndex, nx, ny, strokes)
                        },
                        onDismissInlineStylusDraft = onDismissInlineStylusDraft,
                        onOpenThread = onOpenThread,
                        onMoveNote = { id, nx, ny ->
                            val (ux, uy) = cropRect.toUncropped(nx, ny)
                            onMoveNote(id, ux, uy)
                        },
                    )
                }
                // Interactive Panel Map Overlay: draws numbered detected bounding boxes over full page!
                if (showPanelMapOverlay && panels.isNotEmpty()) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val badgePaint = android.graphics.Paint().apply {
                            color = android.graphics.Color.BLACK
                            textSize = 36f
                            isAntiAlias = true
                            typeface = android.graphics.Typeface.DEFAULT_BOLD
                            textAlign = android.graphics.Paint.Align.CENTER
                        }
                        val placedBadges = mutableListOf<Offset>()
                        panels.forEachIndexed { idx, box ->
                            val isSelected = idx == activePanelIndex
                            val pL = leftOff + box.left * fittedW
                            val pT = topOff + box.top * fittedH
                            val pW = (box.right - box.left) * fittedW
                            val pH = (box.bottom - box.top) * fittedH
                            val boxColor = if (isSelected) Color(0xFFFFCC00) else ReaderHudAccent
                            drawRect(
                                color = boxColor.copy(alpha = if (isSelected) 0.24f else 0.12f),
                                topLeft = Offset(pL, pT),
                                size = androidx.compose.ui.geometry.Size(pW, pH),
                            )
                            drawRect(
                                color = boxColor,
                                topLeft = Offset(pL, pT),
                                size = androidx.compose.ui.geometry.Size(pW, pH),
                                style = Stroke(width = if (isSelected) 6f else 4f),
                            )
                            var cx = pL + 28f
                            var cy = pT + 28f
                            var attempts = 0
                            while (
                                attempts < 12 &&
                                placedBadges.any { kotlin.math.hypot(it.x - cx, it.y - cy) < 42f }
                            ) {
                                cx += 48f
                                if (cx > pL + pW - 22f) {
                                    cx = pL + 28f
                                    cy += 48f
                                }
                                attempts++
                            }
                            placedBadges += Offset(cx, cy)
                            drawCircle(color = boxColor, radius = 22f, center = Offset(cx, cy))
                            drawContext.canvas.nativeCanvas.drawText(
                                "${idx + 1}",
                                cx,
                                cy + 12f,
                                badgePaint,
                            )
                        }
                    }
                }
            }

            // Floating Smart Panel Control Pill (hidden when HUD or End-of-Issue card is visible)
            if (panels.isNotEmpty() && showFloatingPill) {
                Surface(
                    color = Color.Black.copy(alpha = 0.74f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, ReaderHudAccent.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = if (showPanelMapOverlay) {
                                "TAP ANY PANEL (1–${panels.size})"
                            } else if (isOverview) {
                                if (stops.size <= 1) "FULL PAGE" else "FULL PAGE • TAP TO ZOOM"
                            } else {
                                "PANEL ${activePanelIndex + 1} / ${panels.size}" +
                                    (enhancedPanel?.takeIf { it.first == activePanelIndex && !isOverview }?.let { " • ${it.third}" } ?: "")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            modifier = Modifier.clickable {
                                showPanelMapOverlay = false
                                manualOverview = !manualOverview
                            },
                        )
                        Surface(
                            color = if (showPanelMapOverlay) ReaderHudAccent else Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.clickable {
                                showPanelMapOverlay = !showPanelMapOverlay
                                if (showPanelMapOverlay) manualOverview = false
                            },
                        ) {
                            Text(
                                text = if (showPanelMapOverlay) "DONE" else "MAP",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Black,
                                color = if (showPanelMapOverlay) Color(0xFF04121F) else ReaderHudAccent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EndOfIssueTransitionCard(
    guideContext: GuideEventContext?,
    nextEntry: Entry?,
    onOpenNextInEvent: () -> Unit,
    onRetryResolve: () -> Unit,
    onOpenNextSibling: (Entry) -> Unit,
    onBackToGuide: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF0E1322).copy(alpha = 0.96f),
        contentColor = Color.White,
        border = BorderStroke(1.5.dp, ReaderHudAccent),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            HalftoneDotBackdrop(
                modifier = Modifier.matchParentSize(),
                dotColor = ReaderHudAccent.copy(alpha = 0.14f),
                fadeDirection = HalftoneFadeDirection.CORNER_RADIAL,
            )
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
            if (guideContext != null) {
                val nextItem = guideContext.nextItem
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (nextItem != null) Icons.Rounded.AutoAwesome else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = ReaderHudAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = if (nextItem != null) {
                            "UP NEXT IN ${guideContext.guideTitle.uppercase()} (${guideContext.currentStepNumber}/${guideContext.totalSteps})"
                        } else {
                            "EVENT COMPLETE • ${guideContext.guideTitle.uppercase()}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Black,
                        color = ReaderHudAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (nextItem != null) {
                    Text(
                        text = "${nextItem.canonical.seriesTitle} #${nextItem.canonical.issueNumber}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    nextItem.note?.let { note ->
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    when {
                        guideContext.isResolvingNext -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    text = "Resolving across your sources...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.8f),
                                )
                            }
                        }
                        guideContext.nextCandidate != null -> {
                            val cand = guideContext.nextCandidate
                            Text(
                                text = "Ready via ${cand.sourceName} (${(cand.confidence * 100).toInt()}% match)",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF22D3EE),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = onOpenNextInEvent,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = "READ NEXT IN EVENT",
                                        fontWeight = FontWeight.Black,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(Icons.Rounded.SkipNext, contentDescription = null)
                                }
                                OutlinedButton(onClick = onDismiss) {
                                    Text("Stay", color = Color.White)
                                }
                            }
                        }
                        else -> {
                            Text(
                                text = "Not found in your current sources yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.72f),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = onRetryResolve,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Retry Search", color = Color.White)
                                }
                                OutlinedButton(onClick = onBackToGuide) {
                                    Text("Guide", color = Color.White)
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "You finished every issue in this Reading Guide!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                    Button(
                        onClick = onBackToGuide,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("BACK TO READING GUIDE", fontWeight = FontWeight.Black)
                    }
                }
            } else if (nextEntry != null) {
                Text(
                    text = "END OF ISSUE",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Black,
                    color = ReaderHudAccent,
                )
                Text(
                    text = "Up Next: ${nextEntry.title}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { onOpenNextSibling(nextEntry) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "READ NEXT ISSUE",
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(Icons.Rounded.SkipNext, contentDescription = null)
                    }
                    OutlinedButton(onClick = onDismiss) {
                        Text("Stay", color = Color.White)
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun PageThumbnailScrubberStrip(
    entryId: String,
    cropGeneration: Int,
    pageCount: Int,
    currentPageIndex: Int,
    bookmarkedPages: Set<Int> = emptySet(),
    loadThumbnail: suspend (Int) -> android.graphics.Bitmap?,
    onSelectPage: (Int) -> Unit,
) {
    if (pageCount <= 1) return
    val listState = rememberLazyListState()
    LaunchedEffect(currentPageIndex) {
        runCatching { listState.animateScrollToItem((currentPageIndex - 2).coerceAtLeast(0)) }
    }
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        items((0 until pageCount).toList(), key = { "$entryId:$it" }) { pageIdx ->
            val isSelected = pageIdx == currentPageIndex
            var thumb by remember(entryId, pageIdx, cropGeneration) { mutableStateOf<android.graphics.Bitmap?>(null) }
            LaunchedEffect(entryId, pageIdx, cropGeneration) {
                thumb = loadThumbnail(pageIdx)
            }
            Box(
                modifier = Modifier
                    .size(width = 44.dp, height = 64.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF1A2033))
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) ReaderHudAccent else Color.White.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(6.dp),
                    )
                    .clickable { onSelectPage(pageIdx) },
                contentAlignment = Alignment.Center,
            ) {
                val bmp = thumb
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Thumbnail page ${pageIdx + 1}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (pageIdx in bookmarkedPages) {
                    Icon(
                        imageVector = Icons.Rounded.Bookmark,
                        contentDescription = "Bookmarked",
                        tint = Color(0xFFFFCC00),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(2.dp)
                            .size(14.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            if (isSelected) ReaderHudAccent.copy(alpha = 0.92f)
                            else Color.Black.copy(alpha = 0.68f),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${pageIdx + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) Color(0xFF05070C) else Color.White,
                    )
                }
            }
        }
    }
}

private fun ReaderColorFilter.shortLabel(): String = when (this) {
    ReaderColorFilter.NONE -> "None"
    ReaderColorFilter.WARM_SEPIA -> "Warm"
    ReaderColorFilter.HIGH_CONTRAST -> "Contrast"
    ReaderColorFilter.GRAYSCALE -> "Gray"
    ReaderColorFilter.INVERTED -> "Invert"
}

private fun ReaderColorFilter.toComposeColorFilter(): ColorFilter? = when (this) {
    ReaderColorFilter.NONE -> null
    ReaderColorFilter.WARM_SEPIA -> ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                1.04f, 0.04f, 0.0f, 0f, 8f,
                0.02f, 0.98f, 0.0f, 0f, 4f,
                0.0f, 0.0f, 0.84f, 0f, -4f,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
    ReaderColorFilter.HIGH_CONTRAST -> ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                1.28f, 0f, 0f, 0f, -26f,
                0f, 1.28f, 0f, 0f, -26f,
                0f, 0f, 1.28f, 0f, -26f,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
    ReaderColorFilter.GRAYSCALE -> ColorFilter.colorMatrix(
        ColorMatrix().apply { setToSaturation(0f) },
    )
    ReaderColorFilter.INVERTED -> ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
}

private fun ReadingMode.displayLabel(): String = when (this) {
    ReadingMode.SINGLE_PAGE_LTR -> "Single Page (LTR)"
    ReadingMode.SINGLE_PAGE_RTL -> "Single Page (RTL)"
    ReadingMode.TWO_PAGE_SPREAD_LTR -> "2-Page Spread (LTR)"
    ReadingMode.TWO_PAGE_SPREAD_RTL -> "2-Page Spread (RTL)"
    ReadingMode.WEBTOON_VERTICAL -> "Webtoon Vertical"
    ReadingMode.SMART_PANEL_LTR -> "Smart Panel (LTR)"
    ReadingMode.SMART_PANEL_RTL -> "Smart Panel (RTL)"
}

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.trackStylusGesture(
    onStylusChanged: (Boolean) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var sawStylus = down.type == PointerType.Stylus || down.type == PointerType.Eraser
        onStylusChanged(sawStylus)
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (!sawStylus && event.changes.any { it.type == PointerType.Stylus || it.type == PointerType.Eraser }) {
                sawStylus = true
                onStylusChanged(true)
            }
        } while (event.changes.any { it.pressed })
    }
}

private class OfflineCbzSource(private val archive: File) : ComicSource {
    override val id: String = "offline:cbz"
    override val driverId: String = "offline"
    override val name: String = "Offline Archive"
    override val language: String = "all"
    override val formatHints: Set<ComicFormat> = setOf(ComicFormat.WESTERN_COMIC)
    override val capabilities: Set<SourceCapability> = setOf(SourceCapability.OFFLINE_LOCAL)
    override suspend fun getPopular(page: Int) = PagedResult<WorkStub>(emptyList(), false)
    override suspend fun getLatest(page: Int) = PagedResult<WorkStub>(emptyList(), false)
    override suspend fun search(query: String, filters: FilterList, page: Int) = PagedResult<WorkStub>(emptyList(), false)
    override suspend fun getWorkDetails(workKey: String) = WorkDetails(id, workKey, archive.nameWithoutExtension)
    override suspend fun getEntries(workKey: String) = emptyList<EntryStub>()
    override suspend fun getPageList(entryKey: String): List<PageSource> = CbzArchiveReader.listPages(archive)
    override suspend fun fetchPageStream(page: PageSource): ImageStream {
        val entryName = page.archiveEntryPath?.substringAfter("::")
            ?: throw IllegalArgumentException("Missing archive entry")
        return CbzArchiveReader.openPageStream(archive, entryName)
    }
}
