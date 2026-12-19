package id.arus.app.feature.withdraw

import id.arus.app.core.network.ApiError
import id.arus.app.feature.withdraw.FakeWithdrawApi.Companion.httpError
import id.arus.app.feature.withdraw.FakeWithdrawApi.Companion.inquiryPayload
import id.arus.app.feature.withdraw.FakeWithdrawApi.Companion.ok
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class WithdrawServiceTest {
    private val api = FakeWithdrawApi()
    private val service = WithdrawService(api)

    private suspend fun failure(block: suspend () -> Unit): ApiError {
        try {
            block()
        } catch (e: ApiError) {
            return e
        }
        fail("expected ApiError")
        error("unreachable")
    }

    @Test
    fun `validate fails on a non success code with http 200`() = runTest {
        api.validate = { ok { put("error_code", "20N1"); put("error_message", "Amount must be more than 500000") } }
        val e = failure { service.validateAmount(100_000) }
        assertEquals("Amount must be more than 500000", e.message)
        assertEquals("20N1", e.code)
        assertEquals(listOf(100_000L), api.validated)
    }

    @Test
    fun `validate passes on code 200`() = runTest {
        service.validateAmount(500_000)
    }

    @Test
    fun `inquiry maps the payload`() = runTest {
        val inquiry = service.inquiry(500_000)
        assertEquals(
            Inquiry(
                transactionId = "INQ-1",
                totalBalance = "1.500.000",
                totalWithdraw = "500.000",
                totalFee = "5.000",
                feeInfo = FeeInfo(baseFee = "5.000", multiplier = 1, tierAmount = "500.000"),
                amountReceived = "495.000",
                bankImageUrl = "https://x/bca.png",
                bankAccountNo = "1234567890",
                bankAccountName = "BUDI",
                useApproval = false,
                confirmationHtml = "<p>Setuju?</p>",
            ),
            inquiry,
        )
    }

    @Test
    fun `inquiry without fee info has none`() = runTest {
        api.inquiry = { ok { put("payload", inquiryPayload(withFee = false)) } }
        assertNull(service.inquiry(500_000).feeInfo)
    }

    @Test
    fun `inquiry without payload fails with the backend message`() = runTest {
        api.inquiry = { ok { put("error_code", "20N3"); put("error_message", "Saldo tidak cukup") } }
        assertEquals("Saldo tidak cukup", failure { service.inquiry(500_000) }.message)
        api.inquiry = { ok { put("error_code", "500") } }
        assertEquals("Gagal melakukan inquiry", failure { service.inquiry(500_000) }.message)
    }

    @Test
    fun `an http 400 with 20RESUME is resume required`() = runTest {
        api.inquiry = { httpError(400, """{"error_code":"20RESUME","error_message":"Lanjutkan"}""") }
        val e = failure { service.inquiry(500_000) }
        assertTrue(e.isResumeRequired())
        assertEquals("Lanjutkan", e.message)
    }

    @Test
    fun `code 20 is resume required`() = runTest {
        api.inquiry = { httpError(400, """{"code":20}""") }
        assertTrue(failure { service.inquiry(500_000) }.isResumeRequired())
    }

    @Test
    fun `KYC_REQUIRED is detected`() = runTest {
        api.inquiry = { httpError(403, """{"error_code":"KYC_REQUIRED","error_message":"Verifikasi identitas dulu"}""") }
        val e = failure { service.inquiry(500_000) }
        assertTrue(e.isKycRequired())
        assertFalse(e.isResumeRequired())
        assertEquals("Verifikasi identitas dulu", e.message)
    }

    @Test
    fun `apply with a redirect url succeeds even with an error code`() = runTest {
        api.apply = { ok { put("error_code", "201X"); put("redirect_url", "https://s.example/x"); put("transaction_no", "T1") } }
        assertEquals(ApplyResult("T1", "https://s.example/x"), service.apply("INQ-1", "Kesehatan"))
        assertEquals(listOf(ApplyBody("INQ-1", "Kesehatan")), api.applied)
    }

    @Test
    fun `apply fails on a non 200 code without redirect url`() = runTest {
        api.apply = { ok { put("error_code", "400"); put("error_message", "Limit habis") } }
        assertEquals("Limit habis", failure { service.apply("INQ-1", "x") }.message)
        api.apply = { ok { put("error_code", "400") } }
        assertEquals("Gagal apply withdraw", failure { service.apply("INQ-1", "x") }.message)
    }

    @Test
    fun `status reads payload or body`() = runTest {
        api.status = {
            ok {
                putJsonObject("payload") {
                    put("user_baru", true); put("status", "Pending"); put("redirect_url", "https://s/r"); put("transaction_no", "T9")
                }
            }
        }
        assertEquals(WithdrawalStatus(newUser = true, status = "pending", redirectUrl = "https://s/r", transactionNo = "T9"), service.getStatus())
        api.status = { ok { put("user_baru", false) } }
        assertEquals(WithdrawalStatus(newUser = false, status = "", redirectUrl = null, transactionNo = null), service.getStatus())
    }

    @Test
    fun `open account reads payload data`() = runTest {
        assertEquals("https://saridana.example/open", service.openAccount())
    }

    @Test
    fun `open account reads top level data`() = runTest {
        api.openAccount = { ok { putJsonObject("data") { put("redirect_url", "https://s/top") } } }
        assertEquals("https://s/top", service.openAccount())
        api.openAccount = { ok { put("redirect_url", "https://s/body") } }
        assertEquals("https://s/body", service.openAccount())
    }

    @Test
    fun `pin check 403 keeps the status`() = runTest {
        api.pinCheck = { httpError(403, """{"error_message":"Forbidden"}""") }
        assertEquals(403, failure { service.checkPin("123456") }.status)
        assertEquals(listOf("123456"), api.pins)
    }

    @Test
    fun `confirm url and reject send the transaction`() = runTest {
        assertEquals(ApplyResult("T5", "https://saridana.example/confirm"), service.getConfirmUrl("T5"))
        service.reject("T5")
        assertEquals(listOf<String?>("T5"), api.confirmUrlAsked)
        assertEquals(listOf("T5"), api.rejected)
    }

    @Test
    fun `reasons are read`() = runTest {
        assertEquals(listOf("Biaya sekolah", "Kesehatan"), service.getReasons())
    }

    @Test
    fun `calcMaxWithdraw follows the web`() {
        assertEquals(0L, calcMaxWithdraw(0.0))
        assertEquals(300_000L, calcMaxWithdraw(600_000.0))
        assertEquals(500_000L, calcMaxWithdraw(1_500_000.0))
        assertEquals(1_000_000L, calcMaxWithdraw(2_500_000.0))
        assertEquals(2_000_000L, calcMaxWithdraw(4_000_000.0))
        assertEquals(3_000_000L, calcMaxWithdraw(10_000_000.0))
    }

    @Test
    fun `amountErrorText turns the minimum into indonesian`() {
        assertEquals("Minimum penarikan sebesar Rp 500.000", amountErrorText("Amount must be more than 500000"))
        assertEquals("Saldo tidak cukup", amountErrorText("Saldo tidak cukup"))
    }
}
