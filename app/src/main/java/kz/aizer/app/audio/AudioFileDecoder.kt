package kz.aizer.app.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import java.nio.ByteOrder
import kotlin.math.floor

data class DecodedAudioMeta(
    val displayName: String,
    val durationMs: Long
)

/**
 * Zero-dependency offline media decoder using Android MediaExtractor + MediaCodec.
 * Decodes Telegram voice messages (.ogg/.opus), .mp3, .m4a, .aac, .wav, .mp4, .mkv, .webm
 * into streaming 16 kHz mono float32 chunks in [-1, 1] without holding the file in RAM.
 */
object AudioFileDecoder {
    private const val TARGET_RATE = 16_000

    fun queryDisplayName(context: Context, uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx) ?: "audio"
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "audio"
    }

    fun decodeTo16kMono(
        context: Context,
        uri: Uri,
        onMeta: (DecodedAudioMeta) -> Unit = {},
        onChunk: (samples: FloatArray, count: Int, progress: Float) -> Unit
    ) {
        val displayName = queryDisplayName(context, uri)
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            var trackIdx = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIdx = i
                    format = f
                    break
                }
            }
            val audioFormat = format ?: throw IllegalStateException("Файлда аудио жолы табылмады")
            val mime = audioFormat.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalStateException("Аудио форматы анықталмады")
            val durationUs = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
                audioFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1L)
            } else 0L
            onMeta(DecodedAudioMeta(displayName, durationUs / 1000L))

            extractor.selectTrack(trackIdx)
            val codec = MediaCodec.createDecoderByType(mime)
            codec.configure(audioFormat, null, null, 0)
            codec.start()

            var srcRate = if (audioFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else TARGET_RATE
            var srcChannels = if (audioFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else 1
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            val outBuf = FloatArray(16_000)
            var outPos = 0
            var resampleCursor = 0.0
            var prevMono = 0f

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            try {
                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val buf = codec.getInputBuffer(inIdx) ?: continue
                            val sampleSize = extractor.readSampleData(buf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val of = codec.outputFormat
                            if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                srcRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            }
                            if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                srcChannels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                            }
                            if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                pcmEncoding = of.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            }
                        }
                        outIdx >= 0 -> {
                            val buf = codec.getOutputBuffer(outIdx)
                            if (buf != null && info.size > 0) {
                                buf.position(info.offset)
                                buf.limit(info.offset + info.size)
                                buf.order(ByteOrder.LITTLE_ENDIAN)

                                val mono = decodeBufferToMono(buf, info.size, srcChannels, pcmEncoding)
                                val ratio = srcRate.toDouble() / TARGET_RATE.toDouble()
                                val progress = if (durationUs > 0L) {
                                    (info.presentationTimeUs.toFloat() / durationUs.toFloat()).coerceIn(0f, 0.98f)
                                } else 0.5f

                                if (srcRate == TARGET_RATE) {
                                    for (s in mono) {
                                        outBuf[outPos++] = s
                                        if (outPos == outBuf.size) {
                                            onChunk(outBuf, outPos, progress)
                                            outPos = 0
                                        }
                                    }
                                } else {
                                    // Linear resampler preserving continuity across codec output buffers
                                    while (resampleCursor < mono.size) {
                                        val i0 = floor(resampleCursor).toInt()
                                        val frac = (resampleCursor - i0).toFloat()
                                        val s0 = if (i0 < 0) prevMono else mono[i0.coerceIn(0, mono.size - 1)]
                                        val s1 = if (i0 + 1 < mono.size) mono[(i0 + 1).coerceAtLeast(0)] else mono[mono.size - 1]
                                        outBuf[outPos++] = (s0 + (s1 - s0) * frac).coerceIn(-1f, 1f)
                                        if (outPos == outBuf.size) {
                                            onChunk(outBuf, outPos, progress)
                                            outPos = 0
                                        }
                                        resampleCursor += ratio
                                    }
                                    resampleCursor -= mono.size
                                    if (mono.isNotEmpty()) prevMono = mono[mono.size - 1]
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
                if (outPos > 0) {
                    onChunk(outBuf, outPos, 1f)
                }
            } finally {
                runCatching { codec.stop() }
                runCatching { codec.release() }
            }
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun decodeBufferToMono(
        buf: java.nio.ByteBuffer,
        sizeBytes: Int,
        channels: Int,
        encoding: Int
    ): FloatArray {
        return when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val totalFloats = sizeBytes / 4
                val frames = totalFloats / channels
                val out = FloatArray(frames)
                for (f in 0 until frames) {
                    var sum = 0f
                    for (c in 0 until channels) sum += buf.float
                    out[f] = (sum / channels).coerceIn(-1f, 1f)
                }
                out
            }
            else -> {
                val totalShorts = sizeBytes / 2
                val frames = totalShorts / channels
                val out = FloatArray(frames)
                for (f in 0 until frames) {
                    var sum = 0f
                    for (c in 0 until channels) sum += buf.short / 32768f
                    out[f] = (sum / channels).coerceIn(-1f, 1f)
                }
                out
            }
        }
    }
}
