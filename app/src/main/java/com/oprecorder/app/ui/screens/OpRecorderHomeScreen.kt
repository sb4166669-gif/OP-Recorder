package com.oprecorder.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.oprecorder.app.model.AudioLevels
import com.oprecorder.app.model.CapabilityReport
import com.oprecorder.app.model.FrameRate
import com.oprecorder.app.model.HomeTab
import com.oprecorder.app.model.MediaItem
import com.oprecorder.app.model.OrientationMode
import com.oprecorder.app.model.RecordingConfig
import com.oprecorder.app.model.RecordingPhase
import com.oprecorder.app.model.RecordingResolution
import com.oprecorder.app.model.SoundSource
import com.oprecorder.app.model.StorageInfo
import com.oprecorder.app.ui.theme.CrimsonBright
import com.oprecorder.app.ui.theme.CrimsonContainer
import com.oprecorder.app.ui.theme.CrimsonPrimary
import com.oprecorder.app.ui.theme.GraphiteElevated
import com.oprecorder.app.ui.theme.GraphiteSurface
import com.oprecorder.app.ui.theme.HairlineBorder
import com.oprecorder.app.ui.theme.ObsidianBg
import com.oprecorder.app.ui.theme.TextMuted
import com.oprecorder.app.ui.theme.TextPrimary
import com.oprecorder.app.ui.theme.TextSecondary
import com.oprecorder.app.util.MediaStoreHelper

@Composable
fun OpRecorderHomeScreen(
    config: RecordingConfig,
    capability: CapabilityReport,
    storage: StorageInfo,
    phase: RecordingPhase,
    audioLevels: AudioLevels,
    videos: List<MediaItem>,
    photos: List<MediaItem>,
    audioItems: List<MediaItem>,
    editorTarget: MediaItem?,
    editorBusy: Boolean,
    editorProgress: Float,
    editorMessage: String?,
    hasOverlayPermission: Boolean,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onPauseResume: () -> Unit,
    onPlayItem: (MediaItem) -> Unit,
    onShareItem: (MediaItem) -> Unit,
    onRenameItem: (MediaItem, String) -> Unit,
    onDeleteItem: (MediaItem) -> Unit,
    onSelectForEdit: (MediaItem) -> Unit,
    onTrimVideo: (MediaItem, Long, Long) -> Unit,
    onCompressVideo: (MediaItem, Int) -> Unit,
    onClearEditorMessage: () -> Unit,
    onSelectSoundSource: (SoundSource) -> Unit,
    onInternalVolumeChange: (Int) -> Unit,
    onMicVolumeChange: (Int) -> Unit,
    onSelectAudioBitrate: (Int) -> Unit,
    onSelectResolution: (RecordingResolution) -> Unit,
    onSelectFrameRate: (FrameRate) -> Unit,
    onSelectOrientation: (OrientationMode) -> Unit,
    onSelectVideoBitrate: (Int) -> Unit,
    onSelectMaxDuration: (Int) -> Unit,
    onSelectCountdown: (Int) -> Unit,
    onToggleFloatingControls: (Boolean) -> Unit,
    onFloatingSizeChange: (Int) -> Unit,
    onFloatingOpacityChange: (Float) -> Unit,
    onResetFloatingPosition: () -> Unit,
    onDefaultBrushColor: (Int) -> Unit,
    onDefaultBrushSize: (Float) -> Unit,
    onToggleTouchIndicators: (Boolean) -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onOpenBrush: () -> Unit,
    onDismissBanner: () -> Unit
) {
    var activeTab by rememberSaveable { mutableStateOf(HomeTab.COLLECTION) }
    var showSoundSourcePage by rememberSaveable { mutableStateOf(false) }

    val isRecording = phase is RecordingPhase.Recording
    val isPaused = (phase as? RecordingPhase.Recording)?.isPaused == true

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .safeDrawingPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("OP Recorder", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "${config.resolution.label} · ${config.frameRate.label} · Local Device",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            // Three Top Navigation Tabs: Collection | Edit | Settings
            if (!showSoundSourcePage) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(GraphiteSurface)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HomeTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) CrimsonPrimary else GraphiteSurface)
                                .clickable { activeTab = tab },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    color = if (selected) TextPrimary else TextSecondary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }
                }
            }

            if (phase is RecordingPhase.Error) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CrimsonContainer,
                    border = BorderStroke(1.dp, CrimsonPrimary.copy(alpha = 0.6f)),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(phase.message, style = MaterialTheme.typography.bodySmall.copy(color = TextPrimary), modifier = Modifier.weight(1f))
                        TextButton(onClick = onDismissBanner) { Text("OK", color = CrimsonBright) }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Active Route or Tab Content
            Box(modifier = Modifier.weight(1f)) {
                if (showSoundSourcePage) {
                    SoundSourceScreen(
                        config = config,
                        audioLevels = audioLevels,
                        isRecording = isRecording,
                        onSelectSoundSource = onSelectSoundSource,
                        onInternalVolumeChange = onInternalVolumeChange,
                        onMicVolumeChange = onMicVolumeChange,
                        onSelectAudioBitrate = onSelectAudioBitrate,
                        onBack = { showSoundSourcePage = false }
                    )
                } else {
                    when (activeTab) {
                        HomeTab.COLLECTION -> CollectionTab(
                            videos = videos,
                            photos = photos,
                            audioItems = audioItems,
                            onPlay = onPlayItem,
                            onShare = onShareItem,
                            onRename = onRenameItem,
                            onDelete = onDeleteItem,
                            onTrim = { item ->
                                onSelectForEdit(item)
                                activeTab = HomeTab.EDIT
                            },
                            onCompress = { item ->
                                onSelectForEdit(item)
                                activeTab = HomeTab.EDIT
                            }
                        )

                        HomeTab.EDIT -> EditTab(
                            videos = videos,
                            selectedVideo = editorTarget,
                            busy = editorBusy,
                            progress = editorProgress,
                            statusMessage = editorMessage,
                            onSelectVideo = onSelectForEdit,
                            onTrim = onTrimVideo,
                            onCompress = onCompressVideo,
                            onDismissMessage = onClearEditorMessage
                        )

                        HomeTab.SETTINGS -> SettingsTab(
                            config = config,
                            capability = capability,
                            storage = storage,
                            hasOverlayPermission = hasOverlayPermission,
                            onOpenSoundSource = { showSoundSourcePage = true },
                            onSelectAudioBitrate = onSelectAudioBitrate,
                            onSelectResolution = onSelectResolution,
                            onSelectFrameRate = onSelectFrameRate,
                            onSelectOrientation = onSelectOrientation,
                            onSelectVideoBitrate = onSelectVideoBitrate,
                            onSelectMaxDuration = onSelectMaxDuration,
                            onSelectCountdown = onSelectCountdown,
                            onToggleFloatingControls = onToggleFloatingControls,
                            onFloatingSizeChange = onFloatingSizeChange,
                            onFloatingOpacityChange = onFloatingOpacityChange,
                            onResetFloatingPosition = onResetFloatingPosition,
                            onDefaultBrushColor = onDefaultBrushColor,
                            onDefaultBrushSize = onDefaultBrushSize,
                            onToggleTouchIndicators = onToggleTouchIndicators,
                            onOpenDeveloperOptions = onOpenDeveloperOptions,
                            onOpenBrush = onOpenBrush
                        )
                    }
                }
            }
        }

        // Bottom Floating Record Action Bar
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            shape = RoundedCornerShape(18.dp),
            color = GraphiteElevated,
            border = BorderStroke(1.dp, if (isRecording) CrimsonPrimary else HairlineBorder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (phase) {
                            is RecordingPhase.Recording -> if (phase.isPaused) "Paused" else "Recording"
                            is RecordingPhase.Countdown -> "Starting in ${phase.secondsRemaining}s"
                            else -> "Ready"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(color = if (isRecording) CrimsonBright else TextSecondary)
                    )
                    Text(
                        text = if (isRecording) {
                            val elapsed = MediaStoreHelper.formatDuration((phase as RecordingPhase.Recording).elapsedSeconds)
                            if (config.maxDurationMinutes > 0) {
                                "$elapsed / ${formatMaxDurationLabel(config.maxDurationMinutes)}"
                            } else elapsed
                        } else {
                            val cap = if (config.maxDurationMinutes > 0) " · ${formatMaxDurationLabel(config.maxDurationMinutes)}" else ""
                            "${config.resolution.label} · ${config.frameRate.label}$cap"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum")
                    )
                }

                if (isRecording) {
                    IconButton(onClick = onPauseResume) {
                        Icon(
                            imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = if (isPaused) "Resume" else "Pause",
                            tint = TextPrimary
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }

                Button(
                    onClick = if (isRecording || phase is RecordingPhase.Countdown) onStopRecording else onStartRecording,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRecording) CrimsonContainer else CrimsonPrimary
                    ),
                    border = if (isRecording) BorderStroke(1.dp, CrimsonPrimary) else null
                ) {
                    Icon(
                        imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (isRecording) CrimsonBright else TextPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isRecording) "Stop" else "Record")
                }
            }
        }
    }
}
