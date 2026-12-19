package id.arus.app.feature.notification.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import id.arus.app.core.ui.PageHeader
import id.arus.app.core.ui.icons.IconlyIcons
import id.arus.app.feature.notification.AppNotification
import id.arus.app.feature.notification.NotificationService
import id.arus.app.feature.notification.NotificationViewModel
import kotlinx.coroutines.flow.distinctUntilChanged

/** Notifikasi (web: pages/Notification). Not a tab: a back button and no bottom navigation. */
@Composable
fun NotificationScreen(
    onBack: () -> Unit,
    onOpen: (AppNotification) -> Unit,
    viewModel: NotificationViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val loadMore by rememberUpdatedState(viewModel::loadMore)

    // As on Transaksi, the next page loads when the end of the list shows (web: a "Selanjutnya" button).
    // Restarted after each page: when short pages still fit on the screen, the end stays in view and
    // would not signal again.
    LaunchedEffect(listState, state.currentPage) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 1
        }.distinctUntilChanged().collect { atEnd -> if (atEnd) loadMore() }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.White),
    ) {
        PageHeader(title = "Notifikasi", dark = false, onBack = onBack)
        Box(Modifier.weight(1f)) {
            val items = state.shownItems
            when {
                state.initialLoading -> Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = Teal600, modifier = Modifier.size(32.dp))
                }
                state.initialError -> LoadError(onRetry = viewModel::retry, modifier = Modifier.padding(top = 60.dp))
                items.isEmpty() -> Text(
                    "Tidak ada notifikasi",
                    color = Gray500,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 60.dp),
                )
                else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(items, key = { index, item -> "${item.id}-$index" }) { _, item ->
                        NotificationRow(
                            item = item,
                            onClick = {
                                viewModel.markAsRead(item)
                                onOpen(item)
                            },
                        )
                    }
                    if (state.loadingMore) {
                        item {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(color = Teal600, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                            }
                        }
                    }
                    if (state.moreError) item { LoadError(onRetry = viewModel::retry, small = true) }
                    item { Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars)) }
                }
            }
        }
    }
}

@Composable
private fun NotificationRow(item: AppNotification, onClick: () -> Unit) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            NotificationIcon(item)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.title, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = Gray900)
                if (item.body.isNotEmpty()) {
                    Text(
                        item.body,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = Gray600,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(item.date, fontSize = 12.sp, color = Gray400, modifier = Modifier.padding(top = 4.dp))
            }
            if (!item.read) {
                Box(
                    Modifier
                        .align(Alignment.CenterVertically)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Red500)
                        .semantics { contentDescription = "Belum dibaca" },
                )
            }
        }
        HorizontalDivider(color = Gray100)
    }
}

/** The backend's image, or the bell when there is none or it fails to load. */
@Composable
private fun NotificationIcon(item: AppNotification) {
    var failed by remember(item.image) { mutableStateOf(false) }
    val modifier = Modifier
        .size(40.dp)
        .clip(RoundedCornerShape(4.dp))
    if (item.image == null || failed) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Icon(IconlyIcons.Notification, contentDescription = null, tint = Teal600, modifier = Modifier.size(28.dp))
        }
    } else {
        AsyncImage(
            model = item.image,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            onError = { failed = true },
            modifier = modifier,
        )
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
            NotificationService.LIST_ERROR,
            fontSize = 14.sp,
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

private val Gray100 = Color(0xFFF3F4F6)
private val Gray400 = Color(0xFF9CA3AF)
private val Gray500 = Color(0xFF6B7280)
private val Gray600 = Color(0xFF4B5563)
private val Gray900 = Color(0xFF111827)
private val Red500 = Color(0xFFEF4444)
private val Teal600 = Color(0xFF0D9488)
