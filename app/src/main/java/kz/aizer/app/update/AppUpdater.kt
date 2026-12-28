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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kz.aizer.app.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val notes: String = "",
    val expectedSha256: String? = null
)

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data object UpToDate : UpdateUiState
    data class Available(val info: UpdateInfo) : UpdateUiState
    data class Downloading(val info: UpdateInfo, val progress: Float, val downloadedBytes: Long, val totalBytes: Long) : UpdateUiState
    data class ReadyToInstall(val info: UpdateInfo, val apkFile: File) : UpdateUiState
    data class NeedsInstallPermission(val info: UpdateInfo) : UpdateUiState
    data class Error(val message: String) : UpdateUiState
}

/**
 * Self-update engine supporting BOTH:
 * 1) A simple update.json URL:
 *    {"versionCode": 4, "versionName": "0.3.0", "apkUrl": "https://.../aizer.apk", "sha256": "...", "notes": "..."}
 * 2) GitHub Releases API (or shorthand "owner/repo"):
 *    https://api.github.com/repos/<owner>/<repo>/releases/latest
 *
 * Verifies package ID, strictly higher versionCode, optional SHA-256, and hands the APK to
 * Android's native PackageInstaller via FileProvider (Android enforces matching signing cert).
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

    suspend fun downloadAndInstall(info: UpdateInfo) {
        if (!canInstallPackages()) {
            _state.value = UpdateUiState.NeedsInstallPermission(info)
            return
        }
        _state.value = UpdateUiState.Downloading(info, 0f, 0L, 0L)
        try {
            val apkFile = withContext(Dispatchers.IO) {
                downloadApkVerified(info)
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
            return UpdateInfo(vCode, vName, apkUrl, notes, sha)
        }
        // Format 2: GitHub Releases API
        if (obj.has("assets")) {
            val tag = obj.optString("tag_name").removePrefix("v").removePrefix("V").trim()
            val body = obj.optString("body", "").trim()
            val assets = obj.optJSONArray("assets") ?: return null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                val dl = asset.optString("browser_download_url").trim()
                if (dl.isEmpty()) continue
                val digestRaw = asset.optString("digest", "")
                val sha = digestRaw.removePrefix("sha256:").trim().lowercase().takeIf { it.length == 64 }
                val inferredCode = inferVersionCodeFromTag(tag)
                return UpdateInfo(
                    versionCode = inferredCode,
                    versionName = tag.ifBlank { "жаңа" },
                    apkUrl = dl,
                    notes = body,
                    expectedSha256 = sha
                )
            }
        }
        return null
    }

    /** Maps semver tags like "0.3.0" -> 300 or "1.2.4" -> 10204 when versionCode isn't explicitly given. */
    private fun inferVersionCodeFromTag(tag: String): Int {
        val nums = Regex("\\d+").findAll(tag).mapNotNull { it.value.toIntOrNull() }.toList()
        if (nums.isEmpty()) return BuildConfig.VERSION_CODE
        // Also compare cleanly with current semver string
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

    private fun downloadApkVerified(info: UpdateInfo): File {
        updatesDir.mkdirs()
        val partFile = File(updatesDir, "aizer-update.apk.part")
        val finalFile = File(updatesDir, "aizer-update.apk")
        partFile.delete()

        val conn = openWithRedirects(info.apkUrl, accept = "application/octet-stream")
        val md = MessageDigest.getInstance("SHA-256")
        try {
            val total = conn.contentLengthLong.coerceAtLeast(0L)
            var downloaded = 0L
            var lastEmit = 0L
            conn.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        output.write(buf, 0, read)
                        md.update(buf, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit > 120L || (total > 0 && downloaded >= total)) {
                            lastEmit = now
                            val progress = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                            _state.value = UpdateUiState.Downloading(info, progress, downloaded, total)
                        }
                    }
                    output.flush()
                }
            }
        } finally {
            conn.disconnect()
        }

        // Verify SHA-256 if provided
        if (!info.expectedSha256.isNullOrBlank()) {
            val actualSha = md.digest().joinToString("") { "%02x".format(it) }
            if (!actualSha.equals(info.expectedSha256, ignoreCase = true)) {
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
