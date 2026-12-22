package com.example.data.coding

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ZipExportResult(
    val includedFiles: Int,
    val excludedSecretFiles: List<String>,
    val totalBytes: Long,
    val manifestJson: String
)

data class ZipImportPreview(
    val archiveProjectName: String?,
    val archiveVersion: Int?,
    val incomingFiles: Map<String, String>,
    val diffEntries: List<CodingDiffEntry>,
    val rejectedEntries: List<String>,
    val totalUncompressedBytes: Long
)

class UnsafeZipArchiveException(message: String) : SecurityException(message)

/**
 * Part 11.10 & 11.11 — Production-hardened ZIP project export, import, validation & diff engine.
 *
 * Security invariants:
 * - Export automatically excludes secrets/credentials/keys/build artifacts and writes SHA-256 manifest.
 * - Import strictly rejects path traversal (`..`, absolute paths, Windows drive letters, null bytes),
 *   zip-bombs (entry count, per-file size, total uncompressed size), and unsafe executable/nested binaries.
 * - Never auto-executes imported code; produces a diff preview so user changes are preserved via snapshots.
 */
object CodingProjectZipManager {

    const val MANIFEST_FILE_NAME = "spark-manifest.json"
    const val MAX_IMPORT_ENTRIES = 500
    const val MAX_SINGLE_FILE_BYTES = 5L * 1024L * 1024L // 5 MB
    const val MAX_TOTAL_UNCOMPRESSED_BYTES = 25L * 1024L * 1024L // 25 MB

    private val excludedSecretPathPatterns = listOf(
        Regex("(?i)(^|/)\\.env(\\..+)?$"),
        Regex("(?i)(^|/)secrets?\\.(json|ya?ml|properties|txt|xml)$"),
        Regex("(?i)\\.(key|pem|p12|pfx|keystore|jks)$"),
        Regex("(?i)(^|/)id_(rsa|ed25519|dsa)(\\.pub)?$"),
        Regex("(?i)(^|/)local\\.properties$"),
        Regex("(?i)(^|/)(\\.git|node_modules|build|__pycache__|\\.gradle)/"),
        Regex("(?i)\\.(tmp|bak|swp)$")
    )

    private val disallowedImportExtensions = setOf(
        ".dex", ".jar", ".so", ".apk", ".aab", ".exe", ".dll", ".bin", ".zip", ".tar", ".gz"
    )

    fun sha256Hex(content: String): String = sha256Hex(content.toByteArray(Charsets.UTF_8))

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun isExcludedSecretOrTempPath(relativePath: String): Boolean {
        val normalized = relativePath.replace('\\', '/').trimStart('/')
        return excludedSecretPathPatterns.any { it.containsMatchIn(normalized) }
    }

    /**
     * Validates a ZIP entry path strictly against path traversal and unsafe characters.
     * Returns canonical normalized relative path (`dir/file.ext`), or throws [UnsafeZipArchiveException].
     */
    fun validateAndNormalizeEntryPath(rawName: String): String {
        if (rawName.isBlank()) throw UnsafeZipArchiveException("Empty ZIP entry path")
        if (rawName.contains('\u0000')) throw UnsafeZipArchiveException("Null byte in ZIP path: $rawName")
        val unix = rawName.replace('\\', '/')
        if (unix.startsWith("/") || unix.startsWith("~")) {
            throw UnsafeZipArchiveException("Absolute path blocked in ZIP: $rawName")
        }
        if (Regex("^[A-Za-z]:").containsMatchIn(unix)) {
            throw UnsafeZipArchiveException("Drive-qualified path blocked in ZIP: $rawName")
        }
        val segments = unix.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) throw UnsafeZipArchiveException("Invalid empty path segments: $rawName")
        for (seg in segments) {
            if (seg == ".." || seg == ".") {
                throw UnsafeZipArchiveException("Path traversal blocked in ZIP: $rawName")
            }
        }
        return segments.joinToString("/")
    }

    /**
     * Exports [project] into [outputStream] with preserved folder structure, `spark-manifest.json`,
     * per-file SHA-256 checksums, and automatic exclusion of secret/temp files.
     */
    fun exportProjectToZip(
        project: CodingWorkspaceProject,
        outputStream: OutputStream
    ): ZipExportResult {
        val excluded = mutableListOf<String>()
        val manifestFiles = JSONArray()
        var includedCount = 0
        var totalBytes = 0L

        val sortedPaths = project.files.keys.sorted()
        val safeFiles = mutableListOf<Pair<String, CodingFileNode>>()
        for (path in sortedPaths) {
            val node = project.files[path] ?: continue
            val normalized = validateAndNormalizeEntryPath(path)
            if (isExcludedSecretOrTempPath(normalized)) {
                excluded += normalized
                continue
            }
            safeFiles += normalized to node
            val bytes = node.content.toByteArray(Charsets.UTF_8)
            manifestFiles.put(
                JSONObject().apply {
                    put("path", normalized)
                    put("sizeBytes", bytes.size)
                    put("sha256", sha256Hex(bytes))
                }
            )
        }

        val manifestObj = JSONObject().apply {
            put("schema", "spark_coding_project_v1")
            put("projectId", project.projectId)
            put("name", project.name)
            put("version", project.version)
            put("primaryLanguage", project.primaryLanguage.id)
            put("exportedAtMillis", System.currentTimeMillis())
            put("excludedSecretFilesCount", excluded.size)
            put("files", manifestFiles)
        }
        val manifestJson = manifestObj.toString(2)

        ZipOutputStream(outputStream).use { zos ->
            // Write manifest first
            val manifestBytes = manifestJson.toByteArray(Charsets.UTF_8)
            zos.putNextEntry(ZipEntry(MANIFEST_FILE_NAME))
            zos.write(manifestBytes)
            zos.closeEntry()
            totalBytes += manifestBytes.size

            // Write all verified safe project files
            for ((normalizedPath, node) in safeFiles) {
                val bytes = node.content.toByteArray(Charsets.UTF_8)
                zos.putNextEntry(ZipEntry(normalizedPath))
                zos.write(bytes)
                zos.closeEntry()
                includedCount++
                totalBytes += bytes.size
            }
            zos.finish()
        }

        return ZipExportResult(
            includedFiles = includedCount,
            excludedSecretFiles = excluded,
            totalBytes = totalBytes,
            manifestJson = manifestJson
        )
    }

    /**
     * Reads and validates a user-selected ZIP stream, rejecting traversal/zip-bombs/unsafe binaries,
     * and builds a diff preview against [existingProject] (if any) without modifying or executing files.
     */
    fun inspectZipForImport(
        inputStream: InputStream,
        existingProject: CodingWorkspaceProject?
    ): ZipImportPreview {
        val incoming = linkedMapOf<String, String>()
        val rejected = mutableListOf<String>()
        var archiveProjectName: String? = null
        var archiveVersion: Int? = null
        var entryCount = 0
        var totalUncompressed = 0L

        ZipInputStream(inputStream).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (entry.isDirectory) {
                    zis.closeEntry()
                    continue
                }
                entryCount++
                if (entryCount > MAX_IMPORT_ENTRIES) {
                    throw UnsafeZipArchiveException("Archive exceeds maximum allowed file count ($MAX_IMPORT_ENTRIES).")
                }

                val normalized = validateAndNormalizeEntryPath(entry.name)
                val lower = normalized.lowercase()

                if (disallowedImportExtensions.any { lower.endsWith(it) }) {
                    rejected += "$normalized (blocked executable/nested archive)"
                    zis.closeEntry()
                    continue
                }

                if (isExcludedSecretOrTempPath(normalized)) {
                    rejected += "$normalized (excluded secret/temp file)"
                    zis.closeEntry()
                    continue
                }

                val baos = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var fileBytes = 0L
                while (true) {
                    val read = zis.read(buf)
                    if (read <= 0) break
                    fileBytes += read
                    totalUncompressed += read
                    if (fileBytes > MAX_SINGLE_FILE_BYTES) {
                        throw UnsafeZipArchiveException("File '$normalized' exceeds 5 MB safety limit.")
                    }
                    if (totalUncompressed > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                        throw UnsafeZipArchiveException("Uncompressed archive exceeds 25 MB safety limit.")
                    }
                    baos.write(buf, 0, read)
                }
                zis.closeEntry()

                val text = baos.toByteArray().toString(Charsets.UTF_8)
                if (normalized == MANIFEST_FILE_NAME) {
                    try {
                        val obj = JSONObject(text)
                        archiveProjectName = obj.optString("name").takeIf { it.isNotBlank() }
                        archiveVersion = obj.optInt("version", 0).takeIf { it > 0 }
                    } catch (_: Exception) {
                    }
                } else {
                    incoming[normalized] = text
                }
            }
        }

        val diffs = compareWithExisting(existingProject, incoming)
        return ZipImportPreview(
            archiveProjectName = archiveProjectName,
            archiveVersion = archiveVersion,
            incomingFiles = incoming,
            diffEntries = diffs,
            rejectedEntries = rejected,
            totalUncompressedBytes = totalUncompressed
        )
    }

    /**
     * Compares [incomingFiles] against [existingProject] to surface additions, modifications,
     * deletions, and conflicts cleanly before the user approves applying them.
     */
    fun compareWithExisting(
        existingProject: CodingWorkspaceProject?,
        incomingFiles: Map<String, String>
    ): List<CodingDiffEntry> {
        val currentMap = existingProject?.files?.mapValues { it.value.content }.orEmpty()
        val lastSnapshotMap = existingProject?.snapshots?.lastOrNull()?.files.orEmpty()
        val allPaths = (currentMap.keys + incomingFiles.keys).sorted()
        val diffs = mutableListOf<CodingDiffEntry>()

        for (path in allPaths) {
            val prev = currentMap[path]
            val next = incomingFiles[path]
            when {
                prev == null && next != null -> {
                    diffs += CodingDiffEntry(
                        relativePath = path,
                        kind = DiffChangeKind.ADDED,
                        previousContent = null,
                        incomingContent = next,
                        unifiedLines = computeUnifiedDiff("", next)
                    )
                }
                prev != null && next == null -> {
                    diffs += CodingDiffEntry(
                        relativePath = path,
                        kind = DiffChangeKind.DELETED,
                        previousContent = prev,
                        incomingContent = null,
                        unifiedLines = computeUnifiedDiff(prev, "")
                    )
                }
                prev != null && next != null && prev != next -> {
                    val snapshotVersion = lastSnapshotMap[path]
                    val manuallyEditedSinceSnapshot = snapshotVersion != null && snapshotVersion != prev
                    val kind = if (manuallyEditedSinceSnapshot) DiffChangeKind.CONFLICT else DiffChangeKind.MODIFIED
                    diffs += CodingDiffEntry(
                        relativePath = path,
                        kind = kind,
                        previousContent = prev,
                        incomingContent = next,
                        unifiedLines = computeUnifiedDiff(prev, next)
                    )
                }
            }
        }
        return diffs
    }

    /**
     * Lightweight deterministic line-by-line diff formatter (`+` added, `-` removed, ` ` context).
     */
    fun computeUnifiedDiff(oldText: String, newText: String, maxLines: Int = 120): List<String> {
        val oldLines = if (oldText.isEmpty()) emptyList() else oldText.lines()
        val newLines = if (newText.isEmpty()) emptyList() else newText.lines()
        val out = mutableListOf<String>()
        val maxLen = maxOf(oldLines.size, newLines.size)
        for (i in 0 until maxLen) {
            val o = oldLines.getOrNull(i)
            val n = newLines.getOrNull(i)
            when {
                o == n && o != null -> out += "  $o"
                else -> {
                    if (o != null) out += "- $o"
                    if (n != null) out += "+ $n"
                }
            }
            if (out.size >= maxLines) {
                out += "… (${maxLen - i - 1} more lines)"
                break
            }
        }
        return out
    }
}
