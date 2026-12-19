package id.arus.app.feature.verification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.arus.app.core.network.ApiError
import id.arus.app.core.session.SessionStore
import id.arus.app.feature.account.SARIDANA_GATEWAY
import id.arus.app.feature.verification.AddressInfoUiState.Field
import id.arus.app.feature.location.LocationId
import id.arus.app.feature.location.LocationIds
import id.arus.app.feature.location.LocationItem
import id.arus.app.feature.location.LocationService
import id.arus.app.feature.location.isPostalCode
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddressInfoUiState(
    val addressDetail: String = "",
    val zipCode: String = "",
    val province: LocationId? = null,
    val city: LocationId? = null,
    val region: LocationId? = null,
    val town: LocationId? = null,
    val rt: String = "",
    val rw: String = "",
    val maritalStatus: String = "",
    val income: String = "",
    val provinces: List<LocationItem> = emptyList(),
    val cities: List<LocationItem> = emptyList(),
    val regions: List<LocationItem> = emptyList(),
    val towns: List<LocationItem> = emptyList(),
    val zipSearching: Boolean = false,
    /** The lookup failed for a network/server reason: offer "Coba lagi". */
    val zipFailed: Boolean = false,
    val errors: Map<Field, String> = emptyMap(),
    val saving: Boolean = false,
    /** One-off message (the web's toast); cleared by [AddressInfoViewModel.onNoticeShown]. */
    val notice: String? = null,
) {
    enum class Field { AddressDetail, ZipCode, Province, City, Region, Town, Rt, Rw, MaritalStatus, Income }
}

/** Verification step 2 (web: src/pages/verification/AddressInfo). */
@HiltViewModel
class AddressInfoViewModel @Inject constructor(
    private val verificationService: VerificationService,
    private val locationService: LocationService,
    private val sessionStore: SessionStore,
) : ViewModel() {

    private val uiState = MutableStateFlow(AddressInfoUiState())
    val state: StateFlow<AddressInfoUiState> = uiState.asStateFlow()

    private val savedEvents = Channel<Unit>(Channel.CONFLATED)

    /** The address is saved (and the application submitted when needed): go on. */
    val saved: Flow<Unit> = savedEvents.receiveAsFlow()

    /** Lowercase submit-application status; "draft" means the application still has to be sent. */
    private var submissionStatus = ""

    private var citiesJob: Job? = null
    private var regionsJob: Job? = null
    private var townsJob: Job? = null
    private var zipJob: Job? = null

    init {
        viewModelScope.launch {
            val provinces = try {
                locationService.provinces()
            } catch (e: ApiError) {
                emptyList()
            }
            uiState.update { it.copy(provinces = provinces) }
        }
        viewModelScope.launch {
            submissionStatus = try {
                verificationService.getSubmissionStatus()
            } catch (e: ApiError) {
                ""
            }
        }
        viewModelScope.launch { prefill() }
    }

    fun onAddressDetailChange(value: String) = edit(Field.AddressDetail) { it.copy(addressDetail = value.take(ADDRESS_MAX)) }
    fun onRtChange(value: String) = edit(Field.Rt) { it.copy(rt = value.filter(Char::isDigit).take(3)) }
    fun onRwChange(value: String) = edit(Field.Rw) { it.copy(rw = value.filter(Char::isDigit).take(3)) }
    fun onMaritalStatusChange(value: String) = edit(Field.MaritalStatus) { it.copy(maritalStatus = value) }
    fun onIncomeChange(value: String) = edit(Field.Income) { it.copy(income = value) }
    fun onTownChange(value: LocationId) = edit(Field.Town) { it.copy(town = value) }

    fun onProvinceChange(value: LocationId) {
        edit(Field.Province) { it.copy(province = value, city = null, region = null, town = null) }
        loadCities(value)
    }

    fun onCityChange(value: LocationId) {
        edit(Field.City) { it.copy(city = value, region = null, town = null) }
        loadRegions(value)
    }

    fun onRegionChange(value: LocationId) {
        edit(Field.Region) { it.copy(region = value, town = null) }
        loadTowns(value)
    }

    /** Typing a postal code clears the village; 5 digits look the area up (web: onValuesChange). */
    fun onZipCodeChange(value: String) {
        val zip = value.filter(Char::isDigit).take(5)
        if (zip == uiState.value.zipCode) return
        zipJob?.cancel()
        edit(Field.ZipCode) { it.copy(zipCode = zip, town = null, zipSearching = false, zipFailed = false) }
        if (isPostalCode(zip)) searchZip(zip)
    }

    fun retryZipSearch() {
        val zip = uiState.value.zipCode
        if (isPostalCode(zip)) searchZip(zip)
    }

    fun onNoticeShown() = uiState.update { it.copy(notice = null) }

    fun submit() {
        val current = uiState.value
        if (current.saving) return
        val errors = validate(current)
        if (errors.isNotEmpty()) {
            uiState.update { it.copy(errors = errors) }
            return
        }
        uiState.update { it.copy(saving = true, errors = emptyMap()) }
        viewModelScope.launch {
            try {
                verificationService.saveAddress(
                    Address(
                        addressDetail = current.addressDetail.trim(),
                        province = current.province,
                        city = current.city,
                        region = current.region,
                        town = current.town,
                        rt = current.rt,
                        rw = current.rw,
                        zipCode = current.zipCode,
                        maritalStatus = current.maritalStatus,
                        income = current.income,
                    ),
                )
                // submit-application only exists for Saridana; other clients never reach "draft".
                val isSaridana = sessionStore.session.first().paymentGateway == SARIDANA_GATEWAY
                if (isSaridana || submissionStatus == "draft") verificationService.submitApplication()
            } catch (e: ApiError) {
                uiState.update { it.copy(saving = false, notice = e.message) }
                return@launch
            }
            uiState.update { it.copy(saving = false) }
            savedEvents.send(Unit)
        }
    }

    private suspend fun prefill() {
        val saved = try {
            verificationService.getAddress()
        } catch (e: ApiError) {
            return
        }
        if (saved.province == null) return
        // Each level only counts when the one above it is there (web: AddressInfo's syncedAddr).
        val city = saved.city
        val region = saved.region.takeIf { city != null }
        uiState.update {
            it.copy(
                addressDetail = saved.addressDetail,
                zipCode = saved.zipCode,
                province = saved.province,
                city = city,
                region = region,
                town = saved.town,
                rt = saved.rt,
                rw = saved.rw,
                maritalStatus = saved.maritalStatus,
                income = saved.income,
            )
        }
        loadCities(saved.province)
        city?.let(::loadRegions)
        region?.let(::loadTowns)
    }

    private fun searchZip(zip: String) {
        zipJob?.cancel()
        uiState.update { it.copy(zipSearching = true, zipFailed = false) }
        zipJob = viewModelScope.launch {
            try {
                val result = locationService.lookupPostalCode(zip)
                applyLocation(result.ids)
                val notice = if (result.ids.townId != null) {
                    "Alamat ditemukan: ${result.address}"
                } else {
                    result.villages.singleOrNull()?.let(::applyLocation)
                    PICK_TOWN
                }
                uiState.update { it.copy(zipSearching = false, notice = notice) }
            } catch (e: ApiError) {
                when {
                    e.code == "0404" || e.status == 404 ->
                        uiState.update { it.copy(zipSearching = false, notice = ZIP_NOT_FOUND) }
                    e.code == "0422" || e.status == 422 ->
                        uiState.update { it.copy(zipSearching = false, notice = e.message) }
                    else ->
                        uiState.update { it.copy(zipSearching = false, zipFailed = true, notice = ZIP_FAILED) }
                }
            }
        }
    }

    /** Fills the four levels from a lookup and loads the lists below each one. */
    private fun applyLocation(ids: LocationIds) {
        uiState.update {
            it.copy(
                province = ids.provinceId,
                city = ids.cityId,
                region = ids.regionId,
                town = ids.townId,
                errors = it.errors - setOf(Field.Province, Field.City, Field.Region, Field.Town),
            )
        }
        ids.provinceId?.let(::loadCities) ?: clearBelow(Level.Province)
        ids.cityId?.let(::loadRegions) ?: clearBelow(Level.City)
        ids.regionId?.let(::loadTowns) ?: clearBelow(Level.Region)
    }

    private enum class Level { Province, City, Region }

    private fun clearBelow(level: Level) {
        when (level) {
            Level.Province -> {
                citiesJob?.cancel(); regionsJob?.cancel(); townsJob?.cancel()
                uiState.update { it.copy(cities = emptyList(), regions = emptyList(), towns = emptyList()) }
            }
            Level.City -> {
                regionsJob?.cancel(); townsJob?.cancel()
                uiState.update { it.copy(regions = emptyList(), towns = emptyList()) }
            }
            Level.Region -> {
                townsJob?.cancel()
                uiState.update { it.copy(towns = emptyList()) }
            }
        }
    }

    private fun loadCities(provinceId: LocationId) {
        clearBelow(Level.Province)
        citiesJob = viewModelScope.launch {
            val cities = loadOrEmpty { locationService.cities(provinceId) }
            uiState.update { it.copy(cities = cities) }
        }
    }

    private fun loadRegions(cityId: LocationId) {
        clearBelow(Level.City)
        regionsJob = viewModelScope.launch {
            val regions = loadOrEmpty { locationService.regions(cityId) }
            uiState.update { it.copy(regions = regions) }
        }
    }

    private fun loadTowns(regionId: LocationId) {
        clearBelow(Level.Region)
        townsJob = viewModelScope.launch {
            val towns = loadOrEmpty { locationService.towns(regionId) }
            uiState.update { it.copy(towns = towns) }
        }
    }

    private suspend fun loadOrEmpty(load: suspend () -> List<LocationItem>): List<LocationItem> =
        try {
            load()
        } catch (e: ApiError) {
            emptyList()
        }

    private fun validate(state: AddressInfoUiState): Map<Field, String> = buildMap {
        if (state.addressDetail.isBlank()) put(Field.AddressDetail, "Alamat tidak boleh kosong")
        when {
            state.zipCode.isEmpty() -> put(Field.ZipCode, "Kode pos tidak boleh kosong")
            !isPostalCode(state.zipCode) -> put(Field.ZipCode, "Kode pos harus 5 digit angka")
        }
        if (state.province == null) put(Field.Province, "Provinsi harus dipilih")
        if (state.city == null) put(Field.City, "Kota harus dipilih")
        if (state.region == null) put(Field.Region, "Kecamatan harus dipilih")
        if (state.town == null) put(Field.Town, "Kelurahan harus dipilih")
        if (state.rt.isEmpty()) put(Field.Rt, REQUIRED)
        if (state.rw.isEmpty()) put(Field.Rw, REQUIRED)
        if (state.maritalStatus.isEmpty()) put(Field.MaritalStatus, "Pilih status pernikahan")
        if (state.income.isEmpty()) put(Field.Income, "Pilih penghasilan")
    }

    private inline fun edit(field: Field, crossinline change: (AddressInfoUiState) -> AddressInfoUiState) {
        uiState.update { change(it).copy(errors = it.errors - field) }
    }

    companion object {
        const val ADDRESS_MAX = 190

        /** label → value sent, as on the web. */
        val MARITAL_OPTIONS = listOf("Sudah" to "Sudah menikah", "Belum" to "Belum Menikah")
        val INCOME_OPTIONS = listOf(
            "Dibawah 5 Juta" to "Dibawah 5 Juta",
            "5 - 7.5 Juta" to "5 - 7.5 Juta",
            "7.5 - 12.5 Juta" to "7.5-12.5 juta",
            "Diatas 12.5 Juta" to "Diatas 12.5 juta",
        )

        const val REQUIRED = "Wajib diisi"
        const val PICK_TOWN = "Pilih kelurahan dari daftar wilayah"
        const val ZIP_NOT_FOUND = "Kode pos tidak ditemukan"
        const val ZIP_FAILED = "Gagal mencari kode pos, coba lagi"
    }
}
