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

echo "==> BukuKredit Advanced R8 Build (BYOB Ready): v${VERSION_NAME} (Build ${VERSION_CODE})"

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
  echo "::error::Exclude META-INF/version-control-info.textproto wajib ada di app/build.gradle.kts agar build R8 tidak membocorkan metadata VCS!" >&2
  exit 1
fi
echo "==> Verifikasi R8 Full Mode, Resource Optimizations, Hybrid Media & BYOB Cleanup Keep Rules: AKTIF"

GRADLE_ARGS=(--console=plain --stacktrace)
if [[ "${CI:-}" == "true" ]]; then
  GRADLE_ARGS+=(--no-daemon --max-workers=2)
fi

./gradlew :app:assembleR8 "${GRADLE_ARGS[@]}"

SRC_APK="app/build/outputs/apk/r8/app-r8.apk"
OUT_DIR="app/build/outputs/apk/r8"
OUT_APK="${OUT_DIR}/BukuKredit-v${VERSION_NAME}-r8.apk"
SHA_FILE="${OUT_APK}.sha256"
MAPPING_DIR="app/build/outputs/mapping/r8"
MAPPING_TXT="${MAPPING_DIR}/mapping.txt"
MAPPING_ZIP="${OUT_DIR}/BukuKredit-v${VERSION_NAME}-r8-mapping.zip"
MERGED_MANIFEST="app/build/intermediates/merged_manifest/r8/processR8MainManifest/AndroidManifest.xml"

if [[ ! -f "$SRC_APK" ]]; then
  echo "ERROR: APK hasil build tidak ditemukan: $SRC_APK" >&2
  exit 1
fi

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
echo "==> Verifikasi integritas arsip APK (unzip -tq)"
unzip -tq "$OUT_APK"

# 1. Verify APK signature (including v2/v3 scheme diagnostics)
if [[ -n "$BT_DIR" && -x "$BT_DIR/apksigner" ]]; then
  echo "==> Verifikasi tanda tangan APK ($BT_DIR/apksigner)"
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
    echo "::error::APK R8 masih memiliki flag application-debuggable!" >&2
    exit 1
  fi
  MANIFEST_TREE="$("$BT_DIR/aapt2" dump xmltree "$OUT_APK" --file AndroidManifest.xml 2>/dev/null || "$BT_DIR/aapt2" dump xmltree --file AndroidManifest.xml "$OUT_APK")"
  if ! grep -Fq 'com.bukukredit.bukukredit' <<< "$MANIFEST_TREE" || ! grep -Fq 'MainActivity' <<< "$MANIFEST_TREE"; then
    echo "::error::Binary AndroidManifest.xml di dalam APK R8 gagal di-parse atau kehilangan MainActivity!" >&2
    exit 1
  fi
  echo "==> APK R8 terkonfirmasi v${VERSION_NAME} (Build ${VERSION_CODE}), non-debuggable, binary AndroidManifest.xml valid."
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

# 4. Verify merged manifest stays free from persistent foreground service & debuggable flags
if [[ -f "$MERGED_MANIFEST" ]]; then
  if grep -nE "SuperUserRealtimeAlertService|FOREGROUND_SERVICE" "$MERGED_MANIFEST"; then
    echo "::error::Ditemukan referensi Foreground Service yang dilarang pada merged manifest R8!" >&2
    exit 1
  fi
  if grep -nE 'android:debuggable="true"' "$MERGED_MANIFEST"; then
    echo "::error::Ditemukan android:debuggable=\"true\" pada merged manifest R8!" >&2
    exit 1
  fi
  echo "==> Merged manifest R8 bersih (non-debuggable, tanpa FOREGROUND_SERVICE)."
fi

# 5. Verify no emulator x86/x86_64 native libs or VCS/debug probe metadata leaked into R8 APK
APK_LISTING="$(unzip -l "$OUT_APK")"
if grep -qE "lib/(x86|x86_64)/" <<< "$APK_LISTING"; then
  echo "::error::Ditemukan native library emulator x86/x86_64 pada APK R8!" >&2
  exit 1
fi
if grep -nE "META-INF/version-control-info\.textproto|DebugProbesKt\.bin" <<< "$APK_LISTING"; then
  echo "::error::Ditemukan metadata VCS atau DebugProbesKt.bin pada APK R8!" >&2
  exit 1
fi
if ! grep -Fq "assets/tenant_firestore.rules" <<< "$APK_LISTING"; then
  echo "::error::Asset BYOB assets/tenant_firestore.rules tidak ditemukan di dalam APK R8!" >&2
  exit 1
fi
echo "==> Verifikasi asset BYOB (assets/tenant_firestore.rules) di dalam APK R8: OK"

# 6. Verify R8 mapping.txt was generated with real obfuscation entries and archive mapping files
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
  echo "==> Arsip mapping R8 tersimpan: $MAPPING_ZIP ($(du -h "$MAPPING_ZIP" | cut -f1), ${MAPPING_LINES} baris mapping)"
fi

# 7. Generate SHA-256 checksum
sha256sum "$OUT_APK" | tee "$SHA_FILE"

echo "==> Ringkasan Isi & Ukuran APK"
APK_BYTES="$(wc -c < "$OUT_APK" | tr -d ' ')"
DEX_COUNT="$(grep -cE 'classes[0-9]*\.dex$' <<< "$APK_LISTING" || true)"
if [[ "$DEX_COUNT" -lt 1 ]]; then
  echo "::error::Tidak ditemukan file classes.dex di dalam APK R8!" >&2
  exit 1
fi
echo "APK: $OUT_APK (${APK_BYTES} bytes / $(du -h "$OUT_APK" | cut -f1), DEX files: ${DEX_COUNT}, R8 mapping lines: ${MAPPING_LINES})"
grep -E "classes.*\.dex|lib/.*\.so$|resources\.arsc|baseline\.prof|META-INF/version-control-info|META-INF/.*LICENSE" <<< "$APK_LISTING" || true
echo "==> Selesai: BukuKredit v${VERSION_NAME} (Build ${VERSION_CODE})"
