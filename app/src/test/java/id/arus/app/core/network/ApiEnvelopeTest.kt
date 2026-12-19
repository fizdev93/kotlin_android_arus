package id.arus.app.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ApiEnvelopeTest {

    private fun decode(json: String): BasicApiBody = ApiJson.decodeFromString(BasicApiBody.serializer(), json)

    @Test
    fun `numeric error_code is read as a string`() {
        assertEquals("200", decode("""{"error_code":200}""").errorCode)
    }

    @Test
    fun `string and business error_code are kept`() {
        assertEquals("200", decode("""{"error_code":"200"}""").errorCode)
        assertEquals("20A", decode("""{"error_code":"20A"}""").errorCode)
    }

    @Test
    fun `missing or null error_code is null`() {
        assertNull(decode("""{"message":"ok"}""").errorCode)
        assertNull(decode("""{"error_code":null}""").errorCode)
    }

    @Test
    fun `error_message string is the message text`() {
        assertEquals("Nomor tidak terdaftar", decode("""{"error_message":"Nomor tidak terdaftar"}""").errorMessageText)
    }

    @Test
    fun `error_message map is read as field errors`() {
        val body = decode("""{"error_code":"422","error_message":{"email":["Email sudah dipakai"]}}""")
        assertNull(body.errorMessageText)
        assertEquals(mapOf("email" to listOf("Email sudah dipakai")), body.errorMessage.toFieldErrors())
    }

    @Test
    fun `malformed field errors are ignored`() {
        assertNull(decode("""{"errors":{"email":"not a list"}}""").errors.toFieldErrors())
    }
}
