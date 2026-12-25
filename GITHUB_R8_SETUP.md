# Panduan Build R8 Tingkat Lanjut & GitHub Actions — BukuKredit

Dokumen ini merangkum konfigurasi **Build R8 Tingkat Lanjut** (`v2.41.0`, Build `57`) serta alur **GitHub Actions CI/CD** untuk repositori `cahyonoAsr/BukuKredit`.

## 1. Optimasi R8 Tingkat Lanjut & Proteksi Resource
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
  - `ndk.abiFilters` untuk varian `r8` disetel ke `arm64-v8a` & `armeabi-v7a` agar lib emulator `x86`/`x86_64` tidak ikut terkemas (varian `release` AAB tetap membawa seluruh ABI untuk split Google Play)
  - `vcsInfo { include = false }` (tidak menyematkan metadata git ke dalam APK)
  - Pembersihan `packaging.resources.excludes` untuk lisensi/metadata/proto redundan (tetap mempertahankan `META-INF/services/**` dan `assets/dexopt/baseline.prof*`)

## 2. Daftar GitHub Secrets yang Diperlukan
Tambahkan melalui **GitHub Repository → Settings → Secrets and variables → Actions → New repository secret**:

| Secret | Wajib? | Keterangan |
| :--- | :---: | :--- |
| `GOOGLE_SERVICES_JSON_BASE64` / `GOOGLE_SERVICES_JSON` | **Wajib** | Base64 atau isi JSON mentah dari `app/google-services.json`. Workflow menerima salah satu nama secret tersebut dan otomatis memvalidasi JSON & `package_name` `com.bukukredit.bukukredit`. |
| `DEBUG_KEYSTORE_BASE64` | **Disarankan (R8 APK)** | Base64 dari `debug.keystore` (SHA-1 `51:A1:8F:AD:CB:0C:4F:39:88:1E:AE:76:3A:6C:C6:65:CD:36:17:2E`). Jika belum diisi, workflow otomatis memakai `debug.keystore.base64` dari repositori (jika ada). |
| `RELEASE_KEYSTORE_BASE64` | Opsional (Play Store) | Base64 dari `my-upload-key.jks` untuk build `:app:bundleRelease` (`.aab`) & `:app:assembleRelease` (`.apk`). |
| `STORE_PASSWORD` | Opsional (Play Store) | Password keystore rilis Play Store. |
| `KEY_PASSWORD` | Opsional (Play Store) | Password key alias rilis Play Store. |
| `KEY_ALIAS` | Opsional (Play Store) | Alias key rilis (default: `upload`). |
| `FIREBASE_VAPID_KEY` | Opsional | VAPID Key Web Push / FCM (beserta secret `FIREBASE_*` lain di `.env.example` jika ingin menimpa konfigurasi `.env`). |
| `FIREBASE_APPCHECK_DEBUG_TOKEN` | Opsional | Token debug Firebase App Check jika ingin dimasukkan ke `.env` saat build CI. |

> Jangan pernah meng-commit `app/google-services.json`, `debug.keystore`, `.env`, atau `my-upload-key.jks` (`*.jks` / `*.keystore` / `*.p12`) ke repositori GitHub.

## 3. Verifikasi Otomatis di GitHub Actions
Setiap build R8 di `.github/workflows/build-r8-release.yml` otomatis menjalankan:
1. Setup JDK 21 + persetujuan lisensi Android SDK via `sdkmanager` bawaan runner (mendukung `compileSdk 36.1` tanpa error paket `tools` lama).
2. Validasi `app/google-services.json` & verifikasi tanda tangan keystore (`keytool -list`) sebelum Gradle berjalan.
3. Static security & Play policy guard (zero hardcoded API keys, zero DCL, zero persistent Foreground Service).
4. Unit tests (`:app:testDebugUnitTest`) + unggah laporan HTML + Android Lint opsional.
5. Verifikasi hasil R8 APK: `apksigner verify`, `zipalign` (16 KB / 4-byte), `aapt2 dump badging` (pastikan non-debuggable), anti-bocor ABI `x86`/`x86_64`, arsip `mapping.zip`, dan checksum `.sha256`.
6. Verifikasi hasil Play Store Release (jika keystore tersedia): `jarsigner -verify` untuk `.aab`, `apksigner` + `zipalign` untuk `.apk`, serta arsip `BukuKredit-v<versi>-release-mapping.zip` untuk Play Console.
7. Pembersihan file kredensial sementara (`debug.keystore`, `my-upload-key.jks`, `app/google-services.json`, `.env`) di akhir job.

## 4. Cara Menjalankan Build R8 di GitHub Actions
1. **Manual (`workflow_dispatch`)**:
   - Buka tab **Actions → Build Advanced R8 & GitHub Release → Run workflow**.
   - Pilih `build_target`: `r8_apk`, `release_aab`, atau `all`.
   - Opsi tambahan: `create_github_release`, `prerelease`, `run_lint`, `allow_ephemeral_keystore` (uji build non-release), dan `release_notes`.
2. **Otomatis lewat Git Tag**:
   ```bash
   git tag v2.41.0
   git push origin v2.41.0
   ```
   Workflow otomatis membangun R8 APK (dan Release AAB/APK jika keystore Play Store telah diset), memverifikasi tanda tangan & alignment, membuat `.sha256` + arsip `mapping.zip`, lalu menerbitkan GitHub Release lengkap dengan catatan rilis dan checksum.
3. **Lokal**:
   ```bash
   ./scripts/build-r8-advanced.sh
   ```

## 5. Dekode Stack Trace R8 dengan `mapping.txt`
Setiap rilis menghasilkan `BukuKredit-v<versi>-r8-mapping.zip` (dan `BukuKredit-v<versi>-release-mapping.zip` untuk Play Store) yang berisi `mapping.txt`, `seeds.txt`, `usage.txt`, `configuration.txt`, dan `resources.txt`.
Gunakan tool `retrace` (tersedia di Android SDK / R8 jar) untuk mengembalikan stack trace terobfuskasi:
```bash
retrace mapping.txt stacktrace.txt
```
