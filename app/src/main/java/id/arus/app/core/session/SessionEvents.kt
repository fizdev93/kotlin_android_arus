package id.arus.app.core.session

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Raised when the backend refuses to refresh the session; the app then signs the user out. */
@Singleton
class SessionEvents @Inject constructor() {
    private val expiredEvents = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    val expired: SharedFlow<Unit> = expiredEvents.asSharedFlow()

    fun notifyExpired() {
        expiredEvents.tryEmit(Unit)
    }
}
