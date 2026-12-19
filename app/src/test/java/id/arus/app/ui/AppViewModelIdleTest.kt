package id.arus.app.ui

import id.arus.app.core.network.cookie.InMemoryCookieStore
import id.arus.app.core.network.cookie.PersistentCookieJar
import id.arus.app.core.session.ElapsedClock
import id.arus.app.core.session.IdleConfig
import id.arus.app.core.session.IdleWatch
import id.arus.app.core.session.SessionEvents
import id.arus.app.core.session.SessionStore
import id.arus.app.core.session.InMemoryLastActivityStore
import id.arus.app.core.session.UserActivity
import id.arus.app.core.session.WallClock
import id.arus.app.feature.auth.AuthService
import id.arus.app.feature.auth.FakeAccountApi
import id.arus.app.feature.auth.FakeAuthApi
import id.arus.app.feature.auth.FakeDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModelIdleTest {

    private val dispatcher = StandardTestDispatcher()
    private val clock = ElapsedClock { dispatcher.scheduler.currentTime }
    private val userActivity = UserActivity(clock, WallClock { 0 }, InMemoryLastActivityStore())
    private val dataStore = FakeDataStore()
    private val sessionStore = SessionStore(dataStore)
    private val config = IdleConfig(timeoutMs = 60_000, warningMs = 10_000)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = AppViewModel(
        sessionStore = sessionStore,
        sessionEvents = SessionEvents(),
        authService = AuthService(FakeAuthApi(), FakeAccountApi(), sessionStore, PersistentCookieJar(InMemoryCookieStore())),
        idleWatch = IdleWatch(config, clock, userActivity),
        userActivity = userActivity,
    )

    private fun TestScope.collectLogouts(vm: AppViewModel): MutableList<IdleLogout> {
        val events = mutableListOf<IdleLogout>()
        backgroundScope.launch { vm.idleLoggedOut.collect { events += it } }
        return events
    }

    @Test
    fun `a verified user is logged out after the timeout`() = runTest(dispatcher) {
        sessionStore.onLoggedIn("08123", isVerified = true)
        val vm = viewModel()
        val events = collectLogouts(vm)
        runCurrent()

        advanceTimeBy(50_001)
        assertEquals(10_000L, vm.idleWarningRemainingMs.value)

        advanceTimeBy(10_000)
        runCurrent()
        assertNull(vm.idleWarningRemainingMs.value)
        assertEquals(listOf(IdleLogout.TimedOut), events)
        assertFalse(sessionStore.session.first().isLoggedIn)
    }

    @Test
    fun `an unverified user is not watched`() = runTest(dispatcher) {
        sessionStore.onLoggedIn("08123", isVerified = false)
        val vm = viewModel()
        val events = collectLogouts(vm)
        advanceTimeBy(5 * 60_000L)
        assertTrue(events.isEmpty())
        assertTrue(sessionStore.session.first().isLoggedIn)
    }

    @Test
    fun `nobody signed in, nothing happens`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = collectLogouts(vm)
        advanceTimeBy(5 * 60_000L)
        assertTrue(events.isEmpty())
        assertNull(vm.idleWarningRemainingMs.value)
    }

    @Test
    fun `continue hides the warning and starts the count over`() = runTest(dispatcher) {
        sessionStore.onLoggedIn("08123", isVerified = true)
        val vm = viewModel()
        val events = collectLogouts(vm)
        runCurrent()
        advanceTimeBy(55_001)
        assertEquals(5_000L, vm.idleWarningRemainingMs.value)

        vm.onIdleContinue()
        runCurrent()
        assertNull(vm.idleWarningRemainingMs.value)
        advanceTimeBy(50_000)
        assertTrue(events.isEmpty())
        assertTrue(sessionStore.session.first().isLoggedIn)
    }

    @Test
    fun `logout in the warning signs out at once`() = runTest(dispatcher) {
        sessionStore.onLoggedIn("08123", isVerified = true)
        val vm = viewModel()
        val events = collectLogouts(vm)
        runCurrent()
        advanceTimeBy(55_000)

        vm.onIdleLogout()
        vm.onIdleLogout() // A second tap does nothing more.
        runCurrent()
        assertEquals(listOf(IdleLogout.ByUser), events)
        assertFalse(sessionStore.session.first().isLoggedIn)
    }

    @Test
    fun `the count starts over at the next login`() = runTest(dispatcher) {
        sessionStore.onLoggedIn("08123", isVerified = true)
        val vm = viewModel()
        val events = collectLogouts(vm)
        runCurrent()
        advanceTimeBy(60_001)
        runCurrent()
        assertEquals(1, events.size)

        sessionStore.onLoggedIn("08123", isVerified = true)
        runCurrent()
        advanceTimeBy(59_000)
        assertEquals(1, events.size)
        advanceTimeBy(1_001)
        runCurrent()
        assertEquals(2, events.size)
    }

    @Test
    fun `opening the app with a stored session counts the time since the last interaction`() = runTest(dispatcher) {
        sessionStore.onLoggedIn("08123", isVerified = true)
        advanceTimeBy(55_000) // Away from the app (Back, then opened again), the same process.
        val vm = viewModel()
        val events = collectLogouts(vm)
        runCurrent()
        assertEquals(5_000L, vm.idleWarningRemainingMs.value)

        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(listOf(IdleLogout.TimedOut), events)
    }

    @Test
    fun `a login starts the count over`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = collectLogouts(vm)
        runCurrent()
        advanceTimeBy(50_000) // On the login page; the PIN sheet is not seen by MainActivity.
        sessionStore.onLoggedIn("08123", isVerified = true)
        runCurrent()

        advanceTimeBy(49_000)
        assertNull(vm.idleWarningRemainingMs.value)
        advanceTimeBy(11_001)
        runCurrent()
        assertEquals(listOf(IdleLogout.TimedOut), events)
    }

    @Test
    fun `a logout that cannot clear the session still opens the login and keeps watching`() = runTest(dispatcher) {
        sessionStore.onLoggedIn("08123", isVerified = true)
        val vm = viewModel()
        val events = collectLogouts(vm)
        runCurrent()
        dataStore.failWrites = true

        advanceTimeBy(60_001)
        runCurrent()
        assertEquals(listOf(IdleLogout.TimedOut), events)
        assertTrue(sessionStore.session.first().isLoggedIn)

        // Not at once again: the count started over.
        advanceTimeBy(59_000)
        assertEquals(1, events.size)
        advanceTimeBy(1_001)
        runCurrent()
        assertEquals(2, events.size)

        // "Keluar" still works too.
        dataStore.failWrites = false
        vm.onIdleLogout()
        runCurrent()
        assertEquals(IdleLogout.ByUser, events.last())
        assertFalse(sessionStore.session.first().isLoggedIn)
    }
}
