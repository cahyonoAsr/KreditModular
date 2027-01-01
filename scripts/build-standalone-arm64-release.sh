#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

VERSION_NAME="$(awk -F'"' '/^[[:space:]]*versionName[[:space:]]*=/{print $2; exit}' app/build.gradle.kts)"
VERSION_CODE="$(awk -F'=' '/^[[:space:]]*versionCode[[:space:]]*=/{gsub(/[^0-9]/, "", $2); print $2; exit}' app/build.gradle.kts)"

if [[ -z "$VERSION_NAME" || -z "$VERSION_CODE" ]]; then
  echo "::error::Gagal membaca versionName/versionCode dari app/build.gradle.kts" >&2
  exit 1
fi

KEYSTORE_FILE="${KEYSTORE_PATH:-${ROOT_DIR}/my-upload-key.jks}"
if [[ ! -f "$KEYSTORE_FILE" ]]; then
  echo "ERROR: Keystore rilis resmi tidak ditemukan di: $KEYSTORE_FILE" >&2
  echo "Setel environment KEYSTORE_PATH atau pastikan my-upload-key.jks tersedia." >&2
  exit 1
fi
if [[ -z "${STORE_PASSWORD:-}" || -z "${KEY_PASSWORD:-}" ]]; then
  echo "ERROR: STORE_PASSWORD dan KEY_PASSWORD wajib diset untuk menandatangani Release APK resmi." >&2
  exit 1
fi

echo "==> BukuKredit Standalone Release APK (arm64-v8a ABI Split + R8 Shrinking + BYOB Ready + Official Key): v${VERSION_NAME} (Build ${VERSION_CODE})"

if [[ ! -s "firestore.rules" ]]; then
  echo "ERROR: firestore.rules tidak ditemukan atau kosong!" >&2
  exit 1
fi
if [[ ! -s "app/src/main/assets/tenant_firestore.rules" ]] || ! cmp -s "firestore.rules" "app/src/main/assets/tenant_firestore.rules"; then
  echo "==> Menyelaraskan otomatis app/src/main/assets/tenant_firestore.rules dari firestore.rules..."
  cp -f "firestore.rules" "app/src/main/assets/tenant_firestore.rules"
fi
if ! cmp -s "firestore.rules" "app/src/main/assets/tenant_firestore.rules"; then
  echo "ERROR: app/src/main/assets/tenant_firestore.rules tetap tidak sinkron dengan firestore.rules!" >&2
  exit 1
fi
echo "==> Verifikasi sinkronisasi aturan BYOB (firestore.rules == assets/tenant_firestore.rules): OK"

if ! grep -q '^android\.enableR8\.fullMode=true' gradle.properties; then
  echo "ERROR: android.enableR8.fullMode=true tidak aktif di gradle.properties!" >&2
  exit 1
fi
if ! grep -q '^android\.enableResourceOptimizations=true' gradle.properties; then
  echo "ERROR: android.enableResourceOptimizations=true tidak aktif di gradle.properties!" >&2
  exit 1
fi
if ! grep -q 'HybridMediaVault' app/proguard-rules.pro || ! grep -q 'VectorSignatureCodec' app/proguard-rules.pro || ! grep -q 'FirebaseProjectCleanupEngine' app/proguard-rules.pro; then
  echo "::error::Keep rules R8 Full Mode untuk HybridMediaVault / VectorSignatureCodec / FirebaseProjectCleanupEngine tidak lengkap di app/proguard-rules.pro!" >&2
  exit 1
fi
if ! grep -Fq 'META-INF/version-control-info.textproto' app/build.gradle.kts; then
  echo "::error::Exclude META-INF/version-control-info.textproto wajib ada di app/build.gradle.kts!" >&2
  exit 1
fi
echo "==> Verifikasi R8 Full Mode, Resource Optimizations, Hybrid Media & BYOB Cleanup Keep Rules: AKTIF"

GRADLE_ARGS=(-PenableArm64ApkSplit=true --console=plain --stacktrace)
if [[ "${CI:-}" == "true" ]]; then
  GRADLE_ARGS+=(--no-daemon --max-workers=2)
fi

./gradlew :app:assembleRelease "${GRADLE_ARGS[@]}"

OUT_DIR="app/build/outputs/apk/release"
SRC_APK="${OUT_DIR}/app-arm64-v8a-release.apk"
if [[ ! -f "$SRC_APK" ]]; then
  SRC_APK="$(find "$OUT_DIR" -maxdepth 1 -type f -name '*arm64-v8a*release*.apk' | head -n1 || true)"
fi
if [[ -z "$SRC_APK" || ! -f "$SRC_APK" ]]; then
  echo "ERROR: APK Release arm64-v8a hasil build tidak ditemukan di $OUT_DIR" >&2
  ls -la "$OUT_DIR" || true
  exit 1
fi

OUT_APK="${OUT_DIR}/BukuKredit-v${VERSION_NAME}-arm64-v8a-release.apk"
SHA_FILE="${OUT_APK}.sha256"
MAPPING_DIR="app/build/outputs/mapping/release"
MAPPING_TXT="${MAPPING_DIR}/mapping.txt"
MAPPING_ZIP="${OUT_DIR}/BukuKredit-v${VERSION_NAME}-arm64-v8a-release-mapping.zip"
MERGED_MANIFEST="app/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml"

cp -f "$SRC_APK" "$OUT_APK"

# Detect latest Android build-tools in ANDROID_HOME / ANDROID_SDK_ROOT
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
BT_DIR=""
if [[ -n "$SDK_ROOT" && -d "$SDK_ROOT/build-tools" ]]; then
  LATEST_BT="$(ls -1 "$SDK_ROOT/build-tools" | sort -V | awk 'END{print}')"
  if [[ -n "$LATEST_BT" && -d "$SDK_ROOT/build-tools/${LATEST_BT}" ]]; then
    BT_DIR="$SDK_ROOT/build-tools/${LATEST_BT}"
  fi
fi

# 0. Verify APK archive integrity (ensure no corrupt ZIP streams/blocks)
echo "==> Verifikasi integritas arsip Release APK (unzip -tq)"
unzip -tq "$OUT_APK"

# 1. Verify Official Release APK signature
if [[ -n "$BT_DIR" && -x "$BT_DIR/apksigner" ]]; then
  echo "==> Verifikasi tanda tangan Release APK ($BT_DIR/apksigner)"
  "$BT_DIR/apksigner" verify --verbose --print-certs "$OUT_APK"
else
  echo "WARNING: apksigner tidak ditemukan di ANDROID_HOME/build-tools, melewati verifikasi tanda tangan." >&2
fi

# 2. Verify APK zipalign (16 KB page alignment for Android 15+/16, fallback to 4-byte)
if [[ -n "$BT_DIR" && -x "$BT_DIR/zipalign" ]]; then
  echo "==> Verifikasi zipalign APK ($BT_DIR/zipalign)"
  if "$BT_DIR/zipalign" -c -P 16 4 "$OUT_APK" >/dev/null 2>&1; then
    echo "==> zipalign 16 KB page alignment: OK"
  elif "$BT_DIR/zipalign" -c -p 4 "$OUT_APK" >/dev/null 2>&1; then
    echo "==> zipalign 4-byte page alignment: OK"
  else
    echo "::error::Verifikasi zipalign gagal untuk $OUT_APK!" >&2
    exit 1
  fi
fi

# 3. Verify APK badging (package name, versionCode, versionName & non-debuggable)
if [[ -n "$BT_DIR" && -x "$BT_DIR/aapt2" ]]; then
  echo "==> Verifikasi metadata APK ($BT_DIR/aapt2)"
  BADGING="$("$BT_DIR/aapt2" dump badging "$OUT_APK")"
  head -n 3 <<< "$BADGING"
  if ! grep -Fq "package: name='com.bukukredit.bukukredit'" <<< "$BADGING"; then
    echo "::error::Package name APK tidak cocok dengan com.bukukredit.bukukredit!" >&2
    exit 1
  fi
  if ! grep -Fq "versionCode='${VERSION_CODE}'" <<< "$BADGING"; then
    echo "::error::versionCode APK tidak cocok dengan ${VERSION_CODE}!" >&2
    exit 1
  fi
  if ! grep -Fq "versionName='${VERSION_NAME}'" <<< "$BADGING"; then
    echo "::error::versionName APK tidak cocok dengan ${VERSION_NAME}!" >&2
    exit 1
  fi
  if grep -Fq "application-debuggable" <<< "$BADGING"; then
    echo "::error::APK Release masih memiliki flag application-debuggable!" >&2
    exit 1
  fi
  MANIFEST_TREE="$("$BT_DIR/aapt2" dump xmltree "$OUT_APK" --file AndroidManifest.xml 2>/dev/null || "$BT_DIR/aapt2" dump xmltree --file AndroidManifest.xml "$OUT_APK")"
  if ! grep -Fq 'com.bukukredit.bukukredit' <<< "$MANIFEST_TREE" || ! grep -Fq 'MainActivity' <<< "$MANIFEST_TREE"; then
    echo "::error::Binary AndroidManifest.xml di dalam APK Release gagal di-parse atau kehilangan MainActivity!" >&2
    exit 1
  fi
  echo "==> APK Release terkonfirmasi v${VERSION_NAME} (Build ${VERSION_CODE}), non-debuggable, binary AndroidManifest.xml valid."
fi

# 3b. Verify AndroidManifest.xml is non-empty and resources.arsc is stored uncompressed (mandatory for Android 11-16)
python3 - "$OUT_APK" <<'PY'
import sys, zipfile
apk = sys.argv[1]
with zipfile.ZipFile(apk, "r") as zf:
    info_manifest = zf.getinfo("AndroidManifest.xml")
    info_arsc = zf.getinfo("resources.arsc")
    if info_manifest.file_size <= 0:
        print("::error::AndroidManifest.xml di dalam APK berukuran 0 byte!", file=sys.stderr)
        raise SystemExit(1)
    if info_arsc.compress_type != zipfile.ZIP_STORED:
        print(f"::error::resources.arsc terkompresi (compress_type={info_arsc.compress_type}); wajib STORED untuk Android 11+!", file=sys.stderr)
        raise SystemExit(1)
    print(f"==> Verifikasi struktur APK: AndroidManifest.xml ({info_manifest.file_size} B) & resources.arsc (STORED, {info_arsc.file_size} B) OK.")
PY

# 4. Verify merged manifest stays clean (non-debuggable, no prohibited foreground service)
if [[ -f "$MERGED_MANIFEST" ]]; then
  if grep -nE "SuperUserRealtimeAlertService|FOREGROUND_SERVICE" "$MERGED_MANIFEST"; then
    echo "::error::Ditemukan referensi Foreground Service yang dilarang pada merged manifest Release!" >&2
    exit 1
  fi
  if grep -nE 'android:debuggable="true"' "$MERGED_MANIFEST"; then
    echo "::error::Ditemukan android:debuggable=\"true\" pada merged manifest Release!" >&2
    exit 1
  fi
  echo "==> Merged manifest Release bersih (non-debuggable, tanpa FOREGROUND_SERVICE)."
fi

# 5. Strictly verify ABI Split purity & hygiene: ONLY arm64-v8a native libs allowed!
APK_LISTING="$(unzip -l "$OUT_APK")"
if grep -qE "lib/(armeabi-v7a|armeabi|x86|x86_64|mips)/" <<< "$APK_LISTING"; then
  echo "::error::Ditemukan native library non-arm64-v8a di dalam Standalone arm64-v8a APK!" >&2
  grep -E "lib/.*\.so$" <<< "$APK_LISTING" || true
  exit 1
fi
if grep -nE "META-INF/version-control-info\.textproto|DebugProbesKt\.bin" <<< "$APK_LISTING"; then
  echo "::error::Ditemukan metadata VCS atau DebugProbesKt.bin pada Release APK!" >&2
  exit 1
fi
if ! grep -Fq "assets/tenant_firestore.rules" <<< "$APK_LISTING"; then
  echo "::error::Asset BYOB assets/tenant_firestore.rules tidak ditemukan di dalam Standalone Release APK!" >&2
  exit 1
fi
echo "==> Verifikasi ABI Split arm64-v8a & asset BYOB: OK (bebas armeabi-v7a, x86, x86_64)."

# 6. Verify R8 shrinking mapping.txt was generated and archive mapping files
if [[ ! -s "$MAPPING_TXT" ]]; then
  echo "::error::R8 mapping.txt tidak ditemukan atau kosong di $MAPPING_TXT!" >&2
  exit 1
fi
MAPPING_LINES="$(wc -l < "$MAPPING_TXT" | tr -d ' ')"
if [[ "$MAPPING_LINES" -lt 100 ]]; then
  echo "::error::R8 mapping.txt terlalu kecil (${MAPPING_LINES} baris) — pastikan R8 obfuscation aktif!" >&2
  exit 1
fi

rm -f "$MAPPING_ZIP"
FILES_TO_ZIP=()
for f in mapping.txt seeds.txt usage.txt configuration.txt resources.txt; do
  if [[ -f "${MAPPING_DIR}/${f}" ]]; then
    FILES_TO_ZIP+=("$f")
  fi
done
if [[ ${#FILES_TO_ZIP[@]} -gt 0 ]]; then
  (cd "$MAPPING_DIR" && zip -q -9 "${ROOT_DIR}/${MAPPING_ZIP}" "${FILES_TO_ZIP[@]}")
  echo "==> Arsip mapping R8 Release tersimpan: $MAPPING_ZIP ($(du -h "$MAPPING_ZIP" | cut -f1), ${MAPPING_LINES} baris mapping)"
fi

# 7. Generate SHA-256 checksum
sha256sum "$OUT_APK" | tee "$SHA_FILE"

echo "==> Ringkasan Isi & Ukuran Standalone Release APK (arm64-v8a)"
APK_BYTES="$(wc -c < "$OUT_APK" | tr -d ' ')"
DEX_COUNT="$(grep -cE 'classes[0-9]*\.dex$' <<< "$APK_LISTING" || true)"
if [[ "$DEX_COUNT" -lt 1 ]]; then
  echo "::error::Tidak ditemukan file classes.dex di dalam Standalone Release APK!" >&2
  exit 1
fi
echo "APK: $OUT_APK (${APK_BYTES} bytes / $(du -h "$OUT_APK" | cut -f1), DEX files: ${DEX_COUNT}, R8 mapping lines: ${MAPPING_LINES})"
grep -E "classes.*\.dex|lib/.*\.so$|resources\.arsc|baseline\.prof" <<< "$APK_LISTING" || true
echo "==> Selesai: BukuKredit v${VERSION_NAME} (Build ${VERSION_CODE}) — Standalone arm64-v8a Release"
