package com.manglish.app.system.qs

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.manglish.app.R
import com.manglish.app.system.accessibility.BubbleAccessibilityService
import com.manglish.app.system.bubble.FloatingBubbleService
import com.manglish.app.ui.MainActivity

data class BubbleTileUiState(
    val state: Int,
    val subtitle: String,
    val contentDescription: String
)

enum class TileToggleAction {
    STOP,
    RESUME,
    START,
    OPEN_SETUP
}

class BubbleTileService : TileService() {

    companion object {
        private const val START_VERIFY_DELAY_MS = 900L

        fun resolveToggleAction(
            isServiceRunning: Boolean,
            isPaused: Boolean,
            hasOverlayPermission: Boolean
        ): TileToggleAction {
            return when {
                isServiceRunning && isPaused -> TileToggleAction.RESUME
                isServiceRunning -> TileToggleAction.STOP
                !hasOverlayPermission -> TileToggleAction.OPEN_SETUP
                else -> TileToggleAction.START
            }
        }

        fun resolveTileState(
            isServiceRunning: Boolean,
            hasOverlayPermission: Boolean,
            isAccessibilityLive: Boolean,
            isPaused: Boolean = false
        ): BubbleTileUiState {
            return when {
                isServiceRunning && isPaused -> BubbleTileUiState(
                    state = Tile.STATE_INACTIVE,
                    subtitle = "Paused",
                    contentDescription = "Bubble is paused, tap to resume"
                )
                isServiceRunning -> BubbleTileUiState(
                    state = Tile.STATE_ACTIVE,
                    subtitle = if (isAccessibilityLive) "On" else "Needs accessibility",
                    contentDescription = if (isAccessibilityLive) {
                        "Bubble is on"
                    } else {
                        "Bubble is on, accessibility permission needed"
                    }
                )
                hasOverlayPermission -> BubbleTileUiState(
                    state = Tile.STATE_INACTIVE,
                    subtitle = "Off",
                    contentDescription = "Bubble is off"
                )
                else -> BubbleTileUiState(
                    state = Tile.STATE_INACTIVE,
                    subtitle = "Setup needed",
                    contentDescription = "Bubble needs overlay permission"
                )
            }
        }

        fun requestListeningState(context: Context) {
            try {
                TileService.requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, BubbleTileService::class.java)
                )
            } catch (_: Exception) {}
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val verifyStartRunnable = Runnable {
        if (!FloatingBubbleService.isRunning.value) {
            BubbleAccessibilityService.appendDiagnostic("[qs] watchdog: service not running after start")
            syncTileState(isRunningOverride = false, isPausedOverride = false)
        } else {
            syncTileState()
        }
    }

    override fun onTileAdded() {
        super.onTileAdded()
        syncTileState()
    }

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onStopListening() {
        mainHandler.removeCallbacks(verifyStartRunnable)
        super.onStopListening()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(verifyStartRunnable)
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) {
            unlockAndRun { handleTileClick() }
        } else {
            handleTileClick()
        }
    }

    private fun handleTileClick() {
        mainHandler.removeCallbacks(verifyStartRunnable)
        val action = resolveToggleAction(
            isServiceRunning = FloatingBubbleService.isRunning.value,
            isPaused = FloatingBubbleService.isPaused.value,
            hasOverlayPermission = Settings.canDrawOverlays(this)
        )
        when (action) {
            TileToggleAction.STOP -> {
                FloatingBubbleService.stopUserRequested(this)
                syncTileState(isRunningOverride = false, isPausedOverride = false)
            }
            TileToggleAction.RESUME -> {
                val resumeIntent = Intent(this, FloatingBubbleService::class.java).apply {
                    this.action = FloatingBubbleService.ACTION_RESUME
                }
                try {
                    ContextCompat.startForegroundService(this, resumeIntent)
                    syncTileState(isRunningOverride = true, isPausedOverride = false)
                    mainHandler.postDelayed(verifyStartRunnable, START_VERIFY_DELAY_MS)
                } catch (e: Exception) {
                    BubbleAccessibilityService.appendDiagnostic("[qs] resume failed: ${e.javaClass.simpleName}")
                    openActivityAndCollapse(TileStartActivity::class.java)
                }
            }
            TileToggleAction.OPEN_SETUP -> {
                syncTileState(isRunningOverride = false, isPausedOverride = false)
                openActivityAndCollapse(MainActivity::class.java)
            }
            TileToggleAction.START -> {
                val serviceIntent = Intent(this, FloatingBubbleService::class.java).apply {
                    this.action = FloatingBubbleService.ACTION_START_FROM_TILE
                }
                try {
                    ContextCompat.startForegroundService(this, serviceIntent)
                    syncTileState(isRunningOverride = true, isPausedOverride = false)
                    mainHandler.postDelayed(verifyStartRunnable, START_VERIFY_DELAY_MS)
                } catch (e: Exception) {
                    BubbleAccessibilityService.appendDiagnostic("[qs] direct start failed: ${e.javaClass.simpleName}")
                    openActivityAndCollapse(TileStartActivity::class.java)
                }
            }
        }
    }

    private fun openActivityAndCollapse(target: Class<out Activity>) {
        val launch = {
            val intent = Intent(this, target).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pendingIntent = PendingIntent.getActivity(
                    this,
                    target.name.hashCode(),
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                startActivityAndCollapse(pendingIntent)
            } else {
                @Suppress("DEPRECATION")
                @SuppressLint("StartActivityAndCollapseDeprecated")
                startActivityAndCollapse(intent)
            }
        }
        try {
            if (isLocked) {
                unlockAndRun { launch() }
            } else {
                launch()
            }
        } catch (e: Exception) {
            BubbleAccessibilityService.appendDiagnostic("[qs] open failed: ${e.javaClass.simpleName}")
        }
    }

    private fun syncTileState(
        isRunningOverride: Boolean? = null,
        isPausedOverride: Boolean? = null
    ) {
        val tile = qsTile ?: return
        val uiState = resolveTileState(
            isServiceRunning = isRunningOverride ?: FloatingBubbleService.isRunning.value,
            hasOverlayPermission = Settings.canDrawOverlays(this),
            isAccessibilityLive = BubbleAccessibilityService.isRunning,
            isPaused = isPausedOverride ?: FloatingBubbleService.isPaused.value
        )
        tile.label = getString(R.string.qs_tile_label)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_notification)
        tile.state = uiState.state
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = uiState.subtitle
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            tile.contentDescription = uiState.contentDescription
        }
        tile.updateTile()
    }
}
