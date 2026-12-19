package id.arus.app.core.network.cookie

import okhttp3.Cookie

class InMemoryCookieStore(initial: List<Cookie> = emptyList()) : CookieStore {
    var saved: List<Cookie> = initial
        private set

    override fun load(): List<Cookie> = saved

    override fun save(cookies: List<Cookie>) {
        saved = cookies
    }
}
