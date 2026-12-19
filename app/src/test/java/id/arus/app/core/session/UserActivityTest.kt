package id.arus.app.core.session

import org.junit.Assert.assertEquals
import org.junit.Test

class InMemoryLastActivityStore(var saved: Long? = null) : LastActivityStore {
    override fun load(): Long? = saved
    override fun save(wallTimeMs: Long) {
        saved = wallTimeMs
    }
}

class UserActivityTest {

    private var elapsed = 0L
    private var wall = 0L
    private val clock = ElapsedClock { elapsed }
    private val wallClock = WallClock { wall }

    @Test
    fun `without a saved time the count starts now`() {
        elapsed = 5_000
        val activity = UserActivity(clock, wallClock, InMemoryLastActivityStore())
        assertEquals(5_000L, activity.lastAt)
    }

    @Test
    fun `save keeps the wall time of the last interaction, not of the save`() {
        val store = InMemoryLastActivityStore()
        elapsed = 1_000
        wall = 1_000_000
        val activity = UserActivity(clock, wallClock, store)
        activity.onInteraction()
        elapsed = 31_000
        wall = 1_030_000 // 30 s later, the app goes to the background.
        activity.save()
        assertEquals(1_000_000L, store.saved)
    }

    @Test
    fun `a new process counts the time since the saved interaction as idle`() {
        val store = InMemoryLastActivityStore(saved = 1_000_000)
        elapsed = 200 // A new process (or a reboot): elapsed time starts low.
        wall = 1_000_000 + 20 * 60_000L
        val activity = UserActivity(clock, wallClock, store)
        assertEquals(20 * 60_000L, elapsed - activity.lastAt)
    }

    @Test
    fun `a clock set back counts as no time away`() {
        val store = InMemoryLastActivityStore(saved = 1_000_000)
        elapsed = 200
        wall = 500_000
        val activity = UserActivity(clock, wallClock, store)
        assertEquals(200L, activity.lastAt)
    }
}
