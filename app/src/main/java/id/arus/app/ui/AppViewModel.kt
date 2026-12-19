package id.arus.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.arus.app.core.push.PushEvents
import id.arus.app.core.push.PushMessage
import id.arus.app.core.push.PushOpenRequests
import id.arus.app.core.push.PushTarget
import id.arus.app.core.session.IdleWatch
import id.arus.app.core.session.SessionEvents
import id.arus.app.core.session.SessionStore
import id.arus.app.core.session.UserActivity
import id.arus.app.feature.auth.AuthService
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.withIndex
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class AppViewModel @Inject constructor(
    sessionStore: SessionStore,
    sessionEvents: SessionEvents,
    private val authService: AuthService,
    private val idleWatch: IdleWatch,
    private val userActivity: UserActivity,
    private val pushOpenRequests: PushOpenRequests = PushOpenRequests(),
    pushEvents: PushEvents = PushEvents(),
) : ViewModel() {

    private val startDestinationState = MutableStateFlow<Any?>(null)

    /** Null until the stored session has been read. */
    val startDestination: StateFlow<Any?> = startDestinationState.asStateFlow()

    private val sessionExpiredEvents = Channel<Unit>(Channel.CONFLATED)
    val sessionExpired: Flow<Unit> = sessionExpiredEvents.receiveAsFlow()

    private val idleWarningState = MutableStateFlow<Long?>(null)

    /** Time left before the idle logout while its warning shows (web: IdleLogoutGuard); null otherwise. */
    val idleWarningRemainingMs: StateFlow<Long?> = idleWarningState.asStateFlow()

    private val idleLoggedOutEvents = Channel<IdleLogout>(Channel.CONFLATED)

    /** The idle logout signed the user out: open the login. */
    val idleLoggedOut: Flow<IdleLogout> = idleLoggedOutEvents.receiveAsFlow()

    private val idleWake = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var loggingOut = false

    /** A tapped push notification waiting for a signed-in user to reach Beranda. */
    val pendingPush: StateFlow<PushTarget?> = pushOpenRequests.pending

    /** Pushes that arrived while the app was on screen, shown in a snackbar. */
    val pushMessages: SharedFlow<PushMessage> = pushEvents.messages

    /** Takes [pendingPush] to open it. */
    fun consumePush(): PushTarget? = pushOpenRequests.consume()

    init {
        viewModelScope.launch {
            val session = sessionStore.session.first()
            startDestinationState.value = when {
                !session.isLoggedIn -> LoginRoute
                session.isVerified -> HomeRoute
                else -> VerificationRoute // As the web: an unverified user always lands on the verification.
            }
        }
        viewModelScope.launch {
            sessionEvents.expired.collect {
                authService.logout()
                sessionExpiredEvents.send(Unit)
            }
        }
        watchIdle(sessionStore)
        viewModelScope.launch {
            // A signed-out tap waits for the login; a logout drops it, for the next user's sake.
            sessionStore.isLoggedIn.drop(1).filter { !it }.collect { pushOpenRequests.clear() }
        }
    }

    /** The app came back to the foreground: the idle time may have run out while it was away. */
    fun onForeground() {
        idleWake.tryEmit(Unit)
    }

    /** "Lanjutkan Sesi" (web: Continue Session). */
    fun onIdleContinue() {
        userActivity.onInteraction()
        idleWarningState.value = null
        idleWake.tryEmit(Unit)
    }

    /** "Keluar" in the warning (web: Logout). */
    fun onIdleLogout() {
        if (!claimLogout()) return // A second tap.
        viewModelScope.launch { logout(IdleLogout.ByUser) }
    }

    /**
     * As the web, where IdleLogoutGuard sits only in RequireAuthGuard: the count runs while a
     * verified user is signed in. It starts over at a login (or the end of the verification), but
     * not when the app opens with a stored session: then the time away counts as idle.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun watchIdle(sessionStore: SessionStore) {
        viewModelScope.launch {
            sessionStore.session
                .map { it.isLoggedIn && it.isVerified }
                .distinctUntilChanged()
                .withIndex()
                .collectLatest { (index, guarded) ->
                    idleWarningState.value = null
                    if (!guarded) {
                        loggingOut = false
                        return@collectLatest
                    }
                    if (index > 0) userActivity.onInteraction() // Just signed in.
                    while (true) {
                        idleWatch.awaitTimeout(idleWake) { idleWarningState.value = it }
                        // Clearing the session restarts this collector, which must not cut the logout short.
                        val done = !claimLogout() || withContext(NonCancellable) { logout(IdleLogout.TimedOut) }
                        if (done) return@collectLatest
                        // The stored session could not be cleared: watch again.
                    }
                }
        }
    }

    /** False when a logout is already running; it ends once the session is cleared, or fails. */
    private fun claimLogout(): Boolean {
        if (loggingOut) return false
        loggingOut = true
        idleWarningState.value = null
        return true
    }

    /** After [claimLogout]. False when the stored session could not be cleared. */
    private suspend fun logout(reason: IdleLogout): Boolean {
        val cleared = try {
            authService.logout()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // e.g. a disk error. The login still opens; the count starts over so the watch does not
            // fire again at once.
            userActivity.onInteraction()
            loggingOut = false
            false
        }
        idleLoggedOutEvents.send(reason)
        return cleared
    }
}

enum class IdleLogout { TimedOut, ByUser }
