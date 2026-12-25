package app.komnibus.source.mihon

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import app.komnibus.core.database.dao.SubscribedRepoDao
import app.komnibus.core.model.RepoKind
import app.komnibus.source.api.ComicSource
import app.komnibus.source.api.ExtensionPackage
import app.komnibus.source.api.SourceDriver
import dagger.hilt.android.qualifiers.ApplicationContext
import dalvik.system.PathClassLoader
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.SourceFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import okhttp3.OkHttpClient
import okhttp3.Request
import uy.kohesive.injekt.Injekt
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class UntrustedMihonApk(
    val packageName: String,
    val label: String,
    val versionName: String,
    val signatureSha256: String,
)

/**
 * Clean-room Mihon/Tachiyomi APK compatibility driver.
 * - Discovers installed extension APKs with `tachiyomi.extension` manifest metadata
 * - Enforces explicit SHA-256 certificate trust before loading any DEX code via PathClassLoader
 * - Fetches available extension catalogs from user-added `MIHON_EXTENSIONS` repos
 */
@Singleton
class MihonSourceDriver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val dataStore: DataStore<Preferences>,
    private val repoDao: SubscribedRepoDao,
    private val appScope: CoroutineScope,
) : SourceDriver {

    override val driverId: String = DRIVER_ID
    override val displayName: String = "Mihon / Tachiyomi APK Extensions"

    private val trustedKey = stringSetPreferencesKey("mihon_trusted_signatures")

    private val _installedSources = MutableStateFlow<List<ComicSource>>(emptyList())
    override val installedSources: StateFlow<List<ComicSource>> = _installedSources.asStateFlow()

    private val _availableExtensions = MutableStateFlow<List<ExtensionPackage>>(emptyList())
    override val availableExtensions: StateFlow<List<ExtensionPackage>> = _availableExtensions.asStateFlow()

    private val _untrustedApks = MutableStateFlow<List<UntrustedMihonApk>>(emptyList())
    val untrustedApks: StateFlow<List<UntrustedMihonApk>> = _untrustedApks.asStateFlow()

    private val _lastRepoError = MutableStateFlow<String?>(null)
    val lastRepoError: StateFlow<String?> = _lastRepoError.asStateFlow()

    private val sourceIdToPackageName = ConcurrentHashMap<String, String>()

    init {
        Injekt.register(NetworkHelper::class.java, NetworkHelper(okHttpClient))
        Injekt.register(
            Json::class.java,
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
                isLenient = true
            },
        )
        @OptIn(ExperimentalSerializationApi::class)
        Injekt.register(ProtoBuf::class.java, ProtoBuf { })
        (context.applicationContext as? Application)?.let {
            Injekt.register(Application::class.java, it)
        }
        Injekt.register(Context::class.java, context.applicationContext)
        appScope.launch {
            scanInstalledApks()
            refreshRepos()
        }
    }

    suspend fun scanInstalledApks() = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val flags = PackageManager.PackageInfoFlags.of(
            (PackageManager.GET_CONFIGURATIONS or PackageManager.GET_META_DATA or PackageManager.GET_SIGNING_CERTIFICATES).toLong(),
        )
        val trustedSignatures = dataStore.data.first()[trustedKey] ?: emptySet()
        val loadedSources = mutableListOf<ComicSource>()
        val untrusted = mutableListOf<UntrustedMihonApk>()

        val packages = runCatching { pm.getInstalledPackages(flags) }.getOrDefault(emptyList())
        for (pkgInfo in packages) {
            val appInfo = pkgInfo.applicationInfo ?: continue
            val meta = appInfo.metaData ?: continue
            val extClasses = meta.getString(META_EXTENSION_CLASS)?.takeIf { it.isNotBlank() } ?: continue

            val sigHash = pkgInfo.primarySignatureSha256() ?: continue
            val trustToken = "${pkgInfo.packageName}:$sigHash"
            if (trustToken !in trustedSignatures) {
                untrusted += UntrustedMihonApk(
                    packageName = pkgInfo.packageName,
                    label = pm.getApplicationLabel(appInfo).toString(),
                    versionName = pkgInfo.versionName ?: "1.0",
                    signatureSha256 = sigHash,
                )
                continue
            }

            loadedSources += loadTrustedApkSources(pkgInfo, extClasses)
        }

        _untrustedApks.value = untrusted.sortedBy { it.label.lowercase() }
        _installedSources.value = loadedSources
            .distinctBy { it.id }
            .sortedWith(
                compareBy<ComicSource>(
                    {
                        when {
                            it.language.equals("en", ignoreCase = true) -> 0
                            it.language.equals("all", ignoreCase = true) -> 1
                            else -> 2
                        }
                    },
                    { it.name.lowercase() },
                ),
            )
    }

    suspend fun trustApk(packageName: String, signatureSha256: String) {
        dataStore.edit { prefs ->
            val current = prefs[trustedKey] ?: emptySet()
            prefs[trustedKey] = current + "$packageName:$signatureSha256"
        }
        scanInstalledApks()
    }

    fun getPackageNameForSource(sourceId: String): String? = sourceIdToPackageName[sourceId]

    suspend fun revokeTrustForPackage(packageName: String) {
        dataStore.edit { prefs ->
            val current = prefs[trustedKey] ?: emptySet()
            prefs[trustedKey] = current.filterNot { it.startsWith("$packageName:") }.toSet()
        }
        scanInstalledApks()
    }

    suspend fun revokeTrustForSource(sourceId: String): Boolean {
        val pkg = sourceIdToPackageName[sourceId] ?: return false
        revokeTrustForPackage(pkg)
        return true
    }

    suspend fun uninstallSourceApk(sourceId: String): Result<Unit> {
        val pkg = sourceIdToPackageName[sourceId]
            ?: return Result.failure(IllegalStateException("Extension package not found for source."))
        revokeTrustForPackage(pkg)
        return uninstallExtension(pkg)
    }

    override suspend fun refreshRepos() = withContext(Dispatchers.IO) {
        val repos = repoDao.observeByKind(RepoKind.MIHON_EXTENSIONS).first().filter { it.enabled }
        val allPackages = mutableListOf<ExtensionPackage>()
        var firstError: String? = null
        for (repo in repos) {
            val candidates = MihonRepoIndexParser.candidateJsonIndexUrls(repo.indexUrl)
            var loadedForRepo = false
            var repoLastError: String? = null
            for (url in candidates) {
                val parsed = runCatching {
                    val req = Request.Builder().url(url).build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        check(resp.isSuccessful) { "HTTP ${resp.code} from $url" }
                        val body = resp.body?.string().orEmpty()
                        MihonRepoIndexParser.parse(body, url)
                    }
                }
                if (parsed.isSuccess) {
                    allPackages += parsed.getOrThrow()
                    loadedForRepo = true
                    break
                } else {
                    repoLastError = parsed.exceptionOrNull()?.message
                }
            }
            if (!loadedForRepo && firstError == null) {
                firstError = "Failed to load ${repo.name}: ${repoLastError ?: "unreachable"}"
            }
        }
        _lastRepoError.value = firstError
        _availableExtensions.value = allPackages
            .distinctBy { it.id }
            .sortedBy { it.name.lowercase() }
    }

    override suspend fun installExtension(pkg: ExtensionPackage): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val apkDir = File(context.cacheDir, "mihon_apks").apply { mkdirs() }
            val safeName = pkg.id.replace(Regex("[^a-zA-Z0-9._-]"), "_") + ".apk"
            val apkFile = File(apkDir, safeName)

            val req = Request.Builder().url(pkg.downloadUrl).build()
            okHttpClient.newCall(req).execute().use { resp ->
                check(resp.isSuccessful) { "APK download failed: HTTP ${resp.code}" }
                val bodyStream = resp.body?.byteStream() ?: error("Empty APK response body")
                apkFile.outputStream().use { out -> bodyStream.copyTo(out) }
            }

            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile,
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
        }
    }

    override suspend fun uninstallExtension(extensionId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val uninstallIntent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.parse("package:$extensionId")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(uninstallIntent)
        }
    }

    private fun loadTrustedApkSources(pkgInfo: PackageInfo, rawClasses: String): List<ComicSource> {
        val appInfo = pkgInfo.applicationInfo ?: return emptyList()
        val classLoader = PathClassLoader(appInfo.sourceDir, appInfo.nativeLibraryDir, context.classLoader)
        return rawClasses.split(';').map { it.trim() }.filter { it.isNotEmpty() }.flatMap { rawClassName ->
            val fullClassName = if (rawClassName.startsWith(".")) {
                pkgInfo.packageName + rawClassName
            } else {
                rawClassName
            }
            runCatching {
                val clazz = Class.forName(fullClassName, false, classLoader)
                val loaded = when (val instance = clazz.getDeclaredConstructor().newInstance()) {
                    is CatalogueSource -> listOf(MihonComicSourceAdapter(instance, okHttpClient))
                    is SourceFactory -> instance.createSources()
                        .filterIsInstance<CatalogueSource>()
                        .map { MihonComicSourceAdapter(it, okHttpClient) }
                    else -> emptyList()
                }
                loaded.forEach { adapter -> sourceIdToPackageName[adapter.id] = pkgInfo.packageName }
                loaded
            }.onFailure { err ->
                Log.e("MihonSourceDriver", "Failed to load extension ${pkgInfo.packageName} ($fullClassName)", err)
                _lastRepoError.value = "Extension ${pkgInfo.packageName} failed to load: ${err.javaClass.simpleName}: ${err.message}"
            }.getOrDefault(emptyList())
        }
    }

    private fun PackageInfo.primarySignatureSha256(): String? {
        val info = signingInfo ?: return null
        val signers = if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        val certs = signers?.map { it.toByteArray() }?.takeIf { it.isNotEmpty() } ?: return null
        val digest = MessageDigest.getInstance("SHA-256")
        certs.map { bytes ->
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        }.sorted().forEach { hex -> digest.update(hex.toByteArray(Charsets.UTF_8)) }
        return if (certs.size == 1) {
            MessageDigest.getInstance("SHA-256").digest(certs.first()).joinToString("") { "%02x".format(it) }
        } else {
            digest.digest().joinToString("") { "%02x".format(it) }
        }
    }

    companion object {
        const val DRIVER_ID = "mihon-apk"
        private const val META_EXTENSION_CLASS = "tachiyomi.extension.class"
    }
}
