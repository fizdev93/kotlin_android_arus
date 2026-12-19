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

    private val page = "https://s.example/open?a=1"

    @Test
    fun `a saridana address stays in the page`() {
        assertEquals(SaridanaNavigation.Stay, saridanaNavigation("https://s.example/next", page, userTap = true))
        assertEquals(SaridanaNavigation.Stay, saridanaNavigation("https://S.example:443/x", page, userTap = false))
    }

    @Test
    fun `a tapped link to another site opens in the browser`() {
        assertEquals(SaridanaNavigation.Browser, saridanaNavigation("https://other.example/x", page, userTap = true))
        assertEquals(SaridanaNavigation.Browser, saridanaNavigation("http://other.example/x", page, userTap = true))
    }

    @Test
    fun `a redirect to another site stays in the page`() {
        assertEquals(SaridanaNavigation.Stay, saridanaNavigation("https://sign.example/x", page, userTap = false))
    }

    @Test
    fun `an address that is not a website is blocked`() {
        assertEquals(SaridanaNavigation.Block, saridanaNavigation("intent://x#Intent;scheme=y;end", page, userTap = true))
        assertEquals(SaridanaNavigation.Block, saridanaNavigation("file:///data/x", page, userTap = false))
        assertEquals(SaridanaNavigation.Block, saridanaNavigation("javascript:alert(1)", page, userTap = true))
        assertEquals(SaridanaNavigation.Block, saridanaNavigation("not a url", page, userTap = true))
    }

    @Test
    fun `only the saridana page gets the camera and microphone`() {
        assertTrue(saridanaMayCapture("https://s.example/", page))
        assertFalse(saridanaMayCapture("https://other.example/", page))
        assertFalse(saridanaMayCapture("http://s.example/", page))
        assertFalse(saridanaMayCapture(null, page))
    }
}
