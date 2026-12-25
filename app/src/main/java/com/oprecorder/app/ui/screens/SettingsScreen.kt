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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CropLandscape
import androidx.compose.material.icons.rounded.CropPortrait
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.oprecorder.app.model.CapabilityReport
import com.oprecorder.app.model.FrameRate
import com.oprecorder.app.model.OrientationMode
import com.oprecorder.app.model.RecordingConfig
import com.oprecorder.app.model.RecordingResolution
import com.oprecorder.app.model.StorageInfo
import com.oprecorder.app.ui.theme.CrimsonContainer
import com.oprecorder.app.ui.theme.CrimsonPrimary
import com.oprecorder.app.ui.theme.GraphiteElevated
import com.oprecorder.app.ui.theme.GraphiteSurface
import com.oprecorder.app.ui.theme.HairlineBorder
import com.oprecorder.app.ui.theme.ObsidianBg
import com.oprecorder.app.ui.theme.TextMuted
import com.oprecorder.app.ui.theme.TextPrimary
import com.oprecorder.app.ui.theme.TextSecondary
import com.oprecorder.app.ui.theme.WarningAmber
import com.oprecorder.app.ui.theme.WarningContainer
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SettingsTab(
    config: RecordingConfig,
    capability: CapabilityReport,
    storage: StorageInfo,
    hasOverlayPermission: Boolean,
    onOpenSoundSource: () -> Unit,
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
    onOpenBrush: () -> Unit
) {
    val effectiveMbps = config.effectiveBitrateMbps()
    val freeGb = storage.freeBytes / (1024.0 * 1024.0 * 1024.0)
    val totalGb = (storage.totalBytes / (1024.0 * 1024.0 * 1024.0)).coerceAtLeast(0.1)
    val usedRatio = ((totalGb - freeGb) / totalGb).toFloat().coerceIn(0f, 1f)
    val mbPerMin = config.estimatedMbPerMinute().coerceAtLeast(1.0)
    val estMinutes = ((storage.freeBytes / (1024.0 * 1024.0)) / mbPerMin).toInt().coerceAtLeast(0)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Dedicated Sound Source & Live Meters Navigation Card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable { onOpenSoundSource() },
            shape = RoundedCornerShape(16.dp),
            color = CrimsonContainer,
            border = BorderStroke(1.2.dp, CrimsonPrimary.copy(alpha = 0.7f))
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SoundSourceIconBadge(mode = config.soundSource, selected = true)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Sound Source & Live Meters", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${config.soundSource.label} · Int ${config.internalVolumePercent}% · Mic ${config.micVolumePercent}%",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary, fontFeatureSettings = "tnum")
                    )
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = "Open Sound Source", tint = CrimsonPrimary)
            }
        }

        // Storage Information Card
        Surface(shape = RoundedCornerShape(16.dp), color = GraphiteSurface, border = BorderStroke(1.dp, HairlineBorder)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Storage, contentDescription = null, tint = CrimsonPrimary, modifier = Modifier.size(18.dp))
                        Text("Storage Information", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        String.format(Locale.US, "%.1f GB free", freeGb),
                        style = MaterialTheme.typography.bodySmall.copy(color = CrimsonPrimary, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
                    )
                }
                LinearProgressIndicator(
                    progress = { usedRatio },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = CrimsonPrimary,
                    trackColor = ObsidianBg
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        String.format(Locale.US, "Total %.0f GB", totalGb),
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
                    )
                    Text(
                        text = if (storage.totalBytes > 0L) "~$estMinutes min left at $effectiveMbps Mbps" else "Reading storage…",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
                    )
                }
            }
        }

        // Orientation (Adaptive, Landscape, Portrait)
        Surface(shape = RoundedCornerShape(16.dp), color = GraphiteSurface, border = BorderStroke(1.dp, HairlineBorder)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Orientation", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Adaptive captures the current device orientation when recording starts.",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OrientationMode.entries.forEach { mode ->
                        val active = config.orientationMode == mode
                        val icon = when (mode) {
                            OrientationMode.ADAPTIVE -> Icons.Rounded.ScreenRotation
                            OrientationMode.LANDSCAPE -> Icons.Rounded.CropLandscape
                            OrientationMode.PORTRAIT -> Icons.Rounded.CropPortrait
                        }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectOrientation(mode) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) CrimsonContainer else ObsidianBg,
                            border = BorderStroke(if (active) 1.5.dp else 1.dp, if (active) CrimsonPrimary else HairlineBorder)
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(icon, contentDescription = mode.label, tint = if (active) CrimsonPrimary else TextSecondary, modifier = Modifier.size(20.dp))
                                Text(
                                    mode.label,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = if (active) TextPrimary else TextSecondary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        // Video Quality (Resolution + FPS + Bitrate presets)
        Surface(shape = RoundedCornerShape(16.dp), color = GraphiteSurface, border = BorderStroke(1.dp, HairlineBorder)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Video Resolution & FPS", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${capability.resolvedWidth}×${capability.resolvedHeight}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecordingResolution.entries.forEach { res ->
                        val active = config.resolution == res
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) CrimsonContainer else ObsidianBg)
                                .clickable { onSelectResolution(res) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                res.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    color = if (active) CrimsonPrimary else TextPrimary
                                )
                            )
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrameRate.entries.forEach { fps ->
                        val active = config.frameRate == fps
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) CrimsonPrimary else ObsidianBg)
                                .clickable { onSelectFrameRate(fps) }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                fps.label,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }
                }

                if (!capability.isSupported && capability.warnings.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = WarningContainer,
                        border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(16.dp))
                            Text(capability.warnings.first(), style = MaterialTheme.typography.bodySmall.copy(color = WarningAmber))
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Video Bitrate", style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary))
                    Text(
                        if (config.videoBitratePresetMbps == 0) "Auto ($effectiveMbps Mbps)" else "${config.videoBitratePresetMbps} Mbps",
                        style = MaterialTheme.typography.bodySmall.copy(color = CrimsonPrimary, fontFeatureSettings = "tnum")
                    )
                }

                // Auto, 8, 12, 16, 24, 32 Mbps (2 compact rows of 3)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    RecordingConfig.VIDEO_BITRATE_PRESETS.chunked(3).forEach { rowItems ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rowItems.forEach { mbps ->
                                val active = config.videoBitratePresetMbps == mbps
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (active) CrimsonPrimary else ObsidianBg)
                                        .clickable { onSelectVideoBitrate(mbps) }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        if (mbps == 0) "Auto" else "$mbps Mbps",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = if (active) TextPrimary else TextSecondary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontFeatureSettings = "tnum"
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Audio Bitrate, Max Recording Duration & Countdown (0s default)
        Surface(shape = RoundedCornerShape(16.dp), color = GraphiteSurface, border = BorderStroke(1.dp, HairlineBorder)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Audio Bitrate", style = MaterialTheme.typography.titleMedium)
                    Text("${config.audioBitrateKbps} kbps", style = MaterialTheme.typography.bodySmall.copy(color = CrimsonPrimary, fontFeatureSettings = "tnum"))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RecordingConfig.AUDIO_BITRATE_PRESETS.forEach { kbps ->
                        val active = config.audioBitrateKbps == kbps
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) CrimsonContainer else ObsidianBg)
                                .clickable { onSelectAudioBitrate(kbps) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "$kbps",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = if (active) CrimsonPrimary else TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                )
                            )
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Max Recording Duration", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Up to 5h",
                        style = MaterialTheme.typography.bodySmall.copy(color = CrimsonPrimary, fontFeatureSettings = "tnum")
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    RecordingConfig.MAX_DURATION_OPTIONS.chunked(4).forEach { rowItems ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rowItems.forEach { mins ->
                                val active = config.maxDurationMinutes == mins
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (active) CrimsonPrimary else ObsidianBg)
                                        .clickable { onSelectMaxDuration(mins) }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        formatMaxDurationLabel(mins),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = TextPrimary,
                                            fontFeatureSettings = "tnum"
                                        )
                                    )
                                }
                            }
                            if (rowItems.size < 4) {
                                repeat(4 - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
                            }
                        }
                    }
                }

                Text("Countdown (Default: 0s Instant)", style = MaterialTheme.typography.titleMedium)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RecordingConfig.COUNTDOWN_OPTIONS.forEach { sec ->
                        val active = config.countdownSeconds == sec
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) CrimsonPrimary else ObsidianBg)
                                .clickable { onSelectCountdown(sec) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (sec == 0) "0s" else "${sec}s",
                                style = MaterialTheme.typography.bodySmall.copy(color = TextPrimary, fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
            }
        }

        // Floating Button Appearance & Position (with 2s auto-dim note)
        Surface(shape = RoundedCornerShape(16.dp), color = GraphiteSurface, border = BorderStroke(1.dp, HairlineBorder)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Floating Recording Button", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (hasOverlayPermission) "Auto-dims after 2s idle · Restores on tap or drag" else "Requires Draw Over Other Apps permission",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = config.floatingControlsEnabled,
                        onCheckedChange = onToggleFloatingControls,
                        colors = SwitchDefaults.colors(checkedTrackColor = CrimsonPrimary, checkedThumbColor = TextPrimary)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Button Size", style = MaterialTheme.typography.bodySmall)
                    Text("${config.floatingSizeDp} dp", style = MaterialTheme.typography.bodySmall.copy(color = CrimsonPrimary, fontFeatureSettings = "tnum"))
                }
                Slider(
                    value = config.floatingSizeDp.toFloat(),
                    onValueChange = { onFloatingSizeChange(it.roundToInt()) },
                    valueRange = 44f..72f,
                    colors = SliderDefaults.colors(thumbColor = TextPrimary, activeTrackColor = CrimsonPrimary, inactiveTrackColor = ObsidianBg)
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Active Opacity", style = MaterialTheme.typography.bodySmall)
                    Text("${(config.floatingOpacity * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall.copy(color = CrimsonPrimary, fontFeatureSettings = "tnum"))
                }
                Slider(
                    value = config.floatingOpacity,
                    onValueChange = onFloatingOpacityChange,
                    valueRange = 0.35f..1.0f,
                    colors = SliderDefaults.colors(thumbColor = TextPrimary, activeTrackColor = CrimsonPrimary, inactiveTrackColor = ObsidianBg)
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Saved position: (${config.floatingPosX}, ${config.floatingPosY})", style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
                    TextButton(onClick = onResetFloatingPosition) { Text("Reset", color = CrimsonPrimary) }
                }
            }
        }

        // Brush Tool Defaults
        Surface(shape = RoundedCornerShape(16.dp), color = GraphiteSurface, border = BorderStroke(1.dp, HairlineBorder)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Brush Settings", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(0xFFE11D48, 0xFFFFFFFF, 0xFFF59E0B, 0xFF38BDF8, 0xFF22C55E, 0xFF111115).forEach { hex ->
                        val cInt = hex.toInt()
                        val selected = config.defaultBrushColor == cInt
                        Surface(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .clickable { onDefaultBrushColor(cInt) },
                            shape = CircleShape,
                            color = Color(hex),
                            border = BorderStroke(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) TextPrimary else HairlineBorder
                            )
                        ) {}
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Fine" to 8f, "Medium" to 16f, "Thick" to 28f).forEach { (label, px) ->
                        val active = config.defaultBrushSizePx == px
                        Box(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                .background(if (active) CrimsonPrimary else GraphiteElevated)
                                .clickable { onDefaultBrushSize(px) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, style = MaterialTheme.typography.bodySmall.copy(color = TextPrimary))
                        }
                    }
                }
                TextButton(onClick = onOpenBrush) {
                    Icon(Icons.Rounded.Brush, contentDescription = null, tint = CrimsonPrimary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        "Launch Brush Overlay",
                        color = CrimsonPrimary
                    )
                }
            }
        }

        // Touch Indicators
        Surface(shape = RoundedCornerShape(16.dp), color = GraphiteSurface, border = BorderStroke(1.dp, HairlineBorder)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Touch Indicators", style = MaterialTheme.typography.titleMedium)
                        Text("Enable Show taps in Developer Options for system-wide dots.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = config.showTouchIndicators,
                        onCheckedChange = onToggleTouchIndicators,
                        colors = SwitchDefaults.colors(checkedTrackColor = CrimsonPrimary, checkedThumbColor = TextPrimary)
                    )
                }
                TextButton(onClick = onOpenDeveloperOptions) {
                    Text("Open Developer Options", color = CrimsonPrimary)
                }
            }
        }

        Spacer(modifier = Modifier.height(104.dp))
    }
}

fun formatMaxDurationLabel(minutes: Int): String = when {
    minutes <= 0 -> "Off"
    minutes >= 60 -> "${minutes / 60}h"
    else -> "${minutes}m"
}
