package app.komibus.source.local

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.documentfile.provider.DocumentFile
import app.komibus.core.model.ComicFormat
import app.komibus.core.model.EntryType
import app.komibus.core.model.PublicationStatus
import app.komibus.source.api.ComicSource
import app.komibus.source.api.EntryStub
import app.komibus.source.api.ExtensionPackage
import app.komibus.source.api.FilterList
import app.komibus.source.api.ImageStream
import app.komibus.source.api.PageSource
import app.komibus.source.api.PagedResult
import app.komibus.source.api.SourceCapability
import app.komibus.source.api.SourceDriver
import app.komibus.source.api.WorkDetails
import app.komibus.source.api.WorkStub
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

    private fun listSafWorks(): List<WorkStub> {
        val root = DocumentFile.fromTreeUri(context, Uri.parse(config.treeUriOrPath)) ?: return emptyList()
        return root.listFiles().mapNotNull { doc ->
            val name = doc.name ?: return@mapNotNull null
            if (name.startsWith(".")) return@mapNotNull null
            when {
                doc.isDirectory -> WorkStub(
                    sourceId = id,
                    sourceKey = "saf:${doc.uri}",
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
    }

    override suspend fun getWorkDetails(workKey: String): WorkDetails = withContext(Dispatchers.IO) {
        val entries = getEntries(workKey)
        val firstArchive = entries.firstOrNull()?.sourceKey?.let { resolveLocalFile(it) }
        val meta = firstArchive?.let(::readComicInfoForArchive)
        val coverUri = firstArchive?.let(::extractCachedCoverUri)

        val fallbackTitle = workKey.removePrefix("fs:").removePrefix("saf:")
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
        val coverDir = File(context.cacheDir, "local_covers").apply { mkdirs() }
        val coverFile = File(coverDir, "${archiveFile.absolutePath.sha1Short()}.$ext")
        if (!coverFile.exists() || coverFile.length() == 0L) {
            val stream = when (extLower) {
                "cbz", "zip" -> CbzArchiveReader.openPageStream(archiveFile, entryName)
                "cbr", "rar" -> CbrArchiveReader.openPageStream(archiveFile, entryName)
                "cb7", "7z" -> Cb7ArchiveReader.openPageStream(archiveFile, entryName)
                else -> return null
            }
            stream.use { img ->
                coverFile.outputStream().use { out -> img.stream.copyTo(out) }
            }
        }
        Uri.fromFile(coverFile).toString()
    }.getOrNull()

    override suspend fun getEntries(workKey: String): List<EntryStub> = withContext(Dispatchers.IO) {
        if (workKey.startsWith("fs:")) {
            val target = File(workKey.removePrefix("fs:"))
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
        } else {
            val uri = Uri.parse(workKey.removePrefix("saf:"))
            val doc = DocumentFile.fromSingleUri(context, uri)
                ?: DocumentFile.fromTreeUri(context, uri)
                ?: return@withContext emptyList()
            val name = doc.name ?: "Issue"
            if (!doc.isDirectory) {
                listOf(
                    EntryStub(
                        sourceKey = "saf:$uri",
                        title = name.substringBeforeLast('.'),
                        number = LocalFileRules.extractIssueNumber(name),
                        type = EntryType.ISSUE,
                        publishedAtEpochMs = doc.lastModified(),
                    ),
                )
            } else {
                doc.listFiles()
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
            }
        }
    }

    override suspend fun getPageList(entryKey: String): List<PageSource> = withContext(Dispatchers.IO) {
        if (entryKey.startsWith("fs-dir:")) {
            val dir = File(entryKey.removePrefix("fs-dir:"))
            val images = dir.listFiles()
                ?.filter { it.isFile && LocalFileRules.isSupportedImage(it.name) }
                ?.sortedWith(compareBy(NaturalOrderComparator) { it.name })
                ?: emptyList()
            return@withContext images.mapIndexed { idx, img ->
                PageSource(index = idx, archiveEntryPath = "file::${img.absolutePath}")
            }
        }

        val archiveFile = resolveLocalFile(entryKey) ?: return@withContext emptyList()
        when (archiveFile.extension.lowercase()) {
            "cbz", "zip" -> CbzArchiveReader.listPages(archiveFile)
            "cbr", "rar" -> CbrArchiveReader.listPages(archiveFile)
            "cb7", "7z" -> Cb7ArchiveReader.listPages(archiveFile)
            "pdf" -> PdfPageStreamProvider.listPages(archiveFile)
            else -> emptyList()
        }
    }

    override suspend fun fetchPageStream(page: PageSource): ImageStream = withContext(Dispatchers.IO) {
        val spec = page.archiveEntryPath
            ?: throw IllegalArgumentException("Local page missing archiveEntryPath")
        if (spec.startsWith("file::")) {
            val imgFile = File(spec.removePrefix("file::"))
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
        val file = File(filePath)
        when {
            inner.startsWith("pdf:") -> PdfPageStreamProvider.renderPage(file, inner.removePrefix("pdf:").toInt())
            inner.startsWith("cbr:") -> CbrArchiveReader.openPageStream(file, inner.removePrefix("cbr:"))
            inner.startsWith("cb7:") -> Cb7ArchiveReader.openPageStream(file, inner.removePrefix("cb7:"))
            else -> CbzArchiveReader.openPageStream(file, inner)
        }
    }

    /**
     * Resolves filesystem paths directly or stages SAF document URIs into an app-local cache file
     * so random-access ZipFile and PdfRenderer run at full native speed.
     */
    private fun resolveLocalFile(entryKey: String): File? {
        if (entryKey.startsWith("fs:")) return File(entryKey.removePrefix("fs:"))
        if (!entryKey.startsWith("saf:")) return null

        val uri = Uri.parse(entryKey.removePrefix("saf:"))
        val doc = DocumentFile.fromSingleUri(context, uri)
        val ext = doc?.name?.substringAfterLast('.', "cbz")?.lowercase() ?: "cbz"
        val cacheDir = File(context.cacheDir, "saf_archives").apply { mkdirs() }
        val cached = File(cacheDir, "${uri.toString().sha1Short()}.$ext")
        if (!cached.exists() || cached.length() == 0L) {
            context.contentResolver.openInputStream(uri)?.use { input ->
                cached.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
        }
        return cached
    }
}

private fun String.sha1Short(): String {
    val digest = MessageDigest.getInstance("SHA-1").digest(toByteArray())
    return digest.take(6).joinToString("") { "%02x".format(it) }
}
