package id.arus.app.core.session

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(name = "session")

data class Session(
    val phoneNumber: String?,
    val isVerified: Boolean,
    val paymentGateway: String?,
    val clientApproval: Boolean,
) {
    val isLoggedIn: Boolean get() = phoneNumber != null
}

/**
 * The non-secret markers the web keeps in readable cookies (AuthLib): who is signed in and their
 * routing flags. The tokens themselves live only in the encrypted cookie jar.
 */
@Singleton
class SessionStore internal constructor(private val dataStore: DataStore<Preferences>) {

    @Inject
    constructor(@ApplicationContext context: Context) : this(context.sessionDataStore)

    val session: Flow<Session> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs ->
            Session(
                phoneNumber = prefs[PHONE_NUMBER],
                isVerified = prefs[IS_VERIFIED] ?: false,
                paymentGateway = prefs[PAYMENT_GATEWAY],
                clientApproval = prefs[CLIENT_APPROVAL] ?: false,
            )
        }
        .distinctUntilChanged()

    val isLoggedIn: Flow<Boolean> = session.map { it.isLoggedIn }.distinctUntilChanged()

    /** One write, so a failure leaves no half-saved session. Missing account flags are forgotten. */
    suspend fun onLoggedIn(
        phoneNumber: String,
        isVerified: Boolean,
        paymentGateway: String? = null,
        clientApproval: Boolean? = null,
    ) {
        dataStore.edit {
            it[PHONE_NUMBER] = phoneNumber
            it[IS_VERIFIED] = isVerified
            if (paymentGateway != null) it[PAYMENT_GATEWAY] = paymentGateway else it.remove(PAYMENT_GATEWAY)
            if (clientApproval != null) it[CLIENT_APPROVAL] = clientApproval else it.remove(CLIENT_APPROVAL)
        }
    }

    suspend fun setVerified(isVerified: Boolean) {
        dataStore.edit { it[IS_VERIFIED] = isVerified }
    }

    suspend fun setPaymentGateway(gateway: String) {
        dataStore.edit { it[PAYMENT_GATEWAY] = gateway }
    }

    suspend fun setClientApproval(approved: Boolean) {
        dataStore.edit { it[CLIENT_APPROVAL] = approved }
    }

    suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private companion object {
        val PHONE_NUMBER = stringPreferencesKey("user_phone_number")
        val IS_VERIFIED = booleanPreferencesKey("has_verify")
        val PAYMENT_GATEWAY = stringPreferencesKey("payment_gateway")
        val CLIENT_APPROVAL = booleanPreferencesKey("client_approval")
    }
}
