package app.komnibus.source.mihon

import app.komnibus.source.api.ExtensionPackage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// ---- Classic Mihon / Tachiyomi v1 (`index.min.json` JSON Array) ----

@Serializable
data class MihonRepoExtensionDto(
    val name: String,
    val pkg: String,
    val apk: String,
    val lang: String = "en",
    val code: Long = 1L,
    val version: String = "1.0",
    val nsfw: Int = 0,
    val sources: List<MihonRepoSourceStubDto> = emptyList(),
)

@Serializable
data class MihonRepoSourceStubDto(
    val name: String,
    val lang: String = "en",
    val id: String = "",
    val baseUrl: String = "",
)

// ---- Modern Mihon v2 (`index.json` Wrapper Object) ----

@Serializable
data class MihonRepoV2ManifestDto(
    val name: String = "",
    val signingKey: String? = null,
    val extensionList: MihonRepoV2ExtensionListDto = MihonRepoV2ExtensionListDto(),
    val extensions: List<MihonRepoV2ExtensionDto> = emptyList(),
)

@Serializable
data class MihonRepoV2ExtensionListDto(
    val extensions: List<MihonRepoV2ExtensionDto> = emptyList(),
)

@Serializable
data class MihonRepoV2ExtensionDto(
    val name: String,
    val packageName: String,
    val resources: MihonRepoV2ResourcesDto = MihonRepoV2ResourcesDto(),
    val versionCode: String = "1",
    val versionName: String = "1.0",
    val nsfw: Boolean = false,
    val contentWarning: String? = null,
    val sources: List<MihonRepoV2SourceDto> = emptyList(),
)

@Serializable
data class MihonRepoV2ResourcesDto(
    val apkUrl: String = "",
    val iconUrl: String? = null,
)

@Serializable
data class MihonRepoV2SourceDto(
    val id: String = "",
    val name: String = "",
    val language: String = "en",
    val homeUrl: String = "",
)

/**
 * Parses both:
 * 1. Classic Mihon / Tachiyomi v1 `index.min.json` (JSON array)
 * 2. Modern Mihon v2 `index.json` (`{ "name": ..., "extensionList": { "extensions": [...] } }`)
 */
object MihonRepoIndexParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    /**
     * Normalizes user-pasted Mihon repository URLs:
     * - Converts `.../index.pb` (Protobuf index) to companion `.../index.json` and `.../index.min.json`
     * - Converts GitHub `/blob/` links to `/raw/`
     * - Appends `/index.json` and `/index.min.json` if the user pasted a bare repo directory URL
     */
    fun candidateJsonIndexUrls(rawUrl: String): List<String> {
        var normalized = rawUrl.trim().removeSuffix("/")
        if (normalized.isEmpty()) return emptyList()
        if (normalized.startsWith("https://github.com/") && normalized.contains("/blob/")) {
            normalized = normalized.replaceFirst("/blob/", "/raw/")
        }
        return when {
            normalized.endsWith("/index.pb", ignoreCase = true) -> {
                val base = normalized.substringBeforeLast('/')
                listOf("$base/index.json", "$base/index.min.json")
            }
            normalized.endsWith(".pb", ignoreCase = true) -> {
                val base = normalized.substringBeforeLast('/')
                listOf("$base/index.json", "$base/index.min.json")
            }
            normalized.endsWith("/index.min.json", ignoreCase = true) -> {
                val base = normalized.substringBeforeLast('/')
                listOf(normalized, "$base/index.json")
            }
            normalized.endsWith(".json", ignoreCase = true) -> listOf(normalized)
            else -> listOf("$normalized/index.json", "$normalized/index.min.json")
        }.distinct()
    }

    fun parse(rawJson: String, indexUrl: String): List<ExtensionPackage> {
        val trimmed = rawJson.trimStart('\uFEFF').trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("<")) {
            error("Received HTML instead of a Mihon JSON index from $indexUrl")
        }
        val baseRepoUrl = indexUrl.substringBeforeLast('/', indexUrl)

        return when {
            trimmed.startsWith("{") -> parseV2Object(trimmed, baseRepoUrl)
            trimmed.startsWith("[") -> parseV1Array(trimmed, baseRepoUrl)
            else -> error("Unrecognized Mihon index format at $indexUrl (expected JSON object or array)")
        }
    }

    private fun parseV1Array(rawJson: String, baseRepoUrl: String): List<ExtensionPackage> {
        val dtos = json.decodeFromString<List<MihonRepoExtensionDto>>(rawJson)
        return dtos.map { dto ->
            val apkUrl = resolveUrl(dto.apk, "$baseRepoUrl/apk/${dto.apk}")
            val iconUrl = "$baseRepoUrl/icon/${dto.pkg}.png"
            val langs = if (dto.sources.isNotEmpty()) {
                dto.sources.map { it.lang }.filter { it.isNotBlank() }.distinct()
            } else {
                listOf(dto.lang)
            }
            ExtensionPackage(
                id = dto.pkg,
                driverId = MihonSourceDriver.DRIVER_ID,
                name = dto.name.removePrefix("Tachiyomi: ").removePrefix("Mihon: "),
                versionName = dto.version,
                versionCode = dto.code,
                languages = langs.ifEmpty { listOf("all") },
                downloadUrl = apkUrl,
                iconUrl = iconUrl,
                isNsfw = dto.nsfw != 0,
            )
        }
    }

    private fun parseV2Object(rawJson: String, baseRepoUrl: String): List<ExtensionPackage> {
        val manifest = json.decodeFromString<MihonRepoV2ManifestDto>(rawJson)
        val rawList = manifest.extensionList.extensions.ifEmpty { manifest.extensions }
        return rawList.mapNotNull { dto ->
            val rawApk = dto.resources.apkUrl.trim()
            if (rawApk.isBlank()) return@mapNotNull null
            val apkUrl = resolveUrl(rawApk, "$baseRepoUrl/apk/$rawApk")
            val iconUrl = dto.resources.iconUrl?.takeIf { it.isNotBlank() }?.let { rawIcon ->
                resolveUrl(rawIcon, "$baseRepoUrl/icon/${dto.packageName}.png")
            }
            val langs = dto.sources
                .map { it.language.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .ifEmpty { listOf("all") }

            val flaggedNsfw = dto.nsfw ||
                dto.contentWarning?.contains("EXPLICIT", ignoreCase = true) == true ||
                dto.contentWarning?.contains("NSFW", ignoreCase = true) == true
            ExtensionPackage(
                id = dto.packageName,
                driverId = MihonSourceDriver.DRIVER_ID,
                name = dto.name.removePrefix("Tachiyomi: ").removePrefix("Mihon: "),
                versionName = dto.versionName,
                versionCode = dto.versionCode.toLongOrNull() ?: 1L,
                languages = langs,
                downloadUrl = apkUrl,
                iconUrl = iconUrl,
                isNsfw = flaggedNsfw,
            )
        }
    }

    private fun resolveUrl(raw: String, fallback: String): String =
        if (raw.startsWith("http://") || raw.startsWith("https://")) raw else fallback
}
