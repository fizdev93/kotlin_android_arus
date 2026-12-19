package id.arus.app.ui

import id.arus.app.core.network.cookie.InMemoryCookieStore
import id.arus.app.core.network.cookie.PersistentCookieJar
import id.arus.app.core.push.PushOpenRequests
import id.arus.app.core.push.PushTarget
import id.arus.app.core.session.ElapsedClock
import id.arus.app.core.session.IdleConfig
import id.arus.app.core.session.IdleWatch
import id.arus.app.core.session.InMemoryLastActivityStore
import id.arus.app.core.session.SessionEvents
import id.arus.app.core.session.SessionStore
import id.arus.app.core.session.UserActivity
import id.arus.app.core.session.WallClock
import id.arus.app.feature.auth.AuthService
import id.arus.app.feature.auth.FakeAccountApi
import id.arus.app.feature.auth.FakeAuthApi
import id.arus.app.feature.auth.FakeDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModelPushTest {

    private val dispatcher = StandardTestDispatcher()
    private val clock = ElapsedClock { dispatcher.scheduler.currentTime }
    private val userActivity = UserActivity(clock, WallClock { 0 }, InMemoryLastActivityStore())
    private val sessionStore = SessionStore(FakeDataStore())
    private val requests = PushOpenRequests()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = AppViewModel(
        sessionStore = sessionStore,
        sessionEvents = SessionEvents(),
        authService = AuthService(FakeAuthApi(), FakeAccountApi(), sessionStore, PersistentCookieJar(InMemoryCookieStore())),
        idleWatch = IdleWatch(IdleConfig(timeoutMs = 600_000, warningMs = 10_000), clock, userActivity),
        userActivity = userActivity,
        pushOpenRequests = requests,
    )

    @Test
    fun `a tap while signed out waits for the login`() = runTest(dispatcher) {
        val vm = viewModel()
        requests.open(PushTarget.Transaction("W1"))
        runCurrent()

        sessionStore.onLoggedIn("08123", isVerified = true)
        runCurrent()
        assertEquals(PushTarget.Transaction("W1"), vm.pendingPush.value)
    }

    @Test
    fun `a logout drops the pending target`() = runTest(dispatcher) {
        sessionStore.onLoggedIn("08123", isVerified = true)
        val vm = viewModel()
        runCurrent()
        requests.open(PushTarget.Notifications)

        sessionStore.clear()
        runCurrent()
        assertNull(vm.pendingPush.value)
    }
}
