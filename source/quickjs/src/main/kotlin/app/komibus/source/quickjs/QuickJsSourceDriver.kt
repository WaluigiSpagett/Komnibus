package app.komibus.source.quickjs

import android.content.Context
import app.komibus.core.database.dao.SubscribedRepoDao
import app.komibus.core.model.RepoKind
import app.komibus.source.api.ComicSource
import app.komibus.source.api.ExtensionPackage
import app.komibus.source.api.SourceDriver
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sandboxed QuickJS plugin driver.
 * Installs and updates `.js` plugins atomically into app-private storage with zero APK install prompts.
 */
@Singleton
class QuickJsSourceDriver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val repoDao: SubscribedRepoDao,
    private val appScope: CoroutineScope,
) : SourceDriver {

    private val json = Json { ignoreUnknownKeys = true }
    private val pluginsDir: File by lazy { File(context.filesDir, "quickjs_plugins").apply { mkdirs() } }

    override val driverId: String = DRIVER_ID
    override val displayName: String = "QuickJS Sandboxed Plugins"

    private val _installedSources = MutableStateFlow<List<ComicSource>>(emptyList())
    override val installedSources: StateFlow<List<ComicSource>> = _installedSources.asStateFlow()

    private val _availableExtensions = MutableStateFlow<List<ExtensionPackage>>(emptyList())
    override val availableExtensions: StateFlow<List<ExtensionPackage>> = _availableExtensions.asStateFlow()

    init {
        appScope.launch { reloadInstalledPlugins() }
    }

    suspend fun reloadInstalledPlugins() = withContext(Dispatchers.IO) {
        val loaded = mutableListOf<ComicSource>()
        val files = pluginsDir.listFiles { file -> file.isFile && file.extension == "js" } ?: emptyArray()
        for (file in files.sortedBy { it.name }) {
            runCatching {
                val script = file.readText()
                val manifest = QuickJsComicSource.inspectManifest(script)
                loaded += QuickJsComicSource(
                    manifest = manifest,
                    scriptSource = script,
                    okHttpClient = okHttpClient,
                )
            }
        }
        _installedSources.value = loaded
    }

    override suspend fun refreshRepos() = withContext(Dispatchers.IO) {
        val repos = repoDao.observeByKind(RepoKind.QUICKJS_EXTENSIONS).first().filter { it.enabled }
        val discovered = mutableListOf<ExtensionPackage>()
        for (repo in repos) {
            runCatching {
                val req = Request.Builder().url(repo.indexUrl).build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val raw = resp.body?.string().orEmpty()
                        val index = json.decodeFromString<QuickJsRepoIndexDto>(raw)
                        val base = repo.indexUrl.substringBeforeLast('/', repo.indexUrl)
                        discovered += index.plugins.map { entry ->
                            val resolvedScriptUrl = if (entry.scriptUrl.startsWith("http://") || entry.scriptUrl.startsWith("https://")) {
                                entry.scriptUrl
                            } else {
                                "$base/${entry.scriptUrl.trimStart('/')}"
                            }
                            ExtensionPackage(
                                id = entry.id,
                                driverId = DRIVER_ID,
                                name = entry.name,
                                versionName = entry.versionName,
                                versionCode = entry.versionCode,
                                languages = entry.languages,
                                downloadUrl = resolvedScriptUrl,
                                iconUrl = entry.iconUrl,
                                signatureHash = entry.sha256,
                                isTrusted = true,
                            )
                        }
                    }
                }
            }
        }
        _availableExtensions.value = discovered.sortedBy { it.name.lowercase() }
    }

    override suspend fun installExtension(pkg: ExtensionPackage): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(pkg.downloadUrl).build()
            val script = okHttpClient.newCall(req).execute().use { resp ->
                check(resp.isSuccessful) { "Download failed: HTTP ${resp.code}" }
                resp.body?.string().orEmpty()
            }
            require(script.isNotBlank()) { "Empty plugin script." }

            // Optional SHA-256 integrity verification when provided by repo manifest
            pkg.signatureHash?.takeIf { it.isNotBlank() }?.let { expected ->
                val actual = MessageDigest.getInstance("SHA-256")
                    .digest(script.toByteArray())
                    .joinToString("") { "%02x".format(it) }
                require(actual.equals(expected, ignoreCase = true)) {
                    "SHA-256 checksum mismatch for plugin '${pkg.id}'"
                }
            }

            // Validate manifest inside sandbox before saving to disk
            val manifest = QuickJsComicSource.inspectManifest(script)
            val safeFileName = manifest.id.replace(Regex("[^a-zA-Z0-9._-]"), "_") + ".js"
            File(pluginsDir, safeFileName).writeText(script)
            reloadInstalledPlugins()
        }
    }

    override suspend fun uninstallExtension(extensionId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val safeFileName = extensionId.replace(Regex("[^a-zA-Z0-9._-]"), "_") + ".js"
            File(pluginsDir, safeFileName).delete()
            reloadInstalledPlugins()
        }
    }

    companion object {
        const val DRIVER_ID = "quickjs"
    }
}
