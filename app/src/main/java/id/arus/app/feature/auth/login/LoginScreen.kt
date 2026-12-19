package id.arus.app.feature.auth.login

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.arus.app.core.ui.theme.ArusColors
import id.arus.app.feature.auth.ui.ArusButton
import id.arus.app.feature.auth.ui.AuthPage
import id.arus.app.feature.auth.ui.AuthSheet
import id.arus.app.feature.auth.ui.NewPinSheet
import id.arus.app.feature.auth.ui.OtpSheet
import id.arus.app.feature.auth.ui.PhoneNumberField
import id.arus.app.feature.auth.ui.RequiredLabel
import id.arus.app.feature.auth.ui.SheetError
import id.arus.app.feature.auth.ui.whiteFieldColors

/**
 * Same look and steps as the web login (arus_ui_new src/pages/Login): background photo, logo and
 * tagline on top, a dark card with the phone number, then the PIN — or, for a new user, the OTP
 * and the first PIN — in a bottom sheet.
 */
@Composable
fun LoginScreen(
    onLoggedIn: (isVerified: Boolean) -> Unit,
    onForgotPin: () -> Unit,
    viewModel: LoginViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.loggedIn.collect { isVerified -> onLoggedIn(isVerified) }
    }

    AuthPage {
        Text("Masuk", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            text = buildAnnotatedString {
                append("Selamat Datang di ")
                withStyle(SpanStyle(color = ArusColors.BrandGreen, fontWeight = FontWeight.Medium)) { append("ARUS") }
            },
            color = Color.White,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 24.dp),
        )
        PhoneNumberField(
            value = state.phoneNumber,
            onValueChange = viewModel::onPhoneNumberChange,
            error = state.phoneError,
            onSubmit = viewModel::submitPhoneNumber,
        )
        Spacer(Modifier.height(24.dp))
        ArusButton(label = "Masuk", loading = state.checkingPhone, onClick = viewModel::submitPhoneNumber, fontSize = 18)
        TextButton(
            onClick = onForgotPin,
            enabled = !state.checkingPhone,
            colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .height(48.dp),
        ) {
            Text("Lupa PIN?", fontSize = 18.sp, fontWeight = FontWeight.Medium)
        }
    }

    when (state.step) {
        LoginStep.Phone -> Unit
        LoginStep.Pin -> PinSheet(
            state = state,
            onPinChange = viewModel::onPinChange,
            onSubmit = viewModel::submitPin,
            onDismiss = viewModel::dismissPin,
        )
        LoginStep.Otp -> OtpSheet(
            otp = state.otp,
            error = state.otpError,
            info = state.otpInfo,
            resendCountdown = state.resendCountdown,
            resending = state.resending,
            loading = state.validatingOtp,
            onOtpChange = viewModel::onOtpChange,
            onResend = viewModel::resendOtp,
            onSubmit = viewModel::submitOtp,
            onBack = viewModel::backFromOtp,
        )
        LoginStep.Activation -> NewPinSheet(
            title = "Buat Kode PIN",
            confirmLabel = "Konfirmasi PIN",
            confirmPlaceholder = "Konfirmasi PIN",
            newPin = state.newPin,
            confirmPin = state.confirmPin,
            newPinError = state.newPinError,
            confirmPinError = state.confirmPinError,
            error = state.activationError,
            loading = state.activating,
            onNewPinChange = viewModel::onNewPinChange,
            onConfirmPinChange = viewModel::onConfirmPinChange,
            onSubmit = viewModel::submitActivation,
            onBack = viewModel::backFromActivation,
        )
    }
}

/** Registered user: the PIN, centered and masked (web: LoginPassword). */
@Composable
private fun PinSheet(
    state: LoginUiState,
    onPinChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    AuthSheet(title = "Masukkan Kode PIN", onDismiss = onDismiss) {
        RequiredLabel("PIN", color = ArusColors.TextPrimary)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = state.pin,
            onValueChange = onPinChange,
            placeholder = {
                Text("● ● ● ● ● ●", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            },
            singleLine = true,
            isError = state.pinError != null,
            shape = RoundedCornerShape(10.dp),
            colors = whiteFieldColors(),
            textStyle = TextStyle(fontSize = 16.sp, textAlign = TextAlign.Center),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
        )
        state.pinError?.let { SheetError(it) }
        Spacer(Modifier.height(24.dp))
        ArusButton(label = "Masuk", loading = state.loggingIn, onClick = onSubmit)
    }
}
