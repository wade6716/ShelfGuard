package com.shelfguard.app.core.util

import java.time.LocalDate

/**
 * Sliding window multi-frame voter for OCR date stabilization.
 * For high-confidence anchor matches (e.g. explicitly labeled '生产日期 2025-10-15'),
 * passes through immediately.
 * For plain numeric matches, requires [requiredVotes] matching candidates within [windowSize] frames.
 */
class DateOcrVoter(
    private val windowSize: Int = 5,
    private val requiredVotes: Int = 2
) {
    private val window = ArrayDeque<Pair<LocalDate, OcrDateType>>(windowSize)

    @Synchronized
    fun submitCandidate(candidate: LocalDate?, isHighConfidence: Boolean = false): LocalDate? {
        if (candidate == null) return null
        return submitResult(DateParseResult(candidate, isHighConfidence, OcrDateType.UNKNOWN))?.date
    }

    @Synchronized
    fun submitResult(result: DateParseResult?): DateParseResult? {
        if (result == null) return null

        if (result.isHighConfidence) {
            window.clear()
            return result
        }

        if (window.size >= windowSize) {
            window.removeFirst()
        }
        window.addLast(result.date to result.dateType)

        val counts = window.groupingBy { it.first }.eachCount()
        val winnerEntry = counts.entries.firstOrNull { it.value >= requiredVotes } ?: return null

        val winningDate = winnerEntry.key
        val winningType = window.lastOrNull { it.first == winningDate }?.second ?: OcrDateType.UNKNOWN
        window.clear()
        return DateParseResult(winningDate, isHighConfidence = false, dateType = winningType)
    }

    @Synchronized
    fun reset() {
        window.clear()
    }
}
