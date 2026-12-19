package id.arus.app.feature.home

import id.arus.app.core.network.cookie.InMemoryCookieStore
import id.arus.app.core.network.cookie.PersistentCookieJar
import id.arus.app.core.push.FakePushTokenSource
import id.arus.app.core.push.InMemoryPushPermissionStore
import id.arus.app.core.push.PushEvents
import id.arus.app.core.push.PushMessage
import id.arus.app.core.push.PushRegistration
import id.arus.app.core.session.SessionStore
import id.arus.app.feature.account.AccountApiBody
import id.arus.app.feature.account.AccountInfo
import id.arus.app.feature.account.AccountService
import id.arus.app.feature.account.KycInfo
import id.arus.app.feature.auth.AuthService
import id.arus.app.feature.auth.FakeAccountApi
import id.arus.app.feature.auth.FakeAuthApi
import id.arus.app.feature.auth.FakeDataStore
import id.arus.app.feature.notification.FakeNotificationApi
import id.arus.app.feature.notification.NotificationListApiBody
import id.arus.app.feature.notification.NotificationService
import id.arus.app.feature.verification.FakeVerificationApi
import id.arus.app.feature.verification.SubmissionStatusApiBody
import id.arus.app.feature.verification.VerificationService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response

/** DashboardApi whose answers each test sets. */
class FakeDashboardApi : DashboardApi {
    var balance: () -> Response<JsonObject> = {
        Response.success(
            buildJsonObject {
                put("error_code", "200")
                put(
                    "payload",
                    buildJsonObject {
                        put("balance", 1_500_000)
                        put("total_days", 30)
                        put("total_dtd", 12)
                        put("cycle_start", "25")
                        put("cycle_date", "Desember")
                    },
                )
            },
        )
    }
    var features: () -> Response<FeatureListApiBody> = {
        Response.success(
            FeatureListApiBody(
                payload = FeatureListPayload(
                    label = "Layanan",
                    features = listOf(
                        FeatureApiItem(id = Feature.WITHDRAW_ID, label = "Tarik Gaji", icon = "https://x/w.png", state = "active"),
                        FeatureApiItem(id = Feature.EWA_BILLS_ID, label = "Tagihan", icon = "https://x/b.png", state = "active"),
                        FeatureApiItem(id = "hidden-one", label = "Rahasia", icon = "https://x/h.png", state = "hidden"),
                        FeatureApiItem(id = Feature.GROCERY_ID, label = "Belanja", icon = "https://x/g.png", state = "inactive"),
                    ),
                ),
            ),
        )
    }
    var banners: () -> Response<BannerListApiBody> = {
        Response.success(BannerListApiBody(payload = listOf(BannerApiItem(JsonPrimitive(1), "Promo", "https://x/p.png"))))
    }
    var withdrawalStatus: () -> Response<JsonObject> = {
        Response.success(buildJsonObject { put("payload", buildJsonObject { put("user_baru", false) }) })
    }
    var bannerTypes = mutableListOf<String>()

    override suspend fun balance() = balance.invoke()
    override suspend fun features() = features.invoke()
    override suspend fun withdrawalStatus() = withdrawalStatus.invoke()

    override suspend fun banners(type: String): Response<BannerListApiBody> {
        bannerTypes += type
        return banners.invoke()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val dashboardApi = FakeDashboardApi()
    private val notificationApi = FakeNotificationApi().apply { list = { Response.success(NotificationListApiBody(countUnread = 3)) } }
    private val pushTokens = FakePushTokenSource()
    private val pushEvents = PushEvents()
    private val permissionStore = InMemoryPushPermissionStore()
    private val accountApi = FakeAccountApi().apply { info = { account() } }
    private val verificationApi = FakeVerificationApi()
    private val sessionStore = SessionStore(FakeDataStore())

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun account(info: AccountInfo = AccountInfo(name = "Budi Santoso Putra", companyName = "PT Maju")) =
        Response.success(AccountApiBody(payload = info))

    private fun newViewModel() = HomeViewModel(
        dashboardService = DashboardService(dashboardApi),
        notificationService = NotificationService(notificationApi),
        pushRegistration = PushRegistration(pushTokens, NotificationService(notificationApi), sessionStore),
        pushEvents = pushEvents,
        permissionStore = permissionStore,
        accountService = AccountService(accountApi),
        verificationService = VerificationService(verificationApi),
        sessionStore = sessionStore,
        authService = AuthService(FakeAuthApi(), accountApi, sessionStore, PersistentCookieJar(InMemoryCookieStore())),
    )

    @Test
    fun `everything the web's dashboard shows is loaded`() = runTest(dispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()
        val state = viewModel.state.value

        assertFalse(state.cardLoading)
        assertEquals("Budi Santoso Putra", state.profile?.name)
        assertEquals("BS", state.profile?.initials)
        assertEquals("PT Maju", state.profile?.companyName)
        assertEquals(Balance(1_500_000.0, 30, 12, "25", "Desember"), state.balance)
        assertEquals(0.4f, state.balance!!.progress, 0.0001f)
        assertEquals(listOf("Promo"), state.banners.map { it.title })
        assertEquals(listOf("home"), dashboardApi.bannerTypes)
        assertEquals(3, state.unreadNotifications)
        assertEquals("Layanan", state.featureLabel)
    }

    @Test
    fun `hidden features and the EWA bills of a client without personal EWA are left out`() = runTest(dispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()

        assertEquals(listOf("Tarik Gaji", "Belanja"), viewModel.state.value.features.map { it.label })
    }

    @Test
    fun `a personal EWA client sees the EWA feature`() = runTest(dispatcher) {
        accountApi.info = { account(AccountInfo(name = "Budi", isPersonalEwa = JsonPrimitive(true))) }
        val viewModel = newViewModel()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.features.any { it.id == Feature.EWA_BILLS_ID })
    }

    @Test
    fun `Saridana users can only withdraw once their application is approved`() = runTest(dispatcher) {
        accountApi.info = { account(AccountInfo(name = "Budi", paymentGateway = "saridana_api")) }
        verificationApi.submissionStatus = {
            Response.success(SubmissionStatusApiBody(payload = buildJsonObject { put("status", "draft") }))
        }
        val draft = newViewModel()
        advanceUntilIdle()
        assertEquals(Feature.State.Inactive, draft.state.value.features.first { it.id == Feature.WITHDRAW_ID }.state)
        assertEquals("saridana_api", sessionStore.session.first().paymentGateway)

        verificationApi.submissionStatus = {
            Response.success(SubmissionStatusApiBody(payload = buildJsonObject { put("status", "Approved") }))
        }
        val approved = newViewModel()
        advanceUntilIdle()
        assertEquals(Feature.State.Active, approved.state.value.features.first { it.id == Feature.WITHDRAW_ID }.state)
    }

    @Test
    fun `withdrawing without the required KYC opens the KYC dialog, otherwise the withdraw page`() =
        runTest(dispatcher) {
            accountApi.info = {
                account(AccountInfo(name = "Budi", kyc = KycInfo(required = JsonPrimitive(true), status = "pending")))
            }
            val viewModel = newViewModel()
            advanceUntilIdle()
            val withdraw = viewModel.state.value.features.first { it.id == Feature.WITHDRAW_ID }

            viewModel.onFeatureClick(withdraw)
            assertTrue(viewModel.state.value.kycDialogOpen)
            assertEquals("pending", viewModel.state.value.kyc.status)
            viewModel.onKycDialogDismiss()

            viewModel.onFeatureClick(viewModel.state.value.features.first { it.id == Feature.GROCERY_ID })
            assertNull(viewModel.state.value.notice) // Inactive: nothing happens.

            accountApi.info = { account(AccountInfo(name = "Budi", kyc = KycInfo(required = JsonPrimitive(true), status = "verified"))) }
            viewModel.refresh()
            advanceUntilIdle()
            val opened = async { viewModel.openWithdraw.first() }
            viewModel.onFeatureClick(withdraw)
            runCurrent()
            assertFalse(viewModel.state.value.kycDialogOpen)
            assertTrue(opened.isCompleted)
            assertNull(viewModel.state.value.notice)
        }

    @Test
    fun `the backend's alert shows for review and rejection, and for approval only to a new withdrawal user`() =
        runTest(dispatcher) {
            fun status(value: String) {
                verificationApi.submissionStatus = {
                    Response.success(
                        SubmissionStatusApiBody(
                            payload = buildJsonObject {
                                put("status", value)
                                put("alert_html", "<b>$value</b>")
                            },
                        ),
                    )
                }
            }

            status("rejected")
            val rejected = newViewModel()
            advanceUntilIdle()
            assertEquals(SubmissionAlert("<b>rejected</b>", SubmissionAlert.Kind.Error), rejected.state.value.alert)
            assertFalse(rejected.state.value.alert!!.autoDismiss)

            status("approved")
            val approvedOld = newViewModel()
            advanceUntilIdle()
            assertNull(approvedOld.state.value.alert)

            dashboardApi.withdrawalStatus = { Response.success(buildJsonObject { put("user_baru", true) }) }
            val approvedNew = newViewModel()
            advanceUntilIdle()
            assertEquals(SubmissionAlert.Kind.Success, approvedNew.state.value.alert?.kind)
        }

    @Test
    fun `an application in review is read again until it is decided`() = runTest(dispatcher) {
        var calls = 0
        verificationApi.submissionStatus = {
            calls++
            val status = if (calls < 3) "review" else "approved"
            Response.success(SubmissionStatusApiBody(payload = buildJsonObject { put("status", status) }))
        }
        newViewModel()
        runCurrent()
        assertEquals(1, calls)

        advanceTimeBy(5_001) // First wait: 5 s.
        assertEquals(2, calls)
        advanceTimeBy(10_001) // Then 10 s.
        assertEquals(3, calls)
        advanceTimeBy(120_000) // Approved: no more reads.
        assertEquals(3, calls)
    }

    @Test
    fun `a failed account or balance still opens the page`() = runTest(dispatcher) {
        accountApi.info = { Response.error(500, "".toResponseBody(null)) }
        dashboardApi.balance = { Response.error(500, "".toResponseBody(null)) }
        val viewModel = newViewModel()
        advanceUntilIdle()
        val state = viewModel.state.value

        assertFalse(state.cardLoading)
        assertNull(state.profile)
        assertNull(state.balance)
        assertEquals(2, state.features.size)
    }

    @Test
    fun `home registers the push token`() = runTest(dispatcher) {
        newViewModel()
        advanceUntilIdle()
        assertEquals(listOf("fcm-token"), notificationApi.sentTokens.map { it.token })
    }

    @Test
    fun `a push reloads the unread count`() = runTest(dispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()
        assertEquals(3, viewModel.state.value.unreadNotifications)

        notificationApi.list = { Response.success(NotificationListApiBody(countUnread = 4)) }
        pushEvents.emit(PushMessage(title = "Withdraw", body = "Penarikan disetujui"))
        advanceUntilIdle()
        assertEquals(4, viewModel.state.value.unreadNotifications)
    }

    @Test
    fun `the notification permission is asked once`() = runTest(dispatcher) {
        val first = newViewModel()
        advanceUntilIdle()
        assertTrue(first.state.value.askNotificationPermission)
        first.onNotificationPermissionAsked()
        assertFalse(first.state.value.askNotificationPermission)

        val later = newViewModel()
        advanceUntilIdle()
        assertFalse(later.state.value.askNotificationPermission)
    }

    @Test
    fun `the first resume does not reload the unread count`() = runTest(dispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.onResumed()
        advanceUntilIdle()
        assertEquals(1, notificationApi.listPages.size)
    }

    @Test
    fun `beranda reloads the balance when shown again`() = runTest(dispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()
        viewModel.onResumed() // Opening Beranda.
        dashboardApi.balance = {
            Response.success(buildJsonObject { put("payload", buildJsonObject { put("balance", 1_000_000) }) })
        }
        viewModel.onResumed() // Back from Tarik Gaji.
        advanceUntilIdle()
        assertEquals(1_000_000.0, viewModel.state.value.balance!!.balance, 0.0)
    }

    @Test
    fun `a later resume reloads the unread count`() = runTest(dispatcher) {
        val viewModel = newViewModel()
        advanceUntilIdle()
        assertEquals(3, viewModel.state.value.unreadNotifications)

        notificationApi.list = { Response.success(NotificationListApiBody(countUnread = 1)) }
        viewModel.onResumed() // Opening Beranda.
        viewModel.onResumed() // Back from Notifikasi.
        advanceUntilIdle()
        assertEquals(1, viewModel.state.value.unreadNotifications)
        assertEquals(2, notificationApi.listPages.size)
    }
}

class DashboardServiceTest {

    private val api = FakeDashboardApi()
    private val service = DashboardService(api)

    @Test
    fun `the balance is read from the body when there is no payload`() = kotlinx.coroutines.test.runTest {
        api.balance = {
            Response.success(
                buildJsonObject {
                    put("balance", "250000.5")
                    put("total_days", 31)
                    put("total_dtd", 0)
                    put("cycle_start", "1")
                    put("cycle_date", "Januari")
                },
            )
        }
        val balance = service.getBalance()

        assertEquals(250_000.5, balance.balance, 0.0)
        assertEquals(0f, balance.progress)
        assertEquals("Januari", balance.cycleDate)
    }

    @Test
    fun `the balance reads withdrawal access and alert`() = kotlinx.coroutines.test.runTest {
        api.balance = {
            Response.success(
                buildJsonObject {
                    put("error_code", "200")
                    put("payload", buildJsonObject {
                        put("balance", 1_000_000)
                        put("withdrawal_access", false)
                        put("alert", "Penarikan ditutup sementara")
                    })
                },
            )
        }
        val balance = service.getBalance()

        assertEquals(false, balance.withdrawalAccess)
        assertEquals("Penarikan ditutup sementara", balance.alert)
    }

    @Test
    fun `a balance without access or alert has none`() = kotlinx.coroutines.test.runTest {
        api.balance = { Response.success(buildJsonObject { put("balance", 1) }) }
        val balance = service.getBalance()

        assertNull(balance.withdrawalAccess)
        assertNull(balance.alert)
    }

    @Test
    fun `a refused balance is an error`() = kotlinx.coroutines.test.runTest {
        api.balance = { Response.success(buildJsonObject { put("error_code", "401") }) }
        val failed = try {
            service.getBalance()
            false
        } catch (e: id.arus.app.core.network.ApiError) {
            e.message == "Gagal memuat saldo"
        }
        assertTrue(failed)
    }

    @Test
    fun `money is written the Indonesian way, without decimals`() {
        assertEquals("1.500.000", formatMoney(1_500_000.0))
        assertEquals("0", formatMoney(0.0))
        assertEquals("1.001", formatMoney(1_000.5))
    }
}
