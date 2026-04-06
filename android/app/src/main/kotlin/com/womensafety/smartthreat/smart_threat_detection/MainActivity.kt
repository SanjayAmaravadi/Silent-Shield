package com.womensafety.smartthreat.smart_threat_detection

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
  companion object {
    private const val CHANNEL = "com.womensafety.smartthreat/threat"
    private const val REQ_DEVICE_ADMIN = 41001
  }

  override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
    super.configureFlutterEngine(flutterEngine)

    MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CHANNEL)
      .setMethodCallHandler { call, result ->
        when (call.method) {
          "startThreatMode" -> {
            val args = call.arguments as? Map<*, *>
            val contacts = (args?.get("emergencyContacts") as? List<*>)
              ?.mapNotNull { it as? String }
              ?.let { ArrayList(it) }
              ?: arrayListOf()
            val police = (args?.get("policeStationNumber") as? String) ?: ""
            val beep = (args?.get("beep") as? Boolean) ?: false
            val intervalSeconds = (args?.get("cameraCaptureIntervalSeconds") as? Number)?.toInt() ?: 10

            persistThreatConfig(contacts, police, intervalSeconds)

            ThreatForegroundService.Starter.start(
              applicationContext,
              contacts,
              police,
              beep,
              intervalSeconds,
            )
            result.success(null)
          }

          "stopThreatMode" -> {
            // Stop must be best-effort and must not depend on Flutter passing contacts/police.
            val prefs = getSharedPreferences("threat_config", Context.MODE_PRIVATE)
            val contacts = prefs.getStringSet("emergency_contacts", emptySet())
              ?.mapNotNull { it }
              ?.let { ArrayList(it) }
              ?: arrayListOf()
            val police = prefs.getString("police_number", "") ?: ""

            ThreatForegroundService.Starter.stop(applicationContext, contacts, police)
            try {
              applicationContext.stopService(Intent(applicationContext, ThreatForegroundService::class.java))
            } catch (_: Throwable) {
            }
            result.success(null)
          }

          "requestIgnoreBatteryOptimizations" -> {
            requestIgnoreBatteryOptimizations()
            result.success(null)
          }

          "isIgnoringBatteryOptimizations" -> {
            result.success(isIgnoringBatteryOptimizations())
          }

          "isDeviceAdminActive" -> {
            result.success(isDeviceAdminActive())
          }

          "requestDeviceAdmin" -> {
            requestDeviceAdmin()
            result.success(null)
          }

          "startDetection" -> {
            val args = call.arguments as? Map<*, *>
            val contacts = (args?.get("emergencyContacts") as? List<*>)
              ?.mapNotNull { it as? String }
              ?: emptyList()
            val police = (args?.get("policeStationNumber") as? String) ?: ""
            val shakeCount = (args?.get("shakeCount") as? Number)?.toInt() ?: 3
            val rotation = (args?.get("rotationThresholdDegrees") as? Number)?.toInt() ?: 500
            val intervalSeconds = (args?.get("cameraCaptureIntervalSeconds") as? Number)?.toInt()

            persistThreatConfig(contacts, police, intervalSeconds)
            persistDetectionConfig(enabled = true, shakeCount = shakeCount, rotation = rotation)
            DetectionForegroundService.Starter.start(applicationContext, shakeCount, rotation)
            result.success(null)
          }

          "syncThreatConfig" -> {
            val args = call.arguments as? Map<*, *>
            val contacts = (args?.get("emergencyContacts") as? List<*>)
              ?.mapNotNull { it as? String }
              ?: emptyList()
            val police = (args?.get("policeStationNumber") as? String) ?: ""
            val shakeCount = (args?.get("shakeCount") as? Number)?.toInt() ?: 3
            val rotation = (args?.get("rotationThresholdDegrees") as? Number)?.toInt() ?: 500
            val intervalSeconds = (args?.get("cameraCaptureIntervalSeconds") as? Number)?.toInt() ?: 10

            persistThreatConfig(contacts, police, intervalSeconds)
            val prefs = getSharedPreferences("threat_config", Context.MODE_PRIVATE)
            prefs.edit()
              .putInt("shake_count", shakeCount)
              .putInt("rotation_threshold_degrees", rotation)
              .apply()

            if (prefs.getBoolean("detection_enabled", false)) {
              DetectionForegroundService.Starter.start(applicationContext, shakeCount, rotation)
            }
            result.success(null)
          }

          "stopDetection" -> {
            persistDetectionConfig(enabled = false, shakeCount = null, rotation = null)
            DetectionForegroundService.Starter.stop(applicationContext)
            result.success(null)
          }

          "getThreatStatus" -> {
            val prefs = getSharedPreferences("threat_config", Context.MODE_PRIVATE)
            val active = prefs.getBoolean("threat_active", false)
            val beep = prefs.getBoolean("threat_beep", false)
            val map = hashMapOf<String, Any>(
              "active" to active,
              "beep" to beep,
            )
            result.success(map)
          }

          "checkAndPromptSimSelection" -> {
            result.success(checkAndPromptSimSelection())
          }

          "debugEvidenceCaptureOnce" -> {
            val args = call.arguments as? Map<*, *>
            val duration =
              (args?.get("durationSeconds") as? Number)?.toInt()?.coerceIn(3, 60) ?: 10
            ThreatForegroundService.Starter.startDebugEvidenceCapture(applicationContext, duration)
            result.success(null)
          }

          else -> result.notImplemented()
        }
      }
  }

  private fun persistThreatConfig(contacts: List<String>, police: String, cameraIntervalSeconds: Int? = null) {
    val prefs = getSharedPreferences("threat_config", Context.MODE_PRIVATE)
    val editor = prefs.edit()
      .putStringSet(
        "emergency_contacts",
        contacts.map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
      )
      .putString("police_number", police.trim())

    if (cameraIntervalSeconds != null) {
      editor.putInt("camera_interval_seconds", cameraIntervalSeconds)
    }

    editor
      .apply()
  }

  private fun persistDetectionConfig(enabled: Boolean, shakeCount: Int?, rotation: Int?) {
    val prefs = getSharedPreferences("threat_config", Context.MODE_PRIVATE)
    val editor = prefs.edit().putBoolean("detection_enabled", enabled)
    if (shakeCount != null) {
      editor.putInt("shake_count", shakeCount)
    }
    if (rotation != null) {
      editor.putInt("rotation_threshold_degrees", rotation)
    }
    editor.apply()
  }

  private fun requestIgnoreBatteryOptimizations() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return

    val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
    if (pm.isIgnoringBatteryOptimizations(packageName)) return

    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
    intent.data = Uri.parse("package:$packageName")
    startActivity(intent)
  }

  private fun isIgnoringBatteryOptimizations(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(packageName)
  }

  private fun isDeviceAdminActive(): Boolean {
    val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    val cn = ComponentName(this, ThreatDeviceAdminReceiver::class.java)
    return dpm.isAdminActive(cn)
  }

  private fun requestDeviceAdmin() {
    val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    val cn = ComponentName(this, ThreatDeviceAdminReceiver::class.java)
    if (dpm.isAdminActive(cn)) return

    val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
    intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, cn)
    intent.putExtra(
      DevicePolicyManager.EXTRA_ADD_EXPLANATION,
      "Device admin is required for tamper-resistance while Threat Mode is active.",
    )
    startActivityForResult(intent, REQ_DEVICE_ADMIN)
  }

  private fun checkAndPromptSimSelection(): Map<String, Any?> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP_MR1) {
      return mapOf(
        "prompted" to false,
        "needsSelection" to false,
        "subscriptionCount" to 0,
      )
    }

    val phoneState = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE)
    if (phoneState != PackageManager.PERMISSION_GRANTED) {
      return mapOf(
        "prompted" to false,
        "needsSelection" to false,
        "subscriptionCount" to 0,
        "error" to "read_phone_state_denied",
      )
    }

    val prefs = getSharedPreferences("threat_config", Context.MODE_PRIVATE)
    val existing = prefs.getInt("sms_subscription_id", -1)
    if (existing != -1) {
      return mapOf(
        "prompted" to false,
        "needsSelection" to false,
      )
    }

    val subManager =
      getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
        ?: return mapOf(
          "prompted" to false,
          "needsSelection" to false,
          "subscriptionCount" to 0,
        )

    val subs = try {
      subManager.activeSubscriptionInfoList
    } catch (_: SecurityException) {
      null
    } catch (_: Throwable) {
      null
    }

    if (subs.isNullOrEmpty()) {
      return mapOf(
        "prompted" to false,
        "needsSelection" to false,
        "subscriptionCount" to 0,
      )
    }

    if (subs.size == 1) {
      prefs.edit()
        .putInt("sms_subscription_id", subs[0].subscriptionId)
        .apply()
      return mapOf(
        "prompted" to false,
        "needsSelection" to false,
        "subscriptionCount" to 1,
      )
    }

    val intent = Intent(this, SimSelectionActivity::class.java)
    startActivity(intent)
    return mapOf(
      "prompted" to true,
      "needsSelection" to true,
      "subscriptionCount" to subs.size,
    )
  }
}
