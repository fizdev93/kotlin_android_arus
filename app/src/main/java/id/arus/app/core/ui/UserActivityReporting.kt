package id.arus.app.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Reports user activity to the idle logout (core/session/UserActivity). MainActivity provides it
 * and sees the input of its own window only; this covers what it cannot see.
 */
val LocalUserActivity = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * For the content of a dialog or sheet: those are windows of their own, whose touches never pass
 * through MainActivity. Only watches the touches, never consumes them.
 */
fun Modifier.reportsUserActivity(): Modifier = composed {
    val report = LocalUserActivity.current
    pointerInput(report) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial)
                report()
            }
        }
    }
}

/**
 * For a text field's onValueChange: the soft keyboard is another app's window, so typing reaches
 * the app as text, not as touches or keys MainActivity sees.
 */
@Composable
fun <T> reportingUserActivity(onValueChange: (T) -> Unit): (T) -> Unit {
    val report = LocalUserActivity.current
    return { value ->
        report()
        onValueChange(value)
    }
}
