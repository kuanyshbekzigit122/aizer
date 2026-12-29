package kz.aizer.app.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kz.aizer.app.AizerApp
import kz.aizer.app.MainActivity
import kz.aizer.app.R

/**
 * Lightweight daily background update checker built on Android's native JobScheduler
 * (zero WorkManager dependency overhead). Notifies when a newer GitHub Release exists.
 */
class UpdateCheckJobService : JobService() {

    private val jobScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var runningJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        runningJob = jobScope.launch {
            var shouldRetry = false
            try {
                val app = applicationContext as? AizerApp ?: return@launch
                val settings = app.preferencesStore.settingsFlow.first()
                if (!settings.dailyUpdateNotifications || settings.updateSourceUrl.isBlank()) {
                    return@launch
                }
                val checker = AppUpdater(applicationContext)
                checker.checkForUpdate(settings.updateSourceUrl, silent = true)
                val avail = checker.state.value as? UpdateUiState.Available ?: return@launch
                app.appUpdater.markAvailable(avail.info)

                val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val lastNotified = prefs.getInt(KEY_LAST_NOTIFIED_CODE, 0)
                if (avail.info.versionCode > lastNotified && canPostNotifications()) {
                    postUpdateNotification(avail.info)
                    prefs.edit().putInt(KEY_LAST_NOTIFIED_CODE, avail.info.versionCode).apply()
                }
            } catch (_: Exception) {
                shouldRetry = true
            } finally {
                jobFinished(params, shouldRetry)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        runningJob?.cancel()
        return true
    }

    override fun onDestroy() {
        jobScope.cancel()
        super.onDestroy()
    }

    private fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    private fun postUpdateNotification(info: UpdateInfo) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "aizer жаңартулары",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "GitHub Releases-тегі жаңа нұсқа туралы хабарлама"
            }
            nm.createNotificationChannel(ch)
        }
        val tapIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_OPEN_UPDATES, true)
        }
        val pi = PendingIntent.getActivity(
            this,
            NOTIF_ID,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val preview = info.notes.lineSequence().firstOrNull { it.isNotBlank() }?.take(90)
            ?: "Бір батырмамен қолданба ішінен жаңартуға болады."
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("aizer v${info.versionName} шықты")
            .setContentText(preview)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIF_ID, notif)
    }

    companion object {
        private const val JOB_ID = 4010
        private const val NOTIF_ID = 4011
        private const val CHANNEL_ID = "aizer_updates"
        private const val PREFS_NAME = "aizer_update_prefs"
        private const val KEY_LAST_NOTIFIED_CODE = "last_notified_version_code"
        private const val PERIOD_MS = 24L * 60L * 60L * 1000L

        fun schedule(context: Context) {
            runCatching {
                val js = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
                val exists = js.allPendingJobs.any { it.id == JOB_ID }
                if (exists) return
                val info = JobInfo.Builder(JOB_ID, ComponentName(context, UpdateCheckJobService::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(PERIOD_MS)
                    .setPersisted(false)
                    .build()
                js.schedule(info)
            }
        }

        fun cancel(context: Context) {
            runCatching {
                val js = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
                js.cancel(JOB_ID)
            }
        }
    }
}
