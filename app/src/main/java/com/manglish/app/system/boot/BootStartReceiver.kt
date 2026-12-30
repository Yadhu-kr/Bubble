package com.manglish.app.system.boot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import com.manglish.app.data.preferences.UserPreferencesRepository
import com.manglish.app.system.accessibility.BubbleAccessibilityService
import com.manglish.app.system.bubble.FloatingBubbleService

class BootStartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val repo = UserPreferencesRepository(context.applicationContext)
        if (!repo.isAutoStartOnBootSync() || !repo.wasServiceRunningSync()) {
            return
        }
        if (!Settings.canDrawOverlays(context)) {
            return
        }
        val serviceIntent = Intent(context.applicationContext, FloatingBubbleService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.applicationContext.startForegroundService(serviceIntent)
            } else {
                context.applicationContext.startService(serviceIntent)
            }
            BubbleAccessibilityService.appendDiagnostic("[boot] service restarted ($action)")
        } catch (e: Exception) {
            BubbleAccessibilityService.appendDiagnostic("[boot] start failed: ${e.javaClass.simpleName}")
        }
    }
}
