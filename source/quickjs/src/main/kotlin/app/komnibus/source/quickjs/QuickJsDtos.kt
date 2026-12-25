package app.komnibus.source.quickjs

import kotlinx.serialization.Serializable

@Serializable
data class QuickJsRepoIndexDto(
    val schemaVersion: Int = 1,
    val repoName: String = "",
    val plugins: List<QuickJsPluginIndexEntryDto> = emptyList(),
)

@Serializable
data class QuickJsPluginIndexEntryDto(
    val id: String,
    val name: String,
    val versionName: String = "1.0.0",
    val versionCode: Long = 1L,
    val languages: List<String> = listOf("en"),
    val scriptUrl: String,
    val iconUrl: String? = null,
    val sha256: String? = null,
)

@Serializable
data class QuickJsManifestDto(
    val id: String,
    val name: String,
    val language: String = "en",
    val formats: List<String> = listOf("WESTERN_COMIC"),
    val supportsLatest: Boolean = true,
)

@Serializable
internal data class JsPagedWorksDto(
    val items: List<JsWorkStubDto> = emptyList(),
    val hasNextPage: Boolean = false,
)

@Serializable
internal data class JsWorkStubDto(
    val sourceKey: String,
    val title: String,
    val coverUrl: String? = null,
    val format: String? = null,
)

@Serializable
internal data class JsWorkDetailsDto(
    val sourceKey: String,
    val title: String,
    val coverUrl: String? = null,
    val summary: String? = null,
    val publisher: String? = null,
    val startYear: Int? = null,
    val authors: List<String> = emptyList(),
    val artists: List<String> = emptyList(),
    val characters: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val format: String? = null,
)

@Serializable
internal data class JsEntryStubDto(
    val sourceKey: String,
    val title: String,
    val number: Float? = null,
    val type: String? = null,
    val scanlatorOrImprint: String? = null,
    val publishedAtEpochMs: Long? = null,
)

@Serializable
internal data class JsPageSourceDto(
    val index: Int,
    val imageUrl: String,
    val headers: Map<String, String> = emptyMap(),
)

@Serializable
data class JsHttpResponseDto(
    val status: Int,
    val body: String,
    val finalUrl: String,
)

@Serializable
internal data class JsDomNodeDto(
    val text: String,
    val html: String,
    val attrs: Map<String, String>,
)
