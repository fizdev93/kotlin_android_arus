package id.arus.app.core.network.cookie

import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersistentCookieJarTest {

    private val url = "https://app.arus.id/api/v1/account".toHttpUrl()
    private var now = 1_000_000L

    private fun cookie(name: String, value: String, expiresAt: Long? = null): Cookie =
        Cookie.Builder()
            .name(name)
            .value(value)
            .hostOnlyDomain("app.arus.id")
            .path("/")
            .secure()
            .httpOnly()
            .apply { if (expiresAt != null) expiresAt(expiresAt) }
            .build()

    @Test
    fun `stores cookies and sends them back to the same host`() {
        val store = InMemoryCookieStore()
        val jar = PersistentCookieJar(store) { now }

        jar.saveFromResponse(url, listOf(cookie("access_token", "a1")))

        assertEquals(listOf("a1"), jar.loadForRequest(url).map { it.value })
        assertEquals(1, store.saved.size)
        assertTrue(jar.loadForRequest("https://other.example/".toHttpUrl()).isEmpty())
    }

    @Test
    fun `a new cookie replaces the old one with the same name`() {
        val jar = PersistentCookieJar(InMemoryCookieStore()) { now }

        jar.saveFromResponse(url, listOf(cookie("access_token", "old")))
        jar.saveFromResponse(url, listOf(cookie("access_token", "new")))

        assertEquals(listOf("new"), jar.loadForRequest(url).map { it.value })
    }

    @Test
    fun `expired cookies are dropped`() {
        val store = InMemoryCookieStore()
        val jar = PersistentCookieJar(store) { now }

        jar.saveFromResponse(url, listOf(cookie("access_token", "a1", expiresAt = now + 60_000)))
        now += 61_000

        assertTrue(jar.loadForRequest(url).isEmpty())
        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun `a cookie expired by the server is removed`() {
        val jar = PersistentCookieJar(InMemoryCookieStore()) { now }

        jar.saveFromResponse(url, listOf(cookie("access_token", "a1")))
        jar.saveFromResponse(url, listOf(cookie("access_token", "", expiresAt = now - 1)))

        assertFalse(jar.hasCookie("access_token"))
    }

    @Test
    fun `cookies survive a restart through the store`() {
        val store = InMemoryCookieStore()
        PersistentCookieJar(store) { now }.saveFromResponse(url, listOf(cookie("refresh_token", "r1")))

        val restarted = PersistentCookieJar(store) { now }

        assertEquals(listOf("r1"), restarted.loadForRequest(url).map { it.value })
    }

    @Test
    fun `clear empties the jar and the store`() {
        val store = InMemoryCookieStore()
        val jar = PersistentCookieJar(store) { now }
        jar.saveFromResponse(url, listOf(cookie("access_token", "a1")))

        jar.clear()

        assertTrue(jar.loadForRequest(url).isEmpty())
        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun `stored cookie round trip keeps every attribute`() {
        val original = cookie("refresh_token", "r1", expiresAt = now + 3_600_000)

        val restored = StoredCookie.from(original).toCookie()

        assertEquals(original, restored)
    }
}
