package com.shelfguard.app.core.update

import com.google.gson.annotations.SerializedName

/**
 * Data models for GitHub Releases / App Update API
 */
data class GitHubRelease(
    @SerializedName("tag_name") val tagName: String,
    @SerializedName("name") val name: String?,
    @SerializedName("body") val body: String?,
    @SerializedName("published_at") val publishedAt: String?,
    @SerializedName("html_url") val htmlUrl: String?,
    @SerializedName("assets") val assets: List<GitHubAsset>?
)

data class GitHubAsset(
    @SerializedName("name") val name: String,
    @SerializedName("size") val size: Long,
    @SerializedName("browser_download_url") val downloadUrl: String,
    @SerializedName("content_type") val contentType: String?
)

enum class UpdateDownloadChannel(
    val label: String,
    val subtitle: String
) {
    SUPABASE("Supabase（默认推荐）", "高速直连，下载更稳定"),
    GITHUB("GitHub", "开源仓库备用通道")
}

/**
 * Parsed update information ready for UI presentation and download
 */
data class AppUpdateInfo(
    val versionName: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val publishedDate: String,
    val downloadUrl: String,
    val apkSize: Long,
    val releasePageUrl: String,
    val updateSource: String = "Supabase",
    val isForceUpdate: Boolean = false,
    val supabaseDownloadUrl: String = "",
    val githubDownloadUrl: String = ""
) {
    val hasMultipleSources: Boolean
        get() = supabaseDownloadUrl.isNotBlank() && githubDownloadUrl.isNotBlank()

    fun resolveDownloadUrl(channel: UpdateDownloadChannel): String {
        return when (channel) {
            UpdateDownloadChannel.SUPABASE -> supabaseDownloadUrl.ifBlank { downloadUrl }
            UpdateDownloadChannel.GITHUB -> githubDownloadUrl.ifBlank { downloadUrl }
        }
    }
}

/**
 * Data model for Supabase app_releases table
 */
data class SupabaseRelease(
    @SerializedName("id") val id: Long? = null,
    @SerializedName("version_code") val versionCode: Long = 0L,
    @SerializedName("version_name") val versionName: String = "",
    @SerializedName("release_title") val releaseTitle: String? = null,
    @SerializedName("release_notes") val releaseNotes: String? = null,
    @SerializedName("download_url") val downloadUrl: String = "",
    @SerializedName("apk_size") val apkSize: Long = 0L,
    @SerializedName("is_force_update") val isForceUpdate: Boolean = false,
    @SerializedName("published_at") val publishedAt: String? = null
)

/**
 * UI State for update check and download process
 */
sealed class UpdateUiState {
    object Idle : UpdateUiState()
    object Checking : UpdateUiState()
    data class NoUpdate(val currentVersion: String) : UpdateUiState()
    data class UpdateAvailable(val updateInfo: AppUpdateInfo) : UpdateUiState()
    data class Downloading(
        val progressPercent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val updateInfo: AppUpdateInfo
    ) : UpdateUiState()
    data class DownloadComplete(
        val apkFile: java.io.File,
        val updateInfo: AppUpdateInfo
    ) : UpdateUiState()
    data class Error(val message: String) : UpdateUiState()
}
