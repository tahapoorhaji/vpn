package com.vegavpn.core.diagnostics

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class LogLevel(val short: String) {
    DEBUG("D"),
    INFO("I"),
    WARN("W"),
    ERROR("E"),
}

@Immutable
data class DiagnosticLogEntry(
    val id: Long,
    val timestampEpochMs: Long,
    val level: LogLevel,
    val tag: String,
    val message: String,
)

/**
 * Bounded in-memory ring buffer logger with mandatory SecretRedactor scrubbing.
 * Safe for low-RAM devices (default max 1,000 entries, oldest dropped automatically).
 */
class VegaLogBuffer(
    private val maxEntries: Int = 1000,
) {
    private val lock = Any()
    private val nextId = AtomicLong(1L)
    private val ring = ArrayDeque<DiagnosticLogEntry>(maxEntries)
    private val _entriesFlow = MutableStateFlow<ImmutableList<DiagnosticLogEntry>>(persistentListOf())
    val entriesFlow: StateFlow<ImmutableList<DiagnosticLogEntry>> = _entriesFlow.asStateFlow()

    fun log(level: LogLevel, tag: String, message: String) {
        val safeTag = SecretRedactor.redact(tag).take(32)
        val safeMsg = SecretRedactor.redact(message).take(1024)
        val entry = DiagnosticLogEntry(
            id = nextId.getAndIncrement(),
            timestampEpochMs = System.currentTimeMillis(),
            level = level,
            tag = safeTag,
            message = safeMsg,
        )
        val snapshot = synchronized(lock) {
            if (ring.size >= maxEntries) {
                ring.removeFirst()
            }
            ring.addLast(entry)
            ring.toImmutableList()
        }
        _entriesFlow.value = snapshot
    }

    fun d(tag: String, message: String) = log(LogLevel.DEBUG, tag, message)
    fun i(tag: String, message: String) = log(LogLevel.INFO, tag, message)
    fun w(tag: String, message: String) = log(LogLevel.WARN, tag, message)
    fun e(tag: String, message: String, throwable: Throwable? = null) {
        val full = if (throwable != null) "$message | ${throwable::class.java.simpleName}: ${throwable.message}" else message
        log(LogLevel.ERROR, tag, full)
    }

    fun clear() {
        synchronized(lock) { ring.clear() }
        _entriesFlow.value = persistentListOf()
    }

    fun exportRedactedText(headerInfo: Map<String, String> = emptyMap()): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        val snapshot = synchronized(lock) { ring.toList() }
        return buildString {
            appendLine("=== VEGA VPN DIAGNOSTIC BUNDLE (REDACTED) ===")
            appendLine("exported_at=${fmt.format(Date())}")
            headerInfo.forEach { (k, v) ->
                appendLine("${SecretRedactor.redact(k)}=${SecretRedactor.redact(v)}")
            }
            appendLine("--- LOGS (${snapshot.size} entries) ---")
            snapshot.forEach { entry ->
                appendLine("${fmt.format(Date(entry.timestampEpochMs))} [${entry.level.short}/${entry.tag}] ${entry.message}")
            }
        }
    }

    fun size(): Int = synchronized(lock) { ring.size }
}
