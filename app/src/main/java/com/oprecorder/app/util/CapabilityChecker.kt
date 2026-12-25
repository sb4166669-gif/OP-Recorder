package com.oprecorder.app.util

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.util.DisplayMetrics
import android.view.WindowManager
import com.oprecorder.app.model.CapabilityReport
import com.oprecorder.app.model.FrameRate
import com.oprecorder.app.model.OrientationMode
import com.oprecorder.app.model.RecordingConfig
import com.oprecorder.app.model.RecordingResolution
import com.oprecorder.app.model.StorageInfo
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object CapabilityChecker {

    data class ScreenBounds(val width: Int, val height: Int, val densityDpi: Int, val refreshRateHz: Int)

    fun readScreenBounds(context: Context): ScreenBounds {
        val wm = context.getSystemService(WindowManager::class.java)
        val dpi = context.resources.displayMetrics.densityDpi
        val (rawW, rawH) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.maximumWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val m = DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
            m.widthPixels to m.heightPixels
        }
        val hz = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { context.display?.refreshRate?.roundToInt() ?: 60 }.getOrDefault(60)
        } else {
            @Suppress("DEPRECATION") wm.defaultDisplay.refreshRate.roundToInt().coerceAtLeast(30)
        }
        return ScreenBounds(rawW.coerceAtLeast(2), rawH.coerceAtLeast(2), dpi, hz)
    }

    fun readStorageInfo(): StorageInfo = runCatching {
        val stat = StatFs(Environment.getExternalStorageDirectory().path)
        StorageInfo(freeBytes = stat.availableBytes, totalBytes = stat.totalBytes)
    }.getOrDefault(StorageInfo())

    fun computeOrientedDimensions(
        screenWidth: Int,
        screenHeight: Int,
        targetShortEdge: Int,
        orientation: OrientationMode,
        widthAlignment: Int = 16,
        heightAlignment: Int = 16
    ): Pair<Int, Int> {
        val shortEdge = min(screenWidth, screenHeight)
        val longEdge = max(screenWidth, screenHeight)
        val (baseW, baseH) = when (orientation) {
            OrientationMode.ADAPTIVE -> screenWidth to screenHeight
            OrientationMode.LANDSCAPE -> longEdge to shortEdge
            OrientationMode.PORTRAIT -> shortEdge to longEdge
        }
        val scale = targetShortEdge.toDouble() / shortEdge.toDouble()
        val alignW = widthAlignment.coerceAtLeast(2)
        val alignH = heightAlignment.coerceAtLeast(2)
        val w = (((baseW * scale).roundToInt()) / alignW) * alignW
        val h = (((baseH * scale).roundToInt()) / alignH) * alignH
        return w.coerceAtLeast(320) to h.coerceAtLeast(320)
    }

    fun evaluate(context: Context, config: RecordingConfig): CapabilityReport {
        val bounds = readScreenBounds(context)
        val shortEdge = min(bounds.width, bounds.height)
        val avc = findAvcVideoCapabilities()
        val (w, h) = computeOrientedDimensions(
            bounds.width, bounds.height, config.resolution.shortEdge, config.orientationMode,
            avc?.widthAlignment ?: 16, avc?.heightAlignment ?: 16
        )

        val warnings = mutableListOf<String>()
        var suggestedRes: RecordingResolution? = null
        var suggestedFps: FrameRate? = null

        val sizeOk = avc?.isSizeSupported(w, h) ?: (max(w, h) <= 2560)
        val rateOk = avc?.areSizeAndRateSupported(w, h, config.frameRate.fps.toDouble())
            ?: (config.resolution != RecordingResolution.QHD_1440P || config.frameRate != FrameRate.FPS_60)

        if (config.resolution.shortEdge > shortEdge) {
            warnings += "${config.resolution.label} exceeds native ${shortEdge}p short edge and will upscale."
            suggestedRes = RecordingResolution.entries.lastOrNull { it.shortEdge <= shortEdge } ?: RecordingResolution.HD_720P
        }
        if (!sizeOk) {
            warnings += "Hardware H.264 encoder does not support ${w}×${h}."
            suggestedRes = RecordingResolution.FHD_1080P
        } else if (!rateOk) {
            warnings += "Encoder may drop frames at ${config.resolution.label} ${config.frameRate.label}."
            if (config.frameRate == FrameRate.FPS_60) suggestedFps = FrameRate.FPS_30
        }

        return CapabilityReport(
            isSupported = warnings.isEmpty(),
            resolvedWidth = w,
            resolvedHeight = h,
            maxScreenShortEdge = shortEdge,
            maxRefreshRateHz = bounds.refreshRateHz,
            warnings = warnings,
            suggestedResolution = suggestedRes?.takeIf { it != config.resolution },
            suggestedFrameRate = suggestedFps?.takeIf { it != config.frameRate }
        )
    }

    fun findAvcVideoCapabilities(): MediaCodecInfo.VideoCapabilities? = runCatching {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val hw = list.codecInfos.firstOrNull {
            it.isEncoder && it.supportedTypes.any { t -> t.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) } &&
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) it.isHardwareAccelerated else true
        }
        val fallback = list.codecInfos.firstOrNull {
            it.isEncoder && it.supportedTypes.any { t -> t.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) }
        }
        (hw ?: fallback)?.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)?.videoCapabilities
    }.getOrNull()
}
