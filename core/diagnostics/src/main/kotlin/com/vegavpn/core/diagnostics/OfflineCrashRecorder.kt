package com.vegavpn.core.diagnostics

import android.content.Context
import android.os.Build
import com.vegavpn.core.model.OfflineCrashRecord
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Local-only Offline Crash Recorder (ZERO Firebase, ZERO Crashlytics, ZERO network upload).
 * Scrubs all stack traces and messages through SecretRedactor and synchronously flushes
 * `vega_last_crash.log` to disk BEFORE delegating to the previous uncaught handler so
 * real-phone startup crashes are always inspectable on the next launch.
 */
class OfflineCrashRecorder(private val context: Context) {
    private val crashDir = File(context.noBackupFilesDir, "offline_crashes").apply { mkdirs() }
    private val lastCrashFile = File(context.filesDir, LAST_CRASH_FILE_NAME)
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val maxStored = 20

    fun installUncaughtHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { record(thread.name, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun record(threadName: String, throwable: Throwable) {
        val now = System.currentTimeMillis()
        val safeThread = SecretRedactor.redact(threadName).take(64)
        val safeMsg = SecretRedactor.redact(throwable.message.orEmpty()).take(512)
        val safeTrace = SecretRedactor.redact(throwable.stackTraceToString()).take(6144)

        // 1. Synchronously flush plain redacted forensic report to filesDir/vega_last_crash.log
        val versionName = runCatching {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            "${pi.versionName} (${if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else 0})"
        }.getOrDefault("unknown")
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US).format(Date(now))
        val textReport = buildString {
            appendLine("=== VEGA VPN OFFLINE CRASH REPORT (REDACTED) ===")
            appendLine("timestamp: $ts")
            appendLine("app_version: $versionName")
            appendLine("android_api: ${Build.VERSION.SDK_INT} (${Build.VERSION.RELEASE})")
            appendLine("device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("thread: $safeThread")
            appendLine("exception: ${throwable::class.java.name}: $safeMsg")
            appendLine("--- STACK TRACE ---")
            appendLine(safeTrace)
        }
        runCatching {
            lastCrashFile.parentFile?.mkdirs()
            FileOutputStream(lastCrashFile, false).use { fos ->
                fos.write(textReport.toByteArray(StandardCharsets.UTF_8))
                fos.flush()
                fos.fd.sync()
            }
        }

        // 2. Persist structured record in offline_crashes/
        val rec = OfflineCrashRecord(
            id = UUID.randomUUID().toString(),
            timestampEpochMs = now,
            threadName = safeThread,
            exceptionType = throwable::class.java.name,
            redactedMessage = safeMsg,
            redactedStackTrace = safeTrace.take(4096),
        )
        runCatching {
            val file = File(crashDir, "${rec.timestampEpochMs}_${rec.id}.json")
            file.writeText(json.encodeToString(rec))
            pruneOld()
        }
    }

    fun readLastCrashLog(): String? = runCatching {
        if (lastCrashFile.exists() && lastCrashFile.length() > 0L) lastCrashFile.readText(StandardCharsets.UTF_8) else null
    }.getOrNull()

    fun hasLastCrashLog(): Boolean = lastCrashFile.exists() && lastCrashFile.length() > 0L

    fun clearLastCrashLog() {
        runCatching { lastCrashFile.delete() }
    }

    fun listCrashes(): List<OfflineCrashRecord> {
        return crashDir.listFiles { f -> f.extension == "json" }
            ?.sortedByDescending { it.name }
            ?.mapNotNull { file ->
                runCatching { json.decodeFromString<OfflineCrashRecord>(file.readText()) }.getOrNull()
            }
            .orEmpty()
    }

    fun clearAll() {
        clearLastCrashLog()
        crashDir.listFiles()?.forEach { it.delete() }
    }

    private fun pruneOld() {
        val files = crashDir.listFiles { f -> f.extension == "json" }
            ?.sortedByDescending { it.name } ?: return
        files.drop(maxStored).forEach { it.delete() }
    }

    companion object {
        const val LAST_CRASH_FILE_NAME = "vega_last_crash.log"
    }
}
