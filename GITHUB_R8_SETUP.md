# Panduan Build R8 Tingkat Lanjut & GitHub Actions — BukuKredit

Dokumen ini merangkum konfigurasi **Build R8 Full Mode Tingkat Lanjut & Standalone Release APK (arm64-v8a)** (`v2.44.0`, Build `60`) serta seluruh alur **GitHub Actions CI/CD** untuk repositori `cahyonoAsr/BukuKredit`.

## 1. Optimasi R8 Full Mode Tingkat Lanjut, ABI Split arm64-v8a & Proteksi Resource
- **`gradle.properties`**:
  - `android.enableR8.fullMode=true` (R8 Full Mode aktif penuh untuk devirtualisasi, agresive tree-shaking, dan kelas repackaging maksimal)
  - `android.enableResourceOptimizations=true` (optimasi tabel resource & pengurangan ukuran APK)
- **`app/proguard-rules.pro`**:
  - `-optimizationpasses 5`, `-allowaccessmodification`, `-mergeinterfacesaggressively`
  - `-repackageclasses 'o'` & `-renamesourcefileattribute SourceFile` (menyembunyikan struktur paket/nama file `.kt` asli)
  - `-keepattributes ...,RuntimeVisibleParameterAnnotations,SourceFile,LineNumberTable` agar anotasi Firestore/Kotlin aman dan stack trace crash tetap bisa dideobfuskasi memakai `mapping.txt`
  - Keep rules aman (termasuk Bagian 10 R8 Full Mode) untuk model Firestore (`@Keep`, `@IgnoreExtraProperties`, `data.model.**`, `data.preferences.**`), `HybridMediaVault`, `VectorSignatureCodec`, `MasterEmailAlertForwarder`, `SuperUserNotificationStateStore`, `MainDatabaseMemoryAnalyzer`, `PoolCapacityOverflow`, Firebase App Check / reCAPTCHA, enum aplikasi, Coroutines, Credentials, Biometric, dan MMKV
  - Stripping `Log.v`, `Log.d`, `Log.i`, `Log.isLoggable`, serta trim pemeriksaan `kotlin.jvm.internal.Intrinsics` non-esensial (`Log.w` & `Log.e` tetap disimpan untuk diagnostik error)
- **`app/src/main/res/raw/keep.xml`**:
  - Melindungi resource dinamis (`recaptcha_site_key`, `firestore_database_id`, `super_user_alert_channel_id`, `ic_launcher_foreground`) agar tidak ikut terhapus oleh Android Resource Shrinker saat `isShrinkResources = true`.
- **`app/build.gradle.kts`**:
  - `isDebuggable = false`, `isJniDebuggable = false`, `isPseudoLocalesEnabled = false`
  - `isMinifyEnabled = true`, `isShrinkResources = true`, `isCrunchPngs = true`
  - **Standalone `arm64-v8a` ABI Split (`-PenableArm64ApkSplit=true`)**: mengaktifkan `splits.abi` khusus `arm64-v8a` (`isUniversalApk = false`) pada build `release` dengan tanda tangan resmi (`my-upload-key.jks`) tanpa mengganggu build `debug` maupun `bundleRelease` (`.aab`) Play Store.
  - `vcsInfo { include = false }` (tidak menyematkan metadata git ke dalam APK)

## 2. Daftar Workflow GitHub Actions R8 Pipeline
| Workflow | Pemicu | Output Utama |
| :--- | :--- | :--- |
| `.github/workflows/build-r8-release.yml` | Push tag `v*` atau manual (`workflow_dispatch`) | Pilih target `r8_apk`, `arm64_release_apk`, `release_aab`, atau `all` + publikasi GitHub Releases otomatis |
| `.github/workflows/build-standalone-arm64-release.yml` | Push tag `v*-arm64` atau manual | Standalone Release APK `arm64-v8a` + R8 Full Mode + official signing key |
| `.github/workflows/build-apk.yml` | Push ke `main`/`master`/`develop` (skip file `.md`) atau manual | Build cepat APK `r8` (default), `debug`, atau `both` beserta guard keamanan, Hybrid Media Vault & BYOB parity |
| `.github/workflows/android-ci-autofix.yml` | Push / Pull Request / Manual / Webhook crash | Static security guard, R8 Full Mode guard, Unit Test, Android Lint, serta verifikasi R8 penuh pada PR/manual (menghindari dobel build R8 saat push ke `main`) |

## 3. Daftar GitHub Secrets yang Diperlukan
Tambahkan melalui **GitHub Repository → Settings → Secrets and variables → Actions → New repository secret**:

| Secret | Wajib? | Keterangan |
| :--- | :---: | :--- |
| `GOOGLE_SERVICES_JSON_BASE64` / `GOOGLE_SERVICES_JSON` | **Wajib** | Base64 atau isi JSON mentah dari `app/google-services.json`. Workflow menerima salah satu nama secret tersebut dan otomatis memvalidasi JSON & `package_name` `com.bukukredit.bukukredit`. |
| `RELEASE_KEYSTORE_BASE64` | **Wajib (Release arm64-v8a & Play Store)** | Base64 dari `my-upload-key.jks` untuk menandatangani Standalone Release APK `arm64-v8a` & Play Store `.aab`. |
| `STORE_PASSWORD` | **Wajib (Release)** | Password keystore rilis resmi. |
| `KEY_PASSWORD` | **Wajib (Release)** | Password key alias rilis resmi. |
| `KEY_ALIAS` | Opsional (default: `upload`) | Alias key rilis resmi di dalam keystore. |
| `DEBUG_KEYSTORE_BASE64` | Opsional (R8 Debug-Signed APK) | Base64 dari `debug.keystore` untuk workflow `build-r8-release.yml` target `r8_apk` dan `build-apk.yml`. |
| `FIREBASE_VAPID_KEY` | Opsional | VAPID Key Web Push / FCM (beserta secret `FIREBASE_*` lain di `.env.example` jika ingin menimpa konfigurasi `.env`). |
| `FIREBASE_APPCHECK_DEBUG_TOKEN` | Opsional | Token debug Firebase App Check jika ingin dimasukkan ke `.env` saat build CI. |

> Jangan pernah meng-commit `app/google-services.json`, `debug.keystore`, `.env`, atau `my-upload-key.jks` (`*.jks` / `*.keystore` / `*.p12`) ke repositori GitHub.

## 4. Verifikasi Otomatis di GitHub Actions
Setiap pipeline R8 otomatis menjalankan:
1. Setup JDK 21 + alokasi heap Gradle aman (`-Xmx4g`, `--max-workers=2` pada CI) + persetujuan lisensi Android SDK via `sdkmanager`.
2. Validasi `app/google-services.json` & verifikasi tanda tangan keystore (`keytool -list` + pencocokan SHA-1 OAuth).
3. Static security, R8 Full Mode, Hybrid Media Vault & BYOB guard (zero hardcoded API keys, zero DCL, zero persistent Foreground Service, zero prohibited auth, `firestore.rules == assets/tenant_firestore.rules`, `android.enableR8.fullMode=true`, `android.enableResourceOptimizations=true`, keep rules `HybridMediaVault` & `VectorSignatureCodec`, serta validasi sintaks skrip bash).
4. Unit tests (`:app:testDebugUnitTest`).
5. Build R8 Full Mode (`scripts/build-r8-advanced.sh` / `scripts/build-standalone-arm64-release.sh` / `bundleRelease`) + verifikasi `apksigner verify`, `zipalign` (16 KB / 4-byte), `aapt2 dump badging` (non-debuggable), arsip `mapping.zip`, dan checksum `.sha256`.
6. Pembersihan file kredensial sementara (`debug.keystore`, `my-upload-key.jks`, `app/google-services.json`, `.env`) di akhir job.

## 5. Cara Menjalankan Build R8 di GitHub Actions
1. **Otomatis saat Push ke `main`**:
   - Push/Sync dari AI Studio ke GitHub otomatis menjalankan **Build Android APK** (varian default `r8`) dan **Android CI**.
2. **Manual (`workflow_dispatch`) untuk Rilis Lengkap**:
   - Buka tab **Actions → Build Advanced R8 & GitHub Release → Run workflow**.
   - Pilih `build_target`: `r8_apk`, `arm64_release_apk`, `release_aab`, atau `all`, lalu centang `create_github_release` bila ingin menerbitkan langsung ke **GitHub Releases**.
3. **Otomatis lewat Git Tag**:
   ```bash
   git tag v2.44.0
   git push origin v2.44.0
   ```
   Atau khusus Standalone Release `arm64-v8a`:
   ```bash
   git tag v2.44.0-arm64
   git push origin v2.44.0-arm64
   ```

## 6. Dekode Stack Trace R8 dengan `mapping.txt`
Setiap rilis menghasilkan `BukuKredit-v<versi>-r8-mapping.zip` (dan `BukuKredit-v<versi>-release-mapping.zip` untuk Play Store) yang berisi `mapping.txt`, `seeds.txt`, `usage.txt`, `configuration.txt`, dan `resources.txt`.
Gunakan tool `retrace` (tersedia di Android SDK / R8 jar) untuk mengembalikan stack trace terobfuskasi:
```bash
retrace mapping.txt stacktrace.txt
```
