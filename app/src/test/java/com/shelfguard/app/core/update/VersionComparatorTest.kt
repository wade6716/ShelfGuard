package com.shelfguard.app.core.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionComparatorTest {

    @Test
    fun testPatchVersionIncrement() {
        assertTrue(VersionComparator.isNewer("v1.0.1", "1.0.0"))
        assertTrue(VersionComparator.isNewer("1.0.1", "1.0.0"))
        assertTrue(VersionComparator.isNewer("v1.0.10", "1.0.9"))
    }

    @Test
    fun testMinorAndMajorIncrement() {
        assertTrue(VersionComparator.isNewer("1.1.0", "1.0.9"))
        assertTrue(VersionComparator.isNewer("v2.0.0", "1.9.9"))
        assertTrue(VersionComparator.isNewer("2.0.0", "1.0.0"))
    }

    @Test
    fun testSameOrOlderVersion() {
        assertFalse(VersionComparator.isNewer("1.0.0", "1.0.0"))
        assertFalse(VersionComparator.isNewer("v1.0.0", "1.0.0"))
        assertFalse(VersionComparator.isNewer("0.9.9", "1.0.0"))
        assertFalse(VersionComparator.isNewer("v0.8.2", "1.0.0"))
    }

    @Test
    fun testPrereleaseAndSuffixes() {
        assertTrue(VersionComparator.isNewer("v1.0.1-beta", "1.0.0"))
        assertFalse(VersionComparator.isNewer("v1.0.0-rc1", "1.0.0"))
    }

    @Test
    fun testDifferentLengthParts() {
        assertTrue(VersionComparator.isNewer("1.0.0.1", "1.0.0"))
        assertFalse(VersionComparator.isNewer("1.0.0", "1.0.0.1"))
        assertTrue(VersionComparator.isNewer("1.1", "1.0.5"))
    }
}
