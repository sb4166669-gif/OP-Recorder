package com.oprecorder.app.util

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import com.oprecorder.app.model.CollectionCategory
import com.oprecorder.app.model.MediaItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MediaStoreHelper {
    private const val SUBFOLDER = "OPRecorder"
    val RELATIVE_MOVIES_PATH: String = "${Environment.DIRECTORY_MOVIES}/$SUBFOLDER"
    val RELATIVE_PICTURES_PATH: String = "${Environment.DIRECTORY_PICTURES}/$SUBFOLDER"

    data class PendingMedia(val uri: Uri, val displayName: String)

    fun createPendingVideoEntry(context: Context, prefix: String = "OPRecorder"): PendingMedia? {
        val name = "${prefix}_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, RELATIVE_MOVIES_PATH)
            put(MediaStore.Video.Media.IS_PENDING, 1)
            put(MediaStore.Video.Media.DATE_ADDED, System.currentTimeMillis() / 1000)
        }
        val uri = context.contentResolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: return null
        return PendingMedia(uri, name)
    }

    fun finalizeVideoEntry(context: Context, uri: Uri, durationMs: Long) {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.IS_PENDING, 0)
            put(MediaStore.Video.Media.DATE_MODIFIED, System.currentTimeMillis() / 1000)
            if (durationMs > 0) put(MediaStore.Video.Media.DURATION, durationMs)
        }
        runCatching { context.contentResolver.update(uri, values, null, null) }
    }

    fun saveScreenshot(context: Context, bitmap: Bitmap): PendingMedia? {
        val name = "OPRecShot_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, RELATIVE_PICTURES_PATH)
            put(MediaStore.Images.Media.IS_PENDING, 1)
            put(MediaStore.Images.Media.DATE_ADDED, System.currentTimeMillis() / 1000)
        }
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = context.contentResolver.insert(collection, values) ?: return null
        val ok = runCatching { context.contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } ?: false }.getOrDefault(false)
        if (!ok) { deletePendingEntry(context, uri); return null }
        runCatching { context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null) }
        return PendingMedia(uri, name)
    }

    fun deletePendingEntry(context: Context, uri: Uri?) { if (uri != null) runCatching { context.contentResolver.delete(uri, null, null) } }
    fun renameMediaItem(context: Context, uri: Uri, newName: String): Boolean =
        newName.trim().takeIf { it.isNotEmpty() }?.let { n ->
            runCatching { context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, n) }, null, null) > 0 }.getOrDefault(false)
        } ?: false
    fun deleteMediaItem(context: Context, uri: Uri): Boolean = runCatching { context.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)
    fun loadThumbnail(context: Context, uri: Uri): Bitmap? = runCatching { context.contentResolver.loadThumbnail(uri, Size(240, 144), null) }.getOrNull()

    fun queryVideos(context: Context) = query(context, MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), CollectionCategory.VIDEOS)
    fun queryPhotos(context: Context) = query(context, MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), CollectionCategory.PHOTOS)
    fun queryAudio(context: Context) = query(context, MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), CollectionCategory.AUDIO)

    private fun query(context: Context, collection: Uri, category: CollectionCategory): List<MediaItem> {
        val cols = arrayOf(
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DURATION, MediaStore.MediaColumns.WIDTH, MediaStore.MediaColumns.HEIGHT
        )
        val out = mutableListOf<MediaItem>()
        runCatching {
            context.contentResolver.query(
                collection, cols,
                "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.IS_PENDING} = 0",
                arrayOf("%$SUBFOLDER%"),
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { c ->
                val idC = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nmC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val mmC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val ptC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                val szC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dtC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val drC = c.getColumnIndex(MediaStore.MediaColumns.DURATION)
                val wC = c.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                val hC = c.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                while (c.moveToNext() && out.size < 60) {
                    val id = c.getLong(idC)
                    out += MediaItem(
                        id, ContentUris.withAppendedId(collection, id), category,
                        c.getString(nmC) ?: "Clip", c.getString(mmC) ?: "", c.getString(ptC) ?: "",
                        if (drC >= 0) c.getLong(drC) else 0L, c.getLong(szC),
                        if (wC >= 0) c.getInt(wC) else 0, if (hC >= 0) c.getInt(hC) else 0, c.getLong(dtC)
                    )
                }
            }
        }
        return out
    }

    fun formatDuration(seconds: Long): String {
        val h = seconds / 3600; val m = (seconds % 3600) / 60; val s = seconds % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%02d:%02d", m, s)
    }
    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) String.format(Locale.US, "%.2f GB", mb / 1024.0) else String.format(Locale.US, "%.1f MB", mb)
    }
    fun formatDate(epochSec: Long): String =
        if (epochSec <= 0L) "Just now" else SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(epochSec * 1000L))
}
