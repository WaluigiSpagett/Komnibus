package app.komnibus.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import javax.inject.Inject
import app.komnibus.core.database.dao.EntryDao
import app.komnibus.core.database.dao.NotesDao
import app.komnibus.core.database.dao.PanelCacheDao
import app.komnibus.core.database.dao.PullListDao
import app.komnibus.core.database.dao.ReadingGuideDao
import app.komnibus.core.database.dao.SubscribedRepoDao
import app.komnibus.core.database.dao.WorkDao
import app.komnibus.core.database.entity.EntryEntity
import app.komnibus.core.database.entity.NotePageOffsetEntity
import app.komnibus.core.database.entity.NoteReactionEntity
import app.komnibus.core.database.entity.NoteRemoteFileShaEntity
import app.komnibus.core.database.entity.NoteReplyEntity
import app.komnibus.core.database.entity.NotesPartyEntity
import app.komnibus.core.database.entity.PageNoteEntity
import app.komnibus.core.database.entity.PanelCacheEntity
import app.komnibus.core.database.entity.PullReleaseItemEntity
import app.komnibus.core.database.entity.PullRuleEntity
import app.komnibus.core.database.entity.ReadingGuideEntity
import app.komnibus.core.database.entity.ReadingGuideItemEntity
import app.komnibus.core.database.entity.SubscribedRepoEntity
import app.komnibus.core.database.entity.WorkEntity
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Database(
    entities = [
        WorkEntity::class,
        EntryEntity::class,
        ReadingGuideEntity::class,
        ReadingGuideItemEntity::class,
        PullRuleEntity::class,
        PullReleaseItemEntity::class,
        SubscribedRepoEntity::class,
        PanelCacheEntity::class,
        NotesPartyEntity::class,
        PageNoteEntity::class,
        NoteReplyEntity::class,
        NoteReactionEntity::class,
        NotePageOffsetEntity::class,
        NoteRemoteFileShaEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(KomnibusTypeConverters::class)
abstract class KomnibusDatabase : RoomDatabase() {
    abstract fun workDao(): WorkDao
    abstract fun entryDao(): EntryDao
    abstract fun readingGuideDao(): ReadingGuideDao
    abstract fun pullListDao(): PullListDao
    abstract fun subscribedRepoDao(): SubscribedRepoDao
    abstract fun panelCacheDao(): PanelCacheDao
    abstract fun notesDao(): NotesDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `notes_parties` (
                        `partyId` TEXT NOT NULL,
                        `partyName` TEXT NOT NULL,
                        `repoOwner` TEXT NOT NULL,
                        `repoName` TEXT NOT NULL,
                        `branch` TEXT NOT NULL,
                        `githubToken` TEXT NOT NULL,
                        `authorId` TEXT NOT NULL,
                        `rejoinCode` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `pinColorHex` INTEGER NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `lastSyncedAtEpochMs` INTEGER,
                        `lastTreeEtag` TEXT,
                        `sharedSources` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`partyId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `page_notes` (
                        `id` TEXT NOT NULL,
                        `partyId` TEXT NOT NULL,
                        `comicSlug` TEXT NOT NULL,
                        `canonicalIssueKey` TEXT NOT NULL,
                        `fileFingerprint` TEXT,
                        `seriesTitle` TEXT NOT NULL,
                        `issueLabel` TEXT NOT NULL,
                        `pageIndex` INTEGER NOT NULL,
                        `xNorm` REAL NOT NULL,
                        `yNorm` REAL NOT NULL,
                        `widthNorm` REAL NOT NULL,
                        `pageVisualHash` INTEGER,
                        `patchVisualHash` INTEGER,
                        `authorId` TEXT NOT NULL,
                        `authorName` TEXT NOT NULL,
                        `authorColorHex` INTEGER NOT NULL,
                        `body` TEXT NOT NULL,
                        `inkStrokes` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        `deletedAtEpochMs` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_page_notes_partyId` ON `page_notes` (`partyId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_page_notes_canonicalIssueKey` ON `page_notes` (`canonicalIssueKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_page_notes_fileFingerprint` ON `page_notes` (`fileFingerprint`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_page_notes_comicSlug` ON `page_notes` (`comicSlug`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_page_notes_comicSlug_pageIndex` ON `page_notes` (`comicSlug`, `pageIndex`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `note_replies` (
                        `id` TEXT NOT NULL,
                        `noteId` TEXT NOT NULL,
                        `partyId` TEXT NOT NULL,
                        `comicSlug` TEXT NOT NULL,
                        `authorId` TEXT NOT NULL,
                        `authorName` TEXT NOT NULL,
                        `authorColorHex` INTEGER NOT NULL,
                        `body` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        `deletedAtEpochMs` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_replies_noteId` ON `note_replies` (`noteId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_replies_comicSlug` ON `note_replies` (`comicSlug`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `note_reactions` (
                        `noteId` TEXT NOT NULL,
                        `partyId` TEXT NOT NULL,
                        `comicSlug` TEXT NOT NULL,
                        `authorId` TEXT NOT NULL,
                        `authorName` TEXT NOT NULL,
                        `emoji` TEXT NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        `removed` INTEGER NOT NULL,
                        PRIMARY KEY(`noteId`, `authorId`, `emoji`)
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_reactions_noteId` ON `note_reactions` (`noteId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_reactions_comicSlug` ON `note_reactions` (`comicSlug`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `note_page_offsets` (
                        `entryId` TEXT NOT NULL,
                        `pageOffset` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`entryId`)
                    )
                    """.trimIndent(),
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `note_remote_file_shas` (
                        `key` TEXT NOT NULL,
                        `partyId` TEXT NOT NULL,
                        `path` TEXT NOT NULL,
                        `sha` TEXT NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`key`)
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_remote_file_shas_partyId` ON `note_remote_file_shas` (`partyId`)")
            }
        }
    }
}

@Singleton
class KomnibusTransactionRunner @Inject constructor(
    private val database: KomnibusDatabase,
) {
    suspend fun <R> runInTransaction(block: suspend () -> R): R = database.withTransaction(block)
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): KomnibusDatabase =
        Room.databaseBuilder(context, KomnibusDatabase::class.java, "komnibus.db")
            .addMigrations(KomnibusDatabase.MIGRATION_1_2)
            .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
            .build()

    @Provides fun provideWorkDao(db: KomnibusDatabase): WorkDao = db.workDao()
    @Provides fun provideEntryDao(db: KomnibusDatabase): EntryDao = db.entryDao()
    @Provides fun provideReadingGuideDao(db: KomnibusDatabase): ReadingGuideDao = db.readingGuideDao()
    @Provides fun providePullListDao(db: KomnibusDatabase): PullListDao = db.pullListDao()
    @Provides fun provideSubscribedRepoDao(db: KomnibusDatabase): SubscribedRepoDao = db.subscribedRepoDao()
    @Provides fun providePanelCacheDao(db: KomnibusDatabase): PanelCacheDao = db.panelCacheDao()
    @Provides fun provideNotesDao(db: KomnibusDatabase): NotesDao = db.notesDao()
}
