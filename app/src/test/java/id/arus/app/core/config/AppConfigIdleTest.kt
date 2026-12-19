package id.arus.app.core.config

import id.arus.app.core.session.IdleConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class AppConfigIdleTest {

    @Test
    fun `values that are not positive keep the defaults`() {
        assertEquals(
            IdleConfig(IdleConfig.DEFAULT_TIMEOUT_MS, IdleConfig.DEFAULT_WARNING_MS),
            AppConfig.idleConfig(0, -5),
        )
    }

    @Test
    fun `custom values are used`() {
        assertEquals(IdleConfig(60_000, 20_000), AppConfig.idleConfig(60_000, 20_000))
    }

    @Test
    fun `a warning longer than a shortened timeout is cut to fit`() {
        assertEquals(IdleConfig(30_000, 29_999), AppConfig.idleConfig(30_000, 0))
    }
}
