package kz.aizer.app

import android.app.Application
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kz.aizer.app.asr.FileTranscriber
import kz.aizer.app.asr.ModelManager
import kz.aizer.app.data.PreferencesStore
import kz.aizer.app.data.TranscriptHistoryStore
import kz.aizer.app.debug.CrashReporter
import kz.aizer.app.update.AppUpdater
import kz.aizer.app.update.UpdateCheckJobService

class AizerApp : Application() {
    private val bgErrorHandler = CoroutineExceptionHandler { _, _ -> }
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + bgErrorHandler)
    lateinit var modelManager: ModelManager
        private set
    lateinit var preferencesStore: PreferencesStore
        private set
    lateinit var appUpdater: AppUpdater
        private set
    lateinit var historyStore: TranscriptHistoryStore
        private set
    lateinit var fileTranscriber: FileTranscriber
        private set

    override fun onCreate() {
        CrashReporter.install(this)
        super.onCreate()
        instance = this
        modelManager = ModelManager(this)
        preferencesStore = PreferencesStore(this)
        appUpdater = AppUpdater(this)
        historyStore = TranscriptHistoryStore(this)
        fileTranscriber = FileTranscriber(this, modelManager, historyStore)
        appScope.launch {
            runCatching { modelManager.ensureBundledAssetsReady() }
            runCatching { appUpdater.cleanOldUpdates() }
            val settings = runCatching { preferencesStore.settingsFlow.first() }.getOrNull()
            if (settings != null) {
                if (settings.dailyUpdateNotifications) {
                    UpdateCheckJobService.schedule(this@AizerApp)
                } else {
                    UpdateCheckJobService.cancel(this@AizerApp)
                }
            }
        }
    }

    companion object {
        lateinit var instance: AizerApp
            private set
    }
}
