package kz.aizer.app.asr

import android.util.Log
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

/**
 * Single-threaded owner of one loaded TinyASR model (~46 MB RAM), one streaming session,
 * and the companion tinylid identifier (~4 MB). Must be invoked from a dedicated ASR thread
 * so big-core CPU affinity pinning applies consistently.
 */
class TinyAsrEngine {
    private var modelHandle: Long = 0
    private var sessionHandle: Long = 0
    private var lidHandle: Long = 0
    private var bigCores: Int = 1

    var loadedPackId: String? = null
        private set
    var activeLangCode: String? = null
        private set
    var modelLanguages: List<String> = emptyList()
        private set

    private val committedChunks = StringBuilder()

    val isAvailable: Boolean get() = TinyAsrNative.loaded
    val isReady: Boolean get() = modelHandle != 0L && sessionHandle != 0L

    fun prepareThread() {
        if (!TinyAsrNative.loaded) return
        bigCores = TinyAsrNative.nativePinBigCores().coerceIn(1, 4)
    }

    fun loadLid(lidFile: File, vadFile: File?): Boolean {
        if (!TinyAsrNative.loaded || !lidFile.exists()) return false
        if (lidHandle != 0L) return true
        val vadPath = vadFile?.takeIf { it.exists() }?.absolutePath
        lidHandle = TinyAsrNative.nativeLidLoad(lidFile.absolutePath, vadPath, bigCores)
        return lidHandle != 0L
    }

    fun loadPack(packId: String, asrFile: File, vadFile: File, preferredLang: String? = null): Boolean {
        if (!TinyAsrNative.loaded || !asrFile.exists() || !vadFile.exists()) return false
        // Free previous model so RAM holds only ONE recognizer (~46 MB)
        freeModelOnly()
        val handle = TinyAsrNative.nativeLoadModel(asrFile.absolutePath, vadFile.absolutePath, bigCores)
        if (handle == 0L) return false
        modelHandle = handle
        loadedPackId = packId
        modelLanguages = TinyAsrNative.nativeModelLangs(handle).toList().filter { it.isNotBlank() }

        val targetLang = pickLangForModel(preferredLang, packId)
        return startSession(targetLang)
    }

    private fun pickLangForModel(preferred: String?, packId: String): String {
        if (!preferred.isNullOrBlank()) {
            val match = modelLanguages.firstOrNull { it.equals(preferred, ignoreCase = true) }
            if (match != null) return match
            val baseMatch = modelLanguages.firstOrNull { it.substringBefore('-').equals(preferred.substringBefore('-'), ignoreCase = true) }
            if (baseMatch != null) return baseMatch
        }
        return when (packId) {
            "kk-ky" -> modelLanguages.firstOrNull { it.startsWith("kk", ignoreCase = true) } ?: "kk"
            "en-ru-uk" -> modelLanguages.firstOrNull { it.startsWith("ru", ignoreCase = true) } ?: "ru"
            else -> modelLanguages.firstOrNull() ?: preferred ?: "en"
        }
    }

    fun startSession(langCode: String): Boolean {
        if (modelHandle == 0L) return false
        if (sessionHandle != 0L) {
            TinyAsrNative.nativeSessionFree(sessionHandle)
            sessionHandle = 0L
        }
        committedChunks.setLength(0)
        val lang = pickLangForModel(langCode, loadedPackId ?: "")
        val s = TinyAsrNative.nativeSessionNew(modelHandle, lang, beam = 4, lowCpu = 0)
        if (s == 0L) return false
        sessionHandle = s
        activeLangCode = lang
        return true
    }

    fun pushAudio(samples: FloatArray, count: Int): AsrUpdate? {
        if (sessionHandle == 0L || count <= 0) return null
        val json = TinyAsrNative.nativeSessionPush(sessionHandle, samples, count)
        return parseEvents(json)
    }

    fun finishSession(): AsrUpdate? {
        if (sessionHandle == 0L) return null
        val json = TinyAsrNative.nativeSessionFinish(sessionHandle)
        return parseEvents(json)
    }

    fun detectLanguage(samples: FloatArray, count: Int, candidates: String): LidResult? {
        if (lidHandle == 0L || count < 16_000) return null
        val raw = TinyAsrNative.nativeLidDetect(lidHandle, samples, count, candidates)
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
        if (lidHandle != 0L) {
            TinyAsrNative.nativeLidFree(lidHandle)
            lidHandle = 0L
        }
    }
}
