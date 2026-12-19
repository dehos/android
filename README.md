# Claude 10 Browser

Aplikasi Android sederhana untuk membuka claude.ai dengan **10 akun terpisah**.
Nama masih sementara.

## Fitur

- 10 profil WebView terpisah (`akun1` sampai `akun10`): cookie, login, cache, dan storage tidak tercampur.
- Login Google di setiap profil. Sesi tetap tersimpan setelah aplikasi ditutup.
- Pindah akun lewat deretan tombol di bawah tanpa logout. Halaman terakhir tiap akun diingat.
- Ketuk lama tombol akun untuk mengganti namanya.
- Bar akun ada di bawah layar dan otomatis tersembunyi saat keyboard terbuka.
- Menu ⋮ untuk akun yang sedang aktif: **Tandai / Ubah jam / Hapus limit akun ini** langsung mengarah ke akun tersebut.
- Menu ⋮ → **Kelola akun**: kartu 10 akun dengan ketuk-untuk-buka, ganti nama, dan penanda limit beserta sisa waktunya. Limit hanya catatan di aplikasi, ditandai dengan keterangan ⏳jam (tanpa warna berbeda) di tombol akun dan widget, dan hilang otomatis setelah jamnya lewat. Saat jam limit tiba, muncul **notifikasi** "Akun N sudah bisa dipakai lagi" (ketuk untuk membuka akun itu) dan widget diperbarui sendiri, juga bila tidak ada widget. Android 13+ meminta izin notifikasi saat pertama kali menandai limit. Pengingat dipasang ulang setelah HP dinyalakan; jika izin alarm tepat waktu dicabut, notifikasi bisa terlambat beberapa menit.
- Browser ke-11 **Tes** (profil `tes`, terpisah dari akun Claude): ada kolom alamat, selalu tanpa cache, tombol ↻ menghapus cache lalu memuat ulang, dan boleh membuka alamat `http://` (mis. server lokal). Tidak ikut widget. Mendukung layar penuh (mode presentasi). Menu ⋮ → **Info WebView** menampilkan versi WebView dan user agent untuk membantu mencari beda tampilan dengan Chrome.
- Menu ⋮: muat ulang, beranda, ganti nama, hapus data akun ini (hanya akun aktif), tambah widget.
- **Unduhan** (artefak, export PPTX, file dari situs) bekerja di semua akun dan browser Tes; file disimpan ke folder Download. Jembatan unduhan hanya aktif untuk situs Claude (browser Tes: semua situs).
- Widget layar utama berisi 10 tombol; ketuk satu tombol untuk langsung membuka akun itu.

## Build

Tanpa Android Studio: push ke `main`, lalu unduh APK dari tab **Actions** → **Build APK** → artifact `claude10-browser-debug`.

Lokal: `./gradlew assembleDebug` (perlu Android SDK, JDK 17).
APK ada di `app/build/outputs/apk/debug/`.

## Catatan

- Profil terpisah memakai Profile API di `androidx.webkit` dan butuh Android System WebView / Chrome versi baru. Jika belum didukung, aplikasi menampilkan pesan untuk memperbarui.
- Google bisa memblokir login di WebView. Aplikasi menyamarkan user agent seperti Chrome, tetapi ini tidak dijamin selamanya. Jika diblokir, login lewat email di claude.ai tetap bisa dipakai.
- Aplikasi ini tidak resmi dan tidak berafiliasi dengan Anthropic.
