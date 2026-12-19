package id.arus.app.core.push

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** A push that arrived while the app was on screen. */
data class PushMessage(val title: String, val body: String)

/**
 * Pushes received in the foreground (web: onMessageListener on the Dashboard): the app shows them
 * in a snackbar and Beranda reloads its unread count.
 */
@Singleton
class PushEvents @Inject constructor() {
    private val flow = MutableSharedFlow<PushMessage>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val messages: SharedFlow<PushMessage> = flow.asSharedFlow()

    fun emit(message: PushMessage) {
        flow.tryEmit(message)
    }
}

/** Whether the app already asked for the notification permission (Android 13+): it asks once. */
interface PushPermissionStore {
    fun asked(): Boolean
    fun markAsked()
}

class PrefsPushPermissionStore @Inject constructor(@ApplicationContext context: Context) : PushPermissionStore {
    private val prefs = context.getSharedPreferences("push", Context.MODE_PRIVATE)

    override fun asked(): Boolean = prefs.getBoolean(KEY, false)

    override fun markAsked() {
        prefs.edit().putBoolean(KEY, true).apply()
    }

    private companion object {
        const val KEY = "permission_asked"
    }
}
