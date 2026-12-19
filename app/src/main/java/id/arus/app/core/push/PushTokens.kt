package id.arus.app.core.push

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** The device's push token (web: getToken in src/helpers/firebase.ts). */
interface PushTokenSource {
    /** Null when push is unavailable: no google-services.json, no Play services, or an error. */
    suspend fun token(): String?

    /**
     * At a logout: removes this user's notifications from the tray and forgets the token, so the
     * next user gets a new one. Waits (briefly) so a quick next login does not fetch the old token.
     */
    suspend fun delete()

    /** No push at all. */
    object None : PushTokenSource {
        override suspend fun token(): String? = null
        override suspend fun delete() = Unit
    }
}

/**
 * Firebase Cloud Messaging. Firebase starts only when the build had google-services.json; without
 * it every call does nothing.
 */
class FirebasePushTokenSource @Inject constructor(
    @ApplicationContext private val context: Context,
) : PushTokenSource {

    private val available: Boolean get() = FirebaseApp.getApps(context).isNotEmpty()

    override suspend fun token(): String? {
        if (!available) return null
        return try {
            FirebaseMessaging.getInstance().token.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null // e.g. no Play services, or offline: push just stays off.
        }
    }

    override suspend fun delete() {
        NotificationManagerCompat.from(context).cancelAll()
        if (!available) return
        try {
            withTimeoutOrNull(DELETE_TIMEOUT_MS) { FirebaseMessaging.getInstance().deleteToken().await() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Offline: the old token stays with FCM; the backend maps it to whoever registers it next.
        }
    }

    private companion object {
        const val DELETE_TIMEOUT_MS = 3_000L
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class PushModule {
    @Binds
    abstract fun pushTokenSource(source: FirebasePushTokenSource): PushTokenSource

    @Binds
    abstract fun pushPermissionStore(store: PrefsPushPermissionStore): PushPermissionStore
}
