package id.arus.app.core.network

import java.io.IOException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import retrofit2.Response

class UnwrapTest {

    private suspend fun captureApiError(block: suspend () -> Unit): ApiError {
        try {
            block()
        } catch (e: ApiError) {
            return e
        }
        throw AssertionError("Expected an ApiError")
    }

    private fun httpError(code: Int, json: String): Response<BasicApiBody> =
        Response.error(code, json.toResponseBody("application/json".toMediaType()))

    @Test
    fun `success and missing codes return the body`() = runTest {
        listOf(null, "200", "201", "0200", "0201").forEach { code ->
            val body = BasicApiBody(errorCode = code)
            assertSame(body, unwrap { Response.success(body) })
        }
    }

    @Test
    fun `business code throws with the backend message`() = runTest {
        val error = captureApiError {
            unwrap { Response.success(BasicApiBody(errorCode = "20A", errorMessage = JsonPrimitive("Akun belum aktif"))) }
        }
        assertEquals("Akun belum aktif", error.message)
        assertEquals("20A", error.code)
        assertEquals(200, error.status)
    }

    @Test
    fun `http error reads the error body`() = runTest {
        val error = captureApiError {
            unwrap { httpError(422, """{"error_code":"422","errors":{"email":["Email sudah dipakai"]}}""") }
        }
        assertEquals("Email sudah dipakai", error.message)
        assertEquals(422, error.status)
        assertEquals(mapOf("email" to listOf("Email sudah dipakai")), error.fieldErrors)
    }

    @Test
    fun `http error without a JSON body uses the fallback`() = runTest {
        val error = captureApiError {
            unwrap("Gagal memuat data") { httpError(502, "<html>Bad Gateway</html>") }
        }
        assertEquals("Gagal memuat data", error.message)
        assertEquals(502, error.status)
    }

    @Test
    fun `network failure uses the fallback`() = runTest {
        val error = captureApiError {
            unwrap<BasicApiBody>("Gagal memuat data") { throw IOException("offline") }
        }
        assertEquals("Gagal memuat data", error.message)
    }
}
