package app.komnibus.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.withTransaction
import javax.inject.Inject
import app.komnibus.core.database.dao.EntryDao
import app.komnibus.core.database.dao.PanelCacheDao
import app.komnibus.core.database.dao.PullListDao
import app.komnibus.core.database.dao.ReadingGuideDao
import app.komnibus.core.database.dao.SubscribedRepoDao
import app.komnibus.core.database.dao.WorkDao
import app.komnibus.core.database.entity.EntryEntity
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
    ],
    version = 1,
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
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides fun provideWorkDao(db: KomnibusDatabase): WorkDao = db.workDao()
    @Provides fun provideEntryDao(db: KomnibusDatabase): EntryDao = db.entryDao()
    @Provides fun provideReadingGuideDao(db: KomnibusDatabase): ReadingGuideDao = db.readingGuideDao()
    @Provides fun providePullListDao(db: KomnibusDatabase): PullListDao = db.pullListDao()
    @Provides fun provideSubscribedRepoDao(db: KomnibusDatabase): SubscribedRepoDao = db.subscribedRepoDao()
    @Provides fun providePanelCacheDao(db: KomnibusDatabase): PanelCacheDao = db.panelCacheDao()
}
