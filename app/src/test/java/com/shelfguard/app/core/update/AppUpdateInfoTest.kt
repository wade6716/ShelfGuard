package com.shelfguard.app.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateInfoTest {

    @Test
    fun hasMultipleSources_requiresBothUrls() {
        val dualSource = AppUpdateInfo(
            versionName = "1.0.10",
            releaseTitle = "鲜盾 1.0.10",
            releaseNotes = "更新日志",
            publishedDate = "2026-11-30",
            downloadUrl = "https://example.supabase.co/storage/v1/object/public/releases/ShelfGuard-v1.0.10-arm64-v8a.apk",
            apkSize = 19_000_000L,
            releasePageUrl = "https://github.com/wade6716/ShelfGuard/releases/tag/v1.0.10",
            supabaseDownloadUrl = "https://example.supabase.co/storage/v1/object/public/releases/ShelfGuard-v1.0.10-arm64-v8a.apk",
            githubDownloadUrl = "https://github.com/wade6716/ShelfGuard/releases/download/v1.0.10/ShelfGuard-v1.0.10-arm64-v8a.apk"
        )
        assertTrue(dualSource.hasMultipleSources)

        val githubOnly = dualSource.copy(supabaseDownloadUrl = "")
        assertFalse(githubOnly.hasMultipleSources)
    }

    @Test
    fun resolveDownloadUrl_selectsChannelAndFallsBackGracefully() {
        val supabaseUrl = "https://example.supabase.co/storage/v1/object/public/releases/ShelfGuard-v1.0.10-arm64-v8a.apk"
        val githubUrl = "https://github.com/wade6716/ShelfGuard/releases/download/v1.0.10/ShelfGuard-v1.0.10-arm64-v8a.apk"

        val dualSource = AppUpdateInfo(
            versionName = "1.0.10",
            releaseTitle = "鲜盾 1.0.10",
            releaseNotes = "更新日志",
            publishedDate = "2026-11-30",
            downloadUrl = supabaseUrl,
            apkSize = 19_000_000L,
            releasePageUrl = "https://github.com/wade6716/ShelfGuard/releases/tag/v1.0.10",
            supabaseDownloadUrl = supabaseUrl,
            githubDownloadUrl = githubUrl
        )

        assertEquals(supabaseUrl, dualSource.resolveDownloadUrl(UpdateDownloadChannel.SUPABASE))
        assertEquals(githubUrl, dualSource.resolveDownloadUrl(UpdateDownloadChannel.GITHUB))

        val githubOnly = dualSource.copy(
            downloadUrl = githubUrl,
            supabaseDownloadUrl = ""
        )
        assertEquals(githubUrl, githubOnly.resolveDownloadUrl(UpdateDownloadChannel.SUPABASE))
        assertEquals(githubUrl, githubOnly.resolveDownloadUrl(UpdateDownloadChannel.GITHUB))
    }
}
