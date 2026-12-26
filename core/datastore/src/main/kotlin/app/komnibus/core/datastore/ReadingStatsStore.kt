package app.komnibus.core.datastore

import android.content.Context
import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.Entry
import app.komnibus.core.model.Work
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class ReadingHistoryEntry(
    val entryId: String,
    val workId: String,
    val sourceId: String,
    val workKey: String,
    val workTitle: String,
    val entryTitle: String,
    val entryKey: String,
    val coverUrl: String? = null,
    val pageIndex: Int,
    val totalPages: Int,
    val timestampMs: Long,
)

@Serializable
data class DailyReadingBucket(
    val dateIso: String,
    val pagesRead: Int = 0,
    val issuesFinished: Int = 0,
)

@Serializable
data class ReadingStatsPersisted(
    val history: List<ReadingHistoryEntry> = emptyList(),
    val dailyBuckets: Map<String, DailyReadingBucket> = emptyMap(),
)

data class ComputedReadingStats(
    val currentStreakDays: Int = 0,
    val longestStreakDays: Int = 0,
    val totalPagesRead: Int = 0,
    val totalIssuesFinished: Int = 0,
    val libraryWorkCount: Int = 0,
    val comicsCount: Int = 0,
    val mangaCount: Int = 0,
    val webtoonsCount: Int = 0,
    val last7Days: List<DailyReadingBucket> = emptyList(),
)

/**
 * Pure-Kotlin calculator for 100% local reading streaks, totals, 7-day bars & format breakdown.
 */
object ReadingStatsCalculator {
    fun compute(
        dailyBuckets: Map<String, DailyReadingBucket>,
        works: List<Work>,
        entries: List<Entry>,
        today: LocalDate = LocalDate.now(),
    ): ComputedReadingStats {
        val activeDates = dailyBuckets.values
            .filter { it.pagesRead > 0 || it.issuesFinished > 0 }
            .mapNotNull { runCatching { LocalDate.parse(it.dateIso) }.getOrNull() }
            .toSortedSet()

        // Current streak (counts today if active, or yesterday if not read yet today)
        var currentStreak = 0
        var cursor = if (today in activeDates) today else today.minusDays(1)
        while (cursor in activeDates) {
            currentStreak += 1
            cursor = cursor.minusDays(1)
        }

        // Longest streak across all recorded history
        var longestStreak = 0
        var run = 0
        var prev: LocalDate? = null
        for (date in activeDates) {
            run = if (prev != null && prev.plusDays(1) == date) run + 1 else 1
            if (run > longestStreak) longestStreak = run
            prev = date
        }

        val last7 = (6 downTo 0).map { daysAgo ->
            val iso = today.minusDays(daysAgo.toLong()).toString()
            dailyBuckets[iso] ?: DailyReadingBucket(dateIso = iso)
        }

        val totalPages = maxOf(
            dailyBuckets.values.sumOf { it.pagesRead },
            entries.sumOf { it.lastPageRead.coerceAtLeast(0) },
        )
        val totalFinished = maxOf(
            dailyBuckets.values.sumOf { it.issuesFinished },
            entries.count { it.isRead },
        )

        val lib = works.filter { it.inLibrary }
        return ComputedReadingStats(
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
            totalPagesRead = totalPages,
            totalIssuesFinished = totalFinished,
            libraryWorkCount = lib.size,
            comicsCount = lib.count { it.format == ComicFormat.WESTERN_COMIC },
            mangaCount = lib.count { it.format == ComicFormat.MANGA },
            webtoonsCount = lib.count { it.format == ComicFormat.WEBTOON },
            last7Days = last7,
        )
    }
}

/**
 * 100% local, privacy-first Reading History timeline & Daily Stats store (`filesDir/reading_stats.json`).
 * Zero external accounts, zero telemetry. Automatically paused when Incognito Mode is enabled.
 */
@Singleton
class ReadingStatsStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val storeFile: File get() = File(context.filesDir, "reading_stats.json")

    private val _state = MutableStateFlow(loadFromDisk())
    val state: StateFlow<ReadingStatsPersisted> = _state.asStateFlow()

    @Synchronized
    fun recordPageTurn(
        entryId: String,
        workId: String,
        sourceId: String,
        workKey: String,
        workTitle: String,
        entryTitle: String,
        entryKey: String,
        coverUrl: String?,
        pageIndex: Int,
        totalPages: Int,
        finishedIssue: Boolean,
        timestampMs: Long = System.currentTimeMillis(),
    ) {
        val todayIso = LocalDate.now().toString()
        val cur = _state.value

        val updatedBuckets = cur.dailyBuckets.toMutableMap()
        val bucket = updatedBuckets[todayIso] ?: DailyReadingBucket(dateIso = todayIso)
        updatedBuckets[todayIso] = bucket.copy(
            pagesRead = bucket.pagesRead + 1,
            issuesFinished = bucket.issuesFinished + if (finishedIssue) 1 else 0,
        )

        val historyItem = ReadingHistoryEntry(
            entryId = entryId,
            workId = workId,
            sourceId = sourceId,
            workKey = workKey,
            workTitle = workTitle,
            entryTitle = entryTitle,
            entryKey = entryKey,
            coverUrl = coverUrl,
            pageIndex = pageIndex,
            totalPages = totalPages,
            timestampMs = timestampMs,
        )
        val updatedHistory = (listOf(historyItem) + cur.history.filterNot { it.entryId == entryId })
            .take(MAX_HISTORY_ITEMS)

        val next = ReadingStatsPersisted(
            history = updatedHistory,
            dailyBuckets = updatedBuckets,
        )
        _state.value = next
        saveToDisk(next)
    }

    @Synchronized
    fun removeHistoryItem(entryId: String) {
        val cur = _state.value
        val next = cur.copy(history = cur.history.filterNot { it.entryId == entryId })
        _state.value = next
        saveToDisk(next)
    }

    @Synchronized
    fun clearHistory() {
        val cur = _state.value
        val next = cur.copy(history = emptyList())
        _state.value = next
        saveToDisk(next)
    }

    private fun loadFromDisk(): ReadingStatsPersisted = runCatching {
        if (!storeFile.exists()) return ReadingStatsPersisted()
        json.decodeFromString<ReadingStatsPersisted>(storeFile.readText())
    }.getOrDefault(ReadingStatsPersisted())

    private fun saveToDisk(data: ReadingStatsPersisted) {
        runCatching { storeFile.writeText(json.encodeToString(data)) }
    }

    companion object {
        private const val MAX_HISTORY_ITEMS = 200
    }
}
