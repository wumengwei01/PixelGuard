package com.pixelguard.core.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Low-overhead system event receiver. Delegates actual rule evaluation to WorkManager
 * so the receiver finishes in milliseconds without keeping the CPU awake.
 */
class PowerEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        runCatching {
            when (action) {
                Intent.ACTION_BOOT_COMPLETED -> {
                    RuleScheduleWorker.schedulePeriodicCheck(context)
                    OtaCheckWorker.schedulePeriodicCheck(context)
                    RuleScheduleWorker.enqueueImmediateEvaluation(context, "BOOT_COMPLETED")
                }
                Intent.ACTION_POWER_CONNECTED,
                Intent.ACTION_POWER_DISCONNECTED,
                Intent.ACTION_BATTERY_LOW,
                Intent.ACTION_BATTERY_OKAY -> {
                    RuleScheduleWorker.enqueueImmediateEvaluation(context, action)
                }
            }
        }
    }
}
