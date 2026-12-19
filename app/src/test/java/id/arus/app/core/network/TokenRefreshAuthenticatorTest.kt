package id.arus.app.core.network

import id.arus.app.core.network.cookie.InMemoryCookieStore
import id.arus.app.core.network.cookie.PersistentCookieJar
import id.arus.app.core.session.SessionEvents
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TokenRefreshAuthenticatorTest {

    private val server = MockWebServer()
    private val refreshCalls = AtomicInteger(0)
    private val sessionEvents = SessionEvents()
    private var refreshAccepted = true
    private var refreshServerError = false
    private lateinit var client: OkHttpClient

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val cookies = request.getHeader("Cookie").orEmpty()
                return when {
                    path.endsWith(SessionEndpoints.REFRESH_TOKEN) -> {
                        refreshCalls.incrementAndGet()
                        if (refreshServerError) {
                            MockResponse().setResponseCode(503)
                        } else if (refreshAccepted && "refresh_token=r1" in cookies) {
                            MockResponse().setResponseCode(200)
                                .addHeader("Set-Cookie", "access_token=fresh; Path=/; HttpOnly")
                                .setBody("""{"error_code":"200"}""")
                        } else {
                            MockResponse().setResponseCode(401)
                        }
                    }
                    path.endsWith(SessionEndpoints.LOGIN) -> MockResponse().setResponseCode(401)
                    "access_token=fresh" in cookies -> MockResponse().setResponseCode(200).setBody("""{"error_code":200}""")
                    else -> MockResponse().setResponseCode(401)
                }
            }
        }
        server.start()

        val baseUrl = server.url("/")
        val jar = PersistentCookieJar(InMemoryCookieStore())
        jar.saveFromResponse(
            baseUrl,
            listOf(
                okhttp3.Cookie.parse(baseUrl, "access_token=stale; Path=/; HttpOnly")!!,
                okhttp3.Cookie.parse(baseUrl, "refresh_token=r1; Path=/; HttpOnly")!!,
            ),
        )

        val generation = AuthGeneration()
        val sessionClient = OkHttpClient.Builder().cookieJar(jar).build()
        client = sessionClient.newBuilder()
            .addInterceptor(generation.interceptor())
            .authenticator(
                TokenRefreshAuthenticator(
                    refreshUrl = baseUrl.resolve(SessionEndpoints.REFRESH_TOKEN)!!,
                    refreshClient = sessionClient,
                    noRefreshPaths = SessionEndpoints.NO_REFRESH,
                    generation = generation,
                    sessionEvents = sessionEvents,
                ),
            )
            .build()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun get(path: String): Int =
        client.newCall(Request.Builder().url(server.url(path)).build()).execute().use { it.code }

    @Test
    fun `a 401 refreshes the session and retries the request`() {
        assertEquals(200, get("/api/v1/account"))
        assertEquals(1, refreshCalls.get())
    }

    @Test
    fun `a refused refresh ends the session`() = runTest {
        refreshAccepted = false
        var expired = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            sessionEvents.expired.collect { expired++ }
        }

        assertEquals(401, get("/api/v1/account"))
        assertEquals(1, refreshCalls.get())
        assertEquals(1, expired)
    }

    @Test
    fun `a server error during refresh keeps the session`() = runTest {
        refreshServerError = true
        var expired = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            sessionEvents.expired.collect { expired++ }
        }

        assertEquals(401, get("/api/v1/account"))
        assertEquals(1, refreshCalls.get())
        assertEquals(0, expired)
    }

    @Test
    fun `a 401 from login does not refresh`() {
        assertEquals(401, get("/${SessionEndpoints.LOGIN}"))
        assertEquals(0, refreshCalls.get())
    }

    @Test
    fun `after a refresh later requests use the new cookie`() {
        assertEquals(200, get("/api/v1/account"))
        assertEquals(200, get("/api/v1/balance"))
        assertEquals(1, refreshCalls.get())
    }
}
