package id.arus.app.feature.withdraw.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import id.arus.app.core.ui.PageHeader
import id.arus.app.core.ui.reportingUserActivity
import id.arus.app.core.ui.reportsUserActivity
import id.arus.app.core.ui.theme.ArusColors
import id.arus.app.feature.auth.ui.ArusButton
import id.arus.app.feature.auth.ui.whiteFieldColors
import id.arus.app.feature.home.Balance
import id.arus.app.feature.home.formatMoney
import id.arus.app.feature.withdraw.FeeInfo
import id.arus.app.feature.withdraw.Inquiry
import id.arus.app.feature.withdraw.WithdrawStep
import id.arus.app.feature.withdraw.WithdrawUiState
import id.arus.app.feature.withdraw.WithdrawViewModel
import kotlin.math.roundToLong

/** Tarik Gaji (web: pages/Withdraw). Not a tab: a back button and no bottom navigation. */
@Composable
fun WithdrawScreen(
    onBack: () -> Unit,
    onTransactions: () -> Unit,
    viewModel: WithdrawViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) { viewModel.closed.collect { onBack() } }
    LaunchedEffect(viewModel) { viewModel.openTransactions.collect { onTransactions() } }

    // A sheet is a window over the screen: while one is open its message shows inside it instead.
    val sheetOpen = state.saridanaPage == null &&
        state.step in setOf(WithdrawStep.Overview, WithdrawStep.Pin)
    LaunchedEffect(state.notice, sheetOpen) {
        val notice = state.notice ?: return@LaunchedEffect
        if (sheetOpen) return@LaunchedEffect
        viewModel.onNoticeShown()
        snackbarHostState.showSnackbar(notice)
    }

    Box(Modifier.fillMaxSize().background(Color.White)) {
        Column(Modifier.fillMaxSize()) {
            PageHeader(title = "Tarik Gaji", dark = false, onBack = onBack)
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                if (state.loading) Skeleton() else WithdrawForm(state, viewModel)
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }

        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp))

        val inquiry = state.inquiry
        if (inquiry != null && state.saridanaPage == null) {
            when (state.step) {
                WithdrawStep.Overview, WithdrawStep.Terms, WithdrawStep.Applying ->
                    OverviewSheet(inquiry, state, onWithdraw = viewModel::onWithdrawClick, onDismiss = viewModel::onOverviewDismiss)
                WithdrawStep.Pin -> PinSheet(
                    pin = state.pin,
                    checking = state.pinChecking,
                    error = state.notice,
                    onPinChange = {
                        viewModel.onPinChange(it)
                        viewModel.onNoticeShown()
                    },
                    onSubmit = viewModel::submitPin,
                    onDismiss = viewModel::onPinDismiss,
                )
                WithdrawStep.Form -> Unit
            }
            if (state.step == WithdrawStep.Terms) {
                TermsDialog(inquiry.confirmationHtml, onConfirm = viewModel::onTermsConfirm, onDismiss = viewModel::onTermsDismiss)
            }
        }
        if (state.step == WithdrawStep.Applying) ApplyingDialog()
        state.successMessage?.let { SuccessDialog(it, onDone = viewModel::onSuccessDone) }

        state.saridanaPage?.let { page ->
            SaridanaWebPage(url = page.url, onEvent = viewModel::onSaridanaEvent, onClose = viewModel::onSaridanaClose)
        }
    }
}

@Composable
private fun WithdrawForm(state: WithdrawUiState, viewModel: WithdrawViewModel) {
    val balance = state.balance
    val alert = balance?.alert
    // The resume banner already explains the block (web: alert hidden with an active withdrawal).
    if (alert != null && state.activeWithdrawal == null) {
        NoticeBox(alert, Icons.Filled.Warning, AlertAmber, AlertAmberBg, AlertAmberBorder)
    }
    state.activeWithdrawal?.let { active ->
        Column(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
                .background(InfoBg, RoundedCornerShape(8.dp))
                .border(1.dp, InfoBorder, RoundedCornerShape(8.dp))
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Info, contentDescription = null, tint = InfoBlue, modifier = Modifier.size(18.dp))
                Text(
                    "Kamu punya pengajuan yang belum selesai",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = ArusColors.TextPrimary,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (active.redirectUrl != null) {
                ArusButton(
                    label = "Lanjutkan",
                    loading = false,
                    onClick = viewModel::onContinueActive,
                    fontSize = 14,
                    modifier = Modifier.padding(top = 8.dp, start = 26.dp),
                )
            } else {
                Text(
                    "Silakan hubungi support untuk melanjutkan pengajuan.",
                    fontSize = 13.sp,
                    color = Gray500,
                    modifier = Modifier.padding(top = 6.dp, start = 26.dp),
                )
            }
        }
    }

    CycleGauge(balance)

    val disabled = state.disabled
    Column(Modifier.alpha(if (disabled) 0.6f else 1f)) {
        FieldLabel("Jumlah Penarikan")
        AmountField(amount = state.amount, enabled = !disabled, onTyped = viewModel::onAmountTyped)
        val max = balance?.balance?.toFloat()?.coerceAtLeast(0f) ?: 0f
        Slider(
            value = state.amount.toFloat().coerceIn(0f, max),
            onValueChange = { value -> viewModel.onAmountChange((value / SLIDER_STEP).roundToLong() * SLIDER_STEP) },
            onValueChangeFinished = viewModel::onAmountChangeFinished,
            valueRange = 0f..max.coerceAtLeast(1f),
            enabled = !disabled && max > 0f,
            colors = SliderDefaults.colors(
                thumbColor = ArusColors.Primary,
                activeTrackColor = ArusColors.Primary,
                inactiveTrackColor = Color(0xFFE5E7EB),
            ),
            modifier = Modifier.padding(top = 4.dp),
        )
        state.amountError?.let { Text(it, color = ArusColors.Danger, fontSize = 13.sp) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Rp 0", fontSize = 12.sp, color = Gray500)
            Text("Rp ${formatMoney(balance?.balance ?: 0.0)}", fontSize = 12.sp, color = Gray500)
        }

        FieldLabel("Alasan Penarikan", Modifier.padding(top = 28.dp))
        OutlinedTextField(
            value = state.reason,
            onValueChange = reportingUserActivity(viewModel::onReasonChange),
            enabled = !disabled,
            singleLine = true,
            isError = state.reasonError != null,
            placeholder = { Text("Masukkan Alasan") },
            shape = RoundedCornerShape(8.dp),
            colors = whiteFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        state.reasonError?.let { Text(it, color = ArusColors.Danger, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
        ReasonChips(state.reasons, selected = state.reason, enabled = !disabled, onPick = viewModel::onReasonPick)

        ArusButton(
            label = "Tarik Dana",
            loading = state.submitting || state.validating,
            onClick = viewModel::submit,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 28.dp),
        )
    }
}

/** The amount, written with dots (web: InputNumber with formatMoney); an empty field is 0. */
@Composable
private fun AmountField(amount: Long, enabled: Boolean, onTyped: (Long?) -> Unit) {
    val text = if (amount > 0) formatMoney(amount.toDouble()) else ""
    OutlinedTextField(
        value = TextFieldValue(text, TextRange(text.length)),
        onValueChange = reportingUserActivity { value: TextFieldValue ->
            val digits = value.text.filter(Char::isDigit).take(MAX_AMOUNT_DIGITS)
            if (digits != text.filter(Char::isDigit)) onTyped(digits.toLongOrNull())
        },
        enabled = enabled,
        singleLine = true,
        prefix = { Text("Rp ", color = ArusColors.Primary, fontWeight = FontWeight.SemiBold) },
        trailingIcon = { Icon(Icons.Filled.Edit, contentDescription = null, tint = Gray400, modifier = Modifier.size(18.dp)) },
        textStyle = androidx.compose.ui.text.TextStyle(
            color = ArusColors.Primary,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        ),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = RoundedCornerShape(8.dp),
        colors = whiteFieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReasonChips(reasons: List<String>, selected: String, enabled: Boolean, onPick: (String) -> Unit) {
    if (reasons.isEmpty()) return
    FlowRow(
        Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        reasons.forEach { reason ->
            val active = reason == selected
            Text(
                reason,
                fontSize = 13.sp,
                color = if (active) Color.White else ArusColors.Primary,
                modifier = Modifier
                    .background(if (active) ArusColors.Primary else Color.White, RoundedCornerShape(16.dp))
                    .border(1.dp, ArusColors.Primary, RoundedCornerShape(16.dp))
                    .clickable(enabled = enabled) { onPick(reason) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

/** web: antd Progress type="dashboard", gap 100°, with the days gone and the next cycle date. */
@Composable
private fun CycleGauge(balance: Balance?) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 14.dp.toPx()
                val inset = stroke / 2
                val arcSize = Size(size.width - stroke, size.height - stroke)
                val start = 90f + GAUGE_GAP / 2
                val sweep = 360f - GAUGE_GAP
                drawArc(Color(0xFFF0F0F0), start, sweep, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                val progress = balance?.progress ?: 0f
                if (progress > 0f) {
                    drawArc(ArusColors.Primary, start, sweep * progress, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = 24.dp)) {
                Text("${balance?.daysGone ?: 0}", fontSize = 44.sp, fontWeight = FontWeight.Medium, color = ArusColors.Primary, lineHeight = 52.sp)
                Text("Hari", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = ArusColors.TextMuted)
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp),
            ) {
                Text("Siklus Baru Tanggal", fontSize = 13.sp, color = ArusColors.TextMuted)
                Text(balance?.cycleStart.orEmpty(), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = ArusColors.Primary)
            }
        }
    }
}

/** "Konfirmasi Tarik Gaji" (web: WithdrawOverview drawer). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OverviewSheet(inquiry: Inquiry, state: WithdrawUiState, onWithdraw: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
    ) {
        Column(Modifier.reportsUserActivity().verticalScroll(rememberScrollState())) {
            Text(
                "Konfirmasi Tarik Gaji",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = Gray700,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
            )
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SummaryRow("Total Saldo", "Rp ${inquiry.totalBalance}", bold = true)
                SummaryRow("Total Penarikan", "Rp ${inquiry.totalWithdraw}")
                SummaryRow("Biaya Admin", "Rp ${inquiry.totalFee}")
                inquiry.feeInfo?.let { Text(feeInfoText(it), fontSize = 12.sp, color = Gray400) }
                HorizontalDivider(color = Color(0xFFE5E7EB))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Jumlah Yang Akan Diterima", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Gray800, modifier = Modifier.weight(1f))
                    Text("Rp ${inquiry.amountReceived}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = ArusColors.Primary)
                }
            }
            SectionGap()
            Column(Modifier.padding(16.dp)) {
                Text("Detail Akun Bank", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Gray800, modifier = Modifier.padding(bottom = 12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (inquiry.bankImageUrl.isNotBlank()) {
                        AsyncImage(model = inquiry.bankImageUrl, contentDescription = "Logo bank", modifier = Modifier.height(36.dp).widthIn(max = 80.dp))
                    }
                    Column {
                        Text(inquiry.bankAccountNo, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = ArusColors.TextPrimary)
                        Text(inquiry.bankAccountName, fontSize = 14.sp, color = Gray400)
                    }
                }
            }
            SectionGap()
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Alasan Penarikan", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Gray800)
                Text(state.reason, fontSize = 14.sp, color = Gray600, modifier = Modifier.padding(bottom = 8.dp))
                state.notice?.let { Text(it, color = ArusColors.Danger, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp)) }
                ArusButton(label = "Tarik Dana", loading = state.step == WithdrawStep.Applying, onClick = onWithdraw)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** web: the fee_info line under Biaya Admin. */
internal fun feeInfoText(fee: FeeInfo): String =
    if (fee.multiplier > 1) {
        "Rp ${fee.baseFee} × ${fee.multiplier}, biaya admin berlaku untuk setiap kelipatan penarikan Rp ${fee.tierAmount}"
    } else {
        "Biaya admin Rp ${fee.baseFee} berlaku untuk setiap kelipatan penarikan Rp ${fee.tierAmount}"
    }

/** "Masukkan Kode PIN" (web: the PIN drawer of WithdrawOverview). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PinSheet(
    pin: String,
    checking: Boolean,
    error: String?,
    onPinChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
    ) {
        Column(
            Modifier
                .reportsUserActivity()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Masukkan Kode PIN",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.Black,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("PIN", fontSize = 14.sp, color = ArusColors.TextPrimary)
            OutlinedTextField(
                value = pin,
                onValueChange = reportingUserActivity(onPinChange),
                singleLine = true,
                placeholder = { Text("● ● ● ● ● ●", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 20.sp, textAlign = TextAlign.Center, letterSpacing = 6.sp),
                shape = RoundedCornerShape(8.dp),
                colors = whiteFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            error?.let { Text(it, color = ArusColors.Danger, fontSize = 13.sp) }
            ArusButton(label = "Tarik Dana", loading = checking, onClick = onSubmit)
        }
    }
}

/** "Konfirmasi & Persetujuan" with the backend's terms (web: custom-confirm modal). */
@Composable
private fun TermsDialog(html: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val text = remember(html) { AnnotatedString.fromHtml(html) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.widthIn(max = 400.dp).reportsUserActivity()) {
            Column(
                Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Filled.Info, contentDescription = null, tint = AlertAmber, modifier = Modifier.size(28.dp))
                Text("Konfirmasi & Persetujuan", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ArusColors.TextPrimary)
                Text(
                    text,
                    fontSize = 14.sp,
                    color = Gray600,
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                )
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DialogButton("Ya", ArusColors.Primary, onConfirm)
                    DialogButton("Batal", ArusColors.Danger, onDismiss)
                }
            }
        }
    }
}

/** web: the loading modal while the Saridana apply runs. */
@Composable
private fun ApplyingDialog() {
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.widthIn(max = 320.dp)) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                CircularProgressIndicator(color = ArusColors.Primary)
                Text(
                    "Sedang memproses permintaan\npenarikan dana kamu...",
                    fontSize = 14.sp,
                    color = Gray600,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** web: ModalAlert success, "Lihat Status Transaksi". */
@Composable
private fun SuccessDialog(message: String, onDone: () -> Unit) {
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.widthIn(max = 380.dp).reportsUserActivity()) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(80.dp).background(Color(0xFFE6F6F5), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = ArusColors.BrandGreen, modifier = Modifier.size(48.dp))
                }
                Text("Transaksi Kamu Berhasil!", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = ArusColors.TextPrimary, textAlign = TextAlign.Center)
                Text(message, fontSize = 14.sp, color = Gray600, textAlign = TextAlign.Center)
                ArusButton(label = "Lihat Status Transaksi", loading = false, onClick = onDone, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 14.sp, color = Gray500)
        Text(value, fontSize = 14.sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, color = Gray800)
    }
}

@Composable
private fun SectionGap() {
    Spacer(Modifier.fillMaxWidth().height(4.dp).background(Color(0xFFF3F4F6)))
}

@Composable
private fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF111827), modifier = modifier.padding(bottom = 8.dp))
}

@Composable
private fun NoticeBox(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, background: Color, border: Color) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .background(background, RoundedCornerShape(8.dp))
            .border(BorderStroke(1.dp, border), RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Text(text, fontSize = 13.sp, color = ArusColors.TextPrimary, modifier = Modifier.padding(start = 8.dp))
    }
}

/** web: shine skeleton cards. */
@Composable
private fun ColumnScope.Skeleton() {
    listOf(224.dp, 160.dp).forEach { height ->
        Box(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
                .height(height)
                .background(Color(0xFFF3F4F6), RoundedCornerShape(16.dp)),
        )
    }
}

private const val SLIDER_STEP = 5_000L
private const val MAX_AMOUNT_DIGITS = 12
private const val GAUGE_GAP = 100f

private val Gray400 = Color(0xFF9CA3AF)
private val Gray500 = Color(0xFF6B7280)
private val Gray600 = Color(0xFF4B5563)
private val Gray700 = Color(0xFF374151)
private val Gray800 = Color(0xFF1F2937)
private val AlertAmber = Color(0xFFF59E0B)
private val AlertAmberBg = Color(0xFFFFFBE6)
private val AlertAmberBorder = Color(0xFFFFE58F)
private val InfoBlue = Color(0xFF1677FF)
private val InfoBg = Color(0xFFE6F4FF)
private val InfoBorder = Color(0xFF91CAFF)
