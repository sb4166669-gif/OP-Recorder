package com.oprecorder.app.service

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.oprecorder.app.OpRecorderApp
import com.oprecorder.app.MainActivity
import com.oprecorder.app.R
import com.oprecorder.app.media.HardwareScreenEncoder
import com.oprecorder.app.model.FrameRate
import com.oprecorder.app.model.OrientationMode
import com.oprecorder.app.model.RecordingConfig
import com.oprecorder.app.model.RecordingPhase
import com.oprecorder.app.model.RecordingResolution
import com.oprecorder.app.model.RecordingSessionBus
import com.oprecorder.app.model.SoundSource
import com.oprecorder.app.overlay.FloatingOverlayService
import com.oprecorder.app.util.CapabilityChecker
import com.oprecorder.app.util.MediaStoreHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ScreenRecordingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var timerJob: Job? = null
    private var countdownJob: Job? = null

    private var mediaProjection: MediaProjection? = null
    private var encoder: HardwareScreenEncoder? = null
    private var outputPfd: ParcelFileDescriptor? = null

    private var pendingVideoUri: Uri? = null
    private var pendingDisplayName = ""
    private var isStopping = false
    private var elapsedSeconds = 0L
    private var isPaused = false
    private var activeConfig = RecordingConfig()
    private var activeWidth = 0
    private var activeHeight = 0
    private var activeBitrateMbps = 0

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() { if (!isStopping) stopRecordingAndSelf(discard = false) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> handleStartRequest(intent)
            ACTION_PAUSE -> { encoder?.pause(); isPaused = true; publishState() }
            ACTION_RESUME -> { encoder?.resume(); isPaused = false; publishState() }
            ACTION_SCREENSHOT -> handleScreenshot()
            ACTION_STOP -> stopRecordingAndSelf(discard = false)
            else -> if (mediaProjection == null) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun handleStartRequest(intent: Intent) {
        if (mediaProjection != null) return
        val code = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (code != Activity.RESULT_OK || data == null) {
            RecordingSessionBus.updatePhase(RecordingPhase.Error("Screen capture permission denied."))
            stopSelf(); return
        }

        val cfg = decodeConfig(intent)
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val safeSound = when (cfg.soundSource) {
            SoundSource.MIC_ONLY -> if (hasMic) SoundSource.MIC_ONLY else SoundSource.MUTE
            SoundSource.INTERNAL_AND_MIC -> if (hasMic) SoundSource.INTERNAL_AND_MIC else SoundSource.INTERNAL_ONLY
            else -> cfg.soundSource
        }
        activeConfig = cfg.copy(soundSource = safeSound)
        isStopping = false; isPaused = false; elapsedSeconds = 0L

        if (!promoteToForeground(activeConfig.soundSource.usesMicrophone, "Preparing…")) {
            RecordingSessionBus.updatePhase(RecordingPhase.Error("Unable to start foreground service."))
            stopSelf(); return
        }

        // Show floating recording button immediately when screen recording begins
        if (activeConfig.floatingControlsEnabled && Settings.canDrawOverlays(this)) {
            startService(FloatingOverlayService.showIntent(this))
        }

        if (activeConfig.countdownSeconds <= 0) {
            startCaptureSession(code, data, activeConfig)
        } else {
            countdownJob = serviceScope.launch {
                for (rem in activeConfig.countdownSeconds downTo 1) {
                    if (isStopping) return@launch
                    RecordingSessionBus.updatePhase(RecordingPhase.Countdown(rem))
                    updateNotification("Starting in ${rem}s…")
                    delay(1000L)
                }
                if (!isStopping) startCaptureSession(code, data, activeConfig)
            }
        }
    }

    private fun handleScreenshot() {
        val enc = encoder ?: return
        val b = CapabilityChecker.readScreenBounds(this)
        enc.captureScreenshot(b.width, b.height) { bmp ->
            if (bmp == null) return@captureScreenshot
            serviceScope.launch(Dispatchers.IO) {
                val saved = MediaStoreHelper.saveScreenshot(this@ScreenRecordingService, bmp)
                bmp.recycle()
                if (saved != null) RecordingSessionBus.notifyMediaStoreChanged()
            }
        }
    }

    private fun promoteToForeground(includeMic: Boolean, detail: String): Boolean {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var t = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && includeMic) t = t or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            t
        } else 0
        return runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(detail), type)
            true
        }.getOrDefault(false)
    }

    private fun startCaptureSession(resultCode: Int, resultData: Intent, config: RecordingConfig) {
        RecordingSessionBus.updatePhase(RecordingPhase.Preparing)
        try {
            val pm = getSystemService(MediaProjectionManager::class.java)
            val projection = pm.getMediaProjection(resultCode, resultData)
                ?: throw IllegalStateException("MediaProjection token unavailable.")
            mediaProjection = projection
            projection.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))

            val bounds = CapabilityChecker.readScreenBounds(this)
            val avc = CapabilityChecker.findAvcVideoCapabilities()
            val (w, h) = CapabilityChecker.computeOrientedDimensions(
                bounds.width, bounds.height, config.resolution.shortEdge, config.orientationMode,
                avc?.widthAlignment ?: 16, avc?.heightAlignment ?: 16
            )
            val bps = avc?.bitrateRange?.clamp(config.effectiveBitrateMbps() * 1_000_000) ?: (config.effectiveBitrateMbps() * 1_000_000)
            activeWidth = w; activeHeight = h; activeBitrateMbps = (bps / 1_000_000).coerceAtLeast(1)

            val pending = MediaStoreHelper.createPendingVideoEntry(this) ?: throw IllegalStateException("Could not create MP4 file.")
            pendingVideoUri = pending.uri; pendingDisplayName = pending.displayName
            val pfd = contentResolver.openFileDescriptor(pending.uri, "rw") ?: throw IllegalStateException("Cannot open output descriptor.")
            outputPfd = pfd

            val hw = HardwareScreenEncoder(
                this, projection, pfd, w, h, bounds.densityDpi, bps, config
            ) { msg ->
                serviceScope.launch {
                    RecordingSessionBus.updatePhase(RecordingPhase.Error(msg))
                    stopRecordingAndSelf(discard = true)
                }
            }
            encoder = hw
            hw.start()
            startDurationTicker()
        } catch (t: Throwable) {
            RecordingSessionBus.updatePhase(RecordingPhase.Error(t.localizedMessage ?: "Failed to start recording."))
            stopRecordingAndSelf(discard = true)
        }
    }

    private fun startDurationTicker() {
        timerJob?.cancel()
        val maxSec = activeConfig.maxDurationMinutes * 60L
        var lastTick = SystemClock.elapsedRealtime()
        timerJob = serviceScope.launch {
            while (isActive && !isStopping) {
                val now = SystemClock.elapsedRealtime()
                if (!isPaused && now - lastTick >= 1000L) {
                    elapsedSeconds += 1L
                    lastTick = now
                    if (maxSec > 0L && elapsedSeconds >= maxSec) {
                        stopRecordingAndSelf(discard = false)
                        return@launch
                    }
                } else if (isPaused) lastTick = now
                publishState()
                delay(250L)
            }
        }
    }

    private fun publishState() {
        RecordingSessionBus.updatePhase(
            RecordingPhase.Recording(
                elapsedSeconds, isPaused, activeWidth, activeHeight,
                activeConfig.frameRate.fps, activeBitrateMbps, activeConfig.soundSource.label
            )
        )
        val time = MediaStoreHelper.formatDuration(elapsedSeconds)
        updateNotification("${if (isPaused) "Paused" else activeConfig.resolution.label} · ${activeConfig.frameRate.label} · $time")
    }

    private fun stopRecordingAndSelf(discard: Boolean) {
        if (isStopping) return
        isStopping = true
        countdownJob?.cancel(); timerJob?.cancel()
        val finalSec = elapsedSeconds
        if (!discard && pendingVideoUri != null) RecordingSessionBus.updatePhase(RecordingPhase.Saving)
        val ok = runCatching { encoder?.stop() ?: false }.getOrDefault(false)
        encoder = null
        runCatching { outputPfd?.close() }; outputPfd = null
        runCatching { mediaProjection?.unregisterCallback(projectionCallback); mediaProjection?.stop() }; mediaProjection = null

        val uri = pendingVideoUri; val name = pendingDisplayName
        pendingVideoUri = null; pendingDisplayName = ""
        if (!discard && ok && uri != null && finalSec >= 1L) {
            MediaStoreHelper.finalizeVideoEntry(this, uri, finalSec * 1000L)
            RecordingSessionBus.notifyMediaStoreChanged()
            RecordingSessionBus.updatePhase(RecordingPhase.Saved(name, finalSec))
        } else {
            MediaStoreHelper.deletePendingEntry(this, uri)
            if (RecordingSessionBus.phase.value !is RecordingPhase.Error) {
                RecordingSessionBus.updatePhase(if (!discard && uri != null) RecordingPhase.Error("Recording too short to save.") else RecordingPhase.Idle)
            }
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(detail: String): Notification {
        val openApp = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val pausePending = PendingIntent.getService(this, 2, Intent(this, ScreenRecordingService::class.java).apply {
            action = if (isPaused) ACTION_RESUME else ACTION_PAUSE
        }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stopPending = PendingIntent.getService(this, 1, Intent(this, ScreenRecordingService::class.java).apply {
            action = ACTION_STOP
        }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, OpRecorderApp.RECORDING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_record_notification)
            .setContentTitle(getString(R.string.notification_title_recording))
            .setContentText(detail)
            .setColor(ContextCompat.getColor(this, R.color.crimson_accent))
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE).setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openApp)
            .addAction(0, if (isPaused) "Resume" else "Pause", pausePending)
            .addAction(R.drawable.ic_stop_notification, getString(R.string.notification_action_stop), stopPending)
            .build()
    }

    private fun updateNotification(detail: String) {
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification(detail))
    }

    private fun decodeConfig(i: Intent) = RecordingConfig(
        resolution = i.getStringExtra(EXTRA_RESOLUTION)?.let { runCatching { RecordingResolution.valueOf(it) }.getOrNull() } ?: RecordingResolution.FHD_1080P,
        frameRate = if (i.getIntExtra(EXTRA_FPS, 60) == 30) FrameRate.FPS_30 else FrameRate.FPS_60,
        orientationMode = i.getStringExtra(EXTRA_ORIENTATION)?.let { runCatching { OrientationMode.valueOf(it) }.getOrNull() } ?: OrientationMode.ADAPTIVE,
        videoBitratePresetMbps = i.getIntExtra(EXTRA_VIDEO_BITRATE, 0),
        audioBitrateKbps = i.getIntExtra(EXTRA_AUDIO_BITRATE, 192),
        soundSource = i.getStringExtra(EXTRA_SOUND_SOURCE)?.let { runCatching { SoundSource.valueOf(it) }.getOrNull() } ?: SoundSource.INTERNAL_AND_MIC,
        internalVolumePercent = i.getIntExtra(EXTRA_INTERNAL_VOL, 100),
        micVolumePercent = i.getIntExtra(EXTRA_MIC_VOL, 100),
        maxDurationMinutes = i.getIntExtra(EXTRA_MAX_DURATION, 0),
        countdownSeconds = i.getIntExtra(EXTRA_COUNTDOWN, 0),
        floatingControlsEnabled = i.getBooleanExtra(EXTRA_FLOATING, true)
    )

    override fun onDestroy() {
        if (!isStopping && mediaProjection != null) stopRecordingAndSelf(discard = false)
        else { countdownJob?.cancel(); timerJob?.cancel(); encoder?.releaseQuietly() }
        serviceScope.cancel(); super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.oprecorder.app.action.START"
        const val ACTION_PAUSE = "com.oprecorder.app.action.PAUSE"
        const val ACTION_RESUME = "com.oprecorder.app.action.RESUME"
        const val ACTION_SCREENSHOT = "com.oprecorder.app.action.SCREENSHOT"
        const val ACTION_STOP = "com.oprecorder.app.action.STOP"

        private const val EXTRA_RESULT_CODE = "extra_result_code"
        private const val EXTRA_RESULT_DATA = "extra_result_data"
        private const val EXTRA_RESOLUTION = "extra_resolution"
        private const val EXTRA_FPS = "extra_fps"
        private const val EXTRA_ORIENTATION = "extra_orientation"
        private const val EXTRA_VIDEO_BITRATE = "extra_video_bitrate"
        private const val EXTRA_AUDIO_BITRATE = "extra_audio_bitrate"
        private const val EXTRA_SOUND_SOURCE = "extra_sound_source"
        private const val EXTRA_INTERNAL_VOL = "extra_internal_vol"
        private const val EXTRA_MIC_VOL = "extra_mic_vol"
        private const val EXTRA_MAX_DURATION = "extra_max_duration"
        private const val EXTRA_COUNTDOWN = "extra_countdown"
        private const val EXTRA_FLOATING = "extra_floating"
        private const val NOTIFICATION_ID = 4102

        fun buildStartIntent(ctx: Context, code: Int, data: Intent, c: RecordingConfig) =
            Intent(ctx, ScreenRecordingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, code); putExtra(EXTRA_RESULT_DATA, data)
                putExtra(EXTRA_RESOLUTION, c.resolution.name); putExtra(EXTRA_FPS, c.frameRate.fps)
                putExtra(EXTRA_ORIENTATION, c.orientationMode.name); putExtra(EXTRA_VIDEO_BITRATE, c.videoBitratePresetMbps)
                putExtra(EXTRA_AUDIO_BITRATE, c.audioBitrateKbps); putExtra(EXTRA_SOUND_SOURCE, c.soundSource.name)
                putExtra(EXTRA_INTERNAL_VOL, c.internalVolumePercent); putExtra(EXTRA_MIC_VOL, c.micVolumePercent)
                putExtra(EXTRA_MAX_DURATION, c.maxDurationMinutes); putExtra(EXTRA_COUNTDOWN, c.countdownSeconds)
                putExtra(EXTRA_FLOATING, c.floatingControlsEnabled)
            }

        fun buildStopIntent(ctx: Context) = Intent(ctx, ScreenRecordingService::class.java).apply { action = ACTION_STOP }
    }
}
