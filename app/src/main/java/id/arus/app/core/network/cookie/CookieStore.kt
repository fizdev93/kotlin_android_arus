package id.arus.app.core.network.cookie

import okhttp3.Cookie

/** Where [PersistentCookieJar] keeps its cookies between app launches. */
interface CookieStore {
    fun load(): List<Cookie>
    fun save(cookies: List<Cookie>)
}
