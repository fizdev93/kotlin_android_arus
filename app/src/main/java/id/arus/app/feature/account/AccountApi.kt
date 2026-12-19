package id.arus.app.feature.account

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.arus.app.core.network.ApiEnvelope
import id.arus.app.core.network.ApiError
import id.arus.app.core.network.CodeAsStringSerializer
import id.arus.app.core.network.truthyOrNull
import id.arus.app.core.network.unwrap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.GET

object AccountEndpoints {
    const val INFO = "api/v1/account"
}

interface AccountApi {
    @GET(AccountEndpoints.INFO)
    suspend fun info(): Response<AccountApiBody>
}

@Serializable
data class AccountApiBody(
    @SerialName("error_code")
    @Serializable(with = CodeAsStringSerializer::class)
    override val errorCode: String? = null,
    @SerialName("error_message") override val errorMessage: JsonElement? = null,
    override val message: String? = null,
    override val errors: JsonElement? = null,
    val payload: AccountInfo? = null,
) : ApiEnvelope

/** Only the fields the app uses so far (web: AccountApiItem). Flags are read as truthy. */
@Serializable
data class AccountInfo(
    val name: String? = null,
    @SerialName("company_name") val companyName: String? = null,
    @SerialName("profile_image") val profileImage: String? = null,
    @SerialName("payment_gateway") val paymentGateway: String? = null,
    @SerialName("client_approval") val clientApproval: JsonElement? = null,
    @SerialName("is_verified") val isVerified: JsonElement? = null,
    val verified: JsonElement? = null,
    @SerialName("is_personal_ewa") val isPersonalEwa: JsonElement? = null,
    val kyc: KycInfo? = null,
)

/** Identity check needed before a withdrawal (web: features/kyc, KycInfo). */
@Serializable
data class KycInfo(
    val required: JsonElement? = null,
    /** "unverified", "pending", "verified" or "rejected". */
    val status: String? = null,
    @SerialName("rejection_reason") val rejectionReason: String? = null,
)

/** What the dashboard needs to know of the KYC (web: useKycStatus). */
data class KycState(
    val required: Boolean,
    val status: String,
    val rejectionReason: String?,
) {
    val canWithdraw: Boolean get() = !required || status == KYC_VERIFIED

    companion object {
        const val KYC_VERIFIED = "verified"
        const val KYC_PENDING = "pending"
        const val KYC_REJECTED = "rejected"

        fun of(info: KycInfo?): KycState = KycState(
            required = info?.required.truthyOrNull() == true,
            status = info?.status?.takeIf { it.isNotBlank() } ?: "unverified",
            rejectionReason = info?.rejectionReason?.takeIf { it.isNotBlank() },
        )
    }
}

/** The gateway whose users fill in extra data and submit an application (web: 'saridana_api'). */
const val SARIDANA_GATEWAY = "saridana_api"

@Singleton
class AccountService @Inject constructor(private val api: AccountApi) {

    /** web: accountService.getInfo. */
    suspend fun getInfo(): AccountInfo =
        unwrap("Gagal memuat data akun") { api.info() }.payload
            ?: throw ApiError("Data akun tidak ditemukan")
}

@Module
@InstallIn(SingletonComponent::class)
object AccountModule {
    @Provides
    @Singleton
    fun accountApi(retrofit: Retrofit): AccountApi = retrofit.create(AccountApi::class.java)
}
