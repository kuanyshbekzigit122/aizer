package kz.aizer.app.debug

import android.content.Context
import android.content.Intent
import android.os.Build
import kz.aizer.app.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lightweight local crash recorder: persists the last uncaught stack trace so users without
 * adb/USB can immediately view, copy, or share the exact cause on next launch.
 */
object CrashReporter {
    private const val DIR_NAME = "crash"
    private const val FILE_NAME = "last_crash.txt"

    fun install(context: Context) {
        val appCtx = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val report = buildReport(thread.name, throwable)
                val dir = File(appCtx.filesDir, DIR_NAME).apply { mkdirs() }
                File(dir, FILE_NAME).writeText(report, Charsets.UTF_8)
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun readLastCrash(context: Context): String? {
        return runCatching {
            val f = File(File(context.filesDir, DIR_NAME), FILE_NAME)
            if (f.exists() && f.length() > 0L) f.readText(Charsets.UTF_8) else null
        }.getOrNull()
    }

    fun clear(context: Context) {
        runCatching {
            File(File(context.filesDir, DIR_NAME), FILE_NAME).delete()
        }
    }

    fun shareCrash(context: Context, text: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "aizer v${BuildConfig.VERSION_NAME} crash log")
                putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(
                Intent.createChooser(intent, "Қате логын жіберу").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    private fun buildReport(threadName: String, t: Throwable): String {
        val sw = StringWriter()
        t.printStackTrace(PrintWriter(sw))
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        return buildString {
            appendLine("aizer v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Time: $ts")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Thread: $threadName")
            appendLine("Error: ${t::class.java.name}: ${t.message}")
            appendLine()
            append(sw.toString().take(12_000))
        }
    }
}
