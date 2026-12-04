# Android Toolchain

Panduan ini menjelaskan setup lokal untuk build dan unit test Velum. Versi Gradle dan Android SDK mengikuti `gradle/wrapper/gradle-wrapper.properties`, `gradle/libs.versions.toml`, serta hasil audit repository.

## Versi yang digunakan

- JDK 17 atau lebih baru (JDK, bukan hanya JRE; `javac` dan `javap` wajib tersedia). CI memakai Temurin 17 (`.github/workflows/*.yml`); audit lokal 2026-09-21 memakai OpenJDK 21. Keduanya didukung.
- Gradle Wrapper 9.6.0.
- Android SDK Platform 37.2. Gradle dapat meminta alias `platforms;android-37`; pasang keduanya bila katalog SDK memisahkan alias tersebut.
- Android SDK Build-Tools 36.0.0.
- Android SDK Platform-Tools 37.0.3 atau versi kompatibel terbaru yang tersedia.
- Android command-line tools dari distribusi resmi Google.

## Setup SDK

Gunakan direktori SDK di luar repository dan jangan commit `local.properties`:

```bash
export ANDROID_HOME="$HOME/android-sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"

sdkmanager --licenses
sdkmanager --install \
  'platform-tools' \
  'platforms;android-37.2' \
  'build-tools;36.0.0'
printf 'sdk.dir=%s\n' "$ANDROID_HOME" > local.properties
```

Jika katalog SDK belum menyediakan `platforms;android-37`, platform `android-37.2` adalah platform yang kompatibel dengan `compileSdk = 37`; Gradle dapat memasang alias `android-37` yang dibutuhkannya saat konfigurasi.

## Build dan unit test

```bash
./gradlew testDebugUnitTest --no-daemon --console=plain
```

Jalankan test secara serial. Tidak diperlukan emulator atau `adb` untuk unit test JVM.

## Catatan sandbox ARM64

Sebagian versi AGP mengunduh AAPT2 Linux x86_64. Pada host ARM64, AAPT2 akan gagal dengan `Exec format error` kecuali binfmt QEMU x86_64 dan runtime library amd64 tersedia. Workaround ini hanya konfigurasi lokal dan tidak boleh ditambahkan ke Gradle project atau di-commit:

```bash
sudo dpkg --add-architecture amd64
# Pastikan apt memiliki mirror Ubuntu amd64 resmi selain mirror arm64.
sudo apt-get install qemu-user-static libc6:amd64 libstdc++6:amd64 zlib1g:amd64

AAPT2=$(find "$HOME/.gradle/caches" -type f -name aapt2 | head -1)
./gradlew testDebugUnitTest --no-daemon --console=plain \
  -Pandroid.aapt2FromMavenOverride="$AAPT2"
```

Verifikasi bahwa `uname -m` adalah `aarch64`, handler `/proc/sys/fs/binfmt_misc/qemu-x86_64` berstatus `enabled`, dan `"$AAPT2" version` dapat berjalan. Opsi `android.aapt2FromMavenOverride` bersifat eksperimental; gunakan hanya ketika AAPT2 bawaan AGP tidak dapat dieksekusi secara native.

## Keterbatasan

Setup ini membuktikan kompilasi dan unit test. Ia tidak membuktikan instalasi APK, perilaku VPN, Always-on/Lockdown VPN, OEM policy, Doze, atau traffic tunnel pada perangkat Android nyata. Pengujian tersebut memerlukan perangkat atau emulator dan harus dilaporkan terpisah.
