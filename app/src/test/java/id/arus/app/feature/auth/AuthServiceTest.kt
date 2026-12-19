package id.arus.app.feature.auth

import id.arus.app.core.network.ApiError
import id.arus.app.core.network.BasicApiBody
import id.arus.app.core.network.cookie.InMemoryCookieStore
import id.arus.app.core.network.cookie.PersistentCookieJar
import id.arus.app.core.push.FakePushTokenSource
import id.arus.app.core.session.SessionStore
import id.arus.app.core.web.FakeWebSessionData
import id.arus.app.feature.account.AccountApiBody
import id.arus.app.feature.account.AccountInfo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.Response

class AuthServiceTest {

    private val url = "https://app.arus.id/".toHttpUrl()
    private val cookieJar = PersistentCookieJar(InMemoryCookieStore()).apply {
        saveFromResponse(url, listOf(Cookie.parse(url, "access_token=a1; Path=/; HttpOnly")!!))
    }
    private val api = FakeAuthApi()
    private val sessionStore = SessionStore(FakeDataStore())
    private val accountApi = FakeAccountApi()
    private val service = AuthService(api, accountApi, sessionStore, cookieJar)

    private suspend fun expectApiError(block: suspend () -> Unit): ApiError {
        try {
            block()
        } catch (e: ApiError) {
            return e
        }
        fail("Expected ApiError")
        error("unreachable")
    }

    // ── login ──

    @Test
    fun `login saves the session`() = runTest {
        service.login("08123", "secret")

        assertEquals("08123", sessionStore.session.first().phoneNumber)
        assertTrue(cookieJar.hasCookie("access_token"))
    }

    @Test
    fun `the login's own verified flag wins`() = runTest {
        api.login = { Response.success(LoginApiBody(errorCode = "200", isVerified = JsonPrimitive(1))) }
        accountApi.info = { Response.success(AccountApiBody(payload = AccountInfo(isVerified = JsonPrimitive(false)))) }

        assertTrue(service.login("08123", "secret").isVerified)
        assertTrue(sessionStore.session.first().isVerified)
    }

    @Test
    fun `without a flag on the login, the account decides and its gateway is kept`() = runTest {
        accountApi.info = {
            Response.success(
                AccountApiBody(
                    payload = AccountInfo(
                        paymentGateway = "saridana_api",
                        clientApproval = JsonPrimitive("1"),
                        isVerified = JsonPrimitive("0"),
                    ),
                ),
            )
        }

        assertFalse(service.login("08123", "secret").isVerified)
        val session = sessionStore.session.first()
        assertFalse(session.isVerified)
        assertEquals("saridana_api", session.paymentGateway)
        assertEquals(true, session.clientApproval)
    }

    @Test
    fun `the account's verified field is used when is_verified is missing`() = runTest {
        accountApi.info = { Response.success(AccountApiBody(payload = AccountInfo(verified = JsonPrimitive(true)))) }

        assertTrue(service.login("08123", "secret").isVerified)
    }

    @Test
    fun `a failed account call doesn't fail the login, the user is taken as not verified`() = runTest {
        val result = service.login("08123", "secret")

        assertFalse(result.isVerified)
        assertEquals(1, accountApi.calls)
        assertNull(sessionStore.session.first().paymentGateway)
    }

    @Test
    fun `a wrong PIN shows the web's Indonesian message instead of the backend's English one`() = runTest {
        api.login = {
            Response.error(
                401,
                """{"error_code":"401","error_message":"The user credentials were incorrect."}"""
                    .toResponseBody("application/json".toMediaType()),
            )
        }
        val e = expectApiError { service.login("080000000000", "wrong") }

        assertEquals("PIN tidak sesuai", e.message)
        assertEquals(401, e.status)
    }

    @Test
    fun `a session that can't be saved fails the login cleanly`() = runTest {
        val failing = AuthService(api, accountApi, SessionStore(FakeDataStore(failWrites = true)), cookieJar)
        val e = expectApiError { failing.login("08123", "secret") }

        assertEquals("Login gagal", e.message)
        assertFalse(cookieJar.hasCookie("access_token"))
    }

    // ── user/check ──

    private suspend fun checkUser(body: OtpRequestApiBody): CheckUserResult {
        api.checkUser = { Response.success(body) }
        return service.checkUser("08123")
    }

    @Test
    fun `checkUser maps the backend codes like the web`() = runTest {
        assertEquals(CheckUserResult.Existing("r1"), checkUser(OtpRequestApiBody(errorCode = "200", id = "r1")))
        assertEquals(CheckUserResult.New("r2", 90), checkUser(OtpRequestApiBody(errorCode = "20A", id = "r2", validIn = 90)))
        assertEquals(CheckUserResult.Inactive, checkUser(OtpRequestApiBody(errorCode = "20B")))
        assertEquals(CheckUserResult.NotFound, checkUser(OtpRequestApiBody(errorCode = "20C")))
        assertEquals(
            CheckUserResult.Invalid("Nomor tidak valid"),
            checkUser(OtpRequestApiBody(errorCode = "422", errorMessage = JsonPrimitive("Nomor tidak valid"))),
        )
        assertEquals(mapOf("phone_number" to "08123"), api.sent["checkUser"])
    }

    @Test
    fun `checkUser turns an HTTP failure into ApiError`() = runTest {
        api.checkUser = { Response.error(500, "".toResponseBody(null)) }

        assertEquals("Terjadi kesalahan, coba lagi", expectApiError { service.checkUser("08123") }.message)
    }

    // ── OTP ──

    @Test
    fun `validateOtp maps 200, 419 and anything else, and sends the web's fields`() = runTest {
        api.validateOtp = { Response.success(BasicApiBody(errorCode = "200")) }
        assertEquals(OtpResult.Valid, service.validateOtp("08123", "1234", "r1"))
        assertEquals(mapOf("phone_number" to "08123", "otp" to "1234", "id" to "r1"), api.sent["validateOtp"])

        api.validateOtp = { Response.success(BasicApiBody(errorCode = "419")) }
        assertEquals(OtpResult.Expired, service.validateOtp("08123", "1234", "r1"))

        api.validateOtp = { Response.success(BasicApiBody(errorCode = "400")) }
        assertEquals(OtpResult.Invalid, service.validateOtp("08123", "1234", "r1"))
    }

    @Test
    fun `resendOtp returns the new request id, or null when refused`() = runTest {
        assertEquals(OtpRequest("r2", 90), service.resendOtp("08123", "r1"))
        assertEquals(mapOf("phone_number" to "08123", "request_id" to "r1"), api.sent["resendOtp"])

        api.resendOtp = { Response.success(OtpRequestApiBody(errorCode = "429")) }
        assertNull(service.resendOtp("08123", "r1"))

        api.resendOtp = { Response.success(OtpRequestApiBody(errorCode = "200", id = null)) }
        assertNull(service.resendOtp("08123", "r1"))
    }

    // ── create-password ──

    @Test
    fun `createPassword sends the new PIN with the validated OTP`() = runTest {
        assertEquals(CreatePinResult.Created, service.createPassword("08123", "123456", "1234", "r1"))
        assertEquals(
            mapOf("phone_number" to "08123", "new_password" to "123456", "otp" to "1234", "id" to "r1"),
            api.sent["createPassword"],
        )
    }

    @Test
    fun `createPassword passes on the backend's refusal message`() = runTest {
        api.createPassword = { Response.success(BasicApiBody(errorCode = "400", errorMessage = JsonPrimitive("OTP sudah dipakai"))) }

        assertEquals(CreatePinResult.Rejected("OTP sudah dipakai"), service.createPassword("08123", "123456", "1234", "r1"))
    }

    // ── Lupa PIN ──

    @Test
    fun `forgotPassword returns the request id, or the backend's refusal`() = runTest {
        assertEquals(ForgotPasswordResult.Sent("f1", 90), service.forgotPassword("08123"))
        assertEquals(mapOf("phone_number" to "08123"), api.sent["forgotPassword"])

        api.forgotPassword = {
            Response.success(OtpRequestApiBody(errorCode = "404", errorMessage = JsonPrimitive("Nomor tidak terdaftar")))
        }
        assertEquals(ForgotPasswordResult.Rejected("Nomor tidak terdaftar"), service.forgotPassword("08123"))
    }

    @Test
    fun `verifyForgotPasswordOtp returns the token and sends the reset reason`() = runTest {
        assertEquals(ForgotPasswordOtpResult.Valid("t1"), service.verifyForgotPasswordOtp("08123", "1234", "f1"))
        assertEquals(
            mapOf("phone_number" to "08123", "otp" to "1234", "id" to "f1", "reason" to "reset-password"),
            api.sent["forgotPasswordVerify"],
        )

        api.forgotPasswordVerify = { Response.success(ForgotPasswordVerifyApiBody(errorCode = "419")) }
        assertEquals(ForgotPasswordOtpResult.Expired, service.verifyForgotPasswordOtp("08123", "1234", "f1"))

        // A "valid" answer without a token can't be used for the new PIN.
        api.forgotPasswordVerify = { Response.success(ForgotPasswordVerifyApiBody(errorCode = "200")) }
        assertEquals(ForgotPasswordOtpResult.Invalid, service.verifyForgotPasswordOtp("08123", "1234", "f1"))
    }

    @Test
    fun `createNewPin sends the PIN with the OTP, token and reset reason`() = runTest {
        assertEquals(CreatePinResult.Created, service.createNewPin("08123", "654321", "1234", "t1", "f1"))
        assertEquals(
            mapOf(
                "phone_number" to "08123",
                "new_password" to "654321",
                "otp" to "1234",
                "token" to "t1",
                "id" to "f1",
                "reason" to "reset-password",
            ),
            api.sent["forgotPasswordNewPin"],
        )
    }

    @Test
    fun `resendOtp sends the reason only when given`() = runTest {
        service.resendOtp("08123", "f1", reason = "reset-password")
        assertEquals(
            mapOf("phone_number" to "08123", "request_id" to "f1", "reason" to "reset-password"),
            api.sent["resendOtp"],
        )
    }

    @Test
    fun `form fields are plain text, not JSON`() {
        assertEquals(mapOf("phone_number" to "08123"), formFields("phone_number" to "08123").toMap())
    }

    @Test
    fun `logout forgets the push token on the device`() = runTest {
        val tokens = FakePushTokenSource()
        val withPush = AuthService(api, accountApi, sessionStore, cookieJar, tokens)
        withPush.logout()
        assertEquals(1, tokens.deletes)
    }

    @Test
    fun `logout clears the in-app web pages' login`() = runTest {
        val webData = FakeWebSessionData()
        val withWeb = AuthService(api, accountApi, sessionStore, cookieJar, webSessionData = webData)
        withWeb.logout()
        assertEquals(1, webData.clears)
    }

    @Test
    fun `a local session clear also clears the in-app web pages' login`() = runTest {
        val webData = FakeWebSessionData()
        val withWeb = AuthService(api, accountApi, sessionStore, cookieJar, webSessionData = webData)
        withWeb.clearLocalSession()
        assertEquals(1, webData.clears)
    }
}
