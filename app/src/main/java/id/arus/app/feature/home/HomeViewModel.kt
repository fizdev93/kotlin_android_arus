package id.arus.app.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.arus.app.core.network.ApiError
import id.arus.app.core.network.truthyOrNull
import id.arus.app.core.push.PushEvents
import id.arus.app.core.push.PushPermissionStore
import id.arus.app.core.push.PushRegistration
import id.arus.app.core.session.SessionStore
import id.arus.app.feature.account.AccountInfo
import id.arus.app.feature.account.AccountService
import id.arus.app.feature.account.KycState
import id.arus.app.feature.account.SARIDANA_GATEWAY
import id.arus.app.feature.auth.AuthService
import id.arus.app.feature.notification.NotificationService
import id.arus.app.feature.verification.Submission
import id.arus.app.feature.verification.VerificationService
import java.io.IOException
import javax.inject.Inject
import kotlin.math.min
import kotlin.math.pow
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The account as the balance card shows it. */
data class Profile(val name: String, val companyName: String, val photoUrl: String?) {
    /** web: getInitials — first letters of the first two words. */
    val initials: String
        get() = name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) }.uppercase()
}

/** The submission message the backend sends as HTML (web: useSubmissionAlert). */
data class SubmissionAlert(val html: String, val kind: Kind) {
    enum class Kind { Success, Error, Info }

    /** Approved and review notices close by themselves after 6 s; a rejection stays. */
    val autoDismiss: Boolean get() = kind != Kind.Error
}

data class HomeUiState(
    val profile: Profile? = null,
    val balance: Balance? = null,
    /** True until the account and the balance have both answered (web: the card skeleton). */
    val cardLoading: Boolean = true,
    val featureLabel: String = "",
    val features: List<Feature> = emptyList(),
    val featuresLoading: Boolean = true,
    val banners: List<Banner> = emptyList(),
    val unreadNotifications: Int = 0,
    val alert: SubmissionAlert? = null,
    val kyc: KycState = KycState.of(null),
    val kycDialogOpen: Boolean = false,
    val refreshing: Boolean = false,
    val loggingOut: Boolean = false,
    /** Ask for the notification permission (Android 13+) once, after the login. */
    val askNotificationPermission: Boolean = false,
    /** One-off message (snackbar); cleared by [HomeViewModel.onNoticeShown]. */
    val notice: String? = null,
)

/** Beranda (web: src/pages/Dashboard). */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val dashboardService: DashboardService,
    private val notificationService: NotificationService,
    private val pushRegistration: PushRegistration,
    private val pushEvents: PushEvents,
    private val permissionStore: PushPermissionStore,
    private val accountService: AccountService,
    private val verificationService: VerificationService,
    private val sessionStore: SessionStore,
    private val authService: AuthService,
) : ViewModel() {

    private val uiState = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = uiState.asStateFlow()

    private val loggedOutEvents = Channel<Unit>(Channel.CONFLATED)
    val loggedOut: Flow<Unit> = loggedOutEvents.receiveAsFlow()

    private val withdrawEvents = Channel<Unit>(Channel.CONFLATED)
    /** The Tarik Gaji tile was tapped by a user who may withdraw. */
    val openWithdraw: Flow<Unit> = withdrawEvents.receiveAsFlow()

    // What the feature list and the alert depend on, kept to rebuild them as answers arrive.
    private var allFeatures: List<Feature> = emptyList()
    private var account: AccountInfo? = null
    private var submission: Submission? = null
    private var newWithdrawalUser = false

    private var loadJob: Job? = null
    private var pollJob: Job? = null
    private var resumedBefore = false

    init {
        load()
        uiState.update { it.copy(askNotificationPermission = !permissionStore.asked()) }
        // web: the Dashboard sends the Firebase token each time it opens.
        viewModelScope.launch { pushRegistration.register() }
        // web: onMessageListener refreshes the badge when a push arrives on screen.
        viewModelScope.launch { pushEvents.messages.collect { loadUnreadCount() } }
    }

    /** The permission request was shown (or is not needed): it is not asked again. */
    fun onNotificationPermissionAsked() {
        permissionStore.markAsked()
        uiState.update { it.copy(askNotificationPermission = false) }
    }

    /** Pull to refresh. */
    fun refresh() {
        if (uiState.value.refreshing) return
        uiState.update { it.copy(refreshing = true) }
        load()
    }

    fun onFeatureClick(feature: Feature) {
        if (feature.state != Feature.State.Active) return
        if (feature.id == Feature.WITHDRAW_ID) {
            if (uiState.value.kyc.canWithdraw) withdrawEvents.trySend(Unit) else uiState.update { it.copy(kycDialogOpen = true) }
            return
        }
        notice(COMING_SOON)
    }

    fun onKycDialogDismiss() = uiState.update { it.copy(kycDialogOpen = false) }

    /** "Lengkapi Sekarang" / "Ulangi Verifikasi": the KYC pages are not in the app yet. */
    fun onKycStart() {
        uiState.update { it.copy(kycDialogOpen = false) }
        notice(COMING_SOON)
    }

    /**
     * Beranda shows again, e.g. back from Notifikasi or Tarik Gaji: the unread count and the balance
     * may have changed. The first time is skipped, as [load] has just asked for them.
     */
    fun onResumed() {
        if (!resumedBefore) {
            resumedBefore = true
            return
        }
        viewModelScope.launch { loadUnreadCount() }
        viewModelScope.launch { loadBalance() }
    }

    fun onAlertDismiss() = uiState.update { it.copy(alert = null) }
    fun onNoticeShown() = uiState.update { it.copy(notice = null) }

    fun logout() {
        if (uiState.value.loggingOut) return
        uiState.update { it.copy(loggingOut = true) }
        viewModelScope.launch {
            authService.logout()
            uiState.update { it.copy(loggingOut = false) }
            loggedOutEvents.send(Unit)
        }
    }

    private fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            coroutineScope {
                // Everything at once, as the web's effects; each part fills in when it answers.
                val balanceLoad = async { loadBalance() }
                launch { loadFeatures() }
                launch { loadBanners() }
                launch { loadUnreadCount() }
                launch { loadSubmission() }
                launch { loadWithdrawalStatus() }
                loadAccount()
                balanceLoad.await()
                uiState.update { it.copy(cardLoading = false) }
            }
            uiState.update { it.copy(refreshing = false) }
        }
    }

    private suspend fun loadAccount() {
        val info = try {
            accountService.getInfo()
        } catch (e: ApiError) {
            null // As the web's AccountGate: the page still opens; the card shows what it has.
        }
        account = info
        if (info != null) {
            rememberAccount(info)
            uiState.update {
                it.copy(
                    profile = Profile(
                        name = info.name.orEmpty(),
                        companyName = info.companyName.orEmpty(),
                        photoUrl = info.profileImage?.takeIf { url -> url.isNotBlank() },
                    ),
                    kyc = KycState.of(info.kyc),
                )
            }
        }
        rebuildFeatures()
    }

    /** The gateway and approval steer the verification next time (web: cookies set from the account). */
    private suspend fun rememberAccount(info: AccountInfo) {
        try {
            info.paymentGateway?.takeIf { it.isNotBlank() }?.let { sessionStore.setPaymentGateway(it) }
            info.clientApproval.truthyOrNull()?.let { sessionStore.setClientApproval(it) }
        } catch (e: IOException) {
            // Only a cache of the account; it is read again on the next load.
        }
    }

    private suspend fun loadBalance() {
        val balance = try {
            dashboardService.getBalance()
        } catch (e: ApiError) {
            return
        }
        uiState.update { it.copy(balance = balance) }
    }

    private suspend fun loadFeatures() {
        val menu = try {
            dashboardService.getFeatures()
        } catch (e: ApiError) {
            null
        }
        allFeatures = menu?.features.orEmpty()
        uiState.update { it.copy(featureLabel = menu?.label.orEmpty(), featuresLoading = false) }
        rebuildFeatures()
    }

    private suspend fun loadBanners() {
        val banners = try {
            dashboardService.getBanners()
        } catch (e: ApiError) {
            return
        }
        uiState.update { it.copy(banners = banners) }
    }

    private suspend fun loadUnreadCount() {
        val count = try {
            notificationService.getUnreadCount()
        } catch (e: ApiError) {
            return // The badge stays hidden.
        }
        uiState.update { it.copy(unreadNotifications = count) }
    }

    private suspend fun loadWithdrawalStatus() {
        newWithdrawalUser = try {
            dashboardService.isNewWithdrawalUser()
        } catch (e: ApiError) {
            false
        }
        rebuildAlert()
    }

    private suspend fun loadSubmission() {
        pollJob?.cancel()
        val result = try {
            verificationService.getSubmission()
        } catch (e: ApiError) {
            return
        }
        applySubmission(result)
        if (result.status == STATUS_REVIEW) pollJob = viewModelScope.launch { pollSubmission() }
    }

    /** web: verificationSaga — read again while in review, waiting 5 s, 10 s, … up to 60 s. */
    private suspend fun pollSubmission() {
        var attempt = 0
        while (true) {
            delay(min(5_000.0 * 2.0.pow(attempt), 60_000.0).toLong())
            attempt++
            val result = try {
                verificationService.getSubmission()
            } catch (e: ApiError) {
                return
            }
            applySubmission(result)
            if (result.status != STATUS_REVIEW) return
        }
    }

    private fun applySubmission(result: Submission) {
        val changed = submission != result
        submission = result
        rebuildFeatures()
        if (changed) rebuildAlert()
    }

    /** web: visibleFeatures. */
    private fun rebuildFeatures() {
        val personalEwa = account?.isPersonalEwa.truthyOrNull() == true
        val features = allFeatures
            .filter { it.state != Feature.State.Hidden }
            .filter { personalEwa || it.id != Feature.EWA_BILLS_ID }
            .map { if (it.id == Feature.WITHDRAW_ID && isWithdrawLocked()) it.copy(state = Feature.State.Inactive) else it }
        uiState.update { it.copy(features = features) }
    }

    /** Saridana users can only withdraw once their application is approved (web: isWithdrawDisabled). */
    private fun isWithdrawLocked(): Boolean =
        account?.paymentGateway == SARIDANA_GATEWAY && submission?.status != STATUS_APPROVED

    /** web: useSubmissionAlert with the statuses approved, rejected and review. */
    private fun rebuildAlert() {
        val current = submission ?: return
        val html = current.alertHtml ?: return
        val kind = when (current.status) {
            STATUS_APPROVED -> SubmissionAlert.Kind.Success
            STATUS_REJECTED -> SubmissionAlert.Kind.Error
            STATUS_REVIEW -> SubmissionAlert.Kind.Info
            else -> return
        }
        // An approval is only told to a user who has not withdrawn yet.
        if (current.status == STATUS_APPROVED && !newWithdrawalUser) return
        uiState.update { it.copy(alert = SubmissionAlert(html, kind)) }
    }

    private fun notice(message: String) = uiState.update { it.copy(notice = message) }

    companion object {
        const val COMING_SOON = "Fitur ini segera hadir di aplikasi"
        const val STATUS_APPROVED = "approved"
        const val STATUS_REJECTED = "rejected"
        const val STATUS_REVIEW = "review"
    }
}
