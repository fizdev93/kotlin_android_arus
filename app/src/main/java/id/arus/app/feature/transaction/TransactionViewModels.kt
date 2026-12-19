package id.arus.app.feature.transaction

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.arus.app.core.network.ApiError
import id.arus.app.ui.TransactionDetailRoute
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TransactionHistoryUiState(
    val items: List<TransactionItem> = emptyList(),
    val currentPage: Int = 0,
    val totalPage: Int = 0,
    /** Page being requested, or null when idle. */
    val pendingPage: Int? = 1,
    /** Page whose request failed, or null. */
    val failedPage: Int? = null,
) {
    val hasMore: Boolean get() = totalPage > currentPage
    val initialLoading: Boolean get() = pendingPage == 1
    val loadingMore: Boolean get() = pendingPage != null && pendingPage > 1
    val initialError: Boolean get() = failedPage == 1
    val moreError: Boolean get() = failedPage != null && failedPage > 1
}

/** Transaksi (web: pages/TransactionHistory with usePaginatedList). */
@HiltViewModel
class TransactionHistoryViewModel @Inject constructor(
    private val service: TransactionService,
) : ViewModel() {

    private val uiState = MutableStateFlow(TransactionHistoryUiState())
    val state: StateFlow<TransactionHistoryUiState> = uiState.asStateFlow()

    private var job: Job? = null

    init {
        load(1)
    }

    /** Called when the end of the list comes into view. */
    fun loadMore() {
        val current = uiState.value
        if (current.pendingPage != null || !current.hasMore || current.failedPage != null) return
        load(current.currentPage + 1)
    }

    /** Requests again whichever page failed. */
    fun retry() {
        if (uiState.value.pendingPage != null) return
        load(uiState.value.failedPage ?: 1)
    }

    private fun load(page: Int) {
        job?.cancel()
        uiState.update { it.copy(pendingPage = page, failedPage = null) }
        job = viewModelScope.launch {
            try {
                val result = service.getHistory(page)
                uiState.update {
                    it.copy(
                        items = if (page == 1) result.items else it.items + result.items,
                        currentPage = result.currentPage,
                        totalPage = result.totalPage,
                        pendingPage = null,
                    )
                }
            } catch (e: ApiError) {
                uiState.update { it.copy(pendingPage = null, failedPage = page) }
            }
        }
    }
}

data class TransactionDetailUiState(
    val loading: Boolean = true,
    /** Null after loading: "Data tidak ditemukan" (also when the request failed, as on the web). */
    val detail: TransactionDetail? = null,
    val confirming: Boolean = false,
    val notice: String? = null,
)

/** web: pages/TransactionHistory/Detail and its useConfirmTransaction. */
@HiltViewModel
class TransactionDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val service: TransactionService,
) : ViewModel() {

    // Typed navigation keeps TransactionDetailRoute.id under its property name; read directly so
    // the ViewModel needs no Android Bundle (unit tests).
    private val id: String = checkNotNull(savedStateHandle[ROUTE_ID_KEY]) { "TransactionDetailRoute without id" }

    private val uiState = MutableStateFlow(TransactionDetailUiState())
    val state: StateFlow<TransactionDetailUiState> = uiState.asStateFlow()

    init {
        viewModelScope.launch { load() }
    }

    /** "Selesaikan Pesanan": the grocery order arrived. */
    fun confirm() {
        val detail = uiState.value.detail ?: return
        if (uiState.value.confirming || detail.confirmationStatus != false) return
        uiState.update { it.copy(confirming = true) }
        viewModelScope.launch {
            try {
                service.confirm(detail.id.ifBlank { id })
                uiState.update { it.copy(notice = CONFIRMED) }
                delay(RELOAD_DELAY_MS) // web: reloads the page after 0.5 s.
                load()
            } catch (e: ApiError) {
                uiState.update { it.copy(notice = CONFIRM_FAILED) }
            } finally {
                uiState.update { it.copy(confirming = false) }
            }
        }
    }

    fun onNoticeShown() = uiState.update { it.copy(notice = null) }

    private suspend fun load() {
        val detail = try {
            service.getDetail(id)
        } catch (e: ApiError) {
            null
        }
        uiState.update { it.copy(loading = false, detail = detail) }
    }

    companion object {
        const val CONFIRMED = "Pesanan telah diselesaikan"
        const val CONFIRM_FAILED = "Terjadi kesalahan. Mohon ulangi beberapa saat lagi"
        private const val RELOAD_DELAY_MS = 500L

        /** Name of [TransactionDetailRoute.id]. */
        const val ROUTE_ID_KEY = "id"
    }
}
