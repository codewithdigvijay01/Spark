package com.example.data.chat.output

/**
 * §7 N3 + §3 SH4: Client-side zero-LLM parser that converts any Markdown table
 * (with >=3 data rows and >=1 numeric column) or pasted CSV/TSV text into a [SparkChartPayload].
 */
object SparkChartFromTableUtil {

    data class ParsedTableData(
        val headers: List<String>,
        val rows: List<List<String>>,
        val labelColumnIndex: Int,
        val numericColumnIndices: List<Int>,
        val detectedUnit: String
    )

    private val CURRENCY_INR_REGEX = Regex("""(₹|\bINR\b|\bRs\.?\b)""", RegexOption.IGNORE_CASE)
    private val CURRENCY_USD_REGEX = Regex("""(\$|\bUSD\b)""", RegexOption.IGNORE_CASE)

    /**
     * Parses a standard Markdown table into structured columns/rows and detects numeric columns.
     * Returns null if fewer than [minRows] data rows or no numeric column exists.
     */
    fun parseMarkdownTable(
        headers: List<String>,
        rows: List<List<String>>,
        minRows: Int = 3
    ): ParsedTableData? {
        if (headers.size < 2 || rows.size < minRows) return null
        val colCount = headers.size
        val numericCols = mutableListOf<Int>()
        var detectedUnit = ""

        for (col in 0 until colCount) {
            var numericHits = 0
            var totalNonEmpty = 0
            for (row in rows) {
                val cell = row.getOrNull(col)?.trim().orEmpty()
                if (cell.isBlank() || cell == "-" || cell == "—") continue
                totalNonEmpty++
                val num = parseNumericCell(cell)
                if (num != null) {
                    numericHits++
                    if (detectedUnit.isEmpty()) {
                        detectedUnit = detectUnit(cell, headers[col])
                    }
                }
            }
            if (totalNonEmpty >= minRows && numericHits.toFloat() / totalNonEmpty >= 0.7f) {
                numericCols.add(col)
            }
        }

        if (numericCols.isEmpty()) return null

        val labelCol = (0 until colCount).firstOrNull { it !in numericCols } ?: 0
        val valueCols = numericCols.filter { it != labelCol }.ifEmpty { numericCols }
        if (valueCols.isEmpty()) return null

        return ParsedTableData(
            headers = headers,
            rows = rows,
            labelColumnIndex = labelCol,
            numericColumnIndices = valueCols.take(3),
            detectedUnit = detectedUnit
        )
    }

    /**
     * Builds a ready-to-render [SparkChartPayload] directly from parsed table data (0 LLM calls).
     */
    fun buildChartPayload(
        headers: List<String>,
        rows: List<List<String>>,
        title: String = "Chart from table",
        preferredType: SparkChartType? = null,
        minRows: Int = 3
    ): SparkChartPayload? {
        val parsed = parseMarkdownTable(headers, rows, minRows) ?: return null
        val labels = parsed.rows.mapIndexed { idx, row ->
            row.getOrNull(parsed.labelColumnIndex)?.trim()?.ifBlank { "Row ${idx + 1}" } ?: "Row ${idx + 1}"
        }
        val series = parsed.numericColumnIndices.mapNotNull { colIdx ->
            val values = parsed.rows.map { row ->
                parseNumericCell(row.getOrNull(colIdx).orEmpty()) ?: 0.0
            }
            if (values.all { it == 0.0 }) return@mapNotNull null
            SparkChartSeries(
                name = parsed.headers.getOrNull(colIdx)?.trim()?.ifBlank { "Series ${colIdx + 1}" }
                    ?: "Series ${colIdx + 1}",
                values = values
            )
        }
        if (series.isEmpty()) return null

        val inferredType = preferredType ?: inferChartType(labels, series.size)
        return SparkChartPayload(
            id = "table_chart_${title.hashCode().toString(16)}",
            title = title,
            chartType = inferredType,
            xLabel = parsed.headers.getOrNull(parsed.labelColumnIndex).orEmpty(),
            yLabel = if (series.size == 1) series.first().name else "",
            unit = parsed.detectedUnit,
            isSampleData = false,
            source = "Generated from table",
            labels = labels,
            series = series
        )
    }

    /**
     * Scans a raw Markdown document for the first chartable Markdown table.
     */
    fun extractChartFromMarkdown(
        markdown: String,
        preferredType: SparkChartType? = null,
        minRows: Int = 2
    ): SparkChartPayload? {
        val lines = markdown.lines()
        var i = 0
        while (i < lines.size - 2) {
            val line = lines[i].trim()
            val next = lines[i + 1].trim()
            if (line.contains("|") && isSeparatorRow(next)) {
                val headers = splitPipeRow(line)
                val dataRows = mutableListOf<List<String>>()
                var j = i + 2
                while (j < lines.size && lines[j].trim().contains("|")) {
                    val rowCells = splitPipeRow(lines[j])
                    if (rowCells.size >= 2) dataRows.add(rowCells)
                    j++
                }
                val chart = buildChartPayload(
                    headers = headers,
                    rows = dataRows,
                    title = headers.getOrNull(1)?.let { "${headers[0]} vs $it" } ?: "Data Chart",
                    preferredType = preferredType,
                    minRows = minRows
                )
                if (chart != null) return chart
                i = j
            } else {
                i++
            }
        }
        return extractChartFromLabeledNumbers(markdown, preferredType)
    }

    /**
     * Parses pasted CSV or TSV text (header + >=3 rows) into a [SparkChartPayload].
     */
    fun parseCsvToChart(
        csvText: String,
        title: String = "Chart from CSV",
        preferredType: SparkChartType? = null
    ): SparkChartPayload? {
        val rawLines = csvText.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (rawLines.size < 4) return null // header + >=3 rows
        val delimiter = when {
            rawLines.first().count { it == '\t' } >= 1 -> '\t'
            rawLines.first().count { it == ',' } >= 1 -> ','
            rawLines.first().count { it == ';' } >= 1 -> ';'
            else -> return null
        }
        val headers = splitDelimitedLine(rawLines.first(), delimiter)
        if (headers.size < 2) return null
        val rows = rawLines.drop(1).map { splitDelimitedLine(it, delimiter) }.filter { it.size >= 2 }
        return buildChartPayload(
            headers = headers,
            rows = rows,
            title = title,
            preferredType = preferredType,
            minRows = 3
        )
    }

    fun looksLikeChartableCsv(text: String): Boolean {
        val lines = text.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.size < 4) return false
        return parseCsvToChart(text) != null
    }

    fun parseNumericCell(raw: String): Double? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        // Ignore pure year ranges or URLs
        if (trimmed.startsWith("http", ignoreCase = true)) return null
        var cleaned = trimmed
            .replace("₹", "")
            .replace("$", "")
            .replace("€", "")
            .replace("£", "")
            .replace(",", "")
            .replace(Regex("""(?i)\b(INR|USD|Rs\.?)\b"""), "")
            .trim()
        val multiplier = when {
            cleaned.endsWith("Cr", ignoreCase = true) -> {
                cleaned = cleaned.dropLast(2).trim()
                10_000_000.0
            }
            cleaned.endsWith("L", ignoreCase = true) && cleaned.dropLast(1).trim().toDoubleOrNull() != null -> {
                cleaned = cleaned.dropLast(1).trim()
                100_000.0
            }
            cleaned.endsWith("B", ignoreCase = true) && cleaned.dropLast(1).trim().toDoubleOrNull() != null -> {
                cleaned = cleaned.dropLast(1).trim()
                1_000_000_000.0
            }
            cleaned.endsWith("M", ignoreCase = true) && cleaned.dropLast(1).trim().toDoubleOrNull() != null -> {
                cleaned = cleaned.dropLast(1).trim()
                1_000_000.0
            }
            cleaned.endsWith("K", ignoreCase = true) && cleaned.dropLast(1).trim().toDoubleOrNull() != null -> {
                cleaned = cleaned.dropLast(1).trim()
                1_000.0
            }
            else -> 1.0
        }
        cleaned = cleaned.removeSuffix("%").trim()
        // Allow trailing short unit (e.g. "120 ms", "45 GB")
        val numberToken = Regex("""^[+-]?\d+(?:\.\d+)?""").find(cleaned)?.value ?: return null
        val rest = cleaned.substring(numberToken.length).trim()
        // Reject strings with long prose after the number
        if (rest.length > 10 || rest.contains(" ")) return null
        val base = numberToken.toDoubleOrNull() ?: return null
        if (base.isNaN() || base.isInfinite()) return null
        return base * multiplier
    }

    private fun extractChartFromLabeledNumbers(
        text: String,
        preferredType: SparkChartType?
    ): SparkChartPayload? {
        val lineRegex = Regex("""^\s*(?:[-*•]\s+)?([A-Za-z0-9][A-Za-z0-9 /\-]{0,24})\s*[:–—-]\s*([₹$]?\s*[+-]?\d[\d,]*(?:\.\d+)?\s*(?:%|K|M|B|L|Cr)?)\s*$""")
        val labels = mutableListOf<String>()
        val values = mutableListOf<Double>()
        var unit = ""
        text.lines().forEach { line ->
            val m = lineRegex.find(line.trim()) ?: return@forEach
            val lbl = m.groupValues[1].trim()
            val rawVal = m.groupValues[2].trim()
            val num = parseNumericCell(rawVal) ?: return@forEach
            labels.add(lbl)
            values.add(num)
            if (unit.isEmpty()) unit = detectUnit(rawVal, "")
        }
        if (labels.size < 3) return null
        return SparkChartPayload(
            id = "recovered_chart_${labels.hashCode().toString(16)}",
            title = "Data Overview",
            chartType = preferredType ?: inferChartType(labels, 1),
            unit = unit,
            isSampleData = false,
            source = "Extracted from answer",
            labels = labels.take(12),
            series = listOf(SparkChartSeries(name = "Value", values = values.take(12)))
        )
    }

    private fun inferChartType(labels: List<String>, seriesCount: Int): SparkChartType {
        val timeRegex = Regex("""(?i)^(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec|q[1-4]|20\d\d|19\d\d|day\s*\d+|week\s*\d+|mon|tue|wed|thu|fri|sat|sun)""")
        if (labels.count { timeRegex.containsMatchIn(it.trim()) } >= (labels.size / 2).coerceAtLeast(2)) {
            return SparkChartType.LINE
        }
        if (labels.any { it.length > 14 }) {
            return SparkChartType.HBAR
        }
        if (seriesCount == 1 && labels.size in 2..5 && labels.none { it.length > 18 }) {
            return SparkChartType.BAR
        }
        return SparkChartType.BAR
    }

    private fun detectUnit(cell: String, header: String): String {
        return when {
            CURRENCY_INR_REGEX.containsMatchIn(cell) || CURRENCY_INR_REGEX.containsMatchIn(header) -> "INR"
            CURRENCY_USD_REGEX.containsMatchIn(cell) || CURRENCY_USD_REGEX.containsMatchIn(header) -> "USD"
            cell.contains("%") || header.contains("%") -> "%"
            else -> ""
        }
    }

    private fun isSeparatorRow(line: String): Boolean {
        val clean = line.trim().trim('|').trim()
        if (clean.isEmpty()) return false
        return clean.split('|').all { part ->
            val t = part.trim()
            t.length >= 2 && t.all { it == '-' || it == ':' }
        }
    }

    private fun splitPipeRow(line: String): List<String> {
        return line.trim().trim('|').split('|').map { it.trim() }
    }

    private fun splitDelimitedLine(line: String, delimiter: Char): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == delimiter && !inQuotes -> {
                    out.add(sb.toString().trim())
                    sb.clear()
                }
                else -> sb.append(ch)
            }
        }
        out.add(sb.toString().trim())
        return out
    }
}
