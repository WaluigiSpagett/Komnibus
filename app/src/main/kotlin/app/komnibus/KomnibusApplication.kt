package app.komnibus

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.komnibus.engine.sync.KomnibusPeriodicSyncWorker
import app.komnibus.engine.sync.LocalCrashLogStore
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class KomnibusApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    @Inject
    lateinit var imageLoader: ImageLoader

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        LocalCrashLogStore.installUncaughtExceptionHandler(this)
        KomnibusPeriodicSyncWorker.schedule(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = imageLoader
}
