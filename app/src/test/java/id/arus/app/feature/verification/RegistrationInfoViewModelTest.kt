package id.arus.app.feature.verification

import id.arus.app.core.network.BasicApiBody
import id.arus.app.core.session.SessionStore
import id.arus.app.feature.auth.FakeDataStore
import id.arus.app.feature.verification.RegistrationInfoUiState.Field
import java.time.LocalDate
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class RegistrationInfoViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val api = FakeVerificationApi()
    private val sessionStore = SessionStore(FakeDataStore())

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun TestScope.newViewModel(gateway: String? = null): RegistrationInfoViewModel {
        sessionStore.onLoggedIn("08123", isVerified = false, paymentGateway = gateway)
        return RegistrationInfoViewModel(VerificationService(api), sessionStore).also { advanceUntilIdle() }
    }

    private fun RegistrationInfoViewModel.fillIn() {
        onEmailChange("budi@mail.com")
        onGenderChange(RegistrationInfoViewModel.GENDER_MALE)
        onPlaceOfBirthChange("Bandung")
        onBirthDateChange(LocalDate.of(1990, 5, 17))
    }

    @Test
    fun `an empty form shows the web's messages and sends nothing`() = runTest(dispatcher) {
        val viewModel = newViewModel()
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(
            mapOf(
                Field.Email to "Email tidak boleh kosong",
                Field.Gender to "Pilih jenis kelamin",
                Field.PlaceOfBirth to "Wajib diisi",
                Field.BirthDate to "Wajib diisi",
            ),
            viewModel.state.value.errors,
        )
        assertTrue(api.savedUserInfo.isEmpty())
        assertTrue(api.checkedEmails.isEmpty())
    }

    @Test
    fun `a malformed email is refused, and editing a field clears its error`() = runTest(dispatcher) {
        val viewModel = newViewModel()
        viewModel.fillIn()
        viewModel.onEmailChange("budi@mail")
        viewModel.submit()
        assertEquals(mapOf(Field.Email to "Email tidak valid"), viewModel.state.value.errors)

        viewModel.onEmailChange("budi@mail.com")
        assertTrue(viewModel.state.value.errors.isEmpty())
    }

    @Test
    fun `a valid form is saved as the web sends it, then moves on`() = runTest(dispatcher) {
        val viewModel = newViewModel()
        var saved = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.saved.collect { saved++ } }
        viewModel.fillIn()
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(listOf("budi@mail.com"), api.checkedEmails)
        assertEquals(
            buildJsonObject {
                put("email", "budi@mail.com")
                put("gender", "Laki - laki")
                put("place_of_birth", "Bandung")
                put("birth_date", "1990-05-17")
                put("npwp", JsonNull)
            },
            api.savedUserInfo.single(),
        )
        assertEquals(1, saved)
        assertFalse(viewModel.state.value.saving)
    }

    @Test
    fun `an email already in use stops on the email field`() = runTest(dispatcher) {
        api.checkEmail = { Response.success(BasicApiBody(errorCode = "EXIST")) }
        val viewModel = newViewModel()
        viewModel.fillIn()
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(mapOf(Field.Email to "Email sudah digunakan"), viewModel.state.value.errors)
        assertTrue(api.savedUserInfo.isEmpty())
    }

    @Test
    fun `a failed save shows the backend's message and stays`() = runTest(dispatcher) {
        api.saveUserInfo = {
            Response.error(422, """{"error_message":"Tanggal lahir tidak valid"}""".toResponseBody("application/json".toMediaType()))
        }
        val viewModel = newViewModel()
        var saved = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.saved.collect { saved++ } }
        viewModel.fillIn()
        viewModel.submit()
        advanceUntilIdle()

        assertEquals("Tanggal lahir tidak valid", viewModel.state.value.notice)
        assertEquals(0, saved)
        viewModel.onNoticeShown()
        assertNull(viewModel.state.value.notice)
    }

    @Test
    fun `saved data fills the form`() = runTest(dispatcher) {
        api.userInfo = {
            Response.success(
                JsonPayloadApiBody(
                    payload = buildJsonObject {
                        put("email", "siti@mail.com")
                        put("gender", "Perempuan")
                        put("place_of_birth", "Solo")
                        put("birth_date", "1995-01-02T00:00:00.000Z")
                    },
                ),
            )
        }
        val state = newViewModel().state.value

        assertEquals("siti@mail.com", state.email)
        assertEquals("Perempuan", state.gender)
        assertEquals("Solo", state.placeOfBirth)
        assertEquals(LocalDate.of(1995, 1, 2), state.birthDate)
    }

    @Test
    fun `Saridana users also give their education and mother's name`() = runTest(dispatcher) {
        api.educationOptions = {
            Response.success(EducationApiBody(payload = listOf(EducationItem(JsonPrimitive(4), "S1"))))
        }
        val viewModel = newViewModel(gateway = "saridana_api")
        assertTrue(viewModel.state.value.isSaridana)
        assertEquals(listOf(EducationOption(JsonPrimitive(4), "S1")), viewModel.state.value.educationOptions)

        viewModel.fillIn()
        viewModel.submit()
        assertEquals(
            mapOf(
                Field.Education to "Pendidikan terakhir tidak boleh kosong",
                Field.MotherName to "Nama ibu kandung tidak boleh kosong",
            ),
            viewModel.state.value.errors,
        )

        viewModel.onEducationChange(JsonPrimitive(4))
        viewModel.onMotherNameChange("Aminah")
        viewModel.submit()
        advanceUntilIdle()

        val body = api.savedUserInfo.single()
        assertEquals(JsonPrimitive(4), body["education"])
        assertEquals(JsonPrimitive("Aminah"), body["mother_name"])
    }
}
