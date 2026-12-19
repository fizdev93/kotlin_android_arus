package id.arus.app.feature.auth

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import id.arus.app.core.network.BasicApiBody
import id.arus.app.feature.account.AccountApi
import id.arus.app.feature.account.AccountApiBody
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.MultipartBody
import okio.Buffer
import retrofit2.Response

/** AuthApi whose answers each test sets; records the form fields of every call by endpoint. */
class FakeAuthApi : AuthApi {
    var checkUser: () -> Response<OtpRequestApiBody> = { Response.success(OtpRequestApiBody(errorCode = "200", id = "r1")) }
    var validateOtp: () -> Response<BasicApiBody> = { Response.success(BasicApiBody(errorCode = "200")) }
    var resendOtp: () -> Response<OtpRequestApiBody> = { Response.success(OtpRequestApiBody(errorCode = "200", id = "r2", validIn = 90)) }
    var createPassword: () -> Response<BasicApiBody> = { Response.success(BasicApiBody(errorCode = "200")) }
    var login: () -> Response<LoginApiBody> = { Response.success(LoginApiBody(errorCode = "200")) }
    var forgotPassword: () -> Response<OtpRequestApiBody> =
        { Response.success(OtpRequestApiBody(errorCode = "200", id = "f1", validIn = 90)) }
    var forgotPasswordVerify: () -> Response<ForgotPasswordVerifyApiBody> =
        { Response.success(ForgotPasswordVerifyApiBody(errorCode = "200", token = "t1")) }
    var forgotPasswordNewPin: () -> Response<BasicApiBody> = { Response.success(BasicApiBody(errorCode = "200")) }

    val sent = mutableMapOf<String, Map<String, String>>()
    val loginRequests = mutableListOf<LoginRequest>()

    override suspend fun checkUser(fields: List<MultipartBody.Part>): Response<OtpRequestApiBody> {
        sent["checkUser"] = fields.toMap()
        return checkUser()
    }

    override suspend fun validateOtp(fields: List<MultipartBody.Part>): Response<BasicApiBody> {
        sent["validateOtp"] = fields.toMap()
        return validateOtp()
    }

    override suspend fun resendOtp(fields: List<MultipartBody.Part>): Response<OtpRequestApiBody> {
        sent["resendOtp"] = fields.toMap()
        return resendOtp()
    }

    override suspend fun createPassword(fields: List<MultipartBody.Part>): Response<BasicApiBody> {
        sent["createPassword"] = fields.toMap()
        return createPassword()
    }

    override suspend fun forgotPassword(fields: List<MultipartBody.Part>): Response<OtpRequestApiBody> {
        sent["forgotPassword"] = fields.toMap()
        return forgotPassword()
    }

    override suspend fun forgotPasswordVerify(fields: List<MultipartBody.Part>): Response<ForgotPasswordVerifyApiBody> {
        sent["forgotPasswordVerify"] = fields.toMap()
        return forgotPasswordVerify()
    }

    override suspend fun forgotPasswordNewPin(fields: List<MultipartBody.Part>): Response<BasicApiBody> {
        sent["forgotPasswordNewPin"] = fields.toMap()
        return forgotPasswordNewPin()
    }

    override suspend fun login(body: LoginRequest): Response<LoginApiBody> {
        loginRequests += body
        return login()
    }

    override suspend fun logout(): Response<BasicApiBody> = Response.success(BasicApiBody(errorCode = "200"))
}

/** AccountApi answering [info]; by default the account call fails, as when the backend is down. */
class FakeAccountApi : AccountApi {
    var info: () -> Response<AccountApiBody> = { Response.success(AccountApiBody(errorCode = "500")) }
    var calls = 0

    override suspend fun info(): Response<AccountApiBody> {
        calls++
        return info.invoke()
    }
}

/** name → value of plain multipart form fields. */
fun List<MultipartBody.Part>.toMap(): Map<String, String> = associate { part ->
    val disposition = part.headers!!["Content-Disposition"]!!
    val name = Regex("name=\"([^\"]+)\"").find(disposition)!!.groupValues[1]
    name to Buffer().also { part.body.writeTo(it) }.readUtf8()
}

/** In-memory DataStore whose writes can be made to fail, like a full or damaged disk. */
class FakeDataStore(var failWrites: Boolean = false) : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    override val data: Flow<Preferences> = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        if (failWrites) throw IOException("disk full")
        return transform(state.value).also { state.value = it }
    }
}
