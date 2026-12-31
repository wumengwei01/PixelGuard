package com.pixelguard.core.system

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.pixelguard.PixelGuardApp
import com.pixelguard.core.model.AuditSource
import com.pixelguard.core.model.KillMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pixel Quick Settings Tile allowing one-tap Smart Kill directly from the notification shade.
 */
class QuickKillTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        val app = applicationContext as? PixelGuardApp ?: return
        val repo = app.container.repository
        repo.refreshShizuku()
        val ready = repo.shizukuState.value.isReady
        qsTile?.apply {
            state = if (ready) Tile.STATE_INACTIVE else Tile.STATE_UNAVAILABLE
            subtitle = if (ready) "點擊智慧清理" else "Shizuku 未連線"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val app = applicationContext as? PixelGuardApp ?: return
        val repo = app.container.repository

        qsTile?.apply {
            state = Tile.STATE_ACTIVE
            subtitle = "清理中..."
            updateTile()
        }

        scope.launch {
            val (_, summary) = repo.runOneTapKill(
                mode = KillMode.SMART,
                source = AuditSource.QS_TILE
            )
            withContext(Dispatchers.Main) {
                Toast.makeText(applicationContext, summary, Toast.LENGTH_SHORT).show()
                qsTile?.apply {
                    state = if (repo.shizukuState.value.isReady) Tile.STATE_INACTIVE else Tile.STATE_UNAVAILABLE
                    subtitle = "剛已完成清理"
                    updateTile()
                }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
