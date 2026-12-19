package id.arus.app.feature.withdraw

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SaridanaTest {
    private fun message(type: String) = """{"type":"$type","payload":{"status":"x"}}"""

    @Test
    fun `each saridana type maps to its event`() {
        assertEquals(SaridanaEvent.Success, saridanaEvent(message("SARIDANA_SIGN_CONTRACT_SUCCESS")))
        assertEquals(SaridanaEvent.Success, saridanaEvent(message("SARIDANA_WITHDRAWAL_SUCCESS")))
        assertEquals(SaridanaEvent.Cancel, saridanaEvent(message("SARIDANA_SIGN_CONTRACT_CANCEL")))
        assertEquals(SaridanaEvent.Cancel, saridanaEvent(message("SARIDANA_WITHDRAWAL_CANCEL")))
        assertEquals(SaridanaEvent.Failed, saridanaEvent(message("SARIDANA_WITHDRAWAL_FAILED")))
        assertEquals(SaridanaEvent.NeedConfirmation, saridanaEvent(message("SARIDANA_WITHDRAWAL_NEED_CONFIRMATION")))
    }

    @Test
    fun `an unknown type is ignored`() {
        assertNull(saridanaEvent(message("SOMETHING_ELSE")))
        assertNull(saridanaEvent("""{"payload":1}"""))
        assertNull(saridanaEvent("42"))
    }

    @Test
    fun `broken json is ignored`() {
        assertNull(saridanaEvent("{not json"))
        assertNull(saridanaEvent(""))
        assertNull(saridanaEvent("undefined"))
    }

    @Test
    fun `a json string inside a string is read`() {
        assertEquals(SaridanaEvent.Cancel, saridanaEvent("\"{\\\"type\\\":\\\"SARIDANA_WITHDRAWAL_CANCEL\\\"}\""))
    }

    @Test
    fun `same origin compares scheme host and port`() {
        assertTrue(sameOrigin("https://a.com/x?y=1", "https://a.com:443/y"))
        assertTrue(sameOrigin("https://A.com/x", "https://a.com"))
        assertFalse(sameOrigin("http://a.com", "https://a.com"))
        assertFalse(sameOrigin("https://b.com", "https://a.com"))
        assertFalse(sameOrigin("https://a.com:8443", "https://a.com"))
        assertFalse(sameOrigin(null, "https://a.com"))
        assertFalse(sameOrigin("not a url", "https://a.com"))
    }

    @Test
    fun `the origin rule is the scheme host and port`() {
        assertEquals("https://s.example", saridanaOriginRule("https://s.example/open?a=1"))
        assertEquals("https://s.example:8443", saridanaOriginRule("https://s.example:8443/x"))
        assertNull(saridanaOriginRule("not a url"))
        assertNull(saridanaOriginRule("https://bad host/x"))
    }
}
