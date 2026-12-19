package id.arus.app.core.network.cookie

/** Encrypts the stored cookies; [KeystoreCipher] in the app, a fake in unit tests. */
interface CookieCipher {
    fun encrypt(plainText: String): String
    fun decrypt(encoded: String): String
}
