package id.arus.app.core.network.cookie

import android.content.SharedPreferences
import id.arus.app.core.network.ApiJson
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.Cookie

/**
 * Keeps the cookies encrypted in private SharedPreferences. If they can't be read back
 * (the Keystore key was reset, the data is damaged) they are dropped and the user signs in again.
 */
class EncryptedCookieStore(
    private val prefs: SharedPreferences,
    private val cipher: CookieCipher,
) : CookieStore {

    private val serializer = ListSerializer(StoredCookie.serializer())

    override fun load(): List<Cookie> {
        val encrypted = prefs.getString(KEY_COOKIES, null) ?: return emptyList()
        return try {
            ApiJson.decodeFromString(serializer, cipher.decrypt(encrypted)).map { it.toCookie() }
        } catch (e: Exception) {
            if (!e.isStorageFailure()) throw e
            forget()
        }
    }

    override fun save(cookies: List<Cookie>) {
        if (cookies.isEmpty()) {
            forget()
            return
        }
        try {
            val json = ApiJson.encodeToString(serializer, cookies.map(StoredCookie::from))
            prefs.edit().putString(KEY_COOKIES, cipher.encrypt(json)).apply()
        } catch (e: Exception) {
            if (!e.isStorageFailure()) throw e
            forget()
        }
    }

    private fun forget(): List<Cookie> {
        prefs.edit().remove(KEY_COOKIES).apply()
        return emptyList()
    }

    /**
     * Failures that mean the stored cookies can't be used. ProviderException is unchecked, but some
     * devices' Keystore throws it instead of a GeneralSecurityException; it must not crash the app.
     */
    private fun Exception.isStorageFailure(): Boolean =
        this is GeneralSecurityException ||
            this is ProviderException ||
            this is IOException ||
            this is IllegalArgumentException

    companion object {
        const val PREFS_NAME = "arus_session_cookies"
        private const val KEY_COOKIES = "cookies"
    }
}
