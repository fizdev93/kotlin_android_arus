package id.arus.app.core.network

import id.arus.app.core.session.SessionEvents
import java.io.IOException
import okhttp3.Authenticator
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route

/**
 * On a 401, refreshes the session once and retries the request.
 *
 * The backend keeps the session in httpOnly cookies, so the refresh call sends no body: the
 * shared cookie jar sends the refresh_token cookie and stores the new ones, and the retried
 * request picks them up. Only one refresh runs at a time.
 */
class TokenRefreshAuthenticator(
    private val refreshUrl: HttpUrl,
    private val refreshClient: OkHttpClient,
    private val noRefreshPaths: List<String>,
    private val generation: AuthGeneration,
    private val sessionEvents: SessionEvents,
) : Authenticator {

    private val lock = Any()

    override fun authenticate(route: Route?, response: Response): Request? {
        val request = response.request
        if (response.priorResponse != null || request.isSessionCall()) return null

        val sentWith = request.tag(AuthGeneration.Tag::class.java)?.generation ?: generation.current
        synchronized(lock) {
            if (sentWith < generation.current) return request.withGeneration(generation.current)

            return when (refresh()) {
                RefreshResult.Refreshed -> request.withGeneration(generation.increment())
                RefreshResult.Rejected -> {
                    sessionEvents.notifyExpired()
                    null
                }
                // Unlike the web, a network failure or server error does not end the session: the user
                // may just be offline, or the backend briefly down.
                RefreshResult.Unreachable -> null
            }
        }
    }

    private fun refresh(): RefreshResult =
        try {
            val call = Request.Builder().url(refreshUrl).post(EMPTY_BODY).build()
            refreshClient.newCall(call).execute().use { response ->
                when {
                    response.isSuccessful -> RefreshResult.Refreshed
                    // Only a client error (401, 403, 400...) means the refresh token was refused.
                    response.code in 400..499 -> RefreshResult.Rejected
                    else -> RefreshResult.Unreachable
                }
            }
        } catch (e: IOException) {
            RefreshResult.Unreachable
        }

    private fun Request.isSessionCall(): Boolean =
        noRefreshPaths.any { path -> url.encodedPath.endsWith(path) }

    private fun Request.withGeneration(value: Int): Request =
        newBuilder().tag(AuthGeneration.Tag::class.java, AuthGeneration.Tag(value)).build()

    private enum class RefreshResult { Refreshed, Rejected, Unreachable }

    private companion object {
        val EMPTY_BODY = ByteArray(0).toRequestBody()
    }
}
