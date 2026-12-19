# Push Notification Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** Push notification FCM di Android, aktif otomatis bila `app/google-services.json` ada.
**Architecture:** paket `core/push`: abstraksi `PushTokenSource` (impl Firebase yang aman tanpa konfigurasi), `PushRegistration` (kirim token ke backend), `PushTarget` + `PushOpenRequests` (tujuan saat notifikasi diketuk), `PushEvents` (push saat aplikasi di depan), `ArusMessagingService`. Beranda memicu registrasi, meminta izin, dan memuat ulang angka lonceng saat push masuk.
**Tech Stack:** Firebase BoM 33.7.0 (`firebase-messaging`), plugin `com.google.gms.google-services` 4.4.2, `androidx.lifecycle:lifecycle-process`.
**Spec:** `docs/superpowers/specs/2026-12-14-push-notification-design.md`

## Global Constraints
- Tanpa `google-services.json`: build sukses, tidak ada crash, tidak ada panggilan Firebase.
- Endpoint: `POST api/v1/notification/send-token-firebase` body `{"token": "...", "type_device": "android"}`.
- Gradle butuh `JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"`. Tes: `./gradlew testDevDebugUnitTest`; build: `./gradlew assembleDevDebug`. Bukan repo git: tidak ada commit.

## Review Focus
1. Firebase tidak terinisialisasi (tanpa json) → `token()` null, `delete()` no-op, tidak crash. (Task 1, guard di `FirebasePushTokenSource`; dicek di emulator.)
2. Kirim token gagal (500/jaringan) → diabaikan, Beranda tetap jalan. (Task 1 test.)
3. Token baru datang saat tidak login → tidak dikirim. (Task 1 test.)
4. Push diketuk saat belum login → tujuan tertunda dibuka setelah Beranda; logout membuangnya. (Task 2.)
5. `click_action` aneh / id kosong → ke Notifikasi, bukan detail kosong. (Task 2 test.)

---

### Task 1: Gradle, token, registrasi
**Files:** `gradle/libs.versions.toml`, `build.gradle.kts`, `app/build.gradle.kts`; create `app/src/main/java/id/arus/app/core/push/PushTokens.kt`, `PushRegistration.kt`; modify `feature/notification/Notification.kt`, `NotificationServiceTest.kt` (fake); test `app/src/test/java/id/arus/app/core/push/PushRegistrationTest.kt`.
**Interfaces (produces):**
- `interface PushTokenSource { suspend fun token(): String?; fun delete() }` + `PushTokenSource.None`; `class FirebasePushTokenSource @Inject constructor(@ApplicationContext ctx)` (guard `FirebaseApp.getApps(ctx).isNotEmpty()`; `token()` = `FirebaseMessaging.getInstance().token.await()` dalam try/catch → null; `delete()` = `deleteToken()` tanpa menunggu).
- `@Serializable data class SendTokenBody(val token: String, @SerialName("type_device") val typeDevice: String = "android")`; `NotificationApi.sendFirebaseToken(@Body body): Response<BasicApiBody>`; `NotificationService.sendFirebaseToken(token: String)`.
- `@Singleton class PushRegistration @Inject constructor(tokens: PushTokenSource, service: NotificationService, sessionStore: SessionStore)`: `suspend fun register()` (token null → stop; ApiError ditelan), `suspend fun onNewToken(token: String)` (kirim hanya bila `session.isLoggedIn`).
- Hilt `PushModule` bind `PushTokenSource`.
- [x] Tes gagal: `register sends the token as android`, `register without a token sends nothing`, `a failed send is ignored`, `a new token is sent only when logged in`.
- [x] RED → implementasi → GREEN; `assembleDevDebug` sukses tanpa json.

### Task 2: Tujuan saat diketuk + logout
**Files:** create `core/push/PushTarget.kt`; modify `MainActivity.kt`, `ui/Routes.kt`, `ui/ArusAppRoot.kt`, `feature/auth/AuthService.kt`; tests `core/push/PushTargetTest.kt`, `feature/auth/AuthServiceTest.kt`.
**Interfaces:**
- `sealed interface PushTarget { data class Transaction(val id: String); data object Notifications }`; `fun pushTargetFrom(data: Map<String, String?>): PushTarget?` — null bila bukan intent push (tidak ada `google.message_id` maupun `arus_push`); `transaction_id` tak kosong → Transaction; `click_action` cocok `/transaction-history/detail/{id}` → Transaction (id di-decode); selain itu Notifications.
- `@Singleton class PushOpenRequests @Inject constructor()`: `val pending: StateFlow<PushTarget?>`, `fun open(t)`, `fun consume(): PushTarget?`, `fun clear()`.
- `fun PushTarget.route(): Any` di `Routes.kt` → `TransactionDetailRoute(id)` / `NotificationRoute`.
- `AuthService` param tambahan `pushTokens: PushTokenSource = PushTokenSource.None`; `clearLocalSession()` memanggil `pushTokens.delete()`.
- [x] Tes: parsing (transaction_id, click_action, encoded id, kosong/aneh → Notifications, bukan push → null); `consume` mengosongkan; `logout deletes the push token`.
- [x] MainActivity: `onCreate`/`onNewIntent` → `pushTargetFrom(extras)` → `open`. AppRoot: bila ada `pending` dan back stack berisi `HomeRoute` → navigate `route()` lalu consume; saat ke Login karena logout/sesi habis → `clear()`.

### Task 3: Service, foreground, izin, Beranda
**Files:** create `core/push/ArusMessagingService.kt`, `core/push/PushEvents.kt`, `res/drawable/ic_notification.xml`; modify `AndroidManifest.xml`, `ArusApp.kt` (channel `arus_default` "Notifikasi"), `ui/ArusAppRoot.kt`, `feature/home/HomeViewModel.kt`, `HomeScreen.kt`, `README.md`; test `HomeViewModelTest`.
**Interfaces:**
- `data class PushMessage(val title: String, val body: String)`; `@Singleton class PushEvents`: `messages: SharedFlow<PushMessage>`, `fun emit(m)`.
- Service (`@AndroidEntryPoint`): `onNewToken` → `PushRegistration.onNewToken`; `onMessageReceived`: judul/isi dari `notification` atau `data.title/body`; app di depan (`ProcessLifecycleOwner` ≥ STARTED) → `PushEvents.emit`; selain itu tampilkan notifikasi sendiri (PendingIntent ke MainActivity dengan data + `arus_push=1`).
- `interface PushPermissionStore { fun asked(): Boolean; fun markAsked() }` + impl prefs "push".
- HomeViewModel: init → `pushRegistration.register()`; collect `pushEvents.messages` → `loadUnreadCount()`; `HomeUiState.askNotificationPermission` (awal `!asked()`); `onNotificationPermissionAsked()`.
- HomeScreen: bila `askNotificationPermission` && SDK ≥ 33 && belum granted → minta izin; lalu `onNotificationPermissionAsked()`.
- AppRoot: collect `PushEvents.messages` → snackbar.
- [x] Tes: `home registers the push token`, `a push reloads the unread count`, `the permission is asked once`.
- [x] RED → GREEN; full suite + `assembleDevDebug`; README.
