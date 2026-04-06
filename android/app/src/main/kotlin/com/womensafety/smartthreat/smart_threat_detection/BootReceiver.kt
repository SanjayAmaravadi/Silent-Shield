package com.womensafety.smartthreat.smart_threat_detection

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val action = intent.action ?: return
    if (action != Intent.ACTION_BOOT_COMPLETED && action != "android.intent.action.LOCKED_BOOT_COMPLETED") {
      return
    }

    val prefs = context.getSharedPreferences("threat_config", Context.MODE_PRIVATE)
    val enabled = prefs.getBoolean("detection_enabled", false)
    if (!enabled) return

    val shakeCount = prefs.getInt("shake_count", 3)
    val rotation = prefs.getInt("rotation_threshold_degrees", 500)

    DetectionForegroundService.Starter.start(context, shakeCount, rotation)
  }
}
