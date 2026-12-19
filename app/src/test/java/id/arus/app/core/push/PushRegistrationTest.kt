package id.arus.app.core.push

import id.arus.app.core.session.SessionStore
import id.arus.app.feature.auth.FakeDataStore
import id.arus.app.feature.notification.FakeNotificationApi
import id.arus.app.feature.notification.NotificationService
import id.arus.app.feature.notification.SendTokenBody
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A token source whose token each test sets. */
class FakePushTokenSource(var current: String? = "fcm-token") : PushTokenSource {
    var deletes = 0

    override suspend fun token(): String? = current

    override suspend fun delete() {
        deletes++
    }
}

class PushRegistrationTest {

    private val tokens = FakePushTokenSource()
    private val api = FakeNotificationApi()
    private val sessionStore = SessionStore(FakeDataStore())
    private val registration = PushRegistration(tokens, NotificationService(api), sessionStore)

    @Test
    fun `register sends the token as android`() = runTest {
        registration.register()
        assertEquals(listOf(SendTokenBody(token = "fcm-token", typeDevice = "android")), api.sentTokens)
    }

    @Test
    fun `register without a token sends nothing`() = runTest {
        tokens.current = null // No google-services.json, or Firebase failed.
        registration.register()
        assertTrue(api.sentTokens.isEmpty())
    }

    @Test
    fun `a failed send is ignored`() = runTest {
        api.sendToken = { FakeNotificationApi.failure() }
        registration.register() // Does not throw.
        assertEquals(1, api.sentTokens.size)
    }

    @Test
    fun `a new token is sent only when logged in`() = runTest {
        registration.onNewToken("new-1")
        assertTrue(api.sentTokens.isEmpty())

        sessionStore.onLoggedIn(phoneNumber = "08123", isVerified = true)
        registration.onNewToken("new-2")
        assertEquals(listOf("new-2"), api.sentTokens.map { it.token })
    }
}

/** Remembers the permission request in memory, shared by every view model of a test. */
class InMemoryPushPermissionStore : PushPermissionStore {
    private var asked = false
    override fun asked(): Boolean = asked
    override fun markAsked() {
        asked = true
    }
}
