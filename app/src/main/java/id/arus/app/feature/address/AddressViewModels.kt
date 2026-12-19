package id.arus.app.feature.address

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.arus.app.core.network.ApiError
import id.arus.app.feature.location.LocationId
import id.arus.app.feature.location.LocationIds
import id.arus.app.feature.location.LocationItem
import id.arus.app.feature.location.LocationService
import id.arus.app.ui.AddressFormRoute
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive

// ── Alamat (web: pages/Account/DeliveryAddress) ──

data class AddressListUiState(
    val items: List<DeliveryAddressItem> = emptyList(),
    val loading: Boolean = true,
    /** The address waiting for "Ya" in the delete question, or null. */
    val confirmDelete: DeliveryAddressItem? = null,
    val notice: String? = null,
)

@HiltViewModel
class AddressListViewModel @Inject constructor(private val service: DeliveryAddressService) : ViewModel() {

    private val uiState = MutableStateFlow(AddressListUiState())
    val state: StateFlow<AddressListUiState> = uiState.asStateFlow()

    private var job: Job? = null

    init {
        // The form refreshes the shared list after a save; show it here as it changes.
        viewModelScope.launch {
            service.addresses.collect { list -> uiState.update { it.copy(items = list) } }
        }
        perform { service.refresh() }
    }

    fun onDelete(item: DeliveryAddressItem) = uiState.update { it.copy(confirmDelete = item) }

    fun onDeleteDismiss() = uiState.update { it.copy(confirmDelete = null) }

    /** "Ya" in the question. */
    fun onDeleteConfirm() {
        val item = uiState.value.confirmDelete ?: return
        uiState.update { it.copy(confirmDelete = null) }
        perform {
            service.delete(item.id)
            service.refresh()
        }
    }

    /** "Alamat Utama". */
    fun onMakeDefault(item: DeliveryAddressItem) = perform {
        service.makeDefault(item)
        service.refresh()
    }

    fun onNoticeShown() = uiState.update { it.copy(notice = null) }

    /** web: each action shows the shimmer, then the list or the error toast. */
    private fun perform(action: suspend () -> Unit) {
        job?.cancel()
        uiState.update { it.copy(loading = true) }
        job = viewModelScope.launch {
            try {
                action()
                uiState.update { it.copy(loading = false) }
            } catch (e: ApiError) {
                uiState.update { it.copy(loading = false, notice = e.message) }
            }
        }
    }
}

// ── Tambah / Edit Alamat (web: components/AddressForm) ──

private typealias Field = AddressFormUiState.Field

data class MapPoint(val lat: Double, val lng: Double)

data class AddressFormUiState(
    val editing: Boolean = false,
    val receiverName: String = "",
    val phoneNumber: String = "",
    val province: LocationId? = null,
    val city: LocationId? = null,
    val region: LocationId? = null,
    val town: LocationId? = null,
    val detail: String = "",
    val provinces: List<LocationItem> = emptyList(),
    val cities: List<LocationItem> = emptyList(),
    val regions: List<LocationItem> = emptyList(),
    val towns: List<LocationItem> = emptyList(),
    /** The point picked on the map, or null. */
    val coordinate: MapPoint? = null,
    /** Address text of [coordinate], shown on the "Gunakan lokasi anda saat ini" button. */
    val formattedAddress: String = "",
    /** The map sheet is open, centred here. */
    val mapCenter: MapPoint? = null,
    /** Location permission denied or no fix: "Akses lokasi tidak diizinkan". */
    val locationDenied: Boolean = false,
    /** The backend is resolving the picked point. */
    val geocoding: Boolean = false,
    val errors: Map<Field, String> = emptyMap(),
    val saving: Boolean = false,
    val notice: String? = null,
) {
    enum class Field { ReceiverName, PhoneNumber, Province, City, Region, Town, Detail }
}

@HiltViewModel
class AddressFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val service: DeliveryAddressService,
    private val locationService: LocationService,
) : ViewModel() {

    /** Typed navigation keeps AddressFormRoute.id under its property name. */
    private val edited: DeliveryAddressItem? =
        savedStateHandle.get<String>(ROUTE_ID_KEY)?.let(service::find)

    private val uiState = MutableStateFlow(AddressFormUiState(editing = edited != null))
    val state: StateFlow<AddressFormUiState> = uiState.asStateFlow()

    private val savedEvents = Channel<Unit>(Channel.CONFLATED)

    /** The address is saved and the list refreshed: close the form. */
    val saved: Flow<Unit> = savedEvents.receiveAsFlow()

    private var citiesJob: Job? = null
    private var regionsJob: Job? = null
    private var townsJob: Job? = null

    init {
        viewModelScope.launch {
            val provinces = loadOrEmpty { locationService.provinces() }
            uiState.update { it.copy(provinces = provinces) }
        }
        edited?.let { item ->
            uiState.update {
                it.copy(
                    receiverName = item.receiverName,
                    phoneNumber = item.receiverPhone.orEmpty(),
                    detail = item.addressDetail.orEmpty(),
                    coordinate = item.coordinate?.takeIf { c -> c.lat != 0.0 && c.lng != 0.0 }?.let { c -> MapPoint(c.lat, c.lng) },
                    formattedAddress = item.coordinate?.detail.orEmpty(),
                )
            }
            applyLocation(LocationIds(item.provinceId, item.cityId, item.regionId, item.townId))
        }
    }

    fun onReceiverNameChange(value: String) = edit(Field.ReceiverName) { it.copy(receiverName = value) }
    fun onPhoneNumberChange(value: String) = edit(Field.PhoneNumber) { it.copy(phoneNumber = value) }
    fun onDetailChange(value: String) = edit(Field.Detail) { it.copy(detail = value) }
    fun onTownChange(value: LocationId) = edit(Field.Town) { it.copy(town = value) }

    fun onProvinceChange(value: LocationId) {
        if (value == uiState.value.province) return
        edit(Field.Province) { it.copy(province = value, city = null, region = null, town = null) }
        loadCities(value)
    }

    fun onCityChange(value: LocationId) {
        if (value == uiState.value.city) return
        edit(Field.City) { it.copy(city = value, region = null, town = null) }
        loadRegions(value)
    }

    fun onRegionChange(value: LocationId) {
        if (value == uiState.value.region) return
        edit(Field.Region) { it.copy(region = value, town = null) }
        loadTowns(value)
    }

    // ── Map ──

    /** The device location was found: open the map there (web: getPosition). */
    fun onCurrentLocation(point: MapPoint) = uiState.update { it.copy(mapCenter = point, coordinate = point) }

    /** No permission or no fix. */
    fun onLocationUnavailable() = uiState.update { it.copy(locationDenied = true) }

    fun onLocationDeniedDismiss() = uiState.update { it.copy(locationDenied = false) }

    fun onMapDismiss() = uiState.update { it.copy(mapCenter = null) }

    /** The map's centre pin moved (drag or search), with its address text when known. */
    fun onMapPoint(point: MapPoint, formattedAddress: String?) = uiState.update {
        it.copy(coordinate = point, formattedAddress = formattedAddress ?: it.formattedAddress)
    }

    /** "Gunakan Lokasi": asks the backend for the address ids of the point, then fills the form. */
    fun onUseLocation(): Boolean {
        val point = uiState.value.coordinate
        if (point == null || point.lat == 0.0 || point.lng == 0.0) {
            uiState.update { it.copy(notice = "Pilih lokasi terlebih dahulu") }
            return false
        }
        uiState.update { it.copy(mapCenter = null, geocoding = true) }
        viewModelScope.launch {
            val result = locationService.lookupLatLng(point.lat, point.lng)
            uiState.update { it.copy(geocoding = false) }
            if (result != null) {
                uiState.update { it.copy(detail = result.address, errors = it.errors - Field.Detail) }
                applyLocation(result.ids)
            }
        }
        return true
    }

    // ── Save ──

    /** "Simpan Alamat". */
    fun save() {
        val current = uiState.value
        if (current.saving) return
        val errors = validate(current)
        if (errors.isNotEmpty()) {
            uiState.update { it.copy(errors = errors) }
            return
        }
        val request = SaveAddressRequest(
            receiverName = current.receiverName,
            townId = current.town ?: return,
            detail = current.detail,
            useDefault = edited?.useDefault ?: JsonPrimitive(0),
            receiverPhoneNumber = current.phoneNumber.ifEmpty { null },
            coordinate = current.coordinate
                ?.takeIf { it.lat != 0.0 && it.lng != 0.0 }
                ?.let { SaveCoordinate(it.lat, it.lng, current.formattedAddress) },
            id = edited?.rawId,
        )
        uiState.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                service.save(request)
                // web: fetchList after the save; a failed reload leaves the old list.
                try {
                    service.refresh()
                } catch (ignored: ApiError) {
                }
                uiState.update { it.copy(saving = false) }
                savedEvents.send(Unit)
            } catch (e: ApiError) {
                uiState.update {
                    if (e.code == DeliveryAddressService.TOWN_NOT_FOUND_CODE) {
                        it.copy(saving = false, errors = it.errors + (Field.Town to e.message))
                    } else {
                        it.copy(saving = false, notice = e.message)
                    }
                }
            }
        }
    }

    fun onNoticeShown() = uiState.update { it.copy(notice = null) }

    private fun validate(state: AddressFormUiState): Map<Field, String> = buildMap {
        if (state.receiverName.isBlank()) put(Field.ReceiverName, "Nama penerima tidak boleh kosong")
        if (!state.phoneNumber.all(Char::isDigit)) put(Field.PhoneNumber, "No HP harus berupa angka")
        if (state.province == null) put(Field.Province, "Provinsi harus dipilih")
        if (state.city == null) put(Field.City, "Kota harus dipilih")
        if (state.region == null) put(Field.Region, "Kecamatan harus diisi")
        if (state.town == null) put(Field.Town, "Kelurahan harus diisi")
        if (state.detail.isBlank()) put(Field.Detail, "Kolom ini harus diisi")
    }

    /** Fills the four levels and loads the list below each one. */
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
        ids.provinceId?.let(::loadCities)
        ids.cityId?.let(::loadRegions)
        ids.regionId?.let(::loadTowns)
    }

    private fun loadCities(provinceId: LocationId) {
        citiesJob?.cancel(); regionsJob?.cancel(); townsJob?.cancel()
        uiState.update { it.copy(cities = emptyList(), regions = emptyList(), towns = emptyList()) }
        citiesJob = viewModelScope.launch {
            val cities = loadOrEmpty { locationService.cities(provinceId) }
            uiState.update { it.copy(cities = cities) }
        }
    }

    private fun loadRegions(cityId: LocationId) {
        regionsJob?.cancel(); townsJob?.cancel()
        uiState.update { it.copy(regions = emptyList(), towns = emptyList()) }
        regionsJob = viewModelScope.launch {
            val regions = loadOrEmpty { locationService.regions(cityId) }
            uiState.update { it.copy(regions = regions) }
        }
    }

    private fun loadTowns(regionId: LocationId) {
        townsJob?.cancel()
        uiState.update { it.copy(towns = emptyList()) }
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

    private inline fun edit(field: Field, crossinline change: (AddressFormUiState) -> AddressFormUiState) {
        uiState.update { change(it).copy(errors = it.errors - field) }
    }

    companion object {
        /** Name of [AddressFormRoute.id]. */
        const val ROUTE_ID_KEY = "id"
    }
}
