package app.komnibus.source.local

/**
 * Natural alphanumeric comparator so "page_2.jpg" sorts before "page_10.jpg"
 * and "Issue #2" sorts before "Issue #10".
 */
object NaturalOrderComparator : Comparator<String> {
    private val chunkRegex = Regex("(\\d+|\\D+)")

    override fun compare(a: String, b: String): Int {
        val partsA = chunkRegex.findAll(a.lowercase()).map { it.value }.toList()
        val partsB = chunkRegex.findAll(b.lowercase()).map { it.value }.toList()
        val count = minOf(partsA.size, partsB.size)

        for (i in 0 until count) {
            val left = partsA[i]
            val right = partsB[i]
            if (left == right) continue

            val leftNum = left.toBigIntegerOrNull()
            val rightNum = right.toBigIntegerOrNull()
            val cmp = if (leftNum != null && rightNum != null) {
                leftNum.compareTo(rightNum)
            } else {
                left.compareTo(right)
            }
            if (cmp != 0) return cmp
        }
        return partsA.size.compareTo(partsB.size)
    }
}

internal object LocalFileRules {
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "avif", "gif", "bmp")
    private val archiveExtensions = setOf("cbz", "zip", "cbr", "rar", "cb7", "7z", "pdf")

    fun isSupportedImage(name: String): Boolean {
        val lower = name.lowercase()
        if (lower.startsWith(".") || lower.contains("__macosx/") || lower.contains("/.")) return false
        val ext = lower.substringAfterLast('.', "")
        return ext in imageExtensions
    }

    fun isSupportedArchive(name: String): Boolean {
        val lower = name.lowercase()
        if (lower.startsWith(".")) return false
        val ext = lower.substringAfterLast('.', "")
        return ext in archiveExtensions
    }

    fun mimeTypeForFileName(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "avif" -> "image/avif"
        "gif" -> "image/gif"
        "bmp" -> "image/bmp"
        else -> "application/octet-stream"
    }

    fun extractIssueNumber(fileName: String): Float? {
        val base = fileName.substringBeforeLast('.')
        val hashMatch = Regex("#(\\d+(?:\\.\\d+)?)").find(base)
        if (hashMatch != null) return hashMatch.groupValues[1].toFloatOrNull()
        val trailingMatch = Regex("(?:ch(?:apter)?|ep(?:isode)?|issue|vol(?:ume)?|v)?[\\s._-]*(\\d+(?:\\.\\d+)?)(?!.*\\d)", RegexOption.IGNORE_CASE).find(base)
        return trailingMatch?.groupValues?.getOrNull(1)?.toFloatOrNull()
    }
}
