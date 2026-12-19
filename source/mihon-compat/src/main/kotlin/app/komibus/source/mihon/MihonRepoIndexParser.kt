package app.komibus.source.mihon

import app.komibus.source.api.ExtensionPackage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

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

/**
 * Parses standard Mihon / Keiyoushi `index.min.json` extension repository feeds.
 */
object MihonRepoIndexParser {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Normalizes user-pasted Mihon repository URLs:
     * - Converts `.../index.pb` (Protobuf index) to companion `.../index.min.json` and `.../index.json`
     * - Converts GitHub `/blob/` links to `/raw/`
     * - Appends `/index.min.json` if the user pasted a bare repo directory URL
     */
    fun candidateJsonIndexUrls(rawUrl: String): List<String> {
        var normalized = rawUrl.trim().removeSuffix("/")
        if (normalized.isEmpty()) return emptyList()
        // Convert github.com/<org>/<repo>/blob/<branch>/... -> github.com/<org>/<repo>/raw/<branch>/...
        if (normalized.startsWith("https://github.com/") && normalized.contains("/blob/")) {
            normalized = normalized.replaceFirst("/blob/", "/raw/")
        }
        return when {
            normalized.endsWith("/index.pb", ignoreCase = true) -> {
                val base = normalized.removeSuffix("/index.pb").removeSuffix("/INDEX.PB")
                listOf("$base/index.min.json", "$base/index.json")
            }
            normalized.endsWith(".pb", ignoreCase = true) -> {
                val base = normalized.substringBeforeLast('/')
                listOf("$base/index.min.json", "$base/index.json")
            }
            normalized.endsWith(".json", ignoreCase = true) -> listOf(normalized)
            else -> listOf("$normalized/index.min.json", "$normalized/index.json")
        }.distinct()
    }

    fun parse(rawJson: String, indexUrl: String): List<ExtensionPackage> {
        val baseRepoUrl = indexUrl.substringBeforeLast('/', indexUrl)
        val dtos = json.decodeFromString<List<MihonRepoExtensionDto>>(rawJson)
        return dtos.map { dto ->
            val apkUrl = if (dto.apk.startsWith("http://") || dto.apk.startsWith("https://")) {
                dto.apk
            } else {
                "$baseRepoUrl/apk/${dto.apk}"
            }
            val iconUrl = "$baseRepoUrl/icon/${dto.pkg}.png"
            val langs = if (dto.sources.isNotEmpty()) {
                dto.sources.map { it.lang }.distinct()
            } else {
                listOf(dto.lang)
            }
            ExtensionPackage(
                id = dto.pkg,
                driverId = MihonSourceDriver.DRIVER_ID,
                name = dto.name.removePrefix("Tachiyomi: ").removePrefix("Mihon: "),
                versionName = dto.version,
                versionCode = dto.code,
                languages = langs,
                downloadUrl = apkUrl,
                iconUrl = iconUrl,
            )
        }
    }
}
