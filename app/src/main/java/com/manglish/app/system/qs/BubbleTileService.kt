package com.manglish.app.system.qs

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.manglish.app.R
import com.manglish.app.system.accessibility.BubbleAccessibilityService
import com.manglish.app.system.bubble.FloatingBubbleService
import com.manglish.app.ui.MainActivity

data class BubbleTileUiState(
    val state: Int,
    val subtitle: String,
    val contentDescription: String
)

class BubbleTileService : TileService() {

    companion object {
        fun resolveTileState(
            isServiceRunning: Boolean,
            hasOverlayPermission: Boolean,
            isAccessibilityLive: Boolean
        ): BubbleTileUiState {
            return when {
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

    override fun onTileAdded() {
        super.onTileAdded()
        syncTileState()
    }

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        val isRunning = FloatingBubbleService.isRunning.value
        if (isRunning) {
            FloatingBubbleService.stopUserRequested(this)
            syncTileState(isRunningOverride = false)
            return
        }

        if (!Settings.canDrawOverlays(this)) {
            syncTileState(isRunningOverride = false)
            openMainAppAndCollapse()
            return
        }

        val serviceIntent = Intent(this, FloatingBubbleService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
            syncTileState(isRunningOverride = true)
        } catch (e: Exception) {
            BubbleAccessibilityService.appendDiagnostic("[qs] start failed: ${e.javaClass.simpleName}")
            syncTileState(isRunningOverride = false)
            openMainAppAndCollapse()
        }
    }

    private fun openMainAppAndCollapse() {
        val launch = {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pendingIntent = PendingIntent.getActivity(
                    this,
                    0,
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

    private fun syncTileState(isRunningOverride: Boolean? = null) {
        val tile = qsTile ?: return
        val uiState = resolveTileState(
            isServiceRunning = isRunningOverride ?: FloatingBubbleService.isRunning.value,
            hasOverlayPermission = Settings.canDrawOverlays(this),
            isAccessibilityLive = BubbleAccessibilityService.isRunning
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
