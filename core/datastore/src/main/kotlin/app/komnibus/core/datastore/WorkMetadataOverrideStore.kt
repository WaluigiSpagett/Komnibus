package app.komnibus.core.datastore

import android.content.Context
import app.komnibus.core.model.Work
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class WorkMetadataOverride(
    val workId: String,
    val title: String? = null,
    val coverUrl: String? = null,
    val summary: String? = null,
    val publisher: String? = null,
    val authors: List<String>? = null,
    val artists: List<String>? = null,
    val characters: List<String>? = null,
    val genres: List<String>? = null,
    val updatedAtEpochMs: Long = 0L,
)

fun applyMetadataOverride(work: Work, override: WorkMetadataOverride?): Work {
    if (override == null) return work
    return work.copy(
        title = override.title?.takeIf { it.isNotBlank() } ?: work.title,
        coverUrl = override.coverUrl?.takeIf { it.isNotBlank() } ?: work.coverUrl,
        summary = override.summary?.takeIf { it.isNotBlank() } ?: work.summary,
        publisher = override.publisher?.takeIf { it.isNotBlank() } ?: work.publisher,
        authors = override.authors?.takeIf { it.isNotEmpty() } ?: work.authors,
        artists = override.artists?.takeIf { it.isNotEmpty() } ?: work.artists,
        characters = override.characters?.takeIf { it.isNotEmpty() } ?: work.characters,
        genres = override.genres?.takeIf { it.isNotEmpty() } ?: work.genres,
    )
}

@Singleton
class WorkMetadataOverrideStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val storeFile: File get() = File(context.filesDir, "work_metadata_overrides.json")

    private val _overrides = MutableStateFlow(loadFromDisk())
    val overrides: StateFlow<Map<String, WorkMetadataOverride>> = _overrides.asStateFlow()

    fun getOverride(workId: String): WorkMetadataOverride? = _overrides.value[workId]

    fun applyTo(work: Work): Work = applyMetadataOverride(work, _overrides.value[work.id])

    fun saveOverride(override: WorkMetadataOverride) {
        val next = _overrides.value.toMutableMap()
        next[override.workId] = override.copy(updatedAtEpochMs = System.currentTimeMillis())
        _overrides.value = next
        saveToDisk(next)
    }

    fun clearOverride(workId: String) {
        if (workId !in _overrides.value) return
        val next = _overrides.value.toMutableMap()
        next.remove(workId)
        _overrides.value = next
        saveToDisk(next)
    }

    fun mergeAll(incoming: Map<String, WorkMetadataOverride>) {
        if (incoming.isEmpty()) return
        val next = _overrides.value.toMutableMap()
        for ((id, remote) in incoming) {
            val local = next[id]
            if (local == null || remote.updatedAtEpochMs >= local.updatedAtEpochMs) {
                next[id] = remote
            }
        }
        _overrides.value = next
        saveToDisk(next)
    }

    private fun loadFromDisk(): Map<String, WorkMetadataOverride> = runCatching {
        if (!storeFile.exists()) return emptyMap()
        json.decodeFromString<Map<String, WorkMetadataOverride>>(storeFile.readText())
    }.getOrDefault(emptyMap())

    private fun saveToDisk(map: Map<String, WorkMetadataOverride>) {
        runCatching { storeFile.writeText(json.encodeToString(map)) }
    }
}
