package kz.aizer.app.asr

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPInputStream

sealed interface DownloadState {
    data object Idle : DownloadState
    data class Downloading(val progress: Float, val downloadedBytes: Long, val totalBytes: Long) : DownloadState
    data class Error(val message: String) : DownloadState
}

class ModelManager(private val context: Context) {
    val modelsDir: File = File(context.filesDir, "models").apply { mkdirs() }

    private val _installedIds = MutableStateFlow<Set<String>>(emptySet())
    val installedIds: StateFlow<Set<String>> = _installedIds.asStateFlow()

    private val _downloads = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadState>> = _downloads.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()
    @Volatile
    private var bundledReady = false

    init {
        refreshInstalled()
    }

    private fun uncompressedName(gzName: String): String =
        if (gzName.endsWith(".gz")) gzName.removeSuffix(".gz") else gzName

    fun getPackFile(packId: String): File? {
        val pack = ModelCatalog.findById(packId) ?: return null
        val file = File(modelsDir, uncompressedName(pack.fileName))
        return if (file.exists() && file.length() > 1024) file else null
    }

    fun getTinyLidFile(): File = File(modelsDir, uncompressedName(ModelCatalog.TINYLID_FILE))

    fun getSileroVadFile(): File = File(modelsDir, uncompressedName(ModelCatalog.SILERO_VAD_FILE))

    fun getTinyParFile(): File = File(modelsDir, uncompressedName(ModelCatalog.TINYPAR_FILE))

    fun hasAllBundledModelsOnDisk(): Boolean {
        val bundledFiles = listOf(
            "kk-ky.tzf",
            uncompressedName(ModelCatalog.TINYLID_FILE),
            uncompressedName(ModelCatalog.SILERO_VAD_FILE),
            uncompressedName(ModelCatalog.TINYPAR_FILE)
        )
        return bundledFiles.all { name ->
            val f = File(modelsDir, name)
            f.exists() && f.length() > 100_000L
        }
    }

    /**
     * Copies bundled kk-ky.tzf, tinylid.bin, silero_vad.onnx, and tinypar.tpar from assets into
     * internal storage (aapt2 automatically strips .gz during packaging). Skips files already
     * extracted on disk so lite APK updates never lose offline models.
     */
    suspend fun ensureBundledAssetsReady() = withContext(Dispatchers.IO) {
        if (bundledReady) return@withContext
        val bundledFiles = listOf(
            "kk-ky.tzf",
            uncompressedName(ModelCatalog.TINYLID_FILE),
            uncompressedName(ModelCatalog.SILERO_VAD_FILE),
            uncompressedName(ModelCatalog.TINYPAR_FILE)
        )
        var allReady = true
        for (name in bundledFiles) {
            val dst = File(modelsDir, name)
            if (dst.exists() && dst.length() > 100_000L) continue
            val tmp = File(modelsDir, "$name.tmp")
            try {
                context.assets.open("models/$name").use { input ->
                    FileOutputStream(tmp).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                        output.flush()
                    }
                }
                if (dst.exists()) dst.delete()
                if (!tmp.renameTo(dst)) {
                    tmp.copyTo(dst, overwrite = true)
                    tmp.delete()
                }
            } catch (_: Exception) {
                tmp.delete()
                allReady = false
            }
        }
        refreshInstalled()
        bundledReady = allReady
    }

    fun refreshInstalled() {
        val set = ModelCatalog.packs
            .filter { pack ->
                val f = File(modelsDir, uncompressedName(pack.fileName))
                f.exists() && f.length() > 1024
            }
            .map { it.id }
            .toSet()
        _installedIds.value = set
    }

    fun isInstalled(packId: String): Boolean = packId in _installedIds.value

    fun installedStorageMb(): Int {
        val total = modelsDir.listFiles()?.sumOf { it.length() } ?: 0L
        return ((total + 524_288L) / 1_048_576L).toInt()
    }

    suspend fun downloadPack(packId: String) = coroutineScope {
        val pack = ModelCatalog.findById(packId) ?: return@coroutineScope
        if (isInstalled(packId)) return@coroutineScope
        if (_downloads.value[packId] is DownloadState.Downloading) return@coroutineScope

        val myJob = coroutineContext[Job]
        if (myJob != null) activeJobs[packId] = myJob

        _downloads.update { it + (packId to DownloadState.Downloading(0f, 0L, pack.sizeBytes)) }

        try {
            withContext(Dispatchers.IO) {
                val gzTmp = File(modelsDir, "${pack.fileName}.part")
                val outTmp = File(modelsDir, "${uncompressedName(pack.fileName)}.tmp")
                val dst = File(modelsDir, uncompressedName(pack.fileName))
                var conn: HttpURLConnection? = null
                try {
                    var currentUrl = pack.downloadUrl
                    var redirects = 0
                    while (redirects < 6) {
                        conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 15_000
                            readTimeout = 30_000
                            instanceFollowRedirects = false
                            setRequestProperty("User-Agent", "aizer-android/0.1")
                        }
                        val code = conn.responseCode
                        if (code in 301..308) {
                            val loc = conn.getHeaderField("Location")
                            conn.disconnect()
                            if (loc.isNullOrBlank()) throw IllegalStateException("Бос redirect мекенжайы")
                            currentUrl = URL(URL(currentUrl), loc).toString()
                            redirects++
                            continue
                        }
                        if (code != HttpURLConnection.HTTP_OK) {
                            throw IllegalStateException("Сервер қатесі: HTTP $code")
                        }
                        break
                    }
                    val activeConn = conn ?: throw IllegalStateException("Қосылым жасалмады")
                    val total = activeConn.contentLengthLong.takeIf { it > 0 } ?: pack.sizeBytes
                    val acceptRanges = activeConn.getHeaderField("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true
                    val finalUrl = activeConn.url.toString()

                    val usedParallel = if (acceptRanges && total >= 2_000_000L) {
                        activeConn.disconnect()
                        conn = null
                        runCatching {
                            coroutineScope {
                                RandomAccessFile(gzTmp, "rw").use { it.setLength(total) }
                                val streams = 6
                                val chunk = (total + streams - 1L) / streams
                                val doneAtomic = AtomicLong(0L)
                                val lastEmitAtomic = AtomicLong(0L)
                                (0 until streams).mapNotNull { i ->
                                    val s = i * chunk
                                    if (s >= total) return@mapNotNull null
                                    val e = minOf(s + chunk - 1L, total - 1L)
                                    async(Dispatchers.IO) {
                                        var pos = s
                                        for (attempt in 0 until 2) {
                                            var c: HttpURLConnection? = null
                                            try {
                                                c = (URL(finalUrl).openConnection() as HttpURLConnection).apply {
                                                    connectTimeout = 15_000
                                                    readTimeout = 30_000
                                                    instanceFollowRedirects = true
                                                    setRequestProperty("User-Agent", "aizer-android/0.4")
                                                    setRequestProperty("Accept-Encoding", "identity")
                                                    setRequestProperty("Range", "bytes=$pos-$e")
                                                }
                                                val rc = c.responseCode
                                                if (rc != HttpURLConnection.HTTP_PARTIAL) {
                                                    throw IllegalStateException("HTTP $rc")
                                                }
                                                BufferedInputStream(c.inputStream, 64 * 1024).use { input ->
                                                    RandomAccessFile(gzTmp, "rw").use { raf ->
                                                        raf.seek(pos)
                                                        val buf = ByteArray(64 * 1024)
                                                        while (pos <= e) {
                                                            ensureActive()
                                                            val toRead = minOf(buf.size.toLong(), e - pos + 1L).toInt()
                                                            val r = input.read(buf, 0, toRead)
                                                            if (r == -1) break
                                                            raf.write(buf, 0, r)
                                                            pos += r
                                                            val d = doneAtomic.addAndGet(r.toLong())
                                                            val now = System.currentTimeMillis()
                                                            val prev = lastEmitAtomic.get()
                                                            if (now - prev >= 160L && lastEmitAtomic.compareAndSet(prev, now)) {
                                                                val p = (d.toFloat() / total.toFloat()).coerceIn(0f, 0.96f)
                                                                _downloads.update { it + (packId to DownloadState.Downloading(p, d, total)) }
                                                            }
                                                        }
                                                    }
                                                }
                                                if (pos > e) break
                                            } catch (ce: CancellationException) {
                                                throw ce
                                            } catch (ex: Exception) {
                                                if (attempt == 1) throw ex
                                            } finally {
                                                c?.disconnect()
                                            }
                                        }
                                    }
                                }.awaitAll()
                            }
                            true
                        }.getOrDefault(false)
                    } else false

                    if (!usedParallel) {
                        gzTmp.delete()
                        val fallbackConn = conn ?: (URL(finalUrl).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 15_000
                            readTimeout = 30_000
                            instanceFollowRedirects = true
                            setRequestProperty("User-Agent", "aizer-android/0.4")
                            setRequestProperty("Accept-Encoding", "identity")
                        }
                        conn = fallbackConn
                        var downloaded = 0L
                        var lastEmit = 0L
                        BufferedInputStream(fallbackConn.inputStream, 128 * 1024).use { input ->
                            FileOutputStream(gzTmp).use { output ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    ensureActive()
                                    val read = input.read(buf)
                                    if (read == -1) break
                                    output.write(buf, 0, read)
                                    downloaded += read
                                    val now = System.currentTimeMillis()
                                    if (now - lastEmit > 120 || downloaded >= total) {
                                        lastEmit = now
                                        val progress = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 0.96f)
                                        _downloads.update {
                                            it + (packId to DownloadState.Downloading(progress, downloaded, total))
                                        }
                                    }
                                }
                                output.flush()
                            }
                        }
                    }

                    // Gunzip downloaded pack atomically
                    FileInputStream(gzTmp).use { fis ->
                        GZIPInputStream(fis, 64 * 1024).use { gzIn ->
                            FileOutputStream(outTmp).use { out ->
                                gzIn.copyTo(out, bufferSize = 64 * 1024)
                                out.flush()
                            }
                        }
                    }
                    gzTmp.delete()
                    if (dst.exists()) dst.delete()
                    if (!outTmp.renameTo(dst)) {
                        outTmp.copyTo(dst, overwrite = true)
                        outTmp.delete()
                    }
                } catch (ce: CancellationException) {
                    gzTmp.delete()
                    outTmp.delete()
                    throw ce
                } finally {
                    conn?.disconnect()
                }
            }
            refreshInstalled()
            _downloads.update { it - packId }
        } catch (_: CancellationException) {
            _downloads.update { it - packId }
        } catch (e: Exception) {
            _downloads.update {
                it + (packId to DownloadState.Error(e.message ?: "Жүктеу сәтсіз аяқталды"))
            }
        } finally {
            activeJobs.remove(packId)
        }
    }

    fun cancelDownload(packId: String) {
        activeJobs[packId]?.cancel()
        activeJobs.remove(packId)
        ModelCatalog.findById(packId)?.let { pack ->
            File(modelsDir, "${pack.fileName}.part").delete()
            File(modelsDir, "${uncompressedName(pack.fileName)}.tmp").delete()
        }
        _downloads.update { it - packId }
    }

    fun deletePack(packId: String): Boolean {
        val pack = ModelCatalog.findById(packId) ?: return false
        if (pack.bundled) return false
        val deleted = File(modelsDir, uncompressedName(pack.fileName)).delete()
        refreshInstalled()
        return deleted
    }
}
