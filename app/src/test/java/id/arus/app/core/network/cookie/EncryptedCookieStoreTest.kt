package id.arus.app.core.network.cookie

import java.security.ProviderException
import okhttp3.Cookie
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EncryptedCookieStoreTest {

    private val prefs = FakeSharedPreferences()

    private val cookie = Cookie.Builder()
        .name("access_token")
        .value("a1")
        .hostOnlyDomain("app.arus.id")
        .path("/")
        .expiresAt(Long.MAX_VALUE)
        .httpOnly()
        .build()

    /** Reversible stand-in for the Keystore cipher; can be switched to fail like some devices do. */
    private class FakeCipher : CookieCipher {
        var failure: RuntimeException? = null

        override fun encrypt(plainText: String): String {
            failure?.let { throw it }
            return plainText.reversed()
        }

        override fun decrypt(encoded: String): String {
            failure?.let { throw it }
            return encoded.reversed()
        }
    }

    @Test
    fun `saved cookies load back`() {
        val store = EncryptedCookieStore(prefs, FakeCipher())
        store.save(listOf(cookie))

        assertEquals(listOf(cookie), store.load())
    }

    @Test
    fun `a keystore ProviderException on load drops the cookies instead of crashing`() {
        val cipher = FakeCipher()
        val store = EncryptedCookieStore(prefs, cipher)
        store.save(listOf(cookie))

        cipher.failure = ProviderException("Keystore operation failed")

        assertEquals(emptyList<Cookie>(), store.load())
        assertTrue(prefs.values.isEmpty())
    }

    @Test
    fun `a keystore ProviderException on save drops the cookies instead of crashing`() {
        val cipher = FakeCipher()
        val store = EncryptedCookieStore(prefs, cipher)
        store.save(listOf(cookie))

        cipher.failure = ProviderException("Keystore operation failed")
        store.save(listOf(cookie))

        assertTrue(prefs.values.isEmpty())
    }

    @Test
    fun `damaged data is dropped`() {
        prefs.edit().putString("cookies", "not json").apply()

        assertEquals(emptyList<Cookie>(), EncryptedCookieStore(prefs, FakeCipher()).load())
        assertTrue(prefs.values.isEmpty())
    }
}
