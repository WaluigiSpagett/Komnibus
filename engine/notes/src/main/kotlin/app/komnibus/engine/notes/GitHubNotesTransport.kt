package app.komnibus.engine.notes

import app.komnibus.core.database.dao.NotesDao
import app.komnibus.core.database.entity.NoteRemoteFileShaEntity
import app.komnibus.core.database.entity.toDomain
import app.komnibus.core.database.entity.toEntity
import app.komnibus.core.model.AuthorComicNotesFile
import app.komnibus.core.model.AuthorPartyProgressFile
import app.komnibus.core.model.ComicNotesMeta
import app.komnibus.core.model.ComicReadProgress
import app.komnibus.core.model.NoteReaction
import app.komnibus.core.model.NoteReply
import app.komnibus.core.model.NotesPartyMembership
import app.komnibus.core.model.PageNote
import app.komnibus.core.model.PartyManifest
import app.komnibus.core.model.PartyMemberProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.SecureRandom
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

data class NotesSyncReport(
    val pulledFiles: Int = 0,
    val pushedFiles: Int = 0,
    val notModifiedTree: Boolean = false,
    val totalRemoteNotes: Int = 0,
    val newlyPulledPartnerNotes: List<PageNote> = emptyList(),
    val newlyPulledPartnerReplies: List<NoteReply> = emptyList(),
    val newlyPulledPartnerReactions: List<NoteReaction> = emptyList(),
    val relatedNotesById: Map<String, PageNote> = emptyMap(),
    val partnerProgress: List<AuthorPartyProgressFile> = emptyList(),
    val syncedAtEpochMs: Long = System.currentTimeMillis(),
)

sealed class NotesSyncException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    class AuthError(message: String) : NotesSyncException(message)
    class RepoNotFound(message: String) : NotesSyncException(message)
    class RateLimited(message: String) : NotesSyncException(message)
    class NetworkOffline(message: String, cause: Throwable? = null) : NotesSyncException(message, cause)
    class TokenSafetyViolation(message: String) : NotesSyncException(message)
}

@Serializable
private data class GitHubRepoResponse(
    val default_branch: String = "main",
    val private: Boolean = true,
)

@Serializable
private data class GitHubTreeResponse(
    val sha: String = "",
    val truncated: Boolean = false,
    val tree: List<GitHubTreeEntry> = emptyList(),
)

@Serializable
private data class GitHubTreeEntry(
    val path: String = "",
    val type: String = "",
    val sha: String = "",
)

@Serializable
private data class GitHubContentResponse(
    val sha: String = "",
    val content: String = "",
    val encoding: String = "base64",
)

@Serializable
private data class GitHubPutContentRequest(
    val message: String,
    val content: String,
    val branch: String? = null,
    val sha: String? = null,
)

@Serializable
private data class GitHubPutContentResponse(
    val content: GitHubPutContentFile? = null,
)

@Serializable
private data class GitHubPutContentFile(
    val sha: String = "",
    val path: String = "",
)

/**
 * Pure OkHttp REST client for a single private GitHub repository per Comic Notes Party.
 * - Uses `git/trees/{branch}?recursive=1` with `If-None-Match` ETag (`304 Not Modified` = 0 quota).
 * - Writes ONLY per-author files (`comics/<comicSlug>/author_<authorId>.json`), making Git
 *   merge conflicts impossible even during concurrent offline edits.
 * - Strictly refuses to commit any payload containing a raw GitHub token.
 */
@Singleton
class GitHubNotesTransport @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val notesDao: NotesDao,
) {
    /** Overridable in unit tests so tests never touch the live internet. */
    internal var apiBaseUrl: String = "https://api.github.com"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun verifyAndInitRepo(party: NotesPartyMembership): Result<NotesPartyMembership> =
        withContext(Dispatchers.IO) {
            runCatching {
                val repoResp = getJson<GitHubRepoResponse>(
                    path = "/repos/${party.repoOwner}/${party.repoName}",
                    token = party.githubToken,
                )
                val resolvedBranch = repoResp.default_branch.ifBlank { party.branch.ifBlank { "main" } }
                val activeParty = party.copy(branch = resolvedBranch)

                // Ensure README.md exists so empty brand-new repos get an initial commit cleanly
                if (getContentRawOrNull(activeParty, "README.md") == null) {
                    val readme = buildString {
                        appendLine("# ${activeParty.partyName} — Komnibus Notes Party")
                        appendLine()
                        appendLine("Private shared reading notes repository managed automatically by **Komnibus**.")
                        appendLine("- Per-author files prevent Git merge conflicts.")
                        appendLine("- Never store GitHub tokens or secrets in this repository.")
                    }
                    putFileText(
                        party = activeParty,
                        repoPath = "README.md",
                        text = readme,
                        commitMessage = "Initialize Komnibus Notes Party",
                        existingSha = null,
                    )
                }

                // Initialize or update party/manifest.json with this member
                val existingManifestResult = getContentRawOrNull(activeParty, "party/manifest.json")
                val existingManifest = existingManifestResult?.first?.let { raw ->
                    runCatching { json.decodeFromString<PartyManifest>(raw) }.getOrNull()
                }
                val profile = PartyMemberProfile(
                    rejoinCode = activeParty.rejoinCode,
                    authorId = activeParty.authorId,
                    displayName = activeParty.displayName,
                    pinColorHex = activeParty.pinColorHex,
                    joinedAtEpochMs = activeParty.createdAtEpochMs,
                )
                val updatedMembers = ((existingManifest?.members.orEmpty())
                    .filterNot { it.rejoinCode == profile.rejoinCode || it.authorId == profile.authorId } + profile)
                    .sortedBy { it.joinedAtEpochMs }

                val manifest = PartyManifest(
                    schemaVersion = 1,
                    partyId = existingManifest?.partyId ?: activeParty.partyId,
                    partyName = existingManifest?.partyName?.ifBlank { activeParty.partyName } ?: activeParty.partyName,
                    createdAtEpochMs = existingManifest?.createdAtEpochMs ?: activeParty.createdAtEpochMs,
                    updatedAtEpochMs = System.currentTimeMillis(),
                    sharedSources = if (activeParty.sharedSources.isNotEmpty()) activeParty.sharedSources else existingManifest?.sharedSources.orEmpty(),
                    members = updatedMembers,
                )

                val manifestPayload = json.encodeToString(manifest)
                assertNoTokenLeak(manifestPayload, activeParty.githubToken)
                putFileText(
                    party = activeParty,
                    repoPath = "party/manifest.json",
                    text = manifestPayload,
                    commitMessage = "Update party manifest for ${activeParty.displayName}",
                    existingSha = existingManifestResult?.second,
                )

                // Write per-person rejoin profile (no token ever!)
                upsertMemberRejoinProfile(activeParty, profile).getOrThrow()

                activeParty.copy(
                    partyId = manifest.partyId,
                    partyName = manifest.partyName,
                    sharedSources = manifest.sharedSources,
                )
            }
        }

    suspend fun upsertMemberRejoinProfile(
        party: NotesPartyMembership,
        profile: PartyMemberProfile,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val path = "party/members/${profile.rejoinCode.uppercase()}.json"
            val existing = getContentRawOrNull(party, path)
            val payload = json.encodeToString(profile)
            assertNoTokenLeak(payload, party.githubToken)
            putFileText(
                party = party,
                repoPath = path,
                text = payload,
                commitMessage = "Save rejoin profile ${profile.rejoinCode.uppercase()}",
                existingSha = existing?.second,
            )
            Unit
        }
    }

    suspend fun fetchPartyManifest(
        repoOwner: String,
        repoName: String,
        branch: String,
        token: String,
    ): Result<PartyManifest> = withContext(Dispatchers.IO) {
        runCatching {
            val tempParty = NotesPartyMembership(
                partyId = "",
                partyName = "",
                repoOwner = repoOwner.trim(),
                repoName = repoName.trim(),
                branch = branch.ifBlank { "main" },
                githubToken = token.trim(),
                authorId = "",
                rejoinCode = "",
                displayName = "",
                pinColorHex = 0xFFD92626,
                createdAtEpochMs = 0L,
            )
            val raw = getContentRawOrNull(tempParty, "party/manifest.json")?.first
                ?: throw NotesSyncException.RepoNotFound("No party/manifest.json found in $repoOwner/$repoName.")
            json.decodeFromString<PartyManifest>(raw)
        }
    }

    suspend fun fetchMemberRejoinProfile(
        repoOwner: String,
        repoName: String,
        branch: String,
        token: String,
        rejoinCode: String,
    ): Result<PartyMemberProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedCode = rejoinCode.trim().uppercase()
            val tempParty = NotesPartyMembership(
                partyId = "",
                partyName = "",
                repoOwner = repoOwner.trim(),
                repoName = repoName.trim(),
                branch = branch.ifBlank { "main" },
                githubToken = token.trim(),
                authorId = "",
                rejoinCode = normalizedCode,
                displayName = "",
                pinColorHex = 0xFFD92626,
                createdAtEpochMs = 0L,
            )
            val raw = getContentRawOrNull(tempParty, "party/members/$normalizedCode.json")?.first
                ?: throw NotesSyncException.RepoNotFound("Rejoin code '$normalizedCode' was not found in $repoOwner/$repoName.")
            json.decodeFromString<PartyMemberProfile>(raw)
        }
    }

    /**
     * Full two-way sync for a party:
     * 1. Pull remote tree using `If-None-Match` ETag (`304 Not Modified` costs 0 quota).
     * 2. Download only `comics/<slug>/author_*.json` files whose blob SHA changed.
     * 3. Merge into local Room DB using CRDT `NotesMergeEngine`.
     * 4. Push ONLY this user's own `comics/<slug>/author_<myAuthorId>.json` files.
     */
    suspend fun syncParty(
        party: NotesPartyMembership,
        localProgress: List<ComicReadProgress> = emptyList(),
        forceHydratePartnerProgress: Boolean = false,
    ): Result<NotesSyncReport> =
        withContext(Dispatchers.IO) {
            runCatching {
                val syncStartMs = System.currentTimeMillis()
                val cachedShas = notesDao.getFileShas(party.partyId).associateBy { it.path }
                var pulledFiles = 0
                var pushedFiles = 0
                var newEtag = party.lastTreeEtag
                var notModified = false
                val remoteShasByPath = mutableMapOf<String, String>()
                remoteShasByPath.putAll(cachedShas.mapValues { it.value.sha })
                val newlyPulledPartnerNotes = mutableListOf<PageNote>()
                val newlyPulledPartnerReplies = mutableListOf<NoteReply>()
                val newlyPulledPartnerReactions = mutableListOf<NoteReaction>()
                val partnerProgressFiles = mutableListOf<AuthorPartyProgressFile>()

                // ── Step 1: Fetch recursive tree with ETag ──
                val treeUrl = "$apiBaseUrl/repos/${party.repoOwner}/${party.repoName}/git/trees/${party.branch}?recursive=1"
                val treeReq = Request.Builder()
                    .url(treeUrl)
                    .applyCommonHeaders(party.githubToken)
                    .apply {
                        if (!forceHydratePartnerProgress) {
                            party.lastTreeEtag?.takeIf { it.isNotBlank() }?.let { header("If-None-Match", it) }
                        }
                    }
                    .get()
                    .build()

                val treeEntries: List<GitHubTreeEntry>? = executeCall(treeReq).use { resp ->
                    when (resp.code) {
                        304 -> {
                            notModified = true
                            null
                        }
                        404 -> {
                            // Empty repo or branch not created yet
                            emptyList()
                        }
                        in 200..299 -> {
                            resp.header("ETag")?.let { newEtag = it }
                            val body = resp.body?.string().orEmpty()
                            if (body.isBlank()) emptyList() else json.decodeFromString<GitHubTreeResponse>(body).tree
                        }
                        else -> throw classifyHttpError(resp.code, resp.body?.string().orEmpty())
                    }
                }

                // ── Step 2: Pull only changed author note files ──
                val shaUpdates = mutableListOf<NoteRemoteFileShaEntity>()
                val mergedNotesToSave = mutableListOf<PageNote>()
                val mergedRepliesToSave = mutableListOf<NoteReply>()
                val mergedReactionsToSave = mutableListOf<NoteReaction>()
                var totalRemoteNotes = 0
                var hadSkippedOrFailedDownload = false

                if (treeEntries != null) {
                    val authorFiles = treeEntries.filter { entry ->
                        entry.type == "blob" &&
                            entry.path.startsWith("comics/") &&
                            entry.path.substringAfterLast('/').startsWith("author_") &&
                            entry.path.endsWith(".json")
                    }
                    for (entry in authorFiles) {
                        val known = cachedShas[entry.path]
                        if (known != null && known.sha == entry.sha) continue
                        val content = getContentRawOrNull(party, entry.path)
                        if (content == null) {
                            hadSkippedOrFailedDownload = true
                            continue
                        }
                        val parsed = runCatching {
                            json.decodeFromString<AuthorComicNotesFile>(content.first)
                        }.getOrNull()
                        if (parsed == null) {
                            hadSkippedOrFailedDownload = true
                            continue
                        }

                        totalRemoteNotes += parsed.notes.count { it.deletedAtEpochMs == null }
                        val existingNotes = notesDao.getNotesForParty(party.partyId).map { it.toDomain() }
                        val existingNoteIds = existingNotes.map { it.id }.toSet()
                        parsed.notes.forEach { n ->
                            if (n.authorId != party.authorId && n.deletedAtEpochMs == null && n.id !in existingNoteIds) {
                                newlyPulledPartnerNotes += n
                            }
                        }
                        val existingReplies = notesDao.getAllReplies().filter { it.partyId == party.partyId }.map { it.toDomain() }
                        val existingReactions = notesDao.getAllReactions().filter { it.partyId == party.partyId }.map { it.toDomain() }
                        val existingReplyIds = existingReplies.map { it.id }.toSet()
                        val existingActiveReactionKeys = existingReactions
                            .filter { !it.removed }
                            .map { NotesMergeEngine.reactionKey(it) }
                            .toSet()

                        parsed.replies.forEach { r ->
                            if (r.authorId != party.authorId && r.deletedAtEpochMs == null && r.id !in existingReplyIds) {
                                newlyPulledPartnerReplies += r
                            }
                        }
                        parsed.reactions.forEach { rx ->
                            if (rx.authorId != party.authorId && !rx.removed && NotesMergeEngine.reactionKey(rx) !in existingActiveReactionKeys) {
                                newlyPulledPartnerReactions += rx
                            }
                        }

                        mergedNotesToSave += NotesMergeEngine.mergeNotes(existingNotes, parsed.notes)
                        mergedRepliesToSave += NotesMergeEngine.mergeReplies(existingReplies, parsed.replies)
                        mergedReactionsToSave += NotesMergeEngine.mergeReactions(existingReactions, parsed.reactions)

                        shaUpdates += NoteRemoteFileShaEntity(
                            key = "${party.partyId}:${entry.path}",
                            partyId = party.partyId,
                            path = entry.path,
                            sha = content.second.ifBlank { entry.sha },
                            updatedAtEpochMs = System.currentTimeMillis(),
                        )
                        remoteShasByPath[entry.path] = content.second.ifBlank { entry.sha }
                        pulledFiles += 1
                    }

                    // Persist remote meta.json SHAs too so we don't rewrite them needlessly
                    for (entry in treeEntries) {
                        if (entry.type == "blob" && entry.path.startsWith("comics/") && entry.path.endsWith("/meta.json")) {
                            remoteShasByPath[entry.path] = entry.sha
                        }
                        if (entry.type == "blob" && entry.path.startsWith("party/progress/author_") && entry.path.endsWith(".json")) {
                            remoteShasByPath[entry.path] = entry.sha
                            val isMine = entry.path == "party/progress/author_${party.authorId}.json"
                            if (!isMine) {
                                val knownProg = cachedShas[entry.path]
                                if (forceHydratePartnerProgress || knownProg == null || knownProg.sha != entry.sha) {
                                    val progContent = getContentRawOrNull(party, entry.path)
                                    val parsedProg = progContent?.first?.let {
                                        runCatching { json.decodeFromString<AuthorPartyProgressFile>(it) }.getOrNull()
                                    }
                                    if (parsedProg != null) {
                                        partnerProgressFiles += parsedProg
                                        shaUpdates += NoteRemoteFileShaEntity(
                                            key = "${party.partyId}:${entry.path}",
                                            partyId = party.partyId,
                                            path = entry.path,
                                            sha = progContent.second.ifBlank { entry.sha },
                                            updatedAtEpochMs = System.currentTimeMillis(),
                                        )
                                        pulledFiles += 1
                                    }
                                }
                            }
                        }
                    }
                }

                if (mergedNotesToSave.isNotEmpty()) {
                    notesDao.upsertNotes(
                        mergedNotesToSave.distinctBy { it.id }.map { it.toEntity() },
                    )
                }
                if (mergedRepliesToSave.isNotEmpty()) {
                    notesDao.upsertReplies(
                        mergedRepliesToSave.distinctBy { it.id }.map { it.toEntity() },
                    )
                }
                if (mergedReactionsToSave.isNotEmpty()) {
                    notesDao.upsertReactions(
                        mergedReactionsToSave.distinctBy { NotesMergeEngine.reactionKey(it) }.map { it.toEntity() },
                    )
                }
                if (shaUpdates.isNotEmpty()) {
                    notesDao.upsertFileShas(shaUpdates)
                }

                val referencedNoteIds = buildSet {
                    newlyPulledPartnerReplies.forEach { add(it.noteId) }
                    newlyPulledPartnerReactions.forEach { add(it.noteId) }
                }
                val relatedNotesById = if (referencedNoteIds.isNotEmpty()) {
                    notesDao.getNotesForParty(party.partyId)
                        .asSequence()
                        .filter { it.id in referencedNoteIds }
                        .associate { it.id to it.toDomain() }
                } else {
                    emptyMap()
                }

                // ── Step 3: Push ONLY this author's comic delta files ──
                val mySlugs = (
                    notesDao.getNoteComicSlugsForAuthor(party.partyId, party.authorId) +
                        notesDao.getReplyComicSlugsForAuthor(party.partyId, party.authorId) +
                        notesDao.getReactionComicSlugsForAuthor(party.partyId, party.authorId)
                    ).toSet()

                for (slug in mySlugs) {
                    val myNotes = notesDao.getNotesByAuthorAndComic(party.partyId, party.authorId, slug).map { it.toDomain() }
                    val myReplies = notesDao.getRepliesByAuthorAndComic(party.partyId, party.authorId, slug).map { it.toDomain() }
                    val myReactions = notesDao.getReactionsByAuthorAndComic(party.partyId, party.authorId, slug).map { it.toDomain() }
                    if (myNotes.isEmpty() && myReplies.isEmpty() && myReactions.isEmpty()) continue

                    val maxUpdated = maxOf(
                        myNotes.maxOfOrNull { it.updatedAtEpochMs } ?: 0L,
                        myReplies.maxOfOrNull { it.updatedAtEpochMs } ?: 0L,
                        myReactions.maxOfOrNull { it.updatedAtEpochMs } ?: 0L,
                    )
                    val authorPath = "comics/$slug/author_${party.authorId}.json"
                    val knownAuthorSha = remoteShasByPath[authorPath]
                    val lastSynced = party.lastSyncedAtEpochMs ?: 0L
                    // Skip redundant PUT on idle 304/periodic ticks when nothing changed locally
                    if (notModified && knownAuthorSha != null && lastSynced > 0L && maxUpdated <= lastSynced) {
                        continue
                    }
                    val filePayloadObj = AuthorComicNotesFile(
                        schemaVersion = 1,
                        partyId = party.partyId,
                        comicSlug = slug,
                        authorId = party.authorId,
                        authorName = party.displayName,
                        updatedAtEpochMs = maxUpdated,
                        notes = myNotes,
                        replies = myReplies,
                        reactions = myReactions,
                    )
                    val payloadText = json.encodeToString(filePayloadObj)
                    assertNoTokenLeak(payloadText, party.githubToken)

                    // Write meta.json once if missing
                    val metaPath = "comics/$slug/meta.json"
                    if (!remoteShasByPath.containsKey(metaPath)) {
                        val sampleNote = myNotes.firstOrNull()
                        if (sampleNote != null) {
                            val metaText = json.encodeToString(
                                ComicNotesMeta(
                                    comicSlug = slug,
                                    canonicalIssueKey = sampleNote.canonicalIssueKey,
                                    fileFingerprint = sampleNote.fileFingerprint,
                                    seriesTitle = sampleNote.seriesTitle,
                                    issueLabel = sampleNote.issueLabel,
                                    updatedAtEpochMs = maxUpdated,
                                ),
                            )
                            assertNoTokenLeak(metaText, party.githubToken)
                            runCatching {
                                val metaSha = putFileText(
                                    party = party,
                                    repoPath = metaPath,
                                    text = metaText,
                                    commitMessage = "Add comic notes metadata for $slug",
                                    existingSha = null,
                                )
                                remoteShasByPath[metaPath] = metaSha
                                notesDao.upsertFileSha(
                                    NoteRemoteFileShaEntity(
                                        key = "${party.partyId}:$metaPath",
                                        partyId = party.partyId,
                                        path = metaPath,
                                        sha = metaSha,
                                        updatedAtEpochMs = System.currentTimeMillis(),
                                    ),
                                )
                            }
                        }
                    }

                    // Skip PUT if remote content is already byte-for-byte identical
                    val existingSha = remoteShasByPath[authorPath]
                    val remoteExisting = if (existingSha != null && !notModified) {
                        getContentRawOrNull(party, authorPath)
                    } else null
                    if (remoteExisting != null && normalizeForCompare(remoteExisting.first) == normalizeForCompare(payloadText)) {
                        continue
                    }

                    val (newSha, mergedFile) = putWithConflictRetry(
                        party = party,
                        repoPath = authorPath,
                        localFile = filePayloadObj,
                        existingSha = remoteExisting?.second ?: existingSha,
                    )
                    if (mergedFile !== filePayloadObj) {
                        if (mergedFile.notes.isNotEmpty()) notesDao.upsertNotes(mergedFile.notes.map { it.toEntity() })
                        if (mergedFile.replies.isNotEmpty()) notesDao.upsertReplies(mergedFile.replies.map { it.toEntity() })
                        if (mergedFile.reactions.isNotEmpty()) notesDao.upsertReactions(mergedFile.reactions.map { it.toEntity() })
                    }
                    notesDao.upsertFileSha(
                        NoteRemoteFileShaEntity(
                            key = "${party.partyId}:$authorPath",
                            partyId = party.partyId,
                            path = authorPath,
                            sha = newSha,
                            updatedAtEpochMs = System.currentTimeMillis(),
                        ),
                    )
                    pushedFiles += 1
                    newEtag = null // Force fresh ETag on next pull after pushing
                }

                // ── Step 4: Push per-author reading progress for spoiler-free partner read-ahead alerts ──
                if (localProgress.isNotEmpty()) {
                    val maxProgUpdated = localProgress.maxOf { it.updatedAtEpochMs }
                    val progPath = "party/progress/author_${party.authorId}.json"
                    val knownProgSha = remoteShasByPath[progPath]
                    val lastSynced = party.lastSyncedAtEpochMs ?: 0L
                    val shouldPushProg = knownProgSha == null || !notModified || maxProgUpdated > lastSynced
                    if (shouldPushProg) {
                        val progObj = AuthorPartyProgressFile(
                            schemaVersion = 1,
                            partyId = party.partyId,
                            authorId = party.authorId,
                            authorName = party.displayName,
                            updatedAtEpochMs = maxProgUpdated,
                            comics = localProgress,
                        )
                        val progText = json.encodeToString(progObj)
                        assertNoTokenLeak(progText, party.githubToken)
                        val existingProg = if (knownProgSha != null && !notModified) {
                            getContentRawOrNull(party, progPath)
                        } else null
                        if (existingProg == null || normalizeForCompare(existingProg.first) != normalizeForCompare(progText)) {
                            runCatching {
                                val newProgSha = try {
                                    putFileText(
                                        party = party,
                                        repoPath = progPath,
                                        text = progText,
                                        commitMessage = "Update ${party.displayName}'s reading progress",
                                        existingSha = existingProg?.second ?: knownProgSha,
                                    )
                                } catch (_: Conflict409Exception) {
                                    val latestSha = getContentRawOrNull(party, progPath)?.second
                                    putFileText(
                                        party = party,
                                        repoPath = progPath,
                                        text = progText,
                                        commitMessage = "Update ${party.displayName}'s reading progress",
                                        existingSha = latestSha,
                                    )
                                }
                                notesDao.upsertFileSha(
                                    NoteRemoteFileShaEntity(
                                        key = "${party.partyId}:$progPath",
                                        partyId = party.partyId,
                                        path = progPath,
                                        sha = newProgSha,
                                        updatedAtEpochMs = System.currentTimeMillis(),
                                    ),
                                )
                                pushedFiles += 1
                                newEtag = null
                            }
                        }
                    }
                }

                val finalEtag = if (hadSkippedOrFailedDownload) party.lastTreeEtag else newEtag
                notesDao.updatePartySyncMeta(party.partyId, syncStartMs, finalEtag)

                NotesSyncReport(
                    pulledFiles = pulledFiles,
                    pushedFiles = pushedFiles,
                    notModifiedTree = notModified,
                    totalRemoteNotes = totalRemoteNotes,
                    newlyPulledPartnerNotes = newlyPulledPartnerNotes,
                    newlyPulledPartnerReplies = newlyPulledPartnerReplies.distinctBy { it.id },
                    newlyPulledPartnerReactions = newlyPulledPartnerReactions.distinctBy { NotesMergeEngine.reactionKey(it) },
                    relatedNotesById = relatedNotesById,
                    partnerProgress = partnerProgressFiles,
                    syncedAtEpochMs = syncStartMs,
                )
            }
        }

    private fun putWithConflictRetry(
        party: NotesPartyMembership,
        repoPath: String,
        localFile: AuthorComicNotesFile,
        existingSha: String?,
    ): Pair<String, AuthorComicNotesFile> {
        val text = json.encodeToString(localFile)
        assertNoTokenLeak(text, party.githubToken)
        return try {
            val sha = putFileText(
                party = party,
                repoPath = repoPath,
                text = text,
                commitMessage = "Sync ${party.displayName}'s notes for ${localFile.comicSlug}",
                existingSha = existingSha,
            )
            sha to localFile
        } catch (err: Conflict409Exception) {
            // Re-fetch remote version, CRDT merge, and retry PUT once
            val remoteRaw = getContentRawOrNull(party, repoPath)
            val remoteParsed = remoteRaw?.first?.let {
                runCatching { json.decodeFromString<AuthorComicNotesFile>(it) }.getOrNull()
            }
            val mergedFile = if (remoteParsed != null) {
                localFile.copy(
                    notes = NotesMergeEngine.mergeNotes(localFile.notes, remoteParsed.notes),
                    replies = NotesMergeEngine.mergeReplies(localFile.replies, remoteParsed.replies),
                    reactions = NotesMergeEngine.mergeReactions(localFile.reactions, remoteParsed.reactions),
                    updatedAtEpochMs = maxOf(localFile.updatedAtEpochMs, remoteParsed.updatedAtEpochMs),
                )
            } else {
                localFile
            }
            val mergedText = json.encodeToString(mergedFile)
            assertNoTokenLeak(mergedText, party.githubToken)
            val sha = putFileText(
                party = party,
                repoPath = repoPath,
                text = mergedText,
                commitMessage = "Merge ${party.displayName}'s notes for ${localFile.comicSlug}",
                existingSha = remoteRaw?.second,
            )
            sha to mergedFile
        }
    }

    private fun getContentRawOrNull(party: NotesPartyMembership, repoPath: String): Pair<String, String>? {
        val url = "$apiBaseUrl/repos/${party.repoOwner}/${party.repoName}/contents/$repoPath?ref=${party.branch}"
        val req = Request.Builder()
            .url(url)
            .applyCommonHeaders(party.githubToken)
            .get()
            .build()
        return executeCall(req).use { resp ->
            when {
                resp.code == 404 -> null
                resp.isSuccessful -> {
                    val body = resp.body?.string().orEmpty()
                    val parsed = json.decodeFromString<GitHubContentResponse>(body)
                    val cleanB64 = parsed.content.replace("\n", "").replace("\r", "")
                    val decoded = if (cleanB64.isBlank() && parsed.sha.isNotBlank()) {
                        fetchGitBlobRaw(party, parsed.sha)
                    } else if (cleanB64.isBlank()) {
                        ""
                    } else {
                        String(Base64.getDecoder().decode(cleanB64), Charsets.UTF_8)
                    }
                    decoded to parsed.sha
                }
                else -> throw classifyHttpError(resp.code, resp.body?.string().orEmpty())
            }
        }
    }

    private fun fetchGitBlobRaw(party: NotesPartyMembership, sha: String): String {
        val url = "$apiBaseUrl/repos/${party.repoOwner}/${party.repoName}/git/blobs/$sha"
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${party.githubToken}")
            .header("Accept", "application/vnd.github.raw")
            .header("User-Agent", "Komnibus/1.0")
            .get()
            .build()
        return executeCall(req).use { resp ->
            if (!resp.isSuccessful) throw classifyHttpError(resp.code, resp.body?.string().orEmpty())
            resp.body?.string().orEmpty()
        }
    }

    private fun putFileText(
        party: NotesPartyMembership,
        repoPath: String,
        text: String,
        commitMessage: String,
        existingSha: String?,
    ): String {
        assertNoTokenLeak(text, party.githubToken)
        val encoded = Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))
        val bodyObj = GitHubPutContentRequest(
            message = commitMessage,
            content = encoded,
            branch = party.branch.takeIf { it.isNotBlank() },
            sha = existingSha?.takeIf { it.isNotBlank() },
        )
        val url = "$apiBaseUrl/repos/${party.repoOwner}/${party.repoName}/contents/$repoPath"
        val req = Request.Builder()
            .url(url)
            .applyCommonHeaders(party.githubToken)
            .put(json.encodeToString(bodyObj).toRequestBody(jsonMediaType))
            .build()
        return executeCall(req).use { resp ->
            when {
                resp.code == 409 -> throw Conflict409Exception("SHA conflict on $repoPath")
                resp.isSuccessful -> {
                    val parsed = runCatching {
                        json.decodeFromString<GitHubPutContentResponse>(resp.body?.string().orEmpty())
                    }.getOrNull()
                    parsed?.content?.sha.orEmpty()
                }
                else -> throw classifyHttpError(resp.code, resp.body?.string().orEmpty())
            }
        }
    }

    private inline fun <reified T> getJson(path: String, token: String): T {
        val req = Request.Builder()
            .url("$apiBaseUrl$path")
            .applyCommonHeaders(token)
            .get()
            .build()
        return executeCall(req).use { resp ->
            if (!resp.isSuccessful) {
                throw classifyHttpError(resp.code, resp.body?.string().orEmpty())
            }
            json.decodeFromString<T>(resp.body?.string().orEmpty())
        }
    }

    private fun executeCall(request: Request): okhttp3.Response = try {
        okHttpClient.newCall(request).execute()
    } catch (e: IOException) {
        throw NotesSyncException.NetworkOffline("Saved locally — will sync automatically when back online.", e)
    }

    private fun Request.Builder.applyCommonHeaders(token: String): Request.Builder = this
        .header("Authorization", "Bearer ${token.trim()}")
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", "Komnibus-Android/1.2.0")

    private fun classifyHttpError(code: Int, body: String): NotesSyncException = when {
        code == 401 -> NotesSyncException.AuthError("GitHub token expired or invalid — update it in Comic Notes Party.")
        code == 403 && body.contains("rate limit", ignoreCase = true) ->
            NotesSyncException.RateLimited("GitHub rate limit reached — notes saved locally and will retry automatically.")
        code == 403 -> NotesSyncException.AuthError("GitHub token lacks Contents: Read & write permission on this repo.")
        code == 404 -> NotesSyncException.RepoNotFound("Repository not found — check owner/repo and fine-grained token access.")
        code == 429 -> NotesSyncException.RateLimited("GitHub rate limit reached — will retry automatically.")
        else -> NotesSyncException.NetworkOffline("GitHub sync failed (HTTP $code) — saved locally.")
    }

    private fun normalizeForCompare(raw: String): String = raw.replace(Regex("\\s+"), "")

    private class Conflict409Exception(message: String) : IOException(message)

    companion object {
        /**
         * Hard security guarantee: never allow a GitHub PAT or secret token to be committed
         * into any file in the shared repository (which would trigger secret scanning revocation).
         */
        fun assertNoTokenLeak(payload: String, activeToken: String) {
            val trimmedToken = activeToken.trim()
            if (trimmedToken.length >= 12 && payload.contains(trimmedToken)) {
                throw NotesSyncException.TokenSafetyViolation("Refused to upload: payload contained GitHub token.")
            }
            if (payload.contains("github_pat_") || payload.contains("ghp_") || payload.contains("gho_")) {
                throw NotesSyncException.TokenSafetyViolation("Refused to upload: payload contained a GitHub secret prefix.")
            }
        }

        fun generateRejoinCode(displayName: String): String {
            val prefix = displayName.uppercase()
                .replace(Regex("[^A-Z0-9]"), "")
                .take(6)
                .ifBlank { "READER" }
            val rand = SecureRandom().nextInt(9000) + 1000
            return "$prefix-$rand"
        }
    }
}
