package com.pixelguard.core.system

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.annotation.RequiresApi
import com.pixelguard.PixelGuardApp
import com.pixelguard.core.model.AuditSource
import com.pixelguard.core.model.KillMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Quick Settings Tile allowing one-tap Smart Kill directly from the notification shade (Android 7.0+).
 */
@RequiresApi(Build.VERSION_CODES.N)
class QuickKillTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val isRunning = AtomicBoolean(false)

    override fun onStartListening() {
        super.onStartListening()
        val app = applicationContext as? PixelGuardApp ?: return
        val repo = app.container.repository
        runCatching { repo.refreshShizuku() }
        val ready = repo.shizukuState.value.isReady
        updateTileSafe(
            state = if (ready) Tile.STATE_INACTIVE else Tile.STATE_UNAVAILABLE,
            subtitleText = if (ready) "點擊智慧清理" else "Shizuku 未連線"
        )
    }

    override fun onClick() {
        super.onClick()
        if (!isRunning.compareAndSet(false, true)) return
        val app = applicationContext as? PixelGuardApp ?: run {
            isRunning.set(false)
            return
        }
        val repo = app.container.repository

        updateTileSafe(state = Tile.STATE_ACTIVE, subtitleText = "清理中...")

        scope.launch {
            try {
                val (_, summary) = repo.runOneTapKill(
                    mode = KillMode.SMART,
                    source = AuditSource.QS_TILE
                )
                withContext(Dispatchers.Main) {
                    Toast.makeText(applicationContext, summary, Toast.LENGTH_SHORT).show()
                    updateTileSafe(
                        state = if (repo.shizukuState.value.isReady) Tile.STATE_INACTIVE else Tile.STATE_UNAVAILABLE,
                        subtitleText = "剛已完成清理"
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                withContext(Dispatchers.Main) {
                    updateTileSafe(
                        state = if (repo.shizukuState.value.isReady) Tile.STATE_INACTIVE else Tile.STATE_UNAVAILABLE,
                        subtitleText = "清理異常，請重試"
                    )
                }
            } finally {
                isRunning.set(false)
            }
        }
    }

    private fun updateTileSafe(state: Int, subtitleText: String) {
        runCatching {
            qsTile?.apply {
                this.state = state
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    subtitle = subtitleText
                }
                updateTile()
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
