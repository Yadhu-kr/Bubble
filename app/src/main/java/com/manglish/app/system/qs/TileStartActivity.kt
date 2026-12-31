package com.manglish.app.system.qs

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.manglish.app.system.accessibility.BubbleAccessibilityService
import com.manglish.app.system.bubble.FloatingBubbleService
import com.manglish.app.ui.MainActivity

/**
 * Transparent trampoline Activity used by BubbleTileService as a fallback when Android 12–15
 * or OEM background restrictions prevent starting a foreground service directly from the tile.
 */
class TileStartActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Settings.canDrawOverlays(this)) {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            )
        } else {
            val serviceIntent = Intent(this, FloatingBubbleService::class.java).apply {
                action = FloatingBubbleService.ACTION_START_FROM_TILE
            }
            try {
                ContextCompat.startForegroundService(this, serviceIntent)
                BubbleAccessibilityService.appendDiagnostic("[qs] trampoline started service")
            } catch (e: Exception) {
                BubbleAccessibilityService.appendDiagnostic("[qs] trampoline failed: ${e.javaClass.simpleName}")
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                )
            }
        }
        finish()
        disableTransition()
    }

    private fun disableTransition() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}
