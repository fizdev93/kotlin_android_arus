package id.arus.app.feature.auth

import id.arus.app.core.network.ApiError
import id.arus.app.core.network.cookie.PersistentCookieJar
import id.arus.app.core.network.errorEnvelope
import id.arus.app.core.network.errorMessageText
import id.arus.app.core.network.executeRequest
import id.arus.app.core.network.truthyOrNull
import id.arus.app.core.network.unwrap
import id.arus.app.core.push.PushTokenSource
import id.arus.app.core.session.SessionStore
import id.arus.app.core.web.WebSessionData
import id.arus.app.feature.account.AccountApi
import id.arus.app.feature.account.AccountInfo
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import retrofit2.Response

@Singleton
class AuthService @Inject constructor(
    private val api: AuthApi,
    private val accountApi: AccountApi,
    private val sessionStore: SessionStore,
    private val cookieJar: PersistentCookieJar,
    private val pushTokens: PushTokenSource = PushTokenSource.None,
    private val webSessionData: WebSessionData = WebSessionData.None,
) {

    /**
     * First login step: tells whether [phoneNumber] belongs to a registered user. Business outcomes
     * come back as results (as on the web); only network and HTTP failures throw [ApiError].
     */
    suspend fun checkUser(phoneNumber: String): CheckUserResult {
        val body = authCall { api.checkUser(formFields("phone_number" to phoneNumber)) }
        return when (body.errorCode) {
            "200" -> CheckUserResult.Existing(body.id)
            "20A" -> CheckUserResult.New(body.id, body.validIn ?: 0)
            "20B" -> CheckUserResult.Inactive
            "20C" -> CheckUserResult.NotFound
            else -> CheckUserResult.Invalid(body.errorMessageText)
        }
    }

    /** New user: checks the OTP sent after [checkUser] answered [CheckUserResult.New]. */
    suspend fun validateOtp(phoneNumber: String, otp: String, requestId: String): OtpResult {
        val body = authCall {
            api.validateOtp(formFields("phone_number" to phoneNumber, "otp" to otp, "id" to requestId))
        }
        return when (body.errorCode) {
            "200" -> OtpResult.Valid
            "419" -> OtpResult.Expired
            else -> OtpResult.Invalid
        }
    }

    /** Sends a new OTP; null when the backend refuses. The returned request id replaces the old one. */
    suspend fun resendOtp(phoneNumber: String, requestId: String, reason: String? = null): OtpRequest? {
        val fields = buildList {
            add("phone_number" to phoneNumber)
            add("request_id" to requestId)
            if (!reason.isNullOrEmpty()) add("reason" to reason)
        }
        val body = authCall { api.resendOtp(formFields(*fields.toTypedArray())) }
        val newId = body.id
        if (body.errorCode != "200" || newId.isNullOrBlank()) return null
        return OtpRequest(newId, body.validIn ?: 0)
    }

    /** New user: sets the first PIN with the validated OTP. The caller then logs in with it. */
    suspend fun createPassword(phoneNumber: String, password: String, otp: String, requestId: String): CreatePinResult {
        val body = authCall {
            api.createPassword(
                formFields("phone_number" to phoneNumber, "new_password" to password, "otp" to otp, "id" to requestId),
            )
        }
        return if (body.errorCode == "200") CreatePinResult.Created else CreatePinResult.Rejected(body.errorMessageText)
    }

    /** Lupa PIN, step 1: sends an OTP to a registered number. */
    suspend fun forgotPassword(phoneNumber: String): ForgotPasswordResult {
        val body = authCall { api.forgotPassword(formFields("phone_number" to phoneNumber)) }
        val requestId = body.id
        return if (body.errorCode == "200" && !requestId.isNullOrBlank()) {
            ForgotPasswordResult.Sent(requestId, body.validIn ?: 0)
        } else {
            ForgotPasswordResult.Rejected(body.errorMessageText)
        }
    }

    /** Lupa PIN, step 2: a valid OTP returns the token the new PIN must be sent with. */
    suspend fun verifyForgotPasswordOtp(phoneNumber: String, otp: String, requestId: String): ForgotPasswordOtpResult {
        val body = authCall {
            api.forgotPasswordVerify(
                formFields("phone_number" to phoneNumber, "otp" to otp, "id" to requestId, "reason" to RESET_REASON),
            )
        }
        val token = body.token
        return when {
            body.errorCode == "200" && !token.isNullOrBlank() -> ForgotPasswordOtpResult.Valid(token)
            body.errorCode == "419" -> ForgotPasswordOtpResult.Expired
            else -> ForgotPasswordOtpResult.Invalid
        }
    }

    /** Lupa PIN, step 3: replaces the PIN. The caller then logs in with it. */
    suspend fun createNewPin(
        phoneNumber: String,
        password: String,
        otp: String,
        token: String,
        requestId: String,
    ): CreatePinResult {
        val body = authCall {
            api.forgotPasswordNewPin(
                formFields(
                    "phone_number" to phoneNumber,
                    "new_password" to password,
                    "otp" to otp,
                    "token" to token,
                    "id" to requestId,
                    "reason" to RESET_REASON,
                ),
            )
        }
        return if (body.errorCode == "200") CreatePinResult.Created else CreatePinResult.Rejected(body.errorMessageText)
    }

    /**
     * The auth endpoints answer business outcomes with HTTP 200, so the body is returned for the
     * caller to read; only network and HTTP failures throw.
     */
    private suspend fun <T : Any> authCall(request: suspend () -> Response<T>): T {
        val response = executeRequest(REQUEST_FAILED, request)
        val body = response.body()
        if (!response.isSuccessful || body == null) throw ApiError(REQUEST_FAILED, status = response.code())
        return body
    }

    suspend fun login(phoneNumber: String, password: String): LoginResult {
        val response = executeRequest(LOGIN_FAILED) { api.login(LoginRequest(phoneNumber, password)) }
        val body = if (response.isSuccessful) response.body() else null

        // Not unwrap(): the auth endpoints answer business outcomes with HTTP 200, and only "200"
        // means success here, whereas unwrap() also accepts a missing error_code.
        if (body == null || body.errorCode != "200") {
            val failure = body ?: response.errorEnvelope()
            // The phone number was already checked, so a 401 means a wrong PIN. The backend's own
            // text is English ("The user credentials were incorrect."); the web shows "PIN tidak sesuai".
            val wrongCredentials = response.code() == 401 || failure?.errorCode in WRONG_CREDENTIALS_CODES
            throw ApiError(
                message = if (wrongCredentials) WRONG_CREDENTIALS else failure?.errorMessageText ?: LOGIN_FAILED,
                code = failure?.errorCode,
                status = response.code(),
            )
        }

        // As the web's authSaga: the account info (now authorised by the new cookies) gives the
        // payment gateway, and the verified flag when the login answer has none. It is optional.
        val account = fetchAccountInfo()
        val isVerified = body.verified
            ?: account?.isVerified.truthyOrNull()
            ?: account?.verified.truthyOrNull()
            ?: false
        try {
            sessionStore.onLoggedIn(
                phoneNumber = phoneNumber,
                isVerified = isVerified,
                paymentGateway = account?.paymentGateway?.takeIf { it.isNotBlank() },
                clientApproval = account?.clientApproval.truthyOrNull(),
            )
        } catch (e: IOException) {
            // The backend has set the session cookies but the app can't remember who signed in:
            // drop the cookies too, so the user is cleanly signed out and can try again.
            cookieJar.clear()
            throw ApiError(LOGIN_FAILED)
        }
        return LoginResult(isVerified)
    }

    private suspend fun fetchAccountInfo(): AccountInfo? =
        try {
            unwrap("Gagal memuat data akun") { accountApi.info() }.payload
        } catch (e: ApiError) {
            null
        }

    /** Asks the backend to clear its cookies, then forgets the session locally whatever it answered. */
    suspend fun logout() {
        try {
            executeRequest { api.logout() }
        } catch (ignored: ApiError) {
        }
        clearLocalSession()
    }

    suspend fun clearLocalSession() {
        cookieJar.clear()
        sessionStore.clear()
        pushTokens.delete() // The next user of this device must not get this one's notifications.
        webSessionData.clear() // Nor be logged in to the Saridana pages.
    }

    /** Constants the screens use too. */
    object Reasons {
        /** The web's `reason` for the Lupa PIN OTP calls. */
        const val RESET = "reset-password"
    }

    private companion object {
        const val RESET_REASON = Reasons.RESET
        const val LOGIN_FAILED = "Login gagal"
        const val WRONG_CREDENTIALS = "PIN tidak sesuai"
        const val REQUEST_FAILED = "Terjadi kesalahan, coba lagi"
        val WRONG_CREDENTIALS_CODES = setOf("401", "0401")
    }
}
