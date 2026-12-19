package id.arus.app.feature.home

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.arus.app.core.network.ApiEnvelope
import id.arus.app.core.network.ApiError
import id.arus.app.core.network.CodeAsStringSerializer
import id.arus.app.core.network.executeRequest
import id.arus.app.core.network.isSuccessCode
import id.arus.app.core.network.truthyOrNull
import id.arus.app.core.network.unwrap
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Query

// What the web's Dashboard (arus_ui_new src/pages/Dashboard) loads, from features/balance,
// menu, banner and withdraw; the unread notification count is in feature/notification.
// The web's unpaid EWA bill warning is not part of ARUS.

object DashboardEndpoints {
    const val BALANCE = "api/v1/account/balance-attribute"
    const val FEATURES = "api/v1/features/list"
    const val BANNERS = "api/v1/banner"
    const val WITHDRAWAL_STATUS = "api/v1/withdraw/check-user-withdrawal-status"
}

/** The salary cycle: what can be withdrawn and how far the cycle has gone. */
data class Balance(
    val balance: Double,
    val totalDays: Int,
    /** Days gone in the cycle (web: total_dtd). */
    val daysGone: Int,
    val cycleStart: String,
    val cycleDate: String,
    /** False when withdrawals are closed for the user (web: withdrawal_access); null when not sent. */
    val withdrawalAccess: Boolean? = null,
    /** A warning the withdraw page shows (web: alert). */
    val alert: String? = null,
) {
    /** Share of the cycle gone, 0..1 (web: piePercent). */
    val progress: Float
        get() = if (daysGone > 0 && totalDays > 0) (daysGone.toFloat() / totalDays).coerceIn(0f, 1f) else 0f
}

/** A dashboard shortcut (web: MenuFeature). */
data class Feature(
    val id: String,
    val label: String,
    val icon: String,
    val badgeIcon: String?,
    val state: State,
) {
    enum class State { Active, Inactive, Hidden }

    companion object {
        /** Ids the web links to a page (web: Dashboard featureUrl). */
        const val WITHDRAW_ID = "07eb7be7-dc2d-4145-91ba-52050cd2cae4"
        const val GROCERY_ID = "b5fb7271-c118-4659-85f6-7b4e2ae613c8"
        const val EWA_BILLS_ID = "fb3cf57b-f046-47df-83d7-da46ff373257"
    }
}

data class FeatureMenu(val label: String, val features: List<Feature>)

data class Banner(val id: String, val title: String, val imageUrl: String)

/** web: formatMoney(amount, 0) — Indonesian grouping, no decimals: 1500000 → "1.500.000". */
fun formatMoney(amount: Double): String =
    NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID")).apply {
        maximumFractionDigits = 0
        minimumFractionDigits = 0
        roundingMode = RoundingMode.HALF_UP
    }.format(amount)

// ── API shapes ──

@Serializable
data class FeatureApiItem(
    val id: String = "",
    val label: String = "",
    val icon: String = "",
    @SerialName("additional_icon") val additionalIcon: String? = null,
    val state: String? = null,
)

@Serializable
data class FeatureListPayload(val label: String? = null, val features: List<FeatureApiItem>? = null)

@Serializable
data class FeatureListApiBody(
    @SerialName("error_code")
    @Serializable(with = CodeAsStringSerializer::class)
    override val errorCode: String? = null,
    @SerialName("error_message") override val errorMessage: JsonElement? = null,
    override val message: String? = null,
    override val errors: JsonElement? = null,
    val payload: FeatureListPayload? = null,
) : ApiEnvelope

@Serializable
data class BannerApiItem(
    val id: JsonPrimitive? = null,
    val title: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
)

@Serializable
data class BannerListApiBody(
    @SerialName("error_code")
    @Serializable(with = CodeAsStringSerializer::class)
    override val errorCode: String? = null,
    @SerialName("error_message") override val errorMessage: JsonElement? = null,
    override val message: String? = null,
    override val errors: JsonElement? = null,
    val payload: List<BannerApiItem>? = null,
) : ApiEnvelope

interface DashboardApi {
    /** Raw: the fields are in payload, or at the top of the body for some clients. */
    @GET(DashboardEndpoints.BALANCE)
    suspend fun balance(): Response<JsonObject>

    @GET(DashboardEndpoints.FEATURES)
    suspend fun features(): Response<FeatureListApiBody>

    @GET(DashboardEndpoints.BANNERS)
    suspend fun banners(@Query("type") type: String): Response<BannerListApiBody>

    /** Raw, like [balance]. */
    @GET(DashboardEndpoints.WITHDRAWAL_STATUS)
    suspend fun withdrawalStatus(): Response<JsonObject>
}

@Singleton
class DashboardService @Inject constructor(private val api: DashboardApi) {

    /** web: balanceService.get — the payload, or the body itself when there is none. */
    suspend fun getBalance(): Balance {
        val data = payloadOrBody("Gagal memuat saldo", checkCode = true) { api.balance() }
        return Balance(
            balance = data.number("balance"),
            totalDays = data.number("total_days").toInt(),
            daysGone = data.number("total_dtd").toInt(),
            cycleStart = data.text("cycle_start"),
            cycleDate = data.text("cycle_date"),
            withdrawalAccess = data["withdrawal_access"].truthyOrNull(),
            alert = data.text("alert").takeIf { it.isNotBlank() },
        )
    }

    /** web: menuService.getList. */
    suspend fun getFeatures(): FeatureMenu {
        val payload = unwrap("Gagal memuat menu") { api.features() }.payload
        return FeatureMenu(
            label = payload?.label.orEmpty(),
            features = payload?.features.orEmpty().map {
                Feature(
                    id = it.id,
                    label = it.label,
                    icon = it.icon,
                    badgeIcon = it.additionalIcon?.takeIf(String::isNotBlank),
                    state = when (it.state) {
                        "inactive" -> Feature.State.Inactive
                        "hidden" -> Feature.State.Hidden
                        else -> Feature.State.Active
                    },
                )
            },
        )
    }

    /** web: bannerService.getList(type). */
    suspend fun getBanners(type: String = HOME_BANNERS): List<Banner> =
        unwrap("Gagal memuat banner") { api.banners(type) }.payload.orEmpty().map {
            Banner(id = it.id?.content.orEmpty(), title = it.title.orEmpty(), imageUrl = it.imageUrl.orEmpty())
        }

    /** web: withdrawService.getUserWithdrawalStatus — the dashboard only uses user_baru. */
    suspend fun isNewWithdrawalUser(): Boolean {
        val data = payloadOrBody("Gagal memuat status penarikan", checkCode = false) { api.withdrawalStatus() }
        return data["user_baru"].truthyOrNull() == true
    }

    private suspend fun payloadOrBody(
        fallback: String,
        checkCode: Boolean,
        request: suspend () -> Response<JsonObject>,
    ): JsonObject {
        val response = executeRequest(fallback, request)
        val body = response.body()
        if (!response.isSuccessful || body == null) throw ApiError(fallback, status = response.code())
        if (checkCode && !isSuccessCode(body.text("error_code").ifEmpty { null })) {
            throw ApiError(fallback, code = body.text("error_code"), status = response.code())
        }
        return body["payload"] as? JsonObject ?: body
    }

    private fun JsonObject.number(name: String): Double {
        val value = this[name] as? JsonPrimitive ?: return 0.0
        return if (value is JsonNull) 0.0 else value.doubleOrNull ?: 0.0
    }

    private fun JsonObject.text(name: String): String {
        val value = this[name] as? JsonPrimitive ?: return ""
        return if (value is JsonNull) "" else value.content
    }

    companion object {
        const val HOME_BANNERS = "home"
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DashboardModule {
    @Provides
    @Singleton
    fun dashboardApi(retrofit: Retrofit): DashboardApi = retrofit.create(DashboardApi::class.java)
}
