package id.arus.app.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.components.SingletonComponent
import id.arus.app.core.network.ApiEnvelope
import id.arus.app.core.network.ApiError
import id.arus.app.core.network.BasicApiBody
import id.arus.app.core.network.CodeAsStringSerializer
import id.arus.app.core.network.unwrap
import id.arus.app.feature.auth.formFields
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import okhttp3.MultipartBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

// Ubah PIN (web: features/password and pages/Account/ChangePassword).

object PasswordEndpoints {
    const val VERIFY_PIN = "api/v1/auth/change-password-token"
    const val CHANGE_PIN = "api/v1/auth/change-password"
}

@Serializable
data class VerifyPinApiBody(
    @SerialName("error_code")
    @Serializable(with = CodeAsStringSerializer::class)
    override val errorCode: String? = null,
    @SerialName("error_message") override val errorMessage: JsonElement? = null,
    override val message: String? = null,
    override val errors: JsonElement? = null,
    @SerialName("reset_token") val resetToken: String? = null,
) : ApiEnvelope

interface PasswordApi {
    /** Fields: password. */
    @Multipart
    @POST(PasswordEndpoints.VERIFY_PIN)
    suspend fun verifyPin(@Part fields: List<MultipartBody.Part>): Response<VerifyPinApiBody>

    /** Fields: reset_token, new_password. */
    @Multipart
    @POST(PasswordEndpoints.CHANGE_PIN)
    suspend fun changePin(@Part fields: List<MultipartBody.Part>): Response<BasicApiBody>
}

@Singleton
class PasswordService @Inject constructor(private val api: PasswordApi) {

    /** Checks the current PIN; returns the token that allows the change. */
    suspend fun verifyPin(pin: String): String {
        val body = unwrap("PIN tidak sesuai") { api.verifyPin(formFields("password" to pin)) }
        return body.resetToken?.takeIf { it.isNotBlank() } ?: throw ApiError("Token tidak diterima")
    }

    suspend fun changePin(resetToken: String, newPin: String) {
        unwrap("Gagal mengubah PIN") {
            api.changePin(formFields("reset_token" to resetToken, "new_password" to newPin))
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object PasswordModule {
    @Provides
    @Singleton
    fun passwordApi(retrofit: Retrofit): PasswordApi = retrofit.create(PasswordApi::class.java)
}

enum class ChangePinStep { Current, New }

data class ChangePinUiState(
    val step: ChangePinStep = ChangePinStep.Current,
    val currentPin: String = "",
    val newPin: String = "",
    val confirmPin: String = "",
    val currentPinError: String? = null,
    val newPinError: String? = null,
    val confirmPinError: String? = null,
    val loading: Boolean = false,
    /** A toast (web: message.success / message.error). */
    val notice: String? = null,
)

@HiltViewModel
class ChangePinViewModel @Inject constructor(private val service: PasswordService) : ViewModel() {

    private val uiState = MutableStateFlow(ChangePinUiState())
    val state: StateFlow<ChangePinUiState> = uiState.asStateFlow()

    private val changedEvents = Channel<String>(Channel.BUFFERED)

    /** Emits the success message once the PIN is changed; the screen then returns to Saya. */
    val changed: Flow<String> = changedEvents.receiveAsFlow()

    private var resetToken: String? = null

    fun onCurrentPinChange(value: String) =
        uiState.update { it.copy(currentPin = value.pinDigits(), currentPinError = null) }

    fun onNewPinChange(value: String) = uiState.update { it.copy(newPin = value.pinDigits(), newPinError = null) }

    fun onConfirmPinChange(value: String) =
        uiState.update { it.copy(confirmPin = value.pinDigits(), confirmPinError = null) }

    /** "Lanjutkan". */
    fun verify() {
        val current = uiState.value
        if (current.loading) return
        if (current.currentPin.isEmpty()) {
            uiState.update { it.copy(currentPinError = "PIN tidak boleh kosong") }
            return
        }
        uiState.update { it.copy(loading = true) }
        viewModelScope.launch {
            try {
                resetToken = service.verifyPin(current.currentPin)
                // web: form.resetFields() before the second step.
                uiState.update {
                    ChangePinUiState(step = ChangePinStep.New, notice = "PIN diverifikasi")
                }
            } catch (e: ApiError) {
                uiState.update { it.copy(loading = false, notice = "PIN tidak sesuai") }
            }
        }
    }

    /** "Ubah PIN". */
    fun change() {
        val current = uiState.value
        if (current.loading) return
        val newError = when {
            current.newPin.isEmpty() -> "PIN baru tidak boleh kosong"
            current.newPin.length < PIN_LENGTH -> "PIN minimal 6 angka"
            else -> null
        }
        val confirmError = when {
            current.confirmPin.isEmpty() -> "Konfirmasi PIN tidak boleh kosong"
            current.confirmPin.length < PIN_LENGTH -> "PIN minimal 6 angka"
            else -> null
        }
        if (newError != null || confirmError != null) {
            uiState.update { it.copy(newPinError = newError, confirmPinError = confirmError) }
            return
        }
        if (current.newPin != current.confirmPin) {
            uiState.update { it.copy(notice = "PIN baru tidak sesuai") }
            return
        }
        val token = resetToken ?: return
        uiState.update { it.copy(loading = true) }
        viewModelScope.launch {
            try {
                service.changePin(token, current.newPin)
                uiState.update { it.copy(loading = false) }
                changedEvents.send("PIN berhasil diubah")
            } catch (e: ApiError) {
                uiState.update { it.copy(loading = false, notice = "Gagal mengubah PIN") }
            }
        }
    }

    /** "Kembali" on the second step: back to the current PIN. */
    fun backToCurrent() {
        resetToken = null
        uiState.value = ChangePinUiState()
    }

    fun onNoticeShown() = uiState.update { it.copy(notice = null) }

    companion object {
        const val PIN_LENGTH = 6
    }
}

/** The fields are numeric with maxLength 6. */
private fun String.pinDigits(): String = filter(Char::isDigit).take(ChangePinViewModel.PIN_LENGTH)
