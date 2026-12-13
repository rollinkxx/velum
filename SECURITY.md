# Keamanan Velum

## Pemindaian sertifikat (certificate pinning)

Velum memin kunci publik CA penerbit untuk **`api.cloudflareclient.com`** melalui
`app/src/main/res/xml/network_security_config.xml` (dirujuk dari `AndroidManifest.xml`).
Berlaku untuk seluruh koneksi HTTPS aplikasi tersebut — termasuk `HttpURLConnection`
yang dipakai `VelumApi` — sejak `minSdk` 24 (API tempat fitur ini diperkenalkan).

**Yang dipin:** SPKI (SHA-256, Base64) dari enam CA penerbit khusus Cloudflare —
`WR1`/`WE1` (Google Trust Services) dan `YR1`/`YR2`/`YE1`/`YE2` (Let's Encrypt).
**Yang sengaja TIDAK dipin:** host uji trace (`www.cloudflare.com`,
`one.one.one.one`) dan `cloudflare-dns.com` (DoH untuk penyegaran kandidat endpoint),
karena tidak membawa kredensial dan setiap pin adalah permukaan kegagalan baru.

**Kebijakan expiration (berubah 2026-12-08):** `<pin-set>` sengaja **tidak** memakai
atribut `expiration`. Tanpa atribut itu Android menegakkan pin tanpa batas waktu
(fail-closed), sesuai keputusan maintainer. Konsekuensi yang harus dipahami: bila
Cloudflare berpindah ke CA yang tidak ada di daftar, TLS ke `api.cloudflareclient.com`
**gagal** untuk versi APK itu sampai pengguna memasang APK baru — registrasi/refresh
akun ikut gagal, sedangkan tunnel yang sudah terbentuk tidak otomatis mati. Tidak ada
lagi fail-open otomatis.

**Kontrol pengganti:** `.github/workflows/pin-rotation.yml` menjalankan
`tools/verify_pin_chain.sh` setiap Senin terhadap chain live. Kegagalan berarti rotasi
diperlukan dan rilis pin baru harus disiapkan. `tools/verify_pin_expiry.sh` kini
memeriksa keberadaan dan bentuk pin (SHA-256 Base64, 44 karakter). Bila suatu saat
atribut `expiration` dipasang kembali, gate itu kembali memeriksa sisa hari
(warn **≤120 hari**, fail **≤90 hari**).

## Cara rotasi pin (saat Cloudflare mengganti CA, dan setiap rilis yang menyentuh daftar pin)

1. Ambil penerbit terbaru dari log Certificate Transparency:

   ```sh
   curl -s "https://api.certspotter.com/v1/issuances?domain=cloudflareclient.com&include_subdomains=false&expand=issuer" \
     | python3 -c 'import json,sys; [print(i["issuer"]["name"], i["issuer"]["pubkey_sha256"], i["not_after"]) for i in json.load(sys.stdin)]'
   ```

   (Alternatif: `openssl s_client -connect api.cloudflareclient.com:443 -servername
   api.cloudflareclient.com` lalu periksa `issuer=` sertifikat yang disajikan, dan
   unduh rantainya.)

2. Untuk setiap CA penerbit yang terlihat di langkah 1, pastikan nilai
   `pubkey_sha256`-nya benar hash SPKI DER-nya dengan menghitung sendiri dari
   sertifikat CA tersebut:

   ```sh
   openssl x509 -in ca.pem -pubkey -noout | openssl pkey -pubin -outform DER | openssl dgst -sha256
   ```

3. Ubah hex menjadi Base64 (format yang diminta `<pin digest="SHA-256">`):

   ```sh
   python3 -c 'import binascii,base64;print(base64.b64encode(binascii.unhexlify("HEX_DISINI")).decode())'
   ```

4. Perbarui `network_security_config.xml`: tambahkan pin untuk CA baru dan
   **jangan hapus** pin lama yang masih mungkin disajikan sampai rilis dengan pin
   baru benar-benar terpasang di pengguna. Tidak ada `expiration` yang perlu
   dimajukan.

5. Verifikasi sebelum dirilis: pasang APK preview pada perangkat, tekan
   **Sambungkan**, dan pastikan registrasi berhasil (TLS lolos). Bila pin salah,
   kegagalannya adalah `SSLHandshakeException` pada koneksi pertama — terlihat
   langsung sebagai galat jaringan, bukan kegagalan senyap.

## Sidik jari APK rilis

Setiap APK yang diterbitkan harus ditandatangani kunci rilis yang sama. Android
menolak pembaruan bila sertifikat berbeda, sehingga perubahan kunci memaksa
pengguna mencopot-pasang aplikasi dan kehilangan data (`allowBackup=false`).

- Sidik jari sertifikat penandatangan (SHA-256): `651e09a6de933f9a37e349011415bd2e646152eaed46fd387cefab3ed15c6c2a`
- Berlaku sejak `v0.1.22`; terverifikasi identik pada `v0.1.23` (run
  `48997541949`, langkah "Bandingkan sidik jari dengan rilis publik sebelumnya").
- `publish-release.yml` menolak rilis bila APK berkunci debug, bila sidik jari
  antar-APK berbeda, atau bila berbeda dari rilis publik sebelumnya.
- Verifikasi manual:

  ```sh
  apksigner verify --print-certs Velum-X.Y.Z-arm64-v8a.apk | grep -i "SHA-256 digest"
  ```

- Perubahan sidik jari hanya sah bila disengaja (rotasi kunci) dan harus
  disertai catatan rilis + pembaruan bagian ini.

## Penyimpanan kredensial

Kunci privat WireGuard, token, dan identitas perangkat disimpan **hanya** di
`EncryptedSharedPreferences` (AES256-GCM, kunci dari Android Keystore) — tidak ada
fallback polos. Bila keystore atau prefs terenkripsi gagal dibuka, aplikasi melempar
`KeystoreUnavailableException`, menampilkan "Penyimpanan aman tidak tersedia.
Daftar ulang diperlukan.", dan berhenti. Aplikasi **tidak menghapus atau mereset
prefs secara otomatis**: reset kredensial harus menjadi tindakan pengguna yang
eksplisit agar kegagalan sementara atau permission/race tidak berubah menjadi
kehilangan data. Lihat `Prefs.open`.

## Pelaporan kerentanan

Buka *issue* di repositori ini untuk temuan berdampak rendah/sedang. Untuk temuan
kritis (kebocoran kunci privat, pemutusan tunnel), hubungi maintainer terlebih
dahulu lewat profil pemilik repositori sebelum membuka detail di publik.
