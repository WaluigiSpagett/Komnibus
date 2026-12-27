package app.komnibus.source.selfhosted

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.komnibus.core.network.HostAuthRegistry
import app.komnibus.source.api.ComicSource
import app.komnibus.source.api.ExtensionPackage
import app.komnibus.source.api.SourceDriver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SelfHostedSourceDriver @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val okHttpClient: OkHttpClient,
    private val hostAuthRegistry: HostAuthRegistry,
    appScope: CoroutineScope,
) : SourceDriver {

    private val json = Json { ignoreUnknownKeys = true }
    private val serversKey = stringPreferencesKey("selfhosted_servers_json")

    override val driverId: String = DRIVER_ID
    override val displayName: String = "Self-Hosted Servers (Komga / OPDS / Kavita)"

    val configuredServers: StateFlow<List<SelfHostedServerConfig>> = dataStore.data
        .map { prefs ->
            prefs[serversKey]?.let { raw ->
                runCatching { json.decodeFromString<List<SelfHostedServerConfig>>(raw) }.getOrNull()
            } ?: emptyList()
        }
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())

    override val installedSources: StateFlow<List<ComicSource>> = configuredServers
        .map { configs ->
            hostAuthRegistry.replaceAll(
                configs.map { cfg -> cfg.baseUrl to buildOriginAuthHeaders(cfg) },
            )
            configs.map { cfg ->
                when (cfg.kind) {
                    SelfHostedKind.KOMGA -> KomgaComicSource(cfg, okHttpClient)
                    SelfHostedKind.OPDS -> OpdsComicSource(cfg, okHttpClient)
                }
            }
        }
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())

    private fun buildOriginAuthHeaders(cfg: SelfHostedServerConfig): Map<String, String> = buildMap {
        val secret = cfg.passwordOrApiKey?.takeIf { it.isNotBlank() } ?: return@buildMap
        val user = cfg.username?.takeIf { it.isNotBlank() }
        when (cfg.kind) {
            SelfHostedKind.KOMGA -> {
                if (user != null) {
                    put("Authorization", Credentials.basic(user, secret))
                } else {
                    put("X-API-Key", secret)
                }
            }
            SelfHostedKind.OPDS -> {
                if (user != null) {
                    put("Authorization", Credentials.basic(user, secret))
                } else {
                    put("X-API-Key", secret)
                }
            }
        }
    }

    override val availableExtensions: StateFlow<List<ExtensionPackage>> = MutableStateFlow(emptyList())

    suspend fun addServer(
        name: String,
        kind: SelfHostedKind,
        baseUrl: String,
        username: String?,
        passwordOrApiKey: String?,
    ) {
        val cleanUrl = baseUrl.trim()
        val parsed = cleanUrl.toHttpUrlOrNull() ?: return
        if (parsed.scheme != "http" && parsed.scheme != "https") return
        val config = SelfHostedServerConfig(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { parsed.host },
            kind = kind,
            baseUrl = cleanUrl,
            username = username?.trim()?.ifEmpty { null },
            passwordOrApiKey = passwordOrApiKey?.ifEmpty { null },
        )
        dataStore.edit { prefs ->
            val current = prefs[serversKey]
                ?.let { runCatching { json.decodeFromString<List<SelfHostedServerConfig>>(it) }.getOrNull() }
                ?: emptyList()
            prefs[serversKey] = json.encodeToString(current + config)
        }
    }

    suspend fun removeServer(serverId: String) {
        dataStore.edit { prefs ->
            val current = prefs[serversKey]
                ?.let { runCatching { json.decodeFromString<List<SelfHostedServerConfig>>(it) }.getOrNull() }
                ?: emptyList()
            prefs[serversKey] = json.encodeToString(current.filterNot { it.id == serverId })
        }
    }

    override suspend fun refreshRepos() = Unit
    override suspend fun installExtension(pkg: ExtensionPackage): Result<Unit> = Result.success(Unit)
    override suspend fun uninstallExtension(extensionId: String): Result<Unit> = Result.success(Unit)

    companion object {
        const val DRIVER_ID = "selfhosted"
    }
}
