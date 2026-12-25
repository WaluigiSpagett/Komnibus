package app.komnibus.core.model

import java.security.MessageDigest

/**
 * Deterministic 20-hex-char SHA-1 identifier shared across WorkDetail, Reading Guides,
 * Pull Lists, Reader, and Backup Importers so the same comic/issue always maps to the
 * exact same Room primary key regardless of which screen opens it first.
 */
fun String.stableKomnibusId(): String =
    MessageDigest.getInstance("SHA-1")
        .digest(toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
        .take(20)

fun stableWorkId(sourceId: String, workKey: String): String =
    "$sourceId::$workKey".stableKomnibusId()

fun stableEntryId(workId: String, entryKey: String): String =
    "$workId::$entryKey".stableKomnibusId()
