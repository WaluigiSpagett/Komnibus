package app.komnibus.engine.sync

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Privacy-first local crash log recorder.
 * Zero telemetry and zero network calls: uncaught exceptions are captured locally on device
 * and scrubbed before the user chooses to copy or share a bug report.
 */
object LocalCrashLogStore {
    private const val DIR_NAME = "crash_logs"
    private const val FILE_NAME = "last_crash.txt"
    private const val MAX_LOG_CHARS = 24_000

    private val secretPatterns = listOf(
        Regex("""(?i)(authorization\s*[:=]\s*)(bearer\s+|basic\s+)?[^\s,;]+"""),
        Regex("""(?i)((?:access_?token|refresh_?token|api_?key|password|secret|token)\s*[:=]\s*)[^\s&,;]+"""),
    )

    private fun logFile(context: Context): File =
        File(File(context.filesDir, DIR_NAME).apply { mkdirs() }, FILE_NAME)

    fun installUncaughtExceptionHandler(context: Context) {
        val appContext = context.applicationContext
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val timestamp = formatUtc(System.currentTimeMillis())
                val pkgInfo = runCatching {
                    appContext.packageManager.getPackageInfo(appContext.packageName, 0)
                }.getOrNull()
                val raw = buildString {
                    appendLine("Timestamp: $timestamp")
                    appendLine("Package: ${appContext.packageName}")
                    appendLine("Version: ${pkgInfo?.versionName ?: "unknown"} (${pkgInfo?.longVersionCode ?: 0})")
                    appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                    appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
                    appendLine("Thread: ${thread.name}")
                    appendLine()
                    appendLine(sw.toString())
                }
                val sanitized = sanitizeReportText(raw).take(MAX_LOG_CHARS)
                logFile(appContext).writeText(sanitized)
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    fun readLastCrashLog(context: Context): String? = runCatching {
        val f = logFile(context)
        if (f.exists() && f.length() > 0L) f.readText() else null
    }.getOrNull()

    fun lastCrashTimestampMs(context: Context): Long? = runCatching {
        val f = logFile(context)
        if (f.exists() && f.length() > 0L) f.lastModified() else null
    }.getOrNull()

    fun clearCrashLog(context: Context): Boolean = runCatching {
        val f = logFile(context)
        !f.exists() || f.delete()
    }.getOrDefault(false)

    fun buildSanitizedDebugReport(context: Context): String {
        val pkgInfo = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()
        val crash = readLastCrashLog(context)
        return buildString {
            appendLine("### Komnibus Debug Report")
            appendLine("- **Package:** `${context.packageName}`")
            appendLine("- **Version:** `${pkgInfo?.versionName ?: "unknown"}` (code `${pkgInfo?.longVersionCode ?: 0}`)")
            appendLine("- **Android:** `${Build.VERSION.RELEASE}` (API `${Build.VERSION.SDK_INT}`)")
            appendLine("- **Device:** `${Build.MANUFACTURER} ${Build.MODEL}`")
            appendLine("- **ABIs:** `${Build.SUPPORTED_ABIS.joinToString(", ")}`")
            appendLine("- **Captured At:** `${formatUtc(System.currentTimeMillis())}`")
            appendLine()
            if (crash.isNullOrBlank()) {
                appendLine("_No local crashes recorded._")
            } else {
                appendLine("#### Last Local Crash Log")
                appendLine("```text")
                appendLine(sanitizeReportText(crash).take(MAX_LOG_CHARS))
                appendLine("```")
            }
        }
    }

    fun sanitizeReportText(raw: String): String {
        var out = raw
        secretPatterns.forEach { regex ->
            out = regex.replace(out) { match ->
                "${match.groupValues[1]}[REDACTED]"
            }
        }
        return out
    }

    private fun formatUtc(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(epochMs))
    }
}
