package id.arus.app.feature.address

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.arus.app.core.network.ApiEnvelope
import id.arus.app.core.network.BasicApiBody
import id.arus.app.core.network.CodeAsStringSerializer
import id.arus.app.core.network.truthyOrNull
import id.arus.app.core.network.unwrap
import id.arus.app.feature.location.LocationId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

// Alamat Saya (web: services/deliveryAddressService, redux deliveryAddress slice and saga).

object DeliveryAddressEndpoints {
    const val LIST = "api/v1/account/address"
    const val SAVE = "api/v1/account/address"
    const val UPDATE = "api/v1/account/address/update"
    const val DELETE = "api/v1/account/address/{id}"
    const val MAKE_DEFAULT = "api/v1/account/address/make-default"
}

@Serializable
data class AddressCoordinate(val lat: Double = 0.0, val lng: Double = 0.0, val detail: String? = null)

/** A saved address, in the backend shape (web: DeliveryAddressItem). */
@Serializable
data class DeliveryAddressItem(
    /** Number or string on the backend; kept raw so it goes back as it came. */
    @SerialName("id") val rawId: JsonPrimitive = JsonPrimitive(""),
    @SerialName("province_id") val provinceId: LocationId? = null,
    @SerialName("city_id") val cityId: LocationId? = null,
    @SerialName("region_id") val regionId: LocationId? = null,
    @SerialName("town_id") val townId: LocationId? = null,
    @SerialName("receiver_name") val receiverName: String = "",
    @SerialName("receiver_phone") val receiverPhone: String? = null,
    val address: String = "",
    @SerialName("address_detail") val addressDetail: String? = null,
    /** "private" or "office"; only private addresses can be changed. */
    @SerialName("address_type") val addressType: String? = null,
    @SerialName("use_default") val useDefault: JsonElement? = null,
    val coordinate: AddressCoordinate? = null,
) {
    val id: String get() = rawId.content
    val isPrivate: Boolean get() = addressType == PRIVATE
    val isDefault: Boolean get() = useDefault.truthyOrNull() == true

    companion object {
        const val PRIVATE = "private"
    }
}

@Serializable
data class SaveCoordinate(val lat: Double, val lng: Double, @SerialName("formatted_address") val formattedAddress: String)

/** web: SaveAddressPayload, sent as JSON. Nulls are left out (ApiJson.explicitNulls = false). */
@Serializable
data class SaveAddressRequest(
    @SerialName("receiver_name") val receiverName: String,
    @SerialName("town_id") val townId: LocationId,
    val detail: String,
    /** web: the edited address's own value, 0 for a new one. */
    @SerialName("use_default") val useDefault: JsonElement,
    @SerialName("receiver_phone_number") val receiverPhoneNumber: String? = null,
    val coordinate: SaveCoordinate? = null,
    @SerialName("id") val id: JsonPrimitive? = null,
)

@Serializable
data class MakeDefaultRequest(@SerialName("id") val id: JsonPrimitive)

@Serializable
data class DeliveryAddressListApiBody(
    @SerialName("error_code")
    @Serializable(with = CodeAsStringSerializer::class)
    override val errorCode: String? = null,
    @SerialName("error_message") override val errorMessage: JsonElement? = null,
    override val message: String? = null,
    override val errors: JsonElement? = null,
    val payload: List<DeliveryAddressItem>? = null,
) : ApiEnvelope

interface DeliveryAddressApi {
    @GET(DeliveryAddressEndpoints.LIST)
    suspend fun list(): Response<DeliveryAddressListApiBody>

    @POST(DeliveryAddressEndpoints.SAVE)
    suspend fun save(@Body body: SaveAddressRequest): Response<BasicApiBody>

    @POST(DeliveryAddressEndpoints.UPDATE)
    suspend fun update(@Body body: SaveAddressRequest): Response<BasicApiBody>

    @DELETE(DeliveryAddressEndpoints.DELETE)
    suspend fun delete(@Path("id") id: String): Response<BasicApiBody>

    @POST(DeliveryAddressEndpoints.MAKE_DEFAULT)
    suspend fun makeDefault(@Body body: MakeDefaultRequest): Response<BasicApiBody>
}

/**
 * The address calls, plus the last list loaded: the form reads the address it edits from it,
 * and the list page shows it again when the form saves.
 */
@Singleton
class DeliveryAddressService @Inject constructor(private val api: DeliveryAddressApi) {

    private val cache = MutableStateFlow<List<DeliveryAddressItem>>(emptyList())
    val addresses: StateFlow<List<DeliveryAddressItem>> = cache.asStateFlow()

    /** Loads the list; the default address first (web: sortedList). */
    suspend fun refresh(): List<DeliveryAddressItem> {
        val list = unwrap(LIST_FAILED) { api.list() }.payload.orEmpty()
            .sortedByDescending { if (it.isDefault) 1 else 0 }
        cache.value = list
        return list
    }

    fun find(id: String): DeliveryAddressItem? = cache.value.firstOrNull { it.id == id }

    /** Throws ApiError; code "404" means the town is not served (shown under Kelurahan). */
    suspend fun save(request: SaveAddressRequest) {
        unwrap(SAVE_FAILED) { if (request.id != null) api.update(request) else api.save(request) }
    }

    suspend fun delete(id: String) {
        unwrap(DELETE_FAILED) { api.delete(id) }
    }

    suspend fun makeDefault(item: DeliveryAddressItem) {
        unwrap(MAKE_DEFAULT_FAILED) { api.makeDefault(MakeDefaultRequest(item.rawId)) }
    }

    companion object {
        const val LIST_FAILED = "Gagal memuat daftar alamat"
        const val SAVE_FAILED = "Gagal menyimpan alamat"
        const val DELETE_FAILED = "Gagal menghapus alamat"
        const val MAKE_DEFAULT_FAILED = "Gagal menjadikan alamat utama"

        /** error_code of a save whose town the backend does not serve. */
        const val TOWN_NOT_FOUND_CODE = "404"
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DeliveryAddressModule {
    @Provides
    @Singleton
    fun deliveryAddressApi(retrofit: Retrofit): DeliveryAddressApi = retrofit.create(DeliveryAddressApi::class.java)
}
