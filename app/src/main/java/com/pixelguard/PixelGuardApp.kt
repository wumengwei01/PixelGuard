package com.pixelguard

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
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
    val database = PixelGuardDatabase.build(context)
    val preferences = PreferencesRepository(context)
    val telemetrySource = DeviceTelemetrySource(context)
    val shizukuBridge = ShizukuBridge(context)
    val otaUpdateManager = OtaUpdateManager(context)

    val safetyGuard = SafetyWhitelistGuard(
        selfPackageName = context.packageName,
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
        automationEngine = automationEngine
    )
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
    }
}
