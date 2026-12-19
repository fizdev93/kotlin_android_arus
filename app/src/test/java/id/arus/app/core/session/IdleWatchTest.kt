package id.arus.app.core.session

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class IdleWatchTest {

    private val config = IdleConfig(timeoutMs = 15 * 60_000L, warningMs = 2 * 60_000L)

    private class Run(val activity: UserActivity, val wake: MutableSharedFlow<Unit>) {
        val warnings = mutableListOf<Long?>()
        var timedOut = false
        val lastWarning: Long? get() = warnings.lastOrNull()
    }

    /** Clock driven by the test's virtual time; a jump moves it on without running the delays (device sleep). */
    private class TestClock(val scope: TestScope) : ElapsedClock {
        var slept = 0L
        override fun now() = scope.testScheduler.currentTime + slept
    }

    private fun TestScope.start(clock: ElapsedClock = ElapsedClock { testScheduler.currentTime }): Run {
        val run = Run(UserActivity(clock, WallClock { 0 }, InMemoryLastActivityStore()), MutableSharedFlow(extraBufferCapacity = 1))
        val watch = IdleWatch(config, clock, run.activity)
        backgroundScope.launch {
            watch.awaitTimeout(run.wake) { run.warnings += it }
            run.timedOut = true
        }
        runCurrent()
        return run
    }

    @Test
    fun `no warning before 13 minutes idle`() = runTest {
        val run = start()
        advanceTimeBy(13 * 60_000L - 1)
        assertNull(run.lastWarning)
        assertFalse(run.timedOut)
    }

    @Test
    fun `warns 2 minutes before and counts down each second`() = runTest {
        val run = start()
        advanceTimeBy(13 * 60_000L + 1)
        assertEquals(120_000L, run.lastWarning)
        advanceTimeBy(1_000)
        assertEquals(119_000L, run.lastWarning)
        advanceTimeBy(59_000)
        assertEquals(60_000L, run.lastWarning)
    }

    @Test
    fun `times out after 15 minutes idle`() = runTest {
        val run = start()
        advanceTimeBy(15 * 60_000L - 1)
        assertFalse(run.timedOut)
        advanceTimeBy(2)
        assertTrue(run.timedOut)
        assertNull(run.lastWarning)
    }

    @Test
    fun `an interaction starts the count over`() = runTest {
        val run = start()
        advanceTimeBy(10 * 60_000L)
        run.activity.onInteraction()
        advanceTimeBy(10 * 60_000L)
        assertFalse(run.timedOut)
        assertNull(run.lastWarning)
        advanceTimeBy(5 * 60_000L + 1)
        assertTrue(run.timedOut)
    }

    @Test
    fun `an interaction during the warning hides it`() = runTest {
        val run = start()
        advanceTimeBy(14 * 60_000L + 1)
        assertEquals(60_000L, run.lastWarning)
        run.activity.onInteraction()
        run.wake.tryEmit(Unit)
        runCurrent()
        assertNull(run.lastWarning)
        advanceTimeBy(14 * 60_000L)
        assertFalse(run.timedOut)
    }

    @Test
    fun `a wake after the device slept past the timeout logs out at once`() = runTest {
        val clock = TestClock(this)
        val run = start(clock)
        advanceTimeBy(60_000L)
        clock.slept = 20 * 60_000L // The delays did not run while asleep.
        assertFalse(run.timedOut)
        run.wake.tryEmit(Unit)
        runCurrent()
        assertTrue(run.timedOut)
    }

    @Test
    fun `a wake before the timeout keeps counting`() = runTest {
        val run = start()
        advanceTimeBy(5 * 60_000L)
        run.wake.tryEmit(Unit)
        runCurrent()
        assertFalse(run.timedOut)
        advanceTimeBy(10 * 60_000L + 1)
        assertTrue(run.timedOut)
    }
}
