package id.arus.app.core.push

import id.arus.app.core.network.ApiError
import id.arus.app.core.session.SessionStore
import id.arus.app.feature.notification.NotificationService
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/** Tells the backend where to send this user's push notifications (web: useSendFirebaseToken). */
@Singleton
class PushRegistration @Inject constructor(
    private val tokens: PushTokenSource,
    private val service: NotificationService,
    private val sessionStore: SessionStore,
) {
    /** Sends the current token; called each time Beranda opens, as the web's Dashboard does. */
    suspend fun register() {
        val token = tokens.token() ?: return
        send(token)
    }

    /** Firebase replaced the token: the backend needs the new one, if someone is signed in. */
    suspend fun onNewToken(token: String) {
        if (!sessionStore.session.first().isLoggedIn) return // Sent at the next login instead.
        send(token)
    }

    private suspend fun send(token: String) {
        try {
            service.sendFirebaseToken(token)
        } catch (e: ApiError) {
            // As on the web, a failure is ignored: the token is sent again the next time Beranda opens.
        }
    }
}
