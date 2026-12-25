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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.oprecorder.app.model.MediaItem
import com.oprecorder.app.ui.theme.CrimsonContainer
import com.oprecorder.app.ui.theme.CrimsonPrimary
import com.oprecorder.app.ui.theme.GraphiteSurface
import com.oprecorder.app.ui.theme.HairlineBorder
import com.oprecorder.app.ui.theme.ObsidianBg
import com.oprecorder.app.ui.theme.SuccessContainer
import com.oprecorder.app.ui.theme.SuccessGreen
import com.oprecorder.app.ui.theme.TextPrimary
import com.oprecorder.app.ui.theme.TextSecondary
import com.oprecorder.app.util.MediaStoreHelper

@Composable
fun EditTab(
    videos: List<MediaItem>,
    selectedVideo: MediaItem?,
    busy: Boolean,
    progress: Float,
    statusMessage: String?,
    onSelectVideo: (MediaItem) -> Unit,
    onTrim: (MediaItem, Long, Long) -> Unit,
    onCompress: (MediaItem, Int) -> Unit,
    onDismissMessage: () -> Unit
) {
    val active = selectedVideo ?: videos.firstOrNull()
    var targetMbps by remember { mutableIntStateOf(6) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (statusMessage != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SuccessContainer,
                border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(statusMessage, style = MaterialTheme.typography.bodySmall.copy(color = TextPrimary), modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismissMessage) { Text("OK", color = SuccessGreen) }
                }
            }
        }

        if (active == null) {
            Surface(shape = RoundedCornerShape(16.dp), color = GraphiteSurface, border = BorderStroke(1.dp, HairlineBorder)) {
                Text(
                    "Record a video first, then pick it here to Trim or Compress into Movies/OPRecorder.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().padding(20.dp)
                )
            }
            return@Column
        }

        // Video picker summary
        Surface(shape = RoundedCornerShape(16.dp), color = GraphiteSurface, border = BorderStroke(1.dp, HairlineBorder)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Selected clip", style = MaterialTheme.typography.bodySmall)
                Text(active.displayName, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${active.width}×${active.height} · ${MediaStoreHelper.formatDuration(active.durationMs / 1000L)} · ${MediaStoreHelper.formatFileSize(active.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
                )
            }
        }

        // Lossless Trim Card
        val maxSec = (active.durationMs / 1000f).coerceAtLeast(2f)
        var range by remember(active.id) { mutableStateOf(0f..maxSec) }
        Surface(shape = RoundedCornerShape(16.dp), color = GraphiteSurface, border = BorderStroke(1.dp, HairlineBorder)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Fast Trim (Lossless)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Keep ${MediaStoreHelper.formatDuration(range.start.toLong())} → ${MediaStoreHelper.formatDuration(range.endInclusive.toLong())}",
                    style = MaterialTheme.typography.bodySmall.copy(color = CrimsonPrimary, fontFeatureSettings = "tnum")
                )
                RangeSlider(
                    value = range,
                    onValueChange = { range = it },
                    valueRange = 0f..maxSec,
                    colors = SliderDefaults.colors(
                        thumbColor = TextPrimary,
                        activeTrackColor = CrimsonPrimary,
                        inactiveTrackColor = ObsidianBg
                    )
                )
                Button(
                    onClick = { onTrim(active, (range.start * 1000).toLong(), (range.endInclusive * 1000).toLong()) },
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Text(if (busy) "Working…" else "Export Trimmed MP4")
                }
            }
        }

        // Compress Card
        Surface(shape = RoundedCornerShape(16.dp), color = GraphiteSurface, border = BorderStroke(1.dp, HairlineBorder)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Compress Video", style = MaterialTheme.typography.titleMedium)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(4 to "Small", 8 to "Balanced", 12 to "Crisp").forEach { (mbps, label) ->
                        val picked = targetMbps == mbps
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (picked) CrimsonContainer else ObsidianBg)
                                .clickable { targetMbps = mbps }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(label, style = MaterialTheme.typography.bodySmall.copy(color = TextPrimary, fontWeight = FontWeight.SemiBold))
                                Text("$mbps Mbps", style = MaterialTheme.typography.bodySmall.copy(color = if (picked) CrimsonPrimary else TextSecondary))
                            }
                        }
                    }
                }
                if (busy && progress > 0f) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = CrimsonPrimary,
                        trackColor = ObsidianBg
                    )
                }
                Button(
                    onClick = { onCompress(active, targetMbps) },
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Text("Save Compressed MP4")
                }
            }
        }

        // Quick clip switcher
        if (videos.size > 1) {
            Text("Switch Clip", style = MaterialTheme.typography.titleMedium)
            videos.take(5).forEach { clip ->
                val picked = clip.id == active.id
                Surface(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onSelectVideo(clip) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (picked) CrimsonContainer else GraphiteSurface,
                    border = BorderStroke(1.dp, if (picked) CrimsonPrimary else HairlineBorder)
                ) {
                    Text(
                        text = clip.displayName,
                        style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(100.dp))
    }
}
