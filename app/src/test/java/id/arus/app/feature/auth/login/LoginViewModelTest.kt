package id.arus.app.feature.auth.login

import id.arus.app.core.network.BasicApiBody
import id.arus.app.core.network.cookie.InMemoryCookieStore
import id.arus.app.core.network.cookie.PersistentCookieJar
import id.arus.app.core.session.SessionStore
import id.arus.app.feature.auth.AuthService
import id.arus.app.feature.auth.FakeAccountApi
import id.arus.app.feature.auth.FakeAuthApi
import id.arus.app.feature.auth.FakeDataStore
import id.arus.app.feature.auth.LoginApiBody
import id.arus.app.feature.auth.OtpRequestApiBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val api = FakeAuthApi().apply {
        checkUser = { Response.success(OtpRequestApiBody(errorCode = "20A", id = "r1", validIn = 90)) }
    }
    private lateinit var viewModel: LoginViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        val service = AuthService(api, FakeAccountApi(), SessionStore(FakeDataStore()), PersistentCookieJar(InMemoryCookieStore()))
        viewModel = LoginViewModel(service)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val state get() = viewModel.state.value

    /** Phone number of a new user, then the OTP sheet. */
    private fun TestScope.reachOtp() {
        viewModel.onPhoneNumberChange("08123")
        viewModel.submitPhoneNumber()
        runCurrent()
    }

    private fun TestScope.reachActivation() {
        reachOtp()
        viewModel.onOtpChange("1234")
        viewModel.submitOtp()
        runCurrent()
    }

    @Test
    fun `a new user goes to the OTP with a 90 s resend countdown`() = runTest(dispatcher) {
        reachOtp()

        assertEquals(LoginStep.Otp, state.step)
        assertEquals(90, state.resendCountdown)
        advanceTimeBy(30_001)
        assertEquals(60, state.resendCountdown)
    }

    @Test
    fun `a valid OTP opens the PIN creation`() = runTest(dispatcher) {
        reachActivation()

        assertEquals(LoginStep.Activation, state.step)
        assertEquals(mapOf("phone_number" to "08123", "otp" to "1234", "id" to "r1"), api.sent["validateOtp"])
    }

    @Test
    fun `an expired OTP stays on the OTP with the web's message`() = runTest(dispatcher) {
        api.validateOtp = { Response.success(BasicApiBody(errorCode = "419")) }
        reachOtp()
        viewModel.onOtpChange("1234")
        viewModel.submitOtp()
        runCurrent()

        assertEquals(LoginStep.Otp, state.step)
        assertEquals("OTP sudah kadaluarsa", state.otpError)
    }

    @Test
    fun `resend is only offered after the countdown and switches to the new request id`() = runTest(dispatcher) {
        reachOtp()
        viewModel.resendOtp()
        runCurrent()
        assertNull(api.sent["resendOtp"])

        advanceTimeBy(90_001)
        viewModel.resendOtp()
        runCurrent()
        assertEquals(mapOf("phone_number" to "08123", "request_id" to "r1"), api.sent["resendOtp"])
        assertEquals("Kode OTP telah dikirim ulang", state.otpInfo)
        assertEquals(90, state.resendCountdown)

        viewModel.onOtpChange("5678")
        viewModel.submitOtp()
        runCurrent()
        assertEquals("r2", api.sent["validateOtp"]!!["id"])
    }

    @Test
    fun `the new PIN must be 6 digits and confirmed, before anything is sent`() = runTest(dispatcher) {
        reachActivation()

        viewModel.onNewPinChange("123")
        viewModel.submitActivation()
        assertEquals("PIN harus 6 angka", state.newPinError)
        assertEquals("PIN tidak boleh kosong", state.confirmPinError)

        viewModel.onNewPinChange("123456")
        viewModel.onConfirmPinChange("654321")
        viewModel.submitActivation()
        assertNull(state.newPinError)
        assertEquals("PIN tidak sesuai", state.confirmPinError)

        runCurrent()
        assertNull(api.sent["createPassword"])
    }

    @Test
    fun `creating the PIN logs the new user in with it, on to the data verification`() = runTest(dispatcher) {
        val loggedIn = mutableListOf<Boolean>()
        // Unconfined: advanceUntilIdle() does not run backgroundScope work, so collect eagerly.
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.loggedIn.collect { loggedIn += it } }
        reachActivation()

        viewModel.onNewPinChange("123456")
        viewModel.onConfirmPinChange("123456")
        viewModel.submitActivation()
        advanceUntilIdle()

        assertEquals(
            mapOf("phone_number" to "08123", "new_password" to "123456", "otp" to "1234", "id" to "r1"),
            api.sent["createPassword"],
        )
        assertEquals("123456", api.loginRequests.single().password)
        assertEquals(listOf(false), loggedIn) // Not verified yet: the verification pages come next.
    }

    @Test
    fun `if the login after creating the PIN fails, the user is sent back to a normal login`() = runTest(dispatcher) {
        api.login = { Response.success(LoginApiBody(errorCode = "500")) }
        reachActivation()

        viewModel.onNewPinChange("123456")
        viewModel.onConfirmPinChange("123456")
        viewModel.submitActivation()
        advanceUntilIdle()

        assertEquals(LoginStep.Phone, state.step)
        assertEquals("08123", state.phoneNumber)
        assertEquals("Gagal masuk setelah membuat PIN, silakan coba login manual", state.phoneError)
    }

    @Test
    fun `back from the PIN creation returns to the OTP, back from the OTP to the phone number`() = runTest(dispatcher) {
        reachActivation()

        viewModel.backFromActivation()
        assertEquals(LoginStep.Otp, state.step)
        viewModel.backFromOtp()
        assertEquals(LoginStep.Phone, state.step)
        assertEquals(0, state.resendCountdown)
    }
}
