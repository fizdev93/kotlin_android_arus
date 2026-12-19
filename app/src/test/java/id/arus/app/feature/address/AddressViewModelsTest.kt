package id.arus.app.feature.address

import androidx.lifecycle.SavedStateHandle
import id.arus.app.core.network.BasicApiBody
import id.arus.app.feature.location.LatLngApiBody
import id.arus.app.feature.location.LatLngPayload
import id.arus.app.feature.location.LocationId
import id.arus.app.feature.location.LocationService
import id.arus.app.feature.verification.FakeLocationApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response

class FakeDeliveryAddressApi : DeliveryAddressApi {
    var addresses = mutableListOf(
        address(1, "Kantor Pusat", type = "office", default = 0),
        address(2, "Budi", type = "private", default = 1),
    )
    var saveResponse: () -> Response<BasicApiBody> = { Response.success(BasicApiBody(errorCode = "200")) }
    var deleteResponse: () -> Response<BasicApiBody> = { Response.success(BasicApiBody(errorCode = "200")) }

    val saved = mutableListOf<SaveAddressRequest>()
    val updated = mutableListOf<SaveAddressRequest>()
    val deleted = mutableListOf<String>()
    val madeDefault = mutableListOf<JsonPrimitive>()
    var listCalls = 0

    override suspend fun list(): Response<DeliveryAddressListApiBody> {
        listCalls++
        return Response.success(DeliveryAddressListApiBody(errorCode = "200", payload = addresses.toList()))
    }

    override suspend fun save(body: SaveAddressRequest): Response<BasicApiBody> {
        saved += body
        return saveResponse()
    }

    override suspend fun update(body: SaveAddressRequest): Response<BasicApiBody> {
        updated += body
        return saveResponse()
    }

    override suspend fun delete(id: String): Response<BasicApiBody> {
        deleted += id
        return deleteResponse()
    }

    override suspend fun makeDefault(body: MakeDefaultRequest): Response<BasicApiBody> {
        madeDefault += body.id
        return Response.success(BasicApiBody(errorCode = "200"))
    }

    companion object {
        fun address(id: Int, name: String, type: String, default: Int) = DeliveryAddressItem(
            rawId = JsonPrimitive(id),
            provinceId = LocationId(JsonPrimitive(31)),
            cityId = LocationId(JsonPrimitive(3171)),
            regionId = LocationId(JsonPrimitive(317101)),
            townId = LocationId(JsonPrimitive(3171011001)),
            receiverName = name,
            receiverPhone = "0812",
            address = "Tebet Barat, Tebet",
            addressDetail = "Jl. Tebet Barat No. $id",
            addressType = type,
            useDefault = JsonPrimitive(default),
            coordinate = AddressCoordinate(-6.2, 106.8, "Jl. Tebet Barat, Jakarta"),
        )
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AddressViewModelsTest {

    private val dispatcher = StandardTestDispatcher()
    private val api = FakeDeliveryAddressApi()
    private val service = DeliveryAddressService(api)
    private val locationApi = FakeLocationApi()
    private val locationService = LocationService(locationApi)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    // ── List ──

    @Test
    fun `the list loads with the main address first`() = runTest(dispatcher) {
        val viewModel = AddressListViewModel(service)
        assertTrue(viewModel.state.value.loading)
        advanceUntilIdle()

        val state = viewModel.state.value
        assertFalse(state.loading)
        assertEquals(listOf("2", "1"), state.items.map { it.id })
    }

    @Test
    fun `delete asks first, then deletes and reloads`() = runTest(dispatcher) {
        val viewModel = AddressListViewModel(service)
        advanceUntilIdle()
        val item = viewModel.state.value.items.first()

        viewModel.onDelete(item)
        assertEquals(item, viewModel.state.value.confirmDelete)
        viewModel.onDeleteDismiss()
        advanceUntilIdle()
        assertTrue(api.deleted.isEmpty())

        viewModel.onDelete(item)
        api.addresses.removeAll { it.id == item.id }
        viewModel.onDeleteConfirm()
        advanceUntilIdle()

        assertEquals(listOf("2"), api.deleted)
        assertEquals(listOf("1"), viewModel.state.value.items.map { it.id })
        assertNull(viewModel.state.value.confirmDelete)
    }

    @Test
    fun `a failed delete shows the backend message`() = runTest(dispatcher) {
        api.deleteResponse = { Response.success(BasicApiBody(errorCode = "400", message = "Alamat sedang dipakai")) }
        val viewModel = AddressListViewModel(service)
        advanceUntilIdle()

        viewModel.onDelete(viewModel.state.value.items.first())
        viewModel.onDeleteConfirm()
        advanceUntilIdle()

        assertEquals("Alamat sedang dipakai", viewModel.state.value.notice)
        assertFalse(viewModel.state.value.loading)
    }

    @Test
    fun `Alamat Utama sends the raw id and reloads`() = runTest(dispatcher) {
        val viewModel = AddressListViewModel(service)
        advanceUntilIdle()
        val before = api.listCalls

        viewModel.onMakeDefault(viewModel.state.value.items.last())
        advanceUntilIdle()

        assertEquals(listOf(JsonPrimitive(1)), api.madeDefault)
        assertEquals(before + 1, api.listCalls)
    }

    // ── Form ──

    private fun formViewModel(id: String? = null) =
        AddressFormViewModel(SavedStateHandle(if (id != null) mapOf("id" to id) else emptyMap()), service, locationService)

    @Test
    fun `an empty form shows every required error and sends nothing`() = runTest(dispatcher) {
        val viewModel = formViewModel()
        advanceUntilIdle()
        viewModel.onPhoneNumberChange("08a")

        viewModel.save()
        advanceUntilIdle()

        val errors = viewModel.state.value.errors
        assertEquals("Nama penerima tidak boleh kosong", errors[AddressFormUiState.Field.ReceiverName])
        assertEquals("No HP harus berupa angka", errors[AddressFormUiState.Field.PhoneNumber])
        assertEquals("Provinsi harus dipilih", errors[AddressFormUiState.Field.Province])
        assertEquals("Kelurahan harus diisi", errors[AddressFormUiState.Field.Town])
        assertEquals("Kolom ini harus diisi", errors[AddressFormUiState.Field.Detail])
        assertTrue(api.saved.isEmpty())
    }

    @Test
    fun `a new address is saved with use_default 0, then the form closes`() = runTest(dispatcher) {
        val viewModel = formViewModel()
        advanceUntilIdle()
        assertEquals("DKI Jakarta", viewModel.state.value.provinces.first().name)

        viewModel.onReceiverNameChange("Siti")
        viewModel.onProvinceChange(LocationId(JsonPrimitive(31)))
        advanceUntilIdle()
        viewModel.onCityChange(viewModel.state.value.cities.first().id)
        advanceUntilIdle()
        viewModel.onRegionChange(viewModel.state.value.regions.first().id)
        advanceUntilIdle()
        viewModel.onTownChange(viewModel.state.value.towns.last().id)
        viewModel.onDetailChange("Jl. Melati 5")
        viewModel.save()
        advanceUntilIdle()

        val request = api.saved.single()
        assertEquals("Siti", request.receiverName)
        assertEquals("3171011002", request.townId.key)
        assertEquals(JsonPrimitive(0), request.useDefault)
        assertNull("no phone, no coordinate, no id", request.receiverPhoneNumber ?: request.coordinate ?: request.id)
        assertTrue(api.updated.isEmpty())
        viewModel.saved.first()
    }

    @Test
    fun `editing fills the form and saves through update with the same id`() = runTest(dispatcher) {
        service.refresh()
        val viewModel = formViewModel(id = "2")
        advanceUntilIdle()

        val state = viewModel.state.value
        assertTrue(state.editing)
        assertEquals("Budi", state.receiverName)
        assertEquals("3171011001", state.town?.key)
        assertEquals("Jl. Tebet Barat, Jakarta", state.formattedAddress)
        assertEquals(2, state.towns.size)

        viewModel.save()
        advanceUntilIdle()

        val request = api.updated.single()
        assertEquals(JsonPrimitive(2), request.id)
        assertEquals(JsonPrimitive(1), request.useDefault)
        assertEquals(-6.2, request.coordinate?.lat ?: 0.0, 0.0)
        assertEquals("Jl. Tebet Barat, Jakarta", request.coordinate?.formattedAddress)
    }

    @Test
    fun `a 404 on save is shown under Kelurahan`() = runTest(dispatcher) {
        service.refresh()
        api.saveResponse = { Response.success(BasicApiBody(errorCode = "404", message = "Kelurahan belum dilayani")) }
        val viewModel = formViewModel(id = "2")
        advanceUntilIdle()

        viewModel.save()
        advanceUntilIdle()

        assertEquals("Kelurahan belum dilayani", viewModel.state.value.errors[AddressFormUiState.Field.Town])
        assertNull(viewModel.state.value.notice)
        assertFalse(viewModel.state.value.saving)
    }

    @Test
    fun `another save failure is a toast`() = runTest(dispatcher) {
        service.refresh()
        api.saveResponse = { Response.error(500, "".toResponseBody(null)) }
        val viewModel = formViewModel(id = "2")
        advanceUntilIdle()

        viewModel.save()
        advanceUntilIdle()

        assertEquals(DeliveryAddressService.SAVE_FAILED, viewModel.state.value.notice)
    }

    @Test
    fun `Gunakan Lokasi fills the address levels and text from the backend`() = runTest(dispatcher) {
        locationApi.byLatLng = {
            Response.success(
                LatLngApiBody(
                    payload = LatLngPayload(
                        provinceId = JsonPrimitive(31),
                        cityId = JsonPrimitive(3171),
                        regionId = JsonPrimitive(317101),
                        townId = JsonPrimitive(3171011002),
                        address = "Tebet Timur, Tebet, Jakarta Selatan",
                    ),
                ),
            )
        }
        val viewModel = formViewModel()
        advanceUntilIdle()

        viewModel.onCurrentLocation(MapPoint(-6.23, 106.85))
        assertEquals(MapPoint(-6.23, 106.85), viewModel.state.value.mapCenter)
        viewModel.onMapPoint(MapPoint(-6.24, 106.86), "Jl. Tebet Timur Dalam, Tebet")
        assertTrue(viewModel.onUseLocation())
        advanceUntilIdle()

        val state = viewModel.state.value
        assertNull("the map closes", state.mapCenter)
        assertEquals("3171011002", state.town?.key)
        assertEquals("Tebet Timur, Tebet, Jakarta Selatan", state.detail)
        assertEquals("Jl. Tebet Timur Dalam, Tebet", state.formattedAddress)
        assertTrue(locationApi.requested.contains("latlng:-6.24,106.86"))
        assertEquals(2, state.towns.size)
    }

    @Test
    fun `Gunakan Lokasi without a point asks to pick one`() = runTest(dispatcher) {
        val viewModel = formViewModel()
        advanceUntilIdle()

        assertFalse(viewModel.onUseLocation())
        assertEquals("Pilih lokasi terlebih dahulu", viewModel.state.value.notice)
    }

    @Test
    fun `changing the province clears the levels below`() = runTest(dispatcher) {
        service.refresh()
        val viewModel = formViewModel(id = "2")
        advanceUntilIdle()

        viewModel.onProvinceChange(LocationId(JsonPrimitive(32)))
        val state = viewModel.state.value
        assertNull(state.city)
        assertNull(state.region)
        assertNull(state.town)
    }
}
