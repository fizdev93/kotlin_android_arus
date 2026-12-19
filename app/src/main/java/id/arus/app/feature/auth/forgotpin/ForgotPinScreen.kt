package id.arus.app.feature.auth.forgotpin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.arus.app.feature.auth.ui.AuthPage
import id.arus.app.feature.auth.ui.BackNextButtons
import id.arus.app.feature.auth.ui.NewPinSheet
import id.arus.app.feature.auth.ui.OtpSheet
import id.arus.app.feature.auth.ui.PhoneNumberField

/**
 * Lupa PIN, same look and steps as the web's /forgot-password (arus_ui_new
 * src/pages/auth/ForgotPassword*): phone number in the dark card, then the OTP and the new PIN in
 * bottom sheets; once the PIN is saved the user is logged in.
 */
@Composable
fun ForgotPinScreen(
    onLoggedIn: (isVerified: Boolean) -> Unit,
    onBack: () -> Unit,
    viewModel: ForgotPinViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.loggedIn.collect { isVerified -> onLoggedIn(isVerified) }
    }
    // Sheets handle their own Back; on the phone step it returns to the login.
    BackHandler(enabled = state.step == ForgotPinStep.Phone && !state.sendingOtp, onBack = onBack)

    AuthPage {
        Text("Lupa PIN", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(
            text = "Masukkan nomor HP untuk reset PIN",
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 20.dp),
        )
        PhoneNumberField(
            value = state.phoneNumber,
            onValueChange = viewModel::onPhoneNumberChange,
            error = state.phoneError,
            onSubmit = viewModel::submitPhoneNumber,
            autoFocus = true,
        )
        Spacer(Modifier.height(24.dp))
        BackNextButtons(
            loading = state.sendingOtp,
            onBack = onBack,
            onNext = viewModel::submitPhoneNumber,
            backLabel = "Kembali",
            backColor = Color.White.copy(alpha = 0.7f),
        )
    }

    when (state.step) {
        ForgotPinStep.Phone -> Unit
        ForgotPinStep.Otp -> OtpSheet(
            otp = state.otp,
            error = state.otpError,
            info = state.otpInfo,
            resendCountdown = state.resendCountdown,
            resending = state.resending,
            loading = state.verifyingOtp,
            onOtpChange = viewModel::onOtpChange,
            onResend = viewModel::resendOtp,
            onSubmit = viewModel::submitOtp,
            onBack = viewModel::backFromOtp,
        )
        ForgotPinStep.NewPin -> NewPinSheet(
            title = "Buat PIN Baru",
            confirmLabel = "Konfirmasi PIN Baru",
            confirmPlaceholder = "Konfirmasi PIN baru",
            newPin = state.newPin,
            confirmPin = state.confirmPin,
            newPinError = state.newPinError,
            confirmPinError = state.confirmPinError,
            error = state.newPinRequestError,
            loading = state.savingPin,
            onNewPinChange = viewModel::onNewPinChange,
            onConfirmPinChange = viewModel::onConfirmPinChange,
            onSubmit = viewModel::submitNewPin,
            onBack = viewModel::backFromNewPin,
            backLabel = "Kembali",
            nextLabel = "Simpan",
        )
    }
}
