package app.komnibus.engine.sync

import app.komnibus.core.datastore.WorkMetadataOverride
import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.Entry
import app.komnibus.core.model.EntryType
import app.komnibus.core.model.NotesPartyMembership
import app.komnibus.core.model.ReadingStatus
import app.komnibus.core.model.Work
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossDeviceSyncMergeTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun `withoutHiddenLockedShelves strips locked works entries bookmarks and overrides`() {
        val snap = KomnibusSyncSnapshot(
            exportedAtEpochMs = 1000L,
            works = listOf(
                Work("w1", "s", "k1", "Public Comic", ComicFormat.WESTERN_COMIC),
                Work("w2", "s", "k2", "Private Comic", ComicFormat.MANGA),
            ),
            entries = listOf(
                Entry("e1", "w1", "k1", "Issue 1", 1f, EntryType.ISSUE),
                Entry("e2", "w2", "k2", "Ch 1", 1f, EntryType.CHAPTER),
            ),
            customShelves = listOf("Favorites", "Private"),
            workShelves = mapOf("w1" to setOf("Favorites"), "w2" to setOf("Private")),
            workReadingStatuses = mapOf("w1" to ReadingStatus.READING, "w2" to ReadingStatus.ON_HOLD),
            pageBookmarks = mapOf("e1" to setOf(2), "e2" to setOf(5)),
            metadataOverrides = mapOf(
                "w1" to WorkMetadataOverride("w1", title = "Public Fixed"),
                "w2" to WorkMetadataOverride("w2", title = "Private Fixed"),
            ),
            notesParties = listOf(
                NotesPartyMembership(
                    partyId = "p1",
                    partyName = "Club",
                    repoOwner = "user",
                    repoName = "notes",
                    githubToken = "github_pat_secret123",
                    authorId = "a1",
                    displayName = "Alex",
                    pinColorHex = 0xFF38BDF8L,
                    createdAtEpochMs = 1000L,
                    rejoinCode = "READER-1234",
                ),
            ),
        )

        val cleaned = snap.withoutHiddenLockedShelves(setOf("Private")).sanitizedForRemoteSync()
        assertEquals(listOf("w1"), cleaned.works.map { it.id })
        assertEquals(listOf("e1"), cleaned.entries.map { it.id })
        assertEquals(listOf("Favorites"), cleaned.customShelves)
        assertEquals(setOf("e1"), cleaned.pageBookmarks.keys)
        assertEquals(setOf("w1"), cleaned.metadataOverrides.keys)
        assertEquals(setOf("w1"), cleaned.workReadingStatuses.keys)
        assertEquals("", cleaned.notesParties.first().githubToken)
    }

    @Test
    fun `LocalWifiSyncServer performs bidirectional HTTP merge over loopback`() {
        val hostSnap = KomnibusSyncSnapshot(
            exportedAtEpochMs = 1000L,
            works = listOf(Work("w1", "s", "k1", "Host Series", ComicFormat.WESTERN_COMIC)),
            entries = listOf(Entry("e1", "w1", "k1", "Issue 1", 1f, EntryType.ISSUE, lastPageRead = 4)),
            pageBookmarks = mapOf("e1" to setOf(2)),
        )
        val peerSnap = KomnibusSyncSnapshot(
            exportedAtEpochMs = 2000L,
            works = listOf(Work("w2", "s", "k2", "Tablet Series", ComicFormat.MANGA)),
            entries = listOf(Entry("e1", "w1", "k1", "Issue 1", 1f, EntryType.ISSUE, lastPageRead = 11)),
            pageBookmarks = mapOf("e1" to setOf(7)),
        )

        var hostMerged: KomnibusSyncSnapshot? = null
        val session = LocalWifiSyncServer.startOneShot(
            hostSnapshotProvider = { hostSnap },
            onMerged = { hostMerged = it },
            bindAddressOverride = "127.0.0.1",
        ).getOrThrow()

        try {
            val endpoint = LocalWifiSyncServer.parseQrEndpoint(session.qrPayload)
            assertEquals(session.endpointUrl, endpoint)

            val client = OkHttpClient()
            val req = Request.Builder()
                .url(endpoint!!)
                .post(json.encodeToString(peerSnap).toRequestBody("application/json".toMediaType()))
                .build()
            val responseSnap = client.newCall(req).execute().use { resp ->
                assertTrue(resp.isSuccessful)
                json.decodeFromString<KomnibusSyncSnapshot>(resp.body!!.string())
            }

            assertEquals(2, responseSnap.works.size)
            assertEquals(11, responseSnap.entries.first { it.id == "e1" }.lastPageRead)
            assertEquals(setOf(2, 7), responseSnap.pageBookmarks["e1"])
            assertEquals(11, hostMerged?.entries?.first { it.id == "e1" }?.lastPageRead)
            assertFalse(json.encodeToString(responseSnap).contains("github_pat_"))
        } finally {
            session.stop()
        }
    }

    @Test
    fun `LocalWifiSyncServer encrypted session preserves party tokens and GitHub sync config`() {
        val hostParty = NotesPartyMembership(
            partyId = "p1",
            partyName = "Club",
            repoOwner = "user",
            repoName = "notes",
            githubToken = "github_pat_party_live_123",
            authorId = "a1",
            displayName = "Alex",
            pinColorHex = 0xFF38BDF8L,
            createdAtEpochMs = 1000L,
            rejoinCode = "READER-1234",
        )
        val hostSnap = KomnibusSyncSnapshot(
            exportedAtEpochMs = 1000L,
            works = listOf(Work("w1", "s", "k1", "Host Series", ComicFormat.WESTERN_COMIC)),
            notesParties = listOf(hostParty),
            localWifiGitHubSyncConfig = SyncedGitHubSyncConfig(
                repo = "user/komnibus-sync",
                token = "github_pat_sync_live_456",
                subfolder = "komnibus-sync",
                autoEnabled = true,
            ),
        )
        val peerSnap = KomnibusSyncSnapshot(
            exportedAtEpochMs = 2000L,
            works = listOf(Work("w2", "s", "k2", "New Tablet Series", ComicFormat.MANGA)),
        )

        val session = LocalWifiSyncServer.startOneShot(
            hostSnapshotProvider = { hostSnap },
            onMerged = { },
            bindAddressOverride = "127.0.0.1",
        ).getOrThrow()

        try {
            val parsed = LocalWifiSyncServer.parseQr(session.qrPayload)
            assertEquals(session.endpointUrl, parsed?.endpointUrl)
            val key = parsed?.sessionKey
            assertTrue(key != null && key.size == 32)

            val encryptedReq = SyncSecretCrypto.encryptBytes(
                json.encodeToString(peerSnap).toByteArray(Charsets.UTF_8),
                key!!,
            )
            val client = OkHttpClient()
            val req = Request.Builder()
                .url(parsed.endpointUrl)
                .post(encryptedReq.toRequestBody("application/octet-stream".toMediaType()))
                .build()
            val responseSnap = client.newCall(req).execute().use { resp ->
                assertTrue(resp.isSuccessful)
                val bodyBytes = resp.body!!.bytes()
                assertTrue(SyncSecretCrypto.isEncryptedPayload(bodyBytes))
                assertFalse(String(bodyBytes, Charsets.ISO_8859_1).contains("github_pat_"))
                val plain = SyncSecretCrypto.decryptBytes(bodyBytes, key)!!
                json.decodeFromString<KomnibusSyncSnapshot>(String(plain, Charsets.UTF_8))
            }

            assertEquals(2, responseSnap.works.size)
            assertEquals("github_pat_party_live_123", responseSnap.notesParties.first().githubToken)
            assertEquals("user/komnibus-sync", responseSnap.localWifiGitHubSyncConfig?.repo)
            assertEquals("github_pat_sync_live_456", responseSnap.localWifiGitHubSyncConfig?.token)
        } finally {
            session.stop()
        }
    }

    @Test
    fun `sanitizedForRemoteSync strips raw tokens and wifi config while keeping encryptedPartyTokens`() {
        val snap = KomnibusSyncSnapshot(
            exportedAtEpochMs = 100L,
            notesParties = listOf(
                NotesPartyMembership(
                    partyId = "p1",
                    partyName = "Club",
                    repoOwner = "user",
                    repoName = "notes",
                    githubToken = "github_pat_raw_token",
                    authorId = "a1",
                    displayName = "Alex",
                    pinColorHex = 0xFF38BDF8L,
                    createdAtEpochMs = 1000L,
                    rejoinCode = "READER-1234",
                ),
            ),
            encryptedPartyTokens = mapOf("p1" to "v1:iv:ct"),
            localWifiGitHubSyncConfig = SyncedGitHubSyncConfig("user/sync", "github_pat_sync_raw"),
        )
        val sanitized = snap.sanitizedForRemoteSync()
        assertEquals("", sanitized.notesParties.first().githubToken)
        assertEquals(null, sanitized.localWifiGitHubSyncConfig)
        assertEquals(mapOf("p1" to "v1:iv:ct"), sanitized.encryptedPartyTokens)
    }

    @Test
    fun `resolveAutoSyncOffer returns null when auto sync is already enabled`() {
        val offer = KomnibusSyncManager.resolveAutoSyncOffer(
            githubSyncAutoEnabled = true,
            githubSyncRepo = "user/sync",
            githubSyncToken = "github_pat_sync",
            githubSyncSubfolder = "komnibus-sync",
            partyRepoOwner = "user",
            partyRepoName = "notes",
            partyGithubToken = "github_pat_party",
        )
        assertEquals(null, offer)
    }

    @Test
    fun `resolveAutoSyncOffer returns party repo and token when sync config is blank`() {
        val offer = KomnibusSyncManager.resolveAutoSyncOffer(
            githubSyncAutoEnabled = false,
            githubSyncRepo = "",
            githubSyncToken = "",
            githubSyncSubfolder = "",
            partyRepoOwner = "user",
            partyRepoName = "notes",
            partyGithubToken = "github_pat_party",
        )
        assertEquals(AutoSyncOffer("user/notes", "github_pat_party", "komnibus-sync"), offer)
    }

    @Test
    fun `resolveAutoSyncOffer prefers existing GitHub sync config when auto is disabled`() {
        val offer = KomnibusSyncManager.resolveAutoSyncOffer(
            githubSyncAutoEnabled = false,
            githubSyncRepo = "user/sync",
            githubSyncToken = "github_pat_sync",
            githubSyncSubfolder = "my-sync",
            partyRepoOwner = "user",
            partyRepoName = "notes",
            partyGithubToken = "github_pat_party",
        )
        assertEquals(AutoSyncOffer("user/sync", "github_pat_sync", "my-sync"), offer)
    }

    @Test
    fun `resolveAutoSyncOffer returns null when neither sync config nor party has a token`() {
        val offer = KomnibusSyncManager.resolveAutoSyncOffer(
            githubSyncAutoEnabled = false,
            githubSyncRepo = "user/sync",
            githubSyncToken = "",
            githubSyncSubfolder = "komnibus-sync",
            partyRepoOwner = "user",
            partyRepoName = "notes",
            partyGithubToken = "",
        )
        assertEquals(null, offer)
    }
}
