package id.arus.app.core.network

const val DEFAULT_ERROR_MESSAGE = "Terjadi kesalahan. Mohon ulangi beberapa saat lagi"

/** Normalised error thrown by every service. */
class ApiError(
    override val message: String,
    val code: String? = null,
    val status: Int? = null,
    val fieldErrors: FieldErrors = emptyMap(),
) : Exception(message)

fun apiErrorFromBody(
    body: ApiEnvelope?,
    status: Int?,
    fallback: String = DEFAULT_ERROR_MESSAGE,
): ApiError {
    val fieldErrors = body?.errors.toFieldErrors()
        ?: body?.errorMessage.toFieldErrors()
        ?: emptyMap()
    val message = body?.errorMessageText
        ?: body?.message?.takeIf { it.isNotBlank() }
        ?: fieldErrors.values.firstNotNullOfOrNull { it.firstOrNull() }
        ?: fallback
    return ApiError(message, code = body?.errorCode, status = status, fieldErrors = fieldErrors)
}
