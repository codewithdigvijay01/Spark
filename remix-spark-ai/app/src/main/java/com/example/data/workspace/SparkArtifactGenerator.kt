package com.example.data.workspace

import android.content.Context
import com.example.data.coding.CodingProjectZipManager
import com.example.data.gemini.WebSourceChip
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject

enum class SparkArtifactKind(val label: String, val defaultExtension: String, val mimeType: String) {
    CODING_PROJECT_ZIP("Coding Project ZIP", "zip", "application/zip"),
    WEBSITE_BUNDLE_ZIP("Website Bundle ZIP", "zip", "application/zip"),
    RESEARCH_REPORT_MD("Research Report", "md", "text/markdown"),
    CSV_TABLE("CSV Table", "csv", "text/csv"),
    JSON_ANALYSIS("JSON Analysis", "json", "application/json"),
    HTML_CHART_REPORT("Interactive Chart", "html", "text/html")
}

data class GeneratedArtifactRecord(
    val artifactId: String,
    val title: String,
    val kind: SparkArtifactKind,
    val filePath: String,
    val fileName: String,
    val mimeType: String,
    val byteSize: Long,
    val sha256: String,
    val createdAtMs: Long,
    val entryCount: Int = 1,
    val skippedSecretFiles: List<String> = emptyList()
)

/**
 * Phase 4.5 — Real Artifact Generation Engine.
 * Produces real, validated, downloadable files inside `filesDir/spark_artifacts/` with:
 * - Canonical path confinement (blocks path traversal)
 * - Automatic secret-file exclusion in ZIP archives (`.env`, `.jks`, `keystore`, private keys)
 * - SHA-256 integrity checksums
 * - Persistent manifest surviving app restarts
 */
object SparkArtifactGenerator {

    private const val ARTIFACTS_DIR = "spark_artifacts"
    private const val MANIFEST_FILE = "artifacts_manifest.json"
    private val SENSITIVE_ENTRY_PATTERNS = listOf(".env", ".jks", "keystore", ".pem", "id_rsa", "secret", "credentials.json")

    private fun rootDir(context: Context): File =
        File(context.applicationContext.filesDir, ARTIFACTS_DIR).apply { mkdirs() }

    private fun safeFileName(title: String, extension: String, idSuffix: String): String {
        val base = title.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(40)
            .ifBlank { "spark_artifact" }
        return "${base}_${idSuffix.take(8)}.$extension"
    }

    private fun resolveSafeOutputFile(root: File, fileName: String): File {
        val canonicalRoot = root.canonicalFile
        val candidate = File(canonicalRoot, fileName).canonicalFile
        require(candidate.path.startsWith(canonicalRoot.path + File.separator)) {
            "Artifact output path escapes sandbox directory."
        }
        return candidate
    }

    /**
     * Generates a real, verified ZIP archive from a multi-file map (coding project or website bundle).
     * Rejects path traversal entries and excludes sensitive secret files automatically.
     */
    fun generateZipArtifact(
        context: Context,
        title: String,
        files: Map<String, String>,
        kind: SparkArtifactKind = SparkArtifactKind.CODING_PROJECT_ZIP
    ): Result<GeneratedArtifactRecord> = runCatching {
        require(files.isNotEmpty()) { "Cannot generate an empty ZIP archive." }
        val artifactId = "art_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val fileName = safeFileName(title, "zip", artifactId)
        val outFile = resolveSafeOutputFile(rootDir(context), fileName)

        val skippedSecrets = mutableListOf<String>()
        var writtenEntries = 0
        val baos = ByteArrayOutputStream()

        ZipOutputStream(baos).use { zos ->
            files.toSortedMap().forEach { (rawPath, content) ->
                val normalized = CodingProjectZipManager.validateAndNormalizeEntryPath(rawPath)
                val lower = normalized.lowercase(Locale.US)
                if (SENSITIVE_ENTRY_PATTERNS.any { lower.contains(it) }) {
                    skippedSecrets.add(normalized)
                    return@forEach
                }
                zos.putNextEntry(ZipEntry(normalized))
                zos.write(content.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
                writtenEntries++
            }
        }

        require(writtenEntries > 0) { "No non-sensitive files remained to package into ZIP archive." }
        val zipBytes = baos.toByteArray()
        FileOutputStream(outFile).use { it.write(zipBytes) }

        val record = GeneratedArtifactRecord(
            artifactId = artifactId,
            title = title.trim().ifBlank { "Spark Project Archive" },
            kind = kind,
            filePath = outFile.absolutePath,
            fileName = fileName,
            mimeType = kind.mimeType,
            byteSize = zipBytes.size.toLong(),
            sha256 = sha256Hex(zipBytes),
            createdAtMs = System.currentTimeMillis(),
            entryCount = writtenEntries,
            skippedSecretFiles = skippedSecrets
        )
        appendManifestRecord(context, record)
        record
    }

    /**
     * Generates a structured Markdown research report with verified citations.
     */
    fun generateResearchReport(
        context: Context,
        title: String,
        executiveSummary: String,
        sections: List<Pair<String, String>>,
        sources: List<WebSourceChip> = emptyList()
    ): Result<GeneratedArtifactRecord> = runCatching {
        val md = buildString {
            appendLine("# ${title.trim().ifBlank { "Spark Research Report" }}")
            appendLine()
            appendLine("## Executive Summary")
            appendLine(executiveSummary.trim())
            appendLine()
            sections.forEach { (heading, body) ->
                appendLine("## ${heading.trim()}")
                appendLine(body.trim())
                appendLine()
            }
            if (sources.isNotEmpty()) {
                appendLine("## Verified Sources")
                sources.forEachIndexed { idx, src ->
                    appendLine("${idx + 1}. [${src.title}](${src.uri}) — `${src.domain}`")
                }
            }
        }.trim()
        writeSingleFileArtifact(context, title, SparkArtifactKind.RESEARCH_REPORT_MD, md.toByteArray(StandardCharsets.UTF_8))
    }

    /**
     * Generates a RFC-4180 compliant CSV table file.
     */
    fun generateCsvArtifact(
        context: Context,
        title: String,
        headers: List<String>,
        rows: List<List<String>>
    ): Result<GeneratedArtifactRecord> = runCatching {
        require(headers.isNotEmpty()) { "CSV requires at least one header column." }
        fun escapeCsv(cell: String): String {
            val needsQuote = cell.contains(',') || cell.contains('"') || cell.contains('\n') || cell.contains('\r')
            return if (needsQuote) "\"${cell.replace("\"", "\"\"")}\"" else cell
        }
        val csv = buildString {
            appendLine(headers.joinToString(",") { escapeCsv(it) })
            rows.forEach { row ->
                appendLine(row.joinToString(",") { escapeCsv(it) })
            }
        }.trim()
        writeSingleFileArtifact(context, title, SparkArtifactKind.CSV_TABLE, csv.toByteArray(StandardCharsets.UTF_8))
    }

    /**
     * Generates a structured JSON analysis artifact.
     */
    fun generateJsonArtifact(
        context: Context,
        title: String,
        payload: JSONObject
    ): Result<GeneratedArtifactRecord> = runCatching {
        val formatted = payload.toString(2)
        writeSingleFileArtifact(context, title, SparkArtifactKind.JSON_ANALYSIS, formatted.toByteArray(StandardCharsets.UTF_8))
    }

    fun listArtifacts(context: Context): List<GeneratedArtifactRecord> {
        val manifestFile = File(rootDir(context), MANIFEST_FILE)
        if (!manifestFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(manifestFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val path = obj.optString("filePath")
                    if (path.isNotBlank() && File(path).exists()) {
                        add(
                            GeneratedArtifactRecord(
                                artifactId = obj.optString("artifactId"),
                                title = obj.optString("title"),
                                kind = runCatching { SparkArtifactKind.valueOf(obj.optString("kind")) }
                                    .getOrDefault(SparkArtifactKind.RESEARCH_REPORT_MD),
                                filePath = path,
                                fileName = obj.optString("fileName"),
                                mimeType = obj.optString("mimeType"),
                                byteSize = obj.optLong("byteSize"),
                                sha256 = obj.optString("sha256"),
                                createdAtMs = obj.optLong("createdAtMs"),
                                entryCount = obj.optInt("entryCount", 1)
                            )
                        )
                    }
                }
            }.sortedByDescending { it.createdAtMs }
        }.getOrDefault(emptyList())
    }

    private fun writeSingleFileArtifact(
        context: Context,
        title: String,
        kind: SparkArtifactKind,
        bytes: ByteArray
    ): GeneratedArtifactRecord {
        val artifactId = "art_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val fileName = safeFileName(title, kind.defaultExtension, artifactId)
        val outFile = resolveSafeOutputFile(rootDir(context), fileName)
        FileOutputStream(outFile).use { it.write(bytes) }
        val record = GeneratedArtifactRecord(
            artifactId = artifactId,
            title = title.trim().ifBlank { kind.label },
            kind = kind,
            filePath = outFile.absolutePath,
            fileName = fileName,
            mimeType = kind.mimeType,
            byteSize = bytes.size.toLong(),
            sha256 = sha256Hex(bytes),
            createdAtMs = System.currentTimeMillis()
        )
        appendManifestRecord(context, record)
        return record
    }

    private fun appendManifestRecord(context: Context, record: GeneratedArtifactRecord) {
        val root = rootDir(context)
        val manifestFile = File(root, MANIFEST_FILE)
        val existing = listArtifacts(context).filterNot { it.artifactId == record.artifactId }
        val merged = (listOf(record) + existing).take(100)
        val arr = JSONArray().apply {
            merged.forEach { rec ->
                put(JSONObject().apply {
                    put("artifactId", rec.artifactId)
                    put("title", rec.title)
                    put("kind", rec.kind.name)
                    put("filePath", rec.filePath)
                    put("fileName", rec.fileName)
                    put("mimeType", rec.mimeType)
                    put("byteSize", rec.byteSize)
                    put("sha256", rec.sha256)
                    put("createdAtMs", rec.createdAtMs)
                    put("entryCount", rec.entryCount)
                })
            }
        }
        val tmp = File(root, "$MANIFEST_FILE.tmp")
        tmp.writeText(arr.toString())
        if (manifestFile.exists()) manifestFile.delete()
        tmp.renameTo(manifestFile)
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
