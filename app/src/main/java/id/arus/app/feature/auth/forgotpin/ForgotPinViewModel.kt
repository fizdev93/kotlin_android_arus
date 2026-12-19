package id.arus.app.feature.auth.forgotpin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.arus.app.core.network.ApiError
import id.arus.app.feature.auth.AuthService
import id.arus.app.feature.auth.CreatePinResult
import id.arus.app.feature.auth.ForgotPasswordOtpResult
import id.arus.app.feature.auth.ForgotPasswordResult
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

/** As the web's formStep on /forgot-password. [Otp] and [NewPin] are bottom sheets. */
enum class ForgotPinStep { Phone, Otp, NewPin }

data class ForgotPinUiState(
    val step: ForgotPinStep = ForgotPinStep.Phone,
    val phoneNumber: String = "",
    val phoneError: String? = null,
    val sendingOtp: Boolean = false,
    // OTP
    val otp: String = "",
    val otpError: String? = null,
    val otpInfo: String? = null,
    val verifyingOtp: Boolean = false,
    /** Seconds until "Kirim ulang" is offered. */
    val resendCountdown: Int = 0,
    val resending: Boolean = false,
    // New PIN
    val newPin: String = "",
    val confirmPin: String = "",
    val newPinError: String? = null,
    val confirmPinError: String? = null,
    val newPinRequestError: String? = null,
    val savingPin: Boolean = false,
)

/**
 * Lupa PIN as on the web (arus_ui_new src/pages/auth/ForgotPasswordRequest): the phone number gets
 * an OTP; the verified OTP gives a token; with it the new PIN is saved and the user is logged in.
 */
@HiltViewModel
class ForgotPinViewModel @Inject constructor(
    private val authService: AuthService,
) : ViewModel() {

    private val uiState = MutableStateFlow(ForgotPinUiState())
    val state: StateFlow<ForgotPinUiState> = uiState.asStateFlow()

    private val loggedInEvents = Channel<Boolean>(Channel.CONFLATED)

    /** Logged in with the new PIN; true when the account is verified. */
    val loggedIn: Flow<Boolean> = loggedInEvents.receiveAsFlow()

    /** From forgot-password, replaced on every resend. */
    private var requestId = ""

    /** The verified OTP and the token it returned; both go with the new PIN. */
    private var verifiedOtp = ""
    private var token = ""

    private var countdownJob: Job? = null

    // ── Phone number ──────────────────────────────────────────────────

    fun onPhoneNumberChange(value: String) {
        uiState.update { it.copy(phoneNumber = value.filter(Char::isDigit), phoneError = null) }
    }

    fun submitPhoneNumber() {
        val current = uiState.value
        if (current.sendingOtp) return
        if (current.phoneNumber.isBlank()) {
            uiState.update { it.copy(phoneError = PHONE_REQUIRED) }
            return
        }
        uiState.update { it.copy(sendingOtp = true, phoneError = null) }
        viewModelScope.launch {
            val error = try {
                when (val result = authService.forgotPassword(current.phoneNumber)) {
                    is ForgotPasswordResult.Sent -> {
                        requestId = result.requestId
                        uiState.update { it.copy(step = ForgotPinStep.Otp, otp = "", otpError = null, otpInfo = null) }
                        startCountdown()
                        null
                    }
                    is ForgotPasswordResult.Rejected -> result.message ?: PHONE_NOT_FOUND
                }
            } catch (e: ApiError) {
                e.message
            }
            uiState.update { it.copy(sendingOtp = false, phoneError = error) }
        }
    }

    // ── OTP ───────────────────────────────────────────────────────────

    fun onOtpChange(value: String) {
        uiState.update { it.copy(otp = value.digits(OTP_LENGTH), otpError = null, otpInfo = null) }
    }

    fun submitOtp() {
        val current = uiState.value
        if (current.verifyingOtp) return
        if (current.otp.isBlank()) {
            uiState.update { it.copy(otpError = OTP_REQUIRED, otpInfo = null) }
            return
        }
        uiState.update { it.copy(verifyingOtp = true, otpError = null, otpInfo = null) }
        viewModelScope.launch {
            val error = try {
                when (val result = authService.verifyForgotPasswordOtp(current.phoneNumber, current.otp, requestId)) {
                    is ForgotPasswordOtpResult.Valid -> {
                        verifiedOtp = current.otp
                        token = result.token
                        uiState.update {
                            it.copy(
                                step = ForgotPinStep.NewPin,
                                newPin = "",
                                confirmPin = "",
                                newPinError = null,
                                confirmPinError = null,
                                newPinRequestError = null,
                            )
                        }
                        null
                    }
                    ForgotPasswordOtpResult.Expired -> OTP_EXPIRED
                    ForgotPasswordOtpResult.Invalid -> OTP_INVALID
                }
            } catch (e: ApiError) {
                e.message
            }
            uiState.update { it.copy(verifyingOtp = false, otpError = error) }
        }
    }

    fun resendOtp() {
        val current = uiState.value
        if (current.resendCountdown > 0 || current.resending) return
        uiState.update { it.copy(resending = true, otpError = null, otpInfo = null) }
        viewModelScope.launch {
            val resent = try {
                authService.resendOtp(current.phoneNumber, requestId, reason = AuthService.Reasons.RESET)
            } catch (e: ApiError) {
                null
            }
            if (resent != null) {
                requestId = resent.requestId
                startCountdown()
                uiState.update { it.copy(resending = false, otp = "", otpInfo = OTP_RESENT) }
            } else {
                uiState.update { it.copy(resending = false, otpError = RESEND_FAILED) }
            }
        }
    }

    /** "Sebelumnya" or closing the OTP sheet: back to the phone number. */
    fun backFromOtp() {
        if (uiState.value.verifyingOtp) return
        countdownJob?.cancel()
        uiState.update { it.copy(step = ForgotPinStep.Phone, otp = "", otpError = null, otpInfo = null, resendCountdown = 0) }
    }

    // ── New PIN ───────────────────────────────────────────────────────

    fun onNewPinChange(value: String) {
        uiState.update { it.copy(newPin = value.digits(PIN_LENGTH), newPinError = null, newPinRequestError = null) }
    }

    fun onConfirmPinChange(value: String) {
        uiState.update { it.copy(confirmPin = value.digits(PIN_LENGTH), confirmPinError = null, newPinRequestError = null) }
    }

    fun submitNewPin() {
        val current = uiState.value
        if (current.savingPin) return
        val newPinError = pinRuleError(current.newPin)
        val confirmPinError = pinRuleError(current.confirmPin)
            ?: PIN_MISMATCH.takeIf { current.confirmPin != current.newPin }
        if (newPinError != null || confirmPinError != null) {
            uiState.update { it.copy(newPinError = newPinError, confirmPinError = confirmPinError) }
            return
        }
        uiState.update { it.copy(savingPin = true, newPinRequestError = null) }
        viewModelScope.launch {
            val created = try {
                authService.createNewPin(current.phoneNumber, current.newPin, verifiedOtp, token, requestId)
            } catch (e: ApiError) {
                uiState.update { it.copy(savingPin = false, newPinRequestError = e.message) }
                return@launch
            }
            if (created is CreatePinResult.Rejected) {
                uiState.update { it.copy(savingPin = false, newPinRequestError = created.message ?: CREATE_PIN_FAILED) }
                return@launch
            }
            countdownJob?.cancel()
            try {
                val result = authService.login(current.phoneNumber, current.newPin)
                uiState.update { ForgotPinUiState() }
                loggedInEvents.send(result.isVerified)
            } catch (e: ApiError) {
                // The PIN is already replaced, so the reset can't be repeated: the user logs in normally.
                uiState.update { ForgotPinUiState(phoneNumber = current.phoneNumber, phoneError = LOGIN_AFTER_RESET_FAILED) }
            }
        }
    }

    /** "Kembali" or closing the sheet: back to the OTP, as on the web. */
    fun backFromNewPin() {
        if (uiState.value.savingPin) return
        uiState.update {
            it.copy(
                step = ForgotPinStep.Otp,
                newPin = "",
                confirmPin = "",
                newPinError = null,
                confirmPinError = null,
                newPinRequestError = null,
            )
        }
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
        const val PHONE_NOT_FOUND = "Nomor handphone tidak ditemukan"

        const val OTP_REQUIRED = "Masukkan OTP"
        const val OTP_EXPIRED = "OTP sudah kadaluarsa"
        const val OTP_INVALID = "OTP tidak valid"
        const val OTP_RESENT = "Kode OTP telah dikirim ulang"
        const val RESEND_FAILED = "Gagal mengirim ulang OTP"

        const val NEW_PIN_REQUIRED = "PIN tidak boleh kosong"
        const val PIN_TOO_SHORT = "PIN harus 6 angka"
        const val PIN_MISMATCH = "PIN tidak sesuai"
        const val CREATE_PIN_FAILED = "Gagal membuat PIN baru"
        const val LOGIN_AFTER_RESET_FAILED = "PIN baru tersimpan, tetapi gagal masuk. Silakan login dengan PIN baru."
    }
}
