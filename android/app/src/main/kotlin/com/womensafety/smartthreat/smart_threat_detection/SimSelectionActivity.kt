package com.womensafety.smartthreat.smart_threat_detection

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.util.Log
import androidx.core.content.ContextCompat

class SimSelectionActivity : Activity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP_MR1) {
      finish()
      return
    }

    if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) !=
      PackageManager.PERMISSION_GRANTED
    ) {
      Log.w(TAG, "READ_PHONE_STATE not granted; cannot list SIMs")
      finish()
      return
    }

    val subManager = getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
    val subs: List<SubscriptionInfo>? = try {
      subManager.activeSubscriptionInfoList
    } catch (_: SecurityException) {
      null
    } catch (_: Throwable) {
      null
    }

    if (subs == null || subs.size <= 1) {
      // Nothing to choose from; just finish.
      finish()
      return
    }

    val prefs = getSharedPreferences("threat_config", Context.MODE_PRIVATE)
    val already = prefs.getInt("sms_subscription_id", -1)
    if (already != -1) {
      // A SIM is already chosen; nothing to do.
      finish()
      return
    }

    val labels = subs.map { info ->
      val name = info.displayName?.toString().orEmpty().ifBlank { "SIM ${info.simSlotIndex + 1}" }
      val number = info.number?.takeIf { it.isNotBlank() } ?: ""
      if (number.isNotEmpty()) "$name ($number)" else name
    }.toTypedArray()

    AlertDialog.Builder(this)
      .setTitle("Choose SIM for alerts")
      .setItems(labels) { _, which ->
        val chosen = subs.getOrNull(which)
        if (chosen != null) {
          prefs.edit()
            .putInt("sms_subscription_id", chosen.subscriptionId)
            .apply()
        }
        finish()
      }
      .setOnCancelListener { finish() }
      .show()
  }

  companion object {
    private const val TAG = "SimSelectionActivity"
  }
}

