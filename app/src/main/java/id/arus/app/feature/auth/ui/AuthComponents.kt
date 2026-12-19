package id.arus.app.feature.auth.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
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
import id.arus.app.R
import id.arus.app.core.ui.LightStatusBarIcons
import id.arus.app.core.ui.theme.ArusColors

// Shared look of the login and Lupa PIN pages (web: arus_ui_new src/pages/Login and
// src/pages/auth/ForgotPassword*): photo, logo and tagline, a dark card, and white bottom sheets.

/** Background photo with the logo and tagline on top, and [card] at the bottom edge. */
@Composable
internal fun AuthPage(card: @Composable ColumnScope.() -> Unit) {
    LightStatusBarIcons()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ArusColors.LoginFallback),
    ) {
        Image(
            painter = painterResource(R.drawable.login_background),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize(),
        )
        Column(Modifier.fillMaxSize()) {
            // Logo and tagline fill the space above the card (web: flex: 1).
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .statusBarsPadding(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painter = painterResource(R.drawable.app_logo),
                    contentDescription = "Arus",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .padding(top = 20.dp, bottom = 16.dp),
                )
                Text(
                    text = "Solusi kesejahteraan digital",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ArusColors.LoginCard, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    // The card reaches the bottom edge; its content stays above the nav bar and keyboard.
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 26.dp, vertical = 26.dp),
                content = card,
            )
        }
    }
}

/** The phone number field of the dark card, with its label and error. */
@Composable
internal fun PhoneNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    error: String?,
    onSubmit: () -> Unit,
    autoFocus: Boolean = false,
) {
    val focusRequester = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { focusRequester.requestFocus() }

    RequiredLabel("Nomor HP", color = Color.White.copy(alpha = 0.85f))
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text("Masukkan nomor hp", fontSize = 16.sp) },
        singleLine = true,
        isError = error != null,
        shape = RoundedCornerShape(10.dp),
        colors = whiteFieldColors(),
        textStyle = TextStyle(fontSize = 16.sp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onSubmit() }),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester),
    )
    error?.let { message ->
        Text(message, color = ArusColors.ErrorOnDark, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

/** The web's BottomDrawer: white, rounded top corners, 24dp padding, fully expanded. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AuthSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
    ) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.Black,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
            )
            content()
        }
    }
}

/** OTP sheet (web: LoginOtp, ForgotPasswordOtp): 4 boxes and a resend countdown. */
@Composable
internal fun OtpSheet(
    otp: String,
    error: String?,
    info: String?,
    resendCountdown: Int,
    resending: Boolean,
    loading: Boolean,
    onOtpChange: (String) -> Unit,
    onResend: () -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    AuthSheet(title = "Masukkan Kode OTP", onDismiss = onBack) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Tidak terima kode? ", color = Color.Black.copy(alpha = 0.6f), fontSize = 14.sp)
            when {
                resendCountdown > 0 -> Text(
                    "${resendCountdown}s",
                    color = ResendTeal,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                resending -> CircularProgressIndicator(Modifier.size(16.dp), color = ResendTeal, strokeWidth = 2.dp)
                else -> Text(
                    "Kirim ulang",
                    color = ResendTeal,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clickable(onClick = onResend),
                )
            }
        }
        OtpBoxes(
            value = otp,
            onValueChange = onOtpChange,
            isError = error != null,
            onDone = onSubmit,
            modifier = Modifier.focusRequester(focusRequester),
        )
        error?.let { SheetError(it, center = true) }
        info?.let { message ->
            Text(
                message,
                color = ArusColors.Primary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )
        }
        Spacer(Modifier.height(32.dp))
        BackNextButtons(loading = loading, onBack = onBack, onNext = onSubmit)
    }
}

/** New PIN typed twice (web: LoginActivation, ForgotPasswordNewPin). */
@Composable
internal fun NewPinSheet(
    title: String,
    confirmLabel: String,
    confirmPlaceholder: String,
    newPin: String,
    confirmPin: String,
    newPinError: String?,
    confirmPinError: String?,
    error: String?,
    loading: Boolean,
    onNewPinChange: (String) -> Unit,
    onConfirmPinChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
    backLabel: String = "Sebelumnya",
    nextLabel: String = "Selanjutnya  →",
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    AuthSheet(title = title, onDismiss = onBack) {
        RequiredLabel("PIN Baru", color = ArusColors.TextPrimary)
        Spacer(Modifier.height(8.dp))
        PinField(
            value = newPin,
            onValueChange = onNewPinChange,
            placeholder = "Masukkan PIN baru",
            isError = newPinError != null,
            imeAction = ImeAction.Next,
            onDone = {},
            modifier = Modifier.focusRequester(focusRequester),
        )
        newPinError?.let { SheetError(it) }
        Spacer(Modifier.height(16.dp))
        RequiredLabel(confirmLabel, color = ArusColors.TextPrimary)
        Spacer(Modifier.height(8.dp))
        PinField(
            value = confirmPin,
            onValueChange = onConfirmPinChange,
            placeholder = confirmPlaceholder,
            isError = confirmPinError != null,
            imeAction = ImeAction.Done,
            onDone = onSubmit,
        )
        confirmPinError?.let { SheetError(it) }
        error?.let { SheetError(it) }
        Spacer(Modifier.height(24.dp))
        BackNextButtons(loading = loading, onBack = onBack, onNext = onSubmit, backLabel = backLabel, nextLabel = nextLabel)
    }
}

@Composable
internal fun SheetError(message: String, center: Boolean = false) {
    Text(
        message,
        color = ArusColors.Danger,
        fontSize = 14.sp,
        textAlign = if (center) TextAlign.Center else TextAlign.Start,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
    )
}

@Composable
private fun PinField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isError: Boolean,
    imeAction: ImeAction,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, fontSize = 16.sp) },
        singleLine = true,
        isError = isError,
        shape = RoundedCornerShape(8.dp),
        colors = whiteFieldColors(),
        textStyle = TextStyle(fontSize = 16.sp),
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = imeAction),
        // Only Done is handled; Next keeps its default of moving focus to the next field.
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Four boxes over one hidden field (web: Input.OTP length 4). */
@Composable
private fun OtpBoxes(
    value: String,
    onValueChange: (String) -> Unit,
    isError: Boolean,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier.fillMaxWidth(),
        decorationBox = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            ) {
                repeat(OTP_LENGTH) { index ->
                    val borderColor = when {
                        isError -> ArusColors.Danger
                        index == value.length -> ArusColors.Button
                        else -> Color(0xFFD9D9D9)
                    }
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .border(1.dp, borderColor, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = value.getOrNull(index)?.toString().orEmpty(),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ArusColors.TextPrimary,
                        )
                    }
                }
            }
        },
    )
}

/** "← Sebelumnya" and "Selanjutnya →", side by side as on the web. */
@Composable
internal fun BackNextButtons(
    loading: Boolean,
    onBack: () -> Unit,
    onNext: () -> Unit,
    backLabel: String = "Sebelumnya",
    nextLabel: String = "Selanjutnya  →",
    backColor: Color = ArusColors.TextPrimary,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        TextButton(
            onClick = onBack,
            enabled = !loading,
            colors = ButtonDefaults.textButtonColors(contentColor = backColor),
            modifier = Modifier
                .weight(1f)
                .height(48.dp),
        ) {
            Text("←  $backLabel", fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
        ArusButton(
            label = nextLabel,
            loading = loading,
            onClick = onNext,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Form label with the red asterisk Ant Design puts on required fields. */
@Composable
internal fun RequiredLabel(text: String, color: Color) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = ArusColors.Danger)) { append("* ") }
            append(text)
        },
        color = color,
        fontSize = 16.sp,
        fontWeight = FontWeight.Medium,
    )
}

/** The web's main button (.btn-gradient): mint, 48dp high, white semibold text, soft shadow. */
@Composable
internal fun ArusButton(
    label: String,
    loading: Boolean,
    onClick: () -> Unit,
    fontSize: Int = 15,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val shape = RoundedCornerShape(8.dp)
    Button(
        onClick = { if (!loading) onClick() },
        shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = ArusColors.Button, contentColor = Color.White),
        modifier = modifier
            .height(48.dp)
            .shadow(elevation = 6.dp, shape = shape, ambientColor = ArusColors.Button, spotColor = ArusColors.Button),
    ) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
        } else {
            Text(label, fontSize = fontSize.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun whiteFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
    errorContainerColor = Color.White,
    focusedTextColor = ArusColors.TextPrimary,
    unfocusedTextColor = ArusColors.TextPrimary,
    focusedBorderColor = ArusColors.Button,
    unfocusedBorderColor = Color(0xFFD9D9D9),
    errorBorderColor = ArusColors.Danger,
    focusedPlaceholderColor = Color(0xFFBFBFBF),
    unfocusedPlaceholderColor = Color(0xFFBFBFBF),
    cursorColor = ArusColors.Primary,
)

/** Countdown and "Kirim ulang" colour (web: Tailwind teal-400). */
private val ResendTeal = Color(0xFF2DD4BF)

/** OTP digits sent by the backend (web: Input.OTP length 4). */
internal const val OTP_LENGTH = 4
