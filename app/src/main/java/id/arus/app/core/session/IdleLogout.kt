package id.arus.app.core.session

import android.content.Context
import android.os.SystemClock
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import id.arus.app.core.config.AppConfig
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

// Port of arus_ui_new src/hooks/useIdleLogout.ts and src/config/idle.ts.

/** web: idleConfig. [warningMs] is how long before the logout the warning shows. */
data class IdleConfig(val timeoutMs: Long, val warningMs: Long) {
    init {
        require(timeoutMs > 0 && warningMs in 0 until timeoutMs) { "Invalid idle config: $this" }
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 15 * 60 * 1000L
        const val DEFAULT_WARNING_MS = 2 * 60 * 1000L
    }
}

/** Time that keeps counting while the device sleeps (SystemClock.elapsedRealtime). */
fun interface ElapsedClock {
    fun now(): Long
}

/** Wall-clock time (System.currentTimeMillis), the only one that carries over to a new process. */
fun interface WallClock {
    fun now(): Long
}

/** Keeps the wall-clock time of the last interaction for the next process. */
interface LastActivityStore {
    fun load(): Long?
    fun save(wallTimeMs: Long)
}

/** Plain preferences: the time is not secret, and it is read once, as the app starts. */
class PrefsLastActivityStore @Inject constructor(@ApplicationContext context: Context) : LastActivityStore {
    private val prefs = context.getSharedPreferences("idle", Context.MODE_PRIVATE)

    override fun load(): Long? = if (prefs.contains(KEY)) prefs.getLong(KEY, 0) else null

    override fun save(wallTimeMs: Long) {
        prefs.edit().putLong(KEY, wallTimeMs).apply()
    }

    private companion object {
        const val KEY = "last_activity_wall_ms"
    }
}

/**
 * When the user last touched the screen, pressed a key or typed. MainActivity reports the input of
 * its own window; dialogs, sheets and text fields report theirs (core/ui/UserActivityReporting.kt).
 *
 * The time survives the process: MainActivity saves it when the app leaves the foreground, and a
 * new process starts from it, so being away (even when Android closes the app) counts as idle.
 */
@Singleton
class UserActivity @Inject constructor(
    private val clock: ElapsedClock,
    private val wallClock: WallClock,
    private val store: LastActivityStore,
) {
    @Volatile
    var lastAt: Long = restore()
        private set

    fun onInteraction() {
        lastAt = clock.now()
    }

    /** Called when the app goes to the background. */
    fun save() {
        store.save(wallClock.now() - (clock.now() - lastAt))
    }

    private fun restore(): Long {
        val now = clock.now()
        val savedAt = store.load() ?: return now
        // A clock set back does not make the time away negative.
        return now - (wallClock.now() - savedAt).coerceAtLeast(0)
    }
}

/** Counts down from the user's last interaction. */
class IdleWatch @Inject constructor(
    private val config: IdleConfig,
    private val clock: ElapsedClock,
    private val activity: UserActivity,
) {
    /**
     * Returns once the user has been idle for the whole timeout, counted from [UserActivity.lastAt]:
     * starting the watch is not an interaction, so a new screen or process does not give a fresh
     * timeout (a login does: the caller reports it). [onWarning] gets the time left while the
     * warning should show, and null otherwise. Each [wake] checks again at once: a delay does not count the time the
     * device sleeps, so the app wakes the watch when it comes back to the foreground.
     */
    suspend fun awaitTimeout(wake: Flow<Unit>, onWarning: (remainingMs: Long?) -> Unit) {
        while (true) {
            val remaining = config.timeoutMs - (clock.now() - activity.lastAt)
            if (remaining <= 0) {
                onWarning(null)
                return
            }
            val untilWarning = remaining - config.warningMs
            val wait = if (untilWarning > 0) {
                onWarning(null)
                untilWarning
            } else {
                onWarning(remaining)
                (remaining - 1) % TICK_MS + 1 // The next whole second, so the countdown stays even.
            }
            withTimeoutOrNull(wait) { wake.first() }
        }
    }

    private companion object {
        const val TICK_MS = 1_000L
    }
}

@Module
@InstallIn(SingletonComponent::class)
object IdleModule {
    @Provides
    fun elapsedClock(): ElapsedClock = ElapsedClock(SystemClock::elapsedRealtime)

    @Provides
    fun wallClock(): WallClock = WallClock(System::currentTimeMillis)

    @Provides
    fun lastActivityStore(store: PrefsLastActivityStore): LastActivityStore = store

    @Provides
    fun idleConfig(appConfig: AppConfig): IdleConfig = appConfig.idle
}
