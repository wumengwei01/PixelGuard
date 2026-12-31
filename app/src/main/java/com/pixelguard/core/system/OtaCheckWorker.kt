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
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pixelguard.MainActivity
import com.pixelguard.PixelGuardApp
import com.pixelguard.R
import com.pixelguard.core.ota.OtaCheckStatus
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Low-overhead periodic worker (every 6 hours when connected to network) that checks the configured
 * OTA feed and pushes an Android notification whenever a newer PixelGuard release is published.
 */
class OtaCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? PixelGuardApp ?: return Result.success()
        return try {
            val prefs = app.container.preferences.current()
            if (!prefs.autoCheckOtaEnabled) return Result.success()

            val status = app.container.repository.checkForOtaUpdate(silent = true)
            if (status is OtaCheckStatus.UpdateAvailable) {
                val release = status.release
                if (prefs.lastNotifiedOtaVersion != release.versionName) {
                    postUpdateNotification(
                        versionName = release.versionName,
                        changelog = release.changelog.ifBlank { "點擊開啟 PixelGuard 檢視更新內容並一鍵安裝" }
                    )
                    app.container.preferences.setLastNotifiedOtaVersion(release.versionName)
                }
            }
            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            Result.success()
        }
    }

    private fun postUpdateNotification(versionName: String, changelog: String) {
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
            putExtra(EXTRA_OPEN_OTA_TAB, true)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        val pi = PendingIntent.getActivity(
            applicationContext,
            NOTIF_ID_OTA,
            openIntent,
            piFlags
        )

        val preview = changelog.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(3)
            .joinToString("\n")
            .take(240)

        val notif = NotificationCompat.Builder(applicationContext, PixelGuardApp.CHANNEL_OTA)
            .setSmallIcon(R.drawable.ic_tile_bolt)
            .setContentTitle("PixelGuard 發現新版本 v$versionName")
            .setContentText("點擊前往下載並一鍵更新")
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(NOTIF_ID_OTA, notif)
        }
    }

    companion object {
        private const val OTA_PERIODIC_WORK_NAME = "pixelguard_periodic_ota_check"
        private const val NOTIF_ID_OTA = 4010
        const val EXTRA_OPEN_OTA_TAB = "open_ota_tab"

        fun schedulePeriodicCheck(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<OtaCheckWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                OTA_PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }
    }
}
