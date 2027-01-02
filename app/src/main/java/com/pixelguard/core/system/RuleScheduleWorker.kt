package com.pixelguard.core.system

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pixelguard.MainActivity
import com.pixelguard.PixelGuardApp
import com.pixelguard.R
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Event-driven & low-frequency (15m minimum) worker evaluating Night Schedule, Thermal,
 * Low Battery, and Charging automation rules with minimal idle battery impact.
 */
class RuleScheduleWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? PixelGuardApp ?: return Result.success()
        return try {
            val repo = app.container.repository
            repo.refreshShizuku()

            val triggerReason = inputData.getString(KEY_TRIGGER_REASON) ?: "PERIODIC"
            if (triggerReason == "BOOT_COMPLETED" &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                !repo.shizukuState.value.isBinderAlive
            ) {
                postNotification(
                    channelId = PixelGuardApp.CHANNEL_SHIZUKU,
                    notificationId = NOTIF_ID_SHIZUKU,
                    title = "PixelGuard 提示：Shizuku 尚未重新啟動",
                    content = "裝置重開機後請重新啟動 Shizuku，以恢復自動背景省電管控。"
                )
                return Result.success()
            }

            val chargingOverride = when (triggerReason) {
                Intent.ACTION_POWER_CONNECTED -> true
                Intent.ACTION_POWER_DISCONNECTED -> false
                else -> null
            }
            if (repo.shizukuState.value.isReady &&
                (triggerReason == "PERIODIC" || triggerReason == REASON_AUTO_DRAIN_CONFIRM)
            ) {
                repo.refreshFullScan(recordSnapshot = triggerReason == "PERIODIC", skipIfBusy = true)
            }
            val summaries = repo.evaluateAutomationRules(chargingOverride = chargingOverride)
            if (summaries.isNotEmpty()) {
                postNotification(
                    channelId = PixelGuardApp.CHANNEL_AUTOMATION,
                    notificationId = NOTIF_ID_AUTOMATION,
                    title = "PixelGuard 自動省電已執行",
                    content = summaries.joinToString("\n")
                )
            }
            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            Result.success()
        }
    }

    private fun postNotification(
        channelId: String,
        notificationId: Int,
        title: String,
        content: String
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        val pi = PendingIntent.getActivity(
            applicationContext,
            notificationId,
            openIntent,
            piFlags
        )

        val notif = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(R.drawable.ic_tile_bolt)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(notificationId, notif)
        }
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "pixelguard_periodic_rule_eval"
        private const val IMMEDIATE_WORK_NAME = "pixelguard_immediate_rule_eval"
        private const val CONFIRM_PROBE_WORK_NAME = "pixelguard_auto_drain_confirm"
        private const val KEY_TRIGGER_REASON = "trigger_reason"
        const val REASON_AUTO_DRAIN_CONFIRM = "AUTO_DRAIN_CONFIRM"
        private const val NOTIF_ID_AUTOMATION = 4001
        private const val NOTIF_ID_SHIZUKU = 4002

        fun schedulePeriodicCheck(context: Context) {
            val req = PeriodicWorkRequestBuilder<RuleScheduleWorker>(15, TimeUnit.MINUTES)
                .setInputData(Data.Builder().putString(KEY_TRIGGER_REASON, "PERIODIC").build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }

        fun enqueueImmediateEvaluation(context: Context, reason: String) {
            val req = OneTimeWorkRequestBuilder<RuleScheduleWorker>()
                .setInputData(Data.Builder().putString(KEY_TRIGGER_REASON, reason).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }

        /**
         * Schedules a lightweight follow-up verification probe (default 2 minutes later) when
         * AutoDrainGuard flags a high-drain suspect on strike 1, so persistent background drainers
         * are confirmed and locked promptly without keeping a persistent wake-lock service.
         */
        fun scheduleConfirmProbe(context: Context, delayMinutes: Long = 2L) {
            val req = OneTimeWorkRequestBuilder<RuleScheduleWorker>()
                .setInitialDelay(delayMinutes.coerceAtLeast(1L), TimeUnit.MINUTES)
                .setInputData(
                    Data.Builder().putString(KEY_TRIGGER_REASON, REASON_AUTO_DRAIN_CONFIRM).build()
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                CONFIRM_PROBE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                req
            )
        }
    }
}
