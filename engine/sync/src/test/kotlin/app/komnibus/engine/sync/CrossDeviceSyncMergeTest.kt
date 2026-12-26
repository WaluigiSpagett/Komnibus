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
}
