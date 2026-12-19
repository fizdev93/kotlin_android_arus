package id.arus.app.feature.auth

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.arus.app.core.network.BasicApiBody
import javax.inject.Singleton
import okhttp3.MultipartBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

/**
 * Plain multipart form fields, like the web's `form()` helper (FormData). Passed as parts so the
 * kotlinx converter does not JSON-encode the values.
 */
fun formFields(vararg fields: Pair<String, String>): List<MultipartBody.Part> =
    fields.map { (name, value) -> MultipartBody.Part.createFormData(name, value) }

interface AuthApi {
    /** Fields: phone_number. */
    @Multipart
    @POST(AuthEndpoints.CHECK_USER)
    suspend fun checkUser(@Part fields: List<MultipartBody.Part>): Response<OtpRequestApiBody>

    /** Fields: phone_number, otp, id. */
    @Multipart
    @POST(AuthEndpoints.VALIDATE_OTP)
    suspend fun validateOtp(@Part fields: List<MultipartBody.Part>): Response<BasicApiBody>

    /** Fields: phone_number, request_id, and reason ("reset-password") for Lupa PIN. */
    @Multipart
    @POST(AuthEndpoints.RESEND_OTP)
    suspend fun resendOtp(@Part fields: List<MultipartBody.Part>): Response<OtpRequestApiBody>

    /** Fields: phone_number, new_password, otp, id. */
    @Multipart
    @POST(AuthEndpoints.CREATE_PASSWORD)
    suspend fun createPassword(@Part fields: List<MultipartBody.Part>): Response<BasicApiBody>

    /** Lupa PIN, step 1. Fields: phone_number. */
    @Multipart
    @POST(AuthEndpoints.FORGOT_PASSWORD)
    suspend fun forgotPassword(@Part fields: List<MultipartBody.Part>): Response<OtpRequestApiBody>

    /** Lupa PIN, step 2. Fields: phone_number, otp, id, reason. */
    @Multipart
    @POST(AuthEndpoints.FORGOT_PASSWORD_VERIFY)
    suspend fun forgotPasswordVerify(@Part fields: List<MultipartBody.Part>): Response<ForgotPasswordVerifyApiBody>

    /** Lupa PIN, step 3. Fields: phone_number, new_password, otp, token, id, reason. */
    @Multipart
    @POST(AuthEndpoints.FORGOT_PASSWORD_NEW_PIN)
    suspend fun forgotPasswordNewPin(@Part fields: List<MultipartBody.Part>): Response<BasicApiBody>

    @POST(AuthEndpoints.LOGIN)
    suspend fun login(@Body body: LoginRequest): Response<LoginApiBody>

    @POST(AuthEndpoints.LOGOUT)
    suspend fun logout(): Response<BasicApiBody>
}

@Module
@InstallIn(SingletonComponent::class)
object AuthModule {
    @Provides
    @Singleton
    fun authApi(retrofit: Retrofit): AuthApi = retrofit.create(AuthApi::class.java)
}
