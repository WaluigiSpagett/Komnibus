package app.komnibus.di

import app.komnibus.source.api.SourceRegistry
import app.komnibus.source.local.LocalSourceDriver
import app.komnibus.source.mihon.MihonSourceDriver
import app.komnibus.source.quickjs.QuickJsSourceDriver
import app.komnibus.source.selfhosted.SelfHostedSourceDriver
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
