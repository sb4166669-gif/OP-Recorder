package com.oprecorder.app.media

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.math.tanh

object AudioMixProcessor {

    private const val PCM_MAX = 32767.0f
    private const val PCM_INV = 1.0f / 32768.0f
    private const val KNEE_THRESHOLD = 0.78f
    private const val HEADROOM = 1.0f - KNEE_THRESHOLD

    data class MixResult(
        val bytesWritten: Int,
        val internalLevel: Float,
        val micLevel: Float,
        val limiterActive: Boolean
    )

    fun percentToGain(percent: Int): Float = percent.coerceIn(0, 200) / 100.0f

    fun softLimit(sample: Float): Float {
        val magnitude = abs(sample)
        if (magnitude <= KNEE_THRESHOLD) return sample
        val excess = (magnitude - KNEE_THRESHOLD) / HEADROOM
        val compressed = KNEE_THRESHOLD + HEADROOM * tanh(excess.toDouble()).toFloat()
        return if (sample >= 0f) compressed.coerceAtMost(0.995f) else (-compressed).coerceAtLeast(-0.995f)
    }

    /**
     * Mixes stereo PCM-16 buffers in float headroom space with 0%..200% gain,
     * applies smooth tanh clipping protection, and computes normalized RMS levels [0f..1f].
     */
    fun mixStereoPcm16WithLevels(
        internalPcm: ShortArray?,
        micPcm: ShortArray?,
        sampleCount: Int,
        internalGain: Float,
        micGain: Float,
        output: ByteArray
    ): MixResult {
        var byteIndex = 0
        var internalSqSum = 0.0
        var micSqSum = 0.0
        var limiterTriggered = false

        for (i in 0 until sampleCount) {
            val internalSample = if (internalPcm != null && i < internalPcm.size) {
                internalPcm[i].toFloat() * PCM_INV * internalGain
            } else 0f

            val micSample = if (micPcm != null && i < micPcm.size) {
                micPcm[i].toFloat() * PCM_INV * micGain
            } else 0f

            internalSqSum += (internalSample * internalSample).toDouble()
            micSqSum += (micSample * micSample).toDouble()

            val summed = internalSample + micSample
            if (abs(summed) > KNEE_THRESHOLD) limiterTriggered = true

            val limited = softLimit(summed)
            val quantized = (limited * PCM_MAX).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            output[byteIndex++] = (quantized and 0xFF).toByte()
            output[byteIndex++] = ((quantized ushr 8) and 0xFF).toByte()
        }

        val denom = sampleCount.coerceAtLeast(1).toDouble()
        val internalRms = (sqrt(internalSqSum / denom) * 2.4).toFloat().coerceIn(0f, 1f)
        val micRms = (sqrt(micSqSum / denom) * 2.4).toFloat().coerceIn(0f, 1f)

        return MixResult(
            bytesWritten = byteIndex,
            internalLevel = internalRms,
            micLevel = micRms,
            limiterActive = limiterTriggered
        )
    }
}
