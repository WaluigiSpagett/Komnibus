package app.komibus.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.withTransaction
import javax.inject.Inject
import app.komibus.core.database.dao.EntryDao
import app.komibus.core.database.dao.PanelCacheDao
import app.komibus.core.database.dao.PullListDao
import app.komibus.core.database.dao.ReadingGuideDao
import app.komibus.core.database.dao.SubscribedRepoDao
import app.komibus.core.database.dao.WorkDao
import app.komibus.core.database.entity.EntryEntity
import app.komibus.core.database.entity.PanelCacheEntity
import app.komibus.core.database.entity.PullReleaseItemEntity
import app.komibus.core.database.entity.PullRuleEntity
import app.komibus.core.database.entity.ReadingGuideEntity
import app.komibus.core.database.entity.ReadingGuideItemEntity
import app.komibus.core.database.entity.SubscribedRepoEntity
import app.komibus.core.database.entity.WorkEntity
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
@TypeConverters(KomibusTypeConverters::class)
abstract class KomibusDatabase : RoomDatabase() {
    abstract fun workDao(): WorkDao
    abstract fun entryDao(): EntryDao
    abstract fun readingGuideDao(): ReadingGuideDao
    abstract fun pullListDao(): PullListDao
    abstract fun subscribedRepoDao(): SubscribedRepoDao
    abstract fun panelCacheDao(): PanelCacheDao
}

@Singleton
class KomibusTransactionRunner @Inject constructor(
    private val database: KomibusDatabase,
) {
    suspend fun <R> runInTransaction(block: suspend () -> R): R = database.withTransaction(block)
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): KomibusDatabase =
        Room.databaseBuilder(context, KomibusDatabase::class.java, "komibus.db")
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides fun provideWorkDao(db: KomibusDatabase): WorkDao = db.workDao()
    @Provides fun provideEntryDao(db: KomibusDatabase): EntryDao = db.entryDao()
    @Provides fun provideReadingGuideDao(db: KomibusDatabase): ReadingGuideDao = db.readingGuideDao()
    @Provides fun providePullListDao(db: KomibusDatabase): PullListDao = db.pullListDao()
    @Provides fun provideSubscribedRepoDao(db: KomibusDatabase): SubscribedRepoDao = db.subscribedRepoDao()
    @Provides fun providePanelCacheDao(db: KomibusDatabase): PanelCacheDao = db.panelCacheDao()
}
