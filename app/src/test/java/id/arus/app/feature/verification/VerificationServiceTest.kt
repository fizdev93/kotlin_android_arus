package id.arus.app.feature.verification

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import retrofit2.Response

class VerificationServiceTest {
    private val api = FakeVerificationApi()
    private val service = VerificationService(api)

    @Test
    fun `the submission reads account activation status`() = runTest {
        api.submissionStatus = {
            Response.success(
                SubmissionStatusApiBody(
                    payload = buildJsonObject {
                        put("status", "Approved")
                        put("account_activation_status", "active")
                    },
                ),
            )
        }
        val submission = service.getSubmission()

        assertEquals("approved", submission.status)
        assertEquals("active", submission.accountActivationStatus)
    }

    @Test
    fun `an empty activation status is none`() = runTest {
        api.submissionStatus = {
            Response.success(
                SubmissionStatusApiBody(payload = buildJsonObject { put("status", "approved"); put("account_activation_status", "") }),
            )
        }
        assertNull(service.getSubmission().accountActivationStatus)
    }
}
