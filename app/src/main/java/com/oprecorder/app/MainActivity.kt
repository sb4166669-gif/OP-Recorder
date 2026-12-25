package com.oprecorder.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.oprecorder.app.model.CollectionCategory
import com.oprecorder.app.model.MediaItem
import com.oprecorder.app.model.RecordingPhase
import com.oprecorder.app.model.RecordingSessionBus
import com.oprecorder.app.overlay.FloatingOverlayService
import com.oprecorder.app.service.ScreenRecordingService
import com.oprecorder.app.ui.RecorderViewModel
import com.oprecorder.app.ui.screens.OpRecorderHomeScreen
import com.oprecorder.app.ui.theme.OpRecorderTheme

class MainActivity : ComponentActivity() {

    private val viewModel: RecorderViewModel by viewModels()

    private val screenCaptureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val data = res.data
        if (res.resultCode == Activity.RESULT_OK && data != null) {
            ContextCompat.startForegroundService(this, ScreenRecordingService.buildStartIntent(this, res.resultCode, data, viewModel.config.value))
        } else {
            RecordingSessionBus.updatePhase(RecordingPhase.Error("Screen capture permission is required."))
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { continueAfterNotif() }
    private val micPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCapturePrompt()
        else RecordingSessionBus.updatePhase(RecordingPhase.Error("Microphone permission denied."))
    }
    private val overlayPermissionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Settings.canDrawOverlays(this)) {
            viewModel.setFloatingControlsEnabled(true)
            startService(FloatingOverlayService.showIntent(this))
        } else viewModel.setFloatingControlsEnabled(false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        if (intent?.getBooleanExtra(EXTRA_TRIGGER_START, false) == true) { intent.removeExtra(EXTRA_TRIGGER_START); beginStartRecording() }

        setContent {
            OpRecorderTheme {
                val config by viewModel.config.collectAsStateWithLifecycle()
                val capability by viewModel.capability.collectAsStateWithLifecycle()
                val storage by viewModel.storageInfo.collectAsStateWithLifecycle()
                val phase by RecordingSessionBus.phase.collectAsStateWithLifecycle()
                val audioLevels by RecordingSessionBus.audioLevels.collectAsStateWithLifecycle()
                val videos by viewModel.videos.collectAsStateWithLifecycle()
                val photos by viewModel.photos.collectAsStateWithLifecycle()
                val audio by viewModel.audioItems.collectAsStateWithLifecycle()
                val editorTarget by viewModel.editorTarget.collectAsStateWithLifecycle()
                val editorBusy by viewModel.editorBusy.collectAsStateWithLifecycle()
                val editorProgress by viewModel.editorProgress.collectAsStateWithLifecycle()
                val editorMessage by viewModel.editorMessage.collectAsStateWithLifecycle()

                OpRecorderHomeScreen(
                    config = config,
                    capability = capability,
                    storage = storage,
                    phase = phase,
                    audioLevels = audioLevels,
                    videos = videos,
                    photos = photos,
                    audioItems = audio,
                    editorTarget = editorTarget,
                    editorBusy = editorBusy,
                    editorProgress = editorProgress,
                    editorMessage = editorMessage,
                    hasOverlayPermission = Settings.canDrawOverlays(this),
                    onStartRecording = ::beginStartRecording,
                    onStopRecording = { startService(ScreenRecordingService.buildStopIntent(this)) },
                    onPauseResume = ::togglePauseResume,
                    onPlayItem = ::openMediaItem,
                    onShareItem = ::shareMediaItem,
                    onRenameItem = viewModel::renameItem,
                    onDeleteItem = viewModel::deleteItem,
                    onSelectForEdit = viewModel::selectVideoForEditing,
                    onTrimVideo = viewModel::trimVideo,
                    onCompressVideo = viewModel::compressVideo,
                    onClearEditorMessage = viewModel::clearEditorMessage,
                    onSelectSoundSource = viewModel::setSoundSource,
                    onInternalVolumeChange = viewModel::setInternalVolumePercent,
                    onMicVolumeChange = viewModel::setMicVolumePercent,
                    onSelectAudioBitrate = viewModel::setAudioBitrateKbps,
                    onSelectResolution = viewModel::selectResolution,
                    onSelectFrameRate = viewModel::selectFrameRate,
                    onSelectOrientation = viewModel::setOrientationMode,
                    onSelectVideoBitrate = viewModel::setVideoBitratePreset,
                    onSelectMaxDuration = viewModel::setMaxDurationMinutes,
                    onSelectCountdown = viewModel::setCountdownSeconds,
                    onToggleFloatingControls = ::toggleFloating,
                    onFloatingSizeChange = viewModel::setFloatingSizeDp,
                    onFloatingOpacityChange = viewModel::setFloatingOpacity,
                    onResetFloatingPosition = ::resetFloating,
                    onDefaultBrushColor = viewModel::setDefaultBrushColor,
                    onDefaultBrushSize = viewModel::setDefaultBrushSizePx,
                    onToggleTouchIndicators = viewModel::setShowTouchIndicators,
                    onOpenDeveloperOptions = ::openDevOptions,
                    onOpenBrush = ::openBrush,
                    onDismissBanner = RecordingSessionBus::clearTransientState
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_TRIGGER_START, false)) beginStartRecording()
    }

    override fun onResume() { super.onResume(); viewModel.refreshAll() }

    private fun toggleFloating(enabled: Boolean) {
        if (!enabled) {
            viewModel.setFloatingControlsEnabled(false)
            startService(FloatingOverlayService.hideIntent(this))
            return
        }
        if (Settings.canDrawOverlays(this)) { viewModel.setFloatingControlsEnabled(true); startService(FloatingOverlayService.showIntent(this)) }
        else overlayPermissionLauncher.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    }

    private fun resetFloating() {
        viewModel.resetFloatingPosition()
        if (Settings.canDrawOverlays(this)) startService(FloatingOverlayService.resetPositionIntent(this))
    }

    private fun openBrush() {
        if (Settings.canDrawOverlays(this)) startService(FloatingOverlayService.openBrushIntent(this))
        else overlayPermissionLauncher.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    }

    private fun openDevOptions() {
        runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
            .onFailure { runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) } }
    }

    private fun beginStartRecording() {
        RecordingSessionBus.clearTransientState()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS); return }
        continueAfterNotif()
    }

    private fun continueAfterNotif() {
        if (viewModel.config.value.soundSource.usesMicrophone &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO); return }
        launchCapturePrompt()
    }

    private fun launchCapturePrompt() {
        screenCaptureLauncher.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
    }

    private fun togglePauseResume() {
        val p = RecordingSessionBus.phase.value
        if (p is RecordingPhase.Recording) {
            val act = if (p.isPaused) ScreenRecordingService.ACTION_RESUME else ScreenRecordingService.ACTION_PAUSE
            startService(Intent(this, ScreenRecordingService::class.java).apply { action = act })
        }
    }

    private fun openMediaItem(item: MediaItem) {
        val mime = item.mimeType.ifBlank {
            when (item.category) {
                CollectionCategory.VIDEOS -> "video/mp4"
                CollectionCategory.PHOTOS -> "image/png"
                CollectionCategory.AUDIO -> "audio/*"
            }
        }
        runCatching { startActivity(Intent(Intent.ACTION_VIEW).apply { setDataAndType(item.uri, mime); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }) }
    }

    private fun shareMediaItem(item: MediaItem) {
        runCatching {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = item.mimeType.ifBlank { "*/*" }; putExtra(Intent.EXTRA_STREAM, item.uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, "Share recording"))
        }
    }

    companion object { const val EXTRA_TRIGGER_START = "extra_trigger_start" }
}
