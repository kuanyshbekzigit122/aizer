package kz.aizer.app.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kz.aizer.app.data.AudioSourceMode

data class CaptureCallbacks(
    val onAudioChunk: (samples: FloatArray, count: Int, bands: FloatArray, rms: Float) -> Unit,
    val onSilentBlockedHint: () -> Unit,
    val onError: (String) -> Unit
)

/**
 * Captures 16 kHz mono audio from either the Microphone or Internal App Playback
 * (TikTok / Instagram / YouTube via AudioPlaybackCapture on Android 10+).
 */
class AudioCaptureController(
    private val sampleRate: Int = 16_000,
    private val chunkSamples: Int = 640 // Exact 40 ms frame matching tinyasr::FR (zero pending misalignment!)
) {
    private val fftAnalyzer = FftAnalyzer(bandCount = 18, fftSize = 512)

    @Volatile
    private var activeRecord: AudioRecord? = null

    @SuppressLint("MissingPermission")
    suspend fun runCapture(
        source: AudioSourceMode,
        mediaProjection: MediaProjection?,
        callbacks: CaptureCallbacks
    ) = withContext(Dispatchers.IO) {
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(chunkSamples * 4)

        val record = try {
            when (source) {
                AudioSourceMode.MIC -> AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
                AudioSourceMode.INTERNAL -> {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                        callbacks.onError("Ішкі дыбыс Android 10+ жүйесінде ғана қолжетімді")
                        return@withContext
                    }
                    val proj = mediaProjection ?: run {
                        callbacks.onError("Ішкі дыбыс рұқсаты алынбады")
                        return@withContext
                    }
                    val config = AudioPlaybackCaptureConfiguration.Builder(proj)
                        .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                        .addMatchingUsage(AudioAttributes.USAGE_GAME)
                        .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                        .build()
                    val format = AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build()
                    AudioRecord.Builder()
                        .setAudioFormat(format)
                        .setBufferSizeInBytes(minBuf * 2)
                        .setAudioPlaybackCaptureConfig(config)
                        .build()
                }
            }
        } catch (e: Exception) {
            callbacks.onError("Аудио ағынын ашу сәтсіз: ${e.message ?: "белгісіз қате"}")
            return@withContext
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            callbacks.onError(
                if (source == AudioSourceMode.INTERNAL)
                    "Ішкі дыбысты түсіру басталмады. Микрофон режиміне ауысып көріңіз."
                else
                    "Микрофонды іске қосу мүмкін болмады."
            )
            return@withContext
        }

        activeRecord = record
        val pcm16 = ShortArray(chunkSamples)
        val floatBuf = FloatArray(chunkSamples)
        var silentChunks = 0
        var hintedBlocked = false

        try {
            record.startRecording()
            val ctx = currentCoroutineContext()
            while (ctx.isActive) {
                val read = record.read(pcm16, 0, chunkSamples, AudioRecord.READ_BLOCKING)
                if (read > 0) {
                    for (i in 0 until read) {
                        floatBuf[i] = (pcm16[i] / 32768f).coerceIn(-1f, 1f)
                    }
                    val bands = fftAnalyzer.pushSamples(floatBuf, read)
                    val rms = fftAnalyzer.lastRms

                    // Detect likely blocked/DRM internal audio (strictly zero samples for ~5 seconds)
                    if (source == AudioSourceMode.INTERNAL) {
                        if (rms < 0.00015f) {
                            silentChunks++
                            if (silentChunks > 125 && !hintedBlocked) {
                                hintedBlocked = true
                                callbacks.onSilentBlockedHint()
                            }
                        } else {
                            silentChunks = 0
                            hintedBlocked = false
                        }
                    }

                    callbacks.onAudioChunk(floatBuf, read, bands, rms)
                } else if (read < 0) {
                    if (read == AudioRecord.ERROR_DEAD_OBJECT) {
                        callbacks.onError("Дыбыс ағыны үзілді")
                        break
                    }
                }
            }
        } catch (_: CancellationException) {
            // Normal shutdown
        } catch (e: Exception) {
            callbacks.onError("Жазу қатесі: ${e.message ?: "қате"}")
        } finally {
            try {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    record.stop()
                }
            } catch (_: Exception) {}
            try {
                record.release()
            } catch (_: Exception) {}
            if (activeRecord === record) {
                activeRecord = null
            }
        }
    }

    fun stopImmediate() {
        val r = activeRecord
        try {
            if (r != null && r.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                r.stop()
            }
        } catch (_: Exception) {}
    }
}
