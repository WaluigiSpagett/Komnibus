package app.komibus.core.database

import androidx.room.TypeConverter
import app.komibus.core.model.CanonicalIssueRef
import app.komibus.core.model.ComicFormat
import app.komibus.core.model.DownloadState
import app.komibus.core.model.EntryType
import app.komibus.core.model.GuideItemTier
import app.komibus.core.model.PanelBox
import app.komibus.core.model.PublicationStatus
import app.komibus.core.model.PullRuleKind
import app.komibus.core.model.ReadingMode
import app.komibus.core.model.RepoKind
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val dbJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

class KomibusTypeConverters {
    @TypeConverter
    fun fromStringList(list: List<String>): String = dbJson.encodeToString(list)

    @TypeConverter
    fun toStringList(raw: String): List<String> =
        if (raw.isBlank()) emptyList() else dbJson.decodeFromString(raw)

    @TypeConverter
    fun fromCanonicalIssue(ref: CanonicalIssueRef): String = dbJson.encodeToString(ref)

    @TypeConverter
    fun toCanonicalIssue(raw: String): CanonicalIssueRef = dbJson.decodeFromString(raw)

    @TypeConverter
    fun fromPanelBoxes(boxes: List<PanelBox>): String = dbJson.encodeToString(boxes)

    @TypeConverter
    fun toPanelBoxes(raw: String): List<PanelBox> =
        if (raw.isBlank()) emptyList() else dbJson.decodeFromString(raw)

    @TypeConverter fun fromComicFormat(v: ComicFormat): String = v.name
    @TypeConverter fun toComicFormat(v: String): ComicFormat = ComicFormat.valueOf(v)

    @TypeConverter fun fromReadingMode(v: ReadingMode?): String? = v?.name
    @TypeConverter fun toReadingMode(v: String?): ReadingMode? = v?.let(ReadingMode::valueOf)

    @TypeConverter fun fromEntryType(v: EntryType): String = v.name
    @TypeConverter fun toEntryType(v: String): EntryType = EntryType.valueOf(v)

    @TypeConverter fun fromPublicationStatus(v: PublicationStatus): String = v.name
    @TypeConverter fun toPublicationStatus(v: String): PublicationStatus = PublicationStatus.valueOf(v)

    @TypeConverter fun fromDownloadState(v: DownloadState): String = v.name
    @TypeConverter fun toDownloadState(v: String): DownloadState = DownloadState.valueOf(v)

    @TypeConverter fun fromGuideItemTier(v: GuideItemTier): String = v.name
    @TypeConverter fun toGuideItemTier(v: String): GuideItemTier = GuideItemTier.valueOf(v)

    @TypeConverter fun fromPullRuleKind(v: PullRuleKind): String = v.name
    @TypeConverter fun toPullRuleKind(v: String): PullRuleKind = PullRuleKind.valueOf(v)

    @TypeConverter fun fromRepoKind(v: RepoKind): String = v.name
    @TypeConverter fun toRepoKind(v: String): RepoKind = RepoKind.valueOf(v)
}
