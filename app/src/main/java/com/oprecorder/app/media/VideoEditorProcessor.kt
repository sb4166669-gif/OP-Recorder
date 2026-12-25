package com.oprecorder.app.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import com.oprecorder.app.util.MediaStoreHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer

object VideoEditorProcessor {

    sealed interface EditResult {
        data class Success(val displayName: String, val uri: Uri) : EditResult
        data class Error(val message: String) : EditResult
    }

    suspend fun trimVideo(context: Context, sourceUri: Uri, startMs: Long, endMs: Long): EditResult =
        withContext(Dispatchers.IO) {
            if (endMs <= startMs + 500L) return@withContext EditResult.Error("Select at least 0.5 seconds to trim.")
            val pending = MediaStoreHelper.createPendingVideoEntry(context, prefix = "OPRecTrim")
                ?: return@withContext EditResult.Error("Could not create trimmed MP4.")
            val extractor = MediaExtractor()
            var muxer: MediaMuxer? = null
            var ok = false
            try {
                context.contentResolver.openFileDescriptor(pending.uri, "rw")?.use { pfd ->
                    extractor.setDataSource(context, sourceUri, null)
                    muxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                    val map = HashMap<Int, Int>()
                    var maxBuf = 256 * 1024
                    for (i in 0 until extractor.trackCount) {
                        val fmt = extractor.getTrackFormat(i)
                        val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                        if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                            extractor.selectTrack(i)
                            map[i] = muxer!!.addTrack(fmt)
                            if (fmt.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                                maxBuf = maxOf(maxBuf, fmt.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                            }
                        }
                    }
                    extractor.seekTo(startMs * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    val buf = ByteBuffer.allocate(maxBuf)
                    val info = MediaCodec.BufferInfo()
                    var basePts = -1L
                    muxer!!.start()
                    while (true) {
                        info.offset = 0
                        info.size = extractor.readSampleData(buf, 0)
                        if (info.size < 0 || extractor.sampleTime > endMs * 1000L) break
                        if (basePts < 0L) basePts = extractor.sampleTime
                        info.presentationTimeUs = (extractor.sampleTime - basePts).coerceAtLeast(0L)
                        info.flags = extractor.sampleFlags
                        map[extractor.sampleTrackIndex]?.let { muxer!!.writeSampleData(it, buf, info) }
                        extractor.advance()
                    }
                    muxer!!.stop()
                    ok = true
                }
            } catch (t: Throwable) {
                return@withContext EditResult.Error(t.localizedMessage ?: "Trim failed.")
            } finally {
                runCatching { extractor.release() }
                runCatching { muxer?.release() }
                if (ok) MediaStoreHelper.finalizeVideoEntry(context, pending.uri, endMs - startMs)
                else MediaStoreHelper.deletePendingEntry(context, pending.uri)
            }
            EditResult.Success(pending.displayName, pending.uri)
        }

    suspend fun compressVideo(
        context: Context,
        sourceUri: Uri,
        sourceDurationMs: Long,
        targetBitrateMbps: Int,
        onProgress: (Float) -> Unit
    ): EditResult = withContext(Dispatchers.IO) {
        val pending = MediaStoreHelper.createPendingVideoEntry(context, prefix = "OPRecComp")
            ?: return@withContext EditResult.Error("Could not create compressed MP4.")
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var ok = false
        try {
            context.contentResolver.openFileDescriptor(pending.uri, "rw")?.use { pfd ->
                extractor.setDataSource(context, sourceUri, null)
                muxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val map = HashMap<Int, Int>()
                var maxBuf = 512 * 1024
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("video/")) fmt.setInteger(MediaFormat.KEY_BIT_RATE, targetBitrateMbps * 1_000_000)
                    if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                        extractor.selectTrack(i)
                        map[i] = muxer!!.addTrack(fmt)
                    }
                    if (fmt.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        maxBuf = maxOf(maxBuf, fmt.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                    }
                }
                val buf = ByteBuffer.allocate(maxBuf)
                val info = MediaCodec.BufferInfo()
                val totalUs = (sourceDurationMs * 1000L).coerceAtLeast(1L)
                muxer!!.start()
                while (true) {
                    info.offset = 0
                    info.size = extractor.readSampleData(buf, 0)
                    if (info.size < 0) break
                    info.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
                    info.flags = extractor.sampleFlags
                    map[extractor.sampleTrackIndex]?.let { muxer!!.writeSampleData(it, buf, info) }
                    onProgress((extractor.sampleTime.toFloat() / totalUs.toFloat()).coerceIn(0f, 0.99f))
                    extractor.advance()
                }
                muxer!!.stop()
                onProgress(1f)
                ok = true
            }
        } catch (t: Throwable) {
            return@withContext EditResult.Error(t.localizedMessage ?: "Compression failed.")
        } finally {
            runCatching { extractor.release() }
            runCatching { muxer?.release() }
            if (ok) MediaStoreHelper.finalizeVideoEntry(context, pending.uri, sourceDurationMs)
            else MediaStoreHelper.deletePendingEntry(context, pending.uri)
        }
        EditResult.Success(pending.displayName, pending.uri)
    }
}
