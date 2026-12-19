package id.arus.app.feature.notification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.arus.app.core.network.ApiError
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NotificationUiState(
    val items: List<AppNotification> = emptyList(),
    val currentPage: Int = 0,
    val totalPage: Int = 0,
    /** Page being requested, or null when idle. */
    val pendingPage: Int? = 1,
    /** Page whose request failed, or null. */
    val failedPage: Int? = null,
    /** Ids marked as read during this visit, shown read without waiting for the server. */
    val readIds: Set<String> = emptySet(),
) {
    val hasMore: Boolean get() = totalPage > currentPage
    val initialLoading: Boolean get() = pendingPage == 1
    val loadingMore: Boolean get() = pendingPage != null && pendingPage > 1
    val initialError: Boolean get() = failedPage == 1
    val moreError: Boolean get() = failedPage != null && failedPage > 1

    /** [items] with the ones read during this visit marked read. */
    val shownItems: List<AppNotification> by lazy {
        if (readIds.isEmpty()) items else items.map { if (it.id in readIds) it.copy(read = true) else it }
    }
}

/** Notifikasi (web: pages/Notification with useNotifications). */
@HiltViewModel
class NotificationViewModel @Inject constructor(
    private val service: NotificationService,
) : ViewModel() {

    private val uiState = MutableStateFlow(NotificationUiState())
    val state: StateFlow<NotificationUiState> = uiState.asStateFlow()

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

    /**
     * Marks one notification read: the dot goes at once, and the request is not awaited. As on the
     * web, a failure is ignored: the item shows unread again on the next visit.
     */
    fun markAsRead(item: AppNotification) {
        val id = item.id ?: return
        if (item.read || id in uiState.value.readIds) return
        uiState.update { it.copy(readIds = it.readIds + id) }
        viewModelScope.launch {
            try {
                service.markAsRead(id)
            } catch (e: ApiError) {
                // Ignored, see above.
            }
        }
    }

    private fun load(page: Int) {
        job?.cancel()
        uiState.update { it.copy(pendingPage = page, failedPage = null) }
        job = viewModelScope.launch {
            try {
                val result = service.getList(page)
                uiState.update {
                    it.copy(
                        items = if (page == 1) result.items else it.items.appendNew(result.items),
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

/**
 * Adds a next page without the items already shown: a notification that arrives while the list is
 * open pushes the last item of a page onto the next one, and a repeated item would crash the list.
 */
private fun List<AppNotification>.appendNew(more: List<AppNotification>): List<AppNotification> {
    val shown = mapNotNullTo(HashSet()) { it.id }
    return this + more.filter { it.id == null || it.id !in shown }
}
