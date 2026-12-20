#!/usr/bin/env python3
"""Offline structural checks for the HarmonyOS migration scaffold."""
from __future__ import annotations
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
HARMONY = ROOT / "harmonyos"
REQUIRED = [
    HARMONY / "oh-package.json5",
    HARMONY / "build-profile.json5",
    HARMONY / "entry/src/main/module.json5",
    HARMONY / "entry/src/main/resources/base/profile/main_pages.json",
    HARMONY / "entry/src/main/ets/entryability/EntryAbility.ets",
    HARMONY / "entry/src/main/ets/pages/Index.ets",
    HARMONY / "entry/src/main/ets/pages/Home.ets",
]

def main() -> int:
    missing = [str(p.relative_to(ROOT)) for p in REQUIRED if not p.exists()]
    if missing:
        raise SystemExit(f"missing required files: {missing}")
    for path in [HARMONY / "oh-package.json5", HARMONY / "build-profile.json5",
                 HARMONY / "entry/src/main/module.json5",
                 HARMONY / "entry/src/main/resources/base/profile/main_pages.json"]:
        json.loads(path.read_text(encoding="utf-8"))
    forbidden = ("android.", "androidx.", "com.google.android")
    bad = []
    for path in HARMONY.rglob("*.ets"):
        text = path.read_text(encoding="utf-8")
        if any(token in text for token in forbidden):
            bad.append(str(path.relative_to(ROOT)))
    if bad:
        raise SystemExit(f"Android-only imports found: {bad}")
    print(f"HarmonyOS structure OK: {len(REQUIRED)} required files")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
