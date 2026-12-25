package com.oprecorder.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.oprecorder.app.model.FrameRate
import com.oprecorder.app.model.OrientationMode
import com.oprecorder.app.model.RecordingConfig
import com.oprecorder.app.model.RecordingResolution
import com.oprecorder.app.model.SoundSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.opRecorderSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "oprecorder_settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val RESOLUTION = stringPreferencesKey("resolution")
        val FRAME_RATE = intPreferencesKey("frame_rate")
        val ORIENTATION = stringPreferencesKey("orientation_mode")
        val VIDEO_BITRATE_PRESET = intPreferencesKey("video_bitrate_preset_mbps")
        val AUDIO_BITRATE = intPreferencesKey("audio_bitrate_kbps")
        val SOUND_SOURCE = stringPreferencesKey("sound_source")
        val INTERNAL_VOL = intPreferencesKey("internal_volume_percent")
        val MIC_VOL = intPreferencesKey("mic_volume_percent")
        val MAX_DURATION = intPreferencesKey("max_duration_minutes")
        val COUNTDOWN = intPreferencesKey("countdown_seconds")
        val FLOATING_ENABLED = booleanPreferencesKey("floating_controls_enabled")
        val FLOATING_SIZE = intPreferencesKey("floating_size_dp")
        val FLOATING_OPACITY = floatPreferencesKey("floating_opacity")
        val FLOATING_X = intPreferencesKey("floating_pos_x")
        val FLOATING_Y = intPreferencesKey("floating_pos_y")
        val BRUSH_COLOR = intPreferencesKey("brush_color")
        val BRUSH_SIZE = floatPreferencesKey("brush_size_px")
        val SHOW_TOUCHES = booleanPreferencesKey("show_touch_indicators")
    }

    val configFlow: Flow<RecordingConfig> = context.opRecorderSettingsDataStore.data.map { p ->
        RecordingConfig(
            resolution = p[Keys.RESOLUTION]?.let { runCatching { RecordingResolution.valueOf(it) }.getOrNull() } ?: RecordingResolution.FHD_1080P,
            frameRate = if (p[Keys.FRAME_RATE] == 30) FrameRate.FPS_30 else FrameRate.FPS_60,
            orientationMode = p[Keys.ORIENTATION]?.let { runCatching { OrientationMode.valueOf(it) }.getOrNull() } ?: OrientationMode.ADAPTIVE,
            videoBitratePresetMbps = (p[Keys.VIDEO_BITRATE_PRESET] ?: 0).takeIf { it in RecordingConfig.VIDEO_BITRATE_PRESETS } ?: 0,
            audioBitrateKbps = (p[Keys.AUDIO_BITRATE] ?: 192).takeIf { it in RecordingConfig.AUDIO_BITRATE_PRESETS } ?: 192,
            soundSource = p[Keys.SOUND_SOURCE]?.let { runCatching { SoundSource.valueOf(it) }.getOrNull() } ?: SoundSource.INTERNAL_AND_MIC,
            internalVolumePercent = (p[Keys.INTERNAL_VOL] ?: 100).coerceIn(0, 200),
            micVolumePercent = (p[Keys.MIC_VOL] ?: 100).coerceIn(0, 200),
            maxDurationMinutes = (p[Keys.MAX_DURATION] ?: 0).takeIf { it in RecordingConfig.MAX_DURATION_OPTIONS } ?: 0,
            countdownSeconds = (p[Keys.COUNTDOWN] ?: 0).takeIf { it in RecordingConfig.COUNTDOWN_OPTIONS } ?: 0,
            floatingControlsEnabled = p[Keys.FLOATING_ENABLED] ?: true,
            floatingSizeDp = (p[Keys.FLOATING_SIZE] ?: 52).coerceIn(44, 72),
            floatingOpacity = (p[Keys.FLOATING_OPACITY] ?: 0.94f).coerceIn(0.35f, 1.0f),
            floatingPosX = (p[Keys.FLOATING_X] ?: 48).coerceAtLeast(0),
            floatingPosY = (p[Keys.FLOATING_Y] ?: 520).coerceAtLeast(0),
            defaultBrushColor = p[Keys.BRUSH_COLOR] ?: 0xFFE11D48.toInt(),
            defaultBrushSizePx = (p[Keys.BRUSH_SIZE] ?: 16f).coerceIn(6f, 36f),
            showTouchIndicators = p[Keys.SHOW_TOUCHES] ?: false
        )
    }

    suspend fun save(c: RecordingConfig) {
        context.opRecorderSettingsDataStore.edit { p ->
            p[Keys.RESOLUTION] = c.resolution.name
            p[Keys.FRAME_RATE] = c.frameRate.fps
            p[Keys.ORIENTATION] = c.orientationMode.name
            p[Keys.VIDEO_BITRATE_PRESET] = c.videoBitratePresetMbps
            p[Keys.AUDIO_BITRATE] = c.audioBitrateKbps
            p[Keys.SOUND_SOURCE] = c.soundSource.name
            p[Keys.INTERNAL_VOL] = c.internalVolumePercent
            p[Keys.MIC_VOL] = c.micVolumePercent
            p[Keys.MAX_DURATION] = c.maxDurationMinutes
            p[Keys.COUNTDOWN] = c.countdownSeconds
            p[Keys.FLOATING_ENABLED] = c.floatingControlsEnabled
            p[Keys.FLOATING_SIZE] = c.floatingSizeDp
            p[Keys.FLOATING_OPACITY] = c.floatingOpacity
            p[Keys.FLOATING_X] = c.floatingPosX
            p[Keys.FLOATING_Y] = c.floatingPosY
            p[Keys.BRUSH_COLOR] = c.defaultBrushColor
            p[Keys.BRUSH_SIZE] = c.defaultBrushSizePx
            p[Keys.SHOW_TOUCHES] = c.showTouchIndicators
        }
    }

    suspend fun saveFloatingPosition(x: Int, y: Int) {
        context.opRecorderSettingsDataStore.edit { p ->
            p[Keys.FLOATING_X] = x.coerceAtLeast(0)
            p[Keys.FLOATING_Y] = y.coerceAtLeast(0)
        }
    }
}
