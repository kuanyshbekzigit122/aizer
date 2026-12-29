package kz.aizer.app.asr

import android.os.SystemClock
import android.util.Log
import kz.aizer.app.data.AsrSpeedMode
import org.json.JSONArray
import java.io.File

internal object TinyAsrNative {
    val loaded: Boolean = try {
        System.loadLibrary("tinyasr_bridge")
        true
    } catch (t: Throwable) {
        Log.e("TinyAsrNative", "Failed to load libtinyasr_bridge.so", t)
        false
    }

    external fun nativeVersion(): Int
    external fun nativePinBigCores(): Int
    external fun nativeLoadModel(asrPath: String, vadPath: String, threads: Int): Long
    external fun nativeFreeModel(handle: Long)
    external fun nativeModelLangs(handle: Long): Array<String>
    external fun nativeSessionNew(modelHandle: Long, lang: String, beam: Int, lowCpu: Int): Long
    external fun nativeSessionPush(sessionHandle: Long, pcm: FloatArray, count: Int): String
    external fun nativeSessionFinish(sessionHandle: Long): String
    external fun nativeSessionFree(sessionHandle: Long)
    external fun nativeSetParaFile(modelHandle: Long, paraPath: String): Int
    external fun nativeFileNew(modelHandle: Long, lang: String, beam: Int): Long
    external fun nativeFilePush(fileHandle: Long, pcm: FloatArray, count: Int)
    external fun nativeFileFinish(fileHandle: Long)
    external fun nativeFileNext(fileHandle: Long): String?
    external fun nativeFileFree(fileHandle: Long)
    external fun nativeLidLoad(lidPath: String, vadPath: String?, threads: Int): Long
    external fun nativeLidDetect(lidHandle: Long, pcm: FloatArray, count: Int, candidates: String): String
    external fun nativeLidFree(lidHandle: Long)
}

data class AsrUpdate(
    val committedWords: String,
    val partialText: String,
    val fullReplaced: String? = null
)

data class LidResult(val langCode: String, val probability: Float)

data class AsrPerfStats(
    val loadMs: Long = 0L,
    val lastPushMs: Long = 0L,
    val avgPushMs: Float = 0f,
    val threads: Int = 1,
    val batchMs: Int = 160
)

/**
 * Single-threaded owner of one loaded TinyASR model (~46 MB RAM) and one streaming session.
 * The immutable tinylid identifier (~4 MB) is kept separately so language detection never blocks
 * the critical live-transcription thread.
 */
class TinyAsrEngine {
    private var modelHandle: Long = 0
    private var sessionHandle: Long = 0
    @Volatile
    private var lidHandle: Long = 0
    private var bigCores: Int = 1
    private var threadPrepared = false

    private var activeSpeedMode: AsrSpeedMode = AsrSpeedMode.BALANCED
    private var pushSamplesSum = 0L
    private var pushCount = 0

    @Volatile
    var loadedPackId: String? = null
        private set
    @Volatile
    var activeLangCode: String? = null
        private set
    var modelLanguages: List<String> = emptyList()
        private set

    @Volatile
    var perfStats: AsrPerfStats = AsrPerfStats()
        private set

    private val committedChunks = StringBuilder()

    val isAvailable: Boolean get() = TinyAsrNative.loaded
    val isModelLoaded: Boolean get() = modelHandle != 0L
    val isReady: Boolean get() = modelHandle != 0L && sessionHandle != 0L
    val isLidLoaded: Boolean get() = lidHandle != 0L

    fun prepareThread() {
        if (!TinyAsrNative.loaded || threadPrepared) return
        bigCores = TinyAsrNative.nativePinBigCores().coerceIn(1, 4)
        threadPrepared = true
        perfStats = perfStats.copy(threads = bigCores)
    }

    /** Always runs tinylid on 1 thread so it never contends with live ASR worker threads. */
    fun loadLid(lidFile: File, vadFile: File?): Boolean {
        if (!TinyAsrNative.loaded || !lidFile.exists()) return false
        if (lidHandle != 0L) return true
        val vadPath = vadFile?.takeIf { it.exists() }?.absolutePath
        lidHandle = TinyAsrNative.nativeLidLoad(lidFile.absolutePath, vadPath, 1)
        return lidHandle != 0L
    }

    fun loadPack(
        packId: String,
        asrFile: File,
        vadFile: File,
        preferredLang: String? = null,
        speedMode: AsrSpeedMode = AsrSpeedMode.BALANCED,
        paraFile: File? = null
    ): Boolean {
        if (!TinyAsrNative.loaded || !asrFile.exists() || !vadFile.exists()) return false
        // Fast path: reuse already-loaded model in RAM (0 ms instead of ~1s disk reload!)
        if (modelHandle != 0L && loadedPackId == packId) {
            return startSession(preferredLang ?: activeLangCode ?: "", speedMode)
        }
        val t0 = SystemClock.elapsedRealtime()
        freeModelOnly()
        val handle = TinyAsrNative.nativeLoadModel(asrFile.absolutePath, vadFile.absolutePath, bigCores)
        if (handle == 0L) return false
        if (paraFile != null && paraFile.exists()) {
            val paraOk = TinyAsrNative.nativeSetParaFile(handle, paraFile.absolutePath)
            Log.i("aizer-perf", "tinypar loaded=$paraOk (${paraFile.name})")
        }
        val loadMs = SystemClock.elapsedRealtime() - t0
        modelHandle = handle
        loadedPackId = packId
        modelLanguages = TinyAsrNative.nativeModelLangs(handle).toList().filter { it.isNotBlank() }
        Log.i("aizer-perf", "Loaded $packId in ${loadMs}ms (threads=$bigCores, langs=$modelLanguages)")
        perfStats = perfStats.copy(loadMs = loadMs, threads = bigCores)

        val targetLang = pickLangForModel(preferredLang, packId)
        return startSession(targetLang, speedMode)
    }

    private fun pickLangForModel(preferred: String?, packId: String): String {
        if (!preferred.isNullOrBlank()) {
            val match = modelLanguages.firstOrNull { it.equals(preferred, ignoreCase = true) }
            if (match != null) return match
            val baseMatch = modelLanguages.firstOrNull {
                it.substringBefore('-').equals(preferred.substringBefore('-'), ignoreCase = true)
            }
            if (baseMatch != null) return baseMatch
        }
        return when (packId) {
            "kk-ky" -> modelLanguages.firstOrNull { it.startsWith("kk", ignoreCase = true) } ?: "kk"
            "en-ru-uk" -> modelLanguages.firstOrNull { it.startsWith("ru", ignoreCase = true) } ?: "ru"
            else -> modelLanguages.firstOrNull() ?: preferred ?: "en"
        }
    }

    fun startSession(langCode: String, speedMode: AsrSpeedMode = activeSpeedMode): Boolean {
        if (modelHandle == 0L) return false
        if (sessionHandle != 0L) {
            TinyAsrNative.nativeSessionFree(sessionHandle)
            sessionHandle = 0L
        }
        committedChunks.setLength(0)
        pushSamplesSum = 0L
        pushCount = 0
        activeSpeedMode = speedMode
        val lang = pickLangForModel(langCode, loadedPackId ?: "")
        val s = TinyAsrNative.nativeSessionNew(modelHandle, lang, speedMode.beam, speedMode.lowCpu)
        if (s == 0L) return false
        sessionHandle = s
        activeLangCode = lang
        perfStats = perfStats.copy(
            threads = bigCores,
            batchMs = speedMode.batchFrames * 40
        )
        Log.i("aizer-perf", "Session started: lang=$lang mode=${speedMode.name} beam=${speedMode.beam} lowCpu=${speedMode.lowCpu}")
        return true
    }

    fun pushAudio(samples: FloatArray, count: Int): AsrUpdate? {
        if (sessionHandle == 0L || count <= 0) return null
        val t0 = SystemClock.elapsedRealtime()
        val json = TinyAsrNative.nativeSessionPush(sessionHandle, samples, count)
        val dt = SystemClock.elapsedRealtime() - t0
        pushSamplesSum += dt
        pushCount++
        val avg = pushSamplesSum.toFloat() / pushCount.coerceAtLeast(1)
        perfStats = perfStats.copy(lastPushMs = dt, avgPushMs = avg)
        if (dt > 180L || pushCount % 25 == 0) {
            Log.i("aizer-perf", "push(${count}smp=${count / 16}ms) took ${dt}ms (avg ${"%.1f".format(avg)}ms)")
        }
        return parseEvents(json)
    }

    fun finishSession(): AsrUpdate? {
        if (sessionHandle == 0L) return null
        val json = TinyAsrNative.nativeSessionFinish(sessionHandle)
        return parseEvents(json)
    }

    /** Thread-safe against concurrent pushAudio() — TinylidModel is immutable after load. */
    fun detectLanguage(samples: FloatArray, count: Int, candidates: String): LidResult? {
        val h = lidHandle
        if (h == 0L || count < 16_000) return null
        val t0 = SystemClock.elapsedRealtime()
        val raw = TinyAsrNative.nativeLidDetect(h, samples, count, candidates)
        val dt = SystemClock.elapsedRealtime() - t0
        Log.i("aizer-perf", "tinylid(${count / 16}ms) took ${dt}ms -> $raw")
        if (raw.isBlank() || ':' !in raw) return null
        val code = raw.substringBefore(':')
        val prob = raw.substringAfter(':').toFloatOrNull() ?: return null
        return LidResult(code, prob)
    }

    private fun parseEvents(json: String): AsrUpdate? {
        if (json.isBlank() || json == "[]") return null
        return try {
            val arr = JSONArray(json)
            var changed = false
            var partial = ""
            var replaced: String? = null
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                when (obj.optString("type")) {
                    "commit" -> {
                        val words = obj.optJSONArray("words")
                        val text = joinWords(words)
                        if (text.isNotBlank()) {
                            if (committedChunks.isNotEmpty()) committedChunks.append(' ')
                            committedChunks.append(text)
                            changed = true
                        }
                    }
                    "replace" -> {
                        val text = joinWords(obj.optJSONArray("words"))
                        committedChunks.setLength(0)
                        committedChunks.append(text)
                        replaced = text
                        changed = true
                    }
                    "partial" -> {
                        val open = joinWords(obj.optJSONArray("open"))
                        val tail = joinWords(obj.optJSONArray("tail"))
                        partial = listOf(open, tail).filter { it.isNotBlank() }.joinToString(" ")
                        changed = true
                    }
                }
            }
            if (!changed) null else AsrUpdate(
                committedWords = committedChunks.toString(),
                partialText = partial,
                fullReplaced = replaced
            )
        } catch (t: Throwable) {
            Log.w("TinyAsrEngine", "JSON parse warning: ${t.message}")
            null
        }
    }

    private fun joinWords(words: JSONArray?): String {
        if (words == null || words.length() == 0) return ""
        val sb = StringBuilder()
        for (i in 0 until words.length()) {
            val w = words.optJSONObject(i)?.optString("text") ?: continue
            if (w.isEmpty()) continue
            if (sb.isNotEmpty() && !w.startsWith("\n") && !sb.endsWith("\n")) {
                sb.append(' ')
            }
            sb.append(w)
        }
        return sb.toString().trim()
    }

    /** Opens a streaming low-RAM chunked file recognizer (tinyasr_file). */
    fun openFileHandle(langCode: String, beam: Int = 2): Long {
        if (modelHandle == 0L) return 0L
        val lang = pickLangForModel(langCode, loadedPackId ?: "")
        return TinyAsrNative.nativeFileNew(modelHandle, lang, beam)
    }

    fun filePush(fileHandle: Long, samples: FloatArray, count: Int) {
        if (fileHandle != 0L && count > 0) TinyAsrNative.nativeFilePush(fileHandle, samples, count)
    }

    fun fileFinish(fileHandle: Long) {
        if (fileHandle != 0L) TinyAsrNative.nativeFileFinish(fileHandle)
    }

    fun fileDrainNext(fileHandle: Long): String? {
        if (fileHandle == 0L) return null
        return TinyAsrNative.nativeFileNext(fileHandle)
    }

    fun fileFree(fileHandle: Long) {
        if (fileHandle != 0L) TinyAsrNative.nativeFileFree(fileHandle)
    }

    fun clearTranscript() {
        committedChunks.setLength(0)
    }

    private fun freeModelOnly() {
        if (sessionHandle != 0L) {
            TinyAsrNative.nativeSessionFree(sessionHandle)
            sessionHandle = 0L
        }
        if (modelHandle != 0L) {
            TinyAsrNative.nativeFreeModel(modelHandle)
            modelHandle = 0L
        }
        loadedPackId = null
        activeLangCode = null
        modelLanguages = emptyList()
    }

    fun release() {
        freeModelOnly()
        val lh = lidHandle
        lidHandle = 0L
        if (lh != 0L) {
            TinyAsrNative.nativeLidFree(lh)
        }
    }
}
