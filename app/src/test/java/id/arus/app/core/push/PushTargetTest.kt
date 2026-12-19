package id.arus.app.core.push

import id.arus.app.ui.NotificationRoute
import id.arus.app.ui.TransactionDetailRoute
import id.arus.app.ui.route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PushTargetTest {

    /** Extras of a notification Firebase showed: the data keys plus google.message_id. */
    private fun fcm(vararg data: Pair<String, String?>) = mapOf("google.message_id" to "0:1") + data

    @Test
    fun `a transaction id opens its detail`() {
        assertEquals(PushTarget.Transaction("W060000425"), pushTargetFrom(fcm("transaction_id" to "W060000425")))
    }

    @Test
    fun `the web's click_action link opens the detail too`() {
        assertEquals(
            PushTarget.Transaction("W/06 01"),
            pushTargetFrom(fcm("click_action" to "https://app.arus.id/transaction-history/detail/W%2F06%2001")),
        )
        assertEquals(PushTarget.Transaction("W1"), pushTargetFrom(fcm("click_action" to "/transaction-history/detail/W1")))
    }

    @Test
    fun `anything else opens the notification list`() {
        assertEquals(PushTarget.Notifications, pushTargetFrom(fcm()))
        assertEquals(PushTarget.Notifications, pushTargetFrom(fcm("transaction_id" to "  ")))
        assertEquals(PushTarget.Notifications, pushTargetFrom(fcm("click_action" to "/transaction-history/detail/")))
        assertEquals(PushTarget.Notifications, pushTargetFrom(fcm("click_action" to "/")))
    }

    @Test
    fun `the app's own notifications count as push`() {
        assertEquals(PushTarget.Transaction("W1"), pushTargetFrom(mapOf(PUSH_EXTRA to "1", "transaction_id" to "W1")))
    }

    @Test
    fun `reopening from Recents does not replay the push`() {
        assertNull(pushTargetFrom(fcm("transaction_id" to "W1"), launchedFromHistory = true))
    }

    @Test
    fun `an ordinary launch is not a push`() {
        assertNull(pushTargetFrom(emptyMap()))
        assertNull(pushTargetFrom(mapOf("transaction_id" to "W1")))
    }

    @Test
    fun `a pending target is opened once and cleared at logout`() {
        val requests = PushOpenRequests()
        requests.open(PushTarget.Notifications)
        assertEquals(PushTarget.Notifications, requests.pending.value)
        assertEquals(PushTarget.Notifications, requests.consume())
        assertNull(requests.consume())

        requests.open(PushTarget.Transaction("W1"))
        requests.clear()
        assertNull(requests.pending.value)
    }

    @Test
    fun `targets map to their screens`() {
        assertEquals(TransactionDetailRoute("W1"), PushTarget.Transaction("W1").route())
        assertEquals(NotificationRoute, PushTarget.Notifications.route())
    }
}
