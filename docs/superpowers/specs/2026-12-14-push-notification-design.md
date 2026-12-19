# Push notification (Firebase) — desain

**Tujuan:** pengguna tahu kabar transaksinya (mis. status penarikan) tanpa membuka aplikasi; angka lonceng Beranda ikut naik saat push masuk. Port dari web `arus_ui_new` (`src/helpers/firebase.ts`, `pages/Dashboard`, `public/firebase-cloud-messaging-push-scope.js`).

**Kondisi:** `google-services.json` belum ada. Dibangun sekarang; push aktif begitu file itu ditaruh di `app/` (harus berisi client `id.arus.app` dan `id.arus.app.dev`). Tanpa file, aplikasi berjalan normal tanpa push.

## Goals
- Izin `POST_NOTIFICATIONS` (Android 13+) diminta sekali, di Beranda setelah login. Ditolak → tidak ditanya lagi oleh aplikasi; semua tetap jalan.
- Token FCM dikirim ke `POST api/v1/notification/send-token-firebase` `{token, type_device: "android"}` setiap Beranda dibuka (seperti web di Dashboard) dan saat Firebase memberi token baru (bila sedang login). Gagal → diabaikan.
- Push saat aplikasi di depan: snackbar berisi judul (+ isi) dan angka lonceng Beranda dimuat ulang.
- Push saat aplikasi di belakang/tertutup: notifikasi sistem dengan ikon lonceng; payload `notification` ditampilkan sistem, payload data-only dibuat aplikasi.
- Ketuk notifikasi → aplikasi terbuka ke detail transaksi (`data.transaction_id`, atau `click_action` berbentuk `/transaction-history/detail/{id}`), selain itu ke halaman Notifikasi. Belum login → login dulu, tujuan dibuka setelah sampai Beranda. Logout membuang tujuan yang tertunda.
- Logout (manual, sesi habis, idle) → token FCM dihapus di perangkat.

## Non-goals
- Membuat proyek Firebase / `google-services.json`; perubahan backend.
- Menandai notifikasi dibaca dari push (id notifikasi tidak ada di payload).

## Approaches
1. **Dipilih:** plugin `google-services` dipasang hanya bila file ada; Firebase Messaging selalu jadi dependency; kode memeriksa `FirebaseApp.getApps()` sebelum dipakai. Satu sumber konfigurasi standar Firebase.
2. `FirebaseOptions` manual dari `local.properties` — ditolak: konfigurasi tidak standar, dua tempat untuk dikelola.
3. Menunda seluruh fitur sampai file ada — ditolak: pengguna minta dibangun sekarang.

## Keputusan (Claude)
- `type_device: "android"` — perlu dipastikan backend menerimanya.
- Token dikirim walau izin ditolak (tidak berbahaya; izin hanya soal tampil).
- Penghapusan token di logout tidak ditunggu (fire-and-forget), supaya logout tidak tertahan jaringan.
