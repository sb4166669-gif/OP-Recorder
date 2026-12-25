package com.oprecorder.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.oprecorder.app.model.AudioLevels
import com.oprecorder.app.model.RecordingConfig
import com.oprecorder.app.model.SoundSource
import com.oprecorder.app.ui.theme.CrimsonBright
import com.oprecorder.app.ui.theme.CrimsonContainer
import com.oprecorder.app.ui.theme.CrimsonPrimary
import com.oprecorder.app.ui.theme.GraphiteElevated
import com.oprecorder.app.ui.theme.GraphiteSurface
import com.oprecorder.app.ui.theme.HairlineBorder
import com.oprecorder.app.ui.theme.ObsidianBg
import com.oprecorder.app.ui.theme.SuccessGreen
import com.oprecorder.app.ui.theme.TextMuted
import com.oprecorder.app.ui.theme.TextPrimary
import com.oprecorder.app.ui.theme.TextSecondary
import com.oprecorder.app.ui.theme.WarningAmber
import com.oprecorder.app.ui.theme.WarningContainer
import kotlin.math.roundToInt

@Composable
fun SoundSourceScreen(
    config: RecordingConfig,
    audioLevels: AudioLevels,
    isRecording: Boolean,
    onSelectSoundSource: (SoundSource) -> Unit,
    onInternalVolumeChange: (Int) -> Unit,
    onMicVolumeChange: (Int) -> Unit,
    onSelectAudioBitrate: (Int) -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header with Back Arrow
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(GraphiteSurface)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to Settings",
                    tint = TextPrimary
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text("Sound Source", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Capture mode, 0–200% gain & live clipping protection",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // 4 Selectable Modes with Distinct Icons
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SoundSource.entries.forEach { mode ->
                val selected = config.soundSource == mode
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSelectSoundSource(mode) },
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) CrimsonContainer else GraphiteSurface,
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) CrimsonPrimary else HairlineBorder
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SoundSourceIconBadge(mode = mode, selected = selected)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(mode.label, style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary))
                            Text(
                                mode.subtitle,
                                style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (selected) CrimsonPrimary else TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Live Audio Level Meters + Soft-Knee Limiter Indicator
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = GraphiteSurface,
            border = BorderStroke(1.dp, if (audioLevels.limiterActive) WarningAmber.copy(alpha = 0.7f) else HairlineBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Live Audio Level Meters", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (isRecording) "Streaming real-time RMS from AudioMixProcessor" else "Active during recording · soft-knee tanh limiter armed",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                LiveLevelMeterRow(
                    label = "Internal Audio",
                    rms = if (config.soundSource.usesInternalAudio) audioLevels.internalRms else 0f,
                    enabled = config.soundSource.usesInternalAudio,
                    gainPercent = config.internalVolumePercent
                )
                LiveLevelMeterRow(
                    label = "Microphone",
                    rms = if (config.soundSource.usesMicrophone) audioLevels.micRms else 0f,
                    enabled = config.soundSource.usesMicrophone,
                    gainPercent = config.micVolumePercent
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (audioLevels.limiterActive) WarningContainer else ObsidianBg,
                    border = BorderStroke(1.dp, if (audioLevels.limiterActive) WarningAmber.copy(alpha = 0.5f) else HairlineBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = if (audioLevels.limiterActive) WarningAmber else SuccessGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (audioLevels.limiterActive) {
                                "Clipping protection engaging soft-knee limiter"
                            } else {
                                "Clipping protection active (tanh knee at 78% headroom)"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = if (audioLevels.limiterActive) WarningAmber else TextSecondary
                            )
                        )
                    }
                }
            }
        }

        // Separate 0–200% Gain Sliders
        Surface(shape = RoundedCornerShape(16.dp), color = GraphiteSurface, border = BorderStroke(1.dp, HairlineBorder)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Volume & Gain (0%–200%)", style = MaterialTheme.typography.titleMedium)
                GainSliderRow(
                    label = "Internal Audio Gain",
                    percent = config.internalVolumePercent,
                    enabled = config.soundSource.usesInternalAudio,
                    onChange = onInternalVolumeChange
                )
                GainSliderRow(
                    label = "Microphone Gain",
                    percent = config.micVolumePercent,
                    enabled = config.soundSource.usesMicrophone,
                    onChange = onMicVolumeChange
                )
                Text(
                    "Values above 100% apply digital boost inside float headroom before limiting to 16-bit PCM.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // Audio Bitrate Presets (64, 128, 192, 256 kbps)
        Surface(shape = RoundedCornerShape(16.dp), color = GraphiteSurface, border = BorderStroke(1.dp, HairlineBorder)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Audio Bitrate (AAC 48 kHz)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${config.audioBitrateKbps} kbps",
                        style = MaterialTheme.typography.bodySmall.copy(color = CrimsonPrimary, fontFeatureSettings = "tnum")
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecordingConfig.AUDIO_BITRATE_PRESETS.forEach { kbps ->
                        val active = config.audioBitrateKbps == kbps
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) CrimsonPrimary else ObsidianBg)
                                .clickable { onSelectAudioBitrate(kbps) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$kbps",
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

        Spacer(modifier = Modifier.height(104.dp))
    }
}

@Composable
fun SoundSourceIconBadge(mode: SoundSource, selected: Boolean) {
    val iconTint = if (selected) TextPrimary else TextSecondary
    val accentTint = if (selected) CrimsonBright else CrimsonPrimary
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) CrimsonPrimary.copy(alpha = 0.22f) else GraphiteElevated),
        contentAlignment = Alignment.Center
    ) {
        when (mode) {
            SoundSource.MIC_ONLY -> {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = "Microphone only",
                    tint = iconTint,
                    modifier = Modifier.size(22.dp)
                )
            }
            SoundSource.INTERNAL_ONLY -> {
                // Smartphone + audio waveform icon
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Smartphone,
                        contentDescription = "Device audio",
                        tint = iconTint,
                        modifier = Modifier.size(18.dp)
                    )
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = accentTint,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            SoundSource.INTERNAL_AND_MIC -> {
                // Combined device + microphone icon
                Box(modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Smartphone,
                        contentDescription = "Internal audio and microphone",
                        tint = iconTint,
                        modifier = Modifier
                            .size(20.dp)
                            .align(Alignment.CenterStart)
                    )
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(if (selected) CrimsonContainer else ObsidianBg)
                            .align(Alignment.BottomEnd),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = accentTint,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
            SoundSource.MUTE -> {
                Icon(
                    imageVector = Icons.Rounded.MicOff,
                    contentDescription = "Muted",
                    tint = if (selected) CrimsonBright else TextMuted,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun LiveLevelMeterRow(
    label: String,
    rms: Float,
    enabled: Boolean,
    gainPercent: Int
) {
    val target = rms.coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 80),
        label = "audioLevel"
    )
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = if (enabled) TextPrimary else TextMuted,
                    fontWeight = FontWeight.Medium
                )
            )
            Text(
                text = if (!enabled) "Muted" else "${(animated * 100).roundToInt()}% · Gain $gainPercent%",
                style = MaterialTheme.typography.bodySmall.copy(
                    color = when {
                        !enabled -> TextMuted
                        animated > 0.85f -> WarningAmber
                        else -> TextSecondary
                    },
                    fontFeatureSettings = "tnum"
                )
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(ObsidianBg)
        ) {
            if (enabled && animated > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animated)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = if (animated > 0.82f) {
                                    listOf(SuccessGreen, WarningAmber, CrimsonBright)
                                } else {
                                    listOf(SuccessGreen, CrimsonPrimary)
                                }
                            )
                        )
                )
            }
        }
    }
}

@Composable
private fun GainSliderRow(label: String, percent: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium.copy(color = if (enabled) TextPrimary else TextMuted))
            Text(
                text = if (!enabled) "Inactive" else if (percent > 100) "$percent% (Boost)" else "$percent%",
                style = MaterialTheme.typography.bodySmall.copy(
                    color = when { !enabled -> TextMuted; percent > 100 -> WarningAmber; else -> CrimsonPrimary },
                    fontFeatureSettings = "tnum"
                )
            )
        }
        Slider(
            value = percent.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            enabled = enabled,
            valueRange = 0f..200f,
            colors = SliderDefaults.colors(
                thumbColor = TextPrimary,
                activeTrackColor = if (percent > 100) WarningAmber else CrimsonPrimary,
                inactiveTrackColor = ObsidianBg
            )
        )
    }
}
