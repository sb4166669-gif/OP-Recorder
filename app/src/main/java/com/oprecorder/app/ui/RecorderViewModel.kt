package com.oprecorder.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.oprecorder.app.data.SettingsRepository
import com.oprecorder.app.media.VideoEditorProcessor
import com.oprecorder.app.model.CapabilityReport
import com.oprecorder.app.model.FrameRate
import com.oprecorder.app.model.MediaItem
import com.oprecorder.app.model.OrientationMode
import com.oprecorder.app.model.RecordingConfig
import com.oprecorder.app.model.RecordingResolution
import com.oprecorder.app.model.RecordingSessionBus
import com.oprecorder.app.model.SoundSource
import com.oprecorder.app.model.StorageInfo
import com.oprecorder.app.util.CapabilityChecker
import com.oprecorder.app.util.MediaStoreHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class RecorderViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = SettingsRepository(application)

    // Recorder & library state
    private val _config = MutableStateFlow(RecordingConfig())
    val config: StateFlow<RecordingConfig> = _config.asStateFlow()

    private val _capability = MutableStateFlow(CapabilityChecker.evaluate(application, _config.value))
    val capability: StateFlow<CapabilityReport> = _capability.asStateFlow()

    private val _storageInfo = MutableStateFlow(CapabilityChecker.readStorageInfo())
    val storageInfo: StateFlow<StorageInfo> = _storageInfo.asStateFlow()

    private val _videos = MutableStateFlow<List<MediaItem>>(emptyList())
    val videos: StateFlow<List<MediaItem>> = _videos.asStateFlow()

    private val _photos = MutableStateFlow<List<MediaItem>>(emptyList())
    val photos: StateFlow<List<MediaItem>> = _photos.asStateFlow()

    private val _audioItems = MutableStateFlow<List<MediaItem>>(emptyList())
    val audioItems: StateFlow<List<MediaItem>> = _audioItems.asStateFlow()

    private val _editorTarget = MutableStateFlow<MediaItem?>(null)
    val editorTarget: StateFlow<MediaItem?> = _editorTarget.asStateFlow()

    private val _editorBusy = MutableStateFlow(false)
    val editorBusy: StateFlow<Boolean> = _editorBusy.asStateFlow()

    private val _editorProgress = MutableStateFlow(0f)
    val editorProgress: StateFlow<Float> = _editorProgress.asStateFlow()

    private val _editorMessage = MutableStateFlow<String?>(null)
    val editorMessage: StateFlow<String?> = _editorMessage.asStateFlow()

    init {
        viewModelScope.launch {
            _config.value = repo.configFlow.first()
            _capability.value = CapabilityChecker.evaluate(application, _config.value)
        }
        refreshLibrary()
        viewModelScope.launch {
            RecordingSessionBus.mediaStoreVersion.collect {
                refreshLibrary()
                _storageInfo.value = CapabilityChecker.readStorageInfo()
            }
        }
    }

    private fun updateAndPersist(transform: (RecordingConfig) -> RecordingConfig) {
        _config.update(transform)
        val snapshot = _config.value
        _capability.value = CapabilityChecker.evaluate(getApplication(), snapshot)
        viewModelScope.launch(Dispatchers.IO) { repo.save(snapshot) }
    }

    fun selectResolution(res: RecordingResolution) = updateAndPersist { it.copy(resolution = res) }
    fun selectFrameRate(fps: FrameRate) = updateAndPersist { it.copy(frameRate = fps) }
    fun setOrientationMode(mode: OrientationMode) = updateAndPersist { it.copy(orientationMode = mode) }

    fun setVideoBitratePreset(mbps: Int) = updateAndPersist {
        it.copy(videoBitratePresetMbps = if (mbps in RecordingConfig.VIDEO_BITRATE_PRESETS) mbps else 0)
    }

    fun setAudioBitrateKbps(kbps: Int) = updateAndPersist {
        it.copy(audioBitrateKbps = if (kbps in RecordingConfig.AUDIO_BITRATE_PRESETS) kbps else 192)
    }

    fun setMaxDurationMinutes(minutes: Int) = updateAndPersist {
        it.copy(maxDurationMinutes = if (minutes in RecordingConfig.MAX_DURATION_OPTIONS) minutes else 0)
    }

    fun setSoundSource(source: SoundSource) = updateAndPersist { it.copy(soundSource = source) }
    fun setInternalVolumePercent(percent: Int) = updateAndPersist { it.copy(internalVolumePercent = percent.coerceIn(0, 200)) }
    fun setMicVolumePercent(percent: Int) = updateAndPersist { it.copy(micVolumePercent = percent.coerceIn(0, 200)) }
    fun setCountdownSeconds(sec: Int) = updateAndPersist { it.copy(countdownSeconds = if (sec in RecordingConfig.COUNTDOWN_OPTIONS) sec else 0) }
    fun setFloatingControlsEnabled(enabled: Boolean) = updateAndPersist { it.copy(floatingControlsEnabled = enabled) }
    fun setFloatingSizeDp(dp: Int) = updateAndPersist { it.copy(floatingSizeDp = dp.coerceIn(44, 72)) }
    fun setFloatingOpacity(opacity: Float) = updateAndPersist { it.copy(floatingOpacity = opacity.coerceIn(0.35f, 1.0f)) }
    fun resetFloatingPosition() = updateAndPersist { it.copy(floatingPosX = 48, floatingPosY = 520) }
    fun setDefaultBrushColor(color: Int) = updateAndPersist { it.copy(defaultBrushColor = color) }
    fun setDefaultBrushSizePx(px: Float) = updateAndPersist { it.copy(defaultBrushSizePx = px.coerceIn(6f, 36f)) }
    fun setShowTouchIndicators(enabled: Boolean) = updateAndPersist { it.copy(showTouchIndicators = enabled) }

    fun renameItem(item: MediaItem, newName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (MediaStoreHelper.renameMediaItem(getApplication(), item.uri, newName)) refreshLibrary()
        }
    }

    fun deleteItem(item: MediaItem) {
        viewModelScope.launch(Dispatchers.IO) {
            if (MediaStoreHelper.deleteMediaItem(getApplication(), item.uri)) {
                if (_editorTarget.value?.id == item.id) _editorTarget.value = null
                refreshLibrary()
                _storageInfo.value = CapabilityChecker.readStorageInfo()
            }
        }
    }

    fun selectVideoForEditing(item: MediaItem) {
        _editorTarget.value = item
        _editorMessage.value = null
        _editorProgress.value = 0f
    }

    fun clearEditorMessage() { _editorMessage.value = null }

    fun trimVideo(item: MediaItem, startMs: Long, endMs: Long) {
        if (_editorBusy.value) return
        _editorBusy.value = true
        _editorMessage.value = null
        viewModelScope.launch {
            val result = VideoEditorProcessor.trimVideo(getApplication(), item.uri, startMs, endMs)
            _editorBusy.value = false
            _editorMessage.value = when (result) {
                is VideoEditorProcessor.EditResult.Success -> "Trimmed clip saved: ${result.displayName}"
                is VideoEditorProcessor.EditResult.Error -> result.message
            }
            refreshLibrary()
            _storageInfo.value = CapabilityChecker.readStorageInfo()
        }
    }

    fun compressVideo(item: MediaItem, targetBitrateMbps: Int) {
        if (_editorBusy.value) return
        _editorBusy.value = true
        _editorProgress.value = 0f
        _editorMessage.value = null
        viewModelScope.launch {
            val result = VideoEditorProcessor.compressVideo(
                context = getApplication(),
                sourceUri = item.uri,
                sourceDurationMs = item.durationMs,
                targetBitrateMbps = targetBitrateMbps,
                onProgress = { _editorProgress.value = it }
            )
            _editorBusy.value = false
            _editorMessage.value = when (result) {
                is VideoEditorProcessor.EditResult.Success -> "Compressed clip saved: ${result.displayName}"
                is VideoEditorProcessor.EditResult.Error -> result.message
            }
            refreshLibrary()
            _storageInfo.value = CapabilityChecker.readStorageInfo()
        }
    }

    fun refreshAll() {
        _capability.value = CapabilityChecker.evaluate(getApplication(), _config.value)
        _storageInfo.value = CapabilityChecker.readStorageInfo()
        refreshLibrary()
    }

    private fun refreshLibrary() {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val vids = MediaStoreHelper.queryVideos(app)
            _videos.value = vids
            _photos.value = MediaStoreHelper.queryPhotos(app)
            _audioItems.value = MediaStoreHelper.queryAudio(app)
            if (_editorTarget.value == null && vids.isNotEmpty()) {
                _editorTarget.value = vids.first()
            }
        }
    }
}
