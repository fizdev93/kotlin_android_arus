package id.arus.app.feature.withdraw

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.arus.app.core.network.ApiError
import id.arus.app.core.network.ApiJson
import id.arus.app.core.network.executeRequest
import id.arus.app.core.network.isSuccessCode
import id.arus.app.core.network.truthyOrNull
import id.arus.app.feature.home.formatMoney
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

// Tarik Gaji (web: arus_ui_new src/features/withdraw). As the web, these calls are not wrapped in
// unwrap(): validate-amount always answers HTTP 200 and fails only by error_code, and apply counts
// a non-200 error_code with a redirect_url as success (the Saridana page takes over).

object WithdrawEndpoints {
    const val REASONS = "api/v1/withdraw/reason"
    const val VALIDATE_AMOUNT = "api/v1/withdraw/validate-amount"
    const val INQUIRY = "api/v1/withdraw/inquiry"
    const val APPLY = "api/v1/withdraw/apply"
    const val PIN_CHECK = "api/v1/auth/pin/check"
    const val OPEN_ACCOUNT = "api/v1/withdraw/openAccount"
    const val USER_STATUS = "api/v1/withdraw/check-user-withdrawal-status"
    const val CONFIRM_URL = "api/v1/withdraw/getUrlconfirmSaridana"
    const val REJECT = "api/v1/withdraw/reject"
}

@Serializable
data class InquiryBody(val amount: Long)

@Serializable
data class ApplyBody(@SerialName("transaction_id") val transactionId: String, val reason: String)

@Serializable
data class PinBody(val pin: String)

@Serializable
data class RejectBody(@SerialName("transaction_no") val transactionNo: String)

/** How the admin fee is counted (web: FixedFeeInfo). Money values come formatted from the backend. */
data class FeeInfo(val baseFee: String, val multiplier: Int, val tierAmount: String)

/** The summary to confirm before withdrawing (web: InquiryPayload). */
data class Inquiry(
    val transactionId: String,
    val totalBalance: String,
    val totalWithdraw: String,
    val totalFee: String,
    val feeInfo: FeeInfo?,
    val amountReceived: String,
    val bankImageUrl: String,
    val bankAccountNo: String,
    val bankAccountName: String,
    /** The withdrawal waits for an approval before the transfer. */
    val useApproval: Boolean,
    /** Terms to agree to, as HTML (web: confirmation_template.html). */
    val confirmationHtml: String,
)

/** web: WithdrawalStatusData. [status] is lowercase, "" when none. */
data class WithdrawalStatus(
    val newUser: Boolean,
    val status: String,
    val redirectUrl: String?,
    val transactionNo: String?,
)

/** web: ApplyWithdrawResult — a Saridana withdrawal goes on at [redirectUrl]. */
data class ApplyResult(val transactionNo: String?, val redirectUrl: String?)

interface WithdrawApi {
    @GET(WithdrawEndpoints.REASONS)
    suspend fun reasons(): Response<JsonObject>

    @GET(WithdrawEndpoints.VALIDATE_AMOUNT)
    suspend fun validateAmount(@Query("amount") amount: Long): Response<JsonObject>

    @POST(WithdrawEndpoints.INQUIRY)
    suspend fun inquiry(@Body body: InquiryBody): Response<JsonObject>

    @POST(WithdrawEndpoints.APPLY)
    suspend fun apply(@Body body: ApplyBody): Response<JsonObject>

    @POST(WithdrawEndpoints.PIN_CHECK)
    suspend fun checkPin(@Body body: PinBody): Response<JsonObject>

    @GET(WithdrawEndpoints.OPEN_ACCOUNT)
    suspend fun openAccount(): Response<JsonObject>

    @GET(WithdrawEndpoints.USER_STATUS)
    suspend fun status(): Response<JsonObject>

    @GET(WithdrawEndpoints.CONFIRM_URL)
    suspend fun confirmUrl(@Query("transaction_no") transactionNo: String?): Response<JsonObject>

    @POST(WithdrawEndpoints.REJECT)
    suspend fun reject(@Body body: RejectBody): Response<JsonObject>
}

/** The backend asks to finish the Saridana withdrawal already going on (web: isResumeRequired). */
fun ApiError.isResumeRequired(): Boolean = code == "20RESUME" || code == "20"

/** The withdrawal was refused because the identity check is not done (web: kycFromError). */
fun ApiError.isKycRequired(): Boolean = code == "KYC_REQUIRED"

/** The amount suggested first (web: calcMaxWithdraw), tier quirks included. */
fun calcMaxWithdraw(balance: Double): Long {
    val max = Math.round(balance / 2 / 50000) * 50000
    var tier = 500_000L
    if (balance > 3_000_000) tier *= 3
    if (balance > 2_000_000) tier *= 2 else if (balance > 1_000_000) tier = 500_000
    return minOf(max, tier)
}

/** web: the "Amount must be more than N" message shown as the minimum in Indonesian. */
fun amountErrorText(message: String): String {
    if (!message.contains(MINIMUM_MESSAGE)) return message
    val amount = message.replace(Regex("^\\D+"), "").toDoubleOrNull() ?: return message
    return "Minimum penarikan sebesar Rp ${formatMoney(amount)}"
}

private const val MINIMUM_MESSAGE = "Amount must be more than"

@Singleton
class WithdrawService @Inject constructor(private val api: WithdrawApi) {

    suspend fun getReasons(): List<String> {
        val payload = body("Gagal memuat alasan") { api.reasons() }["payload"] as? JsonArray ?: return emptyList()
        return payload.mapNotNull { (it as? JsonPrimitive)?.takeUnless { p -> p is JsonNull }?.content }
    }

    suspend fun validateAmount(amount: Long) {
        val body = body(INVALID_AMOUNT) { api.validateAmount(amount) }
        val code = body.text("error_code").ifEmpty { null }
        if (!isSuccessCode(code)) {
            throw ApiError(body.text("error_message").ifEmpty { INVALID_AMOUNT }, code = code)
        }
    }

    suspend fun inquiry(amount: Long): Inquiry {
        val body = body(INQUIRY_FAILED) { api.inquiry(InquiryBody(amount)) }
        val p = body["payload"] as? JsonObject
            ?: throw ApiError(body.text("error_message").ifEmpty { INQUIRY_FAILED }, code = body.code())
        val fee = p["fee_info"] as? JsonObject
        return Inquiry(
            transactionId = p.text("transaction_id"),
            totalBalance = p.text("total_balance"),
            totalWithdraw = p.text("total_withdraw"),
            totalFee = p.text("total_fee"),
            feeInfo = fee?.let {
                FeeInfo(
                    baseFee = it.text("base_fee"),
                    multiplier = (it["multiplier"] as? JsonPrimitive)?.intOrNull ?: 1,
                    tierAmount = it.text("tier_amount"),
                )
            },
            amountReceived = p.text("amount_received"),
            bankImageUrl = p.text("bank_image_url"),
            bankAccountNo = p.text("bank_account_no"),
            bankAccountName = p.text("bank_account_name"),
            useApproval = p["use_approval"].truthyOrNull() == true,
            confirmationHtml = (p["confirmation_template"] as? JsonObject)?.text("html").orEmpty(),
        )
    }

    suspend fun apply(transactionId: String, reason: String): ApplyResult {
        val body = body(APPLY_FAILED) { api.apply(ApplyBody(transactionId, reason)) }
        val code = body.text("error_code")
        val result = body.applyResult()
        if (code.isNotEmpty() && code != "200" && result.redirectUrl == null) {
            throw ApiError(body.text("error_message").ifEmpty { APPLY_FAILED }, code = code)
        }
        return result
    }

    /** Throws with status 403 for a wrong PIN. */
    suspend fun checkPin(pin: String) {
        body(PIN_INVALID) { api.checkPin(PinBody(pin)) }
    }

    /** The Saridana page that opens the account (web: payload.data ?? data ?? body). */
    suspend fun openAccount(): String {
        val body = body(OPEN_ACCOUNT_FAILED) { api.openAccount() }
        val data = ((body["payload"] as? JsonObject)?.get("data") as? JsonObject)
            ?: body["data"] as? JsonObject
            ?: body
        return data.text("redirect_url").ifEmpty { throw ApiError(OPEN_ACCOUNT_FAILED) }
    }

    suspend fun getStatus(): WithdrawalStatus {
        val body = body(STATUS_FAILED) { api.status() }
        val data = body["payload"] as? JsonObject ?: body
        return WithdrawalStatus(
            newUser = data["user_baru"].truthyOrNull() == true,
            status = data.text("status").lowercase(),
            redirectUrl = data.text("redirect_url").ifEmpty { null },
            transactionNo = data.text("transaction_no").ifEmpty { null },
        )
    }

    suspend fun getConfirmUrl(transactionNo: String?): ApplyResult =
        body(CONFIRM_URL_FAILED) { api.confirmUrl(transactionNo) }.applyResult()

    suspend fun reject(transactionNo: String) {
        body(REJECT_FAILED) { api.reject(RejectBody(transactionNo)) }
    }

    /** The body of a 2xx answer; otherwise an [ApiError] with the backend's message and code. */
    private suspend fun body(fallback: String, request: suspend () -> Response<JsonObject>): JsonObject {
        val response = executeRequest(fallback, request)
        val body = response.body()
        if (response.isSuccessful && body != null) return body
        val error = response.errorJson()
        throw ApiError(
            error?.text("error_message")?.ifEmpty { null } ?: fallback,
            code = error?.code(),
            status = response.code(),
        )
    }

    private fun Response<*>.errorJson(): JsonObject? =
        try {
            errorBody()?.string()?.takeIf { it.isNotBlank() }?.let { ApiJson.parseToJsonElement(it) as? JsonObject }
        } catch (e: IOException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }

    private fun JsonObject.applyResult() = ApplyResult(
        transactionNo = text("transaction_no").ifEmpty { null },
        redirectUrl = text("redirect_url").ifEmpty { null },
    )

    /** error_code, or code when there is none (web: body.error_code ?? body.code). */
    private fun JsonObject.code(): String? = text("error_code").ifEmpty { text("code") }.ifEmpty { null }

    private fun JsonObject.text(name: String): String {
        val value = this[name] as? JsonPrimitive ?: return ""
        return if (value is JsonNull) "" else value.content
    }

    companion object {
        const val INVALID_AMOUNT = "Jumlah tidak valid"
        const val INQUIRY_FAILED = "Gagal melakukan inquiry"
        const val APPLY_FAILED = "Gagal apply withdraw"
        const val PIN_INVALID = "PIN tidak valid"
        const val OPEN_ACCOUNT_FAILED = "Gagal membuka akun Saridana"
        const val STATUS_FAILED = "Gagal memuat status penarikan"
        const val CONFIRM_URL_FAILED = "Gagal mengambil URL konfirmasi"
        const val REJECT_FAILED = "Gagal membatalkan pengajuan"
    }
}

@Module
@InstallIn(SingletonComponent::class)
object WithdrawModule {
    @Provides
    @Singleton
    fun withdrawApi(retrofit: Retrofit): WithdrawApi = retrofit.create(WithdrawApi::class.java)
}
