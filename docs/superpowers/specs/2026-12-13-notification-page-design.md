# Halaman Notifikasi — desain singkat

**Tujuan:** pengguna bisa membaca kabar transaksinya (mis. status pencairan) dan langsung membuka transaksi terkait. Lonceng di Beranda dan Saya tidak lagi menampilkan "Fitur ini segera hadir".

**Acuan:** web `arus_ui_new` `src/pages/Notification`, `src/features/notification/*`. Backend tidak berubah.

## Goals
- Daftar notifikasi `GET api/v1/notification?page=N` (payload, current_page, total_page, count_unread).
- Tiap baris: gambar (`data.image`), judul (`data.title` → `subject` → "Notifikasi"), isi (`data.body`, maks 2 baris), tanggal mentah dari server, titik merah bila `read == "unread"`.
- Status: memuat, gagal awal ("Gagal mengambil notifikasi" + "Coba lagi"), kosong ("Tidak ada notifikasi"), gagal halaman berikutnya (pesan + "Coba lagi").
- Ketuk: tandai dibaca (`POST api/v1/notification/{id}`) secara optimis, fire-and-forget (gagal hanya di-log); lalu buka `TransactionDetailRoute(subject)` atau `TransactionHistoryRoute` bila `subject` kosong. Back dari detail kembali ke daftar notifikasi.
- Lonceng Beranda dan Saya membuka halaman ini. Angka belum dibaca di Beranda dimuat ulang tiap kembali ke Beranda.

## Non-goals
- Push notification / Firebase token (tahap 4).
- Tandai semua dibaca, hapus notifikasi.

## Approaches
1. **Dipilih:** fitur baru `feature/notification` mengikuti pola Transaksi (Service + ViewModel paginasi + Compose screen), muat otomatis saat gulir ke bawah.
2. Tombol "Selanjutnya" persis seperti web — ditolak agar konsisten dengan daftar Transaksi di Android.
3. Memperluas `DashboardService` — ditolak; notifikasi jadi fitur sendiri, Beranda memakai service baru untuk jumlah belum dibaca.

## Keputusan (usulan Claude, disetujui pengguna)
- Halaman tanpa tab bawah, dengan tombol kembali.
- Gambar gagal/kosong → ikon lonceng (IconlyIcons.Notification).
- Beda dari web dicatat di README "Beda yang disengaja dari web".

## Diserahkan ke builder
- Detail visual (ukuran, warna) mengikuti gaya layar Transaksi dan web (ikon 40dp, padding 20/16dp, garis pemisah abu).
