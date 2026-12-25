# Rilis GitHub (APK bertanda tangan)

Distribusi Velum saat ini hanya via GitHub Releases (tanpa Play Store).
Job CI `assembleRelease (bertanda tangan)` membangun APK rilis bila Secrets dan
variable di bawah disiapkan. Tanpa itu job di-skip (bukan gagal).

> Velum kompatibel dengan jaringan Cloudflare WARP®. Aplikasi tidak resmi; tidak
> berafiliasi, didukung, atau disponsori oleh Cloudflare, Inc.

> ⚠️ **Keystore dan sandinya tidak boleh dibagikan kepada siapa pun** — termasuk
> kepada agen/asisten yang membantu repo ini. Semua langkah di bawah dijalankan
> sendiri oleh maintainer; agen tidak pernah perlu melihat isinya.

## Tag & versi

Satu-satunya sumber versi adalah `version.properties` di root:
`versionCode` dan `versionName`. Jangan mengubah literal di `app/build.gradle.kts`.

Sebelum membuat tag/rilis:

```sh
tools/verify_release_identity.sh --require-main-head
tools/verify_release_identity.sh --tag v1.0.46
git tag -a v1.0.46 -m "Velum 1.0.46"
```

Aturannya:

- tag wajib `vX.Y.Z` dan `versionName` harus sama dengan `X.Y.Z`;
- `versionCode` harus naik dibanding tag sebelumnya;
- artefak rilis hanya boleh dibuat dari `HEAD` yang sama dengan ujung `origin/main`.

Job `release` menjalankan kedua pemeriksaan itu sebelum membangun APK. Kegagalan
gate berarti perbaiki versi/tag/posisi commit — bukan melewati gate.

## 0. Sebelum mulai: apakah ini memang perlu sekarang?

Tidak mendesak. Untuk **menguji aplikasi di perangkat sendiri**, pakai artifact
`app-preview` dari CI — sudah diperkecil R8 seperti rilis, tetapi bertanda tangan
kunci debug sehingga tidak butuh keystore sama sekali.

Keystore baru diperlukan ketika APK akan **dibagikan ke orang lain lewat GitHub
Releases**, karena identitas penandatangan itulah yang memungkinkan pembaruan
dipasang menimpa versi lama.

## 1. Buat keystore sekali saja

### Di komputer (Linux/macOS/Windows, butuh JDK)

```sh
keytool -genkeypair -v -keystore velum-release.keystore \
  -alias velum -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 velum-release.keystore > velum-release.keystore.b64
```

### Di Android lewat Termux (tanpa komputer)

```sh
pkg install openjdk-17 openssl-tool
keytool -genkeypair -v -keystore velum-release.keystore \
  -alias velum -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 velum-release.keystore > velum-release.keystore.b64
```

`keytool` akan menanyakan berurutan:

| Pertanyaan | Isi |
|---|---|
| Enter keystore password | sandi keystore — **catat**, dipakai di langkah 2 |
| Re-enter new password | ulangi sandi yang sama |
| What is your first and last name? | bebas, mis. `Velum` (ini CN, bukan nama asli wajib) |
| Organizational unit / Organization / City / State | boleh dikosongkan (Enter) |
| Two-letter country code | `ID` |
| Is CN=..., correct? | ketik `yes` |
| Enter key password for `<velum>` | tekan Enter agar sama dengan sandi keystore |

`-validity 10000` ≈ 27 tahun. Jangan dibuat pendek: APK yang ditandatangani
kunci kedaluwarsa tidak bisa diperbarui lagi.

> Linux/Termux memakai `base64 -w0`; di macOS pakai `base64 -i`.
> **Cadangkan `velum-release.keystore` + sandi di tempat aman** (mis. pengelola
> sandi, bukan di dalam repo dan bukan di chat mana pun).
> Keystore hilang = aplikasi tidak bisa di-update (harus publish ulang sebagai app baru).

## 2. Set Secrets + variable repo

### Lewat `gh` (butuh login `gh auth login`)

```sh
gh secret set SIGNING_KEYSTORE_BASE64 < velum-release.keystore.b64
gh secret set KEYSTORE_PASSWORD   # sandi keystore
gh secret set KEY_ALIAS           # isi: velum
gh secret set KEY_PASSWORD        # sandi key (biasanya sama)
gh variable set ENABLE_RELEASE_SIGNING --body true
```

### Lewat browser

`github.com/rollinkxx/velum` → **Settings** → **Secrets and variables** →
**Actions**. Tab **Secrets** untuk empat yang pertama (**New repository secret**),
tab **Variables** untuk yang terakhir (**New repository variable**).

| Nama | Tempat | Isi |
|---|---|---|
| `SIGNING_KEYSTORE_BASE64` | Secrets | seluruh isi `velum-release.keystore.b64` |
| `KEYSTORE_PASSWORD` | Secrets | sandi keystore |
| `KEY_ALIAS` | Secrets | `velum` |
| `KEY_PASSWORD` | Secrets | sandi key |
| `ENABLE_RELEASE_SIGNING` | **Variables** | `true` |

Yang terakhir sengaja Variable, bukan Secret: nilainya bukan rahasia dan job
`release` membacanya lewat `if: vars.ENABLE_RELEASE_SIGNING == 'true'` —
ekspresi `if` sebuah job tidak bisa membaca Secret.

Isi `.b64` harus disalin **utuh tanpa baris baru** (itu guna `-w0`). Setelah
diunggah, hapus berkasnya: `rm velum-release.keystore.b64`. Jangan pernah
commit keystore maupun `.b64` ke repo.

## 3. Picu build rilis

Mengisi Secret/variable **tidak** memicu workflow. Picu dengan mendorong commit
kode apa pun, atau secara manual:

```sh
gh workflow run build --ref main
gh run watch --exit-status
```

Job `assembleRelease (bertanda tangan)` berjalan setelah job verifikasi hijau.
Bila job itu tampil abu-abu (*skipped*), berarti `ENABLE_RELEASE_SIGNING` belum
terbaca — lihat tabel di bagian "Bila terjadi kesalahan".

## 4. Ambil & verifikasi APK

CI sudah memverifikasi tanda tangannya sendiri: job rilis menggagalkan build bila
APK ternyata tidak bertanda tangan atau memakai kunci debug, dan mencetak sidik
jari SHA-256 tiap APK ke step summary. Periksa tabel itu lebih dulu — sering kali
tidak perlu mengunduh apa pun.

Untuk memeriksa sendiri:

```sh
gh run download <id-run> -n app-release
ls *.apk   # tiga berkas: arm64-v8a, armeabi-v7a, x86_64
apksigner verify --print-certs app-arm64-v8a-release.apk
```

Satu build menghasilkan **tiga** APK:

| Berkas | Untuk siapa | Ukuran |
|---|---|---|
| `app-arm64-v8a-release.apk` | Mayoritas ponsel Android modern (64-bit) | ±4,7 MB |
| `app-armeabi-v7a-release.apk` | Ponsel lama 32-bit | ±4,5 MB |
| `app-x86_64-release.apk` | Emulator dan Chromebook | ±4,7 MB |

Ketiga APK memakai `versionCode` yang sama dari `version.properties`; pilih satu
sesuai arsitektur perangkat.

**Sidik jari SHA-256 wajib sama pada setiap rilis.** Bila berubah, pengguna lama
tidak bisa memperbarui aplikasi: mereka harus mencopot pasang dan kehilangan data
registrasi. Catat sidik jari rilis pertama sebagai acuan.

`apksigner` ada di Android SDK build-tools; di Termux: `pkg install apksigner`.

## 5. Terbitkan Release

### Cara otomatis (disarankan)

Setelah tag `vX.Y.Z` dibuat dan job `assembleRelease (bertanda tangan)` di main
hijau untuk commit tag itu, jalankan:

```sh
gh workflow run publish-release -f tag=v1.0.46
```

Bila tag belum ada, workflow membuat tag beranotasi di ujung `main` setelah
`verify_release_identity.sh --require-main-head --tag` lulus. Workflow
`publish-release` tidak membangun ulang APK. Ia mengambil artifact
`app-release` dari run `build` commit tag, lalu menolak rilis bila versi di APK
tidak cocok dengan tag, APK berkunci debug, atau sidik jari penandatangan berbeda
dari rilis publik sebelumnya. Bila lolos, APK diganti nama menjadi
`Velum-X.Y.Z-<abi>.apk`, dilampirkan bersama `SHA256SUMS.txt`, dan release
dipublikasikan (`-f publish=false` untuk berhenti di draft).

`publish-release` menolak rilis bila salah satu dari empat verifikasi berikut
belum sukses pada SHA tag yang sama:

- `Android tests (infrastructure)` — build, unit test, lint, dan instrumentasi emulator;
- `VPN integration (real Cloudflare)` — registrasi WARP nyata, handshake WireGuard,
  route IPv4/IPv6, DNS, trace egress, dan pemeriksaan DNS canary;
- `VPN network conditions` — airplane mode, Wi-Fi off/on, dan degradasi delay/throttle
  hijau tanpa SKIP (dipromosikan 2026-12-24 setelah 5 run hijau berturut-turut);
- `WireGuard AAR provenance` — AAR vendored identik byte-for-byte dengan upstream
  dan patch `GoBackend` yang diharapkan.

Jalankan kedua workflow pada commit yang akan ditag, lalu pastikan run sukses
tercatat pada SHA yang sama. Kegagalan gate berarti perbaiki penyebabnya; jangan
mengubah atau melewati pemeriksaan rilis.

### Cara manual

```sh
gh release create v1.0.46 *.apk \
  --title "Velum 1.0.46" \
  --notes "Catatan rilis: salin dari CHANGELOG bagian rilis terkait.

Velum kompatibel dengan jaringan Cloudflare WARP®. Aplikasi tidak resmi; tidak
berafiliasi, didukung, atau disponsori oleh Cloudflare, Inc.

Pilih berkas sesuai perangkat:
- Ponsel Android modern (mayoritas): app-arm64-v8a-release.apk
- Ponsel lama 32-bit: app-armeabi-v7a-release.apk
- Emulator/Chromebook: app-x86_64-release.apk"
```

Lewat browser: halaman **Releases** → *Draft a new release* → isi tag → unggah
ketiga APK dari artifact `app-release`.

Versi (`versionName`/`versionCode`) hanya di-bump atas perintah eksplisit
(lihat AGENTS.md §4); ubah `version.properties`, bukan literal di
`app/build.gradle.kts`, dan jalankan `tools/verify_release_identity.sh` sebelum tag.

## Bila terjadi kesalahan

| Gejala | Sebab | Perbaikan |
|---|---|---|
| Job `release` tetap di-skip | `ENABLE_RELEASE_SIGNING` dibuat sebagai Secret, bukan Variable | Pindahkan ke tab **Variables** |
| `keystore password was incorrect` | `KEYSTORE_PASSWORD`/`KEY_PASSWORD` tertukar | Samakan; keduanya sama bila langkah 1 memakai Enter |
| `Failed to read key velum` | `KEY_ALIAS` salah ketik | Cek dengan `keytool -list -keystore velum-release.keystore` |
| APK rilis tidak muncul | base64 rusak/terpotong | Buat ulang `.b64` dengan `-w0`, set ulang Secret |
| Job gagal di "Verifikasi tanda tangan" | APK tak bertanda tangan / berkunci debug | Secret keystore tidak terbaca; periksa keempat Secret di langkah 2 |
