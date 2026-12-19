package id.arus.app.feature.account

import id.arus.app.core.network.BasicApiBody
import id.arus.app.core.network.cookie.InMemoryCookieStore
import id.arus.app.core.network.cookie.PersistentCookieJar
import id.arus.app.core.session.SessionStore
import id.arus.app.feature.auth.AuthService
import id.arus.app.feature.auth.FakeAccountApi
import id.arus.app.feature.auth.FakeAuthApi
import id.arus.app.feature.auth.FakeDataStore
import id.arus.app.feature.auth.toMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.MultipartBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response

class FakePasswordApi : PasswordApi {
    var verify: () -> Response<VerifyPinApiBody> = { Response.success(VerifyPinApiBody(errorCode = "200", resetToken = "tok-1")) }
    var change: () -> Response<BasicApiBody> = { Response.success(BasicApiBody(errorCode = "200")) }
    val verified = mutableListOf<Map<String, String>>()
    val changed = mutableListOf<Map<String, String>>()

    override suspend fun verifyPin(fields: List<MultipartBody.Part>): Response<VerifyPinApiBody> {
        verified += fields.toMap()
        return verify.invoke()
    }

    override suspend fun changePin(fields: List<MultipartBody.Part>): Response<BasicApiBody> {
        changed += fields.toMap()
        return change.invoke()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AccountViewModelsTest {

    private val dispatcher = StandardTestDispatcher()
    private val passwordApi = FakePasswordApi()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    // ── Saya ──

    private fun accountViewModel(accountApi: FakeAccountApi): AccountViewModel {
        val authService = AuthService(FakeAuthApi(), accountApi, SessionStore(FakeDataStore()), PersistentCookieJar(InMemoryCookieStore()))
        return AccountViewModel(AccountService(accountApi), authService)
    }

    @Test
    fun `the profile card shows the account name and company`() = runTest(dispatcher) {
        val api = FakeAccountApi().apply {
            info = { Response.success(AccountApiBody(errorCode = "200", payload = AccountInfo(name = "Budi", companyName = "PT Maju", profileImage = ""))) }
        }
        val viewModel = accountViewModel(api)
        advanceUntilIdle()

        assertEquals("Budi", viewModel.state.value.name)
        assertEquals("PT Maju", viewModel.state.value.companyName)
        assertNull("a blank photo shows the grey circle", viewModel.state.value.photoUrl)
    }

    @Test
    fun `a failed account request leaves the web's fallbacks`() = runTest(dispatcher) {
        val viewModel = accountViewModel(FakeAccountApi())
        advanceUntilIdle()

        assertNull(viewModel.state.value.name)
        assertNull(viewModel.state.value.companyName)
    }

    @Test
    fun `Keluar logs out and then leaves`() = runTest(dispatcher) {
        val viewModel = accountViewModel(FakeAccountApi())
        advanceUntilIdle()

        viewModel.logout()
        assertTrue(viewModel.state.value.loggingOut)
        advanceUntilIdle()

        viewModel.loggedOut.first()
        assertFalse(viewModel.state.value.loggingOut)
    }

    // ── Ubah PIN ──

    private fun changePinViewModel() = ChangePinViewModel(PasswordService(passwordApi))

    @Test
    fun `an empty current PIN is refused without a request`() = runTest(dispatcher) {
        val viewModel = changePinViewModel()
        viewModel.verify()
        advanceUntilIdle()

        assertEquals("PIN tidak boleh kosong", viewModel.state.value.currentPinError)
        assertTrue(passwordApi.verified.isEmpty())
    }

    @Test
    fun `a wrong current PIN stays on the first step`() = runTest(dispatcher) {
        passwordApi.verify = { Response.success(VerifyPinApiBody(errorCode = "400")) }
        val viewModel = changePinViewModel()
        viewModel.onCurrentPinChange("123456")
        viewModel.verify()
        advanceUntilIdle()

        assertEquals(ChangePinStep.Current, viewModel.state.value.step)
        assertEquals("PIN tidak sesuai", viewModel.state.value.notice)
        assertEquals(mapOf("password" to "123456"), passwordApi.verified.single())
    }

    @Test
    fun `the right PIN opens the new PIN step with empty fields`() = runTest(dispatcher) {
        val viewModel = changePinViewModel()
        viewModel.onCurrentPinChange("12a3456789")
        assertEquals("only 6 digits are kept", "123456", viewModel.state.value.currentPin)
        viewModel.verify()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(ChangePinStep.New, state.step)
        assertEquals("PIN diverifikasi", state.notice)
        assertEquals("", state.currentPin)
        assertFalse(state.loading)
    }

    @Test
    fun `new PINs are checked before the change`() = runTest(dispatcher) {
        val viewModel = changePinViewModel()
        viewModel.onCurrentPinChange("123456")
        viewModel.verify()
        advanceUntilIdle()

        viewModel.change()
        assertEquals("PIN baru tidak boleh kosong", viewModel.state.value.newPinError)
        assertEquals("Konfirmasi PIN tidak boleh kosong", viewModel.state.value.confirmPinError)

        viewModel.onNewPinChange("123")
        viewModel.onConfirmPinChange("654321")
        viewModel.change()
        assertEquals("PIN minimal 6 angka", viewModel.state.value.newPinError)

        viewModel.onNewPinChange("111111")
        viewModel.change()
        assertEquals("PIN baru tidak sesuai", viewModel.state.value.notice)
        advanceUntilIdle()
        assertTrue(passwordApi.changed.isEmpty())
    }

    @Test
    fun `matching new PINs are sent with the token from the check`() = runTest(dispatcher) {
        val viewModel = changePinViewModel()
        viewModel.onCurrentPinChange("123456")
        viewModel.verify()
        advanceUntilIdle()

        viewModel.onNewPinChange("654321")
        viewModel.onConfirmPinChange("654321")
        viewModel.change()
        advanceUntilIdle()

        assertEquals(mapOf("reset_token" to "tok-1", "new_password" to "654321"), passwordApi.changed.single())
        assertEquals("PIN berhasil diubah", viewModel.changed.first())
    }

    @Test
    fun `a failed change says so and stays`() = runTest(dispatcher) {
        passwordApi.change = { Response.error(500, "".toResponseBody(null)) }
        val viewModel = changePinViewModel()
        viewModel.onCurrentPinChange("123456")
        viewModel.verify()
        advanceUntilIdle()
        viewModel.onNoticeShown()

        viewModel.onNewPinChange("654321")
        viewModel.onConfirmPinChange("654321")
        viewModel.change()
        advanceUntilIdle()

        assertEquals("Gagal mengubah PIN", viewModel.state.value.notice)
        assertEquals(ChangePinStep.New, viewModel.state.value.step)
    }

    @Test
    fun `Kembali returns to the current PIN`() = runTest(dispatcher) {
        val viewModel = changePinViewModel()
        viewModel.onCurrentPinChange("123456")
        viewModel.verify()
        advanceUntilIdle()

        viewModel.backToCurrent()
        assertEquals(ChangePinStep.Current, viewModel.state.value.step)
    }
}
