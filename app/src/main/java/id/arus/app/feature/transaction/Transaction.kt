package id.arus.app.feature.transaction

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.arus.app.core.network.ApiEnvelope
import id.arus.app.core.network.BasicApiBody
import id.arus.app.core.network.CodeAsStringSerializer
import id.arus.app.core.network.unwrap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

// Transaction history and detail (web: arus_ui_new src/features/transaction).

object TransactionEndpoints {
    const val HISTORY = "api/v1/account/transaction-history"
    const val DETAIL = "api/v1/account/transaction-history/{id}"
    const val CONFIRM = "api/v1/account/transaction/{id}/confirm"
}

/** Product types with their own detail layout; anything else is a salary withdrawal. */
object ProductType {
    const val GROCERIES = "GRC"
    const val LOAN = "LOAN"
    const val BILL = "BILL"
}

/** A row of the history; the backend shape is used as is, as on the web. */
@Serializable
data class TransactionItem(
    @SerialName("transaction_id") val id: String = "",
    @SerialName("product_type") val productType: String? = null,
    @SerialName("product_alias") val productAlias: String = "",
    @SerialName("transaction_amount") val amount: Double = 0.0,
    @SerialName("transaction_date") val date: String = "",
    val status: String = "",
)

data class TransactionPage(val items: List<TransactionItem>, val currentPage: Int, val totalPage: Int)

@Serializable
data class GroceryOrderItem(
    val image: String? = null,
    @SerialName("sku_name") val skuName: String = "",
    val qty: Int = 0,
    val weight: Double? = null,
    val amount: Double = 0.0,
)

@Serializable
data class DeliveryAddress(val address: String? = null, @SerialName("address_detail") val addressDetail: String? = null)

/** The product-specific part of a detail; which fields come depends on the product. */
@Serializable
data class TransactionDetails(
    @SerialName("transaction_amount") val transactionAmount: Double? = null,
    @SerialName("admin_fee") val adminFee: Double? = null,
    @SerialName("received_amount") val receivedAmount: Double? = null,
    @SerialName("bank_account_name") val bankAccountName: String? = null,
    @SerialName("bank_account_number") val bankAccountNumber: String? = null,
    @SerialName("bank_image_url") val bankImageUrl: String? = null,
    @SerialName("withdraw_reason") val withdrawReason: String? = null,
    @SerialName("reference_code") val referenceCode: String? = null,
    val notes: String? = null,
    @SerialName("order_amount") val orderAmount: Double? = null,
    @SerialName("delivery_fee") val deliveryFee: Double? = null,
    @SerialName("order_items") val orderItems: List<GroceryOrderItem>? = null,
    @SerialName("delivery_address") val deliveryAddress: DeliveryAddress? = null,
    @SerialName("delivery_name") val deliveryName: String? = null,
    @SerialName("delivery_image") val deliveryImage: String? = null,
    /** HTML. */
    @SerialName("delivery_note") val deliveryNote: String? = null,
    @SerialName("awb_no") val awbNo: String? = null,
    @SerialName("payment_channel_image") val paymentChannelImage: String? = null,
    @SerialName("payment_channel_name") val paymentChannelName: String? = null,
)

@Serializable
data class TransactionDetail(
    @SerialName("transaction_id") val id: String = "",
    @SerialName("product_type") val productType: String? = null,
    @SerialName("product_alias") val productAlias: String = "",
    @SerialName("transaction_amount") val amount: Double = 0.0,
    @SerialName("transaction_date") val date: String = "",
    val status: String = "",
    @SerialName("payment_fee") val paymentFee: Double? = null,
    /** False while a grocery order waits for the user to confirm it arrived; missing means done. */
    @SerialName("confirmation_status") val confirmationStatus: Boolean? = null,
    @SerialName("claim_url") val claimUrl: String? = null,
    @SerialName("confirmation_message") val confirmationMessage: String? = null,
    val details: TransactionDetails? = null,
)

/** How a status shows (web: getStatusBadge and the .badge-* colours). */
enum class StatusTone { Success, Warning, Danger, Light, Blue }

data class StatusBadge(val tone: StatusTone, val label: String)

/** web: TransactionHistory Detail getStatusBadge; the success statuses all read "Selesai". */
fun statusBadge(status: String): StatusBadge = when (status) {
    "Dalam Proses", "Menunggu Pembayaran" -> StatusBadge(StatusTone.Warning, status)
    "Ditolak", "Dibatalkan" -> StatusBadge(StatusTone.Danger, status)
    "Selesai", "Transferred", "Completed", "Ditransfer" -> StatusBadge(StatusTone.Success, "Selesai")
    "Terkirim" -> StatusBadge(StatusTone.Success, status)
    "Dalam Pengiriman" -> StatusBadge(StatusTone.Blue, status)
    else -> StatusBadge(StatusTone.Light, status) // Includes "Menunggu Persetujuan".
}

// ── API shapes ──

@Serializable
data class TransactionHistoryApiBody(
    @SerialName("error_code")
    @Serializable(with = CodeAsStringSerializer::class)
    override val errorCode: String? = null,
    @SerialName("error_message") override val errorMessage: JsonElement? = null,
    override val message: String? = null,
    override val errors: JsonElement? = null,
    val payload: List<TransactionItem>? = null,
    @SerialName("current_page") val currentPage: Int? = null,
    @SerialName("total_page") val totalPage: Int? = null,
) : ApiEnvelope

@Serializable
data class TransactionDetailApiBody(
    @SerialName("error_code")
    @Serializable(with = CodeAsStringSerializer::class)
    override val errorCode: String? = null,
    @SerialName("error_message") override val errorMessage: JsonElement? = null,
    override val message: String? = null,
    override val errors: JsonElement? = null,
    val payload: TransactionDetail? = null,
) : ApiEnvelope

interface TransactionApi {
    @GET(TransactionEndpoints.HISTORY)
    suspend fun history(@Query("page") page: Int): Response<TransactionHistoryApiBody>

    @GET(TransactionEndpoints.DETAIL)
    suspend fun detail(@Path("id") id: String): Response<TransactionDetailApiBody>

    @POST(TransactionEndpoints.CONFIRM)
    suspend fun confirm(@Path("id") id: String): Response<BasicApiBody>
}

@Singleton
class TransactionService @Inject constructor(private val api: TransactionApi) {

    /** web: transactionService.getHistory. */
    suspend fun getHistory(page: Int): TransactionPage {
        val body = unwrap(HISTORY_ERROR) { api.history(page) }
        return TransactionPage(
            items = body.payload.orEmpty(),
            currentPage = body.currentPage ?: page,
            totalPage = body.totalPage ?: 0,
        )
    }

    /** Null when the backend has no detail for [id]. */
    suspend fun getDetail(id: String): TransactionDetail? =
        unwrap("Gagal memuat detail transaksi") { api.detail(id) }.payload

    /** Confirms that a grocery order arrived. */
    suspend fun confirm(id: String) {
        unwrap("Gagal mengonfirmasi pesanan") { api.confirm(id) }
    }

    companion object {
        const val HISTORY_ERROR = "Gagal memuat riwayat transaksi"
    }
}

@Module
@InstallIn(SingletonComponent::class)
object TransactionModule {
    @Provides
    @Singleton
    fun transactionApi(retrofit: Retrofit): TransactionApi = retrofit.create(TransactionApi::class.java)
}
