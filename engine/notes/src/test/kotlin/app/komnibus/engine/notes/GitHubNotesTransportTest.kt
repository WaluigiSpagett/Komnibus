package app.komnibus.engine.notes

import app.komnibus.core.database.dao.NotesDao
import app.komnibus.core.database.entity.NotePageOffsetEntity
import app.komnibus.core.database.entity.NoteReactionEntity
import app.komnibus.core.database.entity.NoteRemoteFileShaEntity
import app.komnibus.core.database.entity.NoteReplyEntity
import app.komnibus.core.database.entity.NotesPartyEntity
import app.komnibus.core.database.entity.PageNoteEntity
import app.komnibus.core.model.AuthorComicNotesFile
import app.komnibus.core.model.AuthorPartyProgressFile
import app.komnibus.core.model.ComicReadProgress
import app.komnibus.core.model.NoteReaction
import app.komnibus.core.model.NoteReply
import app.komnibus.core.model.NotesPartyMembership
import app.komnibus.core.model.PageNote
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.Base64

class GitHubNotesTransportTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun testParty(token: String = "fake_test_pat_1234567890abcdef") = NotesPartyMembership(
        partyId = "party-1",
        partyName = "Test Club",
        repoOwner = "alice",
        repoName = "komnibus-notes",
        branch = "main",
        githubToken = token,
        authorId = "will-id",
        rejoinCode = "WILL-4829",
        displayName = "Will",
        pinColorHex = 0xFFD92626,
        createdAtEpochMs = 1000L,
    )

    @Test
    fun assertNoTokenLeak_blocksRawTokenAndGitHubPrefixes() {
        val fakeToken = "custom_secret_token_999999"
        val leaked = runCatching {
            GitHubNotesTransport.assertNoTokenLeak("{\"k\":\"$fakeToken\"}", fakeToken)
        }
        assertTrue(leaked.isFailure)
        assertTrue(leaked.exceptionOrNull() is NotesSyncException.TokenSafetyViolation)

        val patPrefix = runCatching {
            GitHubNotesTransport.assertNoTokenLeak("token=github_" + "pat_12345", "other")
        }
        assertTrue(patPrefix.isFailure)
    }

    @Test
    fun verifyAndInitRepo_andTwoWaySync_usesEtagAndNeverLeaksToken() = runBlocking {
        val fakeRepo = FakeGitHubInterceptor()
        val dao = InMemoryNotesDao()
        val client = OkHttpClient.Builder().addInterceptor(fakeRepo).build()
        val transport = GitHubNotesTransport(client, dao).apply {
            apiBaseUrl = "https://mock.github.local"
        }

        val party = testParty()
        val initialized = transport.verifyAndInitRepo(party).getOrThrow()
        assertEquals("main", initialized.branch)
        assertTrue(fakeRepo.files.containsKey("README.md"))
        assertTrue(fakeRepo.files.containsKey("party/manifest.json"))
        assertTrue(fakeRepo.files.containsKey("party/members/WILL-4829.json"))

        // Hard security invariant: NO file in the GitHub repo may ever contain the token!
        fakeRepo.files.values.forEach { content ->
            assertFalse(content.contains(party.githubToken))
        }

        // Seed a local note by Will and a remote note by Partner
        dao.upsertNote(
            PageNoteEntity(
                id = "will-note-1", partyId = "party-1", comicSlug = "daredevil-issue-1__aaa111",
                canonicalIssueKey = "daredevil#1", fileFingerprint = null,
                seriesTitle = "Daredevil", issueLabel = "#1", pageIndex = 2,
                xNorm = 0.2f, yNorm = 0.3f, widthNorm = 0.44f,
                pageVisualHash = null, patchVisualHash = null,
                authorId = "will-id", authorName = "Will", authorColorHex = 0xFFD92626,
                body = "Love this splash!", inkStrokes = emptyList(),
                createdAtEpochMs = 2000L, updatedAtEpochMs = 2000L, deletedAtEpochMs = null,
            ),
        )
        val partnerNote = PageNote(
            id = "partner-note-1", partyId = "party-1", comicSlug = "daredevil-issue-1__aaa111",
            canonicalIssueKey = "daredevil#1", seriesTitle = "Daredevil", issueLabel = "#1",
            pageIndex = 4, xNorm = 0.5f, yNorm = 0.5f,
            authorId = "partner-id", authorName = "Partner", authorColorHex = 0xFF1D4ED8,
            body = "Me too!!", createdAtEpochMs = 2100L, updatedAtEpochMs = 2100L,
        )
        val partnerFile = AuthorComicNotesFile(
            partyId = "party-1", comicSlug = "daredevil-issue-1__aaa111",
            authorId = "partner-id", authorName = "Partner", updatedAtEpochMs = 2100L,
            notes = listOf(partnerNote),
        )
        fakeRepo.files["comics/daredevil-issue-1__aaa111/author_partner-id.json"] = json.encodeToString(partnerFile)

        // First sync pulls Partner's file and pushes Will's file
        val report1 = transport.syncParty(initialized).getOrThrow()
        assertEquals(1, report1.pulledFiles)
        assertEquals(1, report1.pushedFiles)
        assertEquals(2, dao.getAllNotes().size)
        assertTrue(fakeRepo.files.containsKey("comics/daredevil-issue-1__aaa111/author_will-id.json"))

        // Rejoin profile lookup works cleanly
        val rejoined = transport.fetchMemberRejoinProfile("alice", "komnibus-notes", "main", party.githubToken, "WILL-4829").getOrThrow()
        assertEquals("will-id", rejoined.authorId)
        assertEquals("Will", rejoined.displayName)
    }

    @Test
    fun syncParty_pullsPartnerProgressAndPushesLocalProgress() = runBlocking {
        val fakeRepo = FakeGitHubInterceptor()
        val partnerProg = AuthorPartyProgressFile(
            partyId = "party-1",
            authorId = "partner-id",
            authorName = "Maya",
            updatedAtEpochMs = 3000L,
            comics = listOf(ComicReadProgress("daredevil#1", "Daredevil", "#1", maxPageRead = 9, totalPages = 20, isRead = false, updatedAtEpochMs = 3000L)),
        )
        fakeRepo.files["party/progress/author_partner-id.json"] = json.encodeToString(partnerProg)

        val transport = GitHubNotesTransport(OkHttpClient.Builder().addInterceptor(fakeRepo).build(), InMemoryNotesDao()).apply {
            apiBaseUrl = "https://mock.github.local"
        }
        val myProg = listOf(ComicReadProgress("daredevil#1", "Daredevil", "#1", maxPageRead = 3, totalPages = 20, isRead = false, updatedAtEpochMs = 2000L))
        val report = transport.syncParty(testParty(), localProgress = myProg).getOrThrow()

        assertEquals(1, report.partnerProgress.size)
        assertEquals("Maya", report.partnerProgress.single().authorName)
        assertEquals(9, report.partnerProgress.single().comics.single().maxPageRead)
        assertTrue(fakeRepo.files.containsKey("party/progress/author_will-id.json"))
        assertFalse(fakeRepo.files["party/progress/author_will-id.json"]!!.contains(testParty().githubToken))
    }

    @Test
    fun syncParty_handles304NotModified_withZeroDownloads() = runBlocking {
        val fakeRepo = FakeGitHubInterceptor().apply { returnTree304ForEtag = "\"etag-123\"" }
        val dao = InMemoryNotesDao()
        val transport = GitHubNotesTransport(OkHttpClient.Builder().addInterceptor(fakeRepo).build(), dao).apply {
            apiBaseUrl = "https://mock.github.local"
        }
        val report = transport.syncParty(testParty().copy(lastTreeEtag = "\"etag-123\"")).getOrThrow()
        assertTrue(report.notModifiedTree)
        assertEquals(0, report.pulledFiles)
    }

    @Test
    fun syncParty_skipsRedundantPutOnIdle304() = runBlocking {
        val fakeRepo = FakeGitHubInterceptor().apply { returnTree304ForEtag = "\"etag-idle\"" }
        val dao = InMemoryNotesDao()
        dao.upsertNote(
            PageNoteEntity(
                id = "n-idle", partyId = "party-1", comicSlug = "slug-idle",
                canonicalIssueKey = "k#1", fileFingerprint = null,
                seriesTitle = "Idle", issueLabel = "#1", pageIndex = 0,
                xNorm = 0.2f, yNorm = 0.2f, widthNorm = 0.44f,
                pageVisualHash = null, patchVisualHash = null,
                authorId = "will-id", authorName = "Will", authorColorHex = 0xFFD92626,
                body = "Already synced", inkStrokes = emptyList(),
                createdAtEpochMs = 1000L, updatedAtEpochMs = 1000L, deletedAtEpochMs = null,
            ),
        )
        dao.upsertFileSha(
            NoteRemoteFileShaEntity("party-1:comics/slug-idle/author_will-id.json", "party-1", "comics/slug-idle/author_will-id.json", "sha_existing", 1000L),
        )
        dao.upsertFileSha(
            NoteRemoteFileShaEntity("party-1:comics/slug-idle/meta.json", "party-1", "comics/slug-idle/meta.json", "sha_meta", 1000L),
        )
        val transport = GitHubNotesTransport(OkHttpClient.Builder().addInterceptor(fakeRepo).build(), dao).apply {
            apiBaseUrl = "https://mock.github.local"
        }
        val report = transport.syncParty(testParty().copy(lastTreeEtag = "\"etag-idle\"", lastSyncedAtEpochMs = 5000L)).getOrThrow()
        assertTrue(report.notModifiedTree)
        assertEquals(0, report.pushedFiles)
        assertEquals(0, fakeRepo.putCount)
    }

    @Test
    fun syncParty_retriesAndMergesOn409Conflict() = runBlocking {
        val fakeRepo = FakeGitHubInterceptor().apply { conflictNextPutOnce = true }
        val dao = InMemoryNotesDao()
        val party = testParty()
        val remoteExisting = AuthorComicNotesFile(
            partyId = "party-1", comicSlug = "slug-409",
            authorId = "will-id", authorName = "Will", updatedAtEpochMs = 1500L,
            notes = listOf(
                PageNote(
                    id = "n-remote", partyId = "party-1", comicSlug = "slug-409",
                    canonicalIssueKey = "k#1", seriesTitle = "S", issueLabel = "#1",
                    pageIndex = 1, xNorm = 0.2f, yNorm = 0.2f,
                    authorId = "will-id", authorName = "Will", authorColorHex = 0xFFD92626,
                    body = "Other device note", createdAtEpochMs = 1500L, updatedAtEpochMs = 1500L,
                ),
            ),
        )
        fakeRepo.files["comics/slug-409/author_will-id.json"] = json.encodeToString(remoteExisting)
        dao.upsertNote(
            PageNoteEntity(
                id = "n-local", partyId = "party-1", comicSlug = "slug-409",
                canonicalIssueKey = "k#1", fileFingerprint = null,
                seriesTitle = "S", issueLabel = "#1", pageIndex = 2,
                xNorm = 0.4f, yNorm = 0.4f, widthNorm = 0.44f,
                pageVisualHash = null, patchVisualHash = null,
                authorId = "will-id", authorName = "Will", authorColorHex = 0xFFD92626,
                body = "This device note", inkStrokes = emptyList(),
                createdAtEpochMs = 2000L, updatedAtEpochMs = 2000L, deletedAtEpochMs = null,
            ),
        )
        val transport = GitHubNotesTransport(OkHttpClient.Builder().addInterceptor(fakeRepo).build(), dao).apply {
            apiBaseUrl = "https://mock.github.local"
        }
        val report = transport.syncParty(party).getOrThrow()
        assertEquals(1, report.pushedFiles)
        val savedRemote = json.decodeFromString<AuthorComicNotesFile>(fakeRepo.files["comics/slug-409/author_will-id.json"]!!)
        assertEquals(setOf("n-remote", "n-local"), savedRemote.notes.map { it.id }.toSet())
    }

    @Test
    fun syncParty_classifies401_404_429_andOfflineErrors() = runBlocking {
        suspend fun runWithCode(code: Int, ioErr: Boolean = false): Throwable? {
            val interceptor = Interceptor {
                if (ioErr) throw IOException("No network")
                Response.Builder()
                    .request(it.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("err")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            val transport = GitHubNotesTransport(OkHttpClient.Builder().addInterceptor(interceptor).build(), InMemoryNotesDao()).apply {
                apiBaseUrl = "https://mock.github.local"
            }
            return transport.syncParty(testParty()).exceptionOrNull()
        }

        assertTrue(runWithCode(401) is NotesSyncException.AuthError)
        assertTrue(runWithCode(403) is NotesSyncException.AuthError)
        assertTrue(runWithCode(429) is NotesSyncException.RateLimited)
        assertTrue(runWithCode(0, ioErr = true) is NotesSyncException.NetworkOffline)
    }

    @Test
    fun syncParty_tracksNewPartnerRepliesAndReactions_withRelatedNotes() = runBlocking {
        val fakeRepo = FakeGitHubInterceptor()
        val dao = InMemoryNotesDao()
        dao.upsertNote(
            PageNoteEntity(
                id = "n-parent", partyId = "party-1", comicSlug = "slug-social",
                canonicalIssueKey = "daredevil#1", fileFingerprint = null,
                seriesTitle = "Daredevil", issueLabel = "#1", pageIndex = 3,
                xNorm = 0.2f, yNorm = 0.2f, widthNorm = 0.44f,
                pageVisualHash = null, patchVisualHash = null,
                authorId = "will-id", authorName = "Will", authorColorHex = 0xFFD92626,
                body = "Parent note", inkStrokes = emptyList(),
                createdAtEpochMs = 1000L, updatedAtEpochMs = 1000L, deletedAtEpochMs = null,
            ),
        )
        val partnerReply = NoteReply(
            id = "r-new", noteId = "n-parent", partyId = "party-1", comicSlug = "slug-social",
            authorId = "partner-id", authorName = "Maya", authorColorHex = 0xFF1D4ED8,
            body = "Secret reply text", createdAtEpochMs = 2000L, updatedAtEpochMs = 2000L,
        )
        val partnerRx = NoteReaction(
            noteId = "n-parent", partyId = "party-1", comicSlug = "slug-social",
            authorId = "partner-id", authorName = "Maya", emoji = "🔥",
            updatedAtEpochMs = 2100L,
        )
        fakeRepo.files["comics/slug-social/author_partner-id.json"] = json.encodeToString(
            AuthorComicNotesFile(
                partyId = "party-1", comicSlug = "slug-social",
                authorId = "partner-id", authorName = "Maya", updatedAtEpochMs = 2100L,
                replies = listOf(partnerReply),
                reactions = listOf(partnerRx),
            ),
        )
        val transport = GitHubNotesTransport(OkHttpClient.Builder().addInterceptor(fakeRepo).build(), dao).apply {
            apiBaseUrl = "https://mock.github.local"
        }
        val report = transport.syncParty(testParty()).getOrThrow()
        assertEquals(1, report.newlyPulledPartnerReplies.size)
        assertEquals("r-new", report.newlyPulledPartnerReplies.single().id)
        assertEquals(1, report.newlyPulledPartnerReactions.size)
        assertEquals("🔥", report.newlyPulledPartnerReactions.single().emoji)
        assertEquals("Daredevil", report.relatedNotesById["n-parent"]?.seriesTitle)
    }

    @Test
    fun syncParty_forceHydratePartnerProgress_bypasses304AndCachedSha() = runBlocking {
        val fakeRepo = FakeGitHubInterceptor().apply { returnTree304ForEtag = "\"etag-cached\"" }
        val dao = InMemoryNotesDao()
        val partnerProg = AuthorPartyProgressFile(
            partyId = "party-1",
            authorId = "partner-id",
            authorName = "Maya",
            updatedAtEpochMs = 3000L,
            comics = listOf(ComicReadProgress("daredevil#1", "Daredevil", "#1", maxPageRead = 7, totalPages = 20, isRead = false, updatedAtEpochMs = 3000L)),
        )
        val progJson = json.encodeToString(partnerProg)
        fakeRepo.files["party/progress/author_partner-id.json"] = progJson
        dao.upsertFileSha(
            NoteRemoteFileShaEntity(
                key = "party-1:party/progress/author_partner-id.json",
                partyId = "party-1",
                path = "party/progress/author_partner-id.json",
                sha = "sha_${progJson.hashCode()}",
                updatedAtEpochMs = 3000L,
            ),
        )
        val transport = GitHubNotesTransport(OkHttpClient.Builder().addInterceptor(fakeRepo).build(), dao).apply {
            apiBaseUrl = "https://mock.github.local"
        }
        val party = testParty().copy(lastTreeEtag = "\"etag-cached\"")
        val skipped = transport.syncParty(party, forceHydratePartnerProgress = false).getOrThrow()
        assertTrue(skipped.notModifiedTree)
        assertTrue(skipped.partnerProgress.isEmpty())

        val hydrated = transport.syncParty(party, forceHydratePartnerProgress = true).getOrThrow()
        assertFalse(hydrated.notModifiedTree)
        assertEquals(1, hydrated.partnerProgress.size)
        assertEquals("Maya", hydrated.partnerProgress.single().authorName)
        assertEquals(7, hydrated.partnerProgress.single().comics.single().maxPageRead)
    }

    private class FakeGitHubInterceptor : Interceptor {
        val files = linkedMapOf<String, String>()
        var returnTree304ForEtag: String? = null
        var conflictNextPutOnce: Boolean = false
        var putCount: Int = 0

        override fun intercept(chain: Interceptor.Chain): Response {
            val req = chain.request()
            val path = req.url.encodedPath
            val jsonType = "application/json".toMediaType()

            fun resp(code: Int, body: String, etag: String? = null): Response {
                val b = Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code == 304) "Not Modified" else "OK")
                    .body(body.toResponseBody(jsonType))
                if (etag != null) b.header("ETag", etag)
                return b.build()
            }

            if (path == "/repos/alice/komnibus-notes") {
                return resp(200, """{"default_branch":"main","private":true}""")
            }
            if (path.startsWith("/repos/alice/komnibus-notes/git/trees/")) {
                val inm = req.header("If-None-Match")
                if (returnTree304ForEtag != null && inm == returnTree304ForEtag) {
                    return resp(304, "")
                }
                val entries = files.entries.joinToString(",") { (p, c) ->
                    """{"path":"$p","type":"blob","sha":"sha_${c.hashCode()}"}"""
                }
                return resp(200, """{"sha":"tree1","truncated":false,"tree":[$entries]}""", etag = "\"etag-new\"")
            }
            if (path.startsWith("/repos/alice/komnibus-notes/contents/")) {
                val filePath = path.removePrefix("/repos/alice/komnibus-notes/contents/")
                if (req.method == "GET") {
                    val existing = files[filePath] ?: return resp(404, """{"message":"Not Found"}""")
                    val b64 = Base64.getEncoder().encodeToString(existing.toByteArray(Charsets.UTF_8))
                    return resp(200, """{"sha":"sha_${existing.hashCode()}","encoding":"base64","content":"$b64"}""")
                }
                if (req.method == "PUT") {
                    putCount += 1
                    if (conflictNextPutOnce && filePath.contains("author_")) {
                        conflictNextPutOnce = false
                        return resp(409, """{"message":"Conflict"}""")
                    }
                    val buf = Buffer()
                    req.body?.writeTo(buf)
                    val obj = Json.parseToJsonElement(buf.readUtf8()).jsonObject
                    val b64 = obj["content"]!!.jsonPrimitive.content
                    val decoded = String(Base64.getDecoder().decode(b64), Charsets.UTF_8)
                    files[filePath] = decoded
                    return resp(201, """{"content":{"path":"$filePath","sha":"sha_${decoded.hashCode()}"}}""")
                }
            }
            return resp(404, "{}")
        }
    }

    private class InMemoryNotesDao : NotesDao {
        private val parties = mutableMapOf<String, NotesPartyEntity>()
        private val notes = mutableMapOf<String, PageNoteEntity>()
        private val replies = mutableMapOf<String, NoteReplyEntity>()
        private val reactions = mutableMapOf<String, NoteReactionEntity>()
        private val offsets = mutableMapOf<String, NotePageOffsetEntity>()
        private val shas = mutableMapOf<String, NoteRemoteFileShaEntity>()

        override fun observeActiveParty(): Flow<NotesPartyEntity?> = flowOf(parties.values.firstOrNull { it.isActive })
        override suspend fun getActiveParty(): NotesPartyEntity? = parties.values.firstOrNull { it.isActive }
        override suspend fun getAllParties(): List<NotesPartyEntity> = parties.values.toList()
        override suspend fun upsertParty(party: NotesPartyEntity) { parties[party.partyId] = party }
        override suspend fun upsertParties(parties: List<NotesPartyEntity>) { parties.forEach { upsertParty(it) } }
        override suspend fun deactivateAllParties() { parties.keys.toList().forEach { parties[it] = parties[it]!!.copy(isActive = false) } }
        override suspend fun updatePartySyncMeta(partyId: String, syncedAtMs: Long, etag: String?) {
            parties[partyId]?.let { parties[partyId] = it.copy(lastSyncedAtEpochMs = syncedAtMs, lastTreeEtag = etag) }
        }
        override suspend fun updatePartyToken(partyId: String, token: String) {
            parties[partyId]?.let { parties[partyId] = it.copy(githubToken = token, lastTreeEtag = null) }
        }
        override suspend fun deleteParty(partyId: String) { parties.remove(partyId) }
        override fun observeNotesForIssue(canonicalIssueKey: String, fileFingerprint: String?): Flow<List<PageNoteEntity>> = flowOf(emptyList())
        override fun observeNotesForSeries(seriesPrefix: String, seriesTitle: String): Flow<List<PageNoteEntity>> = flowOf(emptyList())
        override fun observeRecentNotes(limit: Int): Flow<List<PageNoteEntity>> = flowOf(notes.values.take(limit))
        override fun observeRecentPartnerNotes(myAuthorId: String, limit: Int): Flow<List<PageNoteEntity>> = flowOf(emptyList())
        override suspend fun getNotesForParty(partyId: String): List<PageNoteEntity> = notes.values.filter { it.partyId == partyId }
        override suspend fun getNoteById(noteId: String): PageNoteEntity? = notes[noteId]
        override suspend fun getAllNotes(): List<PageNoteEntity> = notes.values.toList()
        override suspend fun getNotesByAuthorAndComic(partyId: String, authorId: String, comicSlug: String) =
            notes.values.filter { it.partyId == partyId && it.authorId == authorId && it.comicSlug == comicSlug }
        override suspend fun getNoteComicSlugsForAuthor(partyId: String, authorId: String) =
            notes.values.filter { it.partyId == partyId && it.authorId == authorId }.map { it.comicSlug }.distinct()
        override fun observeSyncedComicCount(partyId: String): Flow<Int> = flowOf(0)
        override fun observeTotalNoteCount(partyId: String): Flow<Int> = flowOf(notes.size)
        override suspend fun upsertNote(note: PageNoteEntity) { notes[note.id] = note }
        override suspend fun upsertNotes(notes: List<PageNoteEntity>) { notes.forEach { upsertNote(it) } }
        override fun observeRepliesForNotes(noteIds: List<String>): Flow<List<NoteReplyEntity>> = flowOf(emptyList())
        override fun observeRepliesForComics(comicSlugs: List<String>): Flow<List<NoteReplyEntity>> = flowOf(emptyList())
        override fun observeAllActiveReplies(): Flow<List<NoteReplyEntity>> = flowOf(replies.values.toList())
        override suspend fun getReplyById(replyId: String): NoteReplyEntity? = replies[replyId]
        override suspend fun getAllReplies(): List<NoteReplyEntity> = replies.values.toList()
        override suspend fun getRepliesByAuthorAndComic(partyId: String, authorId: String, comicSlug: String) =
            replies.values.filter { it.partyId == partyId && it.authorId == authorId && it.comicSlug == comicSlug }
        override suspend fun getReplyComicSlugsForAuthor(partyId: String, authorId: String) =
            replies.values.filter { it.partyId == partyId && it.authorId == authorId }.map { it.comicSlug }.distinct()
        override suspend fun upsertReply(reply: NoteReplyEntity) { replies[reply.id] = reply }
        override suspend fun upsertReplies(replies: List<NoteReplyEntity>) { replies.forEach { upsertReply(it) } }
        override fun observeAllActiveReactions(): Flow<List<NoteReactionEntity>> = flowOf(reactions.values.toList())
        override fun observeReactionsForNotes(noteIds: List<String>): Flow<List<NoteReactionEntity>> = flowOf(emptyList())
        override suspend fun getReaction(noteId: String, authorId: String, emoji: String): NoteReactionEntity? = reactions["$noteId|$authorId|$emoji"]
        override suspend fun getAllReactions(): List<NoteReactionEntity> = reactions.values.toList()
        override suspend fun getReactionsByAuthorAndComic(partyId: String, authorId: String, comicSlug: String) =
            reactions.values.filter { it.partyId == partyId && it.authorId == authorId && it.comicSlug == comicSlug }
        override suspend fun getReactionComicSlugsForAuthor(partyId: String, authorId: String) =
            reactions.values.filter { it.partyId == partyId && it.authorId == authorId }.map { it.comicSlug }.distinct()
        override suspend fun upsertReaction(reaction: NoteReactionEntity) { reactions["${reaction.noteId}|${reaction.authorId}|${reaction.emoji}"] = reaction }
        override suspend fun upsertReactions(reactions: List<NoteReactionEntity>) { reactions.forEach { upsertReaction(it) } }
        override fun observePageOffset(entryId: String): Flow<NotePageOffsetEntity?> = flowOf(offsets[entryId])
        override suspend fun getPageOffset(entryId: String): NotePageOffsetEntity? = offsets[entryId]
        override suspend fun upsertPageOffset(offset: NotePageOffsetEntity) { offsets[offset.entryId] = offset }
        override suspend fun getFileShas(partyId: String): List<NoteRemoteFileShaEntity> = shas.values.filter { it.partyId == partyId }
        override suspend fun getFileSha(key: String): NoteRemoteFileShaEntity? = shas[key]
        override suspend fun upsertFileSha(entity: NoteRemoteFileShaEntity) { shas[entity.key] = entity }
        override suspend fun upsertFileShas(entities: List<NoteRemoteFileShaEntity>) { entities.forEach { upsertFileSha(it) } }
        override suspend fun clearFileShasForParty(partyId: String) { shas.entries.removeIf { it.value.partyId == partyId } }
    }
}
