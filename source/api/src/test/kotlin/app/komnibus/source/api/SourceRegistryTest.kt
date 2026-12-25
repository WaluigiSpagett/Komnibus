package app.komnibus.source.api

import app.komnibus.core.model.ComicFormat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.ByteArrayInputStream

@OptIn(ExperimentalCoroutinesApi::class)
class SourceRegistryTest {

    private class FakeSource(
        override val id: String,
        override val driverId: String,
        override val name: String,
    ) : ComicSource {
        override val language: String = "en"
        override val formatHints: Set<ComicFormat> = setOf(ComicFormat.WESTERN_COMIC)
        override val capabilities: Set<SourceCapability> = setOf(SourceCapability.SEARCH)
        override suspend fun getPopular(page: Int) = PagedResult<WorkStub>(emptyList(), false)
        override suspend fun getLatest(page: Int) = PagedResult<WorkStub>(emptyList(), false)
        override suspend fun search(query: String, filters: FilterList, page: Int) = PagedResult<WorkStub>(emptyList(), false)
        override suspend fun getWorkDetails(workKey: String) = WorkDetails(id, workKey, name)
        override suspend fun getEntries(workKey: String) = emptyList<EntryStub>()
        override suspend fun getPageList(entryKey: String) = emptyList<PageSource>()
        override suspend fun fetchPageStream(page: PageSource) = ImageStream(ByteArrayInputStream(ByteArray(0)))
    }

    private class FakeDriver(
        override val driverId: String,
        override val displayName: String,
        initial: List<ComicSource>,
    ) : SourceDriver {
        val mutableSources = MutableStateFlow(initial)
        override val installedSources: StateFlow<List<ComicSource>> = mutableSources
        override val availableExtensions: StateFlow<List<ExtensionPackage>> = MutableStateFlow(emptyList())
        override suspend fun refreshRepos() = Unit
        override suspend fun installExtension(pkg: ExtensionPackage) = Result.success(Unit)
        override suspend fun uninstallExtension(extensionId: String) = Result.success(Unit)
    }

    @Test
    fun `registry aggregates and sorts sources across multiple drivers reactively`() = runTest(UnconfinedTestDispatcher()) {
        val localDriver = FakeDriver(
            driverId = "local",
            displayName = "Local Files",
            initial = listOf(FakeSource("local:fs", "local", "Local Storage")),
        )
        val jsDriver = FakeDriver(
            driverId = "quickjs",
            displayName = "QuickJS Plugins",
            initial = listOf(FakeSource("quickjs:archive", "quickjs", "Archive Comics")),
        )

        val registry = SourceRegistry(backgroundScope, listOf(localDriver))
        assertEquals(listOf("Local Storage"), registry.sources.value.map { it.name })

        registry.registerDriver(jsDriver)
        val updated = registry.sources.first { it.size == 2 }
        assertEquals(listOf("Archive Comics", "Local Storage"), updated.map { it.name })
        assertNotNull(registry.getSourceById("quickjs:archive"))
    }
}
