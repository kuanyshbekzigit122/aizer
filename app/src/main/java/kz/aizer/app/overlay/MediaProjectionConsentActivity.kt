package kz.aizer.app.overlay

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.core.content.ContextCompat

/**
 * Translucent trampoline Activity that obtains the one-time Android MediaProjection consent
 * required for AudioPlaybackCapture (TikTok / Instagram / YouTube internal audio).
 */
class MediaProjectionConsentActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mgr.createScreenCaptureIntent(), REQ_MEDIA_PROJECTION)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_MEDIA_PROJECTION) {
            if (resultCode == RESULT_OK && data != null) {
                val svcIntent = Intent(this, OverlayService::class.java).apply {
                    action = OverlayService.ACTION_START_INTERNAL_PROJECTION
                    putExtra(OverlayService.EXTRA_PROJECTION_CODE, resultCode)
                    putExtra(OverlayService.EXTRA_PROJECTION_DATA, data)
                }
                ContextCompat.startForegroundService(this, svcIntent)
            } else {
                val svcIntent = Intent(this, OverlayService::class.java).apply {
                    action = OverlayService.ACTION_PROJECTION_DENIED
                }
                startService(svcIntent)
            }
        }
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        private const val REQ_MEDIA_PROJECTION = 4401

        fun launch(context: Context) {
            val intent = Intent(context, MediaProjectionConsentActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            context.startActivity(intent)
        }
    }
}
