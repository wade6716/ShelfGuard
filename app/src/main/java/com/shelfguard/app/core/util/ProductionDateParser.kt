package com.shelfguard.app.core.util

import com.shelfguard.app.data.local.entity.ShelfLifeUnit
import java.time.LocalDate
import java.util.regex.Pattern

enum class OcrDateType {
    PRODUCTION,
    EXPIRY,
    UNKNOWN
}

data class ParsedDateCandidate(
    val date: LocalDate,
    val dateType: OcrDateType,
    val isHighConfidence: Boolean,
    val rawSnippet: String = "",
    val reasonHint: String? = null
)

data class DateParseResult(
    val date: LocalDate,
    val isHighConfidence: Boolean,
    val dateType: OcrDateType = OcrDateType.UNKNOWN,
    val rawSnippet: String = "",
    val reasonHint: String? = null,
    val alternativeCandidates: List<ParsedDateCandidate> = emptyList()
)

data class ProductDateConfirmationDefaults(
    val selectedDate: LocalDate,
    val isExpiryDate: Boolean,
    val typeHint: String?,
    val candidates: List<ParsedDateCandidate>
)

object ProductionDateParser {

    // Matches dates with explicit separators: 2025.10.15, 2025-10-15, 2025/10/15, 2025:10:15, 2025·10·15, 2025年10月15日, 25.10.15
    private val SEPARATED_DATE_REGEX = Pattern.compile(
        "(?<!\\d)(20[2-3]\\d|[2-3]\\d)[\\s.\\-/:,_·年]+(0?[1-9]|1[0-2])[\\s.\\-/:,_·月]+(0?[1-9]|[12]\\d|3[01])[\\s日]*(?!\\d)"
    )

    // Matches European DD/MM/YYYY or DD.MM.YYYY with 4-digit year at the end
    private val EUROPEAN_DATE_REGEX = Pattern.compile(
        "(?<!\\d)(0?[1-9]|[12]\\d|3[01])[\\s.\\-/]+(0?[1-9]|1[0-2])[\\s.\\-/]+(20[2-3]\\d)(?!\\d)"
    )

    // Matches compact 8-digit dates: 20251015, 20260408, allowing up to 4 trailing batch/shift chars (e.g. 20260518A1, 2026051801)
    private val COMPACT_8_DIGIT_REGEX = Pattern.compile(
        "(?<!\\d)(20[2-3]\\d)(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])(?![0-9]{5,})"
    )

    // Matches compact 6-digit dates: 251015, 260301
    private val COMPACT_6_DIGIT_REGEX = Pattern.compile(
        "(?<!\\d)([2-3]\\d)(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])(?![0-9]{3,})"
    )

    // Repair common dot-matrix inkjet split spaces around dates
    private val SPLIT_YEAR_REGEX = Pattern.compile("(?<!\\d)(20)\\s+([2-3]\\d)(?=[.\\-/:,_·年]\\d)")
    private val SPLIT_YEAR_MD_REGEX = Pattern.compile("(?<!\\d)(20[2-3]\\d)\\s+(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])(?!\\d)")
    private val SPLIT_YM_DAY_REGEX = Pattern.compile("(?<!\\d)(20[2-3]\\d)(0[1-9]|1[0-2])\\s+(0[1-9]|[12]\\d|3[01])(?!\\d)")

    private val MFG_CHINESE_KEYWORDS = listOf("生产日期", "生产日", "生产", "产日", "制造日期", "制日期")
    private val MFG_ENGLISH_REGEX = Pattern.compile("(?<![A-Za-z])(PD|MFG|MFD|PROD)(?![A-Za-z])", Pattern.CASE_INSENSITIVE)

    private val EXP_CHINESE_KEYWORDS = listOf("保质期至", "有效期至", "此日期前", "食用期至", "到期日", "到期", "失效日期", "失效")
    private val EXP_ENGLISH_REGEX = Pattern.compile("(?<![A-Za-z])(EXP|BEST\\s*BEFORE|USE\\s*BY|BBE|BB)(?![A-Za-z])", Pattern.CASE_INSENSITIVE)

    private val NEUTRAL_KEYWORDS = listOf("日期", "DATE", "合格")

    private val EXCLUDE_PATTERNS = listOf(
        Pattern.compile("GB/?T?\\s*\\d+(?:\\.\\d+)?(?:-\\d{4})?", Pattern.CASE_INSENSITIVE),
        Pattern.compile("SC1\\d+", Pattern.CASE_INSENSITIVE),
        Pattern.compile("69\\d{10,12}"), // EAN-13 barcodes
        Pattern.compile("400[-\\s]?\\d{3}[-\\s]?\\d{4}"), // 400 hotlines
        Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)") // Phone numbers
    )

    /**
     * Clean character confusion commonly produced by OCR on dot-matrix or ink-jet text.
     * Replaces visually similar letters with digits.
     */
    fun normalizeOcrText(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val normalized = when (ch) {
                'O', 'o', 'Q' -> '0'
                'I', 'l', '|' -> '1'
                'Z', 'z' -> '2'
                'S', 's' -> '5'
                'B' -> '8'
                else -> ch
            }
            sb.append(normalized)
        }
        return sb.toString()
    }

    /**
     * Parses structured OCR result (lines + fullText) using semantic anchor matching,
     * cross-line keyword inheritance, future-date expiry rules, and dual-date pairing.
     */
    fun extractWithConfidence(
        lines: List<String>,
        fullText: String,
        referenceDate: LocalDate = LocalDate.now()
    ): DateParseResult? {
        val workingLines = if (lines.isNotEmpty()) {
            lines
        } else if (fullText.isNotBlank()) {
            fullText.lines()
        } else {
            return null
        }

        val collected = mutableListOf<ParsedDateCandidate>()
        var inheritedType = OcrDateType.UNKNOWN

        for (rawLine in workingLines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue

            val lineKeywordType = detectKeywordType(trimmed)
            val lineMatches = extractCandidatesFromLine(
                rawLine = trimmed,
                inheritedType = inheritedType,
                referenceDate = referenceDate
            )

            if (lineMatches.isEmpty()) {
                // Propagate an isolated label line (e.g. "有效期至" or "EXP:") to the very next line
                inheritedType = if (lineKeywordType != OcrDateType.UNKNOWN) lineKeywordType else OcrDateType.UNKNOWN
            } else {
                collected.addAll(lineMatches)
                inheritedType = OcrDateType.UNKNOWN
            }
        }

        if (collected.isEmpty() && fullText.isNotBlank()) {
            extractCandidatesFromLine(
                rawLine = fullText.replace('\n', ' '),
                inheritedType = OcrDateType.UNKNOWN,
                referenceDate = referenceDate
            ).let { collected.addAll(it) }
        }

        if (collected.isEmpty()) return null

        // Deduplicate by LocalDate, retaining the candidate with stronger semantic signal
        val mergedByDate = LinkedHashMap<LocalDate, ParsedDateCandidate>()
        for (cand in collected) {
            val existing = mergedByDate[cand.date]
            if (existing == null || candidatePriority(cand) > candidatePriority(existing)) {
                mergedByDate[cand.date] = cand
            }
        }

        val uniqueList = mergedByDate.values.toMutableList()

        // Dual-date pairing heuristic: if 2+ dates appear and earlier <= today+1, earlier=PRODUCTION, later=EXPIRY
        if (uniqueList.size >= 2) {
            val sortedByDate = uniqueList.sortedBy { it.date }.toMutableList()
            val earliest = sortedByDate.first()
            val latest = sortedByDate.last()
            if (!earliest.date.isAfter(referenceDate.plusDays(1)) && latest.date.isAfter(earliest.date)) {
                val upgradedEarliest = if (earliest.dateType == OcrDateType.UNKNOWN) {
                    earliest.copy(
                        dateType = OcrDateType.PRODUCTION,
                        reasonHint = earliest.reasonHint ?: "同框双日期，较早日期归类为生产日期"
                    )
                } else earliest

                val upgradedLatest = if (latest.dateType == OcrDateType.UNKNOWN) {
                    latest.copy(
                        dateType = OcrDateType.EXPIRY,
                        reasonHint = latest.reasonHint ?: "同框双日期，较晚日期归类为到期日期"
                    )
                } else latest

                sortedByDate[0] = upgradedEarliest
                sortedByDate[sortedByDate.lastIndex] = upgradedLatest
                uniqueList.clear()
                uniqueList.addAll(sortedByDate)
            }
        }

        val sortedCandidates = uniqueList.sortedBy { it.date }
        val primary = selectPrimaryCandidate(sortedCandidates, referenceDate)
        val alternatives = if (sortedCandidates.size >= 2) sortedCandidates else emptyList()

        return DateParseResult(
            date = primary.date,
            isHighConfidence = primary.isHighConfidence,
            dateType = primary.dateType,
            rawSnippet = primary.rawSnippet,
            reasonHint = primary.reasonHint,
            alternativeCandidates = alternatives
        )
    }

    /**
     * Combines OCR result with the scanned product's shelf-life profile to pick sensible defaults
     * for the manual confirmation panel.
     */
    fun resolveConfirmationDefaults(
        result: DateParseResult,
        shelfLifeUnit: ShelfLifeUnit,
        currentIsExpMode: Boolean,
        referenceDate: LocalDate = LocalDate.now()
    ): ProductDateConfirmationDefaults {
        val candidates = if (result.alternativeCandidates.isNotEmpty()) {
            result.alternativeCandidates.distinctBy { it.date }.take(3)
        } else {
            listOf(
                ParsedDateCandidate(
                    date = result.date,
                    dateType = result.dateType,
                    isHighConfidence = result.isHighConfidence,
                    rawSnippet = result.rawSnippet,
                    reasonHint = result.reasonHint
                )
            )
        }

        if (shelfLifeUnit == ShelfLifeUnit.EXP_ONLY) {
            val preferred = candidates.firstOrNull { it.dateType == OcrDateType.EXPIRY }
                ?: candidates.maxByOrNull { it.date }
                ?: candidates.first()
            return ProductDateConfirmationDefaults(
                selectedDate = preferred.date,
                isExpiryDate = true,
                typeHint = "该商品已设为仅录到期日",
                candidates = candidates
            )
        }

        val selectedDate = result.date
        val (isExpiry, hint) = when {
            selectedDate.isAfter(referenceDate.plusDays(1)) -> {
                true to (result.reasonHint ?: "晚于今天，已自动归类为到期日期")
            }
            result.dateType == OcrDateType.EXPIRY -> {
                true to (result.reasonHint ?: "已识别为到期日期")
            }
            result.dateType == OcrDateType.PRODUCTION -> {
                false to (result.reasonHint ?: "已识别为生产日期")
            }
            else -> {
                if (selectedDate.isAfter(referenceDate)) {
                    currentIsExpMode to "日期晚于今天，请核对是否为到期日期"
                } else {
                    currentIsExpMode to result.reasonHint
                }
            }
        }

        return ProductDateConfirmationDefaults(
            selectedDate = selectedDate,
            isExpiryDate = isExpiry,
            typeHint = hint,
            candidates = candidates
        )
    }

    /**
     * Parse date from OCR text string.
     * Returns LocalDate if a valid date within [referenceDate - 5 years, referenceDate + 4 years] is found.
     */
    fun extractValidDate(
        rawText: String,
        referenceDate: LocalDate = LocalDate.now(),
        hasKeywordContext: Boolean = false
    ): LocalDate? {
        if (rawText.isBlank()) return null
        return extractCandidatesFromLine(
            rawLine = rawText,
            inheritedType = OcrDateType.UNKNOWN,
            referenceDate = referenceDate,
            forceKeywordContext = hasKeywordContext
        ).firstOrNull()?.date
    }

    private fun extractCandidatesFromLine(
        rawLine: String,
        inheritedType: OcrDateType,
        referenceDate: LocalDate,
        forceKeywordContext: Boolean = false
    ): List<ParsedDateCandidate> {
        var cleaned = rawLine
        for (pattern in EXCLUDE_PATTERNS) {
            cleaned = pattern.matcher(cleaned).replaceAll(" ")
        }
        val prepared = repairDotMatrixSpaces(cleaned)
        val normalized = normalizeOcrText(prepared)

        val minAllowed = referenceDate.minusYears(5)
        val maxAllowed = referenceDate.plusYears(4)

        val lineKeywordType = detectKeywordType(prepared)
        val lineHasNeutralKeyword = NEUTRAL_KEYWORDS.any { prepared.contains(it, ignoreCase = true) }
        val allowSixDigit = forceKeywordContext ||
            lineKeywordType != OcrDateType.UNKNOWN ||
            inheritedType != OcrDateType.UNKNOWN ||
            lineHasNeutralKeyword ||
            prepared.trim().length <= 12

        val matchedSpans = mutableListOf<IntRange>()
        val results = mutableListOf<ParsedDateCandidate>()

        fun overlapsMatched(start: Int, end: Int): Boolean {
            return matchedSpans.any { span -> start < span.last + 1 && end > span.first }
        }

        fun recordCandidate(
            date: LocalDate,
            start: Int,
            end: Int,
            hasExplicitAnchorBias: Boolean
        ) {
            if (date.isBefore(minAllowed) || date.isAfter(maxAllowed)) return
            matchedSpans.add(start until end)

            // Look just left of the date (up to 18 chars) to handle "PD 2026.03.01 EXP 2026.09.01"
            val prefixStart = (start - 18).coerceAtLeast(0)
            val localPrefix = prepared.substring(prefixStart, start)
            val localType = detectKeywordType(localPrefix)

            val rawType = when {
                localType != OcrDateType.UNKNOWN -> localType
                lineKeywordType != OcrDateType.UNKNOWN -> lineKeywordType
                inheritedType != OcrDateType.UNKNOWN -> inheritedType
                else -> OcrDateType.UNKNOWN
            }

            // Future date iron rule: dates strictly later than tomorrow are ALWAYS EXPIRY
            val isFuture = date.isAfter(referenceDate.plusDays(1))
            val finalType = if (isFuture) OcrDateType.EXPIRY else rawType
            val reasonHint = if (isFuture && rawType != OcrDateType.EXPIRY) {
                "晚于今天，已自动归类为到期日期"
            } else {
                null
            }

            val isHighConf = hasExplicitAnchorBias && (
                localType != OcrDateType.UNKNOWN ||
                    lineKeywordType != OcrDateType.UNKNOWN ||
                    inheritedType != OcrDateType.UNKNOWN ||
                    lineHasNeutralKeyword
                )

            results.add(
                ParsedDateCandidate(
                    date = date,
                    dateType = finalType,
                    isHighConfidence = isHighConf,
                    rawSnippet = prepared.substring(start, end).trim(),
                    reasonHint = reasonHint
                )
            )
        }

        // 1. Separated YYYY/YY-MM-DD
        val separatedMatcher = SEPARATED_DATE_REGEX.matcher(normalized)
        while (separatedMatcher.find()) {
            val rawYear = separatedMatcher.group(1) ?: continue
            val rawMonth = separatedMatcher.group(2) ?: continue
            val rawDay = separatedMatcher.group(3) ?: continue

            val year = if (rawYear.length == 2) 2000 + rawYear.toInt() else rawYear.toInt()
            val month = rawMonth.toInt()
            val day = rawDay.toInt()
            val date = tryConstructDate(year, month, day) ?: continue
            recordCandidate(date, separatedMatcher.start(), separatedMatcher.end(), hasExplicitAnchorBias = true)
        }

        // 2. European DD/MM/YYYY
        val euroMatcher = EUROPEAN_DATE_REGEX.matcher(normalized)
        while (euroMatcher.find()) {
            if (overlapsMatched(euroMatcher.start(), euroMatcher.end())) continue
            val day = euroMatcher.group(1)?.toIntOrNull() ?: continue
            val month = euroMatcher.group(2)?.toIntOrNull() ?: continue
            val year = euroMatcher.group(3)?.toIntOrNull() ?: continue
            val date = tryConstructDate(year, month, day) ?: continue
            recordCandidate(date, euroMatcher.start(), euroMatcher.end(), hasExplicitAnchorBias = true)
        }

        // 3. Compact 8-digit YYYYMMDD (allows short trailing batch/shift suffix)
        val compact8Matcher = COMPACT_8_DIGIT_REGEX.matcher(normalized)
        while (compact8Matcher.find()) {
            if (overlapsMatched(compact8Matcher.start(), compact8Matcher.end())) continue
            val year = compact8Matcher.group(1)?.toIntOrNull() ?: continue
            val month = compact8Matcher.group(2)?.toIntOrNull() ?: continue
            val day = compact8Matcher.group(3)?.toIntOrNull() ?: continue
            val date = tryConstructDate(year, month, day) ?: continue
            recordCandidate(date, compact8Matcher.start(), compact8Matcher.end(), hasExplicitAnchorBias = true)
        }

        // 4. Compact 6-digit YYMMDD
        if (allowSixDigit) {
            val compact6Matcher = COMPACT_6_DIGIT_REGEX.matcher(normalized)
            while (compact6Matcher.find()) {
                if (overlapsMatched(compact6Matcher.start(), compact6Matcher.end())) continue
                val yy = compact6Matcher.group(1)?.toIntOrNull() ?: continue
                val month = compact6Matcher.group(2)?.toIntOrNull() ?: continue
                val day = compact6Matcher.group(3)?.toIntOrNull() ?: continue
                val date = tryConstructDate(2000 + yy, month, day) ?: continue
                recordCandidate(date, compact6Matcher.start(), compact6Matcher.end(), hasExplicitAnchorBias = false)
            }
        }

        return results
    }

    private fun repairDotMatrixSpaces(text: String): String {
        var out = SPLIT_YEAR_REGEX.matcher(text).replaceAll("$1$2")
        out = SPLIT_YEAR_MD_REGEX.matcher(out).replaceAll("$1-$2-$3")
        out = SPLIT_YM_DAY_REGEX.matcher(out).replaceAll("$1-$2-$3")
        return out
    }

    private fun detectKeywordType(text: String): OcrDateType {
        val hasExp = EXP_CHINESE_KEYWORDS.any { text.contains(it, ignoreCase = true) } ||
            EXP_ENGLISH_REGEX.matcher(text).find()
        val hasMfg = MFG_CHINESE_KEYWORDS.any { text.contains(it, ignoreCase = true) } ||
            MFG_ENGLISH_REGEX.matcher(text).find()

        return when {
            hasExp && !hasMfg -> OcrDateType.EXPIRY
            hasMfg && !hasExp -> OcrDateType.PRODUCTION
            hasExp && hasMfg -> {
                // If both appear in the same snippet, pick whichever appears closer to the end (nearest the date)
                val lastExp = EXP_CHINESE_KEYWORDS.mapNotNull { text.lastIndexOf(it, ignoreCase = true).takeIf { idx -> idx >= 0 } }.maxOrNull() ?: -1
                val lastMfg = MFG_CHINESE_KEYWORDS.mapNotNull { text.lastIndexOf(it, ignoreCase = true).takeIf { idx -> idx >= 0 } }.maxOrNull() ?: -1
                if (lastExp >= lastMfg) OcrDateType.EXPIRY else OcrDateType.PRODUCTION
            }
            else -> OcrDateType.UNKNOWN
        }
    }

    private fun candidatePriority(cand: ParsedDateCandidate): Int {
        var score = 0
        if (cand.dateType != OcrDateType.UNKNOWN) score += 10
        if (cand.isHighConfidence) score += 5
        if (cand.reasonHint != null) score += 2
        return score
    }

    private fun selectPrimaryCandidate(
        sortedCandidates: List<ParsedDateCandidate>,
        referenceDate: LocalDate
    ): ParsedDateCandidate {
        return sortedCandidates.firstOrNull {
            it.dateType == OcrDateType.PRODUCTION && !it.date.isAfter(referenceDate.plusDays(1))
        }
            ?: sortedCandidates.firstOrNull { it.dateType == OcrDateType.EXPIRY }
            ?: sortedCandidates.first()
    }

    private fun tryConstructDate(year: Int, month: Int, day: Int): LocalDate? {
        return try {
            LocalDate.of(year, month, day)
        } catch (_: Exception) {
            null
        }
    }
}
