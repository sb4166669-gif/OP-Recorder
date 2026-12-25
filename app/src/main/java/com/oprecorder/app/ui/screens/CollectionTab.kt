package com.oprecorder.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.oprecorder.app.model.CollectionCategory
import com.oprecorder.app.model.MediaItem
import com.oprecorder.app.ui.theme.CrimsonBright
import com.oprecorder.app.ui.theme.CrimsonPrimary
import com.oprecorder.app.ui.theme.GraphiteElevated
import com.oprecorder.app.ui.theme.GraphiteSurface
import com.oprecorder.app.ui.theme.HairlineBorder
import com.oprecorder.app.ui.theme.ObsidianBg
import com.oprecorder.app.ui.theme.TextPrimary
import com.oprecorder.app.ui.theme.TextSecondary
import com.oprecorder.app.util.MediaStoreHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun CollectionTab(
    videos: List<MediaItem>,
    photos: List<MediaItem>,
    audioItems: List<MediaItem>,
    onPlay: (MediaItem) -> Unit,
    onShare: (MediaItem) -> Unit,
    onRename: (MediaItem, String) -> Unit,
    onDelete: (MediaItem) -> Unit,
    onTrim: (MediaItem) -> Unit,
    onCompress: (MediaItem) -> Unit
) {
    var category by remember { mutableStateOf(CollectionCategory.VIDEOS) }
    var renameTarget by remember { mutableStateOf<MediaItem?>(null) }
    var deleteTarget by remember { mutableStateOf<MediaItem?>(null) }
    var infoTarget by remember { mutableStateOf<MediaItem?>(null) }

    val activeList = when (category) {
        CollectionCategory.VIDEOS -> videos
        CollectionCategory.PHOTOS -> photos
        CollectionCategory.AUDIO -> audioItems
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Sub-category segmented bar: Videos / Photos / Audio
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(GraphiteSurface)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CollectionCategory.entries.forEach { cat ->
                val active = category == cat
                val count = when (cat) {
                    CollectionCategory.VIDEOS -> videos.size
                    CollectionCategory.PHOTOS -> photos.size
                    CollectionCategory.AUDIO -> audioItems.size
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (active) CrimsonPrimary else GraphiteSurface)
                        .clickable { category = cat },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${cat.label} ($count)",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = if (active) TextPrimary else TextSecondary,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
            }
        }

        if (activeList.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = GraphiteSurface,
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = when (category) {
                            CollectionCategory.VIDEOS -> "No recorded videos yet"
                            CollectionCategory.PHOTOS -> "No screenshots yet"
                            CollectionCategory.AUDIO -> "No audio clips yet"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = when (category) {
                            CollectionCategory.VIDEOS -> "Tap Record below to save MP4 clips into Movies/OPRecorder."
                            CollectionCategory.PHOTOS -> "Use the Screenshot button on the floating bubble while recording."
                            CollectionCategory.AUDIO -> "Saved audio files in Music/OPRecorder appear here automatically."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(activeList, key = { "${it.category.name}_${it.id}" }) { item ->
                    MediaLibraryRow(
                        item = item,
                        onPlay = { onPlay(item) },
                        onShare = { onShare(item) },
                        onRename = { renameTarget = item },
                        onDelete = { deleteTarget = item },
                        onTrim = { onTrim(item) },
                        onCompress = { onCompress(item) },
                        onInfo = { infoTarget = item }
                    )
                }
                item { Spacer(modifier = Modifier.height(100.dp)) }
            }
        }
    }

    // Rename Dialog
    renameTarget?.let { item ->
        var text by remember(item.id) { mutableStateOf(item.displayName) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = GraphiteSurface,
            title = { Text("Rename file", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text("Filename") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRename(item, text)
                    renameTarget = null
                }) { Text("Save", color = CrimsonPrimary) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel", color = TextSecondary) }
            }
        )
    }

    // Delete Confirmation Dialog
    deleteTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = GraphiteSurface,
            title = { Text("Delete file?", color = TextPrimary) },
            text = { Text("Permanently remove ${item.displayName} from your device gallery?", color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(item)
                    deleteTarget = null
                }) { Text("Delete", color = CrimsonBright) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel", color = TextSecondary) }
            }
        )
    }

    // File Info Dialog
    infoTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { infoTarget = null },
            containerColor = GraphiteSurface,
            title = { Text("File information", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InfoLine("Name", item.displayName)
                    InfoLine("Folder", item.relativePath.ifBlank { "Gallery" })
                    if (item.width > 0 && item.height > 0) InfoLine("Resolution", "${item.width}×${item.height}")
                    if (item.durationMs > 0) InfoLine("Duration", MediaStoreHelper.formatDuration(item.durationMs / 1000L))
                    InfoLine("Size", MediaStoreHelper.formatFileSize(item.sizeBytes))
                    InfoLine("Recorded", MediaStoreHelper.formatDate(item.dateAddedSec))
                    InfoLine("Format", item.mimeType.ifBlank { "MP4" })
                }
            },
            confirmButton = {
                TextButton(onClick = { infoTarget = null }) { Text("Close", color = CrimsonPrimary) }
            }
        )
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.bodySmall.copy(color = TextPrimary, fontFeatureSettings = "tnum"))
    }
}

@Composable
private fun MediaLibraryRow(
    item: MediaItem,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onTrim: () -> Unit,
    onCompress: () -> Unit,
    onInfo: () -> Unit
) {
    val context = LocalContext.current
    var thumb by remember(item.uri) { mutableStateOf<Bitmap?>(null) }
    var menuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(item.uri) {
        if (item.category != CollectionCategory.AUDIO) {
            thumb = withContext(Dispatchers.IO) { MediaStoreHelper.loadThumbnail(context, item.uri) }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onPlay() },
        shape = RoundedCornerShape(14.dp),
        color = GraphiteSurface,
        border = BorderStroke(1.dp, HairlineBorder)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Thumbnail box
            Box(
                modifier = Modifier
                    .size(width = 92.dp, height = 60.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianBg),
                contentAlignment = Alignment.Center
            ) {
                val bmp = thumb
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = item.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = when (item.category) {
                            CollectionCategory.VIDEOS -> Icons.Rounded.Videocam
                            CollectionCategory.PHOTOS -> Icons.Rounded.Image
                            CollectionCategory.AUDIO -> Icons.Rounded.AudioFile
                        },
                        contentDescription = null,
                        tint = CrimsonPrimary
                    )
                }
                if (item.durationMs > 0) {
                    Text(
                        text = MediaStoreHelper.formatDuration(item.durationMs / 1000L),
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = TextPrimary,
                            fontFeatureSettings = "tnum"
                        ),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(ObsidianBg.copy(alpha = 0.85f))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val dims = if (item.width > 0 && item.height > 0) "${item.width}×${item.height} · " else ""
                Text(
                    text = "$dims${MediaStoreHelper.formatFileSize(item.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = TextSecondary,
                        fontFeatureSettings = "tnum"
                    )
                )
                Text(
                    text = MediaStoreHelper.formatDate(item.dateAddedSec),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "More actions", tint = TextSecondary)
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    modifier = Modifier.background(GraphiteElevated)
                ) {
                    DropdownMenuItem(text = { Text("Play / Open", color = TextPrimary) }, onClick = { menuOpen = false; onPlay() })
                    DropdownMenuItem(text = { Text("Share", color = TextPrimary) }, onClick = { menuOpen = false; onShare() })
                    if (item.category == CollectionCategory.VIDEOS) {
                        DropdownMenuItem(text = { Text("Trim", color = TextPrimary) }, onClick = { menuOpen = false; onTrim() })
                        DropdownMenuItem(text = { Text("Compress", color = TextPrimary) }, onClick = { menuOpen = false; onCompress() })
                    }
                    DropdownMenuItem(text = { Text("Rename", color = TextPrimary) }, onClick = { menuOpen = false; onRename() })
                    DropdownMenuItem(text = { Text("File info", color = TextPrimary) }, onClick = { menuOpen = false; onInfo() })
                    DropdownMenuItem(text = { Text("Delete", color = CrimsonBright) }, onClick = { menuOpen = false; onDelete() })
                }
            }
        }
    }
}
