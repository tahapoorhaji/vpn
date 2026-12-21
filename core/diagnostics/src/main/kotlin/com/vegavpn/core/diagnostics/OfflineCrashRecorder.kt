package com.vegavpn.core.diagnostics

import android.content.Context
import com.vegavpn.core.model.OfflineCrashRecord
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Local-only Offline Crash Recorder (ZERO Firebase, ZERO Crashlytics, ZERO network upload).
 * Scrubs all stack traces and messages through SecretRedactor before persisting to noBackupFilesDir.
 */
class OfflineCrashRecorder(context: Context) {
    private val crashDir = File(context.noBackupFilesDir, "offline_crashes").apply { mkdirs() }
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
        val rec = OfflineCrashRecord(
            id = UUID.randomUUID().toString(),
            timestampEpochMs = System.currentTimeMillis(),
            threadName = SecretRedactor.redact(threadName).take(64),
            exceptionType = throwable::class.java.name,
            redactedMessage = SecretRedactor.redact(throwable.message.orEmpty()).take(512),
            redactedStackTrace = SecretRedactor.redact(throwable.stackTraceToString()).take(4096),
        )
        val file = File(crashDir, "${rec.timestampEpochMs}_${rec.id}.json")
        file.writeText(json.encodeToString(rec))
        pruneOld()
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
        crashDir.listFiles()?.forEach { it.delete() }
    }

    private fun pruneOld() {
        val files = crashDir.listFiles { f -> f.extension == "json" }
            ?.sortedByDescending { it.name } ?: return
        files.drop(maxStored).forEach { it.delete() }
    }
}
