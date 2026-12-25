package com.oprecorder.app.media

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.ImageReader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.view.Surface
import com.oprecorder.app.model.AudioLevels
import com.oprecorder.app.model.RecordingConfig
import com.oprecorder.app.model.RecordingSessionBus
import com.oprecorder.app.model.SoundSource
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.min

class HardwareScreenEncoder(
    private val context: Context,
    private val mediaProjection: MediaProjection,
    private val outputPfd: ParcelFileDescriptor,
    private val videoWidth: Int,
    private val videoHeight: Int,
    private val densityDpi: Int,
    private val videoBitrateBps: Int,
    private val config: RecordingConfig,
    private val onError: (String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)
    private val pausedAtNs = AtomicLong(0L)
    private val totalPausedNs = AtomicLong(0L)
    private val muxerLock = Any()

    private var videoCodec: MediaCodec? = null
    private var audioCodec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var muxer: MediaMuxer? = null

    private var internalAudioRecord: AudioRecord? = null
    private var micAudioRecord: AudioRecord? = null

    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    private var muxerStarted = false

    private val expectsAudio = config.soundSource != SoundSource.MUTE
    private val sampleRate = 48_000
    private val channelCount = 2
    private val audioBitrate = config.audioBitrateKbps * 1000

    private var startTimeNs = 0L
    private var videoDrainThread: Thread? = null
    private var audioThread: Thread? = null

    @Volatile
    private var hasAudioTrackActive = false

    fun start() {
        if (!running.compareAndSet(false, true)) return
        try {
            muxer = MediaMuxer(outputPfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            configureVideoEncoder()
            if (expectsAudio) {
                hasAudioTrackActive = configureAudioCaptureAndEncoder()
            }

            virtualDisplay = mediaProjection.createVirtualDisplay(
                "OPRecSurface",
                videoWidth,
                videoHeight,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                inputSurface,
                null,
                null
            )

            startTimeNs = System.nanoTime()
            videoDrainThread = Thread(::drainVideoLoop, "OPRec-Video").apply {
                priority = Thread.MAX_PRIORITY - 1
                start()
            }
            if (hasAudioTrackActive) {
                audioThread = Thread(::pumpAudioLoop, "OPRec-Audio").apply {
                    priority = Thread.MAX_PRIORITY - 1
                    start()
                }
            }
        } catch (t: Throwable) {
            running.set(false)
            releaseQuietly()
            throw t
        }
    }

    fun pause() {
        if (running.get() && paused.compareAndSet(false, true)) {
            pausedAtNs.set(System.nanoTime())
            RecordingSessionBus.updateAudioLevels(AudioLevels())
        }
    }

    fun resume() {
        if (running.get() && paused.compareAndSet(true, false)) {
            totalPausedNs.addAndGet((System.nanoTime() - pausedAtNs.get()).coerceAtLeast(0L))
            pausedAtNs.set(0L)
        }
    }

    fun captureScreenshot(captureWidth: Int, captureHeight: Int, onBitmapReady: (Bitmap?) -> Unit) {
        val mainHandler = Handler(Looper.getMainLooper())
        val imageReader = runCatching {
            ImageReader.newInstance(captureWidth, captureHeight, PixelFormat.RGBA_8888, 2)
        }.getOrNull() ?: run {
            onBitmapReady(null)
            return
        }

        val delivered = AtomicBoolean(false)
        var snapshotDisplay: VirtualDisplay? = null
        val cleanup = {
            runCatching { snapshotDisplay?.release() }
            runCatching { imageReader.close() }
        }

        imageReader.setOnImageAvailableListener({ reader ->
            if (!delivered.compareAndSet(false, true)) return@setOnImageAvailableListener
            val bmp = runCatching {
                val image = reader.acquireLatestImage() ?: return@runCatching null
                try {
                    val plane = image.planes[0]
                    val rowPadding = plane.rowStride - plane.pixelStride * captureWidth
                    val padded = Bitmap.createBitmap(captureWidth + rowPadding / plane.pixelStride, captureHeight, Bitmap.Config.ARGB_8888)
                    padded.copyPixelsFromBuffer(plane.buffer)
                    val cropped = Bitmap.createBitmap(padded, 0, 0, captureWidth, captureHeight)
                    if (cropped !== padded) padded.recycle()
                    cropped
                } finally {
                    image.close()
                }
            }.getOrNull()
            cleanup()
            onBitmapReady(bmp)
        }, mainHandler)

        snapshotDisplay = runCatching {
            mediaProjection.createVirtualDisplay(
                "OPRecSnapshot", captureWidth, captureHeight, densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, imageReader.surface, null, mainHandler
            )
        }.getOrNull()

        if (snapshotDisplay == null && delivered.compareAndSet(false, true)) {
            cleanup()
            onBitmapReady(null)
            return
        }
        mainHandler.postDelayed({
            if (delivered.compareAndSet(false, true)) {
                cleanup()
                onBitmapReady(null)
            }
        }, 1800L)
    }

    private fun activeElapsedNs(): Long {
        val offset = if (paused.get()) {
            totalPausedNs.get() + (System.nanoTime() - pausedAtNs.get()).coerceAtLeast(0L)
        } else totalPausedNs.get()
        return (System.nanoTime() - startTimeNs - offset).coerceAtLeast(0L)
    }

    private fun configureVideoEncoder() {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, videoWidth, videoHeight).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, videoBitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, config.frameRate.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setInteger(MediaFormat.KEY_LATENCY, 0)
            setInteger(MediaFormat.KEY_PRIORITY, 0)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        inputSurface = codec.createInputSurface()
        codec.start()
        videoCodec = codec
    }

    @SuppressLint("MissingPermission")
    private fun configureAudioCaptureAndEncoder(): Boolean {
        val channelMask = AudioFormat.CHANNEL_IN_STEREO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelMask, encoding).coerceAtLeast(sampleRate / 10)
        val bufferSize = max(minBuf * 2, 8192)

        if (config.soundSource.usesInternalAudio && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val captureConfig = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()
            val fmt = AudioFormat.Builder().setEncoding(encoding).setSampleRate(sampleRate).setChannelMask(channelMask).build()
            val rec = runCatching {
                AudioRecord.Builder().setAudioFormat(fmt).setAudioPlaybackCaptureConfig(captureConfig).setBufferSizeInBytes(bufferSize).build()
            }.getOrNull()
            if (rec?.state == AudioRecord.STATE_INITIALIZED) internalAudioRecord = rec else rec?.release()
        }

        if (config.soundSource.usesMicrophone) {
            val rec = runCatching {
                AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, channelMask, encoding, bufferSize)
            }.getOrNull()
            if (rec?.state == AudioRecord.STATE_INITIALIZED) micAudioRecord = rec else rec?.release()
        }

        if (internalAudioRecord == null && micAudioRecord == null) return false

        val audioFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channelCount).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, audioBitrate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, bufferSize)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        audioCodec = codec

        internalAudioRecord?.startRecording()
        micAudioRecord?.startRecording()
        return true
    }

    private fun drainVideoLoop() {
        val codec = videoCodec ?: return
        val info = MediaCodec.BufferInfo()
        var lastPtsUs = 0L
        try {
            while (running.get() || (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) == 0) {
                val out = codec.dequeueOutputBuffer(info, 10_000L)
                when {
                    out == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!running.get()) break
                    out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> registerTrack(true, codec.outputFormat)
                    out >= 0 -> {
                        val buf = codec.getOutputBuffer(out)
                        if (buf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && !paused.get()) {
                            val pts = max(activeElapsedNs() / 1000L, lastPtsUs + 1L)
                            info.presentationTimeUs = pts
                            lastPtsUs = pts
                            writeSampleIfReady(true, buf, info)
                        }
                        codec.releaseOutputBuffer(out, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }
        } catch (t: Throwable) {
            if (running.get()) onError("Video encoder error: ${t.localizedMessage ?: "interrupted"}")
        }
    }

    private fun pumpAudioLoop() {
        val codec = audioCodec ?: return
        val info = MediaCodec.BufferInfo()
        val samples = 1024 * channelCount
        val internalBuf = if (internalAudioRecord != null) ShortArray(samples) else null
        val micBuf = if (micAudioRecord != null) ShortArray(samples) else null
        val mixedBytes = ByteArray(samples * 2)
        val internalGain = AudioMixProcessor.percentToGain(config.internalVolumePercent)
        val micGain = AudioMixProcessor.percentToGain(config.micVolumePercent)
        var totalFrames = 0L
        var lastMeterPostNs = 0L

        try {
            while (running.get()) {
                val intRead = internalAudioRecord?.read(internalBuf!!, 0, samples) ?: 0
                val micRead = micAudioRecord?.read(micBuf!!, 0, samples) ?: 0
                if (paused.get()) {
                    drainAudioOutput(codec, info, false)
                    continue
                }

                val valid = when {
                    internalBuf != null && micBuf != null -> min(max(intRead, 0), max(micRead, 0)).takeIf { it > 0 } ?: max(max(intRead, micRead), 0)
                    internalBuf != null -> max(intRead, 0)
                    else -> max(micRead, 0)
                }

                if (valid > 0) {
                    val result = AudioMixProcessor.mixStereoPcm16WithLevels(
                        internalPcm = if (intRead > 0) internalBuf else null,
                        micPcm = if (micRead > 0) micBuf else null,
                        sampleCount = valid,
                        internalGain = internalGain,
                        micGain = micGain,
                        output = mixedBytes
                    )

                    // Update live RMS meters at ~15 Hz to keep overhead negligible
                    val nowNs = System.nanoTime()
                    if (nowNs - lastMeterPostNs > 65_000_000L) {
                        RecordingSessionBus.updateAudioLevels(
                            AudioLevels(result.internalLevel, result.micLevel, result.limiterActive)
                        )
                        lastMeterPostNs = nowNs
                    }

                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            val chunk = min(result.bytesWritten, inBuf.remaining())
                            inBuf.put(mixedBytes, 0, chunk)
                            val pts = (totalFrames * 1_000_000L) / sampleRate.toLong()
                            codec.queueInputBuffer(inIdx, 0, chunk, pts, 0)
                            totalFrames += (chunk / (channelCount * 2)).toLong()
                        }
                    }
                }
                drainAudioOutput(codec, info, false)
            }

            val eos = codec.dequeueInputBuffer(10_000L)
            if (eos >= 0) {
                codec.queueInputBuffer(eos, 0, 0, (totalFrames * 1_000_000L) / sampleRate.toLong(), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            drainAudioOutput(codec, info, true)
        } catch (t: Throwable) {
            if (running.get()) onError("Audio encoder error: ${t.localizedMessage ?: "interrupted"}")
        } finally {
            RecordingSessionBus.updateAudioLevels(AudioLevels())
        }
    }

    private fun drainAudioOutput(codec: MediaCodec, info: MediaCodec.BufferInfo, eos: Boolean) {
        val timeout = if (eos) 10_000L else 0L
        var tries = 0
        while (true) {
            val out = codec.dequeueOutputBuffer(info, timeout)
            when {
                out == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!eos || ++tries > 20) return
                out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> registerTrack(false, codec.outputFormat)
                out >= 0 -> {
                    val buf = codec.getOutputBuffer(out)
                    if (buf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        writeSampleIfReady(false, buf, info)
                    }
                    codec.releaseOutputBuffer(out, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                }
                else -> return
            }
        }
    }

    private fun registerTrack(isVideo: Boolean, format: MediaFormat) {
        synchronized(muxerLock) {
            val m = muxer ?: return
            if (isVideo && videoTrackIndex == -1) videoTrackIndex = m.addTrack(format)
            else if (!isVideo && audioTrackIndex == -1) audioTrackIndex = m.addTrack(format)
            if (!muxerStarted && videoTrackIndex != -1 && (!hasAudioTrackActive || audioTrackIndex != -1)) {
                m.start()
                muxerStarted = true
            }
        }
    }

    private fun writeSampleIfReady(isVideo: Boolean, buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        synchronized(muxerLock) {
            if (!muxerStarted) return
            val track = if (isVideo) videoTrackIndex else audioTrackIndex
            if (track == -1) return
            buffer.position(info.offset)
            buffer.limit(info.offset + info.size)
            muxer?.writeSampleData(track, buffer, info)
        }
    }

    fun stop(): Boolean {
        if (!running.getAndSet(false)) return false
        paused.set(false)
        runCatching { videoCodec?.signalEndOfInputStream() }
        runCatching { audioThread?.join(1500L) }
        runCatching { videoDrainThread?.join(1500L) }
        val ok = synchronized(muxerLock) {
            if (muxerStarted) runCatching { muxer?.stop() }.isSuccess else false
        }
        releaseQuietly()
        return ok
    }

    fun releaseQuietly() {
        runCatching { internalAudioRecord?.stop(); internalAudioRecord?.release() }; internalAudioRecord = null
        runCatching { micAudioRecord?.stop(); micAudioRecord?.release() }; micAudioRecord = null
        runCatching { virtualDisplay?.release() }; virtualDisplay = null
        runCatching { inputSurface?.release() }; inputSurface = null
        runCatching { videoCodec?.stop(); videoCodec?.release() }; videoCodec = null
        runCatching { audioCodec?.stop(); audioCodec?.release() }; audioCodec = null
        synchronized(muxerLock) {
            runCatching { muxer?.release() }
            muxer = null
            muxerStarted = false
        }
    }
}
