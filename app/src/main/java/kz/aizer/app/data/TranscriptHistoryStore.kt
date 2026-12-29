package kz.aizer.app.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class TranscriptSource(val labelKk: String) {
    MIC("Мик"),
    VIDEO("Видео"),
    FILE("Файл")
}

data class TranscriptItem(
    val id: String,
    val title: String,
    val text: String,
    val srtContent: String? = null,
    val langCode: String = "KK",
    val source: TranscriptSource = TranscriptSource.MIC,
    val createdAtMs: Long = System.currentTimeMillis(),
    val durationSec: Int = 0
)

/**
 * Lightweight local JSON persistence for the last 120 transcripts (zero Room/SQLite bloat).
 * Thread-safe atomic writes with live StateFlow updates.
 */
class TranscriptHistoryStore(private val context: Context) {
    private val file = File(File(context.filesDir, "history").apply { mkdirs() }, "transcripts.json")
    private val _items = MutableStateFlow<List<TranscriptItem>>(emptyList())
    val items: StateFlow<List<TranscriptItem>> = _items.asStateFlow()

    init {
        _items.value = loadFromDisk()
    }

    @Synchronized
    fun add(item: TranscriptItem) {
        if (item.text.isBlank()) return
        val updated = (listOf(item) + _items.value.filterNot { it.id == item.id }).take(MAX_ITEMS)
        _items.value = updated
        saveToDisk(updated)
    }

    @Synchronized
    fun delete(id: String) {
        val updated = _items.value.filterNot { it.id == id }
        _items.value = updated
        saveToDisk(updated)
    }

    @Synchronized
    fun clearAll() {
        _items.value = emptyList()
        runCatching { file.delete() }
    }

    private fun loadFromDisk(): List<TranscriptItem> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val text = o.optString("text")
                    if (text.isBlank()) continue
                    add(
                        TranscriptItem(
                            id = o.optString("id"),
                            title = o.optString("title", "Жазба"),
                            text = text,
                            srtContent = o.optString("srt").takeIf { it.isNotBlank() },
                            langCode = o.optString("lang", "KK"),
                            source = runCatching { TranscriptSource.valueOf(o.optString("source")) }.getOrNull()
                                ?: TranscriptSource.MIC,
                            createdAtMs = o.optLong("at", 0L),
                            durationSec = o.optInt("dur", 0)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveToDisk(list: List<TranscriptItem>) {
        runCatching {
            val arr = JSONArray()
            for (item in list) {
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("title", item.title)
                        put("text", item.text)
                        if (!item.srtContent.isNullOrBlank()) put("srt", item.srtContent)
                        put("lang", item.langCode)
                        put("source", item.source.name)
                        put("at", item.createdAtMs)
                        put("dur", item.durationSec)
                    }
                )
            }
            val tmp = File(file.parentFile, "transcripts.json.tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            if (file.exists()) file.delete()
            tmp.renameTo(file)
        }
    }

    suspend fun shareText(item: TranscriptItem) = withContext(Dispatchers.Main) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, item.title)
            putExtra(Intent.EXTRA_TEXT, item.text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(send, "Мәтінді бөлісу").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    suspend fun shareExportFile(item: TranscriptItem, asSrt: Boolean) = withContext(Dispatchers.IO) {
        val content = if (asSrt) item.srtContent ?: return@withContext else item.text
        val ext = if (asSrt) "srt" else "txt"
        val safeName = item.title.replace(Regex("[^\\p{L}\\p{N}_ -]"), "").trim().ifBlank { "aizer" }.take(40)
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val outFile = File(exportsDir, "$safeName.$ext")
        outFile.writeText(content, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        val mime = if (asSrt) "application/x-subrip" else "text/plain"
        withContext(Dispatchers.Main) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "$safeName.$ext")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, ".$ext файлын бөлісу").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    companion object {
        private const val MAX_ITEMS = 120
    }
}
