package com.shelfguard.app.data.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.shelfguard.app.MainActivity
import com.shelfguard.app.core.auth.UserSessionManager
import com.shelfguard.app.data.local.AppDatabase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

@HiltWorker
class DailyExpiryCheckWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val database: AppDatabase,
    private val userSessionManager: UserSessionManager
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val todayIso = LocalDate.now().toString()
        val session = userSessionManager.getSession()
        val count = database.batchDao().getRedAndOrangeCountSync(
            storeId = session.storeId,
            userId = session.userId,
            todayIso = todayIso
        )

        if (count > 0) {
            showExpiryNotification(count)
        }

        return Result.success()
    }

    private fun showExpiryNotification(count: Int) {
        val channelId = "shelfguard_inspection_channel"
        val notificationManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "效期巡检提醒",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "每日临期与下架批次早报"
            }
            notificationManager.createNotificationChannel(channel)
        }

        val pendingIntent = buildDashboardPendingIntent(applicationContext)
        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("【鲜盾】每日效期巡检提醒")
            .setContentText("今日货架共有 $count 个批次达到下架/临期预警，点击立即巡检！")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(1001, notification)
    }

    companion object {
        const val WORK_NAME = "shelfguard_daily_expiry_check"
        const val EXTRA_OPEN_TAB = "open_tab"
        const val TAB_DASHBOARD = "dashboard"

        private fun buildDashboardPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_TAB, TAB_DASHBOARD)
            }
            return PendingIntent.getActivity(
                context,
                1001,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        fun showNotification(context: Context, count: Int) {
            val channelId = "shelfguard_inspection_channel"
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    channelId,
                    "效期巡检提醒",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "临期与下架批次巡检早报"
                }
                notificationManager.createNotificationChannel(channel)
            }

            val pendingIntent = buildDashboardPendingIntent(context)
            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("【鲜盾】货架效期巡检提醒")
                .setContentText(
                    if (count > 0) "发现货架共有 $count 个批次达到下架/临期预警，点击查看！"
                    else "货架商品巡检完毕，所有在架商品状态良好，无临期超期商品。"
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()

            notificationManager.notify(1001, notification)
        }

        fun triggerImmediate(context: Context) {
            val request = androidx.work.OneTimeWorkRequestBuilder<DailyExpiryCheckWorker>().build()
            WorkManager.getInstance(context).enqueue(request)
        }

        fun scheduleDailyMorningCheck(context: Context) {
            val now = LocalDateTime.now()
            var targetTime = now.with(LocalTime.of(7, 30))
            if (now.isAfter(targetTime)) {
                targetTime = targetTime.plusDays(1)
            }
            val initialDelayMinutes = Duration.between(now, targetTime).toMinutes()

            val request = PeriodicWorkRequestBuilder<DailyExpiryCheckWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(initialDelayMinutes, TimeUnit.MINUTES)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
