package id.arus.app.feature.transaction

import androidx.lifecycle.SavedStateHandle
import id.arus.app.core.network.ApiJson
import id.arus.app.core.network.BasicApiBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response

class FakeTransactionApi : TransactionApi {
    var history: (page: Int) -> Response<TransactionHistoryApiBody> = { page ->
        Response.success(
            TransactionHistoryApiBody(
                payload = listOf(item("TX-$page-a"), item("TX-$page-b")),
                currentPage = page,
                totalPage = 2,
            ),
        )
    }
    var detail: (id: String) -> Response<TransactionDetailApiBody> = { id ->
        Response.success(TransactionDetailApiBody(payload = TransactionDetail(id = id, productType = "GRC", confirmationStatus = false)))
    }
    var confirm: (id: String) -> Response<BasicApiBody> = { Response.success(BasicApiBody(errorCode = "200")) }

    val historyPages = mutableListOf<Int>()
    val detailIds = mutableListOf<String>()
    val confirmIds = mutableListOf<String>()

    override suspend fun history(page: Int): Response<TransactionHistoryApiBody> {
        historyPages += page
        return history.invoke(page)
    }

    override suspend fun detail(id: String): Response<TransactionDetailApiBody> {
        detailIds += id
        return detail.invoke(id)
    }

    override suspend fun confirm(id: String): Response<BasicApiBody> {
        confirmIds += id
        return confirm.invoke(id)
    }

    companion object {
        fun item(id: String) = TransactionItem(id = id, productAlias = "Tarik Gaji", amount = 100_000.0, status = "Selesai")
        fun <T> failure(): Response<T> = Response.error(500, "".toResponseBody(null))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class TransactionViewModelsTest {

    private val dispatcher = StandardTestDispatcher()
    private val api = FakeTransactionApi()
    private val service = TransactionService(api)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the first page loads at once and the next one when the list end is reached`() = runTest(dispatcher) {
        val viewModel = TransactionHistoryViewModel(service)
        assertTrue(viewModel.state.value.initialLoading)
        advanceUntilIdle()

        assertEquals(listOf("TX-1-a", "TX-1-b"), viewModel.state.value.items.map { it.id })
        assertTrue(viewModel.state.value.hasMore)

        viewModel.loadMore()
        assertTrue(viewModel.state.value.loadingMore)
        viewModel.loadMore() // Ignored while a page is loading.
        advanceUntilIdle()

        assertEquals(listOf(1, 2), api.historyPages)
        assertEquals(4, viewModel.state.value.items.size)
        assertFalse(viewModel.state.value.hasMore)

        viewModel.loadMore() // No page 3.
        advanceUntilIdle()
        assertEquals(listOf(1, 2), api.historyPages)
    }

    @Test
    fun `a failed page keeps the list and is requested again by retry`() = runTest(dispatcher) {
        val viewModel = TransactionHistoryViewModel(service)
        advanceUntilIdle()

        api.history = { FakeTransactionApi.failure() }
        viewModel.loadMore()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.moreError)
        assertEquals(2, viewModel.state.value.items.size)

        viewModel.loadMore() // Not while a page has failed: only retry asks again.
        advanceUntilIdle()
        assertEquals(listOf(1, 2), api.historyPages)

        api.history = { page ->
            Response.success(TransactionHistoryApiBody(payload = listOf(FakeTransactionApi.item("X")), currentPage = page, totalPage = 2))
        }
        viewModel.retry()
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 2), api.historyPages)
        assertFalse(viewModel.state.value.moreError)
        assertEquals(3, viewModel.state.value.items.size)
    }

    @Test
    fun `a failed first page shows the error and retry loads page 1`() = runTest(dispatcher) {
        api.history = { FakeTransactionApi.failure() }
        val viewModel = TransactionHistoryViewModel(service)
        advanceUntilIdle()
        assertTrue(viewModel.state.value.initialError)

        api.history = { Response.success(TransactionHistoryApiBody(payload = emptyList())) }
        viewModel.retry()
        advanceUntilIdle()
        assertFalse(viewModel.state.value.initialError)
        assertTrue(viewModel.state.value.items.isEmpty())
        assertFalse(viewModel.state.value.hasMore) // total_page missing → 0.
    }

    @Test
    fun `the detail of the route's id is loaded, and a missing one reads not found`() = runTest(dispatcher) {
        val viewModel = TransactionDetailViewModel(SavedStateHandle(mapOf("id" to "TX/9")), service)
        advanceUntilIdle()
        assertEquals(listOf("TX/9"), api.detailIds)
        assertEquals("TX/9", viewModel.state.value.detail?.id)

        api.detail = { Response.success(TransactionDetailApiBody(payload = null)) }
        val missing = TransactionDetailViewModel(SavedStateHandle(mapOf("id" to "TX-0")), service)
        advanceUntilIdle()
        assertFalse(missing.state.value.loading)
        assertNull(missing.state.value.detail)
    }

    @Test
    fun `confirming a grocery order tells it is done and reloads the detail`() = runTest(dispatcher) {
        val viewModel = TransactionDetailViewModel(SavedStateHandle(mapOf("id" to "GRC-1")), service)
        advanceUntilIdle()

        api.detail = { id ->
            Response.success(TransactionDetailApiBody(payload = TransactionDetail(id = id, productType = "GRC", confirmationStatus = true)))
        }
        viewModel.confirm()
        advanceUntilIdle()

        assertEquals(listOf("GRC-1"), api.confirmIds)
        assertEquals(TransactionDetailViewModel.CONFIRMED, viewModel.state.value.notice)
        assertEquals(true, viewModel.state.value.detail?.confirmationStatus)
        assertFalse(viewModel.state.value.confirming)

        viewModel.confirm() // Already confirmed: nothing is sent.
        advanceUntilIdle()
        assertEquals(listOf("GRC-1"), api.confirmIds)
    }

    @Test
    fun `a failed confirmation says so`() = runTest(dispatcher) {
        api.confirm = { Response.success(BasicApiBody(errorCode = "400")) }
        val viewModel = TransactionDetailViewModel(SavedStateHandle(mapOf("id" to "GRC-1")), service)
        advanceUntilIdle()

        viewModel.confirm()
        advanceUntilIdle()
        assertEquals(TransactionDetailViewModel.CONFIRM_FAILED, viewModel.state.value.notice)
        assertEquals(false, viewModel.state.value.detail?.confirmationStatus)
    }

    @Test
    fun `statuses read as on the web`() {
        assertEquals(StatusBadge(StatusTone.Success, "Selesai"), statusBadge("Transferred"))
        assertEquals(StatusBadge(StatusTone.Success, "Selesai"), statusBadge("Ditransfer"))
        assertEquals(StatusBadge(StatusTone.Warning, "Dalam Proses"), statusBadge("Dalam Proses"))
        assertEquals(StatusBadge(StatusTone.Danger, "Ditolak"), statusBadge("Ditolak"))
        assertEquals(StatusBadge(StatusTone.Blue, "Dalam Pengiriman"), statusBadge("Dalam Pengiriman"))
        assertEquals(StatusBadge(StatusTone.Light, "Menunggu Persetujuan"), statusBadge("Menunggu Persetujuan"))
    }

    @Test
    fun `the backend's history shape is read, numbers as ids included`() {
        val body = ApiJson.decodeFromString(
            TransactionHistoryApiBody.serializer(),
            """{"error_code":"200","current_page":1,"total_page":3,"payload":[
               {"transaction_id":123,"product_type":"EWA","product_alias":"Tarik Gaji","currency_code":"IDR",
                "transaction_amount":500000,"insurance":null,"transaction_date":"10 Des 2026","status":"Ditransfer"}]}""",
        )
        assertEquals("123", body.payload!!.single().id)
        assertEquals(500_000.0, body.payload!!.single().amount, 0.0)
        assertEquals(3, body.totalPage)
    }
}
