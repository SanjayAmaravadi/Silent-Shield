package com.womensafety.smartthreat.smart_threat_detection

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

class ThreatForegroundService : LifecycleService() {
  companion object {
    const val ACTION_START = "com.womensafety.smartthreat.ACTION_START_THREAT"
    const val ACTION_STOP = "com.womensafety.smartthreat.ACTION_STOP_THREAT"

    const val EXTRA_EMERGENCY_CONTACTS = "extra_emergency_contacts"
    const val EXTRA_POLICE_NUMBER = "extra_police_number"
    const val EXTRA_BEEP = "extra_beep"
    const val EXTRA_CAMERA_INTERVAL_SECONDS = "extra_camera_interval_seconds"
    const val EXTRA_FROM_MOTION = "extra_from_motion"

    const val ACTION_DEBUG_EVIDENCE_ONCE = "com.womensafety.smartthreat.ACTION_DEBUG_EVIDENCE_ONCE"
    const val EXTRA_DEBUG_VIDEO_SECONDS = "extra_debug_video_seconds"

    private const val CHANNEL_ID = "threat_mode"
    private const val CHANNEL_NAME = "Threat Mode"
    private const val NOTIFICATION_ID = 2001

    private const val DANGER_SMS_THROTTLE_MS = 60_000L

    private const val PREFS = "threat_config"
    private const val KEY_THREAT_ACTIVE = "threat_active"
    private const val KEY_THREAT_BEEP = "threat_beep"
    private const val KEY_LAST_THREAT_STOP_MS = "last_threat_stop_ms"

    private const val SMS_REPEAT_COUNT = 3
    private const val SMS_REPEAT_GAP_MS = 30_000L
    private const val TAG = "ThreatForegroundService"

    private const val SIM_SELECTION_CHANNEL_ID = "sim_selection"
    private const val SIM_SELECTION_CHANNEL_NAME = "SIM selection"
    private const val SIM_SELECTION_NOTIFICATION_ID = 2003
  }

  private var wakeLock: PowerManager.WakeLock? = null
  private var alarmBeepController: AlarmBeepController? = null
  private var evidenceCaptureController: EvidenceCaptureController? = null

  private val handler: Handler = Handler(Looper.getMainLooper())
  private val pendingSmsRunnables: MutableList<Runnable> = mutableListOf()

  @Volatile
  private var lastDangerSmsMs: Long = 0

  override fun onCreate() {
    super.onCreate()
    ensureNotificationChannel()
    alarmBeepController = AlarmBeepController(applicationContext)
    evidenceCaptureController = EvidenceCaptureController(this)
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    // Required so Lifecycle reaches STARTED; CameraX bindToLifecycle needs an active lifecycle.
    super.onStartCommand(intent, flags, startId)

    val action = intent?.action
    if (action == null) {
      Log.w(TAG, "onStartCommand: null action -> stopSelf()")
      stopSelf()
      return START_NOT_STICKY
    }
    Log.i(TAG, "onStartCommand: action=$action startId=$startId")
    when (action) {
      ACTION_DEBUG_EVIDENCE_ONCE -> {
        val duration = intent.getIntExtra(EXTRA_DEBUG_VIDEO_SECONDS, 10).coerceIn(3, 60)
        Log.i(TAG, "ACTION_DEBUG_EVIDENCE_ONCE duration=$duration")
        startForeground(
          NOTIFICATION_ID,
          buildNotification(contentText = "Debug: testing evidence capture…"),
        )
        acquireWakeLock()
        evidenceCaptureController?.debugCaptureOnce(duration)
      }

      ACTION_START -> {
        Log.i(TAG, "ACTION_START received")
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val wasActive = prefs.getBoolean(KEY_THREAT_ACTIVE, false)
        val beep = intent.getBooleanExtra(EXTRA_BEEP, false)
        val fromMotion = intent.getBooleanExtra(EXTRA_FROM_MOTION, false)
        prefs.edit()
          .putBoolean(KEY_THREAT_ACTIVE, true)
          .putBoolean(KEY_THREAT_BEEP, beep)
          .apply()

        startInForeground()
        acquireWakeLock()

        if (beep) {
          alarmBeepController?.start()
        }

        val intervalSeconds = intent.getIntExtra(EXTRA_CAMERA_INTERVAL_SECONDS, 10)
        evidenceCaptureController?.start(intervalSeconds)

        val contacts = intent.getStringArrayListExtra(EXTRA_EMERGENCY_CONTACTS)
          ?: arrayListOf()
        val police = intent.getStringExtra(EXTRA_POLICE_NUMBER) ?: ""

        val allRecipients = LinkedHashSet<String>()
        for (c in contacts) {
          val trimmed = c.trim()
          if (trimmed.isNotEmpty()) {
            allRecipients.add(trimmed)
          }
        }
        val policeTrimmed = police.trim()
        if (policeTrimmed.isNotEmpty()) {
          allRecipients.add(policeTrimmed)
        }

        val recipientsList = allRecipients.toList()
        val shouldScheduleAlerts = !wasActive || fromMotion
        if (shouldScheduleAlerts) {
          if (recipientsList.isNotEmpty()) {
            scheduleDangerAlerts(recipientsList)
            Log.i(TAG, "Scheduled danger alerts for ${recipientsList.size} recipient(s), fromMotion=$fromMotion wasActive=$wasActive")
          } else {
            Log.w(TAG, "No SMS recipients configured; Threat Mode UI/beep still active")
          }
        } else {
          Log.i(TAG, "Threat already active; skipping duplicate alert schedule (fromMotion=$fromMotion)")
        }
      }

      ACTION_STOP -> {
        Log.i(TAG, "ACTION_STOP received")
        val contacts = intent.getStringArrayListExtra(EXTRA_EMERGENCY_CONTACTS) ?: arrayListOf()
        val police = intent.getStringExtra(EXTRA_POLICE_NUMBER) ?: ""
        beginGracefulShutdown(contacts, police)
      }
    }

    return START_NOT_STICKY
  }

  override fun onTaskRemoved(rootIntent: Intent?) {
    Log.w(TAG, "onTaskRemoved: forcing stop")
    try {
      alarmBeepController?.stop()
      cancelScheduledAlerts()
      fun finishAfterCapture() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
          stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
          @Suppress("DEPRECATION")
          stopForeground(true)
        }
        releaseWakeLock()
        stopSelf()
      }
      startForeground(
        NOTIFICATION_ID,
        buildNotification(contentText = "Saving evidence..."),
      )
      evidenceCaptureController?.stopGracefully { finishAfterCapture() } ?: finishAfterCapture()
    } catch (_: Throwable) {
    }
    super.onTaskRemoved(rootIntent)
  }

  override fun onDestroy() {
    Log.w(TAG, "onDestroy")
    super.onDestroy()

    try {
      getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit()
        .putBoolean(KEY_THREAT_ACTIVE, false)
        .putBoolean(KEY_THREAT_BEEP, false)
        .apply()
    } catch (_: Throwable) {
    }

    cancelScheduledAlerts()

    alarmBeepController?.stop()
    evidenceCaptureController?.stopGracefully()
    releaseWakeLock()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      stopForeground(STOP_FOREGROUND_REMOVE)
    } else {
      @Suppress("DEPRECATION")
      stopForeground(true)
    }
  }

  private fun startInForeground() {
    val notification = buildNotification(contentText = "Threat Mode active")
    startForeground(NOTIFICATION_ID, notification)
  }

  /**
   * Stops alarm/SMS timers and prefs immediately, keeps the foreground notification while
   * [EvidenceCaptureController] finishes video/stills, then tears down foreground + service.
   */
  private fun beginGracefulShutdown(contacts: ArrayList<String>, police: String) {
    alarmBeepController?.stop()
    cancelScheduledAlerts()

    getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      .edit()
      .putBoolean(KEY_THREAT_ACTIVE, false)
      .putBoolean(KEY_THREAT_BEEP, false)
      .putLong(KEY_LAST_THREAT_STOP_MS, System.currentTimeMillis())
      .apply()

    val allRecipients = LinkedHashSet<String>()
    for (c in contacts) {
      val trimmed = c.trim()
      if (trimmed.isNotEmpty()) {
        allRecipients.add(trimmed)
      }
    }
    val policeTrimmed = police.trim()
    if (policeTrimmed.isNotEmpty()) {
      allRecipients.add(policeTrimmed)
    }

    sendSafeAlert(allRecipients.toList())

    startForeground(
      NOTIFICATION_ID,
      buildNotification(contentText = "Saving evidence..."),
    )

    fun finishThreatShutdown() {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        stopForeground(STOP_FOREGROUND_REMOVE)
      } else {
        @Suppress("DEPRECATION")
        stopForeground(true)
      }
      releaseWakeLock()
      stopSelf()
    }

    evidenceCaptureController?.stopGracefully { finishThreatShutdown() } ?: finishThreatShutdown()
  }

  private fun buildNotification(contentText: String): Notification {
    val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
    val pi = PendingIntent.getActivity(
      this,
      0,
      launchIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle("Threat Mode")
      .setContentText(contentText)
      .setContentIntent(pi)
      .setOngoing(true)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .setPriority(NotificationCompat.PRIORITY_MAX)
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
      NotificationManager.IMPORTANCE_HIGH,
    )
    channel.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
    nm.createNotificationChannel(channel)
  }

  private fun acquireWakeLock() {
    if (wakeLock?.isHeld == true) return

    val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
    wakeLock = pm.newWakeLock(
      PowerManager.PARTIAL_WAKE_LOCK,
      "smart_threat_detection:threat_wakelock",
    ).apply {
      setReferenceCounted(false)
      acquire(60 * 60 * 1000L)
    }
  }

  private fun releaseWakeLock() {
    try {
      wakeLock?.let {
        if (it.isHeld) it.release()
      }
    } catch (_: Throwable) {
    } finally {
      wakeLock = null
    }
  }

  private fun sendDangerAlert(recipients: List<String>) {
    if (recipients.isEmpty()) return

    val fused = LocationServices.getFusedLocationProviderClient(this)
    val tokenSource = CancellationTokenSource()
    fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, tokenSource.token)
      .addOnSuccessListener { loc: Location? ->
        val msg = buildDangerMessage(loc)
        sendSmsToAll(recipients, msg)
      }
      .addOnFailureListener {
        val msg = buildDangerMessage(null)
        sendSmsToAll(recipients, msg)
      }
  }

  private fun scheduleDangerAlerts(recipients: List<String>) {
    cancelScheduledAlerts()

    // Send exactly 3 times: now, +2min, +4min
    for (i in 0 until SMS_REPEAT_COUNT) {
      val delay = i * SMS_REPEAT_GAP_MS
      val runnable = Runnable {
        val now = System.currentTimeMillis()
        if (now - lastDangerSmsMs >= DANGER_SMS_THROTTLE_MS) {
          lastDangerSmsMs = now
          sendDangerAlert(recipients)
        }
      }
      pendingSmsRunnables.add(runnable)
      handler.postDelayed(runnable, delay)
    }
  }

  private fun cancelScheduledAlerts() {
    for (r in pendingSmsRunnables) {
      handler.removeCallbacks(r)
    }
    pendingSmsRunnables.clear()
  }

  private fun buildDangerMessage(location: Location?): String {
    val base = "I am in danger"
    if (location == null) return base

    val link = "https://maps.google.com/?q=${location.latitude},${location.longitude}"
    return "$base. Location: $link"
  }

  private fun sendSafeAlert(recipients: List<String>) {
    if (recipients.isEmpty()) return
    sendSmsToAll(recipients, "I am safe now")
  }

  private fun sendSmsToAll(recipients: List<String>, message: String) {
    if (!ensureSmsSubscriptionSelected()) {
      launchSimSelectionFromService()
      return
    }

    val mgr = getSmsManager()
    for (recipient in recipients) {
      try {
        val parts = mgr.divideMessage(message)
        if (parts.size > 1) {
          mgr.sendMultipartTextMessage(recipient, null, parts, null, null)
        } else {
          mgr.sendTextMessage(recipient, null, message, null, null)
        }
      } catch (_: Throwable) {
      }
    }
  }

  private fun launchSimSelectionFromService() {
    val intent = Intent(applicationContext, SimSelectionActivity::class.java)
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
      applicationContext.startActivity(intent)
      Log.i(TAG, "Started SimSelectionActivity from foreground service")
    } catch (t: Throwable) {
      Log.w(TAG, "startActivity(SimSelection) failed from service", t)
    }
    postSimSelectionNotification()
  }

  private fun postSimSelectionNotification() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      if (nm.getNotificationChannel(SIM_SELECTION_CHANNEL_ID) == null) {
        val channel = NotificationChannel(
          SIM_SELECTION_CHANNEL_ID,
          SIM_SELECTION_CHANNEL_NAME,
          NotificationManager.IMPORTANCE_HIGH,
        )
        nm.createNotificationChannel(channel)
      }
    }

    val launch = Intent(applicationContext, SimSelectionActivity::class.java)
    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val contentPi = PendingIntent.getActivity(
      applicationContext,
      1002,
      launch,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val builder = NotificationCompat.Builder(applicationContext, SIM_SELECTION_CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle("Choose SIM for SMS alerts")
      .setContentText("Tap to select which SIM sends emergency messages")
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_CALL)
      .setContentIntent(contentPi)
      .setAutoCancel(true)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      builder.setFullScreenIntent(contentPi, true)
    }

    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    nm.notify(SIM_SELECTION_NOTIFICATION_ID, builder.build())
  }

  private fun ensureSmsSubscriptionSelected(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP_MR1) return true

    val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val existing = prefs.getInt("sms_subscription_id", -1)
    if (existing != -1) return true

    val subManager =
      getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager ?: return true

    val subs = try {
      subManager.activeSubscriptionInfoList
    } catch (_: SecurityException) {
      null
    } catch (_: Throwable) {
      null
    }

    if (subs == null || subs.isEmpty()) return true

    if (subs.size == 1) {
      prefs.edit()
        .putInt("sms_subscription_id", subs[0].subscriptionId)
        .apply()
      return true
    }

    // Multiple SIMs and none selected yet -> ask user via activity.
    return false
  }

  private fun getSmsManager(): SmsManager {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      val subId = prefs.getInt("sms_subscription_id", -1)
      if (subId != -1) {
        try {
          return SmsManager.getSmsManagerForSubscriptionId(subId)
        } catch (_: Throwable) {
        }
      }
    }
    return SmsManager.getDefault()
  }

  class Starter {
    companion object {
      fun start(
        context: Context,
        contacts: ArrayList<String>,
        police: String,
        beep: Boolean,
        cameraIntervalSeconds: Int,
        fromMotion: Boolean = false,
      ) {
        val intent = Intent(context, ThreatForegroundService::class.java)
        intent.action = ACTION_START
        intent.putStringArrayListExtra(EXTRA_EMERGENCY_CONTACTS, contacts)
        intent.putExtra(EXTRA_POLICE_NUMBER, police)
        intent.putExtra(EXTRA_BEEP, beep)
        intent.putExtra(EXTRA_CAMERA_INTERVAL_SECONDS, cameraIntervalSeconds)
        intent.putExtra(EXTRA_FROM_MOTION, fromMotion)
        ContextCompat.startForegroundService(context, intent)
      }

      fun startDebugEvidenceCapture(context: Context, durationSeconds: Int) {
        val intent = Intent(context, ThreatForegroundService::class.java)
        intent.action = ACTION_DEBUG_EVIDENCE_ONCE
        intent.putExtra(EXTRA_DEBUG_VIDEO_SECONDS, durationSeconds.coerceIn(3, 60))
        ContextCompat.startForegroundService(context, intent)
      }

      fun stop(context: Context, contacts: ArrayList<String>, police: String) {
        val intent = Intent(context, ThreatForegroundService::class.java)
        intent.action = ACTION_STOP
        intent.putStringArrayListExtra(EXTRA_EMERGENCY_CONTACTS, contacts)
        intent.putExtra(EXTRA_POLICE_NUMBER, police)

        // Stopping a service should not go through startForegroundService() on Android O+.
        // Use startService() to deliver the STOP intent to the already-running service.
        // If the service isn't running, this will be a no-op.
        try {
          context.startService(intent)
        } catch (_: Throwable) {
          // Fall back to stopService as a best-effort.
          try {
            context.stopService(Intent(context, ThreatForegroundService::class.java))
          } catch (_: Throwable) {
          }
        }
      }
    }
  }
}
