package com.womensafety.smartthreat.smart_threat_detection

import android.content.Context
import android.graphics.SurfaceTexture
import android.location.Location
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Evidence capture for Threat Mode: periodic MP4 (rear) + still JPEGs (rear + front).
 *
 * Root requirements for CameraX in a [androidx.lifecycle.LifecycleService]:
 * - Service must call [androidx.lifecycle.LifecycleService.onStartCommand] super first so lifecycle
 *   reaches STARTED before [ProcessCameraProvider.bindToLifecycle].
 * - [androidx.camera.video.PendingRecording.start] must receive [VideoRecordEvent.Start] before
 *   [androidx.camera.video.Recording.stop]; stopping early yields empty/invalid files.
 */
class EvidenceCaptureController(private val context: Context) {
  private val fused = LocationServices.getFusedLocationProviderClient(context)

  private val mainExecutor: Executor = ContextCompat.getMainExecutor(context)
  private val mainHandler = Handler(Looper.getMainLooper())

  private val scheduler = ScheduledThreadPoolExecutor(1)
  private val captureExecutor = Executors.newSingleThreadExecutor()

  private var provider: ProcessCameraProvider? = null
  private var scheduled: ScheduledFuture<*>? = null

  @Volatile
  private var captureInFlight: Boolean = false

  @Volatile
  private var running: Boolean = false

  /** In-flight [ImageCapture.takePicture] operations (increment before call, decrement in callbacks). */
  private val pendingStillCount = AtomicInteger(0)

  private var shutdownTimeoutRunnable: Runnable? = null

  /** Invoked when [stopGracefully] was called while a chain was in flight and that chain has finished. */
  @Volatile
  private var stopCompleteCallback: (() -> Unit)? = null

  /** When non-null, [debugCaptureOnce] will restore this value of [running] after one full chain. */
  private var debugRestoreRunning: Boolean? = null

  /** App-private storage; avoids scoped-storage / OEM issues with external Movies/Pictures. */
  private fun evidenceBaseDir(): File {
    val dir = File(context.filesDir, "evidence")
    try {
      if (!dir.exists() && !dir.mkdirs()) {
        Log.e(TAG, "evidenceBaseDir: mkdirs failed for ${dir.absolutePath}")
      }
    } catch (t: Throwable) {
      Log.e(TAG, "evidenceBaseDir", t)
    }
    return dir
  }

  fun start(intervalSeconds: Int) {
    if (running) return
    running = true

    val safeInterval = intervalSeconds.coerceIn(5, 60)
    val videoDurationSec = safeInterval.coerceIn(3, 120)

    val future = ProcessCameraProvider.getInstance(context)
    future.addListener(
      {
        try {
          provider = future.get()
          scheduleCaptures(safeInterval, videoDurationSec)
        } catch (e: Throwable) {
          Log.e(TAG, "Camera provider failed", e)
        }
      },
      mainExecutor,
    )
  }

  /**
   * Stops periodic scheduling; never calls [ProcessCameraProvider.unbindAll] until the current
   * chain completes (video finalize + still callbacks) or [GRACEFUL_SHUTDOWN_TIMEOUT_MS] elapses.
   */
  fun stopGracefully(onComplete: (() -> Unit)? = null) {
    running = false
    debugRestoreRunning = null
    scheduled?.cancel(true)
    scheduled = null

    if (!captureInFlight) {
      cancelShutdownTimeout()
      try {
        provider?.unbindAll()
      } catch (_: Throwable) {
      }
      onComplete?.invoke()
      Log.i(TAG, "Graceful shutdown complete (idle)")
      return
    }
    if (onComplete != null) {
      val prev = stopCompleteCallback
      stopCompleteCallback = {
        cancelShutdownTimeout()
        prev?.invoke()
        onComplete()
        Log.i(TAG, "Graceful shutdown complete")
      }
    }
    scheduleShutdownTimeout()
  }

  private fun cancelShutdownTimeout() {
    shutdownTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
    shutdownTimeoutRunnable = null
  }

  private fun scheduleShutdownTimeout() {
    cancelShutdownTimeout()
    val r =
      Runnable {
        Log.w(TAG, "Forced shutdown after timeout — evidence capture may be incomplete")
        try {
          provider?.unbindAll()
        } catch (_: Throwable) {
        }
        captureInFlight = false
        debugRestoreRunning = null
        val cb = stopCompleteCallback
        stopCompleteCallback = null
        cb?.invoke()
      }
    shutdownTimeoutRunnable = r
    mainHandler.postDelayed(r, GRACEFUL_SHUTDOWN_TIMEOUT_MS)
  }

  /**
   * One full evidence cycle (rear video + rear/front stills) for debugging from the Flutter UI.
   * Does not start periodic capture; restores prior [running] when the chain completes or fails early.
   */
  fun debugCaptureOnce(videoDurationSeconds: Int) {
    val safeDuration = videoDurationSeconds.coerceIn(3, 60)
    Log.i(TAG, "debugCaptureOnce: duration=${safeDuration}s")
    if (captureInFlight) {
      Log.w(TAG, "debugCaptureOnce ignored: capture already in flight")
      return
    }
    debugRestoreRunning = running
    running = true

    val future = ProcessCameraProvider.getInstance(context)
    future.addListener(
      {
        try {
          provider = future.get()
          mainExecutor.execute {
            captureBoth(safeDuration)
          }
        } catch (e: Throwable) {
          Log.e(TAG, "debugCaptureOnce: camera provider failed", e)
          running = debugRestoreRunning ?: false
          debugRestoreRunning = null
        }
      },
      mainExecutor,
    )
  }

  private fun notifyCaptureChainEnded() {
    cancelShutdownTimeout()
    captureInFlight = false
    debugRestoreRunning?.let { prev ->
      running = prev
      debugRestoreRunning = null
      Log.i(TAG, "Evidence chain ended; restored running=$running (from debug)")
    }
    if (!running) {
      try {
        provider?.unbindAll()
      } catch (_: Throwable) {
      }
    }
    val cb = stopCompleteCallback
    stopCompleteCallback = null
    cb?.invoke()
  }

  private fun scheduleCaptures(intervalSeconds: Int, videoDurationSec: Int) {
    if (!running) return

    scheduled?.cancel(true)
    scheduled = scheduler.scheduleAtFixedRate(
      { captureBoth(videoDurationSec) },
      0,
      intervalSeconds.toLong(),
      TimeUnit.SECONDS,
    )
  }

  /**
   * Do not block on Fused Location — it can hang indefinitely and never start the camera.
   * Location is fetched opportunistically for EXIF on stills.
   */
  private fun captureBoth(videoDurationSeconds: Int) {
    if (!running) return
    if (captureInFlight) return
    captureInFlight = true

    val tokenSource = CancellationTokenSource()
    val locPending = AtomicBoolean(true)

    fused.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, tokenSource.token)
      .addOnSuccessListener { loc ->
        if (locPending.compareAndSet(true, false)) {
          mainExecutor.execute { beginCaptureSequence(loc, videoDurationSeconds) }
        }
      }
      .addOnFailureListener {
        if (locPending.compareAndSet(true, false)) {
          mainExecutor.execute { beginCaptureSequence(null, videoDurationSeconds) }
        }
      }

    // Hard deadline: start capture even if Fused never returns (common on emulators / permission edge cases).
    mainHandler.postDelayed(
      {
        if (locPending.compareAndSet(true, false)) {
          Log.w(TAG, "Location timed out; capturing without GPS for this cycle")
          mainExecutor.execute { beginCaptureSequence(null, videoDurationSeconds) }
        }
      },
      LOCATION_WAIT_MS,
    )
  }

  private fun beginCaptureSequence(location: Location?, videoDurationSeconds: Int) {
    if (!running) {
      notifyCaptureChainEnded()
      return
    }

    val providerLocal = provider
    if (providerLocal == null) {
      notifyCaptureChainEnded()
      return
    }

    val owner = context as? androidx.lifecycle.LifecycleOwner
    if (owner == null) {
      Log.e(TAG, "Context is not a LifecycleOwner; cannot bind CameraX")
      notifyCaptureChainEnded()
      return
    }

    try {
      providerLocal.unbindAll()
    } catch (_: Throwable) {
    }

    recordVideoSegment(providerLocal, owner, videoDurationSeconds, location) {
      captureOne(providerLocal, owner, CameraSelector.DEFAULT_BACK_CAMERA, "back", location) {
        captureOne(providerLocal, owner, CameraSelector.DEFAULT_FRONT_CAMERA, "front", location) {
          try {
            providerLocal.unbindAll()
          } catch (_: Throwable) {
          }
          notifyCaptureChainEnded()
        }
      }
    }
  }

  private fun recordVideoSegment(
    providerLocal: ProcessCameraProvider,
    owner: androidx.lifecycle.LifecycleOwner,
    durationSeconds: Int,
    location: Location?,
    done: () -> Unit,
  ) {
    if (!running) {
      mainExecutor.execute { done() }
      return
    }

    try {
      providerLocal.unbindAll()

      val preview = Preview.Builder().build()
      val recorder = Recorder.Builder()
        .setQualitySelector(
          QualitySelector.fromOrderedList(
            listOf(Quality.LOWEST, Quality.SD, Quality.HD),
            FallbackStrategy.lowerQualityOrHigherThan(Quality.LOWEST),
          ),
        )
        .build()
      val videoCapture = VideoCapture.withOutput(recorder)

      preview.setSurfaceProvider { request: SurfaceRequest ->
        providePreviewSurface(request)
      }

      providerLocal.bindToLifecycle(
        owner,
        CameraSelector.DEFAULT_BACK_CAMERA,
        preview,
        videoCapture,
      )

      val videoFile = createVideoFile()
      Log.i(TAG, "Video output file=${videoFile.absolutePath} parentWritable=${videoFile.parentFile?.canWrite()}")

      val outputOptions = FileOutputOptions.Builder(videoFile).build()

      // Video without audio is far more reliable in background (no audio focus / permission edge cases).
      val pendingRecording = videoCapture.output.prepareRecording(context, outputOptions)

      var finalized = false

      fun finishVideo() {
        if (finalized) return
        finalized = true
        try {
          providerLocal.unbindAll()
        } catch (_: Throwable) {
        }
        mainExecutor.execute { done() }
      }

      lateinit var recording: Recording
      recording = pendingRecording.start(mainExecutor) { event ->
        when (event) {
          is VideoRecordEvent.Start -> {
            Log.i(TAG, "Video recording started; will stop after ${durationSeconds}s")
            val durationMs = (durationSeconds * 1000L).coerceAtLeast(500L)
            // Critical: only stop after encoder has started; early stop => empty/invalid MP4.
            mainHandler.postDelayed(
              {
                try {
                  recording.stop()
                } catch (t: Throwable) {
                  Log.w(TAG, "recording.stop()", t)
                  finishVideo()
                }
              },
              durationMs,
            )
          }
          is VideoRecordEvent.Finalize -> {
            val outUri = try {
              event.outputResults.outputUri
            } catch (t: Throwable) {
              Log.w(TAG, "outputUri", t)
              null
            }
            val err = event.error
            // VideoRecordEvent.ERROR_SOURCE_INACTIVE — not always visible from Kotlin; value is stable in CameraX.
            val sourceInactive = err == VIDEO_ERROR_SOURCE_INACTIVE
            // ERROR_SOURCE_INACTIVE often means the camera lifecycle ended before a clean stop()
            // (e.g. service destroyed). Muxer may still have written a valid MP4 — verify size.
            if (event.hasError() && !sourceInactive) {
              Log.e(
                TAG,
                "Video finalize ERROR code=$err path=${videoFile.absolutePath} outUri=$outUri",
                event.cause,
              )
              mainHandler.postDelayed(
                {
                  val len = try {
                    videoFile.length()
                  } catch (_: Throwable) {
                    -1L
                  }
                  if (len >= 0 && len < MIN_VALID_MEDIA_BYTES) {
                    try {
                      videoFile.delete()
                    } catch (_: Throwable) {
                    }
                    Log.e(TAG, "Discarded undersized video after error: $len bytes")
                  }
                  finishVideo()
                },
                UNBIND_DELAY_AFTER_FINALIZE_MS,
              )
            } else {
              mainHandler.postDelayed(
                {
                  val len = try {
                    videoFile.length()
                  } catch (t: Throwable) {
                    Log.e(TAG, "length()", t)
                    -1L
                  }
                  when {
                    event.hasError() && sourceInactive && len >= MIN_VALID_MEDIA_BYTES -> {
                      Log.w(
                        TAG,
                        "Video finalize: ERROR_SOURCE_INACTIVE but file=$len bytes — treating as OK " +
                          "path=${videoFile.absolutePath}",
                      )
                      EvidenceMediaStoreHelper.publishToGallery(context, videoFile, "video/mp4")
                    }
                    event.hasError() && sourceInactive -> {
                      Log.e(
                        TAG,
                        "Video finalize: ERROR_SOURCE_INACTIVE and file too small ($len bytes) " +
                          "path=${videoFile.absolutePath}",
                      )
                      try {
                        videoFile.delete()
                      } catch (_: Throwable) {
                      }
                    }
                    else -> {
                      Log.i(
                        TAG,
                        "Video finalize OK: bytes=$len path=${videoFile.absolutePath} outputUri=$outUri",
                      )
                      if (len >= MIN_VALID_MEDIA_BYTES) {
                        EvidenceMediaStoreHelper.publishToGallery(context, videoFile, "video/mp4")
                      }
                    }
                  }
                  if (len >= 0 && len < MIN_VALID_MEDIA_BYTES && !(event.hasError() && sourceInactive)) {
                    Log.e(TAG, "Video file missing or too small — check encoder / storage")
                  }
                  finishVideo()
                },
                UNBIND_DELAY_AFTER_FINALIZE_MS,
              )
            }
          }
          is VideoRecordEvent.Status -> {
            // Encoder stats; omit noisy logging
          }
        }
      }

      // If Start never arrives, still try to stop so Finalize can run (or surface the error).
      mainHandler.postDelayed(
        {
          if (!finalized) {
            Log.w(TAG, "Recording did not finalize in time; forcing stop")
            try {
              recording.stop()
            } catch (t: Throwable) {
              Log.w(TAG, "late recording.stop()", t)
              finishVideo()
            }
          }
        },
        durationSeconds * 1000L + 12_000L,
      )
    } catch (t: Throwable) {
      Log.e(TAG, "recordVideoSegment", t)
      mainExecutor.execute { done() }
    }
  }

  private fun providePreviewSurface(request: SurfaceRequest) {
    val size = request.resolution
    val surfaceTexture = SurfaceTexture(0)
    surfaceTexture.setDefaultBufferSize(size.width, size.height)
    val surface = Surface(surfaceTexture)
    request.provideSurface(
      surface,
      mainExecutor,
    ) {
      try {
        surface.release()
      } catch (_: Throwable) {
      }
      try {
        surfaceTexture.release()
      } catch (_: Throwable) {
      }
    }
  }

  private fun captureOne(
    providerLocal: ProcessCameraProvider,
    owner: androidx.lifecycle.LifecycleOwner,
    selector: CameraSelector,
    cameraLabel: String,
    location: Location?,
    done: () -> Unit,
  ) {
    if (!running) {
      mainExecutor.execute { done() }
      return
    }

    var countedStill = false
    try {
      providerLocal.unbindAll()

      val imageCapture = ImageCapture.Builder()
        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
        .setJpegQuality(85)
        .build()

      providerLocal.bindToLifecycle(owner, selector, imageCapture)

      val outputFile = createEvidenceFile(cameraLabel)
      val outputOptions = ImageCapture.OutputFileOptions.Builder(outputFile).build()

      pendingStillCount.incrementAndGet()
      countedStill = true
      imageCapture.takePicture(
        outputOptions,
        captureExecutor,
        object : ImageCapture.OnImageSavedCallback {
          override fun onError(exception: ImageCaptureException) {
            pendingStillCount.decrementAndGet()
            Log.w(TAG, "Still capture failed ($cameraLabel)", exception)
            mainExecutor.execute { done() }
          }

          override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
            pendingStillCount.decrementAndGet()
            val bytes = try {
              outputFile.length()
            } catch (_: Throwable) {
              -1L
            }
            Log.i(TAG, "Still saved: ${outputFile.name} ($bytes bytes) path=${outputFile.absolutePath}")
            writeExif(outputFile, location)
            if (bytes >= MIN_VALID_MEDIA_BYTES / 10) {
              EvidenceMediaStoreHelper.publishToGallery(context, outputFile, "image/jpeg")
            }
            mainExecutor.execute { done() }
          }
        },
      )
    } catch (t: Throwable) {
      if (countedStill) {
        pendingStillCount.decrementAndGet()
      }
      Log.w(TAG, "captureOne($cameraLabel)", t)
      mainExecutor.execute { done() }
    }
  }

  private fun createEvidenceFile(cameraLabel: String): File {
    val baseDir = evidenceBaseDir()
    val ts = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
    val name = "evidence_${cameraLabel}_$ts.jpg"
    return File(baseDir, name)
  }

  private fun createVideoFile(): File {
    val baseDir = evidenceBaseDir()
    val ts = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
    val name = "evidence_video_$ts.mp4"
    return File(baseDir, name)
  }

  private fun writeExif(file: File, location: Location?) {
    try {
      val exif = ExifInterface(file.absolutePath)
      val ts = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date())
      exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, ts)
      if (location != null) {
        exif.setGpsInfo(location)
      }
      exif.saveAttributes()
    } catch (_: Throwable) {
    }
  }

  companion object {
    private const val TAG = "EvidenceCapture"
    private const val LOCATION_WAIT_MS = 2000L
    private const val UNBIND_DELAY_AFTER_FINALIZE_MS = 280L
    private const val GRACEFUL_SHUTDOWN_TIMEOUT_MS = 8000L
    /** Min size (bytes) to treat video as valid; also used for ERROR_SOURCE_INACTIVE heuristic. */
    private const val MIN_VALID_MEDIA_BYTES = 100_000L
    /** [androidx.camera.video.VideoRecordEvent.ERROR_SOURCE_INACTIVE] */
    private const val VIDEO_ERROR_SOURCE_INACTIVE = 4
  }
}
