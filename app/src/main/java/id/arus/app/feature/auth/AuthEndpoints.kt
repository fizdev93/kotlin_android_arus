package id.arus.app.feature.auth

import id.arus.app.core.network.SessionEndpoints

object AuthEndpoints {
    const val CHECK_USER = "api/v1/user/check"
    const val VALIDATE_OTP = "api/v1/otp/validate"
    const val RESEND_OTP = "api/v1/otp/resend"
    const val CREATE_PASSWORD = "api/v1/auth/create-password"
    const val FORGOT_PASSWORD = "api/v1/auth/forgot-password"
    const val FORGOT_PASSWORD_VERIFY = "api/v1/auth/forgot-password/verify"
    const val FORGOT_PASSWORD_NEW_PIN = "api/v1/auth/forgot-password/create-pin"
    const val LOGIN = SessionEndpoints.LOGIN
    const val REFRESH_TOKEN = SessionEndpoints.REFRESH_TOKEN
    const val LOGOUT = SessionEndpoints.LOGOUT
}
