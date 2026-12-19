package id.arus.app.feature.transaction.ui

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import id.arus.app.R
import id.arus.app.core.ui.BottomNav
import id.arus.app.core.ui.BottomNavHeight
import id.arus.app.core.ui.LightStatusBarIcons
import id.arus.app.core.ui.MainTab
import id.arus.app.core.ui.PageHeader
import id.arus.app.core.ui.theme.ArusColors
import id.arus.app.feature.home.formatMoney
import id.arus.app.feature.transaction.GroceryOrderItem
import id.arus.app.feature.transaction.ProductType
import id.arus.app.feature.transaction.StatusTone
import id.arus.app.feature.transaction.TransactionDetail
import id.arus.app.feature.transaction.TransactionDetailViewModel
import id.arus.app.feature.transaction.TransactionDetails
import id.arus.app.feature.transaction.TransactionHistoryViewModel
import id.arus.app.feature.transaction.TransactionItem
import id.arus.app.feature.transaction.statusBadge
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

// ── Transaksi (web: pages/TransactionHistory) ──

@Composable
fun TransactionHistoryScreen(
    onOpen: (id: String) -> Unit,
    onTab: (MainTab) -> Unit,
    viewModel: TransactionHistoryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val loadMore by rememberUpdatedState(viewModel::loadMore)

    // web: an IntersectionObserver on a sentinel under the list. Restarted after each page: when short
    // pages still fit on the screen, the end stays in view and would not signal again.
    LaunchedEffect(listState, state.currentPage) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 1
        }.distinctUntilChanged().collect { atEnd -> if (atEnd) loadMore() }
    }
    LightStatusBarIcons()

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.White),
    ) {
        PageHeader(title = "Transaksi", dark = true)
        Box(Modifier.weight(1f)) {
            when {
                state.initialLoading -> Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)) {
                    HistoryShimmer(rows = 6)
                }
                state.initialError -> LoadError(onRetry = viewModel::retry, modifier = Modifier.padding(vertical = 48.dp))
                state.items.isEmpty() -> Text(
                    "Belum ada riwayat transaksi",
                    color = Gray500,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                )
                else -> LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(state.items, key = { index, item -> "${item.id}-$index" }) { _, item ->
                        HistoryRow(item, onClick = { onOpen(item.id) })
                    }
                    if (state.loadingMore) item { HistoryShimmer(rows = 2) }
                    if (state.moreError) item { LoadError(onRetry = viewModel::retry, small = true) }
                }
            }
        }
        BottomNav(selected = MainTab.Transactions, onSelect = onTab)
    }
}

@Composable
private fun HistoryRow(item: TransactionItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, Gray200, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                ProductIcon(item.productType, size = 20.dp)
                Text(
                    item.productAlias,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Gray900,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Text(
                "Rp ${formatMoney(item.amount)}",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Teal600,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            Text(item.date, fontSize = 12.sp, color = Gray500)
        }
        StatusChip(item.status, modifier = Modifier.padding(start = 8.dp))
    }
}

/** web: components/shimmer/HistoryShimmer. */
@Composable
private fun HistoryShimmer(rows: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(rows) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .border(1.dp, Gray100, RoundedCornerShape(8.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBox(width = 120.dp, height = 14.dp)
                    SkeletonBox(width = 80.dp, height = 14.dp)
                    SkeletonBox(width = 100.dp, height = 12.dp)
                }
                SkeletonBox(width = 70.dp, height = 24.dp, radius = 12.dp)
            }
        }
    }
}

@Composable
private fun LoadError(onRetry: () -> Unit, modifier: Modifier = Modifier, small: Boolean = false) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (small) 8.dp else 12.dp),
    ) {
        Text(
            "Gagal memuat riwayat transaksi",
            fontSize = if (small) 14.sp else TextUnit.Unspecified,
            color = Gray500,
            textAlign = TextAlign.Center,
        )
        OutlinedButton(
            onClick = onRetry,
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, Color(0xFFD9D9D9)),
        ) {
            Text("Coba lagi", color = Color(0xE0000000), fontSize = 14.sp)
        }
    }
}

// ── Detail (web: pages/TransactionHistory/Detail) ──

@Composable
fun TransactionDetailScreen(
    onBack: () -> Unit,
    onTab: (MainTab) -> Unit,
    viewModel: TransactionDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        viewModel.onNoticeShown()
        // Own scope: clearing the notice restarts this effect, which must not cancel the snackbar.
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(notice)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.White),
    ) {
        Column(Modifier.fillMaxSize()) {
            PageHeader(title = "Transaction Detail", dark = false, onBack = onBack)
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
            ) {
                val detail = state.detail
                when {
                    state.loading -> DetailCard { CardSkeleton() }
                    detail == null -> DetailCard {
                        Text("Data tidak ditemukan", color = Gray500, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                    else -> {
                        SummaryCard(detail)
                        when (detail.productType) {
                            ProductType.LOAN -> detail.details?.let { LoanDetail(it) }
                            ProductType.BILL -> detail.details?.let { BillDetail(it) }
                            ProductType.GROCERIES -> GroceriesDetail(detail, confirming = state.confirming, onConfirm = viewModel::confirm)
                            else -> detail.details?.let { WithdrawDetail(it) }
                        }
                    }
                }
            }
            BottomNav(selected = MainTab.Transactions, onSelect = onTab)
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = BottomNavHeight),
        )
    }
}

@Composable
private fun SummaryCard(detail: TransactionDetail) {
    DetailCard {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                    ProductIcon(detail.productType, size = 24.dp)
                    Text(detail.productAlias, fontSize = 14.sp, color = Gray600, modifier = Modifier.padding(start = 8.dp))
                }
                Text(
                    "Rp ${formatMoney(detail.amount)}",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = Teal600,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                Text(detail.date, fontSize = 14.sp, color = Gray500)
            }
            StatusChip(detail.status, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** web: components/transaction/WithdrawComponent. */
@Composable
private fun WithdrawDetail(d: TransactionDetails) {
    DetailSection {
        DetailCard {
            d.transactionAmount?.let { AmountRow("Total Withdraw", "Rp ${formatMoney(it)}") }
            d.adminFee?.let { AmountRow("Admin Fee", "- Rp ${formatMoney(it)}", dividerBelow = true) }
            d.receivedAmount?.let { AmountRow("Amount to be Received", "Rp ${formatMoney(it)}", highlight = true) }
        }
        BankCard(d)
        d.withdrawReason?.takeIf { it.isNotBlank() }?.let { reason ->
            DetailCard {
                Text(
                    "Withdraw Reason",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Gray700,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                Text(reason, fontSize = 14.sp, color = Gray500)
            }
        }
    }
}

/** web: components/transaction/LoanComponent. */
@Composable
private fun LoanDetail(d: TransactionDetails) {
    DetailSection {
        DetailCard {
            d.transactionAmount?.let { AmountRow("Loan Amount", "Rp ${formatMoney(it)}") }
            d.adminFee?.let { AmountRow("Admin Fee", "- Rp ${formatMoney(it)}", dividerBelow = true) }
            d.receivedAmount?.let { AmountRow("Amount to be Received", "Rp ${formatMoney(it)}", highlight = true) }
            ReferenceAndNotes(d)
        }
        BankCard(d)
    }
}

/** web: components/transaction/BillComponent. */
@Composable
private fun BillDetail(d: TransactionDetails) {
    DetailSection {
        DetailCard {
            d.bankImageUrl?.takeIf { it.isNotBlank() }?.let { image ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 12.dp)) {
                    AsyncImage(
                        model = image,
                        contentDescription = "provider",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .height(32.dp)
                            .widthIn(max = 96.dp),
                    )
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(d.bankAccountNumber.orEmpty(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(d.bankAccountName.orEmpty(), fontSize = 12.sp, color = Gray400)
                    }
                }
                HorizontalDivider(color = Gray100, modifier = Modifier.padding(bottom = 4.dp))
            }
            d.transactionAmount?.let { AmountRow("Total Bill", "Rp ${formatMoney(it)}") }
            d.adminFee?.let { AmountRow("Admin Fee", "- Rp ${formatMoney(it)}", dividerBelow = true) }
            d.receivedAmount?.let { AmountRow("Amount to be Paid", "Rp ${formatMoney(it)}", highlight = true) }
            ReferenceAndNotes(d)
        }
    }
}

@Composable
private fun ReferenceAndNotes(d: TransactionDetails) {
    d.referenceCode?.takeIf { it.isNotBlank() }?.let { AmountRow("Reference Code", it, dividerAbove = true) }
    d.notes?.takeIf { it.isNotBlank() }?.let { AmountRow("Notes", it, dividerAbove = true) }
}

@Composable
private fun BankCard(d: TransactionDetails) {
    if (d.bankImageUrl.isNullOrBlank() && d.bankAccountName.isNullOrBlank()) return
    DetailCard {
        Text(
            "Bank Account Detail",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = Gray700,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            d.bankImageUrl?.takeIf { it.isNotBlank() }?.let { image ->
                AsyncImage(
                    model = image,
                    contentDescription = "bank",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .height(32.dp)
                        .widthIn(max = 96.dp),
                )
            }
            Column {
                Text(d.bankAccountName.orEmpty(), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Gray800)
                Text(d.bankAccountNumber.orEmpty(), fontSize = 14.sp, color = Gray500)
            }
        }
    }
}

/** web: components/transaction/GroceriesComponent. */
@Composable
private fun GroceriesDetail(detail: TransactionDetail, confirming: Boolean, onConfirm: () -> Unit) {
    val d = detail.details
    val items = d?.orderItems.orEmpty()
    val orderAmount = d?.orderAmount ?: 0.0
    val deliveryFee = d?.deliveryFee ?: 0.0
    val paymentFee = detail.paymentFee ?: 0.0
    val uriHandler = LocalUriHandler.current

    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedBox(PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            GroceryRow("Total Harga (${items.size} Barang)", "Rp ${formatMoney(orderAmount)}")
            GroceryRow("Ongkos Kirim", "Rp ${formatMoney(deliveryFee)}")
            GroceryRow("Biaya Admin", "Rp ${formatMoney(paymentFee)}")
            Row(Modifier.padding(vertical = 8.dp)) {
                Text(
                    "Total Amount",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Gray700,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Rp ${formatMoney(orderAmount + deliveryFee + paymentFee)}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Teal600,
                )
            }
        }

        if (items.isNotEmpty()) {
            OutlinedBox(PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                items.forEach { OrderItemRow(it) }
            }
        }

        OutlinedBox(PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
            d?.deliveryAddress?.address?.takeIf { it.isNotBlank() }?.let { address ->
                SectionTitle("Alamat Pengiriman", bottom = 4.dp)
                Text(address, fontSize = 14.sp, color = Gray600, modifier = Modifier.padding(bottom = 16.dp))
            }
            d?.deliveryName?.takeIf { it.isNotBlank() }?.let { courier ->
                SectionTitle("Kurir Pengiriman", bottom = 8.dp)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
                    d.deliveryImage?.takeIf { it.isNotBlank() }?.let { image ->
                        AsyncImage(
                            model = image,
                            contentDescription = courier,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .height(36.dp)
                                .widthIn(max = 96.dp),
                        )
                    }
                    Column {
                        Text("$courier — Rp ${formatMoney(deliveryFee)}", fontSize = 14.sp)
                        d.awbNo?.takeIf { it.isNotBlank() }?.let { Text("No Resi: $it", fontSize = 12.sp, color = Gray500) }
                    }
                }
                d.deliveryNote?.takeIf { it.isNotBlank() }?.let { note ->
                    val text = remember(note) { AnnotatedString.fromHtml(note) }
                    Text(text, fontSize = 12.sp, color = Gray500, modifier = Modifier.padding(top = 4.dp))
                }
            }
            d?.paymentChannelName?.takeIf { it.isNotBlank() }?.let { channel ->
                Spacer(Modifier.height(16.dp))
                SectionTitle("Metode Pembayaran", bottom = 8.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    d.paymentChannelImage?.takeIf { it.isNotBlank() }?.let { image ->
                        AsyncImage(
                            model = image,
                            contentDescription = channel,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .height(28.dp)
                                .widthIn(max = 96.dp),
                        )
                    }
                    Text(channel, fontSize = 14.sp)
                }
            }
        }

        // Shown while the order waits for confirmation, or when there is a claim link.
        val claimUrl = detail.claimUrl?.takeIf { it.isNotBlank() }
        if (claimUrl != null || detail.confirmationStatus == false) {
            OutlinedBox(PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                detail.confirmationMessage?.takeIf { it.isNotBlank() }?.let {
                    Text(it, fontSize = 12.sp, color = Gray500, modifier = Modifier.padding(bottom = 12.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (claimUrl != null) {
                        OutlinedButton(
                            onClick = { uriHandler.openUri(claimUrl) },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ClaimBlue),
                            contentPadding = PaddingValues(0.dp),
                            modifier = Modifier
                                .width(44.dp)
                                .height(40.dp),
                        ) {
                            Text("···", color = ClaimBlue, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Button(
                        onClick = onConfirm,
                        enabled = detail.confirmationStatus == false && !confirming,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AppPrimaryButton,
                            contentColor = Color.White,
                            disabledContainerColor = AppPrimaryButton.copy(alpha = 0.5f),
                            disabledContentColor = Color.White,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp),
                    ) {
                        Text(
                            if (confirming) "Memproses..." else "Selesaikan Pesanan",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, bottom: Dp) {
    Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Gray800, modifier = Modifier.padding(bottom = bottom))
}

@Composable
private fun GroceryRow(label: String, value: String) {
    Row(Modifier.padding(vertical = 8.dp)) {
        Text(label, fontSize = 14.sp, color = Gray500, modifier = Modifier.weight(1f))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Gray900, textAlign = TextAlign.End)
    }
    HorizontalDivider(color = Gray100)
}

@Composable
private fun OrderItemRow(item: GroceryOrderItem) {
    Row(Modifier.padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(
            model = item.image,
            contentDescription = item.skuName,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .width(80.dp)
                .heightIn(max = 80.dp)
                .clip(RoundedCornerShape(4.dp)),
        )
        Column(Modifier.padding(start = 12.dp)) {
            Text(item.skuName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("QTY: ${item.qty}", fontSize = 12.sp, color = Gray400)
            item.weight?.takeIf { it > 0 }?.let { Text(formatWeight(it), fontSize = 12.sp, color = Gray400) }
            Text("Rp ${formatMoney(item.amount)}", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Teal600)
        }
    }
}

/** web prints the number as is: 1.0 → "1", 0.5 → "0.5". */
private fun formatWeight(weight: Double): String =
    if (weight % 1.0 == 0.0) weight.toLong().toString() else weight.toString()

// ── Shared pieces ──

@Composable
private fun ProductIcon(productType: String?, size: Dp) {
    Image(
        painter = painterResource(if (productType == ProductType.GROCERIES) R.drawable.tx_groceries else R.drawable.tx_withdraw),
        contentDescription = null,
        modifier = Modifier.size(size),
    )
}

/** web: .badge with a dot on the left. */
@Composable
private fun StatusChip(status: String, modifier: Modifier = Modifier) {
    val badge = statusBadge(status)
    val (background, text, dot) = when (badge.tone) {
        StatusTone.Success -> Triple(Color(0xFFDCF3D4), Color(0xFF206A1F), Color(0xFF206A1F))
        StatusTone.Warning -> Triple(Color(0xFFFBF6C7), Color(0xFFB59D1C), Color(0xFFB59D1C))
        StatusTone.Danger -> Triple(Color(0xFFFFDCDC), Color(0xFF9D2828), Color(0xFF9D2828))
        StatusTone.Light -> Triple(Color(0xFFE8E8E8), Color(0xFF343434), Color(0xFF343434))
        StatusTone.Blue -> Triple(Color(0xFFDBE6FC), Color(0xFF686997), Color(0xFF1C4EB5))
    }
    Row(
        modifier = modifier
            .background(background, RoundedCornerShape(30.dp))
            .padding(start = 10.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(5.dp)
                .background(dot, CircleShape),
        )
        Text(badge.label, fontSize = 10.sp, lineHeight = 12.sp, color = text, modifier = Modifier.padding(start = 5.dp))
    }
}

/** web: antd Card with border-0 shadow-sm rounded-lg. */
@Composable
private fun DetailCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color.White,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(24.dp), content = content)
    }
}

/** web: mt-3 flex-col gap-3. */
@Composable
private fun DetailSection(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
private fun OutlinedBox(padding: PaddingValues, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, Gray200, RoundedCornerShape(8.dp))
            .background(Color.White, RoundedCornerShape(8.dp))
            .padding(padding),
        content = content,
    )
}

@Composable
private fun AmountRow(
    label: String,
    value: String,
    highlight: Boolean = false,
    dividerAbove: Boolean = false,
    dividerBelow: Boolean = false,
) {
    if (dividerAbove) HorizontalDivider(color = Gray100)
    Row(Modifier.padding(vertical = 8.dp)) {
        Text(label, fontSize = 14.sp, color = Gray500, modifier = Modifier.weight(1f))
        Text(
            value,
            fontSize = 14.sp,
            fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal,
            color = if (highlight) Teal600 else Gray800,
            textAlign = TextAlign.End,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
    if (dividerBelow) HorizontalDivider(color = Gray100)
}

/** web: antd Card loading. */
@Composable
private fun CardSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SkeletonBox(width = 140.dp, height = 16.dp)
        SkeletonBox(width = null, height = 16.dp)
        SkeletonBox(width = null, height = 16.dp)
        SkeletonBox(width = 200.dp, height = 16.dp)
    }
}

@Composable
private fun SkeletonBox(width: Dp?, height: Dp, radius: Dp = 4.dp) {
    Box(
        Modifier
            .then(if (width != null) Modifier.width(width) else Modifier.fillMaxWidth())
            .height(height)
            .background(SkeletonGray, RoundedCornerShape(radius)),
    )
}

private val Teal600 = Color(0xFF0D9488)
private val Gray100 = Color(0xFFF3F4F6)
private val Gray200 = Color(0xFFE5E7EB)
private val Gray400 = Color(0xFF9CA3AF)
private val Gray500 = Color(0xFF6B7280)
private val Gray600 = Color(0xFF4B5563)
private val Gray700 = Color(0xFF374151)
private val Gray800 = Color(0xFF1F2937)
private val Gray900 = Color(0xFF111827)
private val SkeletonGray = Color(0x0F000000)

/** web: .btn-app-primary. */
private val AppPrimaryButton = Color(0xFF37779C)
private val ClaimBlue = Color(0xFF1578A0)
