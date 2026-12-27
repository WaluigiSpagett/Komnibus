package app.komnibus.source.local

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.documentfile.provider.DocumentFile
import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.EntryType
import app.komnibus.core.model.PublicationStatus
import app.komnibus.source.api.ComicSource
import app.komnibus.source.api.EntryStub
import app.komnibus.source.api.ExtensionPackage
import app.komnibus.source.api.FilterList
import app.komnibus.source.api.ImageStream
import app.komnibus.source.api.PageSource
import app.komnibus.source.api.PagedResult
import app.komnibus.source.api.SourceCapability
import app.komnibus.source.api.SourceDriver
import app.komnibus.source.api.WorkDetails
import app.komnibus.source.api.WorkStub
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class LocalFolderConfig(
    val id: String,
    val displayName: String,
    val treeUriOrPath: String,
    val isSafUri: Boolean,
)

@Singleton
class LocalSourceDriver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
    appScope: CoroutineScope,
) : SourceDriver {

    private val json = Json { ignoreUnknownKeys = true }
    private val foldersKey = stringPreferencesKey("local_folders_json")

    override val driverId: String = DRIVER_ID
    override val displayName: String = "Local Storage (CBZ / CBR / CB7 / PDF)"

    val configuredFolders: StateFlow<List<LocalFolderConfig>> = dataStore.data
        .map { prefs ->
            prefs[foldersKey]?.let { raw ->
                runCatching { json.decodeFromString<List<LocalFolderConfig>>(raw) }.getOrNull()
            } ?: emptyList()
        }
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())

    override val installedSources: StateFlow<List<ComicSource>> = configuredFolders
        .map { folders ->
            if (folders.isEmpty()) {
                // Always expose the app-private local comics folder so users can drop files immediately
                val appLocalDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "comics").apply { mkdirs() }
                listOf(
                    LocalFolderComicSource(
                        context = context,
                        config = LocalFolderConfig(
                            id = "default",
                            displayName = "Local Comics",
                            treeUriOrPath = appLocalDir.absolutePath,
                            isSafUri = false,
                        ),
                    ),
                )
            } else {
                folders.map { LocalFolderComicSource(context, it) }
            }
        }
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())

    override val availableExtensions: StateFlow<List<ExtensionPackage>> = MutableStateFlow(emptyList())

    suspend fun addSafFolder(treeUri: Uri, label: String?) {
        val id = treeUri.toString().sha1Short()
        val display = label?.takeIf { it.isNotBlank() }
            ?: DocumentFile.fromTreeUri(context, treeUri)?.name
            ?: "Local Folder"
        val config = LocalFolderConfig(
            id = id,
            displayName = display,
            treeUriOrPath = treeUri.toString(),
            isSafUri = true,
        )
        dataStore.edit { prefs ->
            val current = prefs[foldersKey]
                ?.let { runCatching { json.decodeFromString<List<LocalFolderConfig>>(it) }.getOrNull() }
                ?: emptyList()
            val updated = (current.filterNot { it.treeUriOrPath == config.treeUriOrPath } + config)
            prefs[foldersKey] = json.encodeToString(updated)
        }
    }

    suspend fun removeFolder(folderId: String) {
        dataStore.edit { prefs ->
            val current = prefs[foldersKey]
                ?.let { runCatching { json.decodeFromString<List<LocalFolderConfig>>(it) }.getOrNull() }
                ?: emptyList()
            prefs[foldersKey] = json.encodeToString(current.filterNot { it.id == folderId })
        }
    }

    override suspend fun refreshRepos() = Unit
    override suspend fun installExtension(pkg: ExtensionPackage): Result<Unit> = Result.success(Unit)
    override suspend fun uninstallExtension(extensionId: String): Result<Unit> = Result.success(Unit)

    companion object {
        const val DRIVER_ID = "local"
    }
}

class LocalFolderComicSource(
    private val context: Context,
    private val config: LocalFolderConfig,
) : ComicSource {

    override val id: String = "${LocalSourceDriver.DRIVER_ID}:${config.id}"
    override val driverId: String = LocalSourceDriver.DRIVER_ID
    override val name: String = config.displayName
    override val language: String = "all"
    override val formatHints: Set<ComicFormat> = setOf(
        ComicFormat.WESTERN_COMIC,
        ComicFormat.MANGA,
        ComicFormat.WEBTOON,
    )
    override val capabilities: Set<SourceCapability> = setOf(
        SourceCapability.SEARCH,
        SourceCapability.POPULAR,
        SourceCapability.LATEST,
        SourceCapability.SERIES_METADATA,
        SourceCapability.OFFLINE_LOCAL,
    )

    override suspend fun getPopular(page: Int): PagedResult<WorkStub> = listWorks(query = null, page = page)
    override suspend fun getLatest(page: Int): PagedResult<WorkStub> = listWorks(query = null, page = page)
    override suspend fun search(query: String, filters: FilterList, page: Int): PagedResult<WorkStub> =
        listWorks(query = query, page = page)

    private suspend fun listWorks(query: String?, page: Int): PagedResult<WorkStub> = withContext(Dispatchers.IO) {
        if (page > 1) return@withContext PagedResult(emptyList(), false)

        val works = if (config.isSafUri) {
            listSafWorks()
        } else {
            listFileSystemWorks()
        }

        val filtered = if (query.isNullOrBlank()) {
            works
        } else {
            val needle = query.trim().lowercase()
            works.filter { it.title.lowercase().contains(needle) }
        }
        PagedResult(items = filtered.sortedWith(compareBy(NaturalOrderComparator) { it.title }), hasNextPage = false)
    }

    private fun listFileSystemWorks(): List<WorkStub> {
        val root = File(config.treeUriOrPath)
        if (!root.exists() || !root.isDirectory) return emptyList()

        val children = root.listFiles()?.filterNot { it.name.startsWith(".") } ?: return emptyList()
        return children.mapNotNull { file ->
            when {
                file.isDirectory -> {
                    val firstArchive = file.listFiles()
                        ?.filter { it.isFile && LocalFileRules.isSupportedArchive(it.name) }
                        ?.sortedWith(compareBy(NaturalOrderComparator) { it.name })
                        ?.firstOrNull()
                    val meta = firstArchive?.let(::readComicInfoForArchive)
                    WorkStub(
                        sourceId = id,
                        sourceKey = "fs:${file.absolutePath}",
                        title = meta?.series ?: file.name,
                        coverUrl = firstArchive?.let(::extractCachedCoverUri),
                        formatHint = meta?.formatHint ?: ComicFormat.WESTERN_COMIC,
                    )
                }
                LocalFileRules.isSupportedArchive(file.name) -> {
                    val meta = readComicInfoForArchive(file)
                    WorkStub(
                        sourceId = id,
                        sourceKey = "fs:${file.absolutePath}",
                        title = meta?.series ?: meta?.title ?: file.nameWithoutExtension,
                        coverUrl = extractCachedCoverUri(file),
                        formatHint = meta?.formatHint ?: ComicFormat.WESTERN_COMIC,
                    )
                }
                else -> null
            }
        }
    }

    private fun listSafWorks(): List<WorkStub> = runCatching {
        val root = DocumentFile.fromTreeUri(context, Uri.parse(config.treeUriOrPath)) ?: return emptyList()
        root.listFiles().mapNotNull { doc ->
            val name = doc.name ?: return@mapNotNull null
            if (name.startsWith(".")) return@mapNotNull null
            when {
                doc.isDirectory -> WorkStub(
                    sourceId = id,
                    sourceKey = "saf-dir:${doc.name}",
                    title = name,
                )
                LocalFileRules.isSupportedArchive(name) -> WorkStub(
                    sourceId = id,
                    sourceKey = "saf:${doc.uri}",
                    title = name.substringBeforeLast('.'),
                )
                else -> null
            }
        }
    }.getOrDefault(emptyList())

    override suspend fun getWorkDetails(workKey: String): WorkDetails = withContext(Dispatchers.IO) {
        val entries = getEntries(workKey)
        val firstArchive = entries.firstOrNull()?.sourceKey?.let { resolveLocalFile(it) }
        val meta = firstArchive?.let(::readComicInfoForArchive)
        val coverUri = firstArchive?.let(::extractCachedCoverUri)

        val fallbackTitle = workKey
            .removePrefix("saf-dir:")
            .removePrefix("fs:")
            .removePrefix("saf:")
            .substringAfterLast('/')
            .substringAfterLast("%2F")
            .substringBeforeLast('.')

        WorkDetails(
            sourceId = id,
            sourceKey = workKey,
            title = meta?.series ?: meta?.title ?: fallbackTitle,
            coverUrl = coverUri,
            summary = meta?.summary,
            publisher = meta?.publisher,
            startYear = meta?.year,
            authors = meta?.writers ?: emptyList(),
            artists = meta?.artists ?: emptyList(),
            characters = meta?.characters ?: emptyList(),
            genres = meta?.genres ?: emptyList(),
            status = PublicationStatus.UNKNOWN,
            formatHint = meta?.formatHint ?: ComicFormat.WESTERN_COMIC,
        )
    }

    private fun readComicInfoForArchive(archiveFile: File): ComicInfoMetadata? = when (archiveFile.extension.lowercase()) {
        "cbz", "zip" -> CbzArchiveReader.readComicInfo(archiveFile)
        "cbr", "rar" -> CbrArchiveReader.readComicInfo(archiveFile)
        "cb7", "7z" -> Cb7ArchiveReader.readComicInfo(archiveFile)
        else -> null
    }

    private fun extractCachedCoverUri(archiveFile: File): String? = runCatching {
        val extLower = archiveFile.extension.lowercase()
        val firstPage = when (extLower) {
            "cbz", "zip" -> CbzArchiveReader.listPages(archiveFile).firstOrNull()
            "cbr", "rar" -> CbrArchiveReader.listPages(archiveFile).firstOrNull()
            "cb7", "7z" -> Cb7ArchiveReader.listPages(archiveFile).firstOrNull()
            else -> null
        } ?: return null
        val entryPath = firstPage.archiveEntryPath ?: return null
        val inner = entryPath.substringAfter("::")
        val entryName = inner.removePrefix("cbr:").removePrefix("cb7:")
        val ext = entryName.substringAfterLast('.', "jpg").lowercase()
            .takeIf { it in setOf("jpg", "jpeg", "png", "webp", "avif", "gif") } ?: "jpg"
        val coverDir = File(context.cacheDir, "local_covers").apply { mkdirs() }
        val coverFile = File(coverDir, "${archiveFile.absolutePath.sha1Short()}_${archiveFile.lastModified()}.$ext")
        if (!coverFile.exists() || coverFile.length() == 0L) {
            val tmpFile = File(coverDir, "${coverFile.name}.tmp")
            val stream = when (extLower) {
                "cbz", "zip" -> CbzArchiveReader.openPageStream(archiveFile, entryName)
                "cbr", "rar" -> CbrArchiveReader.openPageStream(archiveFile, entryName)
                "cb7", "7z" -> Cb7ArchiveReader.openPageStream(archiveFile, entryName)
                else -> return null
            }
            stream.use { img ->
                tmpFile.outputStream().use { out -> img.stream.copyTo(out) }
            }
            if (!tmpFile.renameTo(coverFile)) {
                tmpFile.copyTo(coverFile, overwrite = true)
                tmpFile.delete()
            }
        }
        Uri.fromFile(coverFile).toString()
    }.getOrNull()

    override suspend fun getEntries(workKey: String): List<EntryStub> = withContext(Dispatchers.IO) {
        if (workKey.startsWith("fs:")) {
            val target = resolveAuthorizedFsFile(workKey.removePrefix("fs:")) ?: return@withContext emptyList()
            if (!target.exists()) return@withContext emptyList()

            if (target.isFile && LocalFileRules.isSupportedArchive(target.name)) {
                return@withContext listOf(
                    EntryStub(
                        sourceKey = "fs:${target.absolutePath}",
                        title = target.nameWithoutExtension,
                        number = LocalFileRules.extractIssueNumber(target.name),
                        type = EntryType.ISSUE,
                        publishedAtEpochMs = target.lastModified(),
                    ),
                )
            }

            val children = target.listFiles()?.filterNot { it.name.startsWith(".") } ?: return@withContext emptyList()
            val archives = children.filter { it.isFile && LocalFileRules.isSupportedArchive(it.name) }
            if (archives.isNotEmpty()) {
                return@withContext archives
                    .sortedWith(compareBy(NaturalOrderComparator) { it.name })
                    .map { archive ->
                        EntryStub(
                            sourceKey = "fs:${archive.absolutePath}",
                            title = archive.nameWithoutExtension,
                            number = LocalFileRules.extractIssueNumber(archive.name),
                            type = EntryType.ISSUE,
                            publishedAtEpochMs = archive.lastModified(),
                        )
                    }
            }

            val looseImages = children.filter { it.isFile && LocalFileRules.isSupportedImage(it.name) }
            if (looseImages.isNotEmpty()) {
                return@withContext listOf(
                    EntryStub(
                        sourceKey = "fs-dir:${target.absolutePath}",
                        title = target.name,
                        number = 1f,
                        type = EntryType.ISSUE,
                        publishedAtEpochMs = target.lastModified(),
                    ),
                )
            }
            emptyList()
        } else if (workKey.startsWith("saf-dir:")) {
            val dirName = workKey.removePrefix("saf-dir:")
            runCatching {
                val root = DocumentFile.fromTreeUri(context, Uri.parse(config.treeUriOrPath)) ?: return@withContext emptyList()
                val subDir = root.findFile(dirName)?.takeIf { it.isDirectory } ?: return@withContext emptyList()
                subDir.listFiles()
                    .filter { !it.isDirectory && LocalFileRules.isSupportedArchive(it.name.orEmpty()) }
                    .sortedWith(compareBy(NaturalOrderComparator) { it.name.orEmpty() })
                    .map { child ->
                        val childName = child.name.orEmpty()
                        EntryStub(
                            sourceKey = "saf:${child.uri}",
                            title = childName.substringBeforeLast('.'),
                            number = LocalFileRules.extractIssueNumber(childName),
                            type = EntryType.ISSUE,
                            publishedAtEpochMs = child.lastModified(),
                        )
                    }
            }.getOrDefault(emptyList())
        } else {
            runCatching {
                val uri = Uri.parse(workKey.removePrefix("saf:"))
                val doc = DocumentFile.fromSingleUri(context, uri) ?: return@withContext emptyList()
                val name = doc.name ?: "Issue"
                listOf(
                    EntryStub(
                        sourceKey = "saf:$uri",
                        title = name.substringBeforeLast('.'),
                        number = LocalFileRules.extractIssueNumber(name),
                        type = EntryType.ISSUE,
                        publishedAtEpochMs = doc.lastModified(),
                    ),
                )
            }.getOrDefault(emptyList())
        }
    }

    override suspend fun getPageList(entryKey: String): List<PageSource> = withContext(Dispatchers.IO) {
        if (entryKey.startsWith("fs-dir:")) {
            val dir = resolveAuthorizedFsFile(entryKey.removePrefix("fs-dir:")) ?: return@withContext emptyList()
            val images = dir.listFiles()
                ?.filter { it.isFile && LocalFileRules.isSupportedImage(it.name) }
                ?.sortedWith(compareBy(NaturalOrderComparator) { it.name })
                ?: emptyList()
            return@withContext images.mapIndexed { idx, img ->
                PageSource(index = idx, archiveEntryPath = "file::${img.absolutePath}")
            }
        }

        val archiveFile = resolveLocalFile(entryKey) ?: return@withContext emptyList()
        runCatching {
            when (archiveFile.extension.lowercase()) {
                "cbz", "zip" -> CbzArchiveReader.listPages(archiveFile)
                "cbr", "rar" -> CbrArchiveReader.listPages(archiveFile)
                "cb7", "7z" -> Cb7ArchiveReader.listPages(archiveFile)
                "pdf" -> PdfPageStreamProvider.listPages(archiveFile)
                else -> emptyList()
            }
        }.getOrElse { err ->
            throw IllegalStateException("Could not open archive '${archiveFile.name}' (corrupt, password-protected, or unsupported RAR5): ${err.message}", err)
        }
    }

    override suspend fun fetchPageStream(page: PageSource): ImageStream = withContext(Dispatchers.IO) {
        val spec = page.archiveEntryPath
            ?: throw IllegalArgumentException("Local page missing archiveEntryPath")
        if (spec.startsWith("file::")) {
            val imgFile = resolveAuthorizedFsFile(spec.removePrefix("file::"))
                ?: throw SecurityException("Access denied outside configured local folder")
            return@withContext ImageStream(
                stream = FileInputStream(imgFile),
                mimeType = LocalFileRules.mimeTypeForFileName(imgFile.name),
                contentLength = imgFile.length(),
            )
        }
        val sep = spec.indexOf("::")
        require(sep > 0) { "Malformed archive page locator: $spec" }
        val filePath = spec.substring(0, sep)
        val inner = spec.substring(sep + 2)
        val file = resolveAuthorizedFsFile(filePath)
            ?: throw SecurityException("Access denied outside configured local folder or archive cache")
        when {
            inner.startsWith("pdf:") -> PdfPageStreamProvider.renderPage(file, inner.removePrefix("pdf:").toInt())
            inner.startsWith("cbr:") -> CbrArchiveReader.openPageStream(file, inner.removePrefix("cbr:"))
            inner.startsWith("cb7:") -> Cb7ArchiveReader.openPageStream(file, inner.removePrefix("cb7:"))
            else -> CbzArchiveReader.openPageStream(file, inner)
        }
    }

    private fun resolveAuthorizedFsFile(rawPath: String): File? = runCatching {
        val candidate = File(rawPath).canonicalFile
        val safCacheRoot = File(context.cacheDir, "saf_archives").canonicalFile
        if (candidate.path.startsWith(safCacheRoot.path + File.separator)) return candidate
        if (!config.isSafUri) {
            val folderRoot = File(config.treeUriOrPath).canonicalFile
            if (candidate == folderRoot || candidate.path.startsWith(folderRoot.path + File.separator)) {
                return candidate
            }
        }
        null
    }.getOrNull()

    /**
     * Resolves filesystem paths directly or stages SAF document URIs atomically into an app-local cache file
     * so random-access ZipFile and PdfRenderer run at full native speed.
     */
    private fun resolveLocalFile(entryKey: String): File? {
        if (entryKey.startsWith("fs:")) return resolveAuthorizedFsFile(entryKey.removePrefix("fs:"))
        if (!entryKey.startsWith("saf:")) return null

        return runCatching {
            val uri = Uri.parse(entryKey.removePrefix("saf:"))
            if (uri.scheme != "content") return@runCatching null
            val doc = DocumentFile.fromSingleUri(context, uri)
            val rawExt = doc?.name?.substringAfterLast('.', "cbz")?.lowercase() ?: "cbz"
            val ext = if (rawExt in setOf("cbz", "zip", "cbr", "rar", "cb7", "7z", "pdf")) rawExt else "cbz"
            val lastMod = doc?.lastModified() ?: 0L
            val cacheDir = File(context.cacheDir, "saf_archives").apply { mkdirs() }
            val cached = File(cacheDir, "${uri.toString().sha1Short()}_$lastMod.$ext")
            if (!cached.exists() || cached.length() == 0L) {
                val tmp = File(cacheDir, "${cached.name}.tmp.${System.nanoTime()}")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().use { output -> input.copyTo(output) }
                } ?: return null
                if (!tmp.renameTo(cached)) {
                    tmp.copyTo(cached, overwrite = true)
                    tmp.delete()
                }
                pruneSafCacheDir(cacheDir, maxBytes = 300L * 1024L * 1024L, preserve = cached)
            } else {
                cached.setLastModified(System.currentTimeMillis())
            }
            cached
        }.getOrNull()
    }

    private fun pruneSafCacheDir(dir: File, maxBytes: Long, preserve: File) {
        val files = dir.listFiles()?.filter { it.isFile && !it.name.contains(".tmp") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        for (old in files.sortedBy { it.lastModified() }) {
            if (total <= maxBytes) break
            if (old.absolutePath == preserve.absolutePath) continue
            val len = old.length()
            if (old.delete()) total -= len
        }
    }
}

private fun String.sha1Short(): String {
    val digest = MessageDigest.getInstance("SHA-1").digest(toByteArray())
    return digest.take(6).joinToString("") { "%02x".format(it) }
}
