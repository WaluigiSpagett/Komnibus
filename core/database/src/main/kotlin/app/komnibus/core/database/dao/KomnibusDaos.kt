package app.komnibus.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import app.komnibus.core.database.entity.EntryEntity
import app.komnibus.core.database.entity.PanelCacheEntity
import app.komnibus.core.database.entity.PullReleaseItemEntity
import app.komnibus.core.database.entity.PullRuleEntity
import app.komnibus.core.database.entity.ReadingGuideEntity
import app.komnibus.core.database.entity.ReadingGuideItemEntity
import app.komnibus.core.database.entity.SubscribedRepoEntity
import app.komnibus.core.database.entity.WorkEntity
import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.DownloadState
import app.komnibus.core.model.ReadingMode
import app.komnibus.core.model.RepoKind
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkDao {
    @Query("SELECT * FROM works ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<WorkEntity>>

    @Query("SELECT * FROM works WHERE inLibrary = 1 ORDER BY updatedAtEpochMs DESC")
    fun observeLibrary(): Flow<List<WorkEntity>>

    @Query("SELECT * FROM works WHERE inLibrary = 1 AND format = :format ORDER BY updatedAtEpochMs DESC")
    fun observeLibraryByFormat(format: ComicFormat): Flow<List<WorkEntity>>

    @Query("SELECT * FROM works WHERE id = :workId")
    fun observeWork(workId: String): Flow<WorkEntity?>

    @Query("SELECT * FROM works")
    suspend fun getAll(): List<WorkEntity>

    @Upsert
    suspend fun upsert(work: WorkEntity)

    @Upsert
    suspend fun upsertAll(works: List<WorkEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(work: WorkEntity)

    @Query("UPDATE works SET readingModeOverride = :mode WHERE id = :workId")
    suspend fun updateReadingModeOverride(workId: String, mode: ReadingMode?)

    @Query("UPDATE works SET format = :format WHERE id = :workId")
    suspend fun updateFormat(workId: String, format: ComicFormat)

    @Query("UPDATE works SET coverUrl = :coverUrl WHERE id = :workId")
    suspend fun updateCoverUrl(workId: String, coverUrl: String?)

    @Query("DELETE FROM works WHERE id = :workId")
    suspend fun deleteById(workId: String)

    @Query("UPDATE works SET inLibrary = :inLibrary WHERE id IN (:workIds)")
    suspend fun setInLibraryForIds(workIds: List<String>, inLibrary: Boolean)
}

data class WorkReadingStatsRow(
    val workId: String,
    val totalCount: Int,
    val unreadCount: Int,
    val lastReadAt: Long?,
)

@Dao
interface EntryDao {
    @Query("SELECT * FROM entries WHERE workId = :workId ORDER BY CASE WHEN number IS NULL THEN 1 ELSE 0 END, number ASC, title ASC")
    fun observeEntriesForWork(workId: String): Flow<List<EntryEntity>>

    @Query(
        """
        SELECT * FROM entries
        WHERE lastReadAtEpochMs IS NOT NULL AND isRead = 0
        ORDER BY lastReadAtEpochMs DESC
        LIMIT :limit
        """,
    )
    fun observeContinueReading(limit: Int = 12): Flow<List<EntryEntity>>

    @Upsert
    suspend fun upsertAll(entries: List<EntryEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(entry: EntryEntity)

    @Query(
        """
        UPDATE entries
        SET lastPageRead = :page,
            totalPages = CASE WHEN :totalPages > 0 THEN :totalPages ELSE totalPages END,
            lastPanelIndex = :panelIndex,
            isRead = CASE WHEN :isRead = 1 THEN 1 ELSE isRead END,
            lastReadAtEpochMs = :timestampMs
        WHERE id = :entryId
        """,
    )
    suspend fun updateProgress(
        entryId: String,
        page: Int,
        totalPages: Int,
        panelIndex: Int,
        isRead: Boolean,
        timestampMs: Long,
    )

    @Query("UPDATE entries SET downloadState = :state WHERE id = :entryId")
    suspend fun updateDownloadState(entryId: String, state: DownloadState)

    @Query("UPDATE entries SET lastReadAtEpochMs = :timestampMs WHERE id = :entryId")
    suspend fun setLastReadAt(entryId: String, timestampMs: Long?)

    @Query("SELECT * FROM entries")
    suspend fun getAll(): List<EntryEntity>

    @Query("SELECT * FROM entries WHERE id = :entryId")
    suspend fun getById(entryId: String): EntryEntity?

    @Query("SELECT DISTINCT workId FROM entries WHERE downloadState = 'DOWNLOADED'")
    fun observeDownloadedWorkIds(): Flow<List<String>>

    @Query(
        """
        SELECT * FROM entries
        WHERE downloadState IN ('QUEUED', 'DOWNLOADING', 'ERROR', 'DOWNLOADED')
        ORDER BY CASE downloadState
            WHEN 'DOWNLOADING' THEN 0
            WHEN 'QUEUED' THEN 1
            WHEN 'ERROR' THEN 2
            ELSE 3
        END, title ASC
        """,
    )
    fun observeDownloadQueueEntries(): Flow<List<EntryEntity>>

    @Query("UPDATE entries SET downloadState = 'NOT_DOWNLOADED' WHERE downloadState != 'NOT_DOWNLOADED'")
    suspend fun resetAllDownloadStates()

    @Query("UPDATE entries SET downloadState = 'NOT_DOWNLOADED' WHERE downloadState IN ('QUEUED', 'DOWNLOADING')")
    suspend fun resetActiveDownloadStates()

    @Query(
        """
        SELECT workId,
               COUNT(*) AS totalCount,
               SUM(CASE WHEN isRead = 0 THEN 1 ELSE 0 END) AS unreadCount,
               MAX(lastReadAtEpochMs) AS lastReadAt
        FROM entries
        GROUP BY workId
        """,
    )
    fun observeWorkReadingStats(): Flow<List<WorkReadingStatsRow>>

    @Query(
        """
        UPDATE entries
        SET isRead = :isRead,
            lastPageRead = CASE
                WHEN :isRead = 1 AND totalPages > 0 THEN totalPages - 1
                WHEN :isRead = 0 THEN 0
                ELSE lastPageRead
            END,
            lastReadAtEpochMs = CASE WHEN :isRead = 1 THEN :timestampMs ELSE NULL END
        WHERE workId IN (:workIds)
        """,
    )
    suspend fun setReadStateForWorks(workIds: List<String>, isRead: Boolean, timestampMs: Long)

    @Query(
        """
        UPDATE entries
        SET isRead = :isRead,
            lastPageRead = CASE
                WHEN :isRead = 1 AND totalPages > 0 THEN totalPages - 1
                WHEN :isRead = 0 THEN 0
                ELSE lastPageRead
            END,
            lastReadAtEpochMs = CASE WHEN :isRead = 1 THEN :timestampMs ELSE NULL END
        WHERE id = :entryId
        """,
    )
    suspend fun setEntryReadState(entryId: String, isRead: Boolean, timestampMs: Long)

    @Query(
        """
        UPDATE entries
        SET isRead = :isRead,
            lastPageRead = CASE
                WHEN :isRead = 1 AND totalPages > 0 THEN totalPages - 1
                WHEN :isRead = 0 THEN 0
                ELSE lastPageRead
            END,
            lastReadAtEpochMs = CASE WHEN :isRead = 1 THEN :timestampMs ELSE NULL END
        WHERE workId = :workId
        """,
    )
    suspend fun setAllEntriesReadState(workId: String, isRead: Boolean, timestampMs: Long)

    @Query(
        """
        UPDATE entries
        SET isRead = :isRead,
            lastPageRead = CASE
                WHEN :isRead = 1 AND totalPages > 0 THEN totalPages - 1
                WHEN :isRead = 0 THEN 0
                ELSE lastPageRead
            END,
            lastReadAtEpochMs = CASE WHEN :isRead = 1 THEN :timestampMs ELSE NULL END
        WHERE id IN (:entryIds)
        """,
    )
    suspend fun setReadStateForEntryIds(entryIds: List<String>, isRead: Boolean, timestampMs: Long)
}

@Dao
interface ReadingGuideDao {
    @Query("SELECT * FROM reading_guides ORDER BY isPinned DESC, title ASC")
    fun observeGuides(): Flow<List<ReadingGuideEntity>>

    @Query("SELECT * FROM reading_guides WHERE isPinned = 1 ORDER BY title ASC")
    fun observePinnedGuides(): Flow<List<ReadingGuideEntity>>

    @Query("SELECT * FROM reading_guides WHERE id = :guideId")
    fun observeGuide(guideId: String): Flow<ReadingGuideEntity?>

    @Query("SELECT * FROM reading_guide_items WHERE guideId = :guideId ORDER BY orderIndex ASC")
    fun observeGuideItems(guideId: String): Flow<List<ReadingGuideItemEntity>>

    @Query("SELECT * FROM reading_guide_items WHERE boundEntryId IS NOT NULL")
    fun observeBoundGuideItems(): Flow<List<ReadingGuideItemEntity>>

    @Query("SELECT * FROM reading_guides")
    suspend fun getAllGuides(): List<ReadingGuideEntity>

    @Query("SELECT * FROM reading_guide_items")
    suspend fun getAllItems(): List<ReadingGuideItemEntity>

    @Upsert
    suspend fun upsertGuide(guide: ReadingGuideEntity)

    @Upsert
    suspend fun upsertItems(items: List<ReadingGuideItemEntity>)

    @Query("UPDATE reading_guides SET isPinned = :pinned WHERE id = :guideId")
    suspend fun setPinned(guideId: String, pinned: Boolean)

    @Query("UPDATE reading_guides SET coverUrl = :coverUrl WHERE id = :guideId")
    suspend fun updateCoverUrl(guideId: String, coverUrl: String?)

    @Query("UPDATE reading_guide_items SET isCompleted = :completed WHERE id = :itemId")
    suspend fun setItemCompleted(itemId: String, completed: Boolean)

    @Query("UPDATE reading_guide_items SET isCompleted = :completed WHERE guideId = :guideId")
    suspend fun setAllItemsCompleted(guideId: String, completed: Boolean)

    @Query("UPDATE reading_guide_items SET boundEntryId = :entryId WHERE id = :itemId")
    suspend fun bindEntry(itemId: String, entryId: String?)

    @Query("UPDATE reading_guide_items SET boundEntryId = :newEntryId WHERE boundEntryId = :oldEntryId")
    suspend fun rebindEntry(oldEntryId: String, newEntryId: String)

    @Query("DELETE FROM reading_guides WHERE id = :guideId")
    suspend fun deleteGuide(guideId: String)

    @Query(
        """
        UPDATE reading_guides
        SET completedItems = (SELECT COUNT(*) FROM reading_guide_items WHERE guideId = :guideId AND isCompleted = 1),
            totalItems = (SELECT COUNT(*) FROM reading_guide_items WHERE guideId = :guideId)
        WHERE id = :guideId
        """,
    )
    suspend fun recomputeProgress(guideId: String)
}

@Dao
interface PullListDao {
    @Query("SELECT * FROM pull_rules ORDER BY createdAtEpochMs DESC")
    fun observeRules(): Flow<List<PullRuleEntity>>

    @Query("SELECT * FROM pull_release_items ORDER BY releaseDateIso DESC")
    fun observeReleases(): Flow<List<PullReleaseItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRule(rule: PullRuleEntity)

    @Query("DELETE FROM pull_rules WHERE id = :ruleId")
    suspend fun deleteRule(ruleId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReleases(releases: List<PullReleaseItemEntity>)

    @Query("DELETE FROM pull_release_items WHERE releaseDateIso < :cutoffDateIso")
    suspend fun deleteReleasesBefore(cutoffDateIso: String)
}

@Dao
interface SubscribedRepoDao {
    @Query("SELECT * FROM subscribed_repos ORDER BY kind ASC, name ASC")
    fun observeAll(): Flow<List<SubscribedRepoEntity>>

    @Query("SELECT * FROM subscribed_repos WHERE kind = :kind ORDER BY name ASC")
    fun observeByKind(kind: RepoKind): Flow<List<SubscribedRepoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(repo: SubscribedRepoEntity)

    @Query("DELETE FROM subscribed_repos WHERE id = :repoId")
    suspend fun delete(repoId: String)
}

@Dao
interface PanelCacheDao {
    @Query("SELECT * FROM panel_cache WHERE entryId = :entryId AND pageIndex = :pageIndex")
    suspend fun getPanels(entryId: String, pageIndex: Int): PanelCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putPanels(cache: PanelCacheEntity)

    @Query("DELETE FROM panel_cache")
    suspend fun clearAll()
}
