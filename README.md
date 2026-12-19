# ARUS Android (Kotlin)

Aplikasi Android ARUS (rebuild dari web). Sudah berisi **Fondasi** (arsitektur, koneksi API,
penanganan token/sesi, tema ARUS) serta fitur Login, Lupa PIN, Verifikasi Data, Beranda,
Transaksi, Tarik Gaji (termasuk Saridana), Notifikasi, Saya, logout otomatis, dan push notification.
Perilakunya meniru web `arus_ui_new` supaya backend tidak perlu diubah.
Aplikasi ini hanya untuk brand ARUS (SPSI sudah dihapus).

> Build dari command line butuh JDK 17. Kalau `java` di PATH masih versi lama, pakai JDK bawaan
> Android Studio: `$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"` (PowerShell).

## Isi

| Bagian | Lokasi | Keterangan |
|---|---|---|
| Environment | `core/config`, `app/build.gradle.kts` | Flavor `dev`/`prod`. Host API per environment ada di `AppEnv`. Logo dan ikon ada di `src/main/res/drawable-nodpi`. |
| Koneksi API | `core/network` | Retrofit + OkHttp + kotlinx.serialization. `unwrap()` dan `ApiError` sama dengan `src/http/unwrap.ts` dan `errors.ts` di web, termasuk `error_code` yang bisa berupa string, angka, atau tidak ada. |
| Sesi & token | `core/network/cookie`, `TokenRefreshAuthenticator`, `core/session` | Backend menyimpan token di cookie httpOnly. Aplikasi ini menyimpan cookie tersebut secara terenkripsi (AES-GCM, kuncinya di Android Keystore). Saat dapat 401, aplikasi refresh sekali lalu mengulang request, sama seperti interceptor axios di web. |
| Tema | `core/ui/theme` | Material 3 dengan warna ARUS (`ArusColors`, sama dengan web). |
| Navigasi | `ui/` | Navigation Compose dengan route bertipe (`Routes.kt`). Tab bawah: Beranda, Transaksi, Saya; Beranda jadi root sehingga Back dari tab lain kembali ke Beranda. Kalau sesi habis, pengguna diarahkan ke login dan muncul pesan. |
| Login | `feature/auth/login` | Tampilan dan langkah sama dengan web (`arus_ui_new` `src/pages/Login`): nomor HP → `api/v1/user/check` → bottom sheet PIN untuk pengguna terdaftar. Pengguna baru (`20A`): sheet OTP 4 digit (`otp/validate`, kirim ulang via `otp/resend` setelah hitung mundur 90 detik) → sheet Buat Kode PIN (`auth/create-password`) → langsung login dengan PIN baru. |
| Lupa PIN | `feature/auth/forgotpin` | Sama dengan web `/forgot-password`: nomor HP → `auth/forgot-password` → sheet OTP (`forgot-password/verify`, kirim ulang dengan `reason=reset-password`) → sheet Buat PIN Baru (`forgot-password/create-pin` dengan token dari verify) → langsung login. Komponen tampilan dipakai bersama dengan Login di `feature/auth/ui`. |
| Verifikasi Data | `feature/verification` | Setelah login, pengguna yang belum terverifikasi (flag `is_verified` dari login, atau dari `api/v1/account`) wajib melewati verifikasi seperti web `/verification`: (1) data diri (`verification/user-info` → `verification/save`, cek `email/check`; pendidikan dan nama ibu kandung hanya untuk gateway `saridana_api`), (2) alamat (`verification/address-info` → `verification/save-address`; kode pos 5 digit mengisi provinsi–kelurahan lewat `location/geocoding-by-postal-code-v2`; `submit-application` dikirim untuk Saridana atau status `draft`), (3) ajakan follow Instagram, lalu Beranda. Seperti di web, status terverifikasi hanya disimpan di perangkat; selama belum selesai, aplikasi selalu dibuka di halaman verifikasi. |
| Beranda | `feature/home` | Sama dengan web `src/pages/Dashboard`: kartu profil dan saldo (`api/v1/account`, `account/balance-attribute`), menu fitur (`features/list`), banner (`banner`), jumlah notifikasi belum dibaca (`notification`, dimuat ulang setiap kali Beranda tampil lagi), status penarikan (`withdraw/check-user-withdrawal-status`), dan peringatan status pengajuan (dicek ulang dengan backoff 5–60 detik selama masih direview). Semua dimuat paralel dan bisa pull-to-refresh. Fitur penarikan saldo tanpa KYC terverifikasi menampilkan dialog KYC, dengan KYC terverifikasi membuka Tarik Gaji; saldo dimuat ulang setiap kali Beranda tampil lagi. Fitur lain dan halaman KYC masih menampilkan "Fitur ini segera hadir di aplikasi". |
| Transaksi | `feature/transaction` | Sama dengan web `/transaction-history`: daftar riwayat berhalaman (`account/transaction-history?page=`, halaman berikutnya dimuat saat scroll sampai bawah, bisa coba lagi kalau gagal) dan detail (`account/transaction-history/{id}`) untuk penarikan, pinjaman, tagihan, dan belanja. Pesanan belanja bisa diselesaikan lewat "Selesaikan Pesanan" (`account/transaction/{id}/confirm`), lalu detail dimuat ulang. Label dan warna status mengikuti `getStatusBadge` di web. |
| Tarik Gaji | `feature/withdraw` | Sama dengan web `/withdraw`: gauge siklus gaji, jumlah penarikan (field + slider, awalnya `calcMaxWithdraw` dari saldo, dicek `withdraw/validate-amount` 1,2 detik setelah berhenti menggeser/mengetik), alasan dengan pilihan dari `withdraw/reason`, lalu `withdraw/inquiry` → sheet "Konfirmasi Tarik Gaji" (biaya, rekening) → dialog "Konfirmasi & Persetujuan" (HTML dari backend) → PIN (`auth/pin/check`; apply hanya setelah PIN benar) → `withdraw/apply` → dialog sukses → tab Transaksi. Form nonaktif bila `withdrawal_access` false; `alert` dari saldo ditampilkan di atas. **Saridana** (`payment_gateway` `saridana_api`): status pengajuan review/rejected → kembali ke Beranda; pengguna baru membuka akun dulu (`withdraw/openAccount`, lalu status pengajuan dicek sampai akun aktif); pengajuan yang belum selesai tampil sebagai banner dengan "Lanjutkan" (`getUrlconfirmSaridana`, batal → `withdraw/reject`); apply membuka halaman Saridana untuk konfirmasi. Halaman Saridana tampil di WebView hampir layar penuh, menutupnya ditanya "Batalkan pengajuan?" dulu. Status penarikan dicek ulang (5–60 detik) selama masih diproses. |
| Notifikasi | `feature/notification` | Sama dengan web `/notification`, dibuka dari lonceng di Beranda dan Saya: daftar berhalaman (`notification?page=`) dengan gambar, judul, isi, tanggal, dan titik merah untuk yang belum dibaca. Ketuk notifikasi → ditandai dibaca (`POST notification/{id}`, titik langsung hilang; kalau gagal tidak ada pesan, seperti web) → buka detail transaksinya, atau daftar Transaksi kalau tidak ada transaksi. Back dari sana kembali ke Notifikasi. |
| Saya | `feature/account`, `feature/address`, `feature/location` | Sama dengan web `/account`: kartu profil, Alamat Saya (`account/address`: daftar, tambah/ubah, hapus, alamat utama; titik peta → `location/geocoding` mengisi provinsi–kelurahan; daftar wilayah dari `location/province|city|region|town`), Ubah PIN (`auth/change-password-token` → `auth/change-password`), Ketentuan Layanan, Privasi & Kebijakan, dan Keluar. |
| Logout otomatis | `core/session/IdleLogout.kt`, `ui/AppViewModel`, `ui/IdleWarningDialog` | Sama dengan web `IdleLogoutGuard`/`useIdleLogout`: berjalan selama pengguna yang sudah terverifikasi masuk. Setiap sentuhan/tombol (`MainActivity.dispatchTouchEvent`/`dispatchKeyEvent`), sentuhan di dialog/sheet (`Modifier.reportsUserActivity()`), dan ketikan di field teks (`reportingUserActivity`, karena keyboard HP tidak lewat Activity) mengulang hitungan; lihat `core/ui/UserActivityReporting.kt`. Dialog, sheet, atau field teks baru di halaman yang butuh login harus memakai salah satunya. 2 menit sebelum batas muncul dialog "Sesi Akan Berakhir" (Lanjutkan Sesi / Keluar); setelah 15 menit tanpa aktivitas, aplikasi logout (`auth/logout/cookie`) dan kembali ke login. |
| Push notification | `core/push` | Sama dengan web (`helpers/firebase.ts`, Dashboard): aktif kalau `app/google-services.json` ada (lihat *Push notification* di bawah). Beranda meminta izin notifikasi sekali (Android 13+) dan mengirim token FCM ke `POST notification/send-token-firebase` (`type_device: "android"`) setiap kali dibuka; token baru juga dikirim bila sedang login. Push saat aplikasi terbuka → snackbar dan angka lonceng dimuat ulang; saat di latar → notifikasi sistem. Ketuk → detail transaksi (`transaction_id`, atau `click_action` `/transaction-history/detail/{id}`), selain itu halaman Notifikasi; kalau belum login, dibuka setelah login sampai Beranda. Logout menghapus token di perangkat. |
| Unit test | `app/src/test` | Envelope API, `unwrap`, cookie jar, penyimpanan cookie terenkripsi, refresh token (MockWebServer), serta layanan dan ViewModel Tarik Gaji (termasuk pesan Saridana), ViewModel Login, Lupa PIN, Verifikasi, Beranda, Transaksi, Notifikasi, push notification, Saya, Alamat, dan logout otomatis. |

## Menjalankan

1. Buka folder ini di Android Studio (versi Ladybug atau lebih baru).
2. Pilih build variant, misalnya `devDebug` atau `prodDebug`.
3. Jalankan di emulator atau HP.
4. Unit test: `./gradlew testDevDebugUnitTest`
5. APK dev dari command line: `./gradlew assembleDevDebug` (hasilnya di
   `app/build/outputs/apk/dev/debug/`). `google-services.json` dan Maps API key tidak wajib untuk build.

## Mengatur endpoint API

- **Host per environment:** `core/config/AppEnv.kt` (`DEV` → `https://dev-app.arus.id/`,
  `PROD` → `https://app.arus.id/`). Harus diakhiri `/`.
- **Path endpoint:** `core/network/SessionEndpoints.kt`, objek `XxxEndpoints` di tiap fitur
  (mis. `feature/auth/AuthEndpoints.kt`, `DashboardEndpoints`, `TransactionEndpoints`, `WithdrawEndpoints`, `NotificationEndpoints`, `LocationEndpoints`), dan anotasi
  `@GET`/`@POST` di interface `XxxApi`. Tulis tanpa `/` di depan (`api/v1/...`).
- **Backend lokal (dev saja):** lihat di bawah.

Untuk memakai backend lokal di build dev, tambahkan baris ini ke `local.properties`
(`10.0.2.2` adalah alamat komputer kamu dari dalam emulator):

```
arus.apiBaseUrl=http://10.0.2.2:8080/
```

Build `prod` selalu mengabaikan pengaturan ini. Kalau memakai HP sungguhan, pakai IP komputer di
jaringan lokal dan tambahkan IP itu ke `src/dev/res/xml/network_security_config.xml`
(HTTP biasa diblokir selain untuk `10.0.2.2` dan `localhost`).

**Logout otomatis (dev saja):** untuk mencoba tanpa menunggu 15 menit, perpendek waktunya di
`local.properties` (milidetik; build `prod` selalu memakai 15 menit dan peringatan 2 menit):

```
arus.idleTimeoutMs=60000
arus.idleWarningMs=20000
```

**Google Maps (peta di form alamat):** butuh API key Android dengan *Maps SDK for Android* dan
*Places API (New)* aktif. Simpan di `local.properties` (jangan di-commit):

```
arus.mapsApiKey=AIza...
```

atau di environment variable `MAPS_API_KEY` (untuk CI). Tanpa key, peta menampilkan
"Map gagal dimuat." seperti web, tapi tombol lokasi tetap mengisi alamat lewat backend.

**Push notification (Firebase):** taruh `google-services.json` dari Firebase Console di `app/`
(jangan di-commit). File itu harus berisi aplikasi Android `id.arus.app` dan `id.arus.app.dev`.
Plugin `google-services` hanya dipasang kalau file itu ada, jadi tanpa file build tetap jalan dan
push tidak aktif (izin tetap ditanyakan, tapi tidak ada token yang dikirim). Untuk mencoba tanpa
server, ketukan notifikasi bisa ditiru:
`adb shell am start -n id.arus.app.dev/id.arus.app.MainActivity --es google.message_id 1 --es transaction_id <ID>`.

## Yang perlu dikonfirmasi tim

- **Push notification.** Backend perlu mengirim push ke token dengan `type_device` `android`, dan
  menaruh `transaction_id` (atau `click_action`) di `data` supaya ketukan membuka transaksinya.
  Pesan berisi `notification` ditampilkan oleh sistem saat aplikasi di latar; pesan data-only
  ditampilkan aplikasi dari `data.title`/`data.body`.
- **Saridana belum diuji dengan akun sungguhan.** Di web halaman Saridana dibuka di iframe dan
  mengabarkan hasilnya lewat `postMessage` ke halaman induk. Di Android halaman itu dibuka di WebView
  (tidak ada halaman induk), dan hasilnya ditangkap dengan skrip yang membungkus `window.postMessage`
  (`feature/withdraw/Saridana.kt`), hanya dari origin URL Saridana. Perlu dicoba: (1) halaman mau
  tampil di luar iframe, (2) tipe pesan `SARIDANA_*` sampai ke aplikasi, (3) kamera/mikrofon (bila
  dipakai) berjalan. Kalau Saridana menolak, perlu URL/mode khusus aplikasi dari Saridana.
- **Host API per env.** Saat ini diisi `https://dev-app.arus.id/` dan `https://app.arus.id/`,
  dengan asumsi API dilayani dari host yang sama seperti web. Ubah di `core/config/AppEnv.kt`
  kalau API punya host sendiri.
- **Endpoint `/v1/...`.** Di web, sebagian endpoint memakai `/v1/...` yang di-rewrite proxy ke
  `/api/v1/...`. Di Android semua endpoint ditulis langsung sebagai `api/v1/...`.
- **Cookie untuk aplikasi mobile.** Pastikan backend tetap mengirim `Set-Cookie` ke klien non-browser,
  dan cookie `Secure` hanya dipakai lewat HTTPS. Kalau backend punya mode bearer token untuk mobile,
  cukup bagian cookie jar yang diganti.
- **Application ID.** `id.arus.app` (build dev diberi akhiran `.dev`).
- **Ikon launcher adaptif.** Belum dibuat: sementara memakai ikon PNG dari web. Font Poppins sudah
  dibundel di `res/font` (lisensi OFL di `assets/licenses/poppins_OFL.txt`).
- **Versi library.** Versi di `gradle/libs.versions.toml` adalah versi stabil yang sudah lama dipakai.
  Naikkan lewat Android Studio sebelum mulai mengerjakan fitur.

## Beda yang disengaja dari web

- Kalau refresh token gagal karena **jaringan** (offline) atau **error server** (5xx), sesi tidak
  diakhiri; request dianggap gagal saja. Sesi hanya diakhiri kalau backend menolak refresh (4xx).
  Di web, kegagalan apa pun langsung logout.
- **Logout otomatis:** teks dialog berbahasa Indonesia dan menampilkan sisa waktu sebenarnya
  (teks web selalu "1 menit" walau peringatan muncul 2 menit sebelumnya). Setelah logout karena
  tidak aktif, login menampilkan pesan "Anda telah keluar karena tidak ada aktivitas." Waktu saat
  aplikasi di latar belakang atau HP tidur tetap dihitung: saat aplikasi dibuka lagi dan batas sudah
  lewat, pengguna langsung logout. Berbeda dengan web, waktu aktivitas terakhir disimpan saat
  aplikasi ke latar belakang (`MainActivity.onStop`), jadi menutup aplikasi (Back, atau proses
  ditutup sistem) tidak mengulang hitungan; hitungan hanya diulang saat login.
- **Tarik Gaji:** judul halaman "Tarik Gaji" (web: "Withdraw"). Kalau backend menjawab `20RESUME`
  tanpa URL Saridana, aplikasi mengambil URL lewat `getUrlconfirmSaridana` lalu membukanya (web tidak
  membuka apa pun). Halaman "Withdraw Result" (`/withdraw/result/...`) tidak dibuat karena di web tidak
  ditautkan dari mana pun.
- **Notifikasi:** halaman berikutnya dimuat otomatis saat scroll sampai bawah, sama seperti Transaksi
  (web memakai tombol "Selanjutnya"). Halaman ini tidak menampilkan tab bawah karena bukan tab.
- Backup Android dimatikan (`allowBackup=false`) supaya data sesi tidak ikut tersalin ke perangkat lain.

## Belum termasuk (tahap berikutnya)

- Alur KYC (kamera), dan halaman fitur lain di menu Beranda (belanja, tagihan, dll.).
- Fitur lain sesuai timeline di whiteboard.
- CI (build dan test otomatis) serta penandatanganan rilis.

## Struktur paket

```
id.arus.app
├── ArusApp, MainActivity
├── core
│   ├── config      AppEnv (host API), AppConfig (dari BuildConfig)
│   ├── network     ApiEnvelope, ApiError, unwrap, interceptor, authenticator, NetworkModule
│   │   └── cookie  PersistentCookieJar, EncryptedCookieStore, CookieCipher, KeystoreCipher
│   ├── push        PushRegistration, PushTokenSource (FCM), PushTarget, PushEvents, ArusMessagingService
│   ├── session     SessionStore (DataStore), SessionEvents, IdleLogout (UserActivity, IdleWatch)
│   └── ui/theme    ArusTheme, ArusColors, Poppins
├── feature
│   ├── auth          AuthApi, AuthService, login/, forgotpin/, ui/
│   ├── verification  data diri, alamat, ajakan Instagram
│   ├── home          Beranda (Dashboard API, HomeViewModel, HomeScreen)
│   ├── transaction   riwayat & detail transaksi
│   ├── withdraw      Tarik Gaji, alur Saridana (WithdrawService, WithdrawViewModel, SaridanaWebPage)
│   ├── notification  daftar notifikasi, tandai dibaca
│   ├── account       Saya, Ubah PIN, Ketentuan Layanan, Privasi
│   ├── address       Alamat Saya, form alamat, MapPicker
│   └── location      API wilayah & geocoding (dipakai verifikasi dan alamat)
└── ui              ArusAppRoot, AppViewModel, Routes, IdleWarningDialog
```

Pola untuk fitur baru: `feature/<nama>/` berisi `XxxApi` (Retrofit), tipe respons yang
mengimplementasikan `ApiEnvelope`, `XxxService` yang memanggil `unwrap { api.xxx() }` lalu
memetakan hasilnya ke tipe aplikasi, serta `XxxViewModel` dan `XxxScreen`. ViewModel tidak
pernah membaca `error_code`; ViewModel cukup menangkap `ApiError`.
