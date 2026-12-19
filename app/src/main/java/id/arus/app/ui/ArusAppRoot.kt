package id.arus.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import id.arus.app.core.push.PushTarget
import id.arus.app.feature.account.ui.AccountScreen
import id.arus.app.feature.account.ui.ChangePinScreen
import id.arus.app.feature.account.ui.PrivacyScreen
import id.arus.app.feature.account.ui.TermsScreen
import id.arus.app.feature.address.ui.AddressFormScreen
import id.arus.app.feature.address.ui.AddressListScreen
import id.arus.app.feature.auth.forgotpin.ForgotPinScreen
import id.arus.app.feature.auth.login.LoginScreen
import id.arus.app.core.ui.MainTab
import id.arus.app.feature.home.HomeScreen
import id.arus.app.feature.notification.ui.NotificationScreen
import id.arus.app.feature.withdraw.ui.WithdrawScreen
import id.arus.app.feature.transaction.ui.TransactionDetailScreen
import id.arus.app.feature.transaction.ui.TransactionHistoryScreen
import kotlinx.coroutines.launch
import id.arus.app.feature.verification.ui.AddressInfoScreen
import id.arus.app.feature.verification.ui.RegistrationInfoScreen
import id.arus.app.feature.verification.ui.SocialMediaScreen

private const val SESSION_EXPIRED_MESSAGE = "Sesi Anda telah habis. Silakan masuk kembali."
private const val IDLE_LOGGED_OUT_MESSAGE = "Anda telah keluar karena tidak ada aktivitas."

@Composable
fun ArusAppRoot(viewModel: AppViewModel = hiltViewModel()) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val startDestination by viewModel.startDestination.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val idleWarningMs by viewModel.idleWarningRemainingMs.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.sessionExpired.collect {
            if (navController.currentBackStackEntry != null) navController.resetTo(LoginRoute)
            snackbarHostState.showSnackbar(SESSION_EXPIRED_MESSAGE)
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.idleLoggedOut.collect { reason ->
            if (navController.currentBackStackEntry != null) navController.resetTo(LoginRoute)
            if (reason == IdleLogout.TimedOut) snackbarHostState.showSnackbar(IDLE_LOGGED_OUT_MESSAGE)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.onForeground() }
    LaunchedEffect(viewModel) {
        // web: onMessageListener shows the push as an in-app notification.
        viewModel.pushMessages.collect { push ->
            val text = if (push.body.isBlank()) push.title else "${push.title}: ${push.body}"
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(text)
        }
    }

    // A tapped push notification opens once a signed-in user is at Beranda (after the login if needed).
    val pendingPush by viewModel.pendingPush.collectAsStateWithLifecycle()
    val currentEntry by navController.currentBackStackEntryAsState()
    LaunchedEffect(pendingPush, currentEntry) {
        if (pendingPush == null || currentEntry == null) return@LaunchedEffect
        val atHome = runCatching { navController.getBackStackEntry<HomeRoute>() }.isSuccess
        if (!atHome) return@LaunchedEffect
        val target = viewModel.consumePush() ?: return@LaunchedEffect
        navController.navigate(target.route()) {
            // Replace a screen of the same kind: launchSingleTop would keep its old transaction/list.
            when (target) {
                is PushTarget.Transaction -> popUpTo<TransactionDetailRoute> { inclusive = true }
                PushTarget.Notifications -> popUpTo<NotificationRoute> { inclusive = true }
            }
        }
    }

    idleWarningMs?.let { remaining ->
        IdleWarningDialog(remaining, onContinue = viewModel::onIdleContinue, onLogout = viewModel::onIdleLogout)
    }

    // No content insets: each screen handles its own, so the login photo can reach behind the status bar.
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        val start = startDestination
        if (start == null) {
            Box(Modifier.fillMaxSize())
            return@Scaffold
        }
        NavHost(
            navController = navController,
            startDestination = start,
            modifier = Modifier.padding(padding),
        ) {
            // As the web's guards: a verified user goes home, the others to the data verification.
            val afterLogin: (Boolean) -> Unit = { isVerified ->
                navController.resetTo(if (isVerified) HomeRoute else VerificationRoute)
            }
            val toLogin: () -> Unit = { navController.resetTo(LoginRoute) }

            composable<LoginRoute> {
                LoginScreen(
                    onLoggedIn = afterLogin,
                    onForgotPin = { navController.navigate(ForgotPinRoute) { launchSingleTop = true } },
                )
            }
            composable<ForgotPinRoute> {
                ForgotPinScreen(
                    onLoggedIn = afterLogin,
                    onBack = { navController.popBackStack() },
                )
            }
            composable<VerificationRoute> {
                RegistrationInfoScreen(
                    onSaved = { navController.navigate(VerificationAddressRoute) { launchSingleTop = true } },
                    onLoggedOut = toLogin,
                )
            }
            composable<VerificationAddressRoute> {
                AddressInfoScreen(
                    onSaved = { navController.navigate(VerificationSocialRoute) { launchSingleTop = true } },
                    onBack = { navController.popBackStack() },
                    onLoggedOut = toLogin,
                )
            }
            composable<VerificationSocialRoute> {
                SocialMediaScreen(onFinished = { navController.resetTo(HomeRoute) })
            }
            // Bottom tabs: Beranda is the root; Transaksi and Saya sit on top of it, so Back returns home.
            val onTab: (MainTab) -> Unit = { tab ->
                when (tab) {
                    MainTab.Home -> navController.backTo(HomeRoute)
                    MainTab.Transactions -> navController.backTo(TransactionHistoryRoute)
                    MainTab.Profile -> navController.backTo(AccountRoute)
                }
            }
            val showMessage: (String) -> Unit = { message ->
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(message)
                }
            }

            composable<HomeRoute> {
                HomeScreen(
                    onLoggedOut = { navController.resetTo(LoginRoute) },
                    onTransactions = { navController.navigate(TransactionHistoryRoute) { launchSingleTop = true } },
                    onAccount = { navController.navigate(AccountRoute) { launchSingleTop = true } },
                    onNotifications = { navController.navigate(NotificationRoute) { launchSingleTop = true } },
                    onWithdraw = { navController.navigate(WithdrawRoute) { launchSingleTop = true } },
                )
            }
            composable<WithdrawRoute> {
                WithdrawScreen(
                    onBack = { navController.popBackStack() },
                    // Back from Transaksi returns to Beranda, as the other tabs.
                    onTransactions = {
                        navController.navigate(TransactionHistoryRoute) {
                            popUpTo<HomeRoute>()
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable<NotificationRoute> {
                NotificationScreen(
                    onBack = { navController.popBackStack() },
                    // Back from the transaction returns to the list (web: state.from).
                    onOpen = { item -> navController.navigate(notificationDestination(item)) { launchSingleTop = true } },
                )
            }
            composable<TransactionHistoryRoute> {
                TransactionHistoryScreen(
                    onOpen = { id -> navController.navigate(TransactionDetailRoute(id)) { launchSingleTop = true } },
                    onTab = onTab,
                )
            }
            composable<TransactionDetailRoute> {
                TransactionDetailScreen(onBack = { navController.popBackStack() }, onTab = onTab)
            }
            composable<AccountRoute> {
                AccountScreen(
                    onAddress = { navController.navigate(AddressListRoute) { launchSingleTop = true } },
                    onChangePin = { navController.navigate(ChangePinRoute) { launchSingleTop = true } },
                    onTerms = { navController.navigate(TermsRoute) { launchSingleTop = true } },
                    onPrivacy = { navController.navigate(PrivacyRoute) { launchSingleTop = true } },
                    onNotifications = { navController.navigate(NotificationRoute) { launchSingleTop = true } },
                    onLoggedOut = toLogin,
                    onTab = onTab,
                )
            }
            composable<ChangePinRoute> {
                ChangePinScreen(
                    onBack = { navController.popBackStack() },
                    // web: message.success, then navigate('/account').
                    onChanged = { message ->
                        navController.backTo(AccountRoute)
                        showMessage(message)
                    },
                    onTab = onTab,
                )
            }
            composable<AddressListRoute> {
                AddressListScreen(
                    onBack = { navController.popBackStack() },
                    onAdd = { navController.navigate(AddressFormRoute()) { launchSingleTop = true } },
                    onEdit = { id -> navController.navigate(AddressFormRoute(id)) { launchSingleTop = true } },
                )
            }
            composable<AddressFormRoute> {
                AddressFormScreen(onClose = { navController.popBackStack() })
            }
            composable<TermsRoute> {
                TermsScreen(onBack = { navController.popBackStack() })
            }
            composable<PrivacyRoute> {
                PrivacyScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}

/** Goes back to [route] when it is on the back stack, otherwise opens it on top. */
private fun NavHostController.backTo(route: Any) {
    if (!popBackStack(route, inclusive = false)) navigate(route) { launchSingleTop = true }
}

/** Opens [route] with an empty back stack, so Back leaves the app instead of returning. */
private fun NavHostController.resetTo(route: Any) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}
