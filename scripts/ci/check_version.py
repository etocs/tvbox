#!/usr/bin/env python3
"""Fail runtime-code changes which would otherwise silently skip auto-publishing."""
import argparse
import re
import subprocess


def version(text):
    names = re.findall(r"(?m)^\s*versionName\s+'(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)'\s*$", text)
    codes = re.findall(r"(?m)^\s*versionCode\s+([1-9]\d{0,8})\s*$", text)
    if len(names) != 1 or len(codes) != 1:
        raise ValueError("app/build.gradle must declare one numeric versionName and versionCode")
    return tuple(map(int, names[0])), int(codes[0])


def runtime_file(path):
    return (
        re.match(r"^(?:app|player|pyramid|quickjs)/src/(?!test(?:/|$)|androidTest(?:/|$))", path) is not None
        or path in {
            "app/build.gradle", "player/build.gradle", "pyramid/build.gradle",
            "quickjs/build.gradle", "app/proguard-rules.pro", "build.gradle",
            "gradle.properties", "settings.gradle", "gradle/wrapper/gradle-wrapper.properties",
            "cloudflare-worker/worker.mjs", "cloudflare-worker/managed/worker.mjs",
            "cloudflare-worker/schema.sql", "cloudflare-worker/managed/schema.sql",
        }
    )


def check(paths, before, after):
    if not any(runtime_file(p) for p in paths):
        return "No app or Worker code changes; no new APK is required."
    old_name, old_code = version(before)
    new_name, new_code = version(after)
    if new_name <= old_name or new_code <= old_code:
        raise ValueError(
            f"TVBox code changed. Increase both versionName and versionCode above "
            f"{'.'.join(map(str, old_name))}/{old_code} so Actions can publish a new signed APK."
        )
    return f"Release version advanced to {'.'.join(map(str, new_name))}/{new_code}."


def git(*args):
    return subprocess.check_output(("git", *args))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base")
    parser.add_argument("head")
    args = parser.parse_args()
    try:
        if not all(re.fullmatch(r"[a-f0-9]{40}", ref) for ref in (args.base, args.head)):
            raise ValueError("Expected exact GitHub commit SHAs")
        files = git("diff", "--name-only", "--no-renames", "-z", args.base, args.head, "--").decode().split("\0")
        if not any(runtime_file(p) for p in files):
            print("No app or Worker code changes; no new APK is required.")
            return
        print(check(files, git("show", args.base + ":app/build.gradle").decode(),
                    git("show", args.head + ":app/build.gradle").decode()))
    except (ValueError, subprocess.CalledProcessError) as failure:
        parser.exit(1, f"Release version check failed: {failure}\n")


if __name__ == "__main__":
    main()
