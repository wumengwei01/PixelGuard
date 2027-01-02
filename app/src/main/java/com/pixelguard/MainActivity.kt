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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixelguard.core.system.OtaCheckWorker
import com.pixelguard.ui.PixelGuardRootScreen
import com.pixelguard.ui.PixelGuardViewModel
import com.pixelguard.ui.i18n.LocalAppStrings
import com.pixelguard.ui.i18n.stringsFor
import com.pixelguard.ui.theme.PixelGuardTheme

class MainActivity : ComponentActivity() {

    private val viewModel: PixelGuardViewModel by viewModels {
        PixelGuardViewModel.Factory((application as PixelGuardApp).container.repository)
    }

    private val requestedTab = mutableIntStateOf(0)
    private val requestedTabNonce = mutableIntStateOf(0)

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* best effort */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { enableEdgeToEdge() }
        requestNotificationPermissionIfNeeded()

        handleDeepLinkIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val prefs = state.preferences
            val strings = remember(prefs.appLanguage) { stringsFor(prefs.appLanguage) }

            PixelGuardTheme(
                themeMode = prefs.themeMode,
                darkStyle = prefs.darkStyle,
                dynamicColor = prefs.dynamicColorEnabled
            ) {
                CompositionLocalProvider(LocalAppStrings provides strings) {
                    PixelGuardRootScreen(
                        viewModel = viewModel,
                        requestedTab = requestedTab.intValue,
                        requestedTabNonce = requestedTabNonce.intValue
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        when {
            intent?.getBooleanExtra(OtaCheckWorker.EXTRA_OPEN_OTA_TAB, false) == true -> {
                requestedTab.intValue = 4
                requestedTabNonce.intValue += 1
            }
            intent?.getBooleanExtra(EXTRA_OPEN_ANALYTICS_TAB, false) == true -> {
                requestedTab.intValue = 1
                requestedTabNonce.intValue += 1
            }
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

    companion object {
        const val EXTRA_OPEN_ANALYTICS_TAB = "extra_open_analytics_tab"
    }
}
