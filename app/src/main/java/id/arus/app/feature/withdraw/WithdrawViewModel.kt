package id.arus.app.feature.withdraw

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import id.arus.app.core.network.ApiError
import id.arus.app.core.session.SessionStore
import id.arus.app.feature.home.Balance
import id.arus.app.feature.home.DashboardService
import id.arus.app.feature.verification.Submission
import id.arus.app.feature.verification.VerificationService
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What a Saridana page is opened for. */
enum class SaridanaPurpose { OpenAccount, Resume, Apply }

data class SaridanaPage(val url: String, val purpose: SaridanaPurpose)

/** The layer shown over the form (web: the drawers and modals of Withdraw and WithdrawOverview). */
enum class WithdrawStep { Form, Overview, Terms, Pin, Applying }

data class WithdrawUiState(
    /** Skeleton: the balance is loading, or a new Saridana user waits for the open-account page. */
    val loading: Boolean = true,
    val balance: Balance? = null,
    val amount: Long = 0,
    val amountError: String? = null,
    val validating: Boolean = false,
    val reason: String = "",
    val reasonError: String? = null,
    val reasons: List<String> = emptyList(),
    /** A Saridana withdrawal not finished yet: its banner is shown. */
    val activeWithdrawal: WithdrawalStatus? = null,
    /** Inquiry running. */
    val submitting: Boolean = false,
    val step: WithdrawStep = WithdrawStep.Form,
    val inquiry: Inquiry? = null,
    val pin: String = "",
    val pinChecking: Boolean = false,
    val successMessage: String? = null,
    val saridanaPage: SaridanaPage? = null,
    val notice: String? = null,
) {
    /** web: isDisabled, plus a balance that could not be loaded. */
    val disabled: Boolean
        get() = balance == null || balance.withdrawalAccess == false || activeWithdrawal != null
}

/** Tarik Gaji (web: pages/Withdraw, WithdrawOverview, withdrawSaga). */
@HiltViewModel
class WithdrawViewModel @Inject constructor(
    private val withdrawService: WithdrawService,
    private val dashboardService: DashboardService,
    private val verificationService: VerificationService,
    private val sessionStore: SessionStore,
) : ViewModel() {

    private val uiState = MutableStateFlow(WithdrawUiState())
    val state: StateFlow<WithdrawUiState> = uiState.asStateFlow()

    private val closedEvents = Channel<Unit>(Channel.CONFLATED)
    /** Back to Beranda. */
    val closed: Flow<Unit> = closedEvents.receiveAsFlow()

    private val transactionsEvents = Channel<Unit>(Channel.CONFLATED)
    /** To the Transaksi tab. */
    val openTransactions: Flow<Unit> = transactionsEvents.receiveAsFlow()

    private var saridana = false
    private var balanceLoaded = false
    private var awaitingOpenAccount = false
    private var withdrawalStatus: WithdrawalStatus? = null
    /** The last apply answer: a Saridana withdrawal goes on at its redirect_url. */
    private var lastApply: ApplyResult? = null
    /** The PIN sheet was closed while its PIN was being checked. */
    private var pinDismissed = false
    private val firstStatus = CompletableDeferred<WithdrawalStatus?>()

    private var validateJob: Job? = null
    private var typingJob: Job? = null

    init {
        viewModelScope.launch {
            saridana = sessionStore.session.first().paymentGateway == SARIDANA_GATEWAY
            launch { loadBalance() }
            launch { loadReasons() }
            launch { pollStatus() }
            if (saridana) launch { checkSubmission() }
        }
    }

    // ── Form ──

    /** Slider moved (web: onChangeSlider): kept within the balance, validated on release. */
    fun onAmountChange(value: Long) {
        uiState.update { it.copy(amount = clamp(value)) }
    }

    /** web: onAfterChange. */
    fun onAmountChangeFinished() = scheduleValidate(uiState.value.amount)

    /** Typed in the field (web: onTyping): checked 700 ms after the last key. */
    fun onAmountTyped(value: Long?) {
        uiState.update { it.copy(amount = value ?: 0) }
        typingJob?.cancel()
        typingJob = viewModelScope.launch {
            delay(TYPING_DELAY_MS)
            if (value == null || value <= 0) {
                validateJob?.cancel()
                uiState.update { it.copy(amount = 0, amountError = EMPTY_AMOUNT, validating = false) }
            } else {
                val amount = clamp(value)
                uiState.update { it.copy(amount = amount) }
                scheduleValidate(amount)
            }
        }
    }

    fun onReasonChange(text: String) = uiState.update { it.copy(reason = text, reasonError = null) }

    fun onReasonPick(reason: String) = onReasonChange(reason)

    /** "Tarik Dana" on the form: validate-amount, then inquiry (web: handleInquireAmount). */
    fun submit() {
        val current = uiState.value
        if (current.submitting || current.disabled || current.amountError != null) return
        if (current.reason.isBlank()) {
            uiState.update { it.copy(reasonError = EMPTY_REASON) }
            return
        }
        validateJob?.cancel()
        typingJob?.cancel()
        uiState.update { it.copy(submitting = true, validating = false) }
        viewModelScope.launch {
            try {
                withdrawService.validateAmount(current.amount)
                val inquiry = withdrawService.inquiry(current.amount)
                // A new withdrawal: the page of an earlier (maybe rejected) one must not be reused.
                lastApply = null
                uiState.update { it.copy(submitting = false, inquiry = inquiry, step = WithdrawStep.Overview) }
            } catch (e: ApiError) {
                uiState.update { it.copy(submitting = false) }
                if (e.isResumeRequired()) {
                    resume()
                } else {
                    uiState.update { it.copy(amountError = amountErrorText(e.message)) }
                }
            }
        }
    }

    fun onNoticeShown() = uiState.update { it.copy(notice = null) }

    // ── Confirmation, PIN, apply (web: WithdrawOverview) ──

    /** Closing the "Konfirmasi Tarik Gaji" sheet drops the inquiry (web: resetFlow). */
    fun onOverviewDismiss() {
        lastApply = null
        uiState.update { it.copy(step = WithdrawStep.Form, inquiry = null, pin = "", notice = null) }
    }

    /** "Tarik Dana" on the sheet: the terms, or the Saridana page already prepared (web: onWithDraw). */
    fun onWithdrawClick() {
        if (uiState.value.step != WithdrawStep.Overview) return
        val url = lastApply?.redirectUrl
        if (saridana && url != null) {
            uiState.update { it.copy(saridanaPage = SaridanaPage(url, SaridanaPurpose.Apply)) }
            return
        }
        uiState.update { it.copy(step = WithdrawStep.Terms) }
    }

    fun onTermsDismiss() {
        if (uiState.value.step == WithdrawStep.Terms) uiState.update { it.copy(step = WithdrawStep.Overview) }
    }

    /** "Ya" in "Konfirmasi & Persetujuan" (web: handleConfirmOk). */
    fun onTermsConfirm() {
        if (uiState.value.step != WithdrawStep.Terms) return
        if (saridana) applySaridana() else uiState.update { it.copy(step = WithdrawStep.Pin) }
    }

    fun onPinChange(text: String) = uiState.update { it.copy(pin = text.filter(Char::isDigit).take(PIN_LENGTH)) }

    /** While the PIN is checked the sheet may already be gone: the check ends, then back to the sheet. */
    fun onPinDismiss() {
        if (uiState.value.pinChecking) {
            pinDismissed = true
            return
        }
        uiState.update { it.copy(step = WithdrawStep.Overview, pin = "", notice = null) }
    }

    /** web: validatePIN — the backend's apply never checks the PIN, so apply only after pin/check. */
    fun submitPin() {
        val current = uiState.value
        val inquiry = current.inquiry ?: return
        if (current.step != WithdrawStep.Pin || current.pinChecking) return
        if (current.pin.length < PIN_LENGTH) {
            uiState.update { it.copy(notice = SHORT_PIN) }
            return
        }
        pinDismissed = false
        uiState.update { it.copy(pinChecking = true) }
        viewModelScope.launch {
            try {
                withdrawService.checkPin(current.pin)
            } catch (e: ApiError) {
                val wrong = e.status == 403 || e.message.contains("PIN")
                uiState.update { it.copy(pinChecking = false, notice = if (wrong) WRONG_PIN else e.message) }
                leavePinIfDismissed()
                return@launch
            }
            try {
                lastApply = withdrawService.apply(inquiry.transactionId, current.reason)
                uiState.update {
                    it.copy(pinChecking = false, pin = "", step = WithdrawStep.Form, successMessage = successText(inquiry))
                }
            } catch (e: ApiError) {
                uiState.update { it.copy(pinChecking = false, notice = e.message) }
                leavePinIfDismissed()
            }
        }
    }

    private fun leavePinIfDismissed() {
        if (!pinDismissed) return
        pinDismissed = false
        uiState.update { it.copy(step = WithdrawStep.Overview, pin = "", notice = null) }
    }

    /** "Lihat Status Transaksi". */
    fun onSuccessDone() {
        uiState.update { it.copy(successMessage = null) }
        transactionsEvents.trySend(Unit)
    }

    /** Saridana: apply first, then its page takes the confirmation (web: handleConfirmOk). */
    private fun applySaridana() {
        val current = uiState.value
        val inquiry = current.inquiry ?: return
        uiState.update { it.copy(step = WithdrawStep.Applying) }
        viewModelScope.launch {
            try {
                val result = withdrawService.apply(inquiry.transactionId, current.reason)
                lastApply = result
                val url = result.redirectUrl
                if (url != null) {
                    uiState.update {
                        it.copy(step = WithdrawStep.Overview, saridanaPage = SaridanaPage(url, SaridanaPurpose.Apply))
                    }
                } else {
                    uiState.update { it.copy(step = WithdrawStep.Form, successMessage = successText(inquiry)) }
                }
            } catch (e: ApiError) {
                uiState.update { it.copy(step = WithdrawStep.Overview, notice = e.message) }
            }
        }
    }

    private fun successText(inquiry: Inquiry) = if (inquiry.useApproval) WAITING_APPROVAL else RECEIVED

    // ── Saridana ──

    /** "Lanjutkan" on the banner of an unfinished Saridana withdrawal (web: onLanjutkan). */
    fun onContinueActive() {
        viewModelScope.launch { resume() }
    }

    /** How the Saridana page ended (web: the SaridanaIframeModal handlers). Ignored without a page. */
    fun onSaridanaEvent(event: SaridanaEvent) {
        val page = uiState.value.saridanaPage ?: return
        uiState.update { it.copy(saridanaPage = null) }
        when (page.purpose) {
            SaridanaPurpose.OpenAccount -> when (event) {
                // No need-confirmation handler there: the web counts it as success.
                SaridanaEvent.Success, SaridanaEvent.NeedConfirmation -> viewModelScope.launch { awaitActivation() }
                SaridanaEvent.Cancel, SaridanaEvent.Failed -> closedEvents.trySend(Unit)
            }
            SaridanaPurpose.Resume -> when (event) {
                SaridanaEvent.Success, SaridanaEvent.NeedConfirmation -> transactionsEvents.trySend(Unit)
                SaridanaEvent.Cancel, SaridanaEvent.Failed -> viewModelScope.launch { rejectPending() }
            }
            SaridanaPurpose.Apply -> when (event) {
                SaridanaEvent.Success -> {
                    val text = uiState.value.inquiry?.let(::successText) ?: RECEIVED
                    uiState.update { it.copy(step = WithdrawStep.Form, successMessage = text) }
                }
                SaridanaEvent.NeedConfirmation ->
                    uiState.update { it.copy(step = WithdrawStep.Form, successMessage = WAITING_APPROVAL) }
                SaridanaEvent.Failed -> uiState.update { it.copy(notice = PAYMENT_FAILED) }
                SaridanaEvent.Cancel -> Unit // The sheet stays; "Tarik Dana" opens the same page again.
            }
        }
    }

    /** ✕ or Back, confirmed with "Ya, Batalkan". */
    fun onSaridanaClose() = onSaridanaEvent(SaridanaEvent.Cancel)

    /** Continue the Saridana withdrawal going on: its URL, or a fresh one from getUrlconfirmSaridana. */
    private suspend fun resume() {
        var url = lastApply?.redirectUrl ?: withdrawalStatus?.redirectUrl
        if (url == null) {
            val result = try {
                withdrawService.getConfirmUrl(pendingTransactionNo())
            } catch (e: ApiError) {
                uiState.update { it.copy(notice = e.message) }
                return
            }
            if (result.redirectUrl != null) lastApply = result
            url = result.redirectUrl ?: return
        }
        uiState.update { it.copy(saridanaPage = SaridanaPage(url, SaridanaPurpose.Resume)) }
    }

    /** Cancelling the resumed withdrawal (web: rejectWithdrawal); nothing to send without its number. */
    private suspend fun rejectPending() {
        val transactionNo = pendingTransactionNo() ?: return
        try {
            withdrawService.reject(transactionNo)
            lastApply = null
        } catch (e: ApiError) {
            uiState.update { it.copy(notice = e.message) }
        }
    }

    private fun pendingTransactionNo(): String? = lastApply?.transactionNo ?: withdrawalStatus?.transactionNo

    /**
     * Saridana sends the account_activation_status webhook a few seconds after its page closes: the
     * submission is asked again until it arrives (web: fetchSubmissionStatus awaitActivation).
     */
    private suspend fun awaitActivation() {
        var attempt = 0
        while (true) {
            val submission = try {
                verificationService.getSubmission()
            } catch (e: ApiError) {
                return
            }
            if (submission.accountActivationStatus != null) {
                uiState.update { it.copy(notice = ACCOUNT_ACTIVE) }
                return
            }
            if (submission.status != STATUS_REVIEW && submission.status != STATUS_APPROVED) return
            delay(backoff(attempt++))
        }
    }

    // ── Loading ──

    private suspend fun loadBalance() {
        try {
            val balance = dashboardService.getBalance()
            uiState.update { it.copy(balance = balance, amount = calcMaxWithdraw(balance.balance)) }
        } catch (e: ApiError) {
            uiState.update { it.copy(notice = e.message) }
        }
        balanceLoaded = true
        refreshLoading()
    }

    private suspend fun loadReasons() {
        val reasons = try {
            withdrawService.getReasons()
        } catch (e: ApiError) {
            emptyList()
        }
        uiState.update { it.copy(reasons = reasons) }
    }

    /** web: handleFetchUserWithdrawalStatus — asked again while the withdrawal is in progress. */
    private suspend fun pollStatus() {
        var attempt = 0
        while (true) {
            val status = try {
                withdrawService.getStatus()
            } catch (e: ApiError) {
                firstStatus.complete(null)
                return
            }
            withdrawalStatus = status
            firstStatus.complete(status)
            uiState.update {
                it.copy(activeWithdrawal = status.takeIf { s -> saridana && s.status in ACTIVE_STATUSES })
            }
            if (status.status !in POLLING_STATUSES) return
            delay(backoff(attempt++))
        }
    }

    /** Saridana: in review or rejected → Beranda; a new user opens the account first. */
    private suspend fun checkSubmission() {
        val submission = try {
            verificationService.getSubmission()
        } catch (e: ApiError) {
            return
        }
        if (submission.status == STATUS_REVIEW || submission.status == STATUS_REJECTED) {
            closedEvents.send(Unit)
            return
        }
        onSubmissionChecked(submission)
    }

    /** A new Saridana user opens the account before the first withdrawal (web: isSaridanaNewUser). */
    private suspend fun onSubmissionChecked(submission: Submission) {
        if (submission.status != STATUS_APPROVED || submission.accountActivationStatus != null) return
        if (firstStatus.await()?.newUser != true) return
        awaitingOpenAccount = true
        refreshLoading()
        try {
            val url = withdrawService.openAccount()
            uiState.update { it.copy(saridanaPage = SaridanaPage(url, SaridanaPurpose.OpenAccount)) }
        } catch (e: ApiError) {
            uiState.update { it.copy(notice = e.message) }
        }
        awaitingOpenAccount = false
        refreshLoading()
    }

    private fun refreshLoading() {
        uiState.update { it.copy(loading = !balanceLoaded || awaitingOpenAccount) }
    }

    private fun scheduleValidate(amount: Long) {
        validateJob?.cancel()
        validateJob = viewModelScope.launch {
            delay(VALIDATE_DELAY_MS)
            uiState.update { it.copy(validating = true, amountError = null) }
            val error = try {
                withdrawService.validateAmount(amount)
                null
            } catch (e: ApiError) {
                amountErrorText(e.message)
            }
            uiState.update { it.copy(validating = false, amountError = error) }
        }
    }

    private fun clamp(value: Long): Long {
        val max = uiState.value.balance?.balance?.toLong() ?: return value.coerceAtLeast(0)
        return value.coerceIn(0, max)
    }

    companion object {
        const val SARIDANA_GATEWAY = "saridana_api"
        const val EMPTY_AMOUNT = "Nominal penarikan tidak boleh kosong"
        const val EMPTY_REASON = "Alasan tidak boleh kosong"
        const val SHORT_PIN = "PIN harus 6 digit"
        const val WRONG_PIN = "PIN tidak sesuai"
        const val WAITING_APPROVAL = "Permintaanmu sedang menunggu persetujuan. Kami akan segera memprosesnya."
        const val RECEIVED = "Permintaanmu telah kami terima. Proses transfer ke rekening akan dilakukan maksimal 1x24 jam"
        const val PIN_LENGTH = 6
        const val TYPING_DELAY_MS = 700L
        const val VALIDATE_DELAY_MS = 1_200L
        const val PAYMENT_FAILED = "Proses pembayaran gagal. Silakan coba lagi."
        const val ACCOUNT_ACTIVE = "Akun Saridana aktif, silakan lakukan penarikan pertamamu"
        private const val STATUS_APPROVED = "approved"
        private const val STATUS_REVIEW = "review"
        private const val STATUS_REJECTED = "rejected"
        private val ACTIVE_STATUSES = setOf("pending", "requesting")
        private val POLLING_STATUSES = setOf("pending", "requesting", "menunggu persetujuan")

        /** 5 s, 10 s, 20 s ... at most 60 s (web: the sagas' polling). */
        fun backoff(attempt: Int): Long = minOf(5_000L shl minOf(attempt, 4), 60_000L)
    }
}
