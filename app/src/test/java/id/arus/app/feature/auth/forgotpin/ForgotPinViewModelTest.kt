package id.arus.app.feature.auth.forgotpin

import id.arus.app.core.network.BasicApiBody
import id.arus.app.core.network.cookie.InMemoryCookieStore
import id.arus.app.core.network.cookie.PersistentCookieJar
import id.arus.app.core.session.SessionStore
import id.arus.app.feature.auth.AuthService
import id.arus.app.feature.auth.FakeAccountApi
import id.arus.app.feature.auth.FakeAuthApi
import id.arus.app.feature.auth.FakeDataStore
import id.arus.app.feature.auth.ForgotPasswordVerifyApiBody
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
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class ForgotPinViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val api = FakeAuthApi()
    private lateinit var viewModel: ForgotPinViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        val service = AuthService(api, FakeAccountApi(), SessionStore(FakeDataStore()), PersistentCookieJar(InMemoryCookieStore()))
        viewModel = ForgotPinViewModel(service)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val state get() = viewModel.state.value

    private fun TestScope.reachOtp() {
        viewModel.onPhoneNumberChange("08123")
        viewModel.submitPhoneNumber()
        runCurrent()
    }

    private fun TestScope.reachNewPin() {
        reachOtp()
        viewModel.onOtpChange("1234")
        viewModel.submitOtp()
        runCurrent()
    }

    @Test
    fun `an empty number is refused before anything is sent`() = runTest(dispatcher) {
        viewModel.submitPhoneNumber()
        runCurrent()

        assertEquals("Nomor HP tidak boleh kosong!", state.phoneError)
        assertNull(api.sent["forgotPassword"])
    }

    @Test
    fun `an unknown number stays on the phone step with the backend's message`() = runTest(dispatcher) {
        api.forgotPassword = {
            Response.success(OtpRequestApiBody(errorCode = "404", errorMessage = JsonPrimitive("Nomor tidak terdaftar")))
        }
        reachOtp()

        assertEquals(ForgotPinStep.Phone, state.step)
        assertEquals("Nomor tidak terdaftar", state.phoneError)
    }

    @Test
    fun `the OTP opens after the number, with a 90 s resend countdown`() = runTest(dispatcher) {
        reachOtp()

        assertEquals(ForgotPinStep.Otp, state.step)
        assertEquals(90, state.resendCountdown)
        advanceTimeBy(10_001)
        assertEquals(80, state.resendCountdown)
    }

    @Test
    fun `an invalid OTP stays on the OTP`() = runTest(dispatcher) {
        api.forgotPasswordVerify = { Response.success(ForgotPasswordVerifyApiBody(errorCode = "400")) }
        reachNewPin()

        assertEquals(ForgotPinStep.Otp, state.step)
        assertEquals("OTP tidak valid", state.otpError)
    }

    @Test
    fun `resend asks for a reset OTP and uses the new request id`() = runTest(dispatcher) {
        reachOtp()
        advanceTimeBy(90_001)
        viewModel.resendOtp()
        runCurrent()

        assertEquals(
            mapOf("phone_number" to "08123", "request_id" to "f1", "reason" to "reset-password"),
            api.sent["resendOtp"],
        )
        assertEquals("Kode OTP telah dikirim ulang", state.otpInfo)

        viewModel.onOtpChange("1234")
        viewModel.submitOtp()
        runCurrent()
        assertEquals("r2", api.sent["forgotPasswordVerify"]!!["id"])
    }

    @Test
    fun `saving the new PIN sends the token and logs the user in`() = runTest(dispatcher) {
        api.login = { Response.success(LoginApiBody(errorCode = "200", isVerified = JsonPrimitive(true))) }
        val loggedIn = mutableListOf<Boolean>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.loggedIn.collect { loggedIn += it } }
        reachNewPin()
        assertEquals(ForgotPinStep.NewPin, state.step)

        viewModel.onNewPinChange("654321")
        viewModel.onConfirmPinChange("654321")
        viewModel.submitNewPin()
        advanceUntilIdle()

        assertEquals("t1", api.sent["forgotPasswordNewPin"]!!["token"])
        assertEquals("1234", api.sent["forgotPasswordNewPin"]!!["otp"])
        assertEquals("654321", api.loginRequests.single().password)
        assertEquals(listOf(true), loggedIn) // Verified user: straight home.
    }

    @Test
    fun `mismatched PINs are refused before anything is sent`() = runTest(dispatcher) {
        reachNewPin()

        viewModel.onNewPinChange("654321")
        viewModel.onConfirmPinChange("111111")
        viewModel.submitNewPin()
        runCurrent()

        assertEquals("PIN tidak sesuai", state.confirmPinError)
        assertNull(api.sent["forgotPasswordNewPin"])
    }

    @Test
    fun `a refused new PIN shows the web's default message`() = runTest(dispatcher) {
        api.forgotPasswordNewPin = { Response.success(BasicApiBody(errorCode = "400")) }
        reachNewPin()

        viewModel.onNewPinChange("654321")
        viewModel.onConfirmPinChange("654321")
        viewModel.submitNewPin()
        advanceUntilIdle()

        assertEquals(ForgotPinStep.NewPin, state.step)
        assertEquals("Gagal membuat PIN baru", state.newPinRequestError)
    }

    @Test
    fun `if the login after the reset fails, the user is told to log in with the new PIN`() = runTest(dispatcher) {
        api.login = { Response.success(LoginApiBody(errorCode = "500")) }
        reachNewPin()

        viewModel.onNewPinChange("654321")
        viewModel.onConfirmPinChange("654321")
        viewModel.submitNewPin()
        advanceUntilIdle()

        assertEquals(ForgotPinStep.Phone, state.step)
        assertEquals("PIN baru tersimpan, tetapi gagal masuk. Silakan login dengan PIN baru.", state.phoneError)
    }

    @Test
    fun `back from the new PIN returns to the OTP, back from the OTP to the number`() = runTest(dispatcher) {
        reachNewPin()

        viewModel.backFromNewPin()
        assertEquals(ForgotPinStep.Otp, state.step)
        viewModel.backFromOtp()
        assertEquals(ForgotPinStep.Phone, state.step)
        assertEquals("08123", state.phoneNumber)
    }
}
