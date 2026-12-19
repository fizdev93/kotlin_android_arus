package id.arus.app.feature.verification

import id.arus.app.core.session.SessionStore
import id.arus.app.feature.auth.FakeDataStore
import id.arus.app.feature.location.LocationService
import id.arus.app.feature.location.PostalCodeV2ApiBody
import id.arus.app.feature.location.PostalCodeV2Payload
import id.arus.app.feature.location.PostalCodeVillageApiItem
import id.arus.app.feature.verification.AddressInfoUiState.Field
import id.arus.app.feature.verification.FakeLocationApi.Companion.id
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class AddressInfoViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val api = FakeVerificationApi()
    private val locationApi = FakeLocationApi()
    private val sessionStore = SessionStore(FakeDataStore())

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun TestScope.newViewModel(gateway: String? = null): AddressInfoViewModel {
        sessionStore.onLoggedIn("08123", isVerified = false, paymentGateway = gateway)
        return AddressInfoViewModel(VerificationService(api), LocationService(locationApi), sessionStore)
            .also { advanceUntilIdle() }
    }

    private fun zipAnswer(payload: PostalCodeV2Payload?) {
        locationApi.byPostalCode = { Response.success(PostalCodeV2ApiBody(errorCode = "200", payload = payload)) }
    }

    /** Everything but the area, which each test picks its own way. */
    private fun AddressInfoViewModel.fillInDetails() {
        onAddressDetailChange("Jl. Tebet Raya 1")
        onRtChange("001")
        onRwChange("002")
        onMaritalStatusChange("Belum Menikah")
        onIncomeChange("7.5-12.5 juta")
    }

    @Test
    fun `an empty form shows the web's messages`() = runTest(dispatcher) {
        val viewModel = newViewModel()
        viewModel.submit()

        assertEquals(
            mapOf(
                Field.AddressDetail to "Alamat tidak boleh kosong",
                Field.ZipCode to "Kode pos tidak boleh kosong",
                Field.Province to "Provinsi harus dipilih",
                Field.City to "Kota harus dipilih",
                Field.Region to "Kecamatan harus dipilih",
                Field.Town to "Kelurahan harus dipilih",
                Field.Rt to "Wajib diisi",
                Field.Rw to "Wajib diisi",
                Field.MaritalStatus to "Pilih status pernikahan",
                Field.Income to "Pilih penghasilan",
            ),
            viewModel.state.value.errors,
        )
    }

    @Test
    fun `the provinces load first, and each pick loads the next level and clears the ones below`() = runTest(dispatcher) {
        val viewModel = newViewModel()
        assertEquals("DKI Jakarta", viewModel.state.value.provinces.single().name)

        viewModel.onProvinceChange(id(31))
        advanceUntilIdle()
        viewModel.onCityChange(id(3171))
        advanceUntilIdle()
        viewModel.onRegionChange(id(317101))
        advanceUntilIdle()
        viewModel.onTownChange(id(3171011002))
        assertEquals(2, viewModel.state.value.towns.size)

        viewModel.onCityChange(id(3171))
        advanceUntilIdle()
        val state = viewModel.state.value
        assertNull(state.region)
        assertNull(state.town)
        assertTrue(state.towns.isEmpty())
        assertEquals(1, state.regions.size)
        assertEquals(
            listOf("provinces", "cities:31", "regions:3171", "towns:317101", "regions:3171"),
            locationApi.requested,
        )
    }

    @Test
    fun `a known postal code fills all four levels`() = runTest(dispatcher) {
        zipAnswer(
            PostalCodeV2Payload(
                provinceId = JsonPrimitive(31),
                cityId = JsonPrimitive(3171),
                regionId = JsonPrimitive(317101),
                townId = JsonPrimitive(3171011001),
                address = "Tebet Barat, Tebet",
            ),
        )
        val viewModel = newViewModel()
        viewModel.onZipCodeChange("1281")
        advanceUntilIdle()
        assertFalse("zip:1281" in locationApi.requested)

        viewModel.onZipCodeChange("12810")
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(id(31), state.province)
        assertEquals(id(3171), state.city)
        assertEquals(id(317101), state.region)
        assertEquals(id(3171011001), state.town)
        assertEquals(2, state.towns.size)
        assertEquals("Alamat ditemukan: Tebet Barat, Tebet", state.notice)
    }

    @Test
    fun `a postal code shared by several villages asks for the village`() = runTest(dispatcher) {
        zipAnswer(
            PostalCodeV2Payload(
                provinceId = JsonPrimitive(31),
                cityId = JsonPrimitive(3171),
                regionId = JsonPrimitive(317101),
                villages = listOf(
                    PostalCodeVillageApiItem(JsonPrimitive(31), JsonPrimitive(3171), JsonPrimitive(317101), JsonPrimitive(3171011001)),
                    PostalCodeVillageApiItem(JsonPrimitive(31), JsonPrimitive(3171), JsonPrimitive(317101), JsonPrimitive(3171011002)),
                ),
            ),
        )
        val viewModel = newViewModel()
        viewModel.onZipCodeChange("12810")
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(id(317101), state.region)
        assertNull(state.town)
        assertEquals("Pilih kelurahan dari daftar wilayah", state.notice)
    }

    @Test
    fun `an unknown postal code says so, a server failure offers a retry`() = runTest(dispatcher) {
        zipAnswer(null)
        val viewModel = newViewModel()
        viewModel.onZipCodeChange("99999")
        advanceUntilIdle()
        assertEquals("Kode pos tidak ditemukan", viewModel.state.value.notice)
        assertFalse(viewModel.state.value.zipFailed)

        locationApi.byPostalCode = { FakeLocationApi.serverError() }
        viewModel.onZipCodeChange("12810")
        advanceUntilIdle()
        assertTrue(viewModel.state.value.zipFailed)
        assertEquals("Gagal mencari kode pos, coba lagi", viewModel.state.value.notice)

        zipAnswer(PostalCodeV2Payload(provinceId = JsonPrimitive(31), townId = JsonPrimitive(1), address = "X"))
        viewModel.retryZipSearch()
        advanceUntilIdle()
        assertFalse(viewModel.state.value.zipFailed)
        assertEquals(id(31), viewModel.state.value.province)
    }

    @Test
    fun `a complete address is saved as the web sends it, without submitting the application`() = runTest(dispatcher) {
        zipAnswer(
            PostalCodeV2Payload(
                provinceId = JsonPrimitive(31),
                cityId = JsonPrimitive(3171),
                regionId = JsonPrimitive(317101),
                townId = JsonPrimitive(3171011001),
                address = "Tebet Barat",
            ),
        )
        val viewModel = newViewModel()
        var saved = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.saved.collect { saved++ } }
        viewModel.fillInDetails()
        viewModel.onZipCodeChange("12810")
        advanceUntilIdle()
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(
            buildJsonObject {
                put("address_detail", "Jl. Tebet Raya 1")
                put("province", 31)
                put("city", 3171)
                put("region", 317101)
                put("town", 3171011001)
                put("rt", "001")
                put("rw", "002")
                put("zip_code", "12810")
                put("marital_status", "Belum Menikah")
                put("income", "7.5-12.5 juta")
                put("lat", JsonNull)
                put("lng", JsonNull)
                put("formatted_address", JsonNull)
            },
            api.savedAddresses.single(),
        )
        assertEquals(0, api.submitted)
        assertEquals(1, saved)
    }

    @Test
    fun `the application is submitted for Saridana, or when it is still a draft`() = runTest(dispatcher) {
        api.address = {
            Response.success(
                JsonPayloadApiBody(
                    payload = buildJsonObject {
                        put("address_detail", "Jl. Tebet Raya 1")
                        put("province", 31)
                        put("city", 3171)
                        put("region", 317101)
                        put("town", 3171011001)
                        put("rt", "001")
                        put("rw", "002")
                        put("zip_code", "12810")
                        put("marital_status", "Sudah menikah")
                        put("income", "Dibawah 5 Juta")
                    },
                ),
            )
        }
        val saridana = newViewModel(gateway = "saridana_api")
        assertEquals(2, saridana.state.value.towns.size) // The saved address loads its lists.
        saridana.submit()
        advanceUntilIdle()
        assertEquals(1, api.submitted)

        api.submissionStatus = { Response.success(SubmissionStatusApiBody(status = "DRAFT")) }
        val draft = newViewModel(gateway = null)
        draft.submit()
        advanceUntilIdle()
        assertEquals(2, api.submitted)
    }

    @Test
    fun `RT and RW keep only up to 3 digits, the postal code 5`() = runTest(dispatcher) {
        val viewModel = newViewModel()
        viewModel.onRtChange("1a2345")
        viewModel.onZipCodeChange("12-8104")

        assertEquals("123", viewModel.state.value.rt)
        assertEquals("12810", viewModel.state.value.zipCode)
    }
}
