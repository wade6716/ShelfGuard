package com.shelfguard.app.core.util

import java.time.LocalDate

/**
 * Sliding window multi-frame voter for OCR date stabilization.
 * When [allowHighConfidenceBypass] is true, high-confidence anchor matches pass immediately;
 * when false (recommended for live camera OCR), ALL candidates must achieve [requiredVotes]
 * consistent detections inside [windowSize] frames before being emitted.
 */
class DateOcrVoter(
    private val windowSize: Int = 5,
    private val requiredVotes: Int = 2,
    private val allowHighConfidenceBypass: Boolean = true
) {
    private val window = ArrayDeque<DateParseResult>(windowSize)

    @Synchronized
    fun submitCandidate(candidate: LocalDate?, isHighConfidence: Boolean = false): LocalDate? {
        if (candidate == null) return null
        return submitResult(DateParseResult(candidate, isHighConfidence, OcrDateType.UNKNOWN))?.date
    }

    @Synchronized
    fun submitResult(result: DateParseResult?): DateParseResult? {
        if (result == null) return null

        if (allowHighConfidenceBypass && result.isHighConfidence) {
            window.clear()
            return result
        }

        if (window.size >= windowSize) {
            window.removeFirst()
        }
        window.addLast(result)

        val counts = window.groupingBy { it.date }.eachCount()
        val winnerEntry = counts.entries.firstOrNull { it.value >= requiredVotes } ?: return null

        val winningDate = winnerEntry.key
        val winningResult = window
            .filter { it.date == winningDate }
            .maxWithOrNull(
                compareBy<DateParseResult>(
                    { it.alternativeCandidates.size },
                    { if (it.dateType != OcrDateType.UNKNOWN) 1 else 0 },
                    { if (it.isHighConfidence) 1 else 0 }
                )
            )
            ?: result

        window.clear()
        return winningResult
    }

    @Synchronized
    fun reset() {
        window.clear()
    }
}
