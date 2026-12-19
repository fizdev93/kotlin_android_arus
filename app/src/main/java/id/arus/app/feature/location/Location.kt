package id.arus.app.feature.location

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.arus.app.core.network.ApiEnvelope
import id.arus.app.core.network.ApiError
import id.arus.app.core.network.CodeAsStringSerializer
import id.arus.app.core.network.executeRequest
import id.arus.app.core.network.unwrap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Query

// Port of arus_ui_new src/features/location (the parts the address form uses).

object LocationEndpoints {
    const val PROVINCES = "api/v1/location/province"
    const val CITIES = "api/v1/location/city"
    const val REGIONS = "api/v1/location/region"
    const val TOWNS = "api/v1/location/town"
    const val BY_POSTAL_CODE_V2 = "api/v1/location/geocoding-by-postal-code-v2"

    /** web: '/v1/location/geocoding' (rewritten by the proxy to /api/v1). */
    const val BY_LAT_LNG = "api/v1/location/geocoding"
}

/**
 * A province, city, region (kecamatan) or town (kelurahan) id. The backend sends numbers or
 * strings; the raw value is kept so it goes back exactly as it came.
 */
@Serializable(with = LocationIdSerializer::class)
data class LocationId(val raw: JsonPrimitive) {
    /** For comparing and for query parameters. */
    val key: String get() = raw.content

    companion object {
        fun of(element: JsonElement?): LocationId? {
            val primitive = element as? JsonPrimitive ?: return null
            if (primitive is JsonNull || primitive.content.isBlank()) return null
            return LocationId(primitive)
        }
    }
}

object LocationIdSerializer : KSerializer<LocationId> {
    override val descriptor: SerialDescriptor = JsonPrimitive.serializer().descriptor

    override fun deserialize(decoder: Decoder): LocationId =
        LocationId(decoder.decodeSerializableValue(JsonPrimitive.serializer()))

    override fun serialize(encoder: Encoder, value: LocationId) =
        encoder.encodeSerializableValue(JsonPrimitive.serializer(), value.raw)
}

@Serializable
data class LocationItem(val id: LocationId, val name: String)

data class LocationIds(
    val provinceId: LocationId?,
    val cityId: LocationId?,
    val regionId: LocationId?,
    val townId: LocationId?,
)

/** Result of a postal code lookup; the town id is null when several villages share the code. */
data class PostalCodeLookup(
    val ids: LocationIds,
    val address: String,
    val villages: List<LocationIds>,
)

@Serializable
data class LocationListApiBody(
    @SerialName("error_code")
    @Serializable(with = CodeAsStringSerializer::class)
    override val errorCode: String? = null,
    @SerialName("error_message") override val errorMessage: JsonElement? = null,
    override val message: String? = null,
    override val errors: JsonElement? = null,
    val payload: List<LocationItem>? = null,
) : ApiEnvelope

@Serializable
data class PostalCodeVillageApiItem(
    @SerialName("province_id") val provinceId: JsonElement? = null,
    @SerialName("city_id") val cityId: JsonElement? = null,
    @SerialName("region_id") val regionId: JsonElement? = null,
    @SerialName("town_id") val townId: JsonElement? = null,
)

@Serializable
data class PostalCodeV2Payload(
    @SerialName("province_id") val provinceId: JsonElement? = null,
    @SerialName("city_id") val cityId: JsonElement? = null,
    @SerialName("region_id") val regionId: JsonElement? = null,
    @SerialName("town_id") val townId: JsonElement? = null,
    val address: String? = null,
    val villages: List<PostalCodeVillageApiItem>? = null,
)

/** What the backend knows of a map point (web: LatLngLocation). */
@Serializable
data class LatLngPayload(
    @SerialName("province_id") val provinceId: JsonElement? = null,
    @SerialName("city_id") val cityId: JsonElement? = null,
    @SerialName("region_id") val regionId: JsonElement? = null,
    @SerialName("town_id") val townId: JsonElement? = null,
    val address: String? = null,
)

@Serializable
data class LatLngApiBody(
    @SerialName("error_code")
    @Serializable(with = CodeAsStringSerializer::class)
    override val errorCode: String? = null,
    @SerialName("error_message") override val errorMessage: JsonElement? = null,
    override val message: String? = null,
    override val errors: JsonElement? = null,
    val payload: LatLngPayload? = null,
) : ApiEnvelope

/** A map point resolved to the address ids and the backend's address text. */
data class LatLngLookup(val ids: LocationIds, val address: String)

@Serializable
data class PostalCodeV2ApiBody(
    @SerialName("error_code")
    @Serializable(with = CodeAsStringSerializer::class)
    override val errorCode: String? = null,
    @SerialName("error_message") override val errorMessage: JsonElement? = null,
    override val message: String? = null,
    override val errors: JsonElement? = null,
    val payload: PostalCodeV2Payload? = null,
) : ApiEnvelope

interface LocationApi {
    @GET(LocationEndpoints.PROVINCES)
    suspend fun provinces(): Response<LocationListApiBody>

    @GET(LocationEndpoints.CITIES)
    suspend fun cities(@Query("province_id") provinceId: String): Response<LocationListApiBody>

    @GET(LocationEndpoints.REGIONS)
    suspend fun regions(@Query("city_id") cityId: String): Response<LocationListApiBody>

    @GET(LocationEndpoints.TOWNS)
    suspend fun towns(@Query("region_id") regionId: String): Response<LocationListApiBody>

    @GET(LocationEndpoints.BY_POSTAL_CODE_V2)
    suspend fun byPostalCode(@Query("postal_code") postalCode: String): Response<PostalCodeV2ApiBody>

    /** [latlng] is "lat,lng". */
    @GET(LocationEndpoints.BY_LAT_LNG)
    suspend fun byLatLng(@Query("latlng") latlng: String): Response<LatLngApiBody>
}

fun isPostalCode(value: String): Boolean = value.length == 5 && value.all(Char::isDigit)

@Singleton
class LocationService @Inject constructor(private val api: LocationApi) {

    suspend fun provinces(): List<LocationItem> = list { api.provinces() }
    suspend fun cities(provinceId: LocationId): List<LocationItem> = list { api.cities(provinceId.key) }
    suspend fun regions(cityId: LocationId): List<LocationItem> = list { api.regions(cityId.key) }
    suspend fun towns(regionId: LocationId): List<LocationItem> = list { api.towns(regionId.key) }

    /** Throws [ApiError] with code "0404" when the postal code is unknown, "0422" when malformed. */
    suspend fun lookupPostalCode(postalCode: String): PostalCodeLookup {
        if (!isPostalCode(postalCode)) throw ApiError(POSTAL_CODE_FORMAT, code = "0422", status = 422)
        val payload = unwrap(POSTAL_CODE_FAILED) { api.byPostalCode(postalCode) }.payload
            ?: throw ApiError(POSTAL_CODE_NOT_FOUND, code = "0404", status = 404)
        return PostalCodeLookup(
            ids = LocationIds(
                provinceId = LocationId.of(payload.provinceId),
                cityId = LocationId.of(payload.cityId),
                regionId = LocationId.of(payload.regionId),
                townId = LocationId.of(payload.townId),
            ),
            address = payload.address.orEmpty(),
            villages = payload.villages.orEmpty().map {
                LocationIds(
                    provinceId = LocationId.of(it.provinceId),
                    cityId = LocationId.of(it.cityId),
                    regionId = LocationId.of(it.regionId),
                    townId = LocationId.of(it.townId),
                )
            },
        )
    }

    /**
     * web: locationService.getByLatLng. Not unwrapped, as on the web: null when the backend has
     * nothing for the point or the request fails (the web only logs it).
     */
    suspend fun lookupLatLng(lat: Double, lng: Double): LatLngLookup? {
        val payload = try {
            executeRequest { api.byLatLng("$lat,$lng") }.body()?.payload
        } catch (e: ApiError) {
            null
        } ?: return null
        return LatLngLookup(
            ids = LocationIds(
                provinceId = LocationId.of(payload.provinceId),
                cityId = LocationId.of(payload.cityId),
                regionId = LocationId.of(payload.regionId),
                townId = LocationId.of(payload.townId),
            ),
            address = payload.address.orEmpty(),
        )
    }

    private suspend fun list(request: suspend () -> Response<LocationListApiBody>): List<LocationItem> =
        unwrap(LIST_FAILED, request).payload.orEmpty()

    companion object {
        const val LIST_FAILED = "Gagal memuat lokasi"
        const val POSTAL_CODE_FAILED = "Gagal mencari kode pos"
        const val POSTAL_CODE_FORMAT = "Kode pos harus 5 digit angka"
        const val POSTAL_CODE_NOT_FOUND = "Kode pos tidak ditemukan"
    }
}

@Module
@InstallIn(SingletonComponent::class)
object LocationModule {
    @Provides
    @Singleton
    fun locationApi(retrofit: Retrofit): LocationApi = retrofit.create(LocationApi::class.java)
}
