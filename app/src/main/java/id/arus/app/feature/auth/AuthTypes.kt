package id.arus.app.feature.auth

import id.arus.app.core.network.ApiEnvelope
import id.arus.app.core.network.CodeAsStringSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import id.arus.app.core.network.truthyOrNull
import kotlinx.serialization.json.JsonElement

@Serializable
data class LoginRequest(
    @SerialName("phone_number") val phoneNumber: String,
    val password: String,
)

/** The tokens come back as httpOnly cookies, not in the body. */
@Serializable
data class LoginApiBody(
    @SerialName("error_code")
    @Serializable(with = CodeAsStringSerializer::class)
    override val errorCode: String? = null,
    @SerialName("error_message") override val errorMessage: JsonElement? = null,
    override val message: String? = null,
    override val errors: JsonElement? = null,
    @SerialName("is_verified") val isVerified: JsonElement? = null,
) : ApiEnvelope {
    /** The web reads is_verified as truthy; null when missing, so the account info can decide. */
    val verified: Boolean?
        get() = isVerified.truthyOrNull()
}

data class LoginResult(val isVerified: Boolean)

/**
 * Answer of api/v1/user/check and api/v1/otp/resend (web: OtpRequestApiBody).
 * `error_code` carries the outcome, always with HTTP 200.
 */
@Serializable
data class OtpRequestApiBody(
    @SerialName("error_code")
    @Serializable(with = CodeAsStringSerializer::class)
    override val errorCode: String? = null,
    @SerialName("error_message") override val errorMessage: JsonElement? = null,
    override val message: String? = null,
    override val errors: JsonElement? = null,
    /** Request id for the OTP / PIN step. */
    val id: String? = null,
    /** Seconds the OTP stays valid (new users). */
    val validIn: Int? = null,
) : ApiEnvelope

/** What to do after the phone number step; mirrors the web's CheckUserResult. */
sealed interface CheckUserResult {
    /** Registered user ("200"): ask for the PIN. */
    data class Existing(val requestId: String?) : CheckUserResult

    /** Not activated yet ("20A"): an OTP was sent; next the user enters it and creates a PIN. */
    data class New(val requestId: String?, val validIn: Int) : CheckUserResult

    /** "20B" */
    data object Inactive : CheckUserResult

    /** "20C" */
    data object NotFound : CheckUserResult

    /** Anything else, e.g. an invalid number; [message] is the backend's text, if any. */
    data class Invalid(val message: String?) : CheckUserResult
}

/** Outcome of api/v1/otp/validate: "200" valid, "419" expired, anything else invalid. */
enum class OtpResult { Valid, Expired, Invalid }

/** A (re)sent OTP: the request id to send with it and how long it stays valid. */
data class OtpRequest(val requestId: String, val validIn: Int)

/** Answer of api/v1/auth/forgot-password/verify: on success, [token] authorises the new PIN. */
@Serializable
data class ForgotPasswordVerifyApiBody(
    @SerialName("error_code")
    @Serializable(with = CodeAsStringSerializer::class)
    override val errorCode: String? = null,
    @SerialName("error_message") override val errorMessage: JsonElement? = null,
    override val message: String? = null,
    override val errors: JsonElement? = null,
    val token: String? = null,
) : ApiEnvelope

/** Outcome of api/v1/auth/forgot-password (web: ForgotPasswordResult). */
sealed interface ForgotPasswordResult {
    /** An OTP was sent. */
    data class Sent(val requestId: String, val validIn: Int) : ForgotPasswordResult

    /** E.g. an unknown number; [message] is the backend's text, if any. */
    data class Rejected(val message: String?) : ForgotPasswordResult
}

/** Outcome of api/v1/auth/forgot-password/verify (web: ForgotPasswordOtpResult). */
sealed interface ForgotPasswordOtpResult {
    data class Valid(val token: String) : ForgotPasswordOtpResult
    data object Expired : ForgotPasswordOtpResult
    data object Invalid : ForgotPasswordOtpResult
}

/** Outcome of api/v1/auth/create-password and api/v1/auth/forgot-password/create-pin. */
sealed interface CreatePinResult {
    data object Created : CreatePinResult
    data class Rejected(val message: String?) : CreatePinResult
}
