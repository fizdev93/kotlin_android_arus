package id.arus.app.core.network

/** Endpoints that manage the session cookies; a 401 from them never triggers a refresh. */
object SessionEndpoints {
    const val LOGIN = "api/v1/auth/login"
    const val REFRESH_TOKEN = "api/v1/auth/refresh-token"
    const val LOGOUT = "api/v1/auth/logout/cookie"

    val NO_REFRESH = listOf(LOGIN, REFRESH_TOKEN, LOGOUT)
}
