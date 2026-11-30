package com.shelfguard.app.ui.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.shelfguard.app.core.auth.UserSession
import com.shelfguard.app.core.auth.UserSessionManager
import com.shelfguard.app.core.config.ShelfLifeBracket
import com.shelfguard.app.core.config.ThresholdConfigManager
import com.shelfguard.app.core.feedback.FeedbackManager
import com.shelfguard.app.core.feedback.FeedbackMode
import com.shelfguard.app.core.feedback.TtsEngineStatus
import com.shelfguard.app.core.image.ImageStorageManager
import com.shelfguard.app.core.image.ImageStorageStats
import com.shelfguard.app.core.update.AppUpdateManager
import com.shelfguard.app.core.update.UpdateUiState
import com.shelfguard.app.core.util.ExpiryCalculator
import com.shelfguard.app.data.backup.BackupManager
import com.shelfguard.app.data.repository.ShelfRepository
import com.shelfguard.app.data.sync.CloudSyncWorker
import com.shelfguard.app.data.sync.DailyExpiryCheckWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SyncUiState(
    val session: UserSession = UserSession(),
    val isNetworkOnline: Boolean = true,
    val isSyncingNow: Boolean = false,
    val lastSyncSuccessTime: Long = 0L,
    val lastSyncError: String = "",
    val pendingCount: Int = 0,
    val failedCount: Int = 0,
    val productCount: Int = 0,
    val batchCount: Int = 0,
    val storageStats: ImageStorageStats = ImageStorageStats(0, 0L),
    val feedbackMode: FeedbackMode = FeedbackMode.VOICE,
    val ttsStatus: TtsEngineStatus = TtsEngineStatus.INITIALIZING,
    val autoCheckUpdate: Boolean = true,
    val currentVersionName: String = "1.0.0",
    val isCheckingUpdate: Boolean = false,
    val isOperatingBackup: Boolean = false,
    val backupStatusText: String = "",
    val snackbarMessage: String? = null
)

@HiltViewModel
class SyncViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: ShelfRepository,
    private val backupManager: BackupManager,
    private val imageStorageManager: ImageStorageManager,
    val updateManager: AppUpdateManager,
    val thresholdConfigManager: ThresholdConfigManager,
    private val userSessionManager: UserSessionManager,
    private val feedbackManager: FeedbackManager
) : ViewModel() {

    private val syncPrefs = context.getSharedPreferences("shelfguard_sync", Context.MODE_PRIVATE)

    private val _localState = MutableStateFlow(
        LocalMutableState(
            isNetworkOnline = checkNetworkOnline(),
            lastSyncSuccessTime = syncPrefs.getLong("last_sync_success_time", 0L),
            lastSyncError = syncPrefs.getString("last_sync_error", "") ?: "",
            storageStats = imageStorageManager.getStorageStatistics(),
            autoCheckUpdate = updateManager.isAutoCheckEnabled,
            currentVersionName = updateManager.getCurrentVersionName()
        )
    )

    val updateUiState: StateFlow<UpdateUiState> = updateManager.updateState

    private data class LocalMutableState(
        val isNetworkOnline: Boolean = true,
        val isSyncingNow: Boolean = false,
        val lastSyncSuccessTime: Long = 0L,
        val lastSyncError: String = "",
        val storageStats: ImageStorageStats = ImageStorageStats(0, 0L),
        val autoCheckUpdate: Boolean = true,
        val currentVersionName: String = "1.0.0",
        val isCheckingUpdate: Boolean = false,
        val isOperatingBackup: Boolean = false,
        val backupStatusText: String = "",
        val snackbarMessage: String? = null
    )

    private val countsFlow = combine(
        repository.getPendingMutationsCountFlow(),
        repository.getFailedMutationsCountFlow(),
        repository.getProductCountFlow(),
        repository.getBatchCountFlow()
    ) { pending, failed, products, batches ->
        listOf(pending, failed, products, batches)
    }

    val uiState: StateFlow<SyncUiState> = combine(
        userSessionManager.sessionFlow,
        countsFlow,
        feedbackManager.feedbackModeFlow,
        feedbackManager.ttsStatusFlow,
        _localState
    ) { session, counts, feedbackMode, ttsStatus, local ->
        SyncUiState(
            session = session,
            isNetworkOnline = local.isNetworkOnline,
            isSyncingNow = local.isSyncingNow,
            lastSyncSuccessTime = local.lastSyncSuccessTime,
            lastSyncError = local.lastSyncError,
            pendingCount = counts[0],
            failedCount = counts[1],
            productCount = counts[2],
            batchCount = counts[3],
            storageStats = local.storageStats,
            feedbackMode = feedbackMode,
            ttsStatus = ttsStatus,
            autoCheckUpdate = local.autoCheckUpdate,
            currentVersionName = local.currentVersionName,
            isCheckingUpdate = local.isCheckingUpdate,
            isOperatingBackup = local.isOperatingBackup,
            backupStatusText = local.backupStatusText,
            snackbarMessage = local.snackbarMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SyncUiState()
    )

    init {
        viewModelScope.launch {
            WorkManager.getInstance(context)
                .getWorkInfosForUniqueWorkFlow(CloudSyncWorker.WORK_NAME_ONE_TIME)
                .collect { infos ->
                    val active = infos.any {
                        it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED
                    }
                    _localState.update {
                        it.copy(
                            isSyncingNow = active,
                            isNetworkOnline = checkNetworkOnline(),
                            lastSyncSuccessTime = syncPrefs.getLong("last_sync_success_time", 0L),
                            lastSyncError = syncPrefs.getString("last_sync_error", "") ?: ""
                        )
                    }
                }
        }
    }

    fun refreshStatus() {
        _localState.update {
            it.copy(
                isNetworkOnline = checkNetworkOnline(),
                lastSyncSuccessTime = syncPrefs.getLong("last_sync_success_time", 0L),
                lastSyncError = syncPrefs.getString("last_sync_error", "") ?: "",
                storageStats = imageStorageManager.getStorageStatistics()
            )
        }
    }

    private fun checkNetworkOnline(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            false
        }
    }

    fun setFeedbackMode(mode: FeedbackMode) {
        feedbackManager.setFeedbackMode(mode, announceIfVoice = mode == FeedbackMode.VOICE)
    }

    fun isMediaVolumeMuted(): Boolean = feedbackManager.isMediaVolumeMuted()

    fun retryTtsAndTest() {
        feedbackManager.retryTtsInit(announceOnReady = true)
    }

    fun setAutoCheckUpdate(enabled: Boolean) {
        updateManager.isAutoCheckEnabled = enabled
        _localState.update { it.copy(autoCheckUpdate = enabled) }
    }

    fun checkForUpdatesManually() {
        viewModelScope.launch {
            _localState.update { it.copy(isCheckingUpdate = true) }
            val res = updateManager.checkForUpdates(isSilent = false)
            _localState.update { it.copy(isCheckingUpdate = false) }
            if (res.isSuccess && res.getOrNull() == null) {
                showMessage("当前已是最新版本 (v${updateManager.getCurrentVersionName()})")
            }
        }
    }

    fun triggerImmediateSync() {
        refreshStatus()
        if (!userSessionManager.isLoggedIn()) {
            showMessage("当前为本地模式，登录账号后可开启云端同步")
            return
        }
        if (!_localState.value.isNetworkOnline) {
            showMessage("当前手机未联网，待网络恢复后将自动同步")
            return
        }
        CloudSyncWorker.triggerImmediate(context)
        showMessage("正在同步商品资料...")
    }

    fun retryFailedMutations() {
        viewModelScope.launch {
            repository.retryFailedMutations()
            CloudSyncWorker.triggerImmediate(context)
            showMessage("正在重新同步...")
        }
    }

    fun clearFailedMutations() {
        viewModelScope.launch {
            repository.clearFailedMutations()
            syncPrefs.edit().putString("last_sync_error", "").apply()
            refreshStatus()
            showMessage("已忽略未同步记录")
        }
    }

    fun applyThresholdRules(rules: Map<ShelfLifeBracket, ExpiryCalculator.WarningThresholds>) {
        viewModelScope.launch {
            thresholdConfigManager.saveAllThresholds(rules)
            repository.applyThresholdRulesToAllProducts(thresholdConfigManager)
            showMessage("已更新预警规则并重算全部在架批次")
        }
    }

    fun resetMorningCheckSchedule() {
        DailyExpiryCheckWorker.scheduleDailyMorningCheck(context)
        showMessage("已开启每日 07:30 晨检定时提醒")
    }

    fun cleanupOldArchivedBatches(daysOld: Int = 90) {
        viewModelScope.launch {
            val removedCount = repository.cleanupArchivedBatches(daysOld)
            val msg = if (removedCount > 0) {
                "已清理 $removedCount 条 ${daysOld} 天前的已下架/已售罄记录"
            } else {
                "暂无超过 ${daysOld} 天的已结案历史记录"
            }
            showMessage(msg)
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            _localState.update { it.copy(isOperatingBackup = true, backupStatusText = "正在生成全量备份...") }
            try {
                val out = context.contentResolver.openOutputStream(uri)
                if (out != null) {
                    val report = backupManager.exportBackupToStream(out) { progress ->
                        _localState.update { it.copy(backupStatusText = progress) }
                    }
                    refreshStatus()
                    showMessage("备份成功！打包 ${report.productCount}件商品、${report.batchCount}条批次、${report.imageCount}张图片")
                } else {
                    showMessage("无法保存备份文件")
                }
            } catch (_: Exception) {
                showMessage("备份失败，请检查存储权限后重试")
            } finally {
                _localState.update { it.copy(isOperatingBackup = false, backupStatusText = "") }
            }
        }
    }

    fun restoreBackup(uri: Uri) {
        viewModelScope.launch {
            _localState.update { it.copy(isOperatingBackup = true, backupStatusText = "正在导入并还原数据...") }
            try {
                val input = context.contentResolver.openInputStream(uri)
                if (input != null) {
                    val report = backupManager.restoreBackupFromStream(input) { progress ->
                        _localState.update { it.copy(backupStatusText = progress) }
                    }
                    refreshStatus()
                    showMessage("数据还原成功！恢复 ${report.restoredProductCount}件商品、${report.restoredBatchCount}条批次、${report.restoredImageCount}张图片")
                } else {
                    showMessage("无法读取备份文件")
                }
            } catch (_: Exception) {
                showMessage("恢复失败，请确认备份文件是否完整")
            } finally {
                _localState.update { it.copy(isOperatingBackup = false, backupStatusText = "") }
            }
        }
    }

    fun showMessage(msg: String) {
        _localState.update { it.copy(snackbarMessage = msg) }
    }

    fun dismissMessage() {
        _localState.update { it.copy(snackbarMessage = null) }
    }
}
