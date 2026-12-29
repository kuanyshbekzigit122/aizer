package kz.aizer.app.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kz.aizer.app.BuildConfig
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong

data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val notes: String = "",
    val expectedSha256: String? = null,
    val liteApkUrl: String? = null,
    val liteExpectedSha256: String? = null
)

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data object UpToDate : UpdateUiState
    data class Available(val info: UpdateInfo) : UpdateUiState
    data class Downloading(
        val info: UpdateInfo,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Long = 0L
    ) : UpdateUiState
    data class ReadyToInstall(val info: UpdateInfo, val apkFile: File) : UpdateUiState
    data class NeedsInstallPermission(val info: UpdateInfo) : UpdateUiState
    data class Error(val message: String) : UpdateUiState
}

/**
 * Self-update engine supporting BOTH:
 * 1) Custom update.json URL (with optional liteApkUrl/liteSha256 for ~4 MB model-less updates).
 * 2) GitHub Releases API (or shorthand "owner/repo"), auto-detecting *-lite.apk alongside full APK.
 *
 * Uses multi-stream HTTP Range parallel download (up to 8 concurrent connections) to bypass
 * single-connection CDN throttling, with SHA-256 + packageName + versionCode verification.
 */
class AppUpdater(private val context: Context) {

    private val updatesDir: File = File(context.cacheDir, "updates").apply { mkdirs() }

    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    fun cleanOldUpdates() {
        updatesDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    fun resetState() {
        _state.value = UpdateUiState.Idle
    }

    fun markAvailable(info: UpdateInfo) {
        _state.value = UpdateUiState.Available(info)
    }

    /** Accepts "owner/repo", github.com/<owner>/<repo>, GitHub API URL, or a direct update.json URL. */
    fun normalizeFeedUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$").matches(trimmed)) {
            return "https://api.github.com/repos/$trimmed/releases/latest"
        }
        val ghRepoMatch = Regex("^https?://github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+?)(?:/.*)?$").find(trimmed)
        if (ghRepoMatch != null && !trimmed.contains("/releases/download/") && !trimmed.endsWith(".json")) {
            val owner = ghRepoMatch.groupValues[1]
            val repo = ghRepoMatch.groupValues[2].removeSuffix(".git")
            return "https://api.github.com/repos/$owner/$repo/releases/latest"
        }
        return trimmed
    }

    suspend fun checkForUpdate(rawUrl: String, silent: Boolean = false) {
        val url = normalizeFeedUrl(rawUrl)
        if (url.isEmpty()) {
            if (!silent) _state.value = UpdateUiState.Error("Алдымен жаңарту көзін (URL немесе GitHub owner/repo) енгізіңіз")
            return
        }
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            if (!silent) _state.value = UpdateUiState.Error("URL https:// немесе owner/repo форматында болуы керек")
            return
        }

        if (!silent) _state.value = UpdateUiState.Checking
        try {
            val info = withContext(Dispatchers.IO) {
                val body = fetchText(url)
                parseUpdateJson(body)
            }
            if (info == null) {
                if (!silent) _state.value = UpdateUiState.Error("Жаңарту файлында APK сілтемесі табылмады")
                return
            }
            if (info.versionCode > BuildConfig.VERSION_CODE) {
                _state.value = UpdateUiState.Available(info)
            } else if (!silent) {
                _state.value = UpdateUiState.UpToDate
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            if (!silent) _state.value = UpdateUiState.Error(e.message ?: "Сервермен байланыс сәтсіз")
        }
    }

    suspend fun downloadAndInstall(info: UpdateInfo, preferLite: Boolean = false) {
        if (!canInstallPackages()) {
            _state.value = UpdateUiState.NeedsInstallPermission(info)
            return
        }
        val targetUrl = if (preferLite && !info.liteApkUrl.isNullOrBlank()) info.liteApkUrl else info.apkUrl
        val targetSha = if (preferLite && !info.liteApkUrl.isNullOrBlank()) info.liteExpectedSha256 else info.expectedSha256

        _state.value = UpdateUiState.Downloading(info, 0f, 0L, 0L, 0L)
        try {
            val apkFile = withContext(Dispatchers.IO) {
                downloadApkVerified(info, targetUrl, targetSha)
            }
            _state.value = UpdateUiState.ReadyToInstall(info, apkFile)
            launchInstaller(apkFile)
        } catch (ce: CancellationException) {
            _state.value = UpdateUiState.Available(info)
            throw ce
        } catch (e: Exception) {
            _state.value = UpdateUiState.Error(e.message ?: "Жүктеу сәтсіз аяқталды")
        }
    }

    fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    }

    fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun launchInstaller(apkFile: File) {
        if (!apkFile.exists()) {
            _state.value = UpdateUiState.Error("APK файлы табылмады")
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    private fun fetchText(urlStr: String): String {
        val conn = openWithRedirects(urlStr, accept = "application/vnd.github+json, application/json")
        return try {
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun parseUpdateJson(jsonStr: String): UpdateInfo? {
        val obj = JSONObject(jsonStr)
        // Format 1: custom update.json
        if (obj.has("apkUrl")) {
            val apkUrl = obj.optString("apkUrl").trim()
            if (apkUrl.isEmpty()) return null
            val vCode = obj.optInt("versionCode", 0)
            val vName = obj.optString("versionName", "$vCode")
            val sha = obj.optString("sha256").trim().lowercase().takeIf { it.length == 64 }
            val notes = obj.optString("notes", "")
            val liteUrl = obj.optString("liteApkUrl").trim().takeIf { it.startsWith("http") }
            val liteSha = obj.optString("liteSha256").trim().lowercase().takeIf { it.length == 64 }
            return UpdateInfo(vCode, vName, apkUrl, notes, sha, liteUrl, liteSha)
        }
        // Format 2: GitHub Releases API (supports optional *-lite.apk alongside full APK)
        if (obj.has("assets")) {
            val tag = obj.optString("tag_name").removePrefix("v").removePrefix("V").trim()
            val body = obj.optString("body", "").trim()
            val assets = obj.optJSONArray("assets") ?: return null
            var fullUrl: String? = null
            var fullSha: String? = null
            var liteUrl: String? = null
            var liteSha: String? = null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                val dl = asset.optString("browser_download_url").trim()
                if (dl.isEmpty()) continue
                val sha = asset.optString("digest", "").removePrefix("sha256:").trim().lowercase().takeIf { it.length == 64 }
                if (name.contains("-lite", ignoreCase = true)) {
                    liteUrl = dl
                    liteSha = sha
                } else {
                    fullUrl = dl
                    fullSha = sha
                }
            }
            val chosenFull = fullUrl ?: liteUrl ?: return null
            val chosenSha = if (fullUrl != null) fullSha else liteSha
            val inferredCode = inferVersionCodeFromTag(tag)
            return UpdateInfo(
                versionCode = inferredCode,
                versionName = tag.ifBlank { "жаңа" },
                apkUrl = chosenFull,
                notes = body,
                expectedSha256 = chosenSha,
                liteApkUrl = liteUrl,
                liteExpectedSha256 = liteSha
            )
        }
        return null
    }

    private fun inferVersionCodeFromTag(tag: String): Int {
        val nums = Regex("\\d+").findAll(tag).mapNotNull { it.value.toIntOrNull() }.toList()
        if (nums.isEmpty()) return BuildConfig.VERSION_CODE
        val cur = Regex("\\d+").findAll(BuildConfig.VERSION_NAME).mapNotNull { it.value.toIntOrNull() }.toList()
        val cmp = compareSemver(nums, cur)
        return if (cmp > 0) BuildConfig.VERSION_CODE + 1 else BuildConfig.VERSION_CODE
    }

    private fun compareSemver(a: List<Int>, b: List<Int>): Int {
        val n = maxOf(a.size, b.size)
        for (i in 0 until n) {
            val av = a.getOrElse(i) { 0 }
            val bv = b.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        return 0
    }

    private data class RemoteProbe(val finalUrl: String, val contentLength: Long, val supportsRanges: Boolean)

    private fun probeRemote(initialUrl: String): RemoteProbe {
        var current = initialUrl
        var redirects = 0
        while (redirects < 6) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = 15_000
                readTimeout = 20_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "aizer-android/${BuildConfig.VERSION_NAME}")
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("Accept-Encoding", "identity")
            }
            val code = conn.responseCode
            if (code in 301..308) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Бос redirect сілтемесі")
                current = URL(URL(current), loc).toString()
                redirects++
                continue
            }
            val len = conn.contentLengthLong.coerceAtLeast(0L)
            val ranges = conn.getHeaderField("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true
            conn.disconnect()
            if (code in 200..299) {
                return RemoteProbe(current, len, ranges)
            }
            return RemoteProbe(current, 0L, false)
        }
        throw IllegalStateException("Redirect тым көп")
    }

    private suspend fun downloadApkVerified(
        info: UpdateInfo,
        targetUrl: String,
        expectedSha256: String?
    ): File {
        updatesDir.mkdirs()
        val partFile = File(updatesDir, "aizer-update.apk.part")
        val finalFile = File(updatesDir, "aizer-update.apk")
        partFile.delete()

        val probe = runCatching { probeRemote(targetUrl) }.getOrNull()
        val usedParallel = if (probe != null && probe.supportsRanges && probe.contentLength >= 512_000L) {
            runCatching {
                downloadParallelRanges(info, probe.finalUrl, probe.contentLength, partFile)
                true
            }.getOrDefault(false)
        } else false

        if (!usedParallel) {
            partFile.delete()
            downloadSingleStream(info, probe?.finalUrl ?: targetUrl, partFile)
        }

        // Verify SHA-256 by streaming finished file
        if (!expectedSha256.isNullOrBlank()) {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(partFile).use { fis ->
                val buf = ByteArray(128 * 1024)
                while (true) {
                    val r = fis.read(buf)
                    if (r == -1) break
                    md.update(buf, 0, r)
                }
            }
            val actualSha = md.digest().joinToString("") { "%02x".format(it) }
            if (!actualSha.equals(expectedSha256, ignoreCase = true)) {
                partFile.delete()
                throw IllegalStateException("APK бүтіндігі (SHA-256) сәйкес келмеді")
            }
        }

        // Verify archive belongs to kz.aizer.app and is strictly newer
        @Suppress("DEPRECATION")
        val pkgInfo = context.packageManager.getPackageArchiveInfo(
            partFile.absolutePath,
            PackageManager.GET_META_DATA
        ) ?: run {
            partFile.delete()
            throw IllegalStateException("Жүктелген APK файлы бүлінген")
        }
        if (pkgInfo.packageName != context.packageName) {
            partFile.delete()
            throw IllegalStateException("Бұл файл aizer қолданбасына тиесілі емес")
        }
        val newCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }
        if (newCode <= BuildConfig.VERSION_CODE.toLong()) {
            partFile.delete()
            throw IllegalStateException("Бұл нұсқа қазіргі нұсқадан жаңа емес")
        }

        if (finalFile.exists()) finalFile.delete()
        if (!partFile.renameTo(finalFile)) {
            partFile.copyTo(finalFile, overwrite = true)
            partFile.delete()
        }
        return finalFile
    }

    private suspend fun downloadParallelRanges(
        info: UpdateInfo,
        finalUrl: String,
        totalBytes: Long,
        partFile: File
    ) = coroutineScope {
        RandomAccessFile(partFile, "rw").use { it.setLength(totalBytes) }

        val streams = if (totalBytes >= 4_000_000L) 8 else 4
        val chunkSize = (totalBytes + streams - 1L) / streams
        val downloaded = AtomicLong(0L)
        val lastEmitMs = AtomicLong(0L)
        val startMs = System.currentTimeMillis()

        val tasks = (0 until streams).mapNotNull { idx ->
            val start = idx * chunkSize
            if (start >= totalBytes) return@mapNotNull null
            val end = minOf(start + chunkSize - 1L, totalBytes - 1L)
            async(Dispatchers.IO) {
                downloadRangeWithRetry(
                    finalUrl = finalUrl,
                    start = start,
                    end = end,
                    partFile = partFile,
                    downloaded = downloaded,
                    totalBytes = totalBytes,
                    startMs = startMs,
                    lastEmitMs = lastEmitMs,
                    info = info
                )
            }
        }
        tasks.awaitAll()
        val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(1L)) / 1000.0
        _state.value = UpdateUiState.Downloading(
            info = info,
            progress = 1f,
            downloadedBytes = totalBytes,
            totalBytes = totalBytes,
            speedBytesPerSec = (totalBytes / elapsedSec).toLong()
        )
    }

    private fun downloadRangeWithRetry(
        finalUrl: String,
        start: Long,
        end: Long,
        partFile: File,
        downloaded: AtomicLong,
        totalBytes: Long,
        startMs: Long,
        lastEmitMs: AtomicLong,
        info: UpdateInfo
    ) {
        var pos = start
        var lastError: Exception? = null
        for (attempt in 0 until 3) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(finalUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "aizer-android/${BuildConfig.VERSION_NAME}")
                    setRequestProperty("Accept", "application/octet-stream")
                    setRequestProperty("Accept-Encoding", "identity")
                    setRequestProperty("Range", "bytes=$pos-$end")
                }
                val code = conn.responseCode
                if (code != HttpURLConnection.HTTP_PARTIAL) {
                    throw IllegalStateException("Range HTTP $code")
                }
                BufferedInputStream(conn.inputStream, 64 * 1024).use { input ->
                    RandomAccessFile(partFile, "rw").use { raf ->
                        raf.seek(pos)
                        val buf = ByteArray(64 * 1024)
                        while (pos <= end) {
                            val toRead = minOf(buf.size.toLong(), end - pos + 1L).toInt()
                            val r = input.read(buf, 0, toRead)
                            if (r == -1) break
                            raf.write(buf, 0, r)
                            pos += r
                            val done = downloaded.addAndGet(r.toLong())
                            val now = System.currentTimeMillis()
                            val prev = lastEmitMs.get()
                            if (now - prev >= 180L && lastEmitMs.compareAndSet(prev, now)) {
                                val elapsedSec = ((now - startMs).coerceAtLeast(1L)) / 1000.0
                                val speed = (done / elapsedSec).toLong()
                                val progress = (done.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
                                _state.value = UpdateUiState.Downloading(info, progress, done, totalBytes, speed)
                            }
                        }
                    }
                }
                if (pos > end) return
                lastError = IllegalStateException("Бөлік толық жүктелмеді")
            } catch (e: Exception) {
                lastError = e
                if (attempt == 2) throw e
            } finally {
                conn?.disconnect()
            }
        }
        if (lastError != null) throw lastError
    }

    private fun downloadSingleStream(info: UpdateInfo, url: String, partFile: File) {
        val conn = openWithRedirects(url, accept = "application/octet-stream")
        try {
            val total = conn.contentLengthLong.coerceAtLeast(0L)
            var downloaded = 0L
            var lastEmit = 0L
            val startMs = System.currentTimeMillis()
            BufferedInputStream(conn.inputStream, 128 * 1024).use { input ->
                FileOutputStream(partFile).use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        output.write(buf, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit > 180L || (total > 0 && downloaded >= total)) {
                            lastEmit = now
                            val elapsedSec = ((now - startMs).coerceAtLeast(1L)) / 1000.0
                            val speed = (downloaded / elapsedSec).toLong()
                            val progress = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                            _state.value = UpdateUiState.Downloading(info, progress, downloaded, total, speed)
                        }
                    }
                    output.flush()
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun openWithRedirects(initialUrl: String, accept: String): HttpURLConnection {
        var current = initialUrl
        var redirects = 0
        while (redirects < 6) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "aizer-android/${BuildConfig.VERSION_NAME}")
                setRequestProperty("Accept", accept)
                setRequestProperty("Accept-Encoding", "identity")
            }
            val code = conn.responseCode
            if (code in 301..308) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Бос redirect сілтемесі")
                current = URL(URL(current), loc).toString()
                redirects++
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IllegalStateException("Сервер қатесі: HTTP $code")
            }
            return conn
        }
        throw IllegalStateException("Redirect тым көп")
    }
}
