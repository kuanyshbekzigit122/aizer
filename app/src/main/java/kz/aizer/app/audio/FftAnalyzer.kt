package kz.aizer.app.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lightweight zero-allocation radix-2 FFT analyzer turning 16 kHz mono float32 PCM chunks
 * into smoothed frequency band levels [0f..1f] for the dot-grid audio visualizer.
 */
class FftAnalyzer(
    val bandCount: Int = 18,
    private val fftSize: Int = 512
) {
    private val window = FloatArray(fftSize) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (fftSize - 1)))).toFloat()
    }
    private val ring = FloatArray(fftSize)
    private var ringWrite = 0
    private val re = FloatArray(fftSize)
    private val im = FloatArray(fftSize)
    private val smoothed = FloatArray(bandCount)
    private val bandStarts = IntArray(bandCount)
    private val bandEnds = IntArray(bandCount)

    init {
        // Log-spaced bins across speech frequencies ~100 Hz .. ~6800 Hz (at 16 kHz, bin = 31.25 Hz)
        val minBin = 3f
        val maxBin = 215f
        for (b in 0 until bandCount) {
            val t0 = b.toFloat() / bandCount
            val t1 = (b + 1).toFloat() / bandCount
            val s = (minBin * Math.pow((maxBin / minBin).toDouble(), t0.toDouble())).toInt().coerceIn(1, fftSize / 2 - 2)
            val e = (minBin * Math.pow((maxBin / minBin).toDouble(), t1.toDouble())).toInt().coerceIn(s + 1, fftSize / 2 - 1)
            bandStarts[b] = s
            bandEnds[b] = e
        }
    }

    @Volatile
    var lastRms: Float = 0f
        private set

    fun pushSamples(samples: FloatArray, count: Int): FloatArray {
        var sumSq = 0.0
        for (i in 0 until count) {
            val v = samples[i]
            ring[ringWrite] = v
            ringWrite = (ringWrite + 1) and (fftSize - 1)
            sumSq += (v * v).toDouble()
        }
        val rms = sqrt((sumSq / count.coerceAtLeast(1))).toFloat()
        lastRms = rms

        // Load windowed ring buffer in chronological order
        var idx = ringWrite
        for (i in 0 until fftSize) {
            re[i] = ring[idx] * window[i]
            im[i] = 0f
            idx = (idx + 1) and (fftSize - 1)
        }
        fft(re, im)

        for (b in 0 until bandCount) {
            var peak = 0f
            val s = bandStarts[b]
            val e = bandEnds[b]
            for (k in s until e) {
                val mag = sqrt(re[k] * re[k] + im[k] * im[k]) / (fftSize * 0.28f)
                if (mag > peak) peak = mag
            }
            // Perceptual compression so whispers stay lively and shouts don't clip
            val compressed = (ln(1f + peak * 9f) / ln(10f)).coerceIn(0f, 1f)
            val prev = smoothed[b]
            smoothed[b] = if (compressed > prev) {
                prev * 0.35f + compressed * 0.65f
            } else {
                prev * 0.78f + compressed * 0.22f
            }
        }
        return smoothed.copyOf()
    }

    fun decay(): FloatArray {
        lastRms *= 0.85f
        for (b in 0 until bandCount) {
            smoothed[b] *= 0.84f
        }
        return smoothed.copyOf()
    }

    private fun fft(real: FloatArray, imag: FloatArray) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wlenR = cos(ang).toFloat()
            val wlenI = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var wR = 1f
                var wI = 0f
                val half = len shr 1
                for (k in 0 until half) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val vR = real[i + k + half] * wR - imag[i + k + half] * wI
                    val vI = real[i + k + half] * wI + imag[i + k + half] * wR
                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[i + k + half] = uR - vR
                    imag[i + k + half] = uI - vI
                    val nwR = wR * wlenR - wI * wlenI
                    wI = wR * wlenI + wI * wlenR
                    wR = nwR
                }
                i += len
            }
            len = len shl 1
        }
    }
}
