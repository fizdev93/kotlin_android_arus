package id.arus.app.feature.withdraw

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Response

/** WithdrawApi whose answers each test sets; the defaults are a plain successful withdrawal. */
class FakeWithdrawApi : WithdrawApi {
    var reasons: () -> Response<JsonObject> = {
        ok { putJsonArray("payload") { add(JsonPrimitive("Biaya sekolah")); add(JsonPrimitive("Kesehatan")) } }
    }
    var validate: (Long) -> Response<JsonObject> = { ok { put("error_code", "200") } }
    var inquiry: (Long) -> Response<JsonObject> = { ok { put("error_code", "200"); put("payload", inquiryPayload()) } }
    var apply: (ApplyBody) -> Response<JsonObject> = { ok { put("error_code", "200"); put("transaction_no", "T1") } }
    var pinCheck: (String) -> Response<JsonObject> = { ok { put("error_code", "200") } }
    var openAccount: () -> Response<JsonObject> = {
        ok { putJsonObject("payload") { putJsonObject("data") { put("redirect_url", "https://saridana.example/open") } } }
    }
    var status: () -> Response<JsonObject> = { ok { putJsonObject("payload") { put("user_baru", false); put("status", "success") } } }
    var confirmUrl: (String?) -> Response<JsonObject> = { ok { put("redirect_url", "https://saridana.example/confirm"); put("transaction_no", it) } }
    var reject: (String) -> Response<JsonObject> = { ok { put("error_code", "200") } }

    val validated = mutableListOf<Long>()
    val inquired = mutableListOf<Long>()
    val applied = mutableListOf<ApplyBody>()
    val pins = mutableListOf<String>()
    val rejected = mutableListOf<String>()
    val confirmUrlAsked = mutableListOf<String?>()
    var statusCalls = 0
    var openAccountCalls = 0

    override suspend fun reasons() = reasons.invoke()
    override suspend fun validateAmount(amount: Long): Response<JsonObject> { validated += amount; return validate(amount) }
    override suspend fun inquiry(body: InquiryBody): Response<JsonObject> { inquired += body.amount; return inquiry.invoke(body.amount) }
    override suspend fun apply(body: ApplyBody): Response<JsonObject> { applied += body; return apply.invoke(body) }
    override suspend fun checkPin(body: PinBody): Response<JsonObject> { pins += body.pin; return pinCheck(body.pin) }
    override suspend fun openAccount(): Response<JsonObject> { openAccountCalls++; return openAccount.invoke() }
    override suspend fun status(): Response<JsonObject> { statusCalls++; return status.invoke() }
    override suspend fun confirmUrl(transactionNo: String?): Response<JsonObject> { confirmUrlAsked += transactionNo; return confirmUrl.invoke(transactionNo) }
    override suspend fun reject(body: RejectBody): Response<JsonObject> { rejected += body.transactionNo; return reject.invoke(body.transactionNo) }

    companion object {
        fun ok(build: JsonObjectBuilder.() -> Unit): Response<JsonObject> = Response.success(buildJsonObject(build))

        fun httpError(status: Int, json: String = ""): Response<JsonObject> =
            Response.error(status, json.toResponseBody("application/json".toMediaType()))

        fun inquiryPayload(useApproval: Boolean = false, withFee: Boolean = true): JsonObject = buildJsonObject {
            put("transaction_id", "INQ-1")
            put("total_balance", "1.500.000")
            put("total_withdraw", "500.000")
            put("total_fee", "5.000")
            if (withFee) {
                putJsonObject("fee_info") { put("base_fee", "5.000"); put("multiplier", 1); put("tier_amount", "500.000") }
            } else {
                put("fee_info", JsonNull)
            }
            put("amount_received", "495.000")
            put("bank_image_url", "https://x/bca.png")
            put("bank_account_no", "1234567890")
            put("bank_account_name", "BUDI")
            put("use_approval", useApproval)
            putJsonObject("confirmation_template") { put("html", "<p>Setuju?</p>") }
        }
    }
}
