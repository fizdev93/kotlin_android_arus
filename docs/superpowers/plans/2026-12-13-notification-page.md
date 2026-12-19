# Halaman Notifikasi Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Halaman Notifikasi (port web `arus_ui_new` `src/pages/Notification`) yang dibuka dari lonceng Beranda dan Saya.

**Architecture:** Fitur baru `feature/notification` dengan pola yang sama seperti `feature/transaction`: satu file API/service/model (`Notification.kt`), ViewModel paginasi (`NotificationViewModel.kt`), layar Compose (`ui/NotificationScreen.kt`). Beranda pindah ke `NotificationService` untuk jumlah belum dibaca dan memuatnya ulang tiap kali kembali tampil.

**Tech Stack:** Kotlin, Jetpack Compose, Hilt, Retrofit + kotlinx.serialization, Coil 3, JUnit4 + kotlinx-coroutines-test.

**Spec:** `docs/superpowers/specs/2026-12-13-notification-page-design.md`

## Global Constraints

- Backend tidak diubah. Endpoint: `GET api/v1/notification?page=N`, `POST api/v1/notification/{id}` (id di-encode oleh Retrofit `@Path`).
- Teks persis: judul "Notifikasi"; "Tidak ada notifikasi"; "Gagal mengambil notifikasi"; "Coba lagi"; label titik merah "Belum dibaca".
- Judul baris: `data.title` → `subject` → "Notifikasi" (string kosong dianggap tidak ada, seperti `||` di web).
- Proyek bukan repo git: langkah commit diganti menjalankan tes.
- Perintah tes: `./gradlew testDevDebugUnitTest` (dari `D:\Dev\Projects\mobile\arus-android`); build: `./gradlew assembleDevDebug`.
- Layar baru tidak menambah dialog/sheet/text field, jadi tidak perlu hook `core/ui/UserActivityReporting.kt`.

## Review Focus

1. `markAsRead` dua kali pada item yang sama (ketuk ganda) → hanya satu POST. (Tes di Task 2.)
2. `markAsRead` gagal (500 / ApiError) → titik tetap hilang, tidak crash, tidak ada pesan. (Tes di Task 2.)
3. Item tanpa `id` → tidak ada POST, tetap bisa dibuka. (Tes di Task 2.)
4. `subject` null/kosong → tujuan `TransactionHistoryRoute`, bukan detail dengan id kosong. (Tes di Task 1.)
5. Item yang ditandai dibaca lalu halaman berikutnya dimuat / retry → tetap tampil dibaca (overlay `readIds` diterapkan ke semua item). (Tes di Task 2.)

---

### Task 1: API, model, service notifikasi

**Files:**
- Create: `app/src/main/java/id/arus/app/feature/notification/Notification.kt`
- Modify: `app/src/main/java/id/arus/app/feature/home/Dashboard.kt` (hapus `NOTIFICATIONS`, `NotificationListApiBody`, `DashboardApi.notifications`, `DashboardService.getUnreadNotificationCount`)
- Modify: `app/src/main/java/id/arus/app/feature/home/HomeViewModel.kt`, `app/src/test/java/id/arus/app/feature/home/HomeViewModelTest.kt`
- Modify: `app/src/main/java/id/arus/app/ui/Routes.kt`
- Test: `app/src/test/java/id/arus/app/feature/notification/NotificationServiceTest.kt`, `app/src/test/java/id/arus/app/ui/RoutesTest.kt`

**Interfaces:**
- Produces:
  - `object NotificationEndpoints { LIST = "api/v1/notification"; MARK_AS_READ = "api/v1/notification/{id}" }`
  - `@Serializable data class NotificationApiItem(id: String? = null, subject: String? = null, @SerialName("subject_type") subjectType: String? = null, data: NotificationData? = null, read: String = "unread", date: String = "")`
  - `@Serializable data class NotificationData(@SerialName("transaction_id") transactionId: String? = null, title: String? = null, body: String? = null, image: String? = null)`
  - `NotificationListApiBody : ApiEnvelope` (pola sama `TransactionHistoryApiBody`) + `payload: List<NotificationApiItem>?`, `current_page`, `total_page`, `count_unread`.
  - `data class AppNotification(id: String?, transactionId: String?, category: String?, read: Boolean, date: String, image: String?, title: String, body: String)` — `image` null bila kosong (layar memakai ikon lonceng).
  - `fun NotificationApiItem.toAppNotification(): AppNotification` (aturan web `toNotification`).
  - `data class NotificationPage(items: List<AppNotification>, currentPage: Int, totalPage: Int, unreadCount: Int)`
  - `interface NotificationApi { suspend fun list(@Query("page") page: Int): Response<NotificationListApiBody>; suspend fun markAsRead(@Path("id") id: String): Response<BasicApiBody> }`
  - `@Singleton class NotificationService(api)`: `suspend fun getList(page: Int): NotificationPage`, `suspend fun getUnreadCount(): Int` (page 1, `count_unread ?: 0`), `suspend fun markAsRead(id: String)`; konstanta `LIST_ERROR = "Gagal mengambil notifikasi"`.
  - `NotificationModule` (Hilt) menyediakan `NotificationApi`.
  - `@Serializable data object NotificationRoute` (web: /notification) di `Routes.kt`.
  - `fun notificationDestination(item: AppNotification): Any` di `Routes.kt` → `TransactionDetailRoute(transactionId)` atau `TransactionHistoryRoute`.
  - `FakeNotificationApi` di `NotificationServiceTest.kt` (dipakai Task 2 dan 3).

- [x] **Step 1: Tulis tes gagal** di `NotificationServiceTest.kt` dengan `FakeNotificationApi` (pola `FakeTransactionApi`: lambda `list`/`markAsRead`, daftar `listPages`, `markedIds`, `companion fun item(id, read = "unread", subject = "TX-$id")`, default 2 item per halaman, `total_page = 2`, `count_unread = 0`):
  - `toAppNotification maps the web rules`: `data.title=""`, `subject="TX-1"` → `title == "TX-1"`; keduanya null → `"Notifikasi"`; `read="read"` → `read == true`; `subject=""` → `transactionId == null`; `data.image=""` → `image == null`; `data=null` → `body == ""`.
  - `getList returns the page and the unread count`: body `current_page=2,total_page=3,count_unread=4` → `NotificationPage(…, 2, 3, 4)`; field kosong → `currentPage == page`, `totalPage == 0`, `unreadCount == 0`.
  - `getUnreadCount reads page 1`: `listPages == listOf(1)`, hasil `count_unread`.
  - `getList failure throws ApiError with the list message`: 500 → `ApiError.message == "Gagal mengambil notifikasi"`.
  - `markAsRead posts the id`: `markedIds == listOf("N-1")`.
  - `RoutesTest`: `notificationDestination` → `TransactionDetailRoute("TX-1")` untuk `transactionId="TX-1"`, `TransactionHistoryRoute` untuk null (Review Focus 4).
- [x] **Step 2:** `./gradlew testDevDebugUnitTest --tests "*NotificationServiceTest" --tests "*RoutesTest"` → FAIL (tidak kompilasi).
- [x] **Step 3:** Implementasi sesuai Interfaces. Hapus bagian notifikasi dari `Dashboard.kt`; `HomeViewModel` menerima `NotificationService` dan `loadUnreadCount` memanggil `notificationService.getUnreadCount()`; perbarui `HomeViewModelTest` (hapus `notifications` dari `FakeDashboardApi`, pakai `FakeNotificationApi` + `NotificationService`).
- [x] **Step 4:** `./gradlew testDevDebugUnitTest` → semua PASS.

### Task 2: NotificationViewModel

**Files:**
- Create: `app/src/main/java/id/arus/app/feature/notification/NotificationViewModel.kt`
- Test: `app/src/test/java/id/arus/app/feature/notification/NotificationViewModelTest.kt`

**Interfaces:**
- Consumes: `NotificationService.getList`, `NotificationService.markAsRead`, `AppNotification`, `FakeNotificationApi` (Task 1).
- Produces:
  - `data class NotificationUiState(items: List<AppNotification> = emptyList(), currentPage: Int = 0, totalPage: Int = 0, pendingPage: Int? = 1, failedPage: Int? = null, readIds: Set<String> = emptySet())` dengan turunan yang sama seperti `TransactionHistoryUiState` (`hasMore`, `initialLoading`, `loadingMore`, `initialError`, `moreError`) plus `val shownItems: List<AppNotification>` = `items` dengan `read = true` untuk id di `readIds`.
  - `@HiltViewModel class NotificationViewModel(service: NotificationService)`: `state: StateFlow<NotificationUiState>`, `fun loadMore()`, `fun retry()` (perilaku sama dengan `TransactionHistoryViewModel`), `fun markAsRead(item: AppNotification)`.
  - `markAsRead`: abaikan bila `id` null, id sudah di `readIds`, atau `item.read`; tambahkan id ke `readIds` sebelum request; request di `viewModelScope`, `ApiError` ditelan (komentar: web hanya log, item tampil belum dibaca lagi pada kunjungan berikutnya).

- [x] **Step 1: Tulis tes gagal** (pola `TransactionViewModelsTest`, `StandardTestDispatcher`):
  - `the first page loads at once and the next one at the list end`: `initialLoading` lalu 2 item, `hasMore`; `loadMore()` → 4 item, `listPages == [1, 2]`.
  - `an empty first page is not an error`: payload kosong, total_page 0 → `items.isEmpty()`, `!initialError`, `!hasMore`.
  - `a failed first page shows the error and retry loads it again`: `initialError`; `retry()` → item muncul, `listPages == [1, 1]`.
  - `a failed next page keeps the list and retry asks for that page`: `moreError`, item tetap 2; `retry()` → `listPages.last() == 2`.
  - `markAsRead hides the dot at once and posts once` (Review Focus 1): dua kali `markAsRead(item)` → `shownItems[0].read`, `markedIds == ["N-1"]`.
  - `a failed markAsRead keeps the item read and does not crash` (Review Focus 2).
  - `an item without id is not posted` (Review Focus 3): `markedIds.isEmpty()`.
  - `an already read item is not posted`.
  - `read ids survive loading the next page` (Review Focus 5): tandai item halaman 1, `loadMore()` → item itu tetap `read` di `shownItems`.
- [x] **Step 2:** `./gradlew testDevDebugUnitTest --tests "*NotificationViewModelTest"` → FAIL.
- [x] **Step 3:** Implementasi sesuai Interfaces.
- [x] **Step 4:** Tes yang sama → PASS.

### Task 3: Layar, navigasi, dan Beranda memuat ulang jumlah belum dibaca

**Files:**
- Create: `app/src/main/java/id/arus/app/feature/notification/ui/NotificationScreen.kt`
- Modify: `app/src/main/java/id/arus/app/ui/ArusAppRoot.kt`
- Modify: `app/src/main/java/id/arus/app/feature/home/HomeScreen.kt`, `HomeViewModel.kt`
- Modify: `README.md`
- Test: `app/src/test/java/id/arus/app/feature/home/HomeViewModelTest.kt`

**Interfaces:**
- Consumes: `NotificationViewModel` (Task 2), `NotificationRoute`, `notificationDestination` (Task 1).
- Produces:
  - `@Composable fun NotificationScreen(onBack: () -> Unit, onOpen: (AppNotification) -> Unit, viewModel: NotificationViewModel = hiltViewModel())` — ketuk baris: `viewModel.markAsRead(item)` lalu `onOpen(item)`.
  - `HomeScreen(..., onNotifications: () -> Unit, ...)`; `HomeViewModel.onNotificationsClick` dihapus.
  - `HomeViewModel.onResumed()`: panggilan pertama diabaikan (init sudah memuat), berikutnya memuat ulang hanya jumlah belum dibaca.

- [x] **Step 1: Tulis tes gagal** di `HomeViewModelTest`:
  - `the first resume does not reload the unread count`: setelah `advanceUntilIdle()`, `onResumed()` → `notificationApi.listPages.size == 1`.
  - `a later resume reloads the unread count`: count awal 3 → ganti fake ke count 1, `onResumed()` dua kali → `state.unreadNotifications == 1`, `listPages.size == 2`.
- [x] **Step 2:** `./gradlew testDevDebugUnitTest --tests "*HomeViewModelTest"` → FAIL.
- [x] **Step 3:** Implementasi `onResumed()`; di `HomeScreen` panggil lewat `LifecycleResumeEffect(viewModel) { viewModel.onResumed(); onPauseOrDispose {} }`; lonceng memanggil `onNotifications`. Tes → PASS.
- [x] **Step 4:** `NotificationScreen`: top bar teks "Notifikasi" + tombol kembali (gaya top bar layar yang sudah ada, mis. `ChangePinScreen`/`AddressListScreen`), tanpa tab bawah. Isi:
  - memuat → spinner di tengah; `initialError` → "Gagal mengambil notifikasi" + tombol "Coba lagi"; kosong → "Tidak ada notifikasi".
  - `LazyColumn` dari `state.shownItems`, key `id ?: "notif-$index"`; baris: `AsyncImage` 40dp (`image`, dengan `error`/`fallback` = painter `IconlyIcons.Notification`), judul semibold 14sp, isi 12sp `maxLines = 2` + ellipsis (hanya bila tidak kosong), tanggal 12sp abu; titik merah 8dp dengan `contentDescription = "Belum dibaca"` bila belum dibaca; padding 20/16dp, garis pemisah abu.
  - akhir daftar terlihat → `loadMore()` (cara yang sama dengan `TransactionHistoryScreen`); `loadingMore` → spinner kecil; `moreError` → "Gagal mengambil notifikasi" + "Coba lagi".
- [x] **Step 5:** `ArusAppRoot`: `composable<NotificationRoute> { NotificationScreen(onBack = { navController.popBackStack() }, onOpen = …) }`. `onOpen`: tujuan `notificationDestination(item)`; untuk `TransactionDetailRoute` → `navigate(…) { launchSingleTop = true }`; untuk `TransactionHistoryRoute` → `navigate` biasa dengan `launchSingleTop = true` (Back kembali ke Notifikasi). Lonceng Beranda dan Saya: `navController.navigate(NotificationRoute) { launchSingleTop = true }`. Hapus `showMessage(HomeViewModel.COMING_SOON)` untuk notifikasi.
- [x] **Step 6:** README: tabel fitur tambah baris Notifikasi; baris Beranda tidak lagi menyebut notifikasi "segera hadir"; "Beda yang disengaja dari web" tambah "Notifikasi: halaman berikutnya dimuat otomatis saat menggulir (web: tombol Selanjutnya)"; "Belum termasuk" hapus "Halaman Notifikasi"; struktur paket tambah `notification`.
- [x] **Step 7:** `./gradlew testDevDebugUnitTest assembleDevDebug` → semua tes PASS, build sukses.
