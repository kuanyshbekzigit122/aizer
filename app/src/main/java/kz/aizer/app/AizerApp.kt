package kz.aizer.app

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kz.aizer.app.asr.ModelManager
import kz.aizer.app.data.PreferencesStore
import kz.aizer.app.update.AppUpdater

class AizerApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var modelManager: ModelManager
        private set
    lateinit var preferencesStore: PreferencesStore
        private set
    lateinit var appUpdater: AppUpdater
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        modelManager = ModelManager(this)
        preferencesStore = PreferencesStore(this)
        appUpdater = AppUpdater(this)
        appScope.launch {
            modelManager.ensureBundledAssetsReady()
            appUpdater.cleanOldUpdates()
        }
    }

    companion object {
        lateinit var instance: AizerApp
            private set
    }
}
