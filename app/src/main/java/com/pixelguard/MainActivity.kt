package com.pixelguard

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.content.ContextCompat
import com.pixelguard.core.system.OtaCheckWorker
import com.pixelguard.ui.PixelGuardRootScreen
import com.pixelguard.ui.PixelGuardViewModel
import com.pixelguard.ui.theme.PixelGuardTheme

class MainActivity : ComponentActivity() {

    private val viewModel: PixelGuardViewModel by viewModels {
        PixelGuardViewModel.Factory((application as PixelGuardApp).container.repository)
    }

    private val requestedTab = mutableIntStateOf(0)

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* best effort */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { enableEdgeToEdge() }
        requestNotificationPermissionIfNeeded()

        if (intent?.getBooleanExtra(OtaCheckWorker.EXTRA_OPEN_OTA_TAB, false) == true) {
            requestedTab.intValue = 3
        }

        setContent {
            PixelGuardTheme {
                PixelGuardRootScreen(
                    viewModel = viewModel,
                    requestedTab = requestedTab.intValue
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(OtaCheckWorker.EXTRA_OPEN_OTA_TAB, false)) {
            requestedTab.intValue = 3
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.startForegroundTelemetry()
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshNow()
    }

    override fun onStop() {
        super.onStop()
        viewModel.stopForegroundTelemetry()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
