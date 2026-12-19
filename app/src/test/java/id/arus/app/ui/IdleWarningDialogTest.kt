package id.arus.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class IdleWarningDialogTest {
    @Test
    fun `remaining time shows as minutes and seconds, rounded up`() {
        assertEquals("2:00", formatRemaining(120_000))
        assertEquals("1:59", formatRemaining(119_000))
        assertEquals("1:00", formatRemaining(59_001))
        assertEquals("0:01", formatRemaining(1))
        assertEquals("0:00", formatRemaining(-5))
    }
}
