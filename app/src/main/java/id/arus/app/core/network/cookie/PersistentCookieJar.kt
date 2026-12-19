package id.arus.app.core.network.cookie

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * Plays the browser's part for the backend's httpOnly session cookies (access_token,
 * refresh_token). Session cookies are kept across launches too, so the user stays signed in
 * until the backend rejects the refresh token or the user logs out.
 */
class PersistentCookieJar(
    private val store: CookieStore,
    private val clock: () -> Long = System::currentTimeMillis,
) : CookieJar {

    private val lock = Any()
    private var loaded: MutableList<Cookie>? = null

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        synchronized(lock) {
            val jar = jar()
            val now = clock()
            cookies.forEach { incoming ->
                jar.removeAll { it.sameIdentity(incoming) }
                if (incoming.expiresAt > now) jar += incoming
            }
            jar.removeAll { it.expiresAt <= now }
            store.save(jar.toList())
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> =
        synchronized(lock) {
            val jar = jar()
            if (jar.removeAll { it.expiresAt <= clock() }) store.save(jar.toList())
            jar.filter { it.matches(url) }
        }

    fun hasCookie(name: String): Boolean =
        synchronized(lock) { jar().any { it.name == name && it.expiresAt > clock() } }

    fun clear() {
        synchronized(lock) {
            jar().clear()
            store.save(emptyList())
        }
    }

    private fun jar(): MutableList<Cookie> =
        loaded ?: store.load().toMutableList().also { loaded = it }

    private fun Cookie.sameIdentity(other: Cookie): Boolean =
        name == other.name && domain == other.domain && path == other.path && hostOnly == other.hostOnly
}
