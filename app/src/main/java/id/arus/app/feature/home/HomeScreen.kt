package id.arus.app.feature.home

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.ContextCompat
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import id.arus.app.R
import id.arus.app.core.ui.BottomNav
import id.arus.app.core.ui.BottomNavHeight
import id.arus.app.core.ui.LightStatusBarIcons
import id.arus.app.core.ui.MainTab
import id.arus.app.core.ui.icons.IconlyIcons
import id.arus.app.core.ui.reportsUserActivity
import id.arus.app.core.ui.theme.ArusColors
import id.arus.app.feature.account.KycState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Beranda, same layout as the web's Dashboard (arus_ui_new src/pages/Dashboard): header picture
 * with the logo, notifications and logout; the balance card; the EWA bill warning; the feature
 * shortcuts; the banners; and the bottom navigation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onLoggedOut: () -> Unit,
    onTransactions: () -> Unit,
    onAccount: () -> Unit,
    onNotifications: () -> Unit,
    onWithdraw: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    LaunchedEffect(viewModel) { viewModel.loggedOut.collect { onLoggedOut() } }
    LaunchedEffect(viewModel) { viewModel.openWithdraw.collect { onWithdraw() } }
    LifecycleResumeEffect(viewModel) {
        viewModel.onResumed()
        onPauseOrDispose {}
    }
    NotificationPermissionRequest(state.askNotificationPermission, viewModel::onNotificationPermissionAsked)
    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        viewModel.onNoticeShown()
        // Own scope: clearing the notice restarts this effect, which must not cancel the snackbar.
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(notice)
        }
    }
    LightStatusBarIcons()

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.White),
    ) {
        Column(Modifier.fillMaxSize()) {
            PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = viewModel::refresh,
                modifier = Modifier.weight(1f),
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState),
                ) {
                    Header(
                        state = state,
                        onNotifications = onNotifications,
                        onLogout = viewModel::logout,
                    )
                    Features(state = state, onClick = viewModel::onFeatureClick)
                    Banners(state.banners)
                    Spacer(Modifier.height(16.dp))
                }
            }
            BottomNav(
                selected = MainTab.Home,
                onSelect = { tab ->
                    when (tab) {
                        MainTab.Home -> Unit
                        MainTab.Transactions -> onTransactions()
                        MainTab.Profile -> onAccount()
                    }
                },
            )
        }

        // The status bar icons stay white: once the header picture scrolls away they get a
        // dark backdrop, faded in over the first 120 dp of scrolling.
        val fadePx = with(LocalDensity.current) { 120.dp.toPx() }
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .graphicsLayer { alpha = (scrollState.value / fadePx).coerceIn(0f, 1f) }
                .background(StatusBarBackdrop),
        )

        state.alert?.let { alert ->
            SubmissionAlertCard(alert = alert, onDismiss = viewModel::onAlertDismiss)
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = BottomNavHeight),
        )
    }

    if (state.kycDialogOpen) {
        KycDialog(kyc = state.kyc, onStart = viewModel::onKycStart, onDismiss = viewModel::onKycDialogDismiss)
    }
}

// ── Header and balance card ──

@Composable
private fun Header(state: HomeUiState, onNotifications: () -> Unit, onLogout: () -> Unit) {
    // web: a 345 px box with the picture behind it (absolute inset-0 object-cover); here the
    // picture also runs under the status bar.
    Box(Modifier.fillMaxWidth()) {
        Image(
            painter = painterResource(R.drawable.home_header),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.matchParentSize(),
        )
        Column(Modifier.fillMaxWidth()) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = HeaderHeight)
                    .padding(bottom = 16.dp),
            ) {
                TopBar(
                    unread = state.unreadNotifications,
                    onNotifications = onNotifications,
                    onLogout = onLogout,
                    loggingOut = state.loggingOut,
                )
                BalanceCard(state)
            }
        }
    }
}

/** web: TopBar transparent, hiddenBack, logo in the middle. */
@Composable
private fun TopBar(unread: Int, onNotifications: () -> Unit, onLogout: () -> Unit, loggingOut: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(80.dp)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(72.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Image(
                painter = painterResource(R.drawable.app_logo),
                contentDescription = "ARUS",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(width = 150.dp, height = 40.dp),
            )
        }
        Row(Modifier.width(72.dp), horizontalArrangement = Arrangement.End) {
            // The badge is a sibling of the clipped tap area, so it can stick out of it.
            Box(Modifier.size(32.dp)) {
                Box(
                    Modifier
                        .matchParentSize()
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClickLabel = "Notifikasi", onClick = onNotifications),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(IconlyIcons.Notification, contentDescription = "Notifikasi", tint = Color.White, modifier = Modifier.size(24.dp))
                }
                if (unread > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 2.dp, y = (-2).dp)
                            .heightIn(min = 16.dp)
                            .widthIn(min = 16.dp)
                            .background(BadgeRed, CircleShape)
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (unread > 99) "99+" else unread.toString(),
                            color = Color.White,
                            fontSize = 10.sp,
                            lineHeight = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            IconButton(onClick = onLogout, enabled = !loggingOut, modifier = Modifier.size(32.dp)) {
                Icon(IconlyIcons.Logout, contentDescription = "Keluar", tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }
    }
}

@Composable
private fun BalanceCard(state: HomeUiState) {
    Box(
        Modifier
            .padding(start = 20.dp, end = 20.dp, top = 12.dp)
            .fillMaxWidth()
            .shadow(10.dp, CardShape)
            .background(Color.White, CardShape)
            .clip(CardShape),
    ) {
        if (state.cardLoading) {
            CardSkeleton()
        } else {
            Column {
                ProfileRow(state.profile)
                HorizontalDivider(color = Color(0xFFF0F0F0))
                BalanceSection(state.balance)
            }
        }
    }
}

@Composable
private fun ProfileRow(profile: Profile?) {
    Row(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(ArusColors.Primary),
            contentAlignment = Alignment.Center,
        ) {
            val photo = profile?.photoUrl
            if (photo != null) {
                AsyncImage(
                    model = photo,
                    contentDescription = "Foto profil",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(profile?.initials.orEmpty(), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
        Column {
            Text(
                "Hello, ${profile?.name.orEmpty()}",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = Gray900,
            )
            Text(
                profile?.companyName.orEmpty(),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = ArusColors.Primary,
            )
        }
    }
}

@Composable
private fun BalanceSection(balance: Balance?) {
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 20.dp)) {
        Text("Saldo Kamu", fontSize = 12.sp, color = Gray500, modifier = Modifier.padding(bottom = 4.dp))
        Text(
            "Rp ${formatMoney(balance?.balance ?: 0.0)}",
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
            color = ArusColors.Primary,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(CircleShape)
                .background(Color(0xFFF3F4F6)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(balance?.progress ?: 0f)
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(ArusColors.Primary, ArusColors.BrandGreen))),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                buildAnnotatedString {
                    append("Siklus Baru Tanggal ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Gray800)) {
                        append("${balance?.cycleStart.orEmpty()} ${balance?.cycleDate.orEmpty()}".trim())
                    }
                },
                fontSize = 12.sp,
                color = Gray500,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                "${balance?.totalDays ?: 0} Hari",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = ArusColors.Primary,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

/** web: antd Skeleton active avatar, 3 rows. */
@Composable
private fun CardSkeleton() {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 180.dp)
            .padding(24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .background(SkeletonGray, CircleShape),
        )
        Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.weight(1f)) {
            SkeletonBar(0.4f)
            SkeletonBar(1f)
            SkeletonBar(1f)
            SkeletonBar(0.6f)
        }
    }
}

@Composable
private fun SkeletonBar(fraction: Float) {
    Box(
        Modifier
            .fillMaxWidth(fraction)
            .height(16.dp)
            .background(SkeletonGray, RoundedCornerShape(4.dp)),
    )
}

// ── Features, banners ──

@Composable
private fun Features(state: HomeUiState, onClick: (Feature) -> Unit) {
    Column(Modifier.padding(20.dp)) {
        when {
            state.featuresLoading -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SkeletonBar(0.4f)
                SkeletonBar(1f)
                SkeletonBar(0.7f)
            }
            state.features.isNotEmpty() -> {
                Text(state.featureLabel.ifBlank { "Fitur" }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Gray900)
                LazyRow(
                    modifier = Modifier.padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(state.features, key = { index, item -> "${item.id}-$index" }) { _, feature ->
                        FeatureItem(feature, onClick = { onClick(feature) })
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureItem(feature: Feature, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(72.dp)
            .clip(RoundedCornerShape(8.dp))
            // web: an inactive shortcut ignores taps (pointer-events: none) and looks the same.
            .clickable(enabled = feature.state == Feature.State.Active, role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.padding(top = 8.dp, start = 8.dp)) {
            Box(Modifier.size(54.dp)) {
                AsyncImage(
                    model = feature.icon,
                    contentDescription = feature.label,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
                feature.badgeIcon?.let { badge ->
                    AsyncImage(
                        model = badge,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .offset(x = (-8).dp, y = (-8).dp)
                            .size(24.dp),
                    )
                }
            }
        }
        Text(
            feature.label,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            color = Gray700,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
        )
    }
}

@Composable
private fun Banners(banners: List<Banner>) {
    if (banners.isEmpty()) return
    Column(
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        banners.forEach { banner ->
            Column {
                val fallback = painterResource(R.drawable.banner_default)
                AsyncImage(
                    model = banner.imageUrl.ifBlank { null },
                    contentDescription = banner.title.ifBlank { null },
                    placeholder = fallback,
                    error = fallback,
                    fallback = fallback,
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp)),
                )
                if (banner.title.isNotBlank()) {
                    Text(
                        banner.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Gray800,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

// ── Submission alert and KYC dialog ──

/** web: antd message at the top, with the backend's HTML. */
@Composable
private fun SubmissionAlertCard(alert: SubmissionAlert, onDismiss: () -> Unit) {
    if (alert.autoDismiss) {
        LaunchedEffect(alert) {
            delay(ALERT_DURATION_MS)
            onDismiss()
        }
    }
    val (icon, tint) = when (alert.kind) {
        SubmissionAlert.Kind.Success -> Icons.Filled.CheckCircle to Color(0xFF52C41A)
        SubmissionAlert.Kind.Error -> Icons.Filled.Warning to Color(0xFFFF4D4F)
        SubmissionAlert.Kind.Info -> Icons.Filled.Info to Color(0xFF1677FF)
    }
    val text = remember(alert.html) { AnnotatedString.fromHtml(alert.html) }
    Box(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(shape = RoundedCornerShape(8.dp), color = Color.White, shadowElevation = 8.dp) {
            Row(
                modifier = Modifier.padding(start = 12.dp, top = 9.dp, bottom = 9.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                Text(
                    text,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = Color(0xE0000000),
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .weight(1f, fill = false),
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Tutup", tint = Gray400, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/** web: Dashboard/KycStatusModal. */
@Composable
private fun KycDialog(kyc: KycState, onStart: () -> Unit, onDismiss: () -> Unit) {
    val pending = kyc.status == KycState.KYC_PENDING
    val title: String
    val description: AnnotatedString
    val action: String
    when (kyc.status) {
        KycState.KYC_PENDING -> {
            title = "Verifikasi sedang ditinjau"
            description = AnnotatedString(
                "Data verifikasi Anda sedang ditinjau. Penarikan gaji dapat dilakukan setelah verifikasi disetujui.",
            )
            action = "Mengerti"
        }
        KycState.KYC_REJECTED -> {
            title = "Verifikasi ditolak"
            description = buildAnnotatedString {
                kyc.rejectionReason?.let {
                    withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = Color(0xFF374151))) { append("Alasan: $it\n") }
                }
                append("Silakan ulangi verifikasi untuk melanjutkan penarikan gaji.")
            }
            action = "Ulangi Verifikasi"
        }
        else -> {
            title = "Anda belum melengkapi profil"
            description = AnnotatedString(
                "Segera lengkapi profil yang diperlukan terlebih dahulu sebelum melanjutkan penarikan gaji.",
            )
            action = "Lengkapi Sekarang"
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            modifier = Modifier.widthIn(max = 380.dp).reportsUserActivity(),
        ) {
            Box {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(32.dp),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Tutup", tint = Gray400, modifier = Modifier.size(18.dp))
                }
                Column(
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 32.dp, bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        Modifier
                            .size(96.dp)
                            .background(Color(0xFFE6F6F5), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (pending) Icons.Filled.Info else IconlyIcons.Profile,
                            contentDescription = null,
                            tint = ArusColors.Primary,
                            modifier = Modifier.size(48.dp),
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Gray900, textAlign = TextAlign.Center)
                        Text(description, fontSize = 14.sp, lineHeight = 22.sp, color = ArusColors.TextMuted, textAlign = TextAlign.Center)
                    }
                    Button(
                        onClick = if (pending) onDismiss else onStart,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ArusColors.Button, contentColor = Color.White),
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .fillMaxWidth()
                            .height(40.dp),
                    ) {
                        Text(action, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

private val CardShape = RoundedCornerShape(16.dp)

/** web: the header box is 345 px high; the card sits inside it. */
private val HeaderHeight = 345.dp

private val Gray400 = Color(0xFF9CA3AF)
private val Gray500 = Color(0xFF6B7280)
private val Gray700 = Color(0xFF374151)
private val Gray800 = Color(0xFF1F2937)
private val Gray900 = Color(0xFF111827)
private val SkeletonGray = Color(0x0F000000)
private val BadgeRed = Color(0xFFEF4444)

/** The dark teal of the header picture, behind the status bar once it scrolls away. */
private val StatusBarBackdrop = Color(0xFF0B4A48)

private const val ALERT_DURATION_MS = 6_000L

/**
 * Asks once for the permission to show push notifications (Android 13+; web: requestPermission on
 * the Dashboard). Older versions allow them without asking.
 */
@Composable
private fun NotificationPermissionRequest(ask: Boolean, onAsked: () -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onAsked() }
    LaunchedEffect(ask) {
        if (!ask) return@LaunchedEffect
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (granted) onAsked() else launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
