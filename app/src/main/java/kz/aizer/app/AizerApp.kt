package kz.aizer.app

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kz.aizer.app.asr.FileTranscriber
import kz.aizer.app.asr.ModelManager
import kz.aizer.app.data.PreferencesStore
import kz.aizer.app.data.TranscriptHistoryStore
import kz.aizer.app.update.AppUpdater
import kz.aizer.app.update.UpdateCheckJobService

class AizerApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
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
        super.onCreate()
        instance = this
        modelManager = ModelManager(this)
        preferencesStore = PreferencesStore(this)
        appUpdater = AppUpdater(this)
        historyStore = TranscriptHistoryStore(this)
        fileTranscriber = FileTranscriber(this, modelManager, historyStore)
        appScope.launch {
            modelManager.ensureBundledAssetsReady()
            appUpdater.cleanOldUpdates()
            val settings = preferencesStore.settingsFlow.first()
            if (settings.dailyUpdateNotifications) {
                UpdateCheckJobService.schedule(this@AizerApp)
            } else {
                UpdateCheckJobService.cancel(this@AizerApp)
            }
        }
    }

    companion object {
        lateinit var instance: AizerApp
            private set
    }
}
