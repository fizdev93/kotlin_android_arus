package id.arus.app.feature.address.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.arus.app.core.ui.PageHeader
import id.arus.app.core.ui.reportsUserActivity
import id.arus.app.feature.account.ui.GhostButton
import id.arus.app.feature.address.AddressFormUiState.Field
import id.arus.app.feature.address.AddressFormViewModel
import id.arus.app.feature.address.AddressListViewModel
import id.arus.app.feature.address.DeliveryAddressItem
import id.arus.app.feature.location.LocationItem
import id.arus.app.feature.verification.ui.AntTextField
import id.arus.app.feature.verification.ui.FormItem
import id.arus.app.feature.verification.ui.NoticeEffect
import id.arus.app.feature.verification.ui.SearchableSelect

// ── Alamat (web: pages/Account/DeliveryAddress) ──

@Composable
fun AddressListScreen(
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (id: String) -> Unit,
    viewModel: AddressListViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    NoticeEffect(state.notice, snackbarHostState, viewModel::onNoticeShown)

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .background(PageBackground),
        ) {
            PageHeader(title = "Alamat", dark = false, onBack = onBack)
            Box(Modifier.weight(1f)) {
                if (state.loading) {
                    // web: one 120 px .shine block.
                    Box(
                        Modifier
                            .padding(16.dp)
                            .fillMaxWidth()
                            .height(120.dp)
                            .background(Gray100, RoundedCornerShape(12.dp)),
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(state.items) { item ->
                            AddressCard(
                                item = item,
                                onDelete = { viewModel.onDelete(item) },
                                onEdit = { onEdit(item.id) },
                                onMakeDefault = { viewModel.onMakeDefault(item) },
                            )
                        }
                    }
                }
            }
            // web: the fixed white footer with "Tambahkan Alamat".
            Box(
                Modifier
                    .fillMaxWidth()
                    .shadow(8.dp)
                    .background(Color.White)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(start = 32.dp, end = 32.dp, top = 12.dp, bottom = 20.dp),
            ) {
                GhostButton("Tambahkan Alamat", loading = false, onClick = onAdd)
            }
        }
        SnackbarHost(
            snackbarHostState,
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 80.dp),
        )
    }

    state.confirmDelete?.let {
        // web: Modal.confirm "Question".
        AlertDialog(
            onDismissRequest = viewModel::onDeleteDismiss,
            modifier = Modifier.reportsUserActivity(),
            title = { Text("Question", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
            text = { Text("Apakah anda yakin ingin menghapus alamat ini?", fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = viewModel::onDeleteConfirm) { Text("Ya", color = Teal) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::onDeleteDismiss) { Text("Batal", color = Gray700) }
            },
            containerColor = Color.White,
        )
    }
}

@Composable
private fun AddressCard(
    item: DeliveryAddressItem,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    onMakeDefault: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(12.dp))
            .border(1.dp, CardBorder, RoundedCornerShape(12.dp))
            .padding(16.dp),
    ) {
        Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    item.receiverName + (item.receiverPhone?.takeIf { it.isNotBlank() }?.let { "  ($it)" } ?: ""),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Gray900,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                Text(item.address, fontSize = 12.sp, lineHeight = 18.sp, color = Gray500, modifier = Modifier.padding(bottom = 4.dp))
            }
            Text(
                if (item.isPrivate) "Pribadi" else "Kantor",
                fontSize = 12.sp,
                color = Gray500,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        item.addressDetail?.takeIf { it.isNotBlank() }?.let {
            Text(it, fontSize = 13.sp, lineHeight = 20.sp, color = Gray500, modifier = Modifier.padding(bottom = 12.dp))
        }
        if (item.isPrivate) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SmallButton("Hapus", textColor = Danger, border = null, onClick = onDelete)
                SmallButton("Ubah", textColor = Gray900, border = Gray300, onClick = onEdit)
                SmallButton("Alamat Utama", textColor = Teal, border = Teal, onClick = onMakeDefault)
            }
        }
    }
}

/** antd Button size="small" (text, default or ghost primary). */
@Composable
private fun SmallButton(label: String, textColor: Color, border: Color?, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(4.dp),
        border = border?.let { BorderStroke(1.dp, it) } ?: BorderStroke(0.dp, Color.Transparent),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = textColor),
        contentPadding = PaddingValues(horizontal = 8.dp),
        modifier = Modifier.height(28.dp),
    ) {
        Text(label, fontSize = 12.sp)
    }
}

// ── Tambah / Edit Alamat (web: components/AddressForm in a full-height drawer) ──

@Composable
fun AddressFormScreen(
    onClose: () -> Unit,
    viewModel: AddressFormViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    NoticeEffect(state.notice, snackbarHostState, viewModel::onNoticeShown)
    LaunchedEffect(viewModel) { viewModel.saved.collect { onClose() } }

    val locate = rememberCurrentLocation(
        onFound = viewModel::onCurrentLocation,
        onUnavailable = viewModel::onLocationUnavailable,
    )

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Color.White),
        ) {
            PageHeader(title = if (state.editing) "Edit Alamat" else "Tambah Alamat", dark = false, onBack = onClose)
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                LocationButton(
                    text = state.formattedAddress.ifBlank { "Gunakan lokasi anda saat ini" },
                    loading = state.geocoding,
                    onClick = { if (!state.geocoding) locate() },
                )

                FormItem(label = "Nama Penerima", error = state.errors[Field.ReceiverName], required = true) {
                    AntTextField(state.receiverName, viewModel::onReceiverNameChange, "", state.errors[Field.ReceiverName] != null)
                }
                FormItem(label = "No HP Penerima (opsional)", error = state.errors[Field.PhoneNumber]) {
                    AntTextField(
                        state.phoneNumber,
                        viewModel::onPhoneNumberChange,
                        "",
                        state.errors[Field.PhoneNumber] != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    )
                }
                LocationSelect("Provinsi", state.provinces, state.province, state.errors[Field.Province], viewModel::onProvinceChange)
                LocationSelect("Kota", state.cities, state.city, state.errors[Field.City], viewModel::onCityChange)
                LocationSelect("Kecamatan", state.regions, state.region, state.errors[Field.Region], viewModel::onRegionChange)
                LocationSelect("Kelurahan", state.towns, state.town, state.errors[Field.Town], viewModel::onTownChange)
                FormItem(label = "Alamat Lengkap", error = state.errors[Field.Detail], required = true) {
                    AntTextField(
                        state.detail,
                        viewModel::onDetailChange,
                        "",
                        state.errors[Field.Detail] != null,
                        singleLine = false,
                        minLines = 4,
                    )
                }
                GhostButton(
                    "Simpan Alamat",
                    loading = state.saving,
                    onClick = viewModel::save,
                    modifier = Modifier.padding(top = 20.dp, bottom = 12.dp),
                )
            }
        }
        state.mapCenter?.let { center ->
            MapPickerSheet(
                center = center,
                formattedAddress = state.formattedAddress,
                onPoint = viewModel::onMapPoint,
                onUseLocation = { viewModel.onUseLocation() },
                onDismiss = viewModel::onMapDismiss,
            )
        }
        SnackbarHost(
            snackbarHostState,
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp),
        )
    }

    if (state.locationDenied) {
        // web: the "Lokasi" drawer with "Akses lokasi tidak diizinkan".
        AlertDialog(
            onDismissRequest = viewModel::onLocationDeniedDismiss,
            modifier = Modifier.reportsUserActivity(),
            title = {
                Text(
                    "Akses lokasi tidak diizinkan",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            text = {
                Text(
                    "Harap izinkan lokasi di menu pengaturan",
                    fontSize = 14.sp,
                    color = Gray500,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                GhostButton("Mengerti", loading = false, onClick = viewModel::onLocationDeniedDismiss)
            },
            containerColor = Color.White,
        )
    }
}

/** web: the bordered "Gunakan lokasi anda saat ini" button with the aim icon. */
@Composable
private fun LocationButton(text: String, loading: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(6.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Color.Black.copy(alpha = 0.2f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
            if (loading) {
                CircularProgressIndicator(Modifier.size(16.dp).padding(top = 2.dp), strokeWidth = 2.dp, color = Teal)
            } else {
                Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = Color.Black.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
            }
            Text(
                text,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = Color.Black.copy(alpha = 0.7f),
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@Composable
private fun LocationSelect(
    label: String,
    options: List<LocationItem>,
    selected: id.arus.app.feature.location.LocationId?,
    error: String?,
    onSelect: (id.arus.app.feature.location.LocationId) -> Unit,
) {
    FormItem(label = label, error = error, required = true) {
        SearchableSelect(
            options = options,
            selected = selected?.let { id -> options.firstOrNull { it.id.key == id.key } },
            optionKey = { it.id.key },
            optionLabel = { it.name },
            onSelect = { onSelect(it.id) },
            placeholder = label,
            isError = error != null,
        )
    }
}

private val PageBackground = Color(0xFFF9F9F9)
private val CardBorder = Color(0xFFE6E7EA)
private val Gray100 = Color(0xFFF3F4F6)
private val Gray300 = Color(0xFFD9D9D9)
private val Gray500 = Color(0xFF6B7280)
private val Gray700 = Color(0xFF374151)
private val Gray900 = Color(0xFF111827)
private val Teal = Color(0xFF15929E)
private val Danger = Color(0xFFFF4D4F)
