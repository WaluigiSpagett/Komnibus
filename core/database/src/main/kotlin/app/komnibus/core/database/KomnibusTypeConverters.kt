package app.komnibus.core.database

import androidx.room.TypeConverter
import app.komnibus.core.model.CanonicalIssueRef
import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.DownloadState
import app.komnibus.core.model.EntryType
import app.komnibus.core.model.GuideItemTier
import app.komnibus.core.model.InkStroke
import app.komnibus.core.model.PanelBox
import app.komnibus.core.model.PublicationStatus
import app.komnibus.core.model.PullRuleKind
import app.komnibus.core.model.ReadingMode
import app.komnibus.core.model.RepoKind
import app.komnibus.core.model.SharedSourceInvite
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val dbJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

class KomnibusTypeConverters {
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

    @TypeConverter
    fun fromInkStrokes(strokes: List<InkStroke>): String = dbJson.encodeToString(strokes)

    @TypeConverter
    fun toInkStrokes(raw: String): List<InkStroke> =
        if (raw.isBlank()) emptyList() else runCatching { dbJson.decodeFromString<List<InkStroke>>(raw) }.getOrDefault(emptyList())

    @TypeConverter
    fun fromSharedSourceInvites(sources: List<SharedSourceInvite>): String = dbJson.encodeToString(sources)

    @TypeConverter
    fun toSharedSourceInvites(raw: String): List<SharedSourceInvite> =
        if (raw.isBlank()) emptyList() else runCatching { dbJson.decodeFromString<List<SharedSourceInvite>>(raw) }.getOrDefault(emptyList())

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
