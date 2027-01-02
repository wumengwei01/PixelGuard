package com.pixelguard

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pixelguard.core.data.DeviceTelemetrySource
import com.pixelguard.core.data.PixelGuardDatabase
import com.pixelguard.core.data.PreferencesRepository
import com.pixelguard.core.domain.AutomationRuleEngine
import com.pixelguard.core.domain.BackgroundPolicyEngine
import com.pixelguard.core.domain.MemoryCleanerEngine
import com.pixelguard.core.domain.PixelGuardRepository
import com.pixelguard.core.domain.SafetyWhitelistGuard
import com.pixelguard.core.domain.SmartKillEngine
import com.pixelguard.core.domain.VoltageGuardEngine
import com.pixelguard.core.ota.OtaUpdateManager
import com.pixelguard.core.shizuku.ShizukuBridge
import com.pixelguard.core.system.OtaCheckWorker
import com.pixelguard.core.system.RuleScheduleWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.lsposed.hiddenapibypass.HiddenApiBypass

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val stabilityTracker = com.pixelguard.core.system.StabilityTracker.create(appContext)
    val database = PixelGuardDatabase.build(appContext)
    val preferences = PreferencesRepository(appContext)
    val telemetrySource = DeviceTelemetrySource(appContext)
    val shizukuBridge = ShizukuBridge(appContext, stabilityTracker)
    val otaUpdateManager = OtaUpdateManager(appContext)

    val safetyGuard = SafetyWhitelistGuard(
        selfPackageName = appContext.packageName,
        dynamicSystemCritical = listOfNotNull(
            telemetrySource.detectActiveInputMethodPackage(),
            telemetrySource.detectDefaultDialerPackage(),
            telemetrySource.detectDefaultLauncherPackage()
        ).toSet()
    )

    val policyEngine = BackgroundPolicyEngine(
        executor = shizukuBridge,
        policyDao = database.appPolicyDao(),
        safetyGuard = safetyGuard
    )

    val smartKillEngine = SmartKillEngine(
        executor = shizukuBridge,
        safetyGuard = safetyGuard,
        policyEngine = policyEngine
    )

    val memoryCleanerEngine = MemoryCleanerEngine(
        executor = shizukuBridge,
        smartKillEngine = smartKillEngine,
        safetyGuard = safetyGuard
    )

    val automationEngine = AutomationRuleEngine(
        smartKillEngine = smartKillEngine,
        policyEngine = policyEngine,
        executor = shizukuBridge
    )

    val voltageGuardEngine = VoltageGuardEngine(
        smartKillEngine = smartKillEngine
    )

    val autoDrainGuardEngine = com.pixelguard.core.domain.AutoDrainGuardEngine.create(
        context = appContext,
        smartKillEngine = smartKillEngine
    )

    val repository = PixelGuardRepository(
        db = database,
        prefsRepo = preferences,
        telemetrySource = telemetrySource,
        executor = shizukuBridge,
        otaManager = otaUpdateManager,
        safetyGuard = safetyGuard,
        smartKillEngine = smartKillEngine,
        memoryCleanerEngine = memoryCleanerEngine,
        policyEngine = policyEngine,
        automationEngine = automationEngine,
        voltageGuardEngine = voltageGuardEngine,
        autoDrainGuardEngine = autoDrainGuardEngine,
        stabilityTracker = stabilityTracker,
        onVoltageAlertNotification = { title, body, dismiss ->
            handleVoltageGuardNotification(appContext, title, body, dismiss)
        },
        onAutoDrainNotification = { title, body ->
            handleAutoDrainNotification(appContext, title, body)
        },
        onScheduleAutoDrainConfirmProbe = {
            runCatching { RuleScheduleWorker.scheduleConfirmProbe(appContext, delayMinutes = 2L) }
        }
    )

    private fun handleAutoDrainNotification(
        ctx: Context,
        title: String,
        body: String
    ) {
        if (title.isBlank() || body.isBlank()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val openIntent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_ANALYTICS_TAB, true)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        val pi = PendingIntent.getActivity(ctx, PixelGuardApp.NOTIF_ID_AUTO_DRAIN_GUARD, openIntent, piFlags)

        val notif = NotificationCompat.Builder(ctx, PixelGuardApp.CHANNEL_AUTOMATION)
            .setSmallIcon(R.drawable.ic_tile_bolt)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(PixelGuardApp.NOTIF_ID_AUTO_DRAIN_GUARD, notif) }
    }

    private fun handleVoltageGuardNotification(
        ctx: Context,
        title: String?,
        body: String?,
        dismiss: Boolean
    ) {
        val nm = NotificationManagerCompat.from(ctx)
        if (dismiss) {
            runCatching { nm.cancel(PixelGuardApp.NOTIF_ID_VOLTAGE_GUARD) }
            return
        }
        if (title.isNullOrBlank() || body.isNullOrBlank()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val openIntent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        val pi = PendingIntent.getActivity(ctx, PixelGuardApp.NOTIF_ID_VOLTAGE_GUARD, openIntent, piFlags)

        val notif = NotificationCompat.Builder(ctx, PixelGuardApp.CHANNEL_AUTOMATION)
            .setSmallIcon(R.drawable.ic_tile_bolt)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(PixelGuardApp.NOTIF_ID_VOLTAGE_GUARD, notif) }
    }
}

class PixelGuardApp : Application() {

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Context-registered receiver required on Android 8.0+ (API 26+) where implicit
     * ACTION_POWER_CONNECTED / ACTION_POWER_DISCONNECTED broadcasts are no longer delivered
     * to static manifest receivers.
     */
    private val dynamicPowerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            val action = intent?.action ?: return
            appScope.launch {
                runCatching {
                    when (action) {
                        Intent.ACTION_POWER_CONNECTED ->
                            container.repository.onPowerConnectionChanged(isCharging = true)
                        Intent.ACTION_POWER_DISCONNECTED ->
                            container.repository.onPowerConnectionChanged(isCharging = false)
                        Intent.ACTION_BATTERY_LOW,
                        Intent.ACTION_BATTERY_OKAY ->
                            container.repository.evaluateAutomationRules()
                        PowerManager.ACTION_POWER_SAVE_MODE_CHANGED ->
                            container.repository.refreshBatteryOnly()
                    }
                }
            }
        }
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { HiddenApiBypass.addHiddenApiExemptions("L") }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        container = AppContainer(this)
        runCatching { container.stabilityTracker.installCrashHandler() }
        runCatching { container.shizukuBridge.registerLifecycleListeners() }
        registerDynamicPowerListeners()

        appScope.launch {
            runCatching {
                container.repository.initializeDefaults()
                container.repository.evaluateAutomationRules()
            }
        }
        runCatching { RuleScheduleWorker.schedulePeriodicCheck(this) }
        runCatching { OtaCheckWorker.schedulePeriodicCheck(this) }
    }

    private fun registerDynamicPowerListeners() {
        runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                addAction(Intent.ACTION_BATTERY_LOW)
                addAction(Intent.ACTION_BATTERY_OKAY)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            }
            ContextCompat.registerReceiver(
                this,
                dynamicPowerReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val autoChannel = NotificationChannel(
            CHANNEL_AUTOMATION,
            getString(R.string.channel_automation_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.channel_automation_desc)
        }
        val shizukuChannel = NotificationChannel(
            CHANNEL_SHIZUKU,
            getString(R.string.channel_shizuku_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = getString(R.string.channel_shizuku_desc)
        }
        val otaChannel = NotificationChannel(
            CHANNEL_OTA,
            getString(R.string.channel_ota_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = getString(R.string.channel_ota_desc)
        }
        runCatching {
            nm.createNotificationChannels(listOf(autoChannel, shizukuChannel, otaChannel))
        }
    }

    companion object {
        const val CHANNEL_AUTOMATION = "pixelguard_automation"
        const val CHANNEL_SHIZUKU = "pixelguard_shizuku"
        const val CHANNEL_OTA = "pixelguard_ota"
        const val NOTIF_ID_VOLTAGE_GUARD = 4003
        const val NOTIF_ID_AUTO_DRAIN_GUARD = 4004
    }
}
