package app.komnibus.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.komnibus.core.database.dao.EntryDao
import app.komnibus.core.database.dao.NotesDao
import app.komnibus.core.database.dao.SubscribedRepoDao
import app.komnibus.core.database.dao.WorkDao
import app.komnibus.core.database.entity.toDomain
import app.komnibus.core.database.entity.toEntity
import app.komnibus.core.datastore.UserPreferencesRepository
import app.komnibus.core.model.NotesPartyMembership
import app.komnibus.core.model.PageNote
import app.komnibus.core.model.PartyMemberProfile
import app.komnibus.core.model.SharedSourceInvite
import app.komnibus.engine.notes.ComicIdentityResolver
import app.komnibus.engine.notes.GitHubNotesTransport
import app.komnibus.engine.notes.NotesPartyAlertManager
import app.komnibus.engine.notes.NotesSyncCoordinator
import app.komnibus.engine.notes.NotesSyncStatus
import app.komnibus.engine.notes.PartyActivityItem
import app.komnibus.engine.notes.PartnerSeriesProgressUi
import app.komnibus.engine.notes.PartyQrCodec
import app.komnibus.engine.notes.PartyRosterFilter
import app.komnibus.engine.notes.PartyRosterMemberUi
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class RecentPartyNoteCardData(
    val note: PageNote,
    val sourceId: String?,
    val workId: String?,
    val entryId: String?,
    val entryKey: String?,
    val entryTitle: String?,
)

data class PartyActivityCardData(
    val item: PartyActivityItem,
    val sourceId: String?,
    val workId: String?,
    val entryId: String?,
    val entryKey: String?,
    val entryTitle: String?,
)

data class PartnerProgressCardData(
    val progress: PartnerSeriesProgressUi,
    val sourceId: String?,
    val workKey: String?,
)

data class NotesPartyUiState(
    val activeParty: NotesPartyMembership? = null,
    val syncedComicCount: Int = 0,
    val totalNoteCount: Int = 0,
    val recentNotes: List<RecentPartyNoteCardData> = emptyList(),
    val availableSharedSources: List<SharedSourceInvite> = emptyList(),
    val partyAlertsEnabled: Boolean = true,
    val hasNotificationPermission: Boolean = true,
    val isSyncingBackground: Boolean = false,
    val activityFeed: List<PartyActivityCardData> = emptyList(),
    val unreadActivityCount: Int = 0,
    val rosterMembers: List<PartyRosterMemberUi> = emptyList(),
    val sharedPartnerProgress: List<PartnerProgressCardData> = emptyList(),
    val allPartnerProgress: List<PartnerProgressCardData> = emptyList(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class NotesPartyViewModel @Inject constructor(
    private val notesDao: NotesDao,
    private val repoDao: SubscribedRepoDao,
    private val workDao: WorkDao,
    private val entryDao: EntryDao,
    private val transport: GitHubNotesTransport,
    private val syncCoordinator: NotesSyncCoordinator,
    private val alertManager: NotesPartyAlertManager,
    private val preferencesRepository: UserPreferencesRepository,
    private val comicIdentityResolver: ComicIdentityResolver,
) : ViewModel() {

    private val busyFlow = MutableStateFlow(false)
    private val statusFlow = MutableStateFlow<String?>(null)
    private val permissionRefreshTick = MutableStateFlow(0)

    private val partyStatsFlow = notesDao.observeActiveParty().flatMapLatest { party ->
        if (party == null) {
            flowOf(Triple(null, 0, 0))
        } else {
            combine(
                notesDao.observeSyncedComicCount(party.partyId),
                notesDao.observeTotalNoteCount(party.partyId),
            ) { comics, total ->
                Triple(party.toDomain(), comics, total)
            }
        }
    }

    private data class PartyMetaBundle(
        val busy: Boolean,
        val msg: String?,
        val alertsOn: Boolean,
        val cachedRoster: app.komnibus.engine.notes.CachedPartyRoster,
        val syncStatus: NotesSyncStatus,
        val activity: List<PartyActivityItem>,
        val hasNotifPerm: Boolean,
    )

    private val metaBundleFlow = combine(
        combine(busyFlow, statusFlow, preferencesRepository.preferences, syncCoordinator.roster) { busy, msg, prefs, cachedRoster ->
            Triple(busy, msg, prefs.partyAlertsEnabled) to cachedRoster
        },
        combine(syncCoordinator.status, alertManager.activityFeed, permissionRefreshTick) { syncStatus, activity, _ ->
            Triple(syncStatus, activity, alertManager.hasNotificationPermission())
        },
    ) { (triple, cachedRoster), (syncStatus, activity, hasPerm) ->
        PartyMetaBundle(
            busy = triple.first,
            msg = triple.second,
            alertsOn = triple.third,
            cachedRoster = cachedRoster,
            syncStatus = syncStatus,
            activity = activity,
            hasNotifPerm = hasPerm,
        )
    }

    val uiState: StateFlow<NotesPartyUiState> = combine(
        partyStatsFlow,
        notesDao.observeRecentNotes(10),
        workDao.observeAll(),
        repoDao.observeAll(),
        metaBundleFlow,
    ) { (party, comicCount, noteCount), recentNotes, works, repos, meta ->
        val worksByNorm = works.associateBy { it.title.lowercase().trim() }
        val worksBySeriesKey = works.associateBy {
            comicIdentityResolver.computeCanonicalIssueKey(it.title, "", null).substringBefore("#")
        }
        val entriesAll = entryDao.getAll()
        val entriesByWorkId = entriesAll.groupBy { it.workId }

        val cards = recentNotes.map { nEntity ->
            val note = nEntity.toDomain()
            val seriesKey = note.canonicalIssueKey.substringBefore("#")
            val work = worksByNorm[note.seriesTitle.lowercase().trim()]
                ?: worksBySeriesKey[seriesKey]
                ?: works.firstOrNull {
                    val wk = comicIdentityResolver.computeCanonicalIssueKey(it.title, "", null).substringBefore("#")
                    wk.isNotBlank() && note.canonicalIssueKey.startsWith("$wk#")
                }
            val matchedEntry = work?.let { w ->
                entriesByWorkId[w.id].orEmpty().firstOrNull { e ->
                    comicIdentityResolver.computeCanonicalIssueKey(w.title, e.title, e.number) == note.canonicalIssueKey
                }
            }
            RecentPartyNoteCardData(
                note = note,
                sourceId = work?.sourceId,
                workId = work?.id,
                entryId = matchedEntry?.id,
                entryKey = matchedEntry?.sourceKey,
                entryTitle = matchedEntry?.title ?: note.issueLabel,
            )
        }

        val activityCards = meta.activity.map { act ->
            val seriesKey = act.canonicalIssueKey.substringBefore("#")
            val work = worksByNorm[act.seriesTitle.lowercase().trim()]
                ?: (if (seriesKey.isNotBlank()) worksBySeriesKey[seriesKey] else null)
            val matchedEntry = work?.let { w ->
                entriesByWorkId[w.id].orEmpty().firstOrNull { e ->
                    act.canonicalIssueKey.isNotBlank() &&
                        comicIdentityResolver.computeCanonicalIssueKey(w.title, e.title, e.number) == act.canonicalIssueKey
                }
            }
            PartyActivityCardData(
                item = act,
                sourceId = work?.sourceId,
                workId = work?.id,
                entryId = matchedEntry?.id,
                entryKey = matchedEntry?.sourceKey,
                entryTitle = matchedEntry?.title ?: act.issueLabel.ifBlank { act.seriesTitle },
            )
        }

        val shareableRepos = repos.map { r ->
            SharedSourceInvite(kind = "REPO", name = r.name, url = r.indexUrl, repoKind = r.kind)
        }

        val myStartedKeys = entriesAll
            .filter { it.isRead || it.lastPageRead > 0 }
            .mapNotNull { e ->
                val w = works.firstOrNull { it.id == e.workId } ?: return@mapNotNull null
                comicIdentityResolver.computeCanonicalIssueKey(w.title, e.title, e.number)
            }.toSet()

        val myKnownSeriesKeys = buildSet {
            works.forEach { w ->
                val key = comicIdentityResolver.computeCanonicalIssueKey(w.title, "", null).substringBefore("#")
                if (key.isNotBlank()) add(key)
            }
            myStartedKeys.forEach { k ->
                val key = k.substringBefore("#")
                if (key.isNotBlank()) add(key)
            }
        }

        val roster = if (party != null) {
            PartyRosterFilter.buildSpoilerSafeRoster(
                myAuthorId = party.authorId,
                myDisplayName = party.displayName,
                myPinColorHex = party.pinColorHex,
                myStartedCanonicalKeys = myStartedKeys,
                manifestMembers = meta.cachedRoster.members,
                partnerProgress = meta.cachedRoster.partnerProgress,
            )
        } else emptyList()

        val sharedPartnerProgress = if (party != null) {
            PartyRosterFilter.buildPartnerSeriesProgress(
                myAuthorId = party.authorId,
                myKnownSeriesKeys = myKnownSeriesKeys,
                manifestMembers = meta.cachedRoster.members,
                partnerProgress = meta.cachedRoster.partnerProgress,
                includeAllSeries = false,
            ).map { prog ->
                val work = worksBySeriesKey[prog.seriesKey] ?: worksByNorm[prog.seriesTitle.lowercase().trim()]
                PartnerProgressCardData(progress = prog, sourceId = work?.sourceId, workKey = work?.sourceKey)
            }
        } else emptyList()

        val allPartnerProgress = if (party != null) {
            PartyRosterFilter.buildPartnerSeriesProgress(
                myAuthorId = party.authorId,
                myKnownSeriesKeys = myKnownSeriesKeys,
                manifestMembers = meta.cachedRoster.members,
                partnerProgress = meta.cachedRoster.partnerProgress,
                includeAllSeries = true,
            ).map { prog ->
                val work = worksBySeriesKey[prog.seriesKey] ?: worksByNorm[prog.seriesTitle.lowercase().trim()]
                PartnerProgressCardData(progress = prog, sourceId = work?.sourceId, workKey = work?.sourceKey)
            }
        } else emptyList()

        NotesPartyUiState(
            activeParty = party,
            syncedComicCount = comicCount,
            totalNoteCount = noteCount,
            recentNotes = cards,
            availableSharedSources = shareableRepos,
            partyAlertsEnabled = meta.alertsOn,
            hasNotificationPermission = meta.hasNotifPerm,
            isSyncingBackground = meta.syncStatus is NotesSyncStatus.Syncing,
            activityFeed = activityCards,
            unreadActivityCount = activityCards.count { !it.item.isRead },
            rosterMembers = roster,
            sharedPartnerProgress = sharedPartnerProgress,
            allPartnerProgress = allPartnerProgress,
            isBusy = meta.busy,
            statusMessage = meta.msg,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, NotesPartyUiState())

    fun createParty(
        partyName: String,
        displayName: String,
        colorHex: Long,
        repoSpec: String,
        githubToken: String,
        includeSharedSources: Boolean,
    ) {
        val parts = repoSpec.trim().removePrefix("https://github.com/").trim('/').split('/')
        if (parts.size < 2) {
            statusFlow.value = "Enter repo as owner/repo (e.g. username/komnibus-notes)."
            return
        }
        val owner = parts[0].trim()
        val repo = parts[1].trim().removeSuffix(".git")
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            busyFlow.value = true
            statusFlow.value = "Verifying GitHub repository…"
            val shared = if (includeSharedSources) uiState.value.availableSharedSources else emptyList()
            val draft = NotesPartyMembership(
                partyId = UUID.randomUUID().toString().take(12),
                partyName = partyName,
                repoOwner = owner,
                repoName = repo,
                branch = "main",
                githubToken = githubToken.trim(),
                authorId = UUID.randomUUID().toString().take(10),
                rejoinCode = GitHubNotesTransport.generateRejoinCode(displayName),
                displayName = displayName,
                pinColorHex = colorHex,
                isActive = true,
                sharedSources = shared,
                createdAtEpochMs = now,
            )
            transport.verifyAndInitRepo(draft)
                .onSuccess { initialized ->
                    notesDao.deactivateAllParties()
                    notesDao.upsertParty(initialized.toEntity())
                    alertManager.clearActivityFeed()
                    syncCoordinator.clearRosterCache()
                    if (uiState.value.partyAlertsEnabled) alertManager.schedulePeriodicCheck()
                    statusFlow.value = "Party created! Your rejoin code is ${initialized.rejoinCode}."
                    syncCoordinator.syncNow(minIntervalMs = 0L, scheduleRetryOnFailure = false)
                }
                .onFailure { err ->
                    statusFlow.value = err.message ?: "Could not initialize GitHub repo."
                }
            busyFlow.value = false
        }
    }

    fun joinParty(
        inviteInput: String,
        displayName: String,
        colorHex: Long,
        tokenOverride: String,
    ) {
        val payload = PartyQrCodec.decodeInviteUri(inviteInput).getOrElse { err ->
            statusFlow.value = err.message ?: "Invalid party invite link or QR."
            return
        }
        val resolvedToken = tokenOverride.ifBlank { payload.token }.trim()
        if (resolvedToken.isBlank()) {
            statusFlow.value = "This invite requires a GitHub token to join."
            return
        }
        viewModelScope.launch {
            busyFlow.value = true
            statusFlow.value = "Joining ${payload.partyName}…"
            val draft = NotesPartyMembership(
                partyId = payload.partyId,
                partyName = payload.partyName,
                repoOwner = payload.repoOwner,
                repoName = payload.repoName,
                branch = payload.branch.ifBlank { "main" },
                githubToken = resolvedToken,
                authorId = UUID.randomUUID().toString().take(10),
                rejoinCode = GitHubNotesTransport.generateRejoinCode(displayName),
                displayName = displayName,
                pinColorHex = colorHex,
                isActive = true,
                sharedSources = payload.sharedSources,
                createdAtEpochMs = System.currentTimeMillis(),
            )
            transport.verifyAndInitRepo(draft)
                .onSuccess { joined ->
                    notesDao.deactivateAllParties()
                    notesDao.upsertParty(joined.toEntity())
                    alertManager.clearActivityFeed()
                    syncCoordinator.clearRosterCache()
                    if (uiState.value.partyAlertsEnabled) alertManager.schedulePeriodicCheck()
                    // Auto-import any shared repository sources bundled in the Party invite
                    val existingUrls = repoDao.observeAll().first().map { "${it.kind}:${it.indexUrl}" }.toSet()
                    var importedSources = 0
                    for (src in joined.sharedSources) {
                        val kind = src.repoKind ?: continue
                        if ("$kind:${src.url}" !in existingUrls && src.url.startsWith("http")) {
                            repoDao.upsert(
                                app.komnibus.core.database.entity.SubscribedRepoEntity(
                                    id = UUID.randomUUID().toString().take(12),
                                    kind = kind,
                                    name = src.name.ifBlank { "Shared Source" },
                                    indexUrl = src.url,
                                    enabled = true,
                                    lastSyncedEpochMs = null,
                                ),
                            )
                            importedSources += 1
                        }
                    }
                    val report = syncCoordinator.syncNow(minIntervalMs = 0L, scheduleRetryOnFailure = false).getOrNull()
                    val sourceNote = if (importedSources > 0) " • Added $importedSources shared source(s)" else ""
                    statusFlow.value = "Joined! Rejoin code: ${joined.rejoinCode}" +
                        (report?.let { " • Pulled ${it.pulledFiles} file(s)" } ?: "") + sourceNote + "."
                }
                .onFailure { err ->
                    statusFlow.value = err.message ?: "Could not join party."
                }
            busyFlow.value = false
        }
    }

    fun rejoinParty(
        repoSpec: String,
        githubToken: String,
        rejoinCode: String,
    ) {
        val parts = repoSpec.trim().removePrefix("https://github.com/").trim('/').split('/')
        if (parts.size < 2) {
            statusFlow.value = "Enter repo as owner/repo."
            return
        }
        val owner = parts[0].trim()
        val repo = parts[1].trim().removeSuffix(".git")
        val code = rejoinCode.trim().uppercase()
        viewModelScope.launch {
            busyFlow.value = true
            statusFlow.value = "Looking up $code in $owner/$repo…"
            val manifest = transport.fetchPartyManifest(owner, repo, "main", githubToken).getOrElse { err ->
                statusFlow.value = err.message ?: "Could not read party manifest."
                busyFlow.value = false
                return@launch
            }
            val member: PartyMemberProfile = transport.fetchMemberRejoinProfile(owner, repo, "main", githubToken, code)
                .getOrElse { err ->
                    statusFlow.value = err.message ?: "Rejoin code $code not found."
                    busyFlow.value = false
                    return@launch
                }
            val membership = NotesPartyMembership(
                partyId = manifest.partyId,
                partyName = manifest.partyName,
                repoOwner = owner,
                repoName = repo,
                branch = "main",
                githubToken = githubToken.trim(),
                authorId = member.authorId,
                rejoinCode = member.rejoinCode,
                displayName = member.displayName,
                pinColorHex = member.pinColorHex,
                isActive = true,
                sharedSources = manifest.sharedSources,
                createdAtEpochMs = member.joinedAtEpochMs,
            )
            notesDao.deactivateAllParties()
            notesDao.upsertParty(membership.toEntity())
            alertManager.clearActivityFeed()
            syncCoordinator.clearRosterCache()
            if (uiState.value.partyAlertsEnabled) alertManager.schedulePeriodicCheck()
            val report = syncCoordinator.syncNow(minIntervalMs = 0L, scheduleRetryOnFailure = false).getOrNull()
            statusFlow.value = "Welcome back, ${member.displayName}! Pulled ${report?.pulledFiles ?: 0} comic file(s)."
            busyFlow.value = false
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            busyFlow.value = true
            statusFlow.value = "Syncing with GitHub…"
            syncCoordinator.syncNow(minIntervalMs = 0L, scheduleRetryOnFailure = true)
                .onSuccess { r ->
                    statusFlow.value = if (r.notModifiedTree && r.pushedFiles == 0) {
                        "Already up to date (304 • 0 API quota used)."
                    } else {
                        "Synced! Pulled ${r.pulledFiles}, pushed ${r.pushedFiles} file(s)."
                    }
                }
                .onFailure { err ->
                    statusFlow.value = err.message ?: "Sync failed — notes stay safe locally."
                }
            busyFlow.value = false
        }
    }

    fun setPartyAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            alertManager.setAlertsEnabled(enabled, hasActiveParty = uiState.value.activeParty != null)
            statusFlow.value = if (enabled) {
                "Spoiler-free read-ahead & note alerts enabled."
            } else {
                "Party alerts paused."
            }
        }
    }

    fun refreshNotificationPermission() {
        permissionRefreshTick.value += 1
    }

    fun markActivityRead(id: String) {
        alertManager.markActivityRead(id)
    }

    fun markAllActivityRead() {
        alertManager.markAllActivityRead()
    }

    fun sendTestPartyAlert() {
        permissionRefreshTick.value += 1
        val posted = alertManager.sendTestNotification()
        statusFlow.value = if (posted) {
            "Test alert sent — check your notification shade!"
        } else {
            "Allow notification permission for Komnibus first."
        }
    }

    fun updatePartyToken(rawTokenOrInvite: String) {
        viewModelScope.launch {
            val party = notesDao.getActiveParty() ?: return@launch
            val trimmed = rawTokenOrInvite.trim()
            val inviteToken = PartyQrCodec.decodeInviteUri(trimmed).getOrNull()?.token?.trim().orEmpty()
            val resolvedToken = inviteToken.ifBlank { trimmed }
            if (resolvedToken.isBlank()) {
                statusFlow.value = "Paste a valid GitHub fine-grained token or scan a Party QR."
                return@launch
            }
            busyFlow.value = true
            statusFlow.value = "Updating GitHub token & syncing…"
            notesDao.updatePartyToken(party.partyId, resolvedToken)
            syncCoordinator.clearRosterCache()
            syncCoordinator.syncNow(minIntervalMs = 0L, scheduleRetryOnFailure = false)
                .onSuccess { r ->
                    statusFlow.value = "Token updated! Pulled ${r.pulledFiles}, pushed ${r.pushedFiles} file(s)."
                }
                .onFailure { err ->
                    statusFlow.value = err.message ?: "Token saved, but sync failed."
                }
            busyFlow.value = false
        }
    }

    fun leaveParty() {
        viewModelScope.launch {
            notesDao.deactivateAllParties()
            alertManager.cancelPeriodicCheck()
            alertManager.clearActivityFeed()
            syncCoordinator.clearRosterCache()
            statusFlow.value = "Disconnected from party. Your local notes remain safe on device."
        }
    }
}
