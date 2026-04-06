package com.womensafety.smartthreat.smart_threat_detection

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import kotlin.math.abs
import kotlin.math.sqrt

class DetectionForegroundService : LifecycleService(), SensorEventListener {
  companion object {
    const val ACTION_START = "com.womensafety.smartthreat.ACTION_START_DETECTION"
    const val ACTION_STOP = "com.womensafety.smartthreat.ACTION_STOP_DETECTION"

    const val EXTRA_SHAKE_COUNT = "extra_shake_count"
    const val EXTRA_ROTATION_THRESHOLD_DEGREES = "extra_rotation_threshold_degrees"

    private const val CHANNEL_ID = "detection_mode"
    private const val CHANNEL_NAME = "Threat Detection"
    private const val NOTIFICATION_ID = 2000

    /** Min deviation of |accel| from gravity (m/s²) to count as a shake impulse. */
    private const val SHAKE_DEVIATION_MS2 = 7.5f
    private const val SHAKE_SLOP_MS = 500L
    private const val SHAKE_COUNT_RESET_MS = 1500L

    /** Reset rotation integral after this long without crossing threshold. */
    private const val ROTATION_RESET_MS = 2000L
    private const val TRIGGER_LOCKOUT_MS = 30000L

    private const val PREFS = "threat_config"
    private const val KEY_THREAT_ACTIVE = "threat_active"
    private const val KEY_LAST_THREAT_STOP_MS = "last_threat_stop_ms"

    private const val STOP_COOLDOWN_MS = 60_000L

    private const val TAG = "DetectionForegroundSvc"

    private const val KEY_SHAKE_COUNT = "shake_count"
    private const val KEY_ROTATION_THRESHOLD_DEGREES = "rotation_threshold_degrees"
  }

  private var sensorManager: SensorManager? = null
  private var accelSensor: Sensor? = null
  private var gyroSensor: Sensor? = null

  private var requiredShakeCount: Int = 3
  private var requiredRotationDegrees: Int = 500

  private var lastShakeTimestampMs: Long = 0
  private var shakeCount: Int = 0

  private var rotationAccumulatedDegrees: Double = 0.0
  private var lastGyroTimestampNs: Long = 0
  private var lastRotationUpdateMs: Long = 0

  private var lastTriggerMs: Long = 0

  /** Last 50° bucket logged for rotation (reduces log spam). */
  private var lastRotationLogBucket: Int = 0

  private var lastSignificantRotationEventMs: Long = 0L

  /** Below this |ω| (rad/s), treat as no meaningful rotation for integral + inactivity reset. */
  private val gyroIdleOmegaRadPerS = 0.18

  /** Keeps the CPU awake so accelerometer/gyro callbacks still run when the screen is off. */
  private var sensorWakeLock: PowerManager.WakeLock? = null

  override fun onCreate() {
    super.onCreate()
    ensureNotificationChannel()

    sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
    accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    gyroSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    super.onStartCommand(intent, flags, startId)

    val action = intent?.action
    if (action == null) {
      stopSelf()
      return START_NOT_STICKY
    }
    when (action) {
      ACTION_START -> {
        unregisterSensors()

        requiredShakeCount = readShakeCount(intent)
        requiredRotationDegrees = readRotationThresholdDegrees(intent)

        shakeCount = 0
        lastShakeTimestampMs = 0L
        rotationAccumulatedDegrees = 0.0
        lastGyroTimestampNs = 0L
        lastRotationUpdateMs = 0L
        lastRotationLogBucket = 0
        lastSignificantRotationEventMs = 0L

        Log.d(
          TAG,
          "ACTION_START shakeCount=$requiredShakeCount rotationThresholdDeg=$requiredRotationDegrees",
        )

        startForeground(NOTIFICATION_ID, buildNotification())
        registerSensors()
      }

      ACTION_STOP -> {
        unregisterSensors()
        stopSelf()
      }
    }

    return START_NOT_STICKY
  }

  override fun onDestroy() {
    super.onDestroy()
    unregisterSensors()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      stopForeground(STOP_FOREGROUND_REMOVE)
    } else {
      @Suppress("DEPRECATION")
      stopForeground(true)
    }
  }

  private fun registerSensors() {
    val sm = sensorManager ?: return

    acquireSensorWakeLock()

    accelSensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    gyroSensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
  }

  private fun unregisterSensors() {
    releaseSensorWakeLock()
    sensorManager?.unregisterListener(this)
  }

  private fun acquireSensorWakeLock() {
    if (sensorWakeLock?.isHeld == true) return
    val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
    sensorWakeLock = pm.newWakeLock(
      PowerManager.PARTIAL_WAKE_LOCK,
      "$packageName:detection_sensors",
    ).apply {
      setReferenceCounted(false)
      acquire()
    }
  }

  private fun releaseSensorWakeLock() {
    sensorWakeLock?.let { wl ->
      if (wl.isHeld) {
        wl.release()
      }
    }
    sensorWakeLock = null
  }

  override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
    // no-op
  }

  override fun onSensorChanged(event: SensorEvent) {
    val nowMs = SystemClock.elapsedRealtime()

    if (lastTriggerMs != 0L && nowMs - lastTriggerMs < TRIGGER_LOCKOUT_MS) {
      return
    }

    when (event.sensor.type) {
      Sensor.TYPE_ACCELEROMETER -> handleAccelerometer(event, nowMs)
      Sensor.TYPE_GYROSCOPE -> handleGyroscope(event, nowMs)
    }
  }

  private fun readShakeCount(intent: Intent?): Int {
    val v = intent?.takeIf { it.hasExtra(EXTRA_SHAKE_COUNT) }
      ?.getIntExtra(EXTRA_SHAKE_COUNT, -1)
      ?: -1
    if (v > 0) return v
    return getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_SHAKE_COUNT, 3)
  }

  private fun readRotationThresholdDegrees(intent: Intent?): Int {
    val v = intent?.takeIf { it.hasExtra(EXTRA_ROTATION_THRESHOLD_DEGREES) }
      ?.getIntExtra(EXTRA_ROTATION_THRESHOLD_DEGREES, -1)
      ?: -1
    if (v > 0) return v
    return getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_ROTATION_THRESHOLD_DEGREES, 500)
  }

  private fun handleAccelerometer(event: SensorEvent, nowMs: Long) {
    val x = event.values[0]
    val y = event.values[1]
    val z = event.values[2]

    val magnitude = sqrt(x * x + y * y + z * z)
    val deviation = abs(magnitude - SensorManager.GRAVITY_EARTH)

    if (deviation < SHAKE_DEVIATION_MS2) {
      if (lastShakeTimestampMs != 0L && nowMs - lastShakeTimestampMs > SHAKE_COUNT_RESET_MS) {
        shakeCount = 0
      }
      return
    }

    if (lastShakeTimestampMs != 0L && nowMs - lastShakeTimestampMs < SHAKE_SLOP_MS) {
      return
    }

    lastShakeTimestampMs = nowMs
    shakeCount++
    Log.d(TAG, "shake increment: count=$shakeCount/$requiredShakeCount deviation=${"%.2f".format(deviation)} m/s²")

    if (shakeCount >= requiredShakeCount) {
      triggerThreatMode()
      shakeCount = 0
    }
  }

  private fun handleGyroscope(event: SensorEvent, nowMs: Long) {
    val tsNs = event.timestamp

    if (lastGyroTimestampNs == 0L) {
      lastGyroTimestampNs = tsNs
      lastRotationUpdateMs = nowMs
      return
    }

    val dt = (tsNs - lastGyroTimestampNs).toDouble() / 1_000_000_000.0
    if (dt <= 0.0 || dt > 0.25) {
      lastGyroTimestampNs = tsNs
      lastRotationUpdateMs = nowMs
      return
    }

    lastGyroTimestampNs = tsNs
    lastRotationUpdateMs = nowMs

    val wx = event.values[0].toDouble()
    val wy = event.values[1].toDouble()
    val wz = event.values[2].toDouble()

    val omegaMag = sqrt(wx * wx + wy * wy + wz * wz)

    if (omegaMag < gyroIdleOmegaRadPerS) {
      if (lastSignificantRotationEventMs != 0L &&
        nowMs - lastSignificantRotationEventMs > ROTATION_RESET_MS
      ) {
        rotationAccumulatedDegrees = 0.0
        lastRotationLogBucket = 0
        Log.d(TAG, "rotation idle reset after ${ROTATION_RESET_MS}ms below ω threshold")
      }
      return
    }

    lastSignificantRotationEventMs = nowMs
    val deltaRad = omegaMag * dt
    val deltaDeg = deltaRad * (180.0 / kotlin.math.PI)

    rotationAccumulatedDegrees += deltaDeg

    val bucket = (rotationAccumulatedDegrees / 50.0).toInt()
    if (bucket > lastRotationLogBucket) {
      lastRotationLogBucket = bucket
      Log.d(
        TAG,
        "rotation accumulate: totalDeg=${"%.1f".format(rotationAccumulatedDegrees)} " +
          "(+${"%.2f".format(deltaDeg)}° step) threshold=$requiredRotationDegrees",
      )
    }

    if (rotationAccumulatedDegrees >= requiredRotationDegrees.toDouble()) {
      triggerThreatMode()
      rotationAccumulatedDegrees = 0.0
    }
  }

  private fun triggerThreatMode() {
    val nowMs = SystemClock.elapsedRealtime()
    if (lastTriggerMs != 0L && nowMs - lastTriggerMs < TRIGGER_LOCKOUT_MS) return

    val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // If user just stopped Threat Mode, do not immediately re-trigger (anti-spam).
    val lastStopMs = prefs.getLong(KEY_LAST_THREAT_STOP_MS, 0L)
    if (lastStopMs > 0L) {
      val sinceStop = System.currentTimeMillis() - lastStopMs
      if (sinceStop in 0 until STOP_COOLDOWN_MS) {
        Log.w(TAG, "triggerThreatMode: blocked by stop cooldown (${sinceStop}ms since stop)")
        return
      }
    }

    lastTriggerMs = nowMs

    val contacts = prefs.getStringSet("emergency_contacts", emptySet())?.toList() ?: emptyList()
    val police = prefs.getString("police_number", "") ?: ""
    val intervalSeconds = prefs.getInt("camera_interval_seconds", 10)

    if (contacts.isEmpty() && police.isBlank()) {
      Log.w(TAG, "triggerThreatMode: no emergency contacts or police number — still starting Threat Mode (beep/SMS may be limited)")
    }

    // Do not return early when threat_active is true in prefs (stale after crash); ThreatForegroundService + fromMotion handles alerts.
    // No alarm on auto-trigger — only the explicit "THREAT + BEEP" button enables AlarmBeepController.
    ThreatForegroundService.Starter.start(
      applicationContext,
      ArrayList(contacts),
      police,
      false,
      intervalSeconds,
      fromMotion = true,
    )
  }

  private fun buildNotification(): Notification {
    val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
    val pi = PendingIntent.getActivity(
      this,
      0,
      launchIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle("Smart Threat Detection")
      .setContentText("Monitoring motion triggers")
      .setContentIntent(pi)
      .setOngoing(true)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .build()
  }

  private fun ensureNotificationChannel() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val existing = nm.getNotificationChannel(CHANNEL_ID)
    if (existing != null) return

    val channel = NotificationChannel(
      CHANNEL_ID,
      CHANNEL_NAME,
      NotificationManager.IMPORTANCE_LOW,
    )
    nm.createNotificationChannel(channel)
  }

  class Starter {
    companion object {
      fun start(context: Context, shakeCount: Int, rotationThresholdDegrees: Int) {
        val intent = Intent(context, DetectionForegroundService::class.java)
        intent.action = ACTION_START
        intent.putExtra(EXTRA_SHAKE_COUNT, shakeCount)
        intent.putExtra(EXTRA_ROTATION_THRESHOLD_DEGREES, rotationThresholdDegrees)
        ContextCompat.startForegroundService(context, intent)
      }

      fun stop(context: Context) {
        val intent = Intent(context, DetectionForegroundService::class.java)
        intent.action = ACTION_STOP
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          ContextCompat.startForegroundService(context, intent)
        } else {
          context.startService(intent)
        }
      }
    }
  }
}
