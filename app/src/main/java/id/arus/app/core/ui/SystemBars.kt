package id.arus.app.core.ui

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * White status bar icons over a dark picture (login photo, dashboard header) while a screen that
 * asks for them is on screen; dark icons again once none is.
 *
 * Counted rather than "restore the previous value": during a navigation transition the next screen
 * starts before the last one leaves, so a restore would undo the new screen's choice.
 */
@Composable
fun LightStatusBarIcons() {
    val view = LocalView.current
    if (view.isInEditMode) return
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        lightIconRequests++
        controller?.isAppearanceLightStatusBars = false
        onDispose {
            lightIconRequests--
            if (lightIconRequests == 0) controller?.isAppearanceLightStatusBars = true
        }
    }
}

/** Screens on screen that want white status bar icons (main thread only). */
private var lightIconRequests = 0
