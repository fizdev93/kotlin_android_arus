package id.arus.app.ui

import id.arus.app.feature.notification.AppNotification
import org.junit.Assert.assertEquals
import kotlinx.serialization.serializer
import org.junit.Test

class RoutesTest {

    private fun notification(transactionId: String?) = AppNotification(
        id = "N-1",
        transactionId = transactionId,
        category = null,
        read = false,
        date = "",
        image = null,
        title = "Notifikasi",
        body = "",
    )

    @Test
    fun `a notification opens its transaction, or the history when it has none`() {
        assertEquals(TransactionDetailRoute("TX-1"), notificationDestination(notification("TX-1")))
        assertEquals(TransactionHistoryRoute, notificationDestination(notification(null)))
    }

    @Test
    fun `the withdraw page has a route`() {
        assertEquals("id.arus.app.ui.WithdrawRoute", serializer<WithdrawRoute>().descriptor.serialName)
    }
}
