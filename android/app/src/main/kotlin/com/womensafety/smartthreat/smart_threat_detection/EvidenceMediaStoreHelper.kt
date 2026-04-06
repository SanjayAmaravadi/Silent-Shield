package com.womensafety.smartthreat.smart_threat_detection

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.io.FileInputStream

/**
 * Publishes evidence files from app-private [Context.getFilesDir] to a DCIM album so Gallery apps
 * can show them. Primary copies remain under files/evidence; this is additive visibility.
 */
object EvidenceMediaStoreHelper {
  private const val TAG = "EvidenceCapture"
  private const val RELATIVE_PATH = "DCIM/SmartThreatEvidence"
  private const val LEGACY_FOLDER = "SmartThreatEvidence"

  fun publishToGallery(context: Context, file: File, mimeType: String) {
    if (!file.isFile || !file.exists()) return
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        publishApi29Plus(context, file, mimeType)
      } else {
        publishLegacy(context, file, mimeType)
      }
    } catch (t: Throwable) {
      Log.w(TAG, "MediaStore publish failed for ${file.name}", t)
    }
  }

  private fun publishApi29Plus(context: Context, file: File, mimeType: String) {
    val resolver = context.contentResolver
    val collection =
      if (mimeType.startsWith("video/")) {
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
      } else {
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI
      }
    val values =
      ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
        put(MediaStore.MediaColumns.RELATIVE_PATH, RELATIVE_PATH)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
      }
    val uri = resolver.insert(collection, values) ?: run {
      Log.w(TAG, "MediaStore insert returned null for ${file.name}")
      return
    }
    resolver.openOutputStream(uri)?.use { out ->
      FileInputStream(file).use { it.copyTo(out) }
    }
      ?: run {
        Log.w(TAG, "openOutputStream null for ${file.name}")
        return
      }
    values.clear()
    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
    resolver.update(uri, values, null, null)
    Log.i(TAG, "Gallery copy: ${file.name} (${file.length()} bytes)")
  }

  private fun publishLegacy(context: Context, file: File, mimeType: String) {
    val dcim = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)
    val dir = File(dcim, LEGACY_FOLDER)
    if (!dir.exists() && !dir.mkdirs()) {
      Log.w(TAG, "mkdirs failed for ${dir.absolutePath}")
      return
    }
    val dest = File(dir, file.name)
    file.copyTo(dest, overwrite = true)
    MediaScannerConnection.scanFile(
      context,
      arrayOf(dest.absolutePath),
      arrayOf(mimeType),
    ) { path, uri ->
      Log.i(TAG, "MediaScanner: path=$path uri=$uri")
    }
  }
}
