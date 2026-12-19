package id.arus.app.feature.notification

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val api = FakeNotificationApi()
    private val service = NotificationService(api)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun page(vararg items: NotificationApiItem) =
        Response.success(NotificationListApiBody(payload = items.toList(), currentPage = 1, totalPage = 1))

    @Test
    fun `the first page loads at once and the next one at the list end`() = runTest(dispatcher) {
        val viewModel = NotificationViewModel(service)
        assertTrue(viewModel.state.value.initialLoading)
        advanceUntilIdle()
        assertEquals(listOf("N-1-a", "N-1-b"), viewModel.state.value.shownItems.map { it.id })
        assertTrue(viewModel.state.value.hasMore)

        viewModel.loadMore()
        assertTrue(viewModel.state.value.loadingMore)
        advanceUntilIdle()
        assertEquals(4, viewModel.state.value.shownItems.size)
        assertFalse(viewModel.state.value.hasMore)
        assertEquals(listOf(1, 2), api.listPages)
    }

    @Test
    fun `an empty first page is not an error`() = runTest(dispatcher) {
        api.list = { Response.success(NotificationListApiBody(payload = emptyList(), currentPage = 1, totalPage = 0)) }
        val viewModel = NotificationViewModel(service)
        advanceUntilIdle()
        val state = viewModel.state.value
        assertTrue(state.shownItems.isEmpty())
        assertFalse(state.initialLoading)
        assertFalse(state.initialError)
        assertFalse(state.hasMore)
    }

    @Test
    fun `a failed first page shows the error and retry loads it again`() = runTest(dispatcher) {
        api.list = { FakeNotificationApi.failure() }
        val viewModel = NotificationViewModel(service)
        advanceUntilIdle()
        assertTrue(viewModel.state.value.initialError)

        api.list = { page(FakeNotificationApi.item("N-1")) }
        viewModel.retry()
        advanceUntilIdle()
        assertFalse(viewModel.state.value.initialError)
        assertEquals(listOf("N-1"), viewModel.state.value.shownItems.map { it.id })
        assertEquals(listOf(1, 1), api.listPages)
    }

    @Test
    fun `a failed next page keeps the list and retry asks for that page`() = runTest(dispatcher) {
        val viewModel = NotificationViewModel(service)
        advanceUntilIdle()
        val pages = api.list
        api.list = { FakeNotificationApi.failure() }
        viewModel.loadMore()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.moreError)
        assertEquals(2, viewModel.state.value.shownItems.size)

        viewModel.loadMore() // Ignored while the error shows.
        advanceUntilIdle()
        assertEquals(listOf(1, 2), api.listPages)

        api.list = pages
        viewModel.retry()
        advanceUntilIdle()
        assertFalse(viewModel.state.value.moreError)
        assertEquals(2, api.listPages.last())
        assertEquals(4, viewModel.state.value.shownItems.size)
    }

    @Test
    fun `markAsRead hides the dot at once and posts once`() = runTest(dispatcher) {
        val viewModel = NotificationViewModel(service)
        advanceUntilIdle()
        val item = viewModel.state.value.shownItems.first()

        viewModel.markAsRead(item)
        assertTrue(viewModel.state.value.shownItems.first().read)
        viewModel.markAsRead(item) // A double tap.
        advanceUntilIdle()
        assertEquals(listOf("N-1-a"), api.markedIds)
        assertFalse(viewModel.state.value.shownItems[1].read)
    }

    @Test
    fun `a failed markAsRead keeps the item read and does not crash`() = runTest(dispatcher) {
        api.markAsRead = { FakeNotificationApi.failure() }
        val viewModel = NotificationViewModel(service)
        advanceUntilIdle()

        viewModel.markAsRead(viewModel.state.value.shownItems.first())
        advanceUntilIdle()
        assertEquals(listOf("N-1-a"), api.markedIds)
        assertTrue(viewModel.state.value.shownItems.first().read)
    }

    @Test
    fun `an item without id is not posted`() = runTest(dispatcher) {
        api.list = { page(FakeNotificationApi.item(null)) }
        val viewModel = NotificationViewModel(service)
        advanceUntilIdle()

        viewModel.markAsRead(viewModel.state.value.shownItems.first())
        advanceUntilIdle()
        assertTrue(api.markedIds.isEmpty())
    }

    @Test
    fun `an already read item is not posted`() = runTest(dispatcher) {
        api.list = { page(FakeNotificationApi.item("N-1", read = "read")) }
        val viewModel = NotificationViewModel(service)
        advanceUntilIdle()

        viewModel.markAsRead(viewModel.state.value.shownItems.first())
        advanceUntilIdle()
        assertTrue(api.markedIds.isEmpty())
    }

    @Test
    fun `read ids survive loading the next page`() = runTest(dispatcher) {
        val viewModel = NotificationViewModel(service)
        advanceUntilIdle()
        viewModel.markAsRead(viewModel.state.value.shownItems.first())

        viewModel.loadMore()
        advanceUntilIdle()
        val shown = viewModel.state.value.shownItems
        assertEquals(4, shown.size)
        assertTrue(shown.first().read)
        assertFalse(shown.last().read)
    }

    @Test
    fun `an item that moved to the next page is not shown twice`() = runTest(dispatcher) {
        // A new notification arrived while the list was open: page 2 starts with page 1's last item.
        api.list = { page ->
            val items = if (page == 1) listOf(FakeNotificationApi.item("N-1"), FakeNotificationApi.item("N-2"))
            else listOf(FakeNotificationApi.item("N-2"), FakeNotificationApi.item("N-3"))
            Response.success(NotificationListApiBody(payload = items, currentPage = page, totalPage = 2))
        }
        val viewModel = NotificationViewModel(service)
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("N-1", "N-2", "N-3"), viewModel.state.value.shownItems.map { it.id })
    }
}
