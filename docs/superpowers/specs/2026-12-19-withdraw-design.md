# Tarik Gaji (penarikan saldo) — desain

**Tujuan:** pengguna bisa menarik sebagian gajinya lebih awal dari aplikasi, dengan perilaku yang sama
seperti web supaya backend tidak berubah. Port dari web `arus_ui_new`: `pages/Withdraw/index.tsx`,
`WithdrawOverview.tsx`, `features/withdraw/*`, `redux/sagas/withdrawSaga.ts`,
`components/SaridanaIframeModal.tsx`, dan polling `verificationSaga` (`awaitActivation`).

**Keputusan pengguna:** bangun semua, termasuk alur Saridana. Belum ada akun uji Saridana, jadi
bagian Saridana diuji lewat unit test dan ditandai di README untuk dicek dengan akun sungguhan.

## Goals

### Masuk ke halaman
- Tile Tarik Gaji di Beranda (`Feature.WITHDRAW_ID`): KYC belum terverifikasi → dialog KYC (tetap
  seperti sekarang); selain itu → `WithdrawRoute` (menggantikan "Fitur ini segera hadir"). Tile
  yang terkunci untuk Saridana (belum approved) tetap tidak bisa diketuk.
- Top bar "Tarik Gaji" + tombol kembali ke Beranda, tanpa tab bawah.
- Saat dibuka, dimuat paralel: saldo (`account/balance-attribute`), status penarikan
  (`withdraw/check-user-withdrawal-status`), alasan (`withdraw/reason`), dan untuk Saridana status
  pengajuan (`verification/submit-application`). Selama saldo dimuat: skeleton.
- Status penarikan dicek ulang (backoff 5–60 detik) selama `pending`, `requesting`, atau
  `menunggu persetujuan` (web: `handleFetchUserWithdrawalStatus`).

### Form
- Gauge siklus: hari berjalan (`total_dtd`) dari `total_days`, "Siklus Baru Tanggal {cycle_start}"
  (seperti gauge Beranda).
- `alert` dari saldo → kotak peringatan di atas (disembunyikan bila banner pengajuan aktif tampil).
- Jumlah Penarikan: field angka berformat `Rp 1.500.000` + slider (step 5.000, 0..saldo). Nilai awal
  `calcMaxWithdraw(saldo)` (rumus web apa adanya, termasuk keanehan tier-nya). Nilai di atas saldo
  dipotong ke saldo.
- Validasi jumlah: `GET withdraw/validate-amount?amount=` — 1,2 detik setelah slider dilepas, atau
  setelah berhenti mengetik (0,7 detik ketik + 1,2 detik). Kosong/0 → "Nominal penarikan tidak boleh
  kosong". Pesan "Amount must be more than N" → "Minimum penarikan sebesar Rp N". Pesan lain apa
  adanya. `error_code` bukan sukses = gagal (HTTP selalu 200).
- Alasan Penarikan: field teks + chip dari `withdraw/reason`; ketuk chip mengisi field. Kosong →
  "Alasan tidak boleh kosong".
- Form dan tombol nonaktif bila `withdrawal_access == false` atau ada penarikan Saridana aktif.
- "Tarik Dana" (dengan loading): bila tidak ada error → validate-amount lalu
  `POST withdraw/inquiry {amount}` → sheet konfirmasi. Gagal → pesan di bawah slider
  (`error_message`, fallback "Gagal melakukan inquiry"). `KYC_REQUIRED` → pesan yang sama
  (Beranda memuat ulang KYC saat tampil lagi). `20RESUME` (atau code `20`) → buka web Saridana untuk
  melanjutkan (lihat Saridana).

### Konfirmasi dan PIN (semua gateway)
- Sheet "Konfirmasi Tarik Gaji": Total Saldo, Total Penarikan, Biaya Admin, keterangan `fee_info`
  (dua varian teks web), Jumlah Yang Akan Diterima; Detail Akun Bank (logo, nomor, nama); Alasan;
  tombol "Tarik Dana". Nilai uang ditampilkan apa adanya dari backend (sudah berformat).
- "Tarik Dana" → dialog "Konfirmasi & Persetujuan" berisi `confirmation_template.html` (HTML
  dirender seperti alert Beranda), tombol Ya / Batal.
- Ya, non-Saridana → sheet "Masukkan Kode PIN" (6 digit) → `POST auth/pin/check {pin}` (kurang dari 6
  → "PIN harus 6 digit"; 403 atau pesan berisi "PIN" → "PIN tidak sesuai"; lainnya pesan apa adanya)
  → `POST withdraw/apply {transaction_id, reason}`. Gagal → pesan, sheet tetap.
- Sukses → dialog "Transaksi Kamu Berhasil!": `use_approval` → "Permintaanmu sedang menunggu
  persetujuan. Kami akan segera memprosesnya.", selain itu "Permintaanmu telah kami terima. Proses
  transfer ke rekening akan dilakukan maksimal 1x24 jam". Tombol "Lihat Status Transaksi" → tab
  Transaksi (Back → Beranda).
- Apply: `error_code` bukan `200` dan tanpa `redirect_url` = gagal; dengan `redirect_url` = lanjut ke
  Saridana.

### Saridana (`payment_gateway == "saridana_api"`)
- Status pengajuan `review`/`rejected` → kembali ke Beranda (alert-nya sudah ada di sana).
- **Pengguna baru** (status `approved`, `account_activation_status` kosong, `user_baru`): skeleton
  tetap tampil, `GET withdraw/openAccount` → web Saridana. Sukses → status pengajuan dicek ulang
  (backoff) sampai `account_activation_status` terisi, lalu pesan "Akun Saridana aktif, silakan
  lakukan penarikan pertamamu". Batal → Beranda. openAccount gagal → pesan, form tampil.
- **Penarikan aktif** (status penarikan `pending`/`requesting`): banner "Kamu punya pengajuan yang
  belum selesai" + "Lanjutkan" bila ada `redirect_url`, selain itu "Silakan hubungi support untuk
  melanjutkan pengajuan.". Lanjutkan → web dengan `redirect_url`; bila kosong →
  `GET withdraw/getUrlconfirmSaridana?transaction_no=` lalu web.
- **Resume** (Lanjutkan / `20RESUME`): sukses → tab Transaksi; batal →
  `POST withdraw/reject {transaction_no}` (no dari apply atau status; tanpa no → tidak ada request).
  Gagal → pesan.
- **Apply Saridana:** Ya di dialog → dialog loading "Sedang memproses permintaan penarikan dana
  kamu..." → apply → web dengan `redirect_url`. Sukses → dialog sukses; butuh persetujuan →
  dialog sukses teks persetujuan; gagal → "Proses pembayaran gagal. Silakan coba lagi."; batal →
  web ditutup, sheet konfirmasi tetap; "Tarik Dana" lagi membuka web yang sama tanpa apply ulang.
- **Web Saridana:** WebView di lapisan hampir layar penuh (sudut atas membulat), spinner sampai
  halaman termuat, tombol ✕ dan Back → dialog "Batalkan pengajuan?" / "Proses yang sedang berjalan
  akan dihentikan." (Ya, Batalkan → batal; Lanjutkan Proses). Izin kamera dan mikrofon diteruskan
  (izin runtime diminta bila halaman memintanya). Pesan dari halaman, hanya dari origin URL itu:
  `SARIDANA_SIGN_CONTRACT_SUCCESS`/`SARIDANA_WITHDRAWAL_SUCCESS` → sukses;
  `..._SIGN_CONTRACT_CANCEL`/`SARIDANA_WITHDRAWAL_CANCEL` → batal; `SARIDANA_WITHDRAWAL_FAILED` →
  gagal (tanpa penanganan gagal → batal); `SARIDANA_WITHDRAWAL_NEED_CONFIRMATION` → butuh persetujuan
  (tanpa penanganan → sukses).

## Non-goals
- Halaman "Withdraw Result" (`withdraw/result/{no}`): di web tidak ditautkan dari mana pun.
- Halaman KYC (dialog KYC tetap "segera hadir").
- Google Analytics (`ReactGA`).
- Perubahan backend; akun uji Saridana.

## Anti-goals
- Uang ditarik tanpa PIN terverifikasi (non-Saridana): apply hanya setelah `pin/check` sukses —
  backend apply tidak memeriksa PIN.
- Apply terkirim dua kali (ketukan ganda, Tarik Dana ulang setelah web Saridana ditutup).
- Pesan dari halaman lain selain origin Saridana dianggap hasil.

## Approaches
1. **Dipilih:** satu fitur `feature/withdraw` (Api, Service, ViewModel, Screen) dengan state satu
   halaman; sheet konfirmasi, PIN, dialog, dan web Saridana adalah state di halaman yang sama
   (seperti web: overlay di atas form). Saldo dimuat lewat `DashboardService` yang diperluas
   (`withdrawal_access`, `alert`). WebView mendengar pesan lewat skrip yang disuntik di awal dokumen +
   `JavascriptInterface`.
2. Halaman terpisah per langkah (form → konfirmasi → PIN) — ditolak: web memakai overlay di atas
   form; Back dan state jadi lebih rumit tanpa manfaat.
3. Membuka Saridana di Custom Tab/browser — ditolak: halaman Saridana mengabarkan hasil lewat
   `postMessage` ke jendela induk, yang tidak bisa didengar dari browser luar.

## Keputusan (Claude)
- **Bridge pesan:** di WebView tingkat atas, `window.parent === window`, jadi halaman yang memanggil
  `parent.postMessage(data, targetOrigin)` dengan origin web ARUS akan dibuang browser. Skrip awal
  dokumen membungkus `window.postMessage` (meneruskan `data` ke bridge, lalu memanggil aslinya dalam
  `try`) dan juga mendengar event `message`. Butuh `androidx.webkit` (`addDocumentStartJavaScript`);
  bila tidak didukung, skrip disuntik di `onPageStarted`. Bridge hanya menerima pesan saat halaman
  yang termuat ada di origin URL Saridana. Tipe pesan dipetakan di fungsi murni (diuji).
- **Risiko dicatat di README:** Saridana mungkin memeriksa bahwa halamannya ada di iframe atau
  membatasi embedding; perlu dicoba dengan akun sungguhan.
- WebView digambar di dalam layar (bukan dialog/ModalBottomSheet) supaya sentuhan tetap lewat
  `MainActivity.dispatchTouchEvent` untuk logout otomatis; sheet/dialog lain memakai
  `reportsUserActivity()`, field teks memakai `reportingUserActivity`.
- Top bar "Tarik Gaji" (web: "Withdraw") — dicatat di "Beda yang disengaja dari web".
- `20RESUME` tanpa URL → ambil URL lewat `getUrlconfirmSaridana` (web tidak membuka apa pun); dicatat
  sebagai beda.
- Gateway dibaca dari `SessionStore.paymentGateway` (web: cookie `payment_gateway`).
- `Submission` diberi `accountActivationStatus` (`account_activation_status`).
- HTTP gagal di layanan withdraw tidak lewat `unwrap` (sama seperti web): pesan error body dipakai bila
  ada.
- Setelah sukses dan pindah ke Transaksi, saldo Beranda dimuat ulang saat Beranda tampil lagi
  (ditambahkan ke `onResumed` bila belum).

## Tersisa untuk builder
- Bentuk persis komponen (warna, jarak) mengikuti gaya layar yang sudah ada.
- Pembagian file dan nama kelas di dalam `feature/withdraw`.
