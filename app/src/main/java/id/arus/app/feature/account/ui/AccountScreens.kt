package id.arus.app.feature.account.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import id.arus.app.R
import id.arus.app.core.ui.BottomNav
import id.arus.app.core.ui.LightStatusBarIcons
import id.arus.app.core.ui.MainTab
import id.arus.app.core.ui.PageHeader
import id.arus.app.core.ui.icons.IconlyIcons
import id.arus.app.core.ui.reportingUserActivity
import id.arus.app.core.ui.theme.ArusColors
import id.arus.app.feature.account.AccountViewModel
import id.arus.app.feature.account.ChangePinStep
import id.arus.app.feature.account.ChangePinViewModel
import id.arus.app.feature.verification.ui.FormItem
import id.arus.app.feature.verification.ui.NoticeEffect
import id.arus.app.feature.verification.ui.antFieldColors

// ── Saya (web: pages/Account) ──

@Composable
fun AccountScreen(
    onAddress: () -> Unit,
    onChangePin: () -> Unit,
    onTerms: () -> Unit,
    onPrivacy: () -> Unit,
    onNotifications: () -> Unit,
    onLoggedOut: () -> Unit,
    onTab: (MainTab) -> Unit,
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.loggedOut.collect { onLoggedOut() } }
    LightStatusBarIcons()

    Column(
        Modifier
            .fillMaxSize()
            .background(PageBackground),
    ) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            Box(Modifier.fillMaxWidth()) {
                // web: a strip of the dashboard picture with the TopBar on it.
                Image(
                    painter = painterResource(R.drawable.home_header),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier
                        .matchParentSize()
                        .padding(bottom = HeaderOverlap),
                )
                Column(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
                    AccountTopBar(onNotifications)
                    Spacer(Modifier.height(HeaderOverlap))
                }
                // web: a 60 px avatar with a white ring, half over the picture.
                Avatar(
                    photoUrl = state.photoUrl,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = 44.dp, y = (-4).dp),
                )
            }

            Column(
                Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                AccountCard {
                    Column(Modifier.padding(24.dp)) {
                        Text(
                            state.name ?: AccountViewModel.NAME_FALLBACK,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Gray900,
                        )
                        Text(
                            state.companyName ?: AccountViewModel.COMPANY_FALLBACK,
                            fontSize = 14.sp,
                            color = Gray600,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }

                AccountCard {
                    Text(
                        "Akun",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Gray900,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                    )
                    HorizontalDivider(color = Gray100)
                    MenuRow(Icons.Outlined.Home, "Alamat Saya", onClick = onAddress)
                    HorizontalDivider(color = Gray100)
                    MenuRow(Icons.Outlined.Lock, "Ubah PIN", onClick = onChangePin)
                    HorizontalDivider(color = Gray100)
                    MenuRow(Icons.AutoMirrored.Outlined.List, "Ketentuan Layanan", onClick = onTerms)
                    HorizontalDivider(color = Gray100)
                    MenuRow(Icons.Outlined.Info, "Privasi & Kebijakan", onClick = onPrivacy)
                    HorizontalDivider(color = Gray100)
                    MenuRow(
                        IconlyIcons.Logout,
                        "Keluar",
                        danger = true,
                        loading = state.loggingOut,
                        onClick = viewModel::logout,
                    )
                }
            }
        }
        BottomNav(selected = MainTab.Profile, onSelect = onTab)
    }
}

/** web: TopBar transparent, hiddenBack, the logo and the notification bell. */
@Composable
private fun AccountTopBar(onNotifications: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(HeaderHeight)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(32.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Image(
                painter = painterResource(R.drawable.app_logo),
                contentDescription = "ARUS",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(width = 150.dp, height = 40.dp),
            )
        }
        IconButton(onClick = onNotifications, modifier = Modifier.size(32.dp)) {
            Icon(IconlyIcons.Notification, contentDescription = "Notifikasi", tint = Color.White, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun Avatar(photoUrl: String?, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(60.dp)
            .clip(CircleShape)
            .background(AvatarGray)
            .border(3.dp, Color.White, CircleShape),
    ) {
        if (photoUrl != null) {
            AsyncImage(
                model = photoUrl,
                contentDescription = "Foto profil",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .padding(3.dp)
                    .clip(CircleShape),
            )
        }
    }
}

/** web: antd Card with rounded-xl shadow-sm border-0. */
@Composable
private fun AccountCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.White,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(content = content)
    }
}

@Composable
private fun MenuRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    danger: Boolean = false,
    loading: Boolean = false,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = !loading, role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (danger) DangerRed else ArusColors.Primary, modifier = Modifier.size(20.dp))
        Text(
            label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = if (danger) DangerText else Gray900,
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
        )
        if (loading) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Gray400)
        } else {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Gray400, modifier = Modifier.size(16.dp))
        }
    }
}

// ── Ubah PIN (web: pages/Account/ChangePassword) ──

@Composable
fun ChangePinScreen(
    onBack: () -> Unit,
    onChanged: (message: String) -> Unit,
    onTab: (MainTab) -> Unit,
    viewModel: ChangePinViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    NoticeEffect(state.notice, snackbarHostState, viewModel::onNoticeShown)
    LaunchedEffect(viewModel) { viewModel.changed.collect(onChanged) }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .background(PageBackground),
        ) {
            PageHeader(title = "Ubah PIN", dark = false, onBack = onBack)
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(16.dp),
            ) {
                if (state.step == ChangePinStep.Current) {
                    StepTitle("Masukkan PIN Saat Ini", "Untuk mengganti PIN, silakan masukkan PIN kamu saat ini")
                    FormItem(label = "PIN Saat Ini", error = state.currentPinError, required = true) {
                        PinInput(state.currentPin, viewModel::onCurrentPinChange, "Masukkan PIN", state.currentPinError != null)
                    }
                    GhostButton("Lanjutkan", loading = state.loading, onClick = viewModel::verify, modifier = Modifier.padding(top = 20.dp, bottom = 12.dp))
                } else {
                    StepTitle("Buat PIN Baru", "Masukkan PIN baru yang kuat dan mudah diingat")
                    FormItem(label = "PIN Baru", error = state.newPinError, required = true) {
                        PinInput(state.newPin, viewModel::onNewPinChange, "Masukkan PIN baru", state.newPinError != null)
                    }
                    FormItem(label = "Konfirmasi PIN Baru", error = state.confirmPinError, required = true) {
                        PinInput(state.confirmPin, viewModel::onConfirmPinChange, "Konfirmasi PIN baru", state.confirmPinError != null)
                    }
                    GhostButton("Ubah PIN", loading = state.loading, onClick = viewModel::change, modifier = Modifier.padding(top = 20.dp, bottom = 12.dp))
                    TextButton(
                        onClick = viewModel::backToCurrent,
                        colors = ButtonDefaults.textButtonColors(contentColor = Gray900),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Kembali", fontSize = 14.sp)
                    }
                }
            }
            BottomNav(selected = MainTab.Profile, onSelect = onTab)
        }
        SnackbarHost(
            snackbarHostState,
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 80.dp),
        )
    }
}

@Composable
private fun StepTitle(title: String, subtitle: String) {
    Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Gray900, modifier = Modifier.padding(bottom = 8.dp))
    Text(subtitle, fontSize = 14.sp, color = Gray500, modifier = Modifier.padding(bottom = 24.dp))
}

/** antd Input.Password, numeric, with the show/hide toggle. */
@Composable
private fun PinInput(value: String, onValueChange: (String) -> Unit, placeholder: String, isError: Boolean) {
    var visible by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = reportingUserActivity(onValueChange),
        placeholder = { Text(placeholder, fontSize = 16.sp) },
        singleLine = true,
        isError = isError,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        trailingIcon = {
            TextButton(onClick = { visible = !visible }) {
                Text(if (visible) "Sembunyikan" else "Lihat", fontSize = 12.sp, color = Gray500)
            }
        },
        shape = RoundedCornerShape(8.dp),
        colors = antFieldColors(),
        textStyle = TextStyle(fontSize = 16.sp),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** antd Button type="primary" ghost shape="round" size="large" (teal outline). */
@Composable
internal fun GhostButton(label: String, loading: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = { if (!loading) onClick() },
        shape = RoundedCornerShape(40.dp),
        border = BorderStroke(1.dp, ArusColors.Primary),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = ArusColors.Primary),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(18.dp), color = ArusColors.Primary, strokeWidth = 2.dp)
        } else {
            Text(label, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }
    }
}

// ── Ketentuan Layanan / Privasi & Kebijakan (web: pages/Terms, pages/PrivacyPolicy) ──

@Composable
fun TermsScreen(onBack: () -> Unit) = LegalPage("Ketentuan Layanan", LegalTexts.TERMS, onBack)

@Composable
fun PrivacyScreen(onBack: () -> Unit) = LegalPage("Privasi & Kebijakan", LegalTexts.PRIVACY, onBack)

@Composable
private fun LegalPage(title: String, blocks: List<LegalBlock>, onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Color.White),
    ) {
        PageHeader(title = title, dark = false, onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 80.dp),
        ) {
            blocks.forEach { block ->
                when (block) {
                    is LegalBlock.Title -> Text(
                        block.text,
                        fontSize = 24.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = Gray900,
                        modifier = Modifier.padding(top = 16.dp, bottom = 16.dp),
                    )
                    is LegalBlock.Heading -> Text(
                        block.text,
                        fontSize = 20.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = Gray900,
                        modifier = Modifier.padding(top = 24.dp, bottom = 12.dp),
                    )
                    is LegalBlock.Paragraph -> Text(
                        block.text,
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                        color = Gray700,
                        textAlign = TextAlign.Justify,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                    is LegalBlock.Bullets -> Column(
                        Modifier.padding(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        block.items.forEach { item ->
                            Row {
                                Text("•", fontSize = 16.sp, color = Gray700, modifier = Modifier.padding(end = 8.dp))
                                Text(item, fontSize = 16.sp, lineHeight = 24.sp, color = Gray700)
                            }
                        }
                    }
                    is LegalBlock.Note -> Text(
                        block.text,
                        fontSize = 14.sp,
                        color = Gray600,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
            }
        }
    }
}

private val PageBackground = Color(0xFFF9F9F9)
private val Gray100 = Color(0xFFF3F4F6)
private val Gray400 = Color(0xFF9CA3AF)
private val Gray500 = Color(0xFF6B7280)
private val Gray600 = Color(0xFF4B5563)
private val Gray700 = Color(0xFF374151)
private val Gray900 = Color(0xFF111827)
private val AvatarGray = Color(0xFFBFBFBF)
private val DangerRed = Color(0xFFE53E3E)
private val DangerText = Color(0xFFDC2626)

/** Height of the TopBar row; the picture runs [HeaderOverlap] further, half under the avatar. */
private val HeaderHeight = 80.dp
private val HeaderOverlap = 37.dp
