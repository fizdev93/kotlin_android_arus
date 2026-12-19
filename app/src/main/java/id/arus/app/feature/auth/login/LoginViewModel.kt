package id.arus.app.feature.auth.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.arus.app.core.network.ApiError
import id.arus.app.feature.auth.AuthService
import id.arus.app.feature.auth.CheckUserResult
import id.arus.app.feature.auth.CreatePinResult
import id.arus.app.feature.auth.OtpResult
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where the user is in the login, as the web's formStep. Every step but [Phone] is a bottom sheet. */
enum class LoginStep { Phone, Pin, Otp, Activation }

data class LoginUiState(
    val step: LoginStep = LoginStep.Phone,
    val phoneNumber: String = "",
    val phoneError: String? = null,
    val checkingPhone: Boolean = false,
    // Registered user
    val pin: String = "",
    val pinError: String? = null,
    val loggingIn: Boolean = false,
    // New user: OTP
    val otp: String = "",
    val otpError: String? = null,
    val otpInfo: String? = null,
    val validatingOtp: Boolean = false,
    /** Seconds until "Kirim ulang" is offered. */
    val resendCountdown: Int = 0,
    val resending: Boolean = false,
    // New user: first PIN
    val newPin: String = "",
    val confirmPin: String = "",
    val newPinError: String? = null,
    val confirmPinError: String? = null,
    val activationError: String? = null,
    val activating: Boolean = false,
)

/**
 * Login as on the web (arus_ui_new src/pages/Login): the phone number is checked first; a
 * registered user then enters the PIN, a new user enters the OTP and creates a PIN, then is
 * logged in with it.
 */
@HiltViewModel
class LoginViewModel @Inject constructor(
    private val authService: AuthService,
) : ViewModel() {

    private val uiState = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = uiState.asStateFlow()

    private val loggedInEvents = Channel<Boolean>(Channel.CONFLATED)

    /** Logged in; true when the account is verified, false when the data verification comes next. */
    val loggedIn: Flow<Boolean> = loggedInEvents.receiveAsFlow()

    /** From user/check, replaced on every resend; sent with the OTP and the new PIN. */
    private var requestId = ""

    /** The OTP that passed validation; create-password needs it again. */
    private var validatedOtp = ""

    private var countdownJob: Job? = null

    // ── Phone number ──────────────────────────────────────────────────

    fun onPhoneNumberChange(value: String) {
        uiState.update { it.copy(phoneNumber = value.filter(Char::isDigit), phoneError = null) }
    }

    fun submitPhoneNumber() {
        val current = uiState.value
        if (current.checkingPhone) return
        if (current.phoneNumber.isBlank()) {
            uiState.update { it.copy(phoneError = PHONE_REQUIRED) }
            return
        }
        uiState.update { it.copy(checkingPhone = true, phoneError = null) }
        viewModelScope.launch {
            val error = try {
                when (val result = authService.checkUser(current.phoneNumber)) {
                    is CheckUserResult.Existing -> {
                        requestId = result.requestId.orEmpty()
                        uiState.update { it.copy(step = LoginStep.Pin, pin = "", pinError = null) }
                        null
                    }
                    is CheckUserResult.New -> {
                        requestId = result.requestId.orEmpty()
                        openOtp()
                        null
                    }
                    CheckUserResult.Inactive -> INACTIVE
                    CheckUserResult.NotFound -> NOT_FOUND
                    is CheckUserResult.Invalid -> result.message ?: INVALID_NUMBER
                }
            } catch (e: ApiError) {
                e.message
            }
            uiState.update { it.copy(checkingPhone = false, phoneError = error) }
        }
    }

    // ── Registered user: PIN ──────────────────────────────────────────

    fun onPinChange(value: String) {
        uiState.update { it.copy(pin = value.digits(PIN_LENGTH), pinError = null) }
    }

    fun submitPin() {
        val current = uiState.value
        if (current.loggingIn) return
        if (current.pin.isBlank()) {
            uiState.update { it.copy(pinError = PIN_REQUIRED) }
            return
        }
        uiState.update { it.copy(loggingIn = true, pinError = null) }
        viewModelScope.launch {
            try {
                val result = authService.login(current.phoneNumber, current.pin)
                uiState.update { it.copy(loggingIn = false, step = LoginStep.Phone, pin = "") }
                loggedInEvents.send(result.isVerified)
            } catch (e: ApiError) {
                uiState.update { it.copy(loggingIn = false, pinError = e.message) }
            }
        }
    }

    fun dismissPin() {
        if (uiState.value.loggingIn) return
        uiState.update { it.copy(step = LoginStep.Phone, pin = "", pinError = null) }
    }

    // ── New user: OTP ─────────────────────────────────────────────────

    fun onOtpChange(value: String) {
        uiState.update { it.copy(otp = value.digits(OTP_LENGTH), otpError = null, otpInfo = null) }
    }

    fun submitOtp() {
        val current = uiState.value
        if (current.validatingOtp) return
        if (current.otp.isBlank()) {
            uiState.update { it.copy(otpError = OTP_REQUIRED, otpInfo = null) }
            return
        }
        uiState.update { it.copy(validatingOtp = true, otpError = null, otpInfo = null) }
        viewModelScope.launch {
            val error = try {
                when (authService.validateOtp(current.phoneNumber, current.otp, requestId)) {
                    OtpResult.Valid -> {
                        validatedOtp = current.otp
                        uiState.update {
                            it.copy(
                                step = LoginStep.Activation,
                                newPin = "",
                                confirmPin = "",
                                newPinError = null,
                                confirmPinError = null,
                                activationError = null,
                            )
                        }
                        null
                    }
                    OtpResult.Expired -> OTP_EXPIRED
                    OtpResult.Invalid -> OTP_INVALID
                }
            } catch (e: ApiError) {
                e.message
            }
            uiState.update { it.copy(validatingOtp = false, otpError = error) }
        }
    }

    fun resendOtp() {
        val current = uiState.value
        if (current.resendCountdown > 0 || current.resending) return
        uiState.update { it.copy(resending = true, otpError = null, otpInfo = null) }
        viewModelScope.launch {
            val resent = try {
                authService.resendOtp(current.phoneNumber, requestId)
            } catch (e: ApiError) {
                null
            }
            if (resent != null) {
                requestId = resent.requestId
                startCountdown()
                uiState.update { it.copy(resending = false, otpInfo = OTP_RESENT) }
            } else {
                uiState.update { it.copy(resending = false, otpError = RESEND_FAILED) }
            }
        }
    }

    /** "Sebelumnya" or closing the OTP sheet: back to the phone number. */
    fun backFromOtp() {
        if (uiState.value.validatingOtp) return
        countdownJob?.cancel()
        uiState.update { it.copy(step = LoginStep.Phone, otp = "", otpError = null, otpInfo = null, resendCountdown = 0) }
    }

    // ── New user: first PIN ───────────────────────────────────────────

    fun onNewPinChange(value: String) {
        uiState.update { it.copy(newPin = value.digits(PIN_LENGTH), newPinError = null, activationError = null) }
    }

    fun onConfirmPinChange(value: String) {
        uiState.update { it.copy(confirmPin = value.digits(PIN_LENGTH), confirmPinError = null, activationError = null) }
    }

    fun submitActivation() {
        val current = uiState.value
        if (current.activating) return
        val newPinError = pinRuleError(current.newPin)
        val confirmPinError = pinRuleError(current.confirmPin)
            ?: PIN_MISMATCH.takeIf { current.confirmPin != current.newPin }
        if (newPinError != null || confirmPinError != null) {
            uiState.update { it.copy(newPinError = newPinError, confirmPinError = confirmPinError) }
            return
        }
        uiState.update { it.copy(activating = true, activationError = null) }
        viewModelScope.launch {
            val created = try {
                authService.createPassword(current.phoneNumber, current.newPin, validatedOtp, requestId)
            } catch (e: ApiError) {
                uiState.update { it.copy(activating = false, activationError = e.message) }
                return@launch
            }
            if (created is CreatePinResult.Rejected) {
                uiState.update { it.copy(activating = false, activationError = created.message ?: CREATE_PIN_FAILED) }
                return@launch
            }
            try {
                val result = authService.login(current.phoneNumber, current.newPin)
                countdownJob?.cancel()
                uiState.update { LoginUiState() }
                loggedInEvents.send(result.isVerified)
            } catch (e: ApiError) {
                // The PIN exists now, so repeating the activation would fail: go back to a normal login.
                countdownJob?.cancel()
                uiState.update {
                    LoginUiState(phoneNumber = current.phoneNumber, phoneError = LOGIN_AFTER_ACTIVATION_FAILED)
                }
            }
        }
    }

    /** "Sebelumnya" or closing the sheet: back to the OTP, as on the web. */
    fun backFromActivation() {
        if (uiState.value.activating) return
        uiState.update {
            it.copy(step = LoginStep.Otp, newPin = "", confirmPin = "", newPinError = null, confirmPinError = null, activationError = null)
        }
    }

    private fun openOtp() {
        uiState.update { it.copy(step = LoginStep.Otp, otp = "", otpError = null, otpInfo = null) }
        startCountdown()
    }

    /** The web always counts down 90 s before offering a resend. */
    private fun startCountdown() {
        countdownJob?.cancel()
        uiState.update { it.copy(resendCountdown = RESEND_SECONDS) }
        countdownJob = viewModelScope.launch {
            while (uiState.value.resendCountdown > 0) {
                delay(1_000)
                uiState.update { it.copy(resendCountdown = (it.resendCountdown - 1).coerceAtLeast(0)) }
            }
        }
    }

    private fun pinRuleError(pin: String): String? = when {
        pin.isEmpty() -> NEW_PIN_REQUIRED
        pin.length < PIN_LENGTH -> PIN_TOO_SHORT
        else -> null
    }

    private fun String.digits(max: Int) = filter(Char::isDigit).take(max)

    companion object {
        const val PIN_LENGTH = 6
        const val OTP_LENGTH = 4
        const val RESEND_SECONDS = 90

        const val PHONE_REQUIRED = "Nomor HP tidak boleh kosong!"
        const val INACTIVE = "Akun anda tidak aktif"
        const val NOT_FOUND = "Akun tidak ditemukan"
        const val INVALID_NUMBER = "Nomor handphone tidak valid"

        const val PIN_REQUIRED = "Masukkan PIN"

        const val OTP_REQUIRED = "OTP tidak boleh kosong"
        const val OTP_EXPIRED = "OTP sudah kadaluarsa"
        const val OTP_INVALID = "OTP tidak valid"
        const val OTP_RESENT = "Kode OTP telah dikirim ulang"
        const val RESEND_FAILED = "Gagal mengirim ulang OTP"

        const val NEW_PIN_REQUIRED = "PIN tidak boleh kosong"
        const val PIN_TOO_SHORT = "PIN harus 6 angka"
        const val PIN_MISMATCH = "PIN tidak sesuai"
        const val CREATE_PIN_FAILED = "Gagal membuat PIN"
        const val LOGIN_AFTER_ACTIVATION_FAILED = "Gagal masuk setelah membuat PIN, silakan coba login manual"
    }
}
