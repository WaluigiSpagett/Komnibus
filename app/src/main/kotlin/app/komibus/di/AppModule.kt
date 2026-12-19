package app.komibus.di

import app.komibus.source.api.SourceRegistry
import app.komibus.source.local.LocalSourceDriver
import app.komibus.source.mihon.MihonSourceDriver
import app.komibus.source.quickjs.QuickJsSourceDriver
import app.komibus.source.selfhosted.SelfHostedSourceDriver
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideApplicationScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun provideSourceRegistry(
        appScope: CoroutineScope,
        localSourceDriver: LocalSourceDriver,
        selfHostedSourceDriver: SelfHostedSourceDriver,
        mihonSourceDriver: MihonSourceDriver,
        quickJsSourceDriver: QuickJsSourceDriver,
    ): SourceRegistry = SourceRegistry(
        scope = appScope,
        initialDrivers = listOf(
            localSourceDriver,
            selfHostedSourceDriver,
            mihonSourceDriver,
            quickJsSourceDriver,
        ),
    )
}
