package id.arus.app.feature.verification

import id.arus.app.core.network.BasicApiBody
import id.arus.app.feature.location.LatLngApiBody
import id.arus.app.feature.location.LocationApi
import id.arus.app.feature.location.LocationId
import id.arus.app.feature.location.LocationItem
import id.arus.app.feature.location.LocationListApiBody
import id.arus.app.feature.location.PostalCodeV2ApiBody
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Response

/** VerificationApi whose answers each test sets; records what was saved. */
class FakeVerificationApi : VerificationApi {
    var userInfo: () -> Response<JsonPayloadApiBody> = { Response.success(JsonPayloadApiBody(errorCode = "200")) }
    var educationOptions: () -> Response<EducationApiBody> = { Response.success(EducationApiBody(errorCode = "200")) }
    var checkEmail: () -> Response<BasicApiBody> = { Response.success(BasicApiBody(errorCode = "SUCCESS")) }
    var address: () -> Response<JsonPayloadApiBody> = { Response.success(JsonPayloadApiBody(errorCode = "200")) }
    var saveUserInfo: () -> Response<BasicApiBody> = { Response.success(BasicApiBody(errorCode = "200")) }
    var saveAddress: () -> Response<BasicApiBody> = { Response.success(BasicApiBody(errorCode = "200")) }
    var submissionStatus: () -> Response<SubmissionStatusApiBody> = { Response.success(SubmissionStatusApiBody()) }

    val savedUserInfo = mutableListOf<JsonObject>()
    val savedAddresses = mutableListOf<JsonObject>()
    val checkedEmails = mutableListOf<String>()
    var submitted = 0

    override suspend fun userInfo() = userInfo.invoke()
    override suspend fun educationOptions() = educationOptions.invoke()
    override suspend fun address() = address.invoke()
    override suspend fun submissionStatus() = submissionStatus.invoke()

    override suspend fun checkEmail(email: String): Response<BasicApiBody> {
        checkedEmails += email
        return checkEmail()
    }

    override suspend fun saveUserInfo(body: JsonObject): Response<BasicApiBody> {
        savedUserInfo += body
        return saveUserInfo()
    }

    override suspend fun saveAddress(body: JsonObject): Response<BasicApiBody> {
        savedAddresses += body
        return saveAddress()
    }

    override suspend fun submitApplication(): Response<BasicApiBody> {
        submitted++
        return Response.success(BasicApiBody(errorCode = "200"))
    }
}

/** A small Indonesia: one province, one city, one region, two towns. */
class FakeLocationApi : LocationApi {
    var byPostalCode: (String) -> Response<PostalCodeV2ApiBody> = { Response.success(PostalCodeV2ApiBody(errorCode = "200")) }
    val requested = mutableListOf<String>()

    override suspend fun provinces() = list("provinces", item(31, "DKI Jakarta"))
    override suspend fun cities(provinceId: String) = list("cities:$provinceId", item(3171, "Jakarta Selatan"))
    override suspend fun regions(cityId: String) = list("regions:$cityId", item(317101, "Tebet"))
    override suspend fun towns(regionId: String) =
        list("towns:$regionId", item(3171011001, "Tebet Barat"), item(3171011002, "Tebet Timur"))

    override suspend fun byPostalCode(postalCode: String): Response<PostalCodeV2ApiBody> {
        requested += "zip:$postalCode"
        return byPostalCode.invoke(postalCode)
    }

    var byLatLng: (String) -> Response<LatLngApiBody> = { Response.success(LatLngApiBody(errorCode = "200")) }

    override suspend fun byLatLng(latlng: String): Response<LatLngApiBody> {
        requested += "latlng:$latlng"
        return byLatLng.invoke(latlng)
    }

    private fun list(name: String, vararg items: LocationItem): Response<LocationListApiBody> {
        requested += name
        return Response.success(LocationListApiBody(errorCode = "200", payload = items.toList()))
    }

    companion object {
        fun id(value: Long) = LocationId(JsonPrimitive(value))
        fun item(value: Long, name: String) = LocationItem(id(value), name)
        fun serverError(): Response<PostalCodeV2ApiBody> = Response.error(500, "".toResponseBody(null))
    }
}
