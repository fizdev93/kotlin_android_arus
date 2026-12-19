package id.arus.app.feature.verification.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.arus.app.R
import id.arus.app.feature.verification.AddressInfoUiState
import id.arus.app.feature.verification.AddressInfoViewModel
import id.arus.app.feature.verification.RegistrationInfoUiState
import id.arus.app.feature.verification.RegistrationInfoViewModel
import id.arus.app.feature.verification.VerificationSessionViewModel
import id.arus.app.feature.location.LocationItem

/** Step 1, data diri (web: /verification, RegistrationInfo). */
@Composable
fun RegistrationInfoScreen(
    onSaved: () -> Unit,
    onLoggedOut: () -> Unit,
    viewModel: RegistrationInfoViewModel = hiltViewModel(),
    session: VerificationSessionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val busy by session.busy.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) { viewModel.saved.collect { onSaved() } }
    LaunchedEffect(session) { session.loggedOut.collect { onLoggedOut() } }
    NoticeEffect(state.notice, snackbarHostState, viewModel::onNoticeShown)

    val errors = state.errors
    VerificationPage(
        snackbarHostState = snackbarHostState,
        onLogout = session::logout,
        logoutEnabled = !busy,
        step = 1,
        bottomBar = {
            BottomBarRow {
                MintButton(
                    label = "Selanjutnya",
                    loading = state.saving,
                    onClick = viewModel::submit,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    ) {
        FormItem("Email", errors[RegistrationInfoUiState.Field.Email]) {
            AntTextField(
                value = state.email,
                onValueChange = viewModel::onEmailChange,
                placeholder = "Masukkan alamat email",
                isError = RegistrationInfoUiState.Field.Email in errors,
                leadingIcon = Icons.Filled.Email,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            )
        }
        FormItem("Jenis Kelamin", errors[RegistrationInfoUiState.Field.Gender]) {
            ChoiceButtons(
                options = listOf(
                    "Laki - laki" to RegistrationInfoViewModel.GENDER_MALE,
                    "Perempuan" to RegistrationInfoViewModel.GENDER_FEMALE,
                ),
                selected = state.gender,
                onSelect = viewModel::onGenderChange,
                isError = RegistrationInfoUiState.Field.Gender in errors,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FormItem("Tempat Lahir", errors[RegistrationInfoUiState.Field.PlaceOfBirth], Modifier.weight(1f)) {
                AntTextField(
                    value = state.placeOfBirth,
                    onValueChange = viewModel::onPlaceOfBirthChange,
                    placeholder = "Kota lahir",
                    isError = RegistrationInfoUiState.Field.PlaceOfBirth in errors,
                    leadingIcon = Icons.Filled.Place,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
            }
            FormItem("Tanggal Lahir", errors[RegistrationInfoUiState.Field.BirthDate], Modifier.weight(1f)) {
                DateField(
                    value = state.birthDate,
                    onValueChange = viewModel::onBirthDateChange,
                    placeholder = "Pilih tanggal",
                    isError = RegistrationInfoUiState.Field.BirthDate in errors,
                )
            }
        }
        if (state.isSaridana) {
            FormItem("Pendidikan Terakhir", errors[RegistrationInfoUiState.Field.Education]) {
                SearchableSelect(
                    options = state.educationOptions,
                    selected = state.educationOptions.firstOrNull { it.code.content == state.education?.content },
                    optionKey = { it.code.content },
                    optionLabel = { it.name },
                    onSelect = { viewModel.onEducationChange(it.code) },
                    placeholder = "Pilih pendidikan terakhir",
                    isError = RegistrationInfoUiState.Field.Education in errors,
                    loading = state.educationLoading,
                    enabled = !state.educationLoading,
                )
            }
            FormItem("Nama Ibu Kandung", errors[RegistrationInfoUiState.Field.MotherName]) {
                AntTextField(
                    value = state.motherName,
                    onValueChange = viewModel::onMotherNameChange,
                    placeholder = "Masukkan nama ibu kandung",
                    isError = RegistrationInfoUiState.Field.MotherName in errors,
                    leadingIcon = Icons.Filled.Person,
                )
            }
        }
    }
}

/** Step 2, alamat (web: /verification/address, AddressInfo). */
@Composable
fun AddressInfoScreen(
    onSaved: () -> Unit,
    onBack: () -> Unit,
    onLoggedOut: () -> Unit,
    viewModel: AddressInfoViewModel = hiltViewModel(),
    session: VerificationSessionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val busy by session.busy.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) { viewModel.saved.collect { onSaved() } }
    LaunchedEffect(session) { session.loggedOut.collect { onLoggedOut() } }
    NoticeEffect(state.notice, snackbarHostState, viewModel::onNoticeShown)
    BackHandler(enabled = !state.saving, onBack = onBack)

    val errors = state.errors
    VerificationPage(
        snackbarHostState = snackbarHostState,
        onLogout = session::logout,
        logoutEnabled = !busy,
        bottomBar = {
            BottomBarRow {
                Box(Modifier.weight(1f)) {
                    GrayLinkButton("Sebelumnya", onClick = onBack, enabled = !state.saving)
                }
                MintButton(
                    label = "Selanjutnya",
                    loading = state.saving,
                    onClick = viewModel::submit,
                    modifier = Modifier.weight(1f),
                )
            }
        },
    ) {
        FormItem("Alamat (Domisili)", errors[AddressInfoUiState.Field.AddressDetail], required = true) {
            AntTextField(
                value = state.addressDetail,
                onValueChange = viewModel::onAddressDetailChange,
                placeholder = "Masukkan alamat lengkap",
                isError = AddressInfoUiState.Field.AddressDetail in errors,
                singleLine = false,
                minLines = 4,
            )
        }
        FormItem("Kode Pos", errors[AddressInfoUiState.Field.ZipCode], required = true) {
            AntTextField(
                value = state.zipCode,
                onValueChange = viewModel::onZipCodeChange,
                placeholder = "00000",
                isError = AddressInfoUiState.Field.ZipCode in errors,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                trailing = if (state.zipSearching) {
                    { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Ant.Primary) }
                } else {
                    null
                },
            )
            if (state.zipFailed) {
                Row(Modifier.padding(top = 4.dp)) {
                    Text("Gagal mencari kode pos. ", color = Ant.Error, fontSize = 14.sp)
                    Text(
                        "Coba lagi",
                        color = Ant.Error,
                        fontSize = 14.sp,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier.clickableText(viewModel::retryZipSearch),
                    )
                }
            }
        }
        LocationSelect("Provinsi", "Pilih Provinsi", state.provinces, state.province?.key, errors[AddressInfoUiState.Field.Province]) {
            viewModel.onProvinceChange(it.id)
        }
        LocationSelect("Kota / Kabupaten", "Pilih Kota", state.cities, state.city?.key, errors[AddressInfoUiState.Field.City]) {
            viewModel.onCityChange(it.id)
        }
        LocationSelect("Kecamatan", "Pilih Kecamatan", state.regions, state.region?.key, errors[AddressInfoUiState.Field.Region]) {
            viewModel.onRegionChange(it.id)
        }
        LocationSelect("Kelurahan", "Pilih Kelurahan", state.towns, state.town?.key, errors[AddressInfoUiState.Field.Town]) {
            viewModel.onTownChange(it.id)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FormItem("RT", errors[AddressInfoUiState.Field.Rt], Modifier.weight(1f), required = true) {
                AntTextField(
                    value = state.rt,
                    onValueChange = viewModel::onRtChange,
                    placeholder = "000",
                    isError = AddressInfoUiState.Field.Rt in errors,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                )
            }
            FormItem("RW", errors[AddressInfoUiState.Field.Rw], Modifier.weight(1f), required = true) {
                AntTextField(
                    value = state.rw,
                    onValueChange = viewModel::onRwChange,
                    placeholder = "000",
                    isError = AddressInfoUiState.Field.Rw in errors,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                )
            }
        }
        FormItem("Apakah anda sudah menikah?", errors[AddressInfoUiState.Field.MaritalStatus], required = true) {
            ChoiceButtons(
                options = AddressInfoViewModel.MARITAL_OPTIONS,
                selected = state.maritalStatus,
                onSelect = viewModel::onMaritalStatusChange,
                isError = AddressInfoUiState.Field.MaritalStatus in errors,
            )
        }
        FormItem("Berapa penghasilan anda sebulan?", errors[AddressInfoUiState.Field.Income], required = true) {
            RadioList(
                options = AddressInfoViewModel.INCOME_OPTIONS,
                selected = state.income,
                onSelect = viewModel::onIncomeChange,
            )
        }
    }
}

@Composable
private fun LocationSelect(
    label: String,
    placeholder: String,
    options: List<LocationItem>,
    selectedKey: String?,
    error: String?,
    onSelect: (LocationItem) -> Unit,
) {
    FormItem(label, error, required = true) {
        SearchableSelect(
            options = options,
            selected = options.firstOrNull { it.id.key == selectedKey },
            optionKey = { it.id.key },
            optionLabel = { it.name },
            onSelect = onSelect,
            placeholder = placeholder,
            isError = error != null,
        )
    }
}

/** Step 3, Instagram (web: /verification/social-media, SocialMedia). Either button ends verification. */
@Composable
fun SocialMediaScreen(
    onFinished: () -> Unit,
    session: VerificationSessionViewModel = hiltViewModel(),
) {
    val busy by session.busy.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(session) { session.verified.collect { onFinished() } }

    VerificationPage(
        snackbarHostState = snackbarHostState,
        onLogout = {},
        logoutEnabled = false,
        showHeader = false,
        bottomBar = {
            BottomBarRow {
                GrayLinkButton("Lewati", onClick = session::finish, enabled = !busy, modifier = Modifier.fillMaxWidth())
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(INSTAGRAM_GREETING, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Ant.Gray900)
            Spacer(Modifier.height(8.dp))
            Text(
                "Follow instagram kami agar bisa mendapatkan informasi terkait promosi atau ikut serta acara lucky draw.",
                fontSize = 14.sp,
                lineHeight = 22.sp,
                color = Ant.Gray500,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(120.dp))
        OutlinedButton(
            onClick = {
                session.finish()
                uriHandler.openUri(INSTAGRAM_URL)
            },
            enabled = !busy,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, Ant.Border),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Ant.Text),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .height(40.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.instagram_logo),
                contentDescription = "Instagram",
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(INSTAGRAM_LABEL, fontSize = 16.sp, color = Color.Black.copy(alpha = 0.88f))
        }
    }
}

private fun Modifier.clickableText(onClick: () -> Unit): Modifier = clickable(onClick = onClick)

// web: config/brands.ts, arus.instagram
private const val INSTAGRAM_URL = "https://www.instagram.com/arusid_official"
private const val INSTAGRAM_LABEL = "ArusID"
private const val INSTAGRAM_GREETING = "Hai, sobat Arus!"
