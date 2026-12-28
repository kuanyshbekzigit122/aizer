package kz.aizer.app.watcher

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Privacy-minimal AccessibilityService:
 * - canRetrieveWindowContent="false" (never reads screen text or UI trees)
 * - listens solely to TYPE_WINDOW_STATE_CHANGED to know whether TikTok or Instagram is active.
 */
class AppWatcherAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // Ignore transient system UI popups & our own overlay updates
        if (pkg == packageName || pkg == "com.android.systemui") return
        _foregroundPackage.value = pkg
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        _isConnected.value = false
        super.onDestroy()
    }

    companion object {
        val TIKTOK_PACKAGES = setOf(
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill",
            "com.zhiliaoapp.musically.go"
        )
        val INSTAGRAM_PACKAGES = setOf(
            "com.instagram.android",
            "com.instagram.lite"
        )

        private val _foregroundPackage = MutableStateFlow("")
        val foregroundPackage: StateFlow<String> = _foregroundPackage.asStateFlow()

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun isTikTok(pkg: String): Boolean = pkg in TIKTOK_PACKAGES
        fun isInstagram(pkg: String): Boolean = pkg in INSTAGRAM_PACKAGES

        fun shouldShowDotGrid(
            pkg: String,
            inTikTok: Boolean,
            inInstagram: Boolean,
            inAllApps: Boolean
        ): Boolean {
            if (inAllApps) return true
            return (inTikTok && isTikTok(pkg)) || (inInstagram && isInstagram(pkg))
        }

        fun isEnabledInSettings(context: Context): Boolean {
            val expected = ComponentName(context, AppWatcherAccessibilityService::class.java).flattenToString()
            val setting = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(setting)
            while (splitter.hasNext()) {
                if (splitter.next().equals(expected, ignoreCase = true)) return true
            }
            return false
        }
    }
}
