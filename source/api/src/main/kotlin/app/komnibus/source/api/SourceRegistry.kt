package app.komnibus.source.api

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

/**
 * Central, driver-agnostic registry aggregating all active [SourceDriver] implementations
 * (Local, Self-Hosted, Mihon APK, QuickJS) into one reactive stream of [ComicSource]s.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SourceRegistry(
    scope: CoroutineScope,
    initialDrivers: List<SourceDriver> = emptyList(),
) {
    private val driversFlow = MutableStateFlow(initialDrivers)

    val drivers: StateFlow<List<SourceDriver>> = driversFlow

    val sources: StateFlow<List<ComicSource>> = driversFlow
        .flatMapLatest { driverList ->
            if (driverList.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(driverList.map { it.installedSources }) { arrays ->
                    arrays.flatMap { it }.sortedBy { it.name.lowercase() }
                }
            }
        }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = initialDrivers
                .flatMap { it.installedSources.value }
                .sortedBy { it.name.lowercase() },
        )

    fun registerDriver(driver: SourceDriver) {
        val current = driversFlow.value
        if (current.none { it.driverId == driver.driverId }) {
            driversFlow.value = current + driver
        }
    }

    fun getSourceById(sourceId: String): ComicSource? =
        sources.value.firstOrNull { it.id == sourceId }

    suspend fun refreshAllRepos() {
        driversFlow.value.forEach { it.refreshRepos() }
    }
}
