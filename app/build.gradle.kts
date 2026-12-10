import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

val versionFile = rootProject.file("version.properties")
require(versionFile.isFile) { "version.properties tidak ditemukan di root repo" }
val versionProps = Properties().apply { versionFile.inputStream().use { load(it) } }
val appVersionCode = versionProps.getProperty("versionCode")?.toIntOrNull()
    ?: error("version.properties: versionCode tidak valid")
val appVersionName = versionProps.getProperty("versionName")?.takeIf { it.isNotBlank() }
    ?: error("version.properties: versionName kosong")

android {
    namespace = "com.rollinkxx.velum"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.rollinkxx.velum"
        minSdk = libs.versions.minSdk.get().toInt()
        // targetSdk 36 (Android 16) atas izin maintainer: edge-to-edge & predictive
        // back kini dipaksakan sistem. Keduanya sudah aman di aplikasi ini — akar
        // layout hanya ScrollView/LinearLayout tanpa padding sistem, dan pintasan
        // kembali memakai OnBackPressedDispatcher (bukan onBackPressed usang).
        // Penolakan layanan latar depan yang mungkin muncul diklasifikasi sebagai
        // VelumError.Kind.SERVICE_BLOCKED dengan pesan pemulihan yang jelas.
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            // Hanya terisi di CI rilis lewat environment; lokal sengaja kosong
            // sehingga build debug tidak terdampak.
            val keystorePath = System.getenv("KEYSTORE_FILE")
            if (keystorePath != null) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (System.getenv("KEYSTORE_FILE") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Varian uji coba: SAMA dengan release (R8 + shrink resources aktif) tetapi
        // ditandatangani kunci debug bawaan, sehingga bisa langsung dipasang tanpa
        // keystore rilis. Tujuannya menutup celah "yang diuji bukan yang dibagikan":
        // tanpa ini, R8 baru berjalan pertama kali saat rilis publik — padahal R8 bisa
        // membuang kode yang ternyata dipakai (mis. Tink pada EncryptedSharedPreferences),
        // dan kegagalannya muncul saat runtime, bukan saat kompilasi.
        //
        // `initWith(release)` membuat varian ini selalu mengikuti perubahan pada release;
        // tidak ada konfigurasi yang perlu disalin ulang dan tidak bisa menyimpang.
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-preview"
            // Kunci debug bawaan Android: selalu tersedia, tidak perlu Secrets.
            signingConfig = signingConfigs.getByName("debug")
            // Sengaja tidak debuggable supaya perilakunya sedekat mungkin dengan rilis.
            isDebuggable = false
        }

        debug {
            applicationIdSuffix = ".debug"
            // Collect JaCoCo data for JVM/Robolectric and emulator tests only.
            // Release and preview artifacts remain unchanged.
            enableUnitTestCoverage = true
            enableAndroidTestCoverage = true
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            // x86_64 diperlukan emulator/Chromebook dan Gradle Managed Device
            // (aosp-atd x86_64); tanpa APK x86_64, GMD berhenti dengan
            // "No matching Apks found" dan menjalankan 0 tes.
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    // Laporan teks dibutuhkan CI: laporan HTML tidak bisa dibaca dari log,
    // dan artifact tidak bisa diunduh dari sandbox agen (lihat AGENTS.md §5).
    // Hanya bahasa Indonesia; resource bahasa lain dari library dibuang agar APK
    // kecil. Menggantikan defaultConfig.resourceConfigurations yang dihapus AGP 9.
    androidResources {
        localeFilters += listOf("in")
    }

    lint {
        textReport = true
        textOutput = file("build/reports/lint-results-debug.txt")
        abortOnError = true
        warningsAsErrors = false
    }

    buildFeatures {
        // Diperlukan oleh VelumLog: gerbang BuildConfig.DEBUG membuat log level
        // sensitif (d/i) mati total pada release/preview tanpa biaya runtime
        // (konstanta compile-time). Satu-satunya kelas yang dihasilkan adalah
        // BuildConfig itu sendiri — ukurannya tidak berarti di samping .so.
        buildConfig = true
        viewBinding = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += setOf("META-INF/*.version", "kotlin/**", "DebugProbesKt.bin")
    }

    testOptions {
        // Robolectric fetches android-all outside Gradle's dependency resolver.
        // Use Google's Maven Central mirror to avoid intermittent 429 responses.
        unitTests.all {
            it.systemProperty(
                "robolectric.dependency.repo.url",
                "https://maven-central.storage-download.googleapis.com/maven2/",
            )
            it.systemProperty("robolectric.dependency.repo.id", "google-maven-central")
        }
        managedDevices {
            localDevices {
                create("atd31") {
                    device = "Pixel 2"
                    apiLevel = 31
                    systemImageSource = "aosp-atd"
                }
            }
        }
    }
}

dependencies {
    implementation(libs.androidx.appcompat)
    // Dipakai langsung untuk Activity Result API (izin VPN & notifikasi).
    implementation(libs.androidx.activity)
    // Dipakai langsung oleh VelumInsets (ViewCompat/WindowInsetsCompat). Dideklarasikan
    // eksplisit supaya tidak bergantung pada salinan transitif dari appcompat/activity —
    // "deklarasikan apa yang Anda pakai". Versinya mengikuti rilis stabil terbaru yang
    // ditetapkan di version catalog, sehingga classpath tetap deterministik.
    implementation(libs.androidx.core)
    // Fork lokal dari tunnel 1.0.20260102: GoBackend upstream hanya memanggil
    // startService(), sedangkan fork ini menambahkan startForeground() agar VPN tidak
    // dihentikan Android 8+ saat aplikasi berada di background. AAR ini hanya mengganti
    // lifecycle Java; binary native WireGuard dan ABI tetap berasal dari upstream yang sama.
    implementation(files("libs/tunnel-1.0.20260102-velum1.aar"))
    implementation(libs.androidx.security.crypto)

    // Pengujian unit murni JVM: logika VelumFormat & keputusan uji (tidak ikut ke APK).
    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.mockk)

    // Pengujian instrumentasi: lifecycle, receiver, tile (tidak ikut ke APK).
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
}
