package id.arus.app.feature.verification

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.arus.app.core.network.ApiEnvelope
import id.arus.app.core.network.ApiError
import id.arus.app.core.network.BasicApiBody
import id.arus.app.core.network.CodeAsStringSerializer
import id.arus.app.core.network.apiErrorFromBody
import id.arus.app.core.network.errorEnvelope
import id.arus.app.core.network.executeRequest
import id.arus.app.core.network.unwrap
import id.arus.app.feature.location.LocationId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

// Port of arus_ui_new src/features/verification: the data asked of a new user before the app.

object VerificationEndpoints {
    const val USER_INFO = "api/v1/verification/user-info"
    const val SAVE_USER_INFO = "api/v1/verification/save"
    const val EDUCATION_OPTIONS = "api/v1/education"
    const val CHECK_EMAIL = "api/v1/email/check"
    const val ADDRESS = "api/v1/verification/address-info"
    const val SAVE_ADDRESS = "api/v1/verification/save-address"

    /** POST submits; GET reads the status. */
    const val SUBMIT_APPLICATION = "api/v1/verification/submit-application"
}

/** Step 1 (web: RegistrationInfo). [birthDate] is "YYYY-MM-DD". */
data class UserInfo(
    val email: String = "",
    val gender: String = "",
    val placeOfBirth: String = "",
    val birthDate: String = "",
    val education: JsonPrimitive? = null,
    val motherName: String = "",
)

/** Step 2 (web: AddressInfo). */
data class Address(
    val addressDetail: String = "",
    val province: LocationId? = null,
    val city: LocationId? = null,
    val region: LocationId? = null,
    val town: LocationId? = null,
    val rt: String = "",
    val rw: String = "",
    val zipCode: String = "",
    val maritalStatus: String = "",
    val income: String = "",
)

/** [code] goes back as it came (number or string). */
data class EducationOption(val code: JsonPrimitive, val name: String)

@Serializable
data class JsonPayloadApiBody(
    @SerialName("error_code")
    @Serializable(with = CodeAsStringSerializer::class)
    override val errorCode: String? = null,
    @SerialName("error_message") override val errorMessage: JsonElement? = null,
    override val message: String? = null,
    override val errors: JsonElement? = null,
    val payload: JsonElement? = null,
) : ApiEnvelope

@Serializable
data class EducationItem(val code: JsonPrimitive, val name: String)

@Serializable
data class EducationApiBody(
    @SerialName("error_code")
    @Serializable(with = CodeAsStringSerializer::class)
    override val errorCode: String? = null,
    @SerialName("error_message") override val errorMessage: JsonElement? = null,
    override val message: String? = null,
    override val errors: JsonElement? = null,
    val payload: List<EducationItem>? = null,
) : ApiEnvelope

/** Saridana answers in payload; other clients get payload null and the status (if any) at the top. */
@Serializable
data class SubmissionStatusApiBody(
    val status: String? = null,
    @SerialName("alert_html") val alertHtml: String? = null,
    val payload: JsonElement? = null,
)

/** The application's state, and the HTML message the backend wants shown about it. */
data class Submission(
    val status: String,
    val alertHtml: String?,
    /** Set by Saridana once the new account is active (web: account_activation_status); null before. */
    val accountActivationStatus: String? = null,
)

interface VerificationApi {
    @GET(VerificationEndpoints.USER_INFO)
    suspend fun userInfo(): Response<JsonPayloadApiBody>

    @POST(VerificationEndpoints.SAVE_USER_INFO)
    suspend fun saveUserInfo(@Body body: JsonObject): Response<BasicApiBody>

    @GET(VerificationEndpoints.EDUCATION_OPTIONS)
    suspend fun educationOptions(): Response<EducationApiBody>

    @GET(VerificationEndpoints.CHECK_EMAIL)
    suspend fun checkEmail(@Query("email") email: String): Response<BasicApiBody>

    @GET(VerificationEndpoints.ADDRESS)
    suspend fun address(): Response<JsonPayloadApiBody>

    @POST(VerificationEndpoints.SAVE_ADDRESS)
    suspend fun saveAddress(@Body body: JsonObject): Response<BasicApiBody>

    @POST(VerificationEndpoints.SUBMIT_APPLICATION)
    suspend fun submitApplication(): Response<BasicApiBody>

    @GET(VerificationEndpoints.SUBMIT_APPLICATION)
    suspend fun submissionStatus(): Response<SubmissionStatusApiBody>
}

@Singleton
class VerificationService @Inject constructor(private val api: VerificationApi) {

    suspend fun getUserInfo(): UserInfo {
        val payload = unwrap("Gagal memuat data user") { api.userInfo() }.payload as? JsonObject ?: return UserInfo()
        return UserInfo(
            email = payload.text("email"),
            gender = payload.text("gender"),
            placeOfBirth = payload.text("place_of_birth"),
            birthDate = payload.text("birth_date").take(10),
            education = (payload["education"] as? JsonPrimitive)?.takeUnless { it is JsonNull || it.content.isBlank() },
            motherName = payload.text("mother_name"),
        )
    }

    suspend fun getEducationOptions(): List<EducationOption> =
        unwrap("Gagal memuat opsi pendidikan") { api.educationOptions() }.payload.orEmpty()
            .map { EducationOption(it.code, it.name) }

    suspend fun getAddress(): Address {
        val payload = unwrap("Gagal memuat alamat") { api.address() }.payload as? JsonObject ?: return Address()
        return Address(
            addressDetail = payload.text("address_detail"),
            province = LocationId.of(payload["province"]),
            city = LocationId.of(payload["city"]),
            region = LocationId.of(payload["region"]),
            town = LocationId.of(payload["town"]),
            rt = payload.text("rt"),
            rw = payload.text("rw"),
            zipCode = payload.text("zip_code"),
            maritalStatus = payload.text("marital_status"),
            income = payload.text("income"),
        )
    }

    /** NPWP is hidden on the web and sent as null; education and mother's name only for Saridana. */
    suspend fun saveUserInfo(info: UserInfo, withSaridanaFields: Boolean) {
        val body = buildJsonObject {
            put("email", info.email)
            put("gender", info.gender)
            put("place_of_birth", info.placeOfBirth)
            put("birth_date", info.birthDate)
            put("npwp", JsonNull)
            if (withSaridanaFields) {
                put("education", info.education ?: JsonNull)
                put("mother_name", info.motherName)
            }
        }
        write("Gagal menyimpan data user") { api.saveUserInfo(body) }
    }

    suspend fun saveAddress(address: Address) {
        val body = buildJsonObject {
            put("address_detail", address.addressDetail)
            put("province", address.province?.raw ?: JsonNull)
            put("city", address.city?.raw ?: JsonNull)
            put("region", address.region?.raw ?: JsonNull)
            put("town", address.town?.raw ?: JsonNull)
            put("rt", address.rt)
            put("rw", address.rw)
            put("zip_code", address.zipCode)
            put("marital_status", address.maritalStatus)
            put("income", address.income)
            put("lat", JsonNull)
            put("lng", JsonNull)
            put("formatted_address", JsonNull)
        }
        write("Gagal menyimpan alamat") { api.saveAddress(body) }
    }

    suspend fun submitApplication() {
        write("Gagal mengirim aplikasi") { api.submitApplication() }
    }

    /** Lowercase status ("draft", "review", ...), or "" when the client has none. */
    suspend fun getSubmissionStatus(): String = getSubmission().status

    /** As the web, the payload is read when there is one, the body otherwise. */
    suspend fun getSubmission(): Submission {
        val response = executeRequest { api.submissionStatus() }
        val body = response.body()
        if (!response.isSuccessful || body == null) throw ApiError("Gagal memuat status", status = response.code())
        val payload = body.payload as? JsonObject
        val status = if (payload != null) payload.text("status") else body.status.orEmpty()
        val alertHtml = if (payload != null) payload.text("alert_html") else body.alertHtml.orEmpty()
        val activation = payload?.text("account_activation_status").orEmpty()
        return Submission(
            status = status.lowercase(),
            alertHtml = alertHtml.takeIf { it.isNotBlank() },
            accountActivationStatus = activation.takeIf { it.isNotBlank() },
        )
    }

    /** The backend answers HTTP 200 with error_code "EXIST" or "SUCCESS"; the user's own email is never EXIST. */
    suspend fun isEmailTaken(email: String): Boolean {
        val response = executeRequest { api.checkEmail(email) }
        return response.body()?.errorCode == "EXIST"
    }

    /**
     * Like the web, writes only fail on a failed request: the business code of a 2xx answer is
     * not checked. A 4xx/5xx shows the backend's message when it has one.
     */
    private suspend fun write(fallback: String, request: suspend () -> Response<BasicApiBody>) {
        val response = executeRequest(fallback, request)
        if (!response.isSuccessful) throw apiErrorFromBody(response.errorEnvelope(), response.code(), fallback)
    }

    private fun JsonObject.text(name: String): String {
        val value = this[name] as? JsonPrimitive ?: return ""
        return if (value is JsonNull) "" else value.content
    }
}

@Module
@InstallIn(SingletonComponent::class)
object VerificationModule {
    @Provides
    @Singleton
    fun verificationApi(retrofit: Retrofit): VerificationApi = retrofit.create(VerificationApi::class.java)
}
