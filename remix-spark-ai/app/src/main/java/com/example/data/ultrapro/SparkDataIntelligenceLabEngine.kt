package com.example.data.ultrapro

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.pow
import kotlin.math.sqrt
import org.json.JSONArray
import org.json.JSONObject

enum class DataSourceFormat(val label: String) {
    CSV("CSV"),
    EXCEL_XLSX("Excel (.xlsx)"),
    JSON("JSON"),
    PDF("PDF"),
    SQL_DUMP("SQL Export")
}

data class ColumnStats(
    val columnName: String,
    val numericCount: Int,
    val missingCount: Int,
    val min: Double,
    val max: Double,
    val mean: Double,
    val median: Double,
    val stdDev: Double
)

data class TrendAnalysisResult(
    val metricColumn: String,
    val labelColumn: String,
    val slope: Double,
    val direction: String, // UPWARD | DOWNWARD | FLAT
    val rSquared: Double,
    val summary: String
)

data class DataChartPoint(
    val label: String,
    val value: Double
)

data class DataChartSpec(
    val title: String,
    val variant: String, // "bar" or "line"
    val xLabel: String,
    val yLabel: String,
    val points: List<DataChartPoint>
)

data class SqlQueryResult(
    val query: String,
    val columns: List<String>,
    val rows: List<List<String>>,
    val rowCount: Int,
    val error: String? = null
)

data class DatasetComparisonReport(
    val addedColumns: List<String>,
    val removedColumns: List<String>,
    val leftRowCount: Int,
    val rightRowCount: Int,
    val rowDelta: Int,
    val summary: String
)

data class DataAnalysisReport(
    val datasetName: String,
    val format: DataSourceFormat,
    val columns: List<String>,
    val totalRowsScanned: Int,
    val rowsLoadedInMemory: Int,
    val truncatedForMemorySafety: Boolean,
    val duplicatesRemoved: Int,
    val cleanedPreviewRows: List<List<String>>,
    val statistics: List<ColumnStats>,
    val trend: TrendAnalysisResult? = null,
    val chartSpec: DataChartSpec? = null,
    val sqlResult: SqlQueryResult? = null,
    val pythonScriptSuggestion: String? = null,
    val reportMarkdown: String,
    val exportedCsvPath: String? = null
)

/**
 * MODULE 6 (P6) — Spark Data Intelligence Lab.
 * Streaming, memory-bounded data analysis engine supporting CSV, Excel (.xlsx), JSON, PDF,
 * and SQL exports. Performs cleaning, deduplication, statistical analysis, dataset comparison,
 * isolated in-memory SQLite SELECT execution, trend detection, inline chart spec generation,
 * Python script generation, and exportable CSV/report outputs.
 */
object SparkDataIntelligenceLabEngine {

    const val MAX_ROWS_IN_MEMORY = 5_000

    private val FORBIDDEN_SQL_REGEX = Regex(
        "(?i)\\b(attach|detach|pragma|drop|delete|insert|update|alter|create|replace|vacuum|load_extension|begin|commit|rollback)\\b"
    )

    fun analyzeBytes(
        context: Context?,
        fileName: String,
        bytes: ByteArray,
        sqlQuery: String? = null,
        maxRowsInMemory: Int = MAX_ROWS_IN_MEMORY
    ): DataAnalysisReport {
        val format = detectFormat(fileName, bytes)
        val parsed = when (format) {
            DataSourceFormat.CSV -> parseCsvStream(bytes, maxRowsInMemory)
            DataSourceFormat.EXCEL_XLSX -> parseXlsxBytes(bytes, maxRowsInMemory)
            DataSourceFormat.JSON -> parseJsonBytes(bytes, maxRowsInMemory)
            DataSourceFormat.PDF -> parsePdfTextTable(bytes, maxRowsInMemory)
            DataSourceFormat.SQL_DUMP -> parseSqlInsertExport(bytes, maxRowsInMemory)
        }

        // Clean whitespace and deduplicate
        val cleanedRows = mutableListOf<List<String>>()
        val seenKeys = HashSet<String>()
        var duplicates = 0
        val colCount = parsed.columns.size.coerceAtLeast(1)

        parsed.rows.forEach { raw ->
            val normalized = List(colCount) { idx ->
                raw.getOrNull(idx)?.trim().orEmpty()
            }
            if (normalized.all { it.isBlank() }) return@forEach
            val key = normalized.joinToString("\u001F")
            if (seenKeys.add(key)) {
                cleanedRows += normalized
            } else {
                duplicates++
            }
        }

        val stats = computeColumnStatistics(parsed.columns, cleanedRows)
        val trend = computePrimaryTrend(parsed.columns, cleanedRows, stats)
        val chartSpec = buildChartSpec(fileName, parsed.columns, cleanedRows, stats)
        val sqlResult = if (!sqlQuery.isNullOrBlank()) {
            executeIsolatedSelectSql(parsed.columns, cleanedRows, sqlQuery)
        } else null

        val pyScript = buildPythonProcessingScript(fileName, parsed.columns, stats)
        val exportPath = context?.let { ctx ->
            exportCleanedCsv(ctx, fileName, parsed.columns, cleanedRows)
        }

        val markdown = buildString {
            appendLine("### Data Intelligence Report — `$fileName` (${format.label})")
            appendLine("- **Rows scanned:** ${parsed.totalScanned} (loaded in memory: ${cleanedRows.size}${if (parsed.truncated) ", capped for mobile memory safety" else ""})")
            appendLine("- **Columns (${parsed.columns.size}):** ${parsed.columns.joinToString(", ")}")
            appendLine("- **Cleaning:** Removed $duplicates duplicate row(s)")
            if (stats.isNotEmpty()) {
                appendLine("- **Key Statistics:**")
                stats.take(4).forEach { s ->
                    appendLine("  - **${s.columnName}**: mean=${fmt(s.mean)}, median=${fmt(s.median)}, min=${fmt(s.min)}, max=${fmt(s.max)}, stdDev=${fmt(s.stdDev)}")
                }
            }
            trend?.let { appendLine("- **Trend:** ${it.summary}") }
            sqlResult?.let { sr ->
                if (sr.error != null) {
                    appendLine("- **SQL Error:** ${sr.error}")
                } else {
                    appendLine("- **SQL Query Result:** ${sr.rowCount} row(s) returned across ${sr.columns.joinToString(", ")}")
                }
            }
        }.trim()

        return DataAnalysisReport(
            datasetName = fileName,
            format = format,
            columns = parsed.columns,
            totalRowsScanned = parsed.totalScanned,
            rowsLoadedInMemory = cleanedRows.size,
            truncatedForMemorySafety = parsed.truncated,
            duplicatesRemoved = duplicates,
            cleanedPreviewRows = cleanedRows.take(25),
            statistics = stats,
            trend = trend,
            chartSpec = chartSpec,
            sqlResult = sqlResult,
            pythonScriptSuggestion = pyScript,
            reportMarkdown = markdown,
            exportedCsvPath = exportPath
        )
    }

    fun compareDatasets(
        leftColumns: List<String>,
        leftRows: List<List<String>>,
        rightColumns: List<String>,
        rightRows: List<List<String>>
    ): DatasetComparisonReport {
        val added = rightColumns.filterNot { it in leftColumns }
        val removed = leftColumns.filterNot { it in rightColumns }
        val delta = rightRows.size - leftRows.size
        val summary = "Rows: ${leftRows.size} → ${rightRows.size} (delta ${if (delta >= 0) "+$delta" else "$delta"}); " +
            "added columns=${added.size}, removed columns=${removed.size}."
        return DatasetComparisonReport(
            addedColumns = added,
            removedColumns = removed,
            leftRowCount = leftRows.size,
            rightRowCount = rightRows.size,
            rowDelta = delta,
            summary = summary
        )
    }

    /**
     * Executes a read-only SQL SELECT query inside an isolated, in-memory SQLite database
     * (`SQLiteDatabase.create(null)`). Strictly rejects any mutation/DDL/PRAGMA/ATTACH statement
     * and binds values via parameterized inserts when loading dataset rows.
     */
    fun executeIsolatedSelectSql(
        columns: List<String>,
        rows: List<List<String>>,
        rawSql: String,
        tableName: String = "dataset"
    ): SqlQueryResult {
        val trimmedSql = rawSql.trim().trimEnd(';')
        if (!trimmedSql.startsWith("SELECT", ignoreCase = true) && !trimmedSql.startsWith("WITH", ignoreCase = true)) {
            return SqlQueryResult(
                query = rawSql,
                columns = emptyList(),
                rows = emptyList(),
                rowCount = 0,
                error = "Only read-only SELECT queries are permitted in the isolated Data Lab sandbox."
            )
        }
        if (trimmedSql.contains(";") || FORBIDDEN_SQL_REGEX.containsMatchIn(trimmedSql)) {
            return SqlQueryResult(
                query = rawSql,
                columns = emptyList(),
                rows = emptyList(),
                rowCount = 0,
                error = "Blocked disallowed SQL statement or multi-statement injection attempt."
            )
        }

        val safeCols = columns.mapIndexed { idx, col ->
            val clean = col.replace(Regex("[^a-zA-Z0-9_]"), "_").trim('_')
            if (clean.isBlank() || clean.first().isDigit()) "col_$idx" else clean
        }
        val safeTable = tableName.replace(Regex("[^a-zA-Z0-9_]"), "_").ifBlank { "dataset" }

        val db = SQLiteDatabase.create(null)
        return try {
            val numericCols = safeCols.indices.map { idx ->
                val sample = rows.take(50).mapNotNull { it.getOrNull(idx)?.takeIf { s -> s.isNotBlank() } }
                sample.isNotEmpty() && sample.all { it.toDoubleOrNull() != null }
            }
            val colDefs = safeCols.mapIndexed { idx, name ->
                "\"$name\" ${if (numericCols[idx]) "REAL" else "TEXT"}"
            }.joinToString(", ")
            db.execSQL("CREATE TABLE \"$safeTable\" ($colDefs)")

            val placeholders = safeCols.joinToString(", ") { "?" }
            val stmt = db.compileStatement("INSERT INTO \"$safeTable\" VALUES ($placeholders)")
            db.beginTransaction()
            try {
                rows.take(MAX_ROWS_IN_MEMORY).forEach { row ->
                    stmt.clearBindings()
                    safeCols.indices.forEach { i ->
                        val v = row.getOrNull(i).orEmpty()
                        if (numericCols[i]) {
                            val d = v.toDoubleOrNull()
                            if (d != null) stmt.bindDouble(i + 1, d) else stmt.bindNull(i + 1)
                        } else {
                            stmt.bindString(i + 1, v)
                        }
                    }
                    stmt.executeInsert()
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
                stmt.close()
            }

            val outRows = mutableListOf<List<String>>()
            var outCols: List<String> = emptyList()
            db.rawQuery(trimmedSql, null).use { cursor ->
                outCols = cursor.columnNames.toList()
                var count = 0
                while (cursor.moveToNext() && count < 200) {
                    val row = List(outCols.size) { c -> cursor.getString(c) ?: "" }
                    outRows += row
                    count++
                }
            }
            SqlQueryResult(
                query = trimmedSql,
                columns = outCols,
                rows = outRows,
                rowCount = outRows.size
            )
        } catch (e: Exception) {
            SqlQueryResult(
                query = trimmedSql,
                columns = emptyList(),
                rows = emptyList(),
                rowCount = 0,
                error = "SQL execution failed: ${e.message ?: "syntax error"}"
            )
        } finally {
            runCatching { db.close() }
        }
    }

    private data class ParsedTable(
        val columns: List<String>,
        val rows: List<List<String>>,
        val totalScanned: Int,
        val truncated: Boolean
    )

    private fun detectFormat(fileName: String, bytes: ByteArray): DataSourceFormat {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".xlsx") -> DataSourceFormat.EXCEL_XLSX
            lower.endsWith(".json") -> DataSourceFormat.JSON
            lower.endsWith(".pdf") -> DataSourceFormat.PDF
            lower.endsWith(".sql") -> DataSourceFormat.SQL_DUMP
            bytes.size >= 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() -> DataSourceFormat.PDF
            bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() -> DataSourceFormat.EXCEL_XLSX
            else -> DataSourceFormat.CSV
        }
    }

    private fun parseCsvStream(bytes: ByteArray, maxRows: Int): ParsedTable {
        val reader = ByteArrayInputStream(bytes).bufferedReader(Charsets.UTF_8)
        val headerLine = reader.readLine() ?: return ParsedTable(emptyList(), emptyList(), 0, false)
        val delimiter = if (headerLine.count { it == '\t' } > headerLine.count { it == ',' }) '\t' else ','
        val columns = splitDelimitedLine(headerLine, delimiter)
        val rows = mutableListOf<List<String>>()
        var scanned = 0
        var truncated = false
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isBlank()) continue
            scanned++
            if (rows.size < maxRows) {
                rows += splitDelimitedLine(line, delimiter)
            } else {
                truncated = true
            }
        }
        return ParsedTable(columns, rows, scanned, truncated)
    }

    private fun splitDelimitedLine(line: String, delimiter: Char): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                    sb.append('"')
                    i++
                } else {
                    inQuotes = !inQuotes
                }
            } else if (ch == delimiter && !inQuotes) {
                out += sb.toString().trim()
                sb.setLength(0)
            } else {
                sb.append(ch)
            }
            i++
        }
        out += sb.toString().trim()
        return out
    }

    private fun parseXlsxBytes(bytes: ByteArray, maxRows: Int): ParsedTable {
        var sharedStringsXml: String? = null
        var sheetXml: String? = null
        runCatching {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    when {
                        entry.name.equals("xl/sharedStrings.xml", ignoreCase = true) -> {
                            sharedStringsXml = zis.readBytes().toString(Charsets.UTF_8)
                        }
                        entry.name.equals("xl/worksheets/sheet1.xml", ignoreCase = true) -> {
                            sheetXml = zis.readBytes().toString(Charsets.UTF_8)
                        }
                    }
                    zis.closeEntry()
                }
            }
        }
        val sheet = sheetXml ?: return ParsedTable(emptyList(), emptyList(), 0, false)
        val sharedStrings = sharedStringsXml?.let { xml ->
            Regex("<si[^>]*>[\\s\\S]*?</si>").findAll(xml).map { siMatch ->
                Regex("<t[^>]*>([\\s\\S]*?)</t>").findAll(siMatch.value)
                    .joinToString("") { decodeXmlEntities(it.groupValues[1]) }
            }.toList()
        } ?: emptyList()

        val allRows = mutableListOf<List<String>>()
        val rowRegex = Regex("<row\\b[^>]*>([\\s\\S]*?)</row>")
        val cellRegex = Regex("<c\\b([^>]*)>([\\s\\S]*?)</c>")
        var scanned = 0
        var truncated = false
        for (rowMatch in rowRegex.findAll(sheet)) {
            val cells = mutableListOf<String>()
            for (cellMatch in cellRegex.findAll(rowMatch.groupValues[1])) {
                val attrs = cellMatch.groupValues[1]
                val body = cellMatch.groupValues[2]
                val type = Regex("""t="([^"]+)"""").find(attrs)?.groupValues?.getOrNull(1)
                val value = when (type) {
                    "s" -> {
                        val idx = Regex("<v>(\\d+)</v>").find(body)?.groupValues?.getOrNull(1)?.toIntOrNull()
                        if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
                    }
                    "inlineStr" -> {
                        Regex("<t[^>]*>([\\s\\S]*?)</t>").find(body)?.groupValues?.getOrNull(1)?.let(::decodeXmlEntities).orEmpty()
                    }
                    else -> Regex("<v>([\\s\\S]*?)</v>").find(body)?.groupValues?.getOrNull(1)?.let(::decodeXmlEntities).orEmpty()
                }
                cells += value
            }
            if (cells.isNotEmpty()) {
                if (allRows.isEmpty()) {
                    allRows += cells
                } else {
                    scanned++
                    if (allRows.size - 1 < maxRows) allRows += cells else truncated = true
                }
            }
        }
        if (allRows.isEmpty()) return ParsedTable(emptyList(), emptyList(), 0, false)
        return ParsedTable(allRows.first(), allRows.drop(1), scanned, truncated)
    }

    private fun parseJsonBytes(bytes: ByteArray, maxRows: Int): ParsedTable {
        val text = bytes.toString(Charsets.UTF_8).trim()
        val array = runCatching {
            if (text.startsWith("[")) JSONArray(text)
            else {
                val obj = JSONObject(text)
                val firstArrayKey = obj.keys().asSequence().firstOrNull { obj.optJSONArray(it) != null }
                if (firstArrayKey != null) obj.getJSONArray(firstArrayKey) else JSONArray().put(obj)
            }
        }.getOrNull() ?: return ParsedTable(emptyList(), emptyList(), 0, false)

        val colSet = linkedSetOf<String>()
        val total = array.length()
        val limit = minOf(total, maxRows)
        for (i in 0 until limit) {
            val obj = array.optJSONObject(i) ?: continue
            obj.keys().forEach { colSet.add(it) }
        }
        val columns = colSet.toList()
        val rows = mutableListOf<List<String>>()
        for (i in 0 until limit) {
            val obj = array.optJSONObject(i) ?: continue
            rows += columns.map { col -> obj.opt(col)?.toString().orEmpty() }
        }
        return ParsedTable(columns, rows, total, total > maxRows)
    }

    private fun parsePdfTextTable(bytes: ByteArray, maxRows: Int): ParsedTable {
        val raw = bytes.toString(Charsets.ISO_8859_1)
        val extractedLines = Regex("\\(([^()]{2,200})\\)\\s*Tj")
            .findAll(raw)
            .map { it.groupValues[1].replace("\\(", "(").replace("\\)", ")").trim() }
            .filter { it.isNotBlank() }
            .toList()
            .ifEmpty {
                raw.lines().map { it.trim() }.filter { it.length >= 3 && !it.startsWith("%") && !it.startsWith("<<") }
            }

        val rows = extractedLines.take(maxRows).mapIndexed { idx, line ->
            listOf((idx + 1).toString(), line)
        }
        return ParsedTable(
            columns = listOf("line_no", "extracted_text"),
            rows = rows,
            totalScanned = extractedLines.size,
            truncated = extractedLines.size > maxRows
        )
    }

    private fun parseSqlInsertExport(bytes: ByteArray, maxRows: Int): ParsedTable {
        val text = bytes.toString(Charsets.UTF_8)
        val insertRegex = Regex("""(?i)INSERT\s+INTO\s+[`"\[]?\w+[`"\]]?\s*\(([^)]+)\)\s*VALUES\s*([^;]+)""")
        val tupleRegex = Regex("""\(([^()]+)\)""")
        var cols: List<String> = emptyList()
        val rows = mutableListOf<List<String>>()
        var scanned = 0
        var truncated = false
        insertRegex.findAll(text).forEach { m ->
            if (cols.isEmpty()) {
                cols = m.groupValues[1].split(",").map { it.trim().trim('"', '`', '\'') }
            }
            tupleRegex.findAll(m.groupValues[2]).forEach { tupleMatch ->
                scanned++
                if (rows.size < maxRows) {
                    rows += splitDelimitedLine(tupleMatch.groupValues[1], ',').map { it.trim().trim('\'', '"') }
                } else {
                    truncated = true
                }
            }
        }
        return ParsedTable(cols, rows, scanned, truncated)
    }

    private fun computeColumnStatistics(
        columns: List<String>,
        rows: List<List<String>>
    ): List<ColumnStats> {
        return columns.mapIndexedNotNull { idx, name ->
            var missing = 0
            val nums = mutableListOf<Double>()
            rows.forEach { r ->
                val raw = r.getOrNull(idx)?.trim().orEmpty()
                if (raw.isBlank()) {
                    missing++
                } else {
                    raw.replace(",", "").removePrefix("$").toDoubleOrNull()?.let { nums += it }
                }
            }
            if (nums.isEmpty()) return@mapIndexedNotNull null
            val sorted = nums.sorted()
            val mean = nums.average()
            val median = if (sorted.size % 2 == 1) {
                sorted[sorted.size / 2]
            } else {
                (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
            }
            val variance = nums.sumOf { (it - mean).pow(2) } / nums.size
            ColumnStats(
                columnName = name,
                numericCount = nums.size,
                missingCount = missing,
                min = sorted.first(),
                max = sorted.last(),
                mean = mean,
                median = median,
                stdDev = sqrt(variance)
            )
        }
    }

    private fun computePrimaryTrend(
        columns: List<String>,
        rows: List<List<String>>,
        stats: List<ColumnStats>
    ): TrendAnalysisResult? {
        val metric = stats.firstOrNull { it.numericCount >= 3 } ?: return null
        val metricIdx = columns.indexOf(metric.columnName)
        if (metricIdx < 0) return null
        val labelIdx = columns.indices.firstOrNull { it != metricIdx } ?: 0

        val ys = rows.mapNotNull { it.getOrNull(metricIdx)?.replace(",", "")?.removePrefix("$")?.toDoubleOrNull() }
        if (ys.size < 3) return null
        val n = ys.size.toDouble()
        val xs = List(ys.size) { it.toDouble() }
        val meanX = xs.average()
        val meanY = ys.average()
        val cov = xs.indices.sumOf { (xs[it] - meanX) * (ys[it] - meanY) }
        val varX = xs.sumOf { (it - meanX).pow(2) }
        val slope = if (varX == 0.0) 0.0 else cov / varX
        val intercept = meanY - slope * meanX
        val ssTot = ys.sumOf { (it - meanY).pow(2) }
        val ssRes = xs.indices.sumOf { (ys[it] - (slope * xs[it] + intercept)).pow(2) }
        val r2 = if (ssTot == 0.0) 1.0 else (1.0 - ssRes / ssTot).coerceIn(0.0, 1.0)
        val direction = when {
            slope > 0.01 -> "UPWARD"
            slope < -0.01 -> "DOWNWARD"
            else -> "FLAT"
        }
        return TrendAnalysisResult(
            metricColumn = metric.columnName,
            labelColumn = columns.getOrElse(labelIdx) { "Index" },
            slope = slope,
            direction = direction,
            rSquared = r2,
            summary = "${metric.columnName} shows a $direction trend (slope=${fmt(slope)}/row, R²=${fmt(r2)})."
        )
    }

    private fun buildChartSpec(
        title: String,
        columns: List<String>,
        rows: List<List<String>>,
        stats: List<ColumnStats>
    ): DataChartSpec? {
        val metric = stats.firstOrNull() ?: return null
        val yIdx = columns.indexOf(metric.columnName)
        val xIdx = columns.indices.firstOrNull { it != yIdx } ?: yIdx
        val points = rows.take(12).mapIndexedNotNull { i, row ->
            val yVal = row.getOrNull(yIdx)?.replace(",", "")?.removePrefix("$")?.toDoubleOrNull() ?: return@mapIndexedNotNull null
            val xLabel = if (xIdx != yIdx) row.getOrNull(xIdx).orEmpty().ifBlank { "#${i + 1}" } else "#${i + 1}"
            DataChartPoint(label = xLabel.take(14), value = yVal)
        }
        if (points.size < 2) return null
        val variant = if (points.size >= 5) "line" else "bar"
        return DataChartSpec(
            title = "${metric.columnName} by ${columns.getOrElse(xIdx) { "Row" }}",
            variant = variant,
            xLabel = columns.getOrElse(xIdx) { "Row" },
            yLabel = metric.columnName,
            points = points
        )
    }

    private fun buildPythonProcessingScript(
        fileName: String,
        columns: List<String>,
        stats: List<ColumnStats>
    ): String {
        val metric = stats.firstOrNull()?.columnName ?: columns.firstOrNull().orEmpty()
        return """
            import csv, statistics

            with open("$fileName", newline="", encoding="utf-8") as f:
                rows = list(csv.DictReader(f))
            vals = [float(r["$metric"]) for r in rows if r.get("$metric")]
            print("Rows:", len(rows), "Mean:", round(statistics.mean(vals), 3) if vals else 0)
        """.trimIndent()
    }

    private fun exportCleanedCsv(
        context: Context,
        fileName: String,
        columns: List<String>,
        rows: List<List<String>>
    ): String? {
        return runCatching {
            val dir = File(context.applicationContext.filesDir, "spark_data_exports").apply { mkdirs() }
            val safe = fileName.substringBeforeLast('.').replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "dataset" }
            val out = File(dir, "${safe}_cleaned.csv")
            val sb = StringBuilder()
            sb.appendLine(columns.joinToString(",") { escapeCsv(it) })
            rows.forEach { r -> sb.appendLine(r.joinToString(",") { escapeCsv(it) }) }
            out.writeText(sb.toString())
            out.absolutePath
        }.getOrNull()
    }

    private fun escapeCsv(v: String): String =
        if (v.contains(',') || v.contains('"') || v.contains('\n')) "\"${v.replace("\"", "\"\"")}\"" else v

    private fun decodeXmlEntities(s: String): String = s
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")

    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
}
