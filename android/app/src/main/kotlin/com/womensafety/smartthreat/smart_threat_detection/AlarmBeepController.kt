package com.womensafety.smartthreat.smart_threat_detection

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.HandlerThread

class AlarmBeepController(private val context: Context) {
  private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

  private var toneGenerator: ToneGenerator? = null
  private var thread: HandlerThread? = null
  private var handler: Handler? = null

  private var focusRequest: AudioFocusRequest? = null

  @Volatile
  private var running: Boolean = false

  fun start() {
    if (running) return
    running = true

    if (thread == null) {
      thread = HandlerThread("alarm-beep").apply { start() }
      handler = Handler(thread!!.looper)
    }

    handler?.post {
      requestAudioFocus()
      forceMaxAlarmVolume()
      if (toneGenerator == null) {
        toneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, 100)
      }
      scheduleLoop()
    }
  }

  fun stop() {
    running = false

    handler?.post {
      try {
        toneGenerator?.release()
      } catch (_: Throwable) {
      } finally {
        toneGenerator = null
      }

      abandonAudioFocus()
    }
  }

  private fun scheduleLoop() {
    if (!running) return

    try {
      forceMaxAlarmVolume()
      toneGenerator?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 500)
    } catch (_: Throwable) {
    }

    handler?.postDelayed({ scheduleLoop() }, 900)
  }

  private fun forceMaxAlarmVolume() {
    try {
      val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
      audioManager.setStreamVolume(AudioManager.STREAM_ALARM, max, 0)
    } catch (_: Throwable) {
    }
  }

  private fun requestAudioFocus() {
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val attrs = AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_ALARM)
          .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
          .build()

        focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
          .setAudioAttributes(attrs)
          .setAcceptsDelayedFocusGain(false)
          .setOnAudioFocusChangeListener { /* best-effort */ }
          .build()

        audioManager.requestAudioFocus(focusRequest!!)
      } else {
        @Suppress("DEPRECATION")
        audioManager.requestAudioFocus(
          null,
          AudioManager.STREAM_ALARM,
          AudioManager.AUDIOFOCUS_GAIN,
        )
      }
    } catch (_: Throwable) {
    }
  }

  private fun abandonAudioFocus() {
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        focusRequest = null
      } else {
        @Suppress("DEPRECATION")
        audioManager.abandonAudioFocus(null)
      }
    } catch (_: Throwable) {
    }
  }
}
