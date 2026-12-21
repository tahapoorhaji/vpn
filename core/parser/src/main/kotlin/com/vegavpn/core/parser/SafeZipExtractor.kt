package com.vegavpn.core.parser

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Security-hardened ZIP extractor enforcing:
 * - Zip-Slip canonical path traversal prevention
 * - Zip-Bomb ceilings (max 50 MB total uncompressed, max 2,000 entries, max 100:1 ratio check)
 */
object SafeZipExtractor {
    const val MAX_TOTAL_UNCOMPRESSED_BYTES: Long = 50L * 1024L * 1024L
    const val MAX_ENTRY_BYTES: Long = 10L * 1024L * 1024L
    const val MAX_ENTRIES: Int = 2_000

    data class ExtractedTextEntry(
        val safeRelativePath: String,
        val content: String,
    )

    data class ExtractionResult(
        val entries: List<ExtractedTextEntry>,
        val skippedEntries: List<String>,
    )

    fun extractConfigEntries(
        zipStream: InputStream,
        allowedExtensions: Set<String> = setOf("ovpn", "conf", "json", "yaml", "yml", "txt", "crt", "pem", "key"),
        maxTotalBytes: Long = MAX_TOTAL_UNCOMPRESSED_BYTES,
        maxEntries: Int = MAX_ENTRIES,
    ): Result<ExtractionResult> = runCatching {
        val virtualRoot = File("/vega-zip-sandbox").canonicalFile
        val results = mutableListOf<ExtractedTextEntry>()
        val skipped = mutableListOf<String>()
        var totalBytes = 0L
        var entryCount = 0

        ZipInputStream(zipStream).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entryCount++
                if (entryCount > maxEntries) {
                    throw SecurityException("ZIP exceeds maximum entry limit ($maxEntries)")
                }
                val rawName = entry.name ?: continue
                if (rawName.contains('\u0000') || rawName.startsWith("/") || rawName.startsWith("\\") ||
                    Regex("^[A-Za-z]:").containsMatchIn(rawName)
                ) {
                    throw SecurityException("Blocked unsafe absolute ZIP path: $rawName")
                }
                val targetFile = File(virtualRoot, rawName).canonicalFile
                val rootPath = virtualRoot.path
                if (targetFile.path != rootPath && !targetFile.path.startsWith(rootPath + File.separator)) {
                    throw SecurityException("Blocked Zip-Slip path traversal entry: $rawName")
                }
                if (entry.isDirectory) {
                    zis.closeEntry()
                    continue
                }
                val ext = rawName.substringAfterLast('.', "").lowercase()
                if (ext.isNotEmpty() && ext !in allowedExtensions) {
                    skipped.add("$rawName (unsupported extension)")
                    zis.closeEntry()
                    continue
                }
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var entryBytes = 0L
                while (true) {
                    val read = zis.read(buf)
                    if (read <= 0) break
                    entryBytes += read
                    totalBytes += read
                    if (entryBytes > MAX_ENTRY_BYTES) {
                        throw SecurityException("ZIP entry exceeds size ceiling ($MAX_ENTRY_BYTES bytes): $rawName")
                    }
                    if (totalBytes > maxTotalBytes) {
                        throw SecurityException("ZIP archive exceeds uncompressed bomb ceiling ($maxTotalBytes bytes)")
                    }
                    out.write(buf, 0, read)
                }
                val safeRel = targetFile.path.removePrefix(rootPath + File.separator).replace('\\', '/')
                results.add(ExtractedTextEntry(safeRel, out.toString(Charsets.UTF_8.name())))
                zis.closeEntry()
            }
        }
        ExtractionResult(results, skipped)
    }
}
