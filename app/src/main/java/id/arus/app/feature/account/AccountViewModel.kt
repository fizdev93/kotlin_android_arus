package id.arus.app.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.arus.app.core.network.ApiError
import id.arus.app.feature.auth.AuthService
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AccountUiState(
    /** Null until the account info answers (or when it failed): "User" / "Perusahaan" show. */
    val name: String? = null,
    val companyName: String? = null,
    val photoUrl: String? = null,
    val loggingOut: Boolean = false,
)

/** Saya (web: pages/Account). */
@HiltViewModel
class AccountViewModel @Inject constructor(
    private val accountService: AccountService,
    private val authService: AuthService,
) : ViewModel() {

    private val uiState = MutableStateFlow(AccountUiState())
    val state: StateFlow<AccountUiState> = uiState.asStateFlow()

    private val loggedOutEvents = Channel<Unit>(Channel.BUFFERED)
    val loggedOut: Flow<Unit> = loggedOutEvents.receiveAsFlow()

    init {
        viewModelScope.launch {
            try {
                val info = accountService.getInfo()
                uiState.update {
                    it.copy(
                        name = info.name?.takeIf(String::isNotBlank),
                        companyName = info.companyName?.takeIf(String::isNotBlank),
                        photoUrl = info.profileImage?.takeIf(String::isNotBlank),
                    )
                }
            } catch (e: ApiError) {
                // web: the card falls back to "User" / "Perusahaan".
            }
        }
    }

    /** "Keluar". */
    fun logout() {
        if (uiState.value.loggingOut) return
        uiState.update { it.copy(loggingOut = true) }
        viewModelScope.launch {
            authService.logout()
            uiState.update { it.copy(loggingOut = false) }
            loggedOutEvents.send(Unit)
        }
    }

    companion object {
        const val NAME_FALLBACK = "User"
        const val COMPANY_FALLBACK = "Perusahaan"
    }
}
