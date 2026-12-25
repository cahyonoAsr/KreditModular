#!/usr/bin/env python3
"""Resilient Firebase google-services.json restorer for GitHub Actions workflows.

Supports:
- Raw JSON (including smart quotes, BOM, zero-width chars, markdown code fences,
  JSON-escaped string wrappers, trailing commas, and surrounding label text)
- Base64 & URL-safe Base64 (including whitespace/newlines, missing padding,
  prefix labels like GOOGLE_SERVICES_JSON_BASE64=..., accidental 1-8 stray
  leading/trailing copy-paste characters, double-Base64, and gzip-compressed JSON)
- Optional ephemeral CI-only fallback (--allow-ephemeral) for unit test & lint runs
  when secrets are absent or malformed, while strictly requiring a valid Firebase
  config for APK/AAB release builds.
"""

from __future__ import annotations

import argparse
import base64
import gzip
import json
import os
import re
import sys
from typing import Optional, Tuple

EPHEMERAL_CI_JSON = {
    "project_info": {
        "project_number": "000000000000",
        "project_id": "ci-ephemeral-bukukredit",
        "storage_bucket": "ci-ephemeral-bukukredit.firebasestorage.app",
    },
    "client": [
        {
            "client_info": {
                "mobilesdk_app_id": "1:000000000000:android:0000000000000000000000",
                "android_client_info": {
                    "package_name": "com.bukukredit.bukukredit",
                },
            },
            "oauth_client": [
                {
                    "client_id": "000000000000-ciephemeral.apps.googleusercontent.com",
                    "client_type": 3,
                }
            ],
            "api_key": [
                {
                    "current_key": "CI-EPHEMERAL-KEY-NOT-FOR-RELEASE",
                }
            ],
            "services": {
                "appinvite_service": {
                    "other_platform_oauth_client": [
                        {
                            "client_id": "000000000000-ciephemeral.apps.googleusercontent.com",
                            "client_type": 3,
                        }
                    ]
                }
            },
        }
    ],
    "configuration_version": "1",
}

# Common UTF-8 Base64 starts of JSON objects ("{\n", "{\"", "{\r\n", "{ ", " {", "\n{")
BASE64_JSON_ANCHORS = ("ewog", "eyJw", "eyJ", "ew0K", "ew0", "IHs", "IAo", "Cns")


def strip_wrappers(text: str) -> str:
    t = re.sub(r"[\ufeff\u200b\u200c\u200d\u2060]", "", text).strip()
    # Strip complete or partial markdown code fences
    fence = re.match(r"^```(?:json|text|txt|base64)?\s*\n?(.*?)(?:\n?```)?$", t, flags=re.IGNORECASE | re.DOTALL)
    if fence and t.startswith("```"):
        t = fence.group(1).strip()
    # Normalize curly/smart quotes from mobile clipboards
    t = (
        t.replace("\u201c", '"')
        .replace("\u201d", '"')
        .replace("\u201e", '"')
        .replace("\u2018", "'")
        .replace("\u2019", "'")
    )
    return t


def is_valid_google_services(obj: object) -> bool:
    if not isinstance(obj, dict):
        return False
    return isinstance(obj.get("project_info"), dict) and isinstance(obj.get("client"), list)


def try_parse_json(text: str) -> Tuple[Optional[dict], Optional[str], str]:
    t = strip_wrappers(text)
    if not t:
        return None, None, "empty"

    candidates = [t]
    # Unwrap JSON-encoded string literal like "{\"project_info\": ...}"
    if (t.startswith('"') and t.endswith('"')) or (t.startswith("'") and t.endswith("'")):
        try:
            unwrapped = json.loads(t)
            if isinstance(unwrapped, str):
                candidates.append(unwrapped.strip())
        except Exception:
            pass
    # Unescape \" if pasted from an escaped string
    if '\\"' in t and '"project_info"' not in t:
        candidates.append(t.replace('\\"', '"').replace("\\n", "\n"))

    last_err = "not_json_object"
    for cand in candidates:
        slices = []
        if cand.startswith("{"):
            slices.append(cand)
        first, last = cand.find("{"), cand.rfind("}")
        if first != -1 and last > first:
            s = cand[first : last + 1]
            if s not in slices:
                slices.append(s)

        for sl in slices:
            for variant in (sl, re.sub(r",\s*([}\]])", r"\1", sl)):
                try:
                    parsed = json.loads(variant)
                    if isinstance(parsed, str):
                        parsed = json.loads(parsed)
                    if is_valid_google_services(parsed):
                        normalized = json.dumps(parsed, indent=2, ensure_ascii=False)
                        return parsed, normalized, ""
                    last_err = "missing_project_info_or_client"
                except Exception as exc:
                    last_err = f"json:{type(exc).__name__}"
    return None, None, last_err


def try_b64_decode_bytes(token: str) -> Optional[bytes]:
    if len(token) < 16:
        return None
    # Strip any '=' that might be followed by stray chars, or fix padding
    candidates = [token]
    eq_idx = token.find("=")
    if eq_idx != -1 and eq_idx >= len(token) - 12:
        # Keep up to two '=' characters starting at eq_idx
        end = eq_idx
        while end < len(token) and token[end] == "=" and (end - eq_idx) < 2:
            end += 1
        trimmed = token[:end]
        if trimmed != token:
            candidates.append(trimmed)
    # Also try trimming 1..3 stray trailing chars if length % 4 != 0
    rem = len(token) % 4
    if rem != 0:
        candidates.append(token[:-rem])
    if len(token) > 20:
        for cut in (1, 2, 3):
            candidates.append(token[:-cut])

    seen = set()
    for cand in candidates:
        c = cand.rstrip("=")
        if not c or c in seen or (len(c) % 4) == 1:
            continue
        seen.add(c)
        pad = (-len(c)) % 4
        padded = c + ("=" * pad)
        for decoder in (base64.b64decode, base64.urlsafe_b64decode):
            try:
                raw = decoder(padded.encode("ascii"))
                if raw:
                    return raw
            except Exception:
                continue
    return None


def decode_bytes_to_json(raw_bytes: bytes, depth: int = 0) -> Tuple[Optional[dict], Optional[str], str]:
    if raw_bytes.startswith(b"\x1f\x8b"):
        try:
            raw_bytes = gzip.decompress(raw_bytes)
        except Exception:
            pass

    for enc in ("utf-8", "utf-8-sig", "utf-16", "latin-1"):
        try:
            text = raw_bytes.decode(enc)
        except Exception:
            continue
        parsed, norm, _ = try_parse_json(text)
        if parsed is not None:
            return parsed, norm, "base64" if depth == 0 else "double_base64"
        # Double-base64 support
        if depth == 0 and len(text.strip()) >= 32:
            nested_parsed, nested_norm, nested_fmt, _ = decode_base64_candidates(text, depth=1)
            if nested_parsed is not None:
                return nested_parsed, nested_norm, nested_fmt
    return None, None, "b64_decoded_not_valid_google_services_json"


def decode_base64_candidates(raw: str, depth: int = 0) -> Tuple[Optional[dict], Optional[str], str, str]:
    stripped = strip_wrappers(raw)
    # Remove common prefix wrappers like "GOOGLE_SERVICES_JSON_BASE64=..." or "data:...;base64,"
    if "," in stripped[:80] and "base64" in stripped[:80].lower():
        stripped = stripped.split(",", 1)[1]
    elif "=" in stripped[:64]:
        left, right = stripped.split("=", 1)
        if re.fullmatch(r"[A-Za-z0-9_ .-]{3,60}", left.strip()) and len(right.strip()) > 32:
            stripped = right

    cleaned = re.sub(r"[^A-Za-z0-9+/=_-]", "", stripped)
    if not cleaned:
        return None, None, "", "empty_after_b64_clean"

    offsets = [0]
    # Recover from 1..8 accidental leading characters (common mobile copy-paste glitch)
    for off in range(1, min(9, len(cleaned))):
        offsets.append(off)
    # Also jump directly to known UTF-8 Base64 JSON anchors inside the first 128 chars
    head = cleaned[:128]
    for anchor in BASE64_JSON_ANCHORS:
        idx = head.find(anchor)
        if idx != -1 and idx not in offsets:
            offsets.append(idx)

    last_err = "b64_decode_failed"
    for off in offsets:
        sub = cleaned[off:]
        raw_bytes = try_b64_decode_bytes(sub)
        if raw_bytes is None:
            continue
        parsed, norm, fmt = decode_bytes_to_json(raw_bytes, depth=depth)
        if parsed is not None:
            if off > 0:
                fmt = f"{fmt}_recovered_offset_{off}"
            return parsed, norm, fmt, ""
        last_err = fmt

    return None, None, "", last_err


def decode_secret(raw: str) -> Tuple[Optional[dict], Optional[str], str, str]:
    parsed, norm, json_err = try_parse_json(raw)
    if parsed is not None:
        return parsed, norm, "raw_json", ""
    parsed, norm, fmt, b64_err = decode_base64_candidates(raw)
    if parsed is not None:
        return parsed, norm, fmt, ""
    return None, None, "", f"{json_err}/{b64_err}"


def main() -> int:
    parser = argparse.ArgumentParser(description="Restore app/google-services.json from GitHub Secrets.")
    parser.add_argument("--output", default="app/google-services.json", help="Destination path")
    parser.add_argument("--require-package", default="", help="Require this Android package_name in client[]")
    parser.add_argument(
        "--allow-ephemeral",
        action="store_true",
        help="Fall back to ephemeral CI-only google-services.json if secrets are missing or malformed",
    )
    args = parser.parse_args()

    candidates = [
        ("GOOGLE_SERVICES_JSON", os.environ.get("GOOGLE_SERVICES_JSON_RAW", "")),
        ("GOOGLE_SERVICES_JSON_BASE64", os.environ.get("GOOGLE_SERVICES_JSON_B64", "")),
    ]
    non_empty = [(name, val) for name, val in candidates if val and val.strip()]

    data: Optional[dict] = None
    normalized_json: Optional[str] = None
    used_secret = ""
    detected_format = ""
    diagnostics = []

    for name, val in non_empty:
        parsed, norm, fmt, err = decode_secret(val)
        if parsed is not None and norm is not None:
            if args.require_package:
                pkgs = [
                    c.get("client_info", {}).get("android_client_info", {}).get("package_name", "")
                    for c in parsed.get("client", [])
                ]
                if args.require_package not in pkgs:
                    diagnostics.append(f"{name}(len={len(val)},missing_pkg={args.require_package})")
                    continue
            data, normalized_json, used_secret, detected_format = parsed, norm, name, fmt
            break
        diagnostics.append(f"{name}(len={len(val)},err={err})")

    # Fallback: reuse existing valid file on disk if present
    if data is None and os.path.isfile(args.output):
        try:
            with open(args.output, "r", encoding="utf-8") as f:
                existing_parsed, existing_norm, _ = try_parse_json(f.read())
            if existing_parsed is not None and existing_norm is not None:
                pkgs = [
                    c.get("client_info", {}).get("android_client_info", {}).get("package_name", "")
                    for c in existing_parsed.get("client", [])
                ]
                if not args.require_package or args.require_package in pkgs:
                    data, normalized_json = existing_parsed, existing_norm
                    used_secret, detected_format = "existing_file", "disk"
        except Exception:
            pass

    if data is None or normalized_json is None:
        if args.allow_ephemeral:
            if diagnostics:
                print(
                    f"::warning::Secret Firebase di GitHub tidak valid ({', '.join(diagnostics)}); "
                    "menggunakan google-services.json sementara khusus CI agar Unit Test & Lint tetap berjalan. "
                    "Perbarui GOOGLE_SERVICES_JSON / GOOGLE_SERVICES_JSON_BASE64 di GitHub Secrets sebelum build APK rilis."
                )
            else:
                print(
                    "::warning::GOOGLE_SERVICES_JSON_BASE64 / GOOGLE_SERVICES_JSON belum diisi; "
                    "menggunakan google-services.json sementara khusus CI untuk Unit Test & Lint."
                )
            os.makedirs(os.path.dirname(args.output) or ".", exist_ok=True)
            with open(args.output, "w", encoding="utf-8") as f:
                f.write(json.dumps(EPHEMERAL_CI_JSON, indent=2) + "\n")
            return 0

        if not non_empty:
            print(
                "::error::Secret GOOGLE_SERVICES_JSON atau GOOGLE_SERVICES_JSON_BASE64 belum diisi "
                "di GitHub Repository Settings -> Secrets and variables -> Actions."
            )
        else:
            print(
                f"::error::Semua secret Firebase yang diisi tidak valid ({', '.join(diagnostics)}). "
                "Pastikan isi secret GOOGLE_SERVICES_JSON berupa JSON utuh atau GOOGLE_SERVICES_JSON_BASE64 "
                "berupa Base64 murni dari app/google-services.json (tanpa karakter tambahan)."
            )
        return 1

    os.makedirs(os.path.dirname(args.output) or ".", exist_ok=True)
    with open(args.output, "w", encoding="utf-8") as f:
        f.write(normalized_json + "\n")

    project_id = data.get("project_info", {}).get("project_id", "unknown")
    print(f"google-services.json valid dari {used_secret} (format={detected_format}, project_id={project_id}).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
