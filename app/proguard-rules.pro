# Keep JNI bridge & native entrypoints intact
-keep class kz.aizer.app.asr.TinyAsrNative { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep Android entrypoints
-keep class kz.aizer.app.AizerApp { *; }
-keep class kz.aizer.app.MainActivity { *; }
-keep class kz.aizer.app.overlay.OverlayService { *; }
-keep class kz.aizer.app.overlay.MediaProjectionConsentActivity { *; }
-keep class kz.aizer.app.watcher.AppWatcherAccessibilityService { *; }
-keep class kz.aizer.app.update.UpdateCheckJobService { *; }
-keep class kz.aizer.app.widget.AizerWidgetProvider { *; }
-keep class kz.aizer.app.debug.CrashReporter { *; }

# Keep DataStore / Kotlin reflection warnings quiet
-dontwarn java.lang.instrument.**
-dontwarn sun.misc.Unsafe
