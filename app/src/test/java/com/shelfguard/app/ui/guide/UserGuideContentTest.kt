package com.shelfguard.app.ui.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserGuideContentTest {

    @Test
    fun testSectionsExist() {
        val sections = UserGuideContent.sections
        assertTrue("Sections should not be empty", sections.isNotEmpty())
        assertEquals(6, sections.size)

        val sectionIds = sections.map { it.id }
        assertTrue(sectionIds.contains("core"))
        assertTrue(sectionIds.contains("scanner"))
        assertTrue(sectionIds.contains("dashboard"))
        assertTrue(sectionIds.contains("catalog"))
        assertTrue(sectionIds.contains("backup"))
        assertTrue(sectionIds.contains("update"))
    }

    @Test
    fun testQuickScenarios() {
        val scenarios = UserGuideContent.quickScenarios
        assertTrue(scenarios.isNotEmpty())
        assertTrue(scenarios.any { it.scenario.contains("今年商品") })
        assertTrue(scenarios.any { it.scenario.contains("去年商品") })
        assertTrue(scenarios.any { it.action.contains("重选") })
    }

    @Test
    fun testSearchFunctionality() {
        // Search "盲打"
        val blindKeypadResults = UserGuideContent.search("盲打")
        assertFalse("Search for '盲打' should yield results", blindKeypadResults.isEmpty())
        assertTrue(blindKeypadResults.any { it.title.contains("盲打") || it.content.contains("盲打") })

        // Search "重选"
        val reselectResults = UserGuideContent.search("重选")
        assertFalse(reselectResults.isEmpty())
        assertTrue(reselectResults.any { it.title.contains("容错") || it.steps.any { s -> s.contains("重选") } })

        // Search "拍照"
        val photoResults = UserGuideContent.search("拍照")
        assertFalse(photoResults.isEmpty())

        // Search blank
        val emptyResults = UserGuideContent.search("   ")
        assertTrue(emptyResults.isEmpty())

        // Search non-existing
        val noneResults = UserGuideContent.search("xyznonexistentterm123")
        assertTrue(noneResults.isEmpty())
    }
}
