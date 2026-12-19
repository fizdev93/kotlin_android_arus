package id.arus.app.core.network

import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.SerializationException
import retrofit2.Response

private val SUCCESS_CODES = setOf("200", "201", "0200", "0201")

/** A missing error_code counts as success (some endpoints omit it). */
fun isSuccessCode(code: String?): Boolean = code == null || code in SUCCESS_CODES

/**
 * Runs a request and returns its body, or throws [ApiError] when the network fails, the HTTP
 * status is not 2xx, or the body carries a non-success `error_code`.
 * Services map the returned body into app types, so ViewModels never see `error_code`.
 */
suspend fun <T : ApiEnvelope> unwrap(
    fallbackMessage: String = DEFAULT_ERROR_MESSAGE,
    request: suspend () -> Response<T>,
): T {
    val response = executeRequest(fallbackMessage, request)
    if (!response.isSuccessful) {
        throw apiErrorFromBody(response.errorEnvelope(), response.code(), fallbackMessage)
    }
    val body = response.body() ?: throw ApiError(fallbackMessage, status = response.code())
    if (!isSuccessCode(body.errorCode)) {
        throw apiErrorFromBody(body, response.code(), fallbackMessage)
    }
    return body
}

/** Runs a request, turning network and parsing failures into [ApiError]. Cancellation passes through. */
suspend fun <T> executeRequest(
    fallbackMessage: String = DEFAULT_ERROR_MESSAGE,
    request: suspend () -> Response<T>,
): Response<T> =
    try {
        request()
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        throw ApiError(fallbackMessage)
    } catch (e: SerializationException) {
        throw ApiError(fallbackMessage)
    }

/** The body of a non-2xx response, when it is a JSON envelope. */
fun Response<*>.errorEnvelope(): BasicApiBody? =
    try {
        errorBody()?.string()
            ?.takeIf { it.isNotBlank() }
            ?.let { ApiJson.decodeFromString(BasicApiBody.serializer(), it) }
    } catch (e: IOException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }
