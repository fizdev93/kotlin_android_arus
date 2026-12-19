package id.arus.app.feature.withdraw

import id.arus.app.core.session.SessionStore
import id.arus.app.feature.auth.FakeDataStore
import id.arus.app.feature.home.DashboardService
import id.arus.app.feature.home.FakeDashboardApi
import id.arus.app.feature.verification.FakeVerificationApi
import id.arus.app.feature.verification.SubmissionStatusApiBody
import id.arus.app.feature.verification.VerificationService
import id.arus.app.feature.withdraw.FakeWithdrawApi.Companion.httpError
import id.arus.app.feature.withdraw.FakeWithdrawApi.Companion.ok
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class WithdrawViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val api = FakeWithdrawApi()
    private val dashboardApi = FakeDashboardApi()
    private val verificationApi = FakeVerificationApi()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(gateway: String? = null): WithdrawViewModel {
        val sessionStore = SessionStore(FakeDataStore())
        runBlocking { sessionStore.onLoggedIn("0812", isVerified = true, paymentGateway = gateway) }
        return WithdrawViewModel(
            WithdrawService(api),
            DashboardService(dashboardApi),
            VerificationService(verificationApi),
            sessionStore,
        )
    }

    private fun balance(amount: Long = 1_500_000, access: Boolean? = null, alert: String? = null) {
        dashboardApi.balance = {
            Response.success(
                buildJsonObject {
                    putJsonObject("payload") {
                        put("balance", amount)
                        put("total_days", 30)
                        put("total_dtd", 12)
                        put("cycle_start", "25")
                        put("cycle_date", "Desember")
                        if (access != null) put("withdrawal_access", access)
                        if (alert != null) put("alert", alert)
                    }
                },
            )
        }
    }

    private fun status(status: String, newUser: Boolean = false, redirectUrl: String? = null, transactionNo: String? = null) {
        api.status = {
            ok {
                putJsonObject("payload") {
                    put("user_baru", newUser)
                    put("status", status)
                    if (redirectUrl != null) put("redirect_url", redirectUrl)
                    if (transactionNo != null) put("transaction_no", transactionNo)
                }
            }
        }
    }

    /** A pending withdrawal on the first ask only, so the status polling ends (runTest runs every delay). */
    private fun pendingOnce(redirectUrl: String? = null, transactionNo: String? = null) {
        status("pending", redirectUrl = redirectUrl, transactionNo = transactionNo)
        val pending = api.status
        var calls = 0
        api.status = { if (calls++ == 0) pending() else ok { putJsonObject("payload") { put("status", "success") } } }
    }

    private fun submission(status: String, activation: String? = null) {
        verificationApi.submissionStatus = {
            Response.success(
                SubmissionStatusApiBody(
                    payload = buildJsonObject {
                        put("status", status)
                        if (activation != null) put("account_activation_status", activation)
                    },
                ),
            )
        }
    }

    // ── Task 3: loading and the form ──

    @Test
    fun `the default amount is the max withdraw`() = runTest(dispatcher) {
        val vm = viewModel()
        assertTrue(vm.state.value.loading)
        advanceUntilIdle()

        val state = vm.state.value
        assertFalse(state.loading)
        assertEquals(500_000L, state.amount)
        assertEquals(1_500_000.0, state.balance!!.balance, 0.0)
        assertFalse(state.disabled)
    }

    @Test
    fun `a failed balance shows the error and disables the form`() = runTest(dispatcher) {
        dashboardApi.balance = { Response.error(500, "".toResponseBody(null)) }
        val vm = viewModel()
        advanceUntilIdle()

        assertFalse(vm.state.value.loading)
        assertEquals("Gagal memuat saldo", vm.state.value.notice)
        assertTrue(vm.state.value.disabled)
    }

    @Test
    fun `withdrawal access false disables the form`() = runTest(dispatcher) {
        balance(access = false)
        val vm = viewModel()
        advanceUntilIdle()

        assertTrue(vm.state.value.disabled)
        vm.onReasonChange("Kesehatan")
        vm.submit()
        advanceUntilIdle()
        assertTrue(api.inquired.isEmpty())
    }

    @Test
    fun `the alert is shown`() = runTest(dispatcher) {
        balance(alert = "Penarikan ditutup sementara")
        val vm = viewModel()
        advanceUntilIdle()

        assertEquals("Penarikan ditutup sementara", vm.state.value.balance?.alert)
    }

    @Test
    fun `reasons fill the chips`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(listOf("Biaya sekolah", "Kesehatan"), vm.state.value.reasons)
    }

    @Test
    fun `failed reasons leave no chips`() = runTest(dispatcher) {
        api.reasons = { httpError(500) }
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), vm.state.value.reasons)
        assertNull(vm.state.value.notice)
    }

    @Test
    fun `sliding then releasing validates after 1200 ms`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()

        vm.onAmountChange(700_000)
        vm.onAmountChange(800_000)
        assertEquals(800_000L, vm.state.value.amount)
        vm.onAmountChangeFinished()
        advanceTimeBy(1_199)
        assertTrue(api.validated.isEmpty())
        advanceTimeBy(2)
        runCurrent()
        assertEquals(listOf(800_000L), api.validated)
    }

    @Test
    fun `a newer validation replaces the pending one`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()

        vm.onAmountChange(700_000)
        vm.onAmountChangeFinished()
        advanceTimeBy(600)
        vm.onAmountChange(900_000)
        vm.onAmountChangeFinished()
        advanceUntilIdle()
        assertEquals(listOf(900_000L), api.validated)
    }

    @Test
    fun `typing waits 700 then 1200 ms`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()

        vm.onAmountTyped(600_000)
        assertEquals(600_000L, vm.state.value.amount)
        advanceTimeBy(1_800)
        assertTrue(api.validated.isEmpty())
        advanceTimeBy(101)
        runCurrent()
        assertEquals(listOf(600_000L), api.validated)
    }

    @Test
    fun `typing above the balance is cut to the balance`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()

        vm.onAmountTyped(9_000_000)
        advanceUntilIdle()
        assertEquals(1_500_000L, vm.state.value.amount)
        assertEquals(listOf(1_500_000L), api.validated)
    }

    @Test
    fun `typing nothing says the amount is empty`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()

        vm.onAmountTyped(null)
        advanceUntilIdle()
        assertEquals(0L, vm.state.value.amount)
        assertEquals("Nominal penarikan tidak boleh kosong", vm.state.value.amountError)
        assertTrue(api.validated.isEmpty())
    }

    @Test
    fun `a minimum error is shown in indonesian`() = runTest(dispatcher) {
        api.validate = { ok { put("error_code", "20N1"); put("error_message", "Amount must be more than 500000") } }
        val vm = viewModel()
        advanceUntilIdle()

        vm.onAmountChange(100_000)
        vm.onAmountChangeFinished()
        advanceUntilIdle()
        assertEquals("Minimum penarikan sebesar Rp 500.000", vm.state.value.amountError)
    }

    @Test
    fun `picking a chip fills the reason`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.onReasonPick("Kesehatan")
        assertEquals("Kesehatan", vm.state.value.reason)
    }

    @Test
    fun `submit without a reason asks for it`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.submit()
        advanceUntilIdle()
        assertEquals("Alasan tidak boleh kosong", vm.state.value.reasonError)
        assertTrue(api.inquired.isEmpty())

        vm.onReasonChange("Biaya")
        assertNull(vm.state.value.reasonError)
    }

    @Test
    fun `submit opens the overview`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.onReasonChange("Kesehatan")
        vm.submit()
        assertTrue(vm.state.value.submitting)
        advanceUntilIdle()

        assertEquals(listOf(500_000L), api.validated)
        assertEquals(listOf(500_000L), api.inquired)
        assertEquals(WithdrawStep.Overview, vm.state.value.step)
        assertEquals("INQ-1", vm.state.value.inquiry?.transactionId)
        assertFalse(vm.state.value.submitting)
    }

    @Test
    fun `a second submit while busy sends nothing`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.onReasonChange("Kesehatan")
        vm.submit()
        vm.submit()
        advanceUntilIdle()
        assertEquals(1, api.inquired.size)
    }

    @Test
    fun `an inquiry error shows under the slider`() = runTest(dispatcher) {
        api.inquiry = { ok { put("error_code", "20N3"); put("error_message", "Saldo tidak cukup") } }
        val vm = viewModel()
        advanceUntilIdle()
        vm.onReasonChange("Kesehatan")
        vm.submit()
        advanceUntilIdle()

        assertEquals("Saldo tidak cukup", vm.state.value.amountError)
        assertEquals(WithdrawStep.Form, vm.state.value.step)
    }

    @Test
    fun `a kyc refusal shows the backend message`() = runTest(dispatcher) {
        api.inquiry = { httpError(403, """{"error_code":"KYC_REQUIRED","error_message":"Verifikasi identitas dulu"}""") }
        val vm = viewModel()
        advanceUntilIdle()
        vm.onReasonChange("Kesehatan")
        vm.submit()
        advanceUntilIdle()
        assertEquals("Verifikasi identitas dulu", vm.state.value.amountError)
    }

    @Test
    fun `the status is polled while pending`() = runTest(dispatcher) {
        status("pending")
        viewModel()
        runCurrent()
        assertEquals(1, api.statusCalls)
        advanceTimeBy(5_001)
        assertEquals(2, api.statusCalls)
        advanceTimeBy(9_000)
        assertEquals(2, api.statusCalls)
        status("success")
        advanceTimeBy(1_001)
        assertEquals(3, api.statusCalls)
        advanceTimeBy(120_000)
        assertEquals(3, api.statusCalls)
    }

    @Test
    fun `saridana in review goes back home`() = runTest(dispatcher) {
        submission("review")
        val vm = viewModel(SARIDANA)
        val closed = async { vm.closed.first() }
        advanceTimeBy(1)
        runCurrent()
        assertTrue(closed.isCompleted)
    }

    @Test
    fun `a review status of another gateway stays`() = runTest(dispatcher) {
        submission("review")
        val vm = viewModel()
        val closed = async { vm.closed.first() }
        advanceTimeBy(1)
        runCurrent()
        assertFalse(closed.isCompleted)
        closed.cancel()
    }

    // ── Task 4: confirmation, PIN, apply ──

    private fun fillAndSubmit(vm: WithdrawViewModel) {
        vm.onReasonChange("Kesehatan")
        vm.submit()
    }

    private suspend fun kotlinx.coroutines.test.TestScope.atOverview(gateway: String? = null): WithdrawViewModel {
        val vm = viewModel(gateway)
        advanceUntilIdle()
        fillAndSubmit(vm)
        advanceUntilIdle()
        assertEquals(WithdrawStep.Overview, vm.state.value.step)
        return vm
    }

    private suspend fun kotlinx.coroutines.test.TestScope.atPin(): WithdrawViewModel {
        val vm = atOverview()
        vm.onWithdrawClick()
        vm.onTermsConfirm()
        assertEquals(WithdrawStep.Pin, vm.state.value.step)
        return vm
    }

    @Test
    fun `withdraw opens the terms`() = runTest(dispatcher) {
        val vm = atOverview()
        vm.onWithdrawClick()
        assertEquals(WithdrawStep.Terms, vm.state.value.step)
        vm.onTermsDismiss()
        assertEquals(WithdrawStep.Overview, vm.state.value.step)
    }

    @Test
    fun `closing the overview returns to the form`() = runTest(dispatcher) {
        val vm = atOverview()
        vm.onOverviewDismiss()
        assertEquals(WithdrawStep.Form, vm.state.value.step)
        assertNull(vm.state.value.inquiry)
    }

    @Test
    fun `confirming the terms asks for the pin`() = runTest(dispatcher) {
        val vm = atPin()
        assertTrue(api.applied.isEmpty())
        vm.onPinChange("12a34567")
        assertEquals("123456", vm.state.value.pin)
        vm.onPinDismiss()
        assertEquals(WithdrawStep.Overview, vm.state.value.step)
        assertEquals("", vm.state.value.pin)
    }

    @Test
    fun `a short pin is refused without a request`() = runTest(dispatcher) {
        val vm = atPin()
        vm.onPinChange("123")
        vm.submitPin()
        advanceUntilIdle()
        assertEquals("PIN harus 6 digit", vm.state.value.notice)
        assertTrue(api.pins.isEmpty())
    }

    @Test
    fun `a wrong pin says it does not match`() = runTest(dispatcher) {
        api.pinCheck = { httpError(403, """{"error_message":"Forbidden"}""") }
        val vm = atPin()
        vm.onPinChange("111111")
        vm.submitPin()
        advanceUntilIdle()
        assertEquals("PIN tidak sesuai", vm.state.value.notice)
        assertTrue(api.applied.isEmpty())
        assertEquals(WithdrawStep.Pin, vm.state.value.step)
    }

    @Test
    fun `closing the pin sheet after a wrong pin clears the message`() = runTest(dispatcher) {
        api.pinCheck = { httpError(403) }
        val vm = atPin()
        vm.onPinChange("111111")
        vm.submitPin()
        advanceUntilIdle()
        vm.onPinDismiss()
        assertEquals(WithdrawStep.Overview, vm.state.value.step)
        assertNull(vm.state.value.notice)
    }

    @Test
    fun `a pin sheet closed during a wrong pin check clears the message`() = runTest(dispatcher) {
        api.pinCheck = { httpError(403) }
        val vm = atPin()
        vm.onPinChange("111111")
        vm.submitPin()
        vm.onPinDismiss()
        advanceUntilIdle()
        assertEquals(WithdrawStep.Overview, vm.state.value.step)
        assertNull(vm.state.value.notice)
    }

    @Test
    fun `closing the confirmation sheet clears its message`() = runTest(dispatcher) {
        api.pinCheck = { httpError(403) }
        val vm = atPin()
        vm.onPinChange("111111")
        vm.submitPin()
        advanceUntilIdle()
        vm.onOverviewDismiss()
        assertEquals(WithdrawStep.Form, vm.state.value.step)
        assertNull(vm.state.value.notice)
    }

    @Test
    fun `another pin error shows its message`() = runTest(dispatcher) {
        api.pinCheck = { httpError(500, """{"error_message":"Server sibuk"}""") }
        val vm = atPin()
        vm.onPinChange("111111")
        vm.submitPin()
        advanceUntilIdle()
        assertEquals("Server sibuk", vm.state.value.notice)
    }

    @Test
    fun `apply is sent only after the pin is checked`() = runTest(dispatcher) {
        val vm = atPin()
        vm.onPinChange("123456")
        vm.submitPin()
        assertTrue(vm.state.value.pinChecking)
        advanceUntilIdle()
        assertEquals(listOf("123456"), api.pins)
        assertEquals(listOf(ApplyBody("INQ-1", "Kesehatan")), api.applied)
    }

    @Test
    fun `apply is sent once`() = runTest(dispatcher) {
        val vm = atPin()
        vm.onPinChange("123456")
        vm.submitPin()
        vm.submitPin()
        advanceUntilIdle()
        assertEquals(1, api.pins.size)
        assertEquals(1, api.applied.size)
    }

    @Test
    fun `an apply error keeps the pin sheet`() = runTest(dispatcher) {
        api.apply = { ok { put("error_code", "400"); put("error_message", "Limit habis") } }
        val vm = atPin()
        vm.onPinChange("123456")
        vm.submitPin()
        advanceUntilIdle()
        assertEquals("Limit habis", vm.state.value.notice)
        assertEquals(WithdrawStep.Pin, vm.state.value.step)
        assertNull(vm.state.value.successMessage)
    }

    @Test
    fun `success says it waits for approval when use approval`() = runTest(dispatcher) {
        api.inquiry = { ok { put("payload", FakeWithdrawApi.inquiryPayload(useApproval = true)) } }
        val vm = atPin()
        vm.onPinChange("123456")
        vm.submitPin()
        advanceUntilIdle()
        assertEquals(WITH_APPROVAL, vm.state.value.successMessage)
        assertEquals(WithdrawStep.Form, vm.state.value.step)
    }

    @Test
    fun `success says 1x24 jam otherwise`() = runTest(dispatcher) {
        val vm = atPin()
        vm.onPinChange("123456")
        vm.submitPin()
        advanceUntilIdle()
        assertEquals(RECEIVED, vm.state.value.successMessage)
    }

    @Test
    fun `done opens the transactions`() = runTest(dispatcher) {
        val vm = atPin()
        vm.onPinChange("123456")
        vm.submitPin()
        advanceUntilIdle()
        val opened = async { vm.openTransactions.first() }
        vm.onSuccessDone()
        runCurrent()
        assertTrue(opened.isCompleted)
        assertNull(vm.state.value.successMessage)
    }

    // ── Task 5: Saridana ──

    private fun saridanaApplyUrl() {
        api.apply = { ok { put("error_code", "201"); put("redirect_url", "https://saridana.example/pay"); put("transaction_no", "T1") } }
    }

    private suspend fun kotlinx.coroutines.test.TestScope.atApplyPage(): WithdrawViewModel {
        saridanaApplyUrl()
        val vm = atOverview(SARIDANA)
        vm.onWithdrawClick()
        vm.onTermsConfirm()
        advanceUntilIdle()
        assertEquals(SaridanaPage("https://saridana.example/pay", SaridanaPurpose.Apply), vm.state.value.saridanaPage)
        return vm
    }

    @Test
    fun `a new saridana user gets the open account page`() = runTest(dispatcher) {
        submission("approved")
        status("success", newUser = true)
        val vm = viewModel(SARIDANA)
        advanceUntilIdle()

        assertEquals(SaridanaPage("https://saridana.example/open", SaridanaPurpose.OpenAccount), vm.state.value.saridanaPage)
        assertFalse(vm.state.value.loading)
    }

    @Test
    fun `an activated or old saridana user does not open an account`() = runTest(dispatcher) {
        submission("approved", activation = "active")
        status("success", newUser = true)
        val vm = viewModel(SARIDANA)
        advanceUntilIdle()
        assertNull(vm.state.value.saridanaPage)
        assertEquals(0, api.openAccountCalls)
    }

    @Test
    fun `a failed open account shows the error and the form`() = runTest(dispatcher) {
        submission("approved")
        status("success", newUser = true)
        api.openAccount = { httpError(500) }
        val vm = viewModel(SARIDANA)
        advanceUntilIdle()
        assertEquals("Gagal membuka akun Saridana", vm.state.value.notice)
        assertFalse(vm.state.value.loading)
        assertNull(vm.state.value.saridanaPage)
    }

    @Test
    fun `open account success waits for activation then says it is active`() = runTest(dispatcher) {
        submission("approved")
        status("success", newUser = true)
        val vm = viewModel(SARIDANA)
        advanceUntilIdle()

        vm.onSaridanaEvent(SaridanaEvent.Success)
        assertNull(vm.state.value.saridanaPage)
        runCurrent()
        assertNull(vm.state.value.notice)
        submission("approved", activation = "active")
        advanceTimeBy(5_001)
        assertEquals("Akun Saridana aktif, silakan lakukan penarikan pertamamu", vm.state.value.notice)
    }

    @Test
    fun `open account cancel goes back home`() = runTest(dispatcher) {
        submission("approved")
        status("success", newUser = true)
        val vm = viewModel(SARIDANA)
        advanceUntilIdle()
        val closed = async { vm.closed.first() }
        vm.onSaridanaClose()
        runCurrent()
        assertTrue(closed.isCompleted)
    }

    @Test
    fun `an active withdrawal shows the banner and disables the form`() = runTest(dispatcher) {
        pendingOnce(redirectUrl = "https://s/r", transactionNo = "T9")
        val vm = viewModel(SARIDANA)
        runCurrent()
        assertEquals("https://s/r", vm.state.value.activeWithdrawal?.redirectUrl)
        assertTrue(vm.state.value.disabled)
    }

    @Test
    fun `a pending withdrawal of another gateway shows no banner`() = runTest(dispatcher) {
        pendingOnce(redirectUrl = "https://s/r")
        val vm = viewModel()
        runCurrent()
        assertNull(vm.state.value.activeWithdrawal)
    }

    @Test
    fun `continue opens the status url`() = runTest(dispatcher) {
        pendingOnce(redirectUrl = "https://s/r", transactionNo = "T9")
        val vm = viewModel(SARIDANA)
        runCurrent()
        vm.onContinueActive()
        runCurrent()
        assertEquals(SaridanaPage("https://s/r", SaridanaPurpose.Resume), vm.state.value.saridanaPage)
        assertTrue(api.confirmUrlAsked.isEmpty())
    }

    @Test
    fun `continue without a url asks for the confirm url`() = runTest(dispatcher) {
        pendingOnce(transactionNo = "T9")
        val vm = viewModel(SARIDANA)
        runCurrent()
        vm.onContinueActive()
        runCurrent()
        assertEquals(listOf<String?>("T9"), api.confirmUrlAsked)
        assertEquals(SaridanaPage("https://saridana.example/confirm", SaridanaPurpose.Resume), vm.state.value.saridanaPage)
    }

    @Test
    fun `resume required opens the resume page`() = runTest(dispatcher) {
        api.inquiry = { httpError(400, """{"error_code":"20RESUME"}""") }
        val vm = viewModel(SARIDANA)
        advanceUntilIdle()
        vm.onReasonChange("Kesehatan")
        vm.submit()
        advanceUntilIdle()
        assertEquals(SaridanaPurpose.Resume, vm.state.value.saridanaPage?.purpose)
        assertNull(vm.state.value.amountError)
    }

    @Test
    fun `resume cancel rejects the transaction`() = runTest(dispatcher) {
        pendingOnce(redirectUrl = "https://s/r", transactionNo = "T9")
        val vm = viewModel(SARIDANA)
        runCurrent()
        vm.onContinueActive()
        runCurrent()
        vm.onSaridanaClose()
        runCurrent()
        assertNull(vm.state.value.saridanaPage)
        assertEquals(listOf("T9"), api.rejected)
    }

    @Test
    fun `a failed reject is told`() = runTest(dispatcher) {
        pendingOnce(redirectUrl = "https://s/r", transactionNo = "T9")
        api.reject = { httpError(500) }
        val vm = viewModel(SARIDANA)
        runCurrent()
        vm.onContinueActive()
        runCurrent()
        vm.onSaridanaEvent(SaridanaEvent.Failed)
        runCurrent()
        assertEquals("Gagal membatalkan pengajuan", vm.state.value.notice)
    }

    @Test
    fun `resume success opens the transactions`() = runTest(dispatcher) {
        pendingOnce(redirectUrl = "https://s/r", transactionNo = "T9")
        val vm = viewModel(SARIDANA)
        runCurrent()
        vm.onContinueActive()
        runCurrent()
        val opened = async { vm.openTransactions.first() }
        vm.onSaridanaEvent(SaridanaEvent.Success)
        runCurrent()
        assertTrue(opened.isCompleted)
        assertTrue(api.rejected.isEmpty())
    }

    @Test
    fun `saridana apply opens the apply page`() = runTest(dispatcher) {
        saridanaApplyUrl()
        val vm = atOverview(SARIDANA)
        vm.onWithdrawClick()
        vm.onTermsConfirm()
        assertEquals(WithdrawStep.Applying, vm.state.value.step)
        advanceUntilIdle()
        assertEquals(WithdrawStep.Overview, vm.state.value.step)
        assertEquals(SaridanaPage("https://saridana.example/pay", SaridanaPurpose.Apply), vm.state.value.saridanaPage)
        assertTrue(api.pins.isEmpty())
    }

    @Test
    fun `reopening the saridana page does not apply again`() = runTest(dispatcher) {
        val vm = atApplyPage()
        vm.onSaridanaEvent(SaridanaEvent.Cancel)
        assertNull(vm.state.value.saridanaPage)
        assertEquals(WithdrawStep.Overview, vm.state.value.step)
        vm.onWithdrawClick()
        advanceUntilIdle()
        assertEquals(SaridanaPurpose.Apply, vm.state.value.saridanaPage?.purpose)
        assertEquals(1, api.applied.size)
    }

    @Test
    fun `saridana apply without a url succeeds at once`() = runTest(dispatcher) {
        val vm = atOverview(SARIDANA)
        vm.onWithdrawClick()
        vm.onTermsConfirm()
        advanceUntilIdle()
        assertNull(vm.state.value.saridanaPage)
        assertEquals(RECEIVED, vm.state.value.successMessage)
    }

    @Test
    fun `a failed saridana apply returns to the overview`() = runTest(dispatcher) {
        api.apply = { ok { put("error_code", "400"); put("error_message", "Limit habis") } }
        val vm = atOverview(SARIDANA)
        vm.onWithdrawClick()
        vm.onTermsConfirm()
        advanceUntilIdle()
        assertEquals("Limit habis", vm.state.value.notice)
        assertEquals(WithdrawStep.Overview, vm.state.value.step)
    }

    @Test
    fun `apply page success shows success`() = runTest(dispatcher) {
        val vm = atApplyPage()
        vm.onSaridanaEvent(SaridanaEvent.Success)
        assertNull(vm.state.value.saridanaPage)
        assertEquals(RECEIVED, vm.state.value.successMessage)
        assertEquals(WithdrawStep.Form, vm.state.value.step)
    }

    @Test
    fun `need confirmation shows the approval text`() = runTest(dispatcher) {
        val vm = atApplyPage()
        vm.onSaridanaEvent(SaridanaEvent.NeedConfirmation)
        assertEquals(WITH_APPROVAL, vm.state.value.successMessage)
    }

    @Test
    fun `failed says the payment failed`() = runTest(dispatcher) {
        val vm = atApplyPage()
        vm.onSaridanaEvent(SaridanaEvent.Failed)
        assertNull(vm.state.value.saridanaPage)
        assertEquals("Proses pembayaran gagal. Silakan coba lagi.", vm.state.value.notice)
        assertNull(vm.state.value.successMessage)
    }

    @Test
    fun `an event without a page is ignored`() = runTest(dispatcher) {
        val vm = viewModel(SARIDANA)
        advanceUntilIdle()
        val closed = async { vm.closed.first() }
        vm.onSaridanaEvent(SaridanaEvent.Cancel)
        vm.onSaridanaEvent(SaridanaEvent.Success)
        runCurrent()
        assertFalse(closed.isCompleted)
        assertNull(vm.state.value.successMessage)
        assertNull(vm.state.value.notice)
        closed.cancel()
    }

    // ── Final review fixes ──

    @Test
    fun `a new inquiry does not reuse a rejected saridana page`() = runTest(dispatcher) {
        api.inquiry = { httpError(400, """{"error_code":"20RESUME"}""") }
        api.confirmUrl = { ok { put("redirect_url", "https://saridana.example/old"); put("transaction_no", "T5") } }
        val vm = viewModel(SARIDANA)
        advanceUntilIdle()
        vm.onReasonChange("Kesehatan")
        vm.submit()
        advanceUntilIdle()
        assertEquals("https://saridana.example/old", vm.state.value.saridanaPage?.url)
        vm.onSaridanaClose()
        advanceUntilIdle()
        assertEquals(listOf("T5"), api.rejected)

        api.inquiry = { ok { put("payload", FakeWithdrawApi.inquiryPayload()) } }
        saridanaApplyUrl()
        vm.submit()
        advanceUntilIdle()
        vm.onWithdrawClick()
        assertEquals(WithdrawStep.Terms, vm.state.value.step)
        vm.onTermsConfirm()
        advanceUntilIdle()
        assertEquals(1, api.applied.size)
        assertEquals("https://saridana.example/pay", vm.state.value.saridanaPage?.url)
    }

    @Test
    fun `dismissing the pin sheet while checking returns to the overview after a wrong pin`() = runTest(dispatcher) {
        api.pinCheck = { httpError(403) }
        val vm = atPin()
        vm.onPinChange("111111")
        vm.submitPin()
        vm.onPinDismiss()
        advanceUntilIdle()
        assertEquals(WithdrawStep.Overview, vm.state.value.step)
        assertEquals("", vm.state.value.pin)
        assertTrue(api.applied.isEmpty())
    }

    @Test
    fun `dismissing the pin sheet while checking still finishes a good pin`() = runTest(dispatcher) {
        val vm = atPin()
        vm.onPinChange("123456")
        vm.submitPin()
        vm.onPinDismiss()
        advanceUntilIdle()
        assertEquals(1, api.applied.size)
        assertEquals(RECEIVED, vm.state.value.successMessage)
    }

    private companion object {
        const val SARIDANA = "saridana_api"
        const val WITH_APPROVAL = "Permintaanmu sedang menunggu persetujuan. Kami akan segera memprosesnya."
        const val RECEIVED = "Permintaanmu telah kami terima. Proses transfer ke rekening akan dilakukan maksimal 1x24 jam"
    }
}
