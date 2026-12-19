package id.arus.app.feature.notification

import id.arus.app.core.network.ApiError
import id.arus.app.core.network.BasicApiBody
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.Response

/** NotificationApi whose answers each test sets: two items a page, two pages. */
class FakeNotificationApi : NotificationApi {
    var list: (page: Int) -> Response<NotificationListApiBody> = { page ->
        Response.success(
            NotificationListApiBody(
                payload = listOf(item("N-$page-a"), item("N-$page-b")),
                currentPage = page,
                totalPage = 2,
                countUnread = 0,
            ),
        )
    }
    var markAsRead: (id: String) -> Response<BasicApiBody> = { Response.success(BasicApiBody(errorCode = "200")) }

    var sendToken: (body: SendTokenBody) -> Response<BasicApiBody> = { Response.success(BasicApiBody(errorCode = "200")) }

    val listPages = mutableListOf<Int>()
    val markedIds = mutableListOf<String>()
    val sentTokens = mutableListOf<SendTokenBody>()

    override suspend fun sendFirebaseToken(body: SendTokenBody): Response<BasicApiBody> {
        sentTokens += body
        return sendToken.invoke(body)
    }

    override suspend fun list(page: Int): Response<NotificationListApiBody> {
        listPages += page
        return list.invoke(page)
    }

    override suspend fun markAsRead(id: String): Response<BasicApiBody> {
        markedIds += id
        return markAsRead.invoke(id)
    }

    companion object {
        fun item(id: String?, read: String = "unread", subject: String? = "TX-$id") = NotificationApiItem(
            id = id,
            subject = subject,
            subjectType = "ewa",
            data = NotificationData(title = "Judul $id", body = "Isi $id", image = "https://x/$id.png"),
            read = read,
            date = "13 Des 2026",
        )

        fun <T> failure(): Response<T> = Response.error(500, "".toResponseBody(null))
    }
}

class NotificationServiceTest {

    private val api = FakeNotificationApi()
    private val service = NotificationService(api)

    @Test
    fun `toAppNotification maps the web rules`() {
        val full = FakeNotificationApi.item("N-1").toAppNotification()
        assertEquals(
            AppNotification(
                id = "N-1",
                transactionId = "TX-N-1",
                category = "ewa",
                read = false,
                date = "13 Des 2026",
                image = "https://x/N-1.png",
                title = "Judul N-1",
                body = "Isi N-1",
            ),
            full,
        )

        val blankTitle = NotificationApiItem(subject = "TX-1", data = NotificationData(title = "", image = "")).toAppNotification()
        assertEquals("TX-1", blankTitle.title)
        assertNull(blankTitle.image)

        val bare = NotificationApiItem(subject = "", data = null, read = "read").toAppNotification()
        assertEquals("Notifikasi", bare.title)
        assertEquals("", bare.body)
        assertNull(bare.transactionId)
        assertTrue(bare.read)
    }

    @Test
    fun `getList returns the page and the unread count`() = runTest {
        api.list = { Response.success(NotificationListApiBody(payload = listOf(FakeNotificationApi.item("N-1")), currentPage = 2, totalPage = 3, countUnread = 4)) }
        val page = service.getList(2)
        assertEquals(listOf("N-1"), page.items.map { it.id })
        assertEquals(2, page.currentPage)
        assertEquals(3, page.totalPage)
        assertEquals(4, page.unreadCount)

        api.list = { Response.success(NotificationListApiBody()) }
        val empty = service.getList(5)
        assertTrue(empty.items.isEmpty())
        assertEquals(5, empty.currentPage)
        assertEquals(0, empty.totalPage)
        assertEquals(0, empty.unreadCount)
    }

    @Test
    fun `getUnreadCount reads page 1`() = runTest {
        api.list = { Response.success(NotificationListApiBody(countUnread = 7)) }
        assertEquals(7, service.getUnreadCount())
        assertEquals(listOf(1), api.listPages)
    }

    @Test
    fun `getList failure throws ApiError with the list message`() = runTest {
        api.list = { FakeNotificationApi.failure() }
        try {
            service.getList(1)
            fail("Expected ApiError")
        } catch (e: ApiError) {
            assertEquals("Gagal mengambil notifikasi", e.message)
        }
    }

    @Test
    fun `markAsRead posts the id`() = runTest {
        service.markAsRead("N-1")
        assertEquals(listOf("N-1"), api.markedIds)
        assertFalse(api.listPages.any())
    }
}
