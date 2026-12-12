#!/usr/bin/env python3
"""Generate the official TVBox update feed, including optional plain-text release notes."""
import argparse
import json
import re
from pathlib import Path


def manifest(version, code, digest, notes_dir):
    if not re.fullmatch(r"(?:0|[1-9][0-9]{0,5})(?:\.(?:0|[1-9][0-9]{0,5})){2}", version):
        raise ValueError("Invalid release version")
    if not 1 <= code <= 999_999_999 or not re.fullmatch(r"[a-f0-9]{64}", digest):
        raise ValueError("Invalid versionCode or APK SHA-256")
    url = f"https://github.com/etocs/tvbox/releases/download/v{version}/TVBox-{version}-arm-release.apk"
    result = {"versionCode": code, "versionName": version, "sha256": digest, "apk": [url]}
    notes = Path(notes_dir) / f"{version}.txt"
    if notes.is_file():
        text = notes.read_text(encoding="utf-8").strip()
        if not text or len(text.encode("utf-16-le")) // 2 > 1500 or re.search(r"[\x00-\x08\x0b-\x1f\x7f]", text):
            raise ValueError("Release notes must contain 1–1500 UTF-16 units of plain text")
        result["changelog"] = text
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("version")
    parser.add_argument("code", type=int)
    parser.add_argument("digest")
    parser.add_argument("--notes-dir", type=Path, required=True)
    args = parser.parse_args()
    try:
        print(json.dumps(manifest(args.version, args.code, args.digest, args.notes_dir), ensure_ascii=True, indent=2))
    except (ValueError, OSError) as failure:
        parser.exit(1, f"Cannot generate update manifest: {failure}\n")


if __name__ == "__main__":
    main()
