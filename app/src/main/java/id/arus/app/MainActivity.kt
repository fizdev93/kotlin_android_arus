package id.arus.app

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import dagger.hilt.android.AndroidEntryPoint
import id.arus.app.core.push.PushOpenRequests
import id.arus.app.core.push.pushTargetFrom
import id.arus.app.core.session.UserActivity
import id.arus.app.core.ui.LocalUserActivity
import id.arus.app.core.ui.theme.ArusTheme
import id.arus.app.ui.ArusAppRoot
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    /** Feeds the idle logout (web: the document's mousedown, keydown, scroll, touchstart... listeners). */
    @Inject
    lateinit var userActivity: UserActivity

    /** Where a tapped push notification leads; the app opens it once the user is at Beranda. */
    @Inject
    lateinit var pushOpenRequests: PushOpenRequests

    override fun onStop() {
        super.onStop()
        userActivity.save()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        userActivity.onInteraction()
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        userActivity.onInteraction()
        return super.dispatchKeyEvent(event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openPush(intent)
    }

    private fun openPush(intent: Intent?) {
        val extras = intent?.extras ?: return
        // The activity is exported: an extra another app put there must not crash it (unparcelling).
        val data = try {
            extras.keySet().associateWith { extras.getString(it) }
        } catch (e: RuntimeException) {
            return
        }
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        pushTargetFrom(data, fromHistory)?.let(pushOpenRequests::open)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The PIN, balance, amounts and bank account must not land in screenshots, recordings or Recents.
        // Debug builds keep them, for development and testing.
        if (!BuildConfig.DEBUG) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (savedInstanceState == null) openPush(intent) // Not again when the activity is recreated.
        enableEdgeToEdge()
        setContent {
            ArusTheme {
                CompositionLocalProvider(LocalUserActivity provides userActivity::onInteraction) {
                    ArusAppRoot()
                }
            }
        }
    }
}
