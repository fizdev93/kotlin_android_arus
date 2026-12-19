package id.arus.app.feature.verification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.arus.app.core.session.SessionStore
import id.arus.app.feature.auth.AuthService
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** The header's "Keluar", and the end of verification (web: SocialMedia's setVerified). */
@HiltViewModel
class VerificationSessionViewModel @Inject constructor(
    private val authService: AuthService,
    private val sessionStore: SessionStore,
) : ViewModel() {

    private val busyState = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = busyState.asStateFlow()

    private val loggedOutEvents = Channel<Unit>(Channel.CONFLATED)
    val loggedOut: Flow<Unit> = loggedOutEvents.receiveAsFlow()

    private val verifiedEvents = Channel<Unit>(Channel.CONFLATED)
    val verified: Flow<Unit> = verifiedEvents.receiveAsFlow()

    fun logout() {
        if (busyState.value) return
        busyState.value = true
        viewModelScope.launch {
            authService.logout()
            busyState.value = false
            loggedOutEvents.send(Unit)
        }
    }

    /** As the web, verification is only marked on this device; the backend has the submitted data. */
    fun finish() {
        if (busyState.value) return
        busyState.value = true
        viewModelScope.launch {
            try {
                sessionStore.setVerified(true)
            } catch (e: IOException) {
                // Not remembered: the user will see the verification again next launch, no harm.
            }
            busyState.value = false
            verifiedEvents.send(Unit)
        }
    }
}
