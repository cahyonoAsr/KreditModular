# Panduan Build R8 Tingkat Lanjut & GitHub Actions — BukuKredit

Dokumen ini merangkum konfigurasi **Build R8 Tingkat Lanjut & Standalone Release APK (arm64-v8a)** (`v2.42.0`, Build `58`) serta alur **GitHub Actions CI/CD** untuk repositori `cahyonoAsr/BukuKredit`.

## 1. Optimasi R8 Tingkat Lanjut, ABI Split arm64-v8a & Proteksi Resource
- **`app/proguard-rules.pro`**:
  - `-optimizationpasses 5`, `-allowaccessmodification`, `-mergeinterfacesaggressively`
  - `-repackageclasses 'o'` & `-renamesourcefileattribute SourceFile` (menyembunyikan struktur paket/nama file `.kt` asli)
  - `-keepattributes ...,RuntimeVisibleParameterAnnotations,SourceFile,LineNumberTable` agar anotasi Firestore/Kotlin aman dan stack trace crash tetap bisa dideobfuskasi memakai `mapping.txt`
  - Keep rules aman untuk model Firestore (`@Keep`, `@IgnoreExtraProperties`, `data.model.**`, `data.preferences.**`), Firebase App Check / reCAPTCHA, enum aplikasi, Coroutines, Credentials, Biometric, dan MMKV
  - Stripping `Log.v`, `Log.d`, `Log.i`, dan `Log.isLoggable` (`Log.w` & `Log.e` tetap disimpan untuk diagnostik error)
- **`app/src/main/res/raw/keep.xml`**:
  - Melindungi resource dinamis (`recaptcha_site_key`, `firestore_database_id`, `super_user_alert_channel_id`, `ic_launcher_foreground`) agar tidak ikut terhapus oleh Android Resource Shrinker saat `isShrinkResources = true`.
- **`app/build.gradle.kts`**:
  - `isDebuggable = false`, `isJniDebuggable = false`, `isPseudoLocalesEnabled = false`
  - `isMinifyEnabled = true`, `isShrinkResources = true`, `isCrunchPngs = true` (AGP 9.1.1 menjalankan R8 Full Mode secara default)
  - **Standalone `arm64-v8a` ABI Split (`-PenableArm64ApkSplit=true`)**: mengaktifkan `splits.abi` khusus `arm64-v8a` (`isUniversalApk = false`) pada build `release` dengan tanda tangan resmi (`my-upload-key.jks`) tanpa mengganggu build `debug` maupun `bundleRelease` (`.aab`) Play Store.
  - `vcsInfo { include = false }` (tidak menyematkan metadata git ke dalam APK)
  - Pembersihan `packaging.resources.excludes` untuk lisensi/metadata/proto redundan (tetap mempertahankan `META-INF/services/**` dan `assets/dexopt/baseline.prof*`)

## 2. Daftar GitHub Secrets yang Diperlukan
Tambahkan melalui **GitHub Repository → Settings → Secrets and variables → Actions → New repository secret**:

| Secret | Wajib? | Keterangan |
| :--- | :---: | :--- |
| `GOOGLE_SERVICES_JSON_BASE64` / `GOOGLE_SERVICES_JSON` | **Wajib** | Base64 atau isi JSON mentah dari `app/google-services.json`. Workflow menerima salah satu nama secret tersebut dan otomatis memvalidasi JSON & `package_name` `com.bukukredit.bukukredit`. |
| `RELEASE_KEYSTORE_BASE64` | **Wajib (Release arm64-v8a & Play Store)** | Base64 dari `my-upload-key.jks` untuk menandatangani Standalone Release APK `arm64-v8a` & Play Store `.aab`. |
| `STORE_PASSWORD` | **Wajib (Release)** | Password keystore rilis resmi. |
| `KEY_PASSWORD` | **Wajib (Release)** | Password key alias rilis resmi. |
| `KEY_ALIAS` | Opsional (default: `upload`) | Alias key rilis resmi di dalam keystore. |
| `DEBUG_KEYSTORE_BASE64` | Opsional (R8 Debug-Signed APK) | Base64 dari `debug.keystore` untuk workflow `build-r8-release.yml` target `r8_apk`. |
| `FIREBASE_VAPID_KEY` | Opsional | VAPID Key Web Push / FCM (beserta secret `FIREBASE_*` lain di `.env.example` jika ingin menimpa konfigurasi `.env`). |
| `FIREBASE_APPCHECK_DEBUG_TOKEN` | Opsional | Token debug Firebase App Check jika ingin dimasukkan ke `.env` saat build CI. |

> Jangan pernah meng-commit `app/google-services.json`, `debug.keystore`, `.env`, atau `my-upload-key.jks` (`*.jks` / `*.keystore` / `*.p12`) ke repositori GitHub.

## 3. Verifikasi Otomatis di GitHub Actions
Setiap build Standalone Release `arm64-v8a` di `.github/workflows/build-standalone-arm64-release.yml` otomatis menjalankan:
1. Setup JDK 21 + persetujuan lisensi Android SDK via `sdkmanager`.
2. Validasi `app/google-services.json` & verifikasi tanda tangan resmi `my-upload-key.jks` (`keytool -list` + pencocokan SHA-1 OAuth).
3. Static security & Play policy guard (zero hardcoded API keys, zero DCL, zero persistent Foreground Service).
4. Unit tests (`:app:testDebugUnitTest`).
5. Build `./gradlew :app:assembleRelease -PenableArm64ApkSplit=true` + verifikasi `apksigner verify`, `zipalign` (16 KB / 4-byte), `aapt2 dump badging` (non-debuggable), **anti-bocor ABI non-arm64-v8a**, arsip `mapping.zip`, dan checksum `.sha256`.
6. Pembersihan file kredensial sementara (`my-upload-key.jks`, `app/google-services.json`, `.env`) di akhir job.

## 4. Cara Menjalankan Build Standalone Release APK (arm64-v8a) di GitHub Actions
1. **Manual (`workflow_dispatch`)**:
   - Buka tab **Actions → Build Standalone Release APK (arm64-v8a + R8) → Run workflow**.
   - Centang `create_github_release` jika ingin langsung diterbitkan ke halaman **GitHub Releases**.
2. **Otomatis lewat Git Tag**:
   ```bash
   git tag v2.42.0-arm64
   git push origin v2.42.0-arm64
   ```
   Workflow otomatis membangun `BukuKredit-v2.42.0-arm64-v8a-release.apk`, memverifikasi tanda tangan resmi, ABI split `arm64-v8a`, alignment, dan R8 `mapping.zip`, lalu menerbitkannya ke GitHub Releases beserta checksum `.sha256`.
3. **Lokal**:
   ```bash
   KEYSTORE_PATH=./my-upload-key.jks STORE_PASSWORD=... KEY_PASSWORD=... KEY_ALIAS=upload ./scripts/build-standalone-arm64-release.sh
   ```

## 5. Dekode Stack Trace R8 dengan `mapping.txt`
Setiap rilis menghasilkan `BukuKredit-v<versi>-r8-mapping.zip` (dan `BukuKredit-v<versi>-release-mapping.zip` untuk Play Store) yang berisi `mapping.txt`, `seeds.txt`, `usage.txt`, `configuration.txt`, dan `resources.txt`.
Gunakan tool `retrace` (tersedia di Android SDK / R8 jar) untuk mengembalikan stack trace terobfuskasi:
```bash
retrace mapping.txt stacktrace.txt
```
