package id.arus.app.core.push

import java.net.URLDecoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate

/** Extra the app puts on the notifications it shows itself (data-only messages). */
const val PUSH_EXTRA = "arus_push"

/** Extra Firebase puts on the launch intent of a notification it showed. */
private const val FCM_MESSAGE_ID = "google.message_id"

private const val DETAIL_PATH = "/transaction-history/detail/"

/** Where a tapped push notification leads. */
sealed interface PushTarget {
    data class Transaction(val id: String) : PushTarget
    data object Notifications : PushTarget
}

/**
 * Reads a launch intent's extras: null when the app was not opened from a push notification. The
 * transaction comes from `transaction_id` (the backend's notification data) or from the web's
 * `click_action` link; without one, the notification list opens. Reopening the app from Recents
 * ([launchedFromHistory]) carries the old intent again: it is not a new tap.
 */
fun pushTargetFrom(extras: Map<String, String?>, launchedFromHistory: Boolean = false): PushTarget? {
    if (launchedFromHistory) return null
    if (FCM_MESSAGE_ID !in extras && PUSH_EXTRA !in extras) return null
    val id = extras["transaction_id"]?.trim()?.ifEmpty { null }
        ?: extras["click_action"]?.let(::transactionIdFromLink)
    return if (id != null) PushTarget.Transaction(id) else PushTarget.Notifications
}

/** web: /transaction-history/detail/:transaction_id, as a path or a full URL. */
private fun transactionIdFromLink(link: String): String? {
    val start = link.indexOf(DETAIL_PATH).takeIf { it >= 0 } ?: return null
    val segment = link.substring(start + DETAIL_PATH.length).substringBefore('?').substringBefore('#').substringBefore('/')
    return URLDecoder.decode(segment, Charsets.UTF_8.name()).trim().ifEmpty { null }
}

/**
 * A push target waiting to be opened. The activity puts it here; the app opens it once a signed-in
 * user reaches Beranda, so a tap while signed out leads through the login first.
 */
@Singleton
class PushOpenRequests @Inject constructor() {
    private val state = MutableStateFlow<PushTarget?>(null)
    val pending: StateFlow<PushTarget?> = state.asStateFlow()

    fun open(target: PushTarget) {
        state.value = target
    }

    /** Takes the pending target, if any. */
    fun consume(): PushTarget? = state.getAndUpdate { null }

    /** At a logout: the next user must not land on this one's transaction. */
    fun clear() {
        state.value = null
    }
}
