package com.shelfguard.app.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class DateOcrVoterTest {

    @Test
    fun testTwoConsecutiveVotesConfirm() {
        val voter = DateOcrVoter(windowSize = 4, requiredVotes = 2)
        val dateA = LocalDate.of(2026, 5, 18)

        // 1st vote: not enough
        val r1 = voter.submitCandidate(dateA)
        assertNull(r1)

        // 2nd vote: hits 2 votes threshold, returns winner and resets
        val r2 = voter.submitCandidate(dateA)
        assertEquals(dateA, r2)

        // After reset, window is empty, 1 vote not enough
        val r3 = voter.submitCandidate(dateA)
        assertNull(r3)
    }

    @Test
    fun testWindowFiltersJitterAndConfirmsMajority() {
        val voter = DateOcrVoter(windowSize = 4, requiredVotes = 2)
        val dateA = LocalDate.of(2026, 5, 18)
        val dateNoise1 = LocalDate.of(2026, 5, 19)
        val dateNoise2 = LocalDate.of(2026, 5, 20)

        assertNull(voter.submitCandidate(dateA))      // window: [dateA]
        assertNull(voter.submitCandidate(dateNoise1)) // window: [dateA, noise1]
        assertNull(voter.submitCandidate(dateNoise2)) // window: [dateA, noise1, noise2]

        // 4th frame: dateA arrives again -> votes for dateA = 2 -> confirmed!
        val r4 = voter.submitCandidate(dateA)
        assertEquals(dateA, r4)
    }

    @Test
    fun testResetClearsWindow() {
        val voter = DateOcrVoter(windowSize = 4, requiredVotes = 2)
        val dateA = LocalDate.of(2026, 5, 18)

        voter.submitCandidate(dateA)
        voter.reset()

        // After reset, 1st candidate should not trigger
        assertNull(voter.submitCandidate(dateA))
    }

    @Test
    fun testHighConfidenceInstantConfirm() {
        val voter = DateOcrVoter(windowSize = 5, requiredVotes = 2)
        val dateA = LocalDate.of(2025, 11, 10)

        // With isHighConfidence = true, immediately confirms on 1st frame
        val result = voter.submitCandidate(dateA, isHighConfidence = true)
        assertEquals(dateA, result)
    }

    @Test
    fun testSubmitResultPreservesOcrDateType() {
        val voter = DateOcrVoter(windowSize = 4, requiredVotes = 2)
        val expDate = LocalDate.of(2027, 5, 1)

        val immediate = voter.submitResult(
            DateParseResult(expDate, isHighConfidence = true, dateType = OcrDateType.EXPIRY)
        )
        assertEquals(expDate, immediate?.date)
        assertEquals(OcrDateType.EXPIRY, immediate?.dateType)

        val prodDate = LocalDate.of(2026, 6, 1)
        assertNull(voter.submitResult(DateParseResult(prodDate, isHighConfidence = false, dateType = OcrDateType.PRODUCTION)))
        val voted = voter.submitResult(DateParseResult(prodDate, isHighConfidence = false, dateType = OcrDateType.PRODUCTION))
        assertEquals(prodDate, voted?.date)
        assertEquals(OcrDateType.PRODUCTION, voted?.dateType)
    }

    @Test
    fun testStrictTwoFrameVoteIgnoresHighConfidenceBypassAndPicksRichestResult() {
        val strictVoter = DateOcrVoter(
            windowSize = 5,
            requiredVotes = 2,
            allowHighConfidenceBypass = false
        )
        val prodDate = LocalDate.of(2026, 3, 1)
        val expDate = LocalDate.of(2026, 9, 1)

        // Frame 1: high-confidence single date -> must NOT bypass when allowHighConfidenceBypass = false
        val first = DateParseResult(prodDate, isHighConfidence = true, dateType = OcrDateType.PRODUCTION)
        assertNull(strictVoter.submitResult(first))

        // Frame 2: same date WITH alternative expiry candidate -> confirms and returns the richer result
        val second = DateParseResult(
            date = prodDate,
            isHighConfidence = true,
            dateType = OcrDateType.PRODUCTION,
            alternativeCandidates = listOf(
                ParsedDateCandidate(prodDate, OcrDateType.PRODUCTION, true),
                ParsedDateCandidate(expDate, OcrDateType.EXPIRY, true)
            )
        )
        val confirmed = strictVoter.submitResult(second)
        assertEquals(prodDate, confirmed?.date)
        assertEquals(2, confirmed?.alternativeCandidates?.size)
    }
}
