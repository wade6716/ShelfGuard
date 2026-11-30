package com.shelfguard.app.core.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.shelfguard.app.BuildConfig
import com.shelfguard.app.core.config.SupabaseConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    private val gson = Gson()
    private val updatePrefs = context.getSharedPreferences("shelfguard_update", Context.MODE_PRIVATE)
    private val syncPrefs = context.getSharedPreferences("shelfguard_sync", Context.MODE_PRIVATE)

    private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    companion object {
        const val DEFAULT_GITHUB_REPO = "wade6716/ShelfGuard"
        const val GITHUB_REPO_URL = "https://github.com/$DEFAULT_GITHUB_REPO"
        private const val PREF_AUTO_CHECK = "auto_check_update"
        private const val PREF_LAST_CHECK = "last_check_timestamp"
        private const val PREF_DISMISSED_VERSION = "dismissed_version"
        private const val PREF_CUSTOM_REPO = "custom_github_repo"
        private const val PREF_UPDATE_CHANNEL = "update_channel" // "supabase" or "github"
    }

    var isAutoCheckEnabled: Boolean
        get() = updatePrefs.getBoolean(PREF_AUTO_CHECK, true)
        set(value) = updatePrefs.edit().putBoolean(PREF_AUTO_CHECK, value).apply()

    var customGithubRepo: String
        get() = updatePrefs.getString(PREF_CUSTOM_REPO, DEFAULT_GITHUB_REPO) ?: DEFAULT_GITHUB_REPO
        set(value) = updatePrefs.edit().putString(PREF_CUSTOM_REPO, value.trim()).apply()

    var updateChannel: String
        get() = updatePrefs.getString(PREF_UPDATE_CHANNEL, "supabase") ?: "supabase"
        set(value) = updatePrefs.edit().putString(PREF_UPDATE_CHANNEL, value).apply()

    var lastCheckTimestamp: Long
        get() = updatePrefs.getLong(PREF_LAST_CHECK, 0L)
        private set(value) = updatePrefs.edit().putLong(PREF_LAST_CHECK, value).apply()

    fun dismissVersion(version: String) {
        updatePrefs.edit().putString(PREF_DISMISSED_VERSION, version).apply()
    }

    fun isVersionDismissed(version: String): Boolean {
        return updatePrefs.getString(PREF_DISMISSED_VERSION, null) == version
    }

    fun getCurrentVersionName(): String {
        return try {
            BuildConfig.VERSION_NAME
        } catch (e: Throwable) {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            pInfo.versionName ?: "1.0.0"
        }
    }

    fun getCurrentVersionCode(): Long {
        return try {
            BuildConfig.VERSION_CODE.toLong()
        } catch (e: Throwable) {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode.toLong()
            }
        }
    }

    /**
     * Check for latest release
     * Priority:
     * 1. Supabase Cloud Database (app_releases table) - ideal for private repositories and fast domestic downloads
     * 2. GitHub Releases API - fallback for public releases
     *
     * @param isSilent true for background startup check (doesn't overwrite state if no update or dismissed)
     */
    suspend fun checkForUpdates(isSilent: Boolean = false): Result<AppUpdateInfo?> = withContext(Dispatchers.IO) {
        if (!isSilent) {
            _updateState.value = UpdateUiState.Checking
        }

        val currentVersion = getCurrentVersionName()
        val currentCode = getCurrentVersionCode()

        // 1. Try Supabase update first (Works with private repos + fast domestic downloads)
        val supabaseResult = checkSupabaseUpdate(currentVersion, currentCode)
        lastCheckTimestamp = System.currentTimeMillis()

        if (supabaseResult.isSuccess) {
            val updateInfo = supabaseResult.getOrNull()
            if (updateInfo != null) {
                if (isSilent && isVersionDismissed(updateInfo.versionName)) {
                    return@withContext Result.success(null)
                }
                _updateState.value = UpdateUiState.UpdateAvailable(updateInfo)
                return@withContext Result.success(updateInfo)
            } else {
                // Supabase checked successfully and determined current version is up to date!
                if (!isSilent) {
                    _updateState.value = UpdateUiState.NoUpdate(currentVersion)
                }
                return@withContext Result.success(null)
            }
        }

        // 2. Fallback to GitHub Releases (if Supabase table not created yet or network failed)
        val githubResult = checkGithubUpdate(currentVersion)
        if (githubResult.isSuccess) {
            val updateInfo = githubResult.getOrNull()
            if (updateInfo != null) {
                if (isSilent && isVersionDismissed(updateInfo.versionName)) {
                    return@withContext Result.success(null)
                }
                _updateState.value = UpdateUiState.UpdateAvailable(updateInfo)
                return@withContext Result.success(updateInfo)
            } else {
                if (!isSilent) {
                    _updateState.value = UpdateUiState.NoUpdate(currentVersion)
                }
                return@withContext Result.success(null)
            }
        }

        // Both channels reported failure or not found
        val errorMsg = supabaseResult.exceptionOrNull()?.message
            ?: githubResult.exceptionOrNull()?.message
            ?: "未能获取版本更新信息"

        if (!isSilent) {
            _updateState.value = UpdateUiState.Error(errorMsg)
        }
        Result.failure(Exception(errorMsg))
    }

    private fun preferredAbiTag(): String {
        val abis = Build.SUPPORTED_ABIS ?: emptyArray()
        return if (abis.any { it.equals("arm64-v8a", ignoreCase = true) }) {
            "arm64-v8a"
        } else {
            "armeabi-v7a"
        }
    }

    /**
     * Query Supabase app_releases table (lightweight metadata pointing to GitHub Releases APK)
     */
    private fun checkSupabaseUpdate(
        currentVersionName: String,
        currentVersionCode: Long
    ): Result<AppUpdateInfo?> {
        if (!SupabaseConfig.isConfigured) {
            return Result.failure(Exception("暂未开启在线更新检查"))
        }
        val supabaseUrl = SupabaseConfig.DEFAULT_URL
        val supabaseKey = SupabaseConfig.DEFAULT_KEY

        return try {
            val cleanUrl = supabaseUrl.trim().removeSuffix("/")
            val endpoint = "$cleanUrl/rest/v1/app_releases?select=*&order=version_code.desc&limit=1"

            val request = Request.Builder()
                .url(endpoint)
                .addHeader("apikey", supabaseKey.trim())
                .addHeader("Authorization", "Bearer ${supabaseKey.trim()}")
                .addHeader("Accept", "application/json")
                .header("User-Agent", "ShelfGuard-Android-App")
                .build()

            val response = okHttpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                return Result.failure(Exception("检查更新失败，请稍后重试"))
            }

            val bodyString = response.body?.string() ?: ""
            val listType = object : TypeToken<List<SupabaseRelease>>() {}.type
            val releases: List<SupabaseRelease> = gson.fromJson(bodyString, listType) ?: emptyList()

            if (releases.isEmpty()) {
                return Result.success(null)
            }

            val latest = releases.first()
            val isNewer = if (latest.versionCode > 0 && currentVersionCode > 0) {
                latest.versionCode > currentVersionCode
            } else {
                VersionComparator.isNewer(latest.versionName, currentVersionName)
            }

            if (!isNewer) {
                return Result.success(null)
            }

            val abiTag = preferredAbiTag()
            val resolvedUrl = if (abiTag == "armeabi-v7a" && latest.downloadUrl.endsWith("-arm64-v8a.apk")) {
                latest.downloadUrl.removeSuffix("-arm64-v8a.apk") + "-armeabi-v7a.apk"
            } else {
                latest.downloadUrl
            }
            val resolvedSize = if (resolvedUrl != latest.downloadUrl) 0L else latest.apkSize

            val repo = customGithubRepo.ifBlank { DEFAULT_GITHUB_REPO }
            val cleanVer = latest.versionName.trim().removePrefix("v").removePrefix("V")
            val tagName = "v$cleanVer"
            val githubFallbackUrl = "https://github.com/$repo/releases/download/$tagName/ShelfGuard-v$cleanVer-$abiTag.apk"
            val isSupabaseHosted = resolvedUrl.contains("/storage/v1/object/public", ignoreCase = true)

            val updateInfo = AppUpdateInfo(
                versionName = latest.versionName,
                releaseTitle = latest.releaseTitle?.ifBlank { "鲜盾 ${latest.versionName}" } ?: "鲜盾 ${latest.versionName}",
                releaseNotes = latest.releaseNotes?.ifBlank { "性能优化与功能体验升级" } ?: "性能优化与功能体验升级",
                publishedDate = latest.publishedAt?.take(10) ?: "",
                downloadUrl = resolvedUrl,
                apkSize = resolvedSize,
                releasePageUrl = "https://github.com/$repo/releases/tag/$tagName",
                updateSource = "",
                isForceUpdate = latest.isForceUpdate,
                supabaseDownloadUrl = if (isSupabaseHosted) resolvedUrl else "",
                githubDownloadUrl = if (isSupabaseHosted) githubFallbackUrl else resolvedUrl
            )
            Result.success(updateInfo)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Query GitHub Releases API (supports both stable /latest and prerelease tags)
     */
    private fun checkGithubUpdate(currentVersion: String): Result<AppUpdateInfo?> {
        return try {
            val repo = customGithubRepo.ifBlank { DEFAULT_GITHUB_REPO }
            val latestUrl = "https://api.github.com/repos/$repo/releases/latest"

            val latestRequest = Request.Builder()
                .url(latestUrl)
                .header("Accept", "application/vnd.github.v3+json")
                .header("User-Agent", "ShelfGuard-Android-App")
                .build()

            val latestResponse = okHttpClient.newCall(latestRequest).execute()
            val release: GitHubRelease? = if (latestResponse.isSuccessful) {
                val bodyString = latestResponse.body?.string() ?: ""
                gson.fromJson(bodyString, GitHubRelease::class.java)
            } else if (latestResponse.code == 404) {
                // /releases/latest skips prereleases; fall back to most recent release including prereleases
                val listUrl = "https://api.github.com/repos/$repo/releases?per_page=1"
                val listReq = Request.Builder()
                    .url(listUrl)
                    .header("Accept", "application/vnd.github.v3+json")
                    .header("User-Agent", "ShelfGuard-Android-App")
                    .build()
                val listResp = okHttpClient.newCall(listReq).execute()
                if (!listResp.isSuccessful) {
                    return if (listResp.code == 404) Result.success(null)
                    else Result.failure(Exception("检查更新失败，请稍后重试"))
                }
                val listBody = listResp.body?.string() ?: ""
                val listType = object : TypeToken<List<GitHubRelease>>() {}.type
                val items: List<GitHubRelease> = gson.fromJson(listBody, listType) ?: emptyList()
                items.firstOrNull()
            } else {
                return Result.failure(Exception("检查更新失败，请稍后重试"))
            }

            if (release == null || release.tagName.isBlank()) {
                return Result.success(null)
            }

            val isNewer = VersionComparator.isNewer(release.tagName, currentVersion)
            if (!isNewer) {
                return Result.success(null)
            }

            val abiTag = preferredAbiTag()
            val apkAsset = release.assets?.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true) && it.name.contains(abiTag, ignoreCase = true)
            } ?: release.assets?.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true)
            }

            val downloadUrl = apkAsset?.downloadUrl ?: release.htmlUrl ?: ""
            val apkSize = apkAsset?.size ?: 0L

            val updateInfo = AppUpdateInfo(
                versionName = release.tagName,
                releaseTitle = release.name ?: "鲜盾 ${release.tagName}",
                releaseNotes = release.body ?: "性能优化与问题修复",
                publishedDate = release.publishedAt?.take(10) ?: "",
                downloadUrl = downloadUrl,
                apkSize = apkSize,
                releasePageUrl = release.htmlUrl ?: "https://github.com/$repo/releases",
                updateSource = "",
                isForceUpdate = false,
                supabaseDownloadUrl = "",
                githubDownloadUrl = downloadUrl
            )
            Result.success(updateInfo)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Download the APK file and notify progress
     */
    suspend fun downloadApk(
        updateInfo: AppUpdateInfo,
        channel: UpdateDownloadChannel = UpdateDownloadChannel.SUPABASE
    ): Result<File> = withContext(Dispatchers.IO) {
        val targetUrl = updateInfo.resolveDownloadUrl(channel)
        val isDirectApk = targetUrl.contains(".apk", ignoreCase = true) ||
                targetUrl.contains("/storage/v1/object/public", ignoreCase = true)

        if (!isDirectApk && targetUrl.contains("github.com") && !targetUrl.contains("/download/")) {
            val err = "当前版本暂不支持应用内下载，请前往下载页获取"
            _updateState.value = UpdateUiState.Error(err)
            return@withContext Result.failure(Exception(err))
        }

        try {
            val downloadClient = okHttpClient.newBuilder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .build()

            val request = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", "ShelfGuard-Android-App")
                .build()

            val response = downloadClient.newCall(request).execute()
            if (!response.isSuccessful) {
                val err = "下载失败，请检查网络后重试"
                _updateState.value = UpdateUiState.Error(err)
                return@withContext Result.failure(Exception(err))
            }

            val body = response.body ?: throw Exception("下载内容异常，请重试")
            val totalBytes = if (updateInfo.apkSize > 0) updateInfo.apkSize else body.contentLength()

            val updateDir = File(context.externalCacheDir ?: context.cacheDir, "updates").apply { mkdirs() }
            val cleanVersion = updateInfo.versionName.replace(Regex("[^a-zA-Z0-9.-]"), "_")
            val destinationFile = File(updateDir, "ShelfGuard_$cleanVersion.apk")

            if (destinationFile.exists()) {
                destinationFile.delete()
            }

            var downloadedBytes = 0L
            val buffer = ByteArray(8 * 1024)
            val inputStream: InputStream = body.byteStream()
            val outputStream = FileOutputStream(destinationFile)

            var lastReportTime = 0L

            inputStream.use { input ->
                outputStream.use { output ->
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        downloadedBytes += bytesRead

                        val now = System.currentTimeMillis()
                        if (now - lastReportTime > 200 || downloadedBytes == totalBytes) {
                            lastReportTime = now
                            val percent = if (totalBytes > 0) {
                                ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100)
                            } else {
                                -1
                            }
                            _updateState.value = UpdateUiState.Downloading(
                                progressPercent = percent,
                                downloadedBytes = downloadedBytes,
                                totalBytes = totalBytes,
                                updateInfo = updateInfo
                            )
                        }
                    }
                    output.flush()
                }
            }

            _updateState.value = UpdateUiState.DownloadComplete(destinationFile, updateInfo)
            Result.success(destinationFile)
        } catch (e: Exception) {
            val err = "下载中断，请检查网络后重试"
            _updateState.value = UpdateUiState.Error(err)
            Result.failure(e)
        }
    }

    /**
     * Trigger Android Package Installer to install the downloaded APK
     */
    fun installApk(apkFile: File): Result<Unit> {
        if (!apkFile.exists() || apkFile.length() == 0L) {
            return Result.failure(Exception("安装包不存在或已损坏，请重新下载"))
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val canInstall = context.packageManager.canRequestPackageInstalls()
                if (!canInstall) {
                    val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(settingsIntent)
                    return Result.failure(Exception("请在系统设置中允许鲜盾安装应用后重试"))
                }
            }

            val apkUri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )

            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            context.startActivity(installIntent)
            return Result.success(Unit)
        } catch (e: Exception) {
            return Result.failure(e)
        }
    }

    fun resetState() {
        _updateState.value = UpdateUiState.Idle
    }
}
