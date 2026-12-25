package com.oprecorder.app.model

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class HomeTab(val label: String) {
    COLLECTION("Collection"),
    EDIT("Edit"),
    SETTINGS("Settings")
}

enum class CollectionCategory(val label: String) {
    VIDEOS("Videos"),
    PHOTOS("Photos"),
    AUDIO("Audio")
}

enum class RecordingResolution(val label: String, val shortEdge: Int) {
    HD_720P("720p", 720),
    FHD_1080P("1080p", 1080),
    QHD_1440P("1440p", 1440)
}

enum class FrameRate(val fps: Int, val label: String) {
    FPS_30(30, "30 FPS"),
    FPS_60(60, "60 FPS")
}

enum class OrientationMode(val label: String) {
    ADAPTIVE("Adaptive"),
    LANDSCAPE("Landscape"),
    PORTRAIT("Portrait")
}

enum class SoundSource(
    val label: String,
    val subtitle: String,
    val usesMicrophone: Boolean,
    val usesInternalAudio: Boolean
) {
    MIC_ONLY("Microphone only", "Voice commentary via phone mic", true, false),
    INTERNAL_ONLY("Device audio only", "Game & internal playback audio (API 29+)", false, true),
    INTERNAL_AND_MIC("Internal + Microphone", "Mix device audio and mic simultaneously", true, true),
    MUTE("Mute", "Record video only with no audio track", false, false)
}

data class AudioLevels(
    val internalRms: Float = 0f,
    val micRms: Float = 0f,
    val limiterActive: Boolean = false
)

data class StorageInfo(
    val freeBytes: Long = 0L,
    val totalBytes: Long = 0L
)

data class RecordingConfig(
    val resolution: RecordingResolution = RecordingResolution.FHD_1080P,
    val frameRate: FrameRate = FrameRate.FPS_60,
    val orientationMode: OrientationMode = OrientationMode.ADAPTIVE,
    val videoBitratePresetMbps: Int = 0, // 0 = Auto, else 8, 12, 16, 24, 32
    val audioBitrateKbps: Int = 192,     // 64, 128, 192, 256
    val soundSource: SoundSource = SoundSource.INTERNAL_AND_MIC,
    val internalVolumePercent: Int = 100,
    val micVolumePercent: Int = 100,
    val maxDurationMinutes: Int = 0,     // 0 = Unlimited
    val countdownSeconds: Int = 0,       // 0 = Instant start
    val floatingControlsEnabled: Boolean = true,
    val floatingSizeDp: Int = 52,
    val floatingOpacity: Float = 0.94f,
    val floatingPosX: Int = 48,
    val floatingPosY: Int = 520,
    val defaultBrushColor: Int = 0xFFE11D48.toInt(),
    val defaultBrushSizePx: Float = 16f,
    val showTouchIndicators: Boolean = false,
    val videoFormat: String = "MP4"
) {
    fun effectiveBitrateMbps(): Int {
        if (videoBitratePresetMbps > 0) return videoBitratePresetMbps
        return when (resolution) {
            RecordingResolution.HD_720P -> if (frameRate == FrameRate.FPS_60) 10 else 6
            RecordingResolution.FHD_1080P -> if (frameRate == FrameRate.FPS_60) 16 else 12
            RecordingResolution.QHD_1440P -> if (frameRate == FrameRate.FPS_60) 28 else 20
        }
    }

    fun estimatedMbPerMinute(): Double {
        val audioMbps = if (soundSource == SoundSource.MUTE) 0.0 else audioBitrateKbps / 1000.0
        return ((effectiveBitrateMbps() + audioMbps) * 60.0) / 8.0
    }

    companion object {
        val VIDEO_BITRATE_PRESETS = listOf(0, 8, 12, 16, 24, 32)
        val AUDIO_BITRATE_PRESETS = listOf(64, 128, 192, 256)
        val MAX_DURATION_OPTIONS = listOf(0, 5, 15, 30, 60, 180, 300) // Up to 5 hours
        val COUNTDOWN_OPTIONS = listOf(0, 3, 5, 10)
    }
}

data class CapabilityReport(
    val isSupported: Boolean,
    val resolvedWidth: Int,
    val resolvedHeight: Int,
    val maxScreenShortEdge: Int,
    val maxRefreshRateHz: Int,
    val warnings: List<String> = emptyList(),
    val suggestedResolution: RecordingResolution? = null,
    val suggestedFrameRate: FrameRate? = null
)

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val category: CollectionCategory,
    val displayName: String,
    val mimeType: String,
    val relativePath: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val dateAddedSec: Long
)

sealed interface RecordingPhase {
    data object Idle : RecordingPhase
    data class Countdown(val secondsRemaining: Int) : RecordingPhase
    data object Preparing : RecordingPhase
    data class Recording(
        val elapsedSeconds: Long,
        val isPaused: Boolean,
        val width: Int,
        val height: Int,
        val fps: Int,
        val bitrateMbps: Int,
        val soundSourceLabel: String
    ) : RecordingPhase
    data object Saving : RecordingPhase
    data class Saved(val displayName: String, val durationSeconds: Long) : RecordingPhase
    data class Error(val message: String) : RecordingPhase
}

object RecordingSessionBus {
    private val _phase = MutableStateFlow<RecordingPhase>(RecordingPhase.Idle)
    val phase: StateFlow<RecordingPhase> = _phase.asStateFlow()

    private val _audioLevels = MutableStateFlow(AudioLevels())
    val audioLevels: StateFlow<AudioLevels> = _audioLevels.asStateFlow()

    private val _mediaStoreVersion = MutableStateFlow(0)
    val mediaStoreVersion: StateFlow<Int> = _mediaStoreVersion.asStateFlow()

    fun updatePhase(newPhase: RecordingPhase) { _phase.value = newPhase }
    fun updateAudioLevels(levels: AudioLevels) { _audioLevels.value = levels }
    fun notifyMediaStoreChanged() { _mediaStoreVersion.value += 1 }
    fun clearTransientState() {
        if (_phase.value is RecordingPhase.Saved || _phase.value is RecordingPhase.Error) {
            _phase.value = RecordingPhase.Idle
        }
    }
}
