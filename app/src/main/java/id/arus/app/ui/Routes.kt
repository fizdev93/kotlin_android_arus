package id.arus.app.ui

import id.arus.app.core.push.PushTarget
import id.arus.app.feature.notification.AppNotification
import kotlinx.serialization.Serializable

@Serializable
data object LoginRoute

/** Lupa PIN (web: /forgot-password); opened from the login, Back returns to it. */
@Serializable
data object ForgotPinRoute

/** Data verification of a user who is not verified yet (web: /verification, /address, /social-media). */
@Serializable
data object VerificationRoute

@Serializable
data object VerificationAddressRoute

@Serializable
data object VerificationSocialRoute

@Serializable
data object HomeRoute

/** Transaksi tab (web: /transaction-history). */
@Serializable
data object TransactionHistoryRoute

/** web: /transaction-history/detail/:transaction_id. */
@Serializable
data class TransactionDetailRoute(val id: String)

/** Tarik Gaji (web: /withdraw). */
@Serializable
data object WithdrawRoute

/** web: /notification. */
@Serializable
data object NotificationRoute

/** Where a tapped notification goes: its transaction, or the history when it has none. */
fun notificationDestination(item: AppNotification): Any =
    item.transactionId?.let(::TransactionDetailRoute) ?: TransactionHistoryRoute

/** The screen a tapped push notification opens. */
fun PushTarget.route(): Any = when (this) {
    is PushTarget.Transaction -> TransactionDetailRoute(id)
    PushTarget.Notifications -> NotificationRoute
}

/** Saya tab (web: /account). */
@Serializable
data object AccountRoute

/** web: /account/change-password. */
@Serializable
data object ChangePinRoute

/** web: /account/address. */
@Serializable
data object AddressListRoute

/** The add / edit address form (web: the AddressForm drawer); [id] is null for a new address. */
@Serializable
data class AddressFormRoute(val id: String? = null)

/** web: /terms-of-service. */
@Serializable
data object TermsRoute

/** web: /privacy-policy. */
@Serializable
data object PrivacyRoute
