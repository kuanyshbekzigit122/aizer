package kz.aizer.app.asr

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kz.aizer.app.audio.AudioFileDecoder
import kz.aizer.app.data.TranscriptHistoryStore
import kz.aizer.app.data.TranscriptItem
import kz.aizer.app.data.TranscriptSource
import org.json.JSONArray
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher

data class TimedWord(val text: String, val startSec: Double, val endSec: Double)

sealed interface FileJobState {
    data object Idle : FileJobState
    data class Running(val fileName: String, val progress: Float, val statusKk: String) : FileJobState
    data class Done(val item: TranscriptItem) : FileJobState
    data class Error(val message: String) : FileJobState
}

/**
 * Transcribes shared audio/video files (including Telegram .ogg/.opus voice notes) offline
 * using tinyasr_file (~2–3 MB audio RAM even for hour-long files) + tinypar paragraph formatting,
 * outputting clean .txt and timestamped .srt subtitles.
 */
class FileTranscriber(
    private val context: Context,
    private val modelManager: ModelManager,
    private val historyStore: TranscriptHistoryStore
) {
    private val workerDispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "aizer-file-asr").apply { priority = Thread.NORM_PRIORITY }
    }.asCoroutineDispatcher()

    private val _state = MutableStateFlow<FileJobState>(FileJobState.Idle)
    val state: StateFlow<FileJobState> = _state.asStateFlow()

    fun dismissState() {
        _state.value = FileJobState.Idle
    }

    suspend fun transcribeUri(
        uri: Uri,
        preferredPackId: String,
        autoDetectLang: Boolean
    ) = withContext(workerDispatcher) {
        val displayName = AudioFileDecoder.queryDisplayName(context, uri)
        _state.value = FileJobState.Running(displayName, 0.02f, "Модель дайындалуда…")

        val engine = TinyAsrEngine()
        var fileHandle = 0L
        try {
            modelManager.ensureBundledAssetsReady()
            engine.prepareThread()

            val installed = modelManager.installedIds.value
            val packId = if (preferredPackId in installed) preferredPackId else ModelCatalog.DEFAULT_PACK_ID
            val asrFile = modelManager.getPackFile(packId)
                ?: throw IllegalStateException("Тіл моделі табылмады")
            val vadFile = modelManager.getSileroVadFile()
            val paraFile = modelManager.getTinyParFile()

            val initialLoaded = engine.loadPack(packId, asrFile, vadFile, paraFile = paraFile)
            if (!initialLoaded) throw IllegalStateException("Модель жүктелмеді")

            var chosenLang = engine.activeLangCode ?: "kk"
            var chosenPackId = packId
            var durationMs = 0L

            val lidChecked = !autoDetectLang || installed.size <= 1
            var didLid = lidChecked
            val lidSamples = FloatArray(16_000 * 6)
            var lidCollected = 0
            val words = mutableListOf<TimedWord>()

            fileHandle = if (didLid) engine.openFileHandle(chosenLang, beam = 2) else 0L
            val pendingBeforeLid = if (didLid) null else mutableListOf<FloatArray>()

            _state.value = FileJobState.Running(displayName, 0.06f, "Аудио оқылуда…")

            AudioFileDecoder.decodeTo16kMono(
                context = context,
                uri = uri,
                onMeta = { meta -> durationMs = meta.durationMs },
                onChunk = { samples, count, progress ->
                    val scaledProg = (0.06f + progress * 0.86f).coerceIn(0.06f, 0.92f)
                    if (!didLid) {
                        val copyLen = minOf(count, lidSamples.size - lidCollected)
                        if (copyLen > 0) {
                            System.arraycopy(samples, 0, lidSamples, lidCollected, copyLen)
                            lidCollected += copyLen
                        }
                        pendingBeforeLid?.add(samples.copyOf(count))
                        if (lidCollected >= 16_000 * 4 || progress >= 0.98f) {
                            didLid = true
                            val cand = linkedSetOf<String>()
                            installed.forEach { id -> ModelCatalog.findById(id)?.languages?.let(cand::addAll) }
                            if (engine.loadLid(modelManager.getTinyLidFile(), vadFile)) {
                                val det = engine.detectLanguage(lidSamples, lidCollected, cand.joinToString(","))
                                if (det != null && det.probability >= 0.55f) {
                                    val target = ModelCatalog.findBestPackForLanguage(det.langCode, installed)
                                    if (target != null && target.id in installed) {
                                        chosenLang = det.langCode
                                        if (target.id != chosenPackId) {
                                            modelManager.getPackFile(target.id)?.let { tf ->
                                                if (engine.loadPack(target.id, tf, vadFile, det.langCode, paraFile = paraFile)) {
                                                    chosenPackId = target.id
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            fileHandle = engine.openFileHandle(chosenLang, beam = 2)
                            pendingBeforeLid?.forEach { buf ->
                                engine.filePush(fileHandle, buf, buf.size)
                                drainWords(engine, fileHandle, words)
                            }
                            pendingBeforeLid?.clear()
                        }
                    } else {
                        engine.filePush(fileHandle, samples, count)
                        drainWords(engine, fileHandle, words)
                    }
                    _state.value = FileJobState.Running(
                        displayName,
                        scaledProg,
                        "Мәтінге айналдырылуда… ${(scaledProg * 100).toInt()}%"
                    )
                }
            )

            // Short files under 4s that finished before lid trigger
            if (!didLid) {
                fileHandle = engine.openFileHandle(chosenLang, beam = 2)
                pendingBeforeLid?.forEach { buf ->
                    engine.filePush(fileHandle, buf, buf.size)
                    drainWords(engine, fileHandle, words)
                }
                pendingBeforeLid?.clear()
            }

            if (fileHandle == 0L) throw IllegalStateException("Аудио өңдеу сессиясы ашылмады")
            _state.value = FileJobState.Running(displayName, 0.95f, "Абзацтар мен субтитр жасалуда…")
            engine.fileFinish(fileHandle)
            drainWords(engine, fileHandle, words)

            val plainText = buildFormattedText(words)
            val srtText = buildSrt(words)
            if (plainText.isBlank()) {
                _state.value = FileJobState.Error("Файлдан сөйлеген дауыс табылмады")
                return@withContext
            }

            val item = TranscriptItem(
                id = UUID.randomUUID().toString(),
                title = displayName.substringBeforeLast('.').ifBlank { "Аудио жазба" },
                text = plainText,
                srtContent = srtText,
                langCode = chosenLang.uppercase(Locale.ROOT),
                source = TranscriptSource.FILE,
                createdAtMs = System.currentTimeMillis(),
                durationSec = (durationMs / 1000L).toInt().coerceAtLeast(0)
            )
            historyStore.add(item)
            _state.value = FileJobState.Done(item)
        } catch (e: Exception) {
            _state.value = FileJobState.Error(e.message ?: "Файлды өңдеу сәтсіз аяқталды")
        } finally {
            if (fileHandle != 0L) engine.fileFree(fileHandle)
            engine.release()
        }
    }

    private fun drainWords(engine: TinyAsrEngine, handle: Long, out: MutableList<TimedWord>) {
        while (true) {
            val json = engine.fileDrainNext(handle) ?: break
            if (json.isBlank() || json == "[]") continue
            runCatching {
                val arr = JSONArray(json)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val t = o.optString("text")
                    if (t.isEmpty()) continue
                    out.add(TimedWord(t, o.optDouble("start", 0.0), o.optDouble("end", 0.0)))
                }
            }
        }
    }

    companion object {
        fun buildFormattedText(words: List<TimedWord>): String {
            val sb = StringBuilder()
            for (w in words) {
                val t = w.text
                if (t == "\n" || t == "\n\n") {
                    if (sb.isNotEmpty() && !sb.endsWith("\n")) sb.append(t)
                    continue
                }
                if (sb.isNotEmpty() && !sb.endsWith("\n")) sb.append(' ')
                sb.append(t)
            }
            return sb.toString().trim()
        }

        fun buildSrt(words: List<TimedWord>): String {
            val clean = words.filter { it.text != "\n" && it.text != "\n\n" && it.text.isNotBlank() }
            if (clean.isEmpty()) return ""

            val cues = mutableListOf<Triple<Double, Double, String>>()
            val line = StringBuilder()
            var cueStart = clean[0].startSec
            var cueEnd = clean[0].endSec

            fun flush() {
                if (line.isNotEmpty()) {
                    cues.add(Triple(cueStart, maxOf(cueEnd, cueStart + 0.6), line.toString().trim()))
                    line.setLength(0)
                }
            }

            for (w in clean) {
                val candidateLen = line.length + (if (line.isEmpty()) 0 else 1) + w.text.length
                val gap = w.startSec - cueEnd
                val longCue = (w.endSec - cueStart) > 4.5
                if (line.isNotEmpty() && (candidateLen > 64 || gap > 1.2 || longCue)) {
                    flush()
                    cueStart = w.startSec
                }
                if (line.isEmpty()) cueStart = w.startSec else line.append(' ')
                line.append(w.text)
                cueEnd = w.endSec
                if (w.text.endsWith('.') || w.text.endsWith('?') || w.text.endsWith('!')) {
                    if (line.length >= 24 || (w.endSec - cueStart) >= 2.2) flush()
                }
            }
            flush()

            return buildString {
                cues.forEachIndexed { idx, (start, end, txt) ->
                    append(idx + 1).append('\n')
                    append(formatSrtTime(start)).append(" --> ").append(formatSrtTime(end)).append('\n')
                    append(txt).append("\n\n")
                }
            }.trimEnd()
        }

        private fun formatSrtTime(sec: Double): String {
            val totalMs = (sec.coerceAtLeast(0.0) * 1000.0).toLong()
            val h = totalMs / 3_600_000
            val m = (totalMs % 3_600_000) / 60_000
            val s = (totalMs % 60_000) / 1000
            val ms = totalMs % 1000
            return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, ms)
        }
    }
}
