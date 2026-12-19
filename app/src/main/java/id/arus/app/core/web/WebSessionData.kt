package id.arus.app.core.web

import android.util.AndroidRuntimeException
import android.webkit.CookieManager
import android.webkit.WebStorage
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What the app's web pages (Saridana) keep on the device: their cookies and site storage. */
interface WebSessionData {
    /** At a logout: forgets it, so the next user of this device is not logged in to those pages. */
    suspend fun clear()

    /** No web pages at all. */
    object None : WebSessionData {
        override suspend fun clear() = Unit
    }
}

/** The system WebView's cookies and storage (localStorage, IndexedDB, …), which all WebViews share. */
class SystemWebSessionData @Inject constructor() : WebSessionData {
    override suspend fun clear() = withContext(Dispatchers.Main) {
        try {
            WebStorage.getInstance().deleteAllData()
            val cookies = CookieManager.getInstance()
            withTimeoutOrNull(CLEAR_TIMEOUT_MS) {
                suspendCancellableCoroutine { done -> cookies.removeAllCookies { done.resume(Unit) } }
            }
            cookies.flush()
        } catch (e: AndroidRuntimeException) {
            // No WebView on this device (being updated or disabled): there is nothing stored to clear.
        }
    }

    private companion object {
        const val CLEAR_TIMEOUT_MS = 3_000L
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class WebModule {
    @Binds
    abstract fun webSessionData(data: SystemWebSessionData): WebSessionData
}
