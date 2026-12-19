package id.arus.app.core.push

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import id.arus.app.MainActivity
import id.arus.app.R
import javax.inject.Inject
import kotlinx.coroutines.runBlocking

/** Channel of every push notification; also Firebase's default (AndroidManifest). */
const val PUSH_CHANNEL_ID = "arus_default"

/** Creates the notification channel; called once as the app starts. */
fun createPushChannel(context: Context) {
    val channel = NotificationChannel(PUSH_CHANNEL_ID, "Notifikasi", NotificationManager.IMPORTANCE_HIGH)
    context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
}

/**
 * Receives pushes (web: public/firebase-cloud-messaging-push-scope.js and onMessageListener).
 * A message with a `notification` part, while the app is in the background, is shown by Firebase
 * itself and never reaches [onMessageReceived]; its tap opens MainActivity with the data as extras.
 */
@AndroidEntryPoint
class ArusMessagingService : FirebaseMessagingService() {

    @Inject
    lateinit var registration: PushRegistration

    @Inject
    lateinit var events: PushEvents

    override fun onNewToken(token: String) {
        // Already on a worker thread; waiting keeps the service alive until the token is sent.
        runBlocking { registration.onNewToken(token) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.notification?.title ?: message.data["title"] ?: DEFAULT_TITLE
        val body = message.notification?.body ?: message.data["body"].orEmpty()
        val onScreen = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        if (onScreen) {
            events.emit(PushMessage(title, body))
        } else {
            show(title, body, message.data) // A data-only message in the background.
        }
    }

    @SuppressLint("MissingPermission") // Checked by areNotificationsEnabled.
    private fun show(title: String, body: String, data: Map<String, String>) {
        val manager = NotificationManagerCompat.from(this)
        if (!manager.areNotificationsEnabled()) return
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            data.forEach { (key, value) -> putExtra(key, value) }
            putExtra(PUSH_EXTRA, "1")
        }
        val id = System.currentTimeMillis().toInt()
        val tap = PendingIntent.getActivity(this, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(this, PUSH_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(tap)
            .build()
        manager.notify(id, notification)
    }

    private companion object {
        const val DEFAULT_TITLE = "Notifikasi"
    }
}
