import tempfile
import unittest
from pathlib import Path

from update_manifest import manifest


class UpdateManifestTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.directory = Path(temp.name)

    def test_notes_missing_keeps_old_schema(self):
        data = manifest("1.4.6", 13, "a" * 64, self.directory)
        self.assertNotIn("changelog", data)
        self.assertEqual(data["apk"], [
            "https://github.com/etocs/tvbox/releases/download/v1.4.6/TVBox-1.4.6-arm-release.apk"
        ])

    def test_uses_exact_version_and_preserves_multiline_text(self):
        (self.directory / "1.4.5.txt").write_text("旧版", encoding="utf-8")
        (self.directory / "1.4.6.txt").write_text("这版能看更新内容。\n下行有引号：\"签名\"\n", encoding="utf-8")
        data = manifest("1.4.6", 13, "a" * 64, self.directory)
        self.assertEqual(data["changelog"], '这版能看更新内容。\n下行有引号："签名"')

    def test_enforces_android_length_and_plain_text(self):
        for text in (" ", "甲\x00乙", "😀" * 751):
            with self.subTest(text_length=len(text)):
                (self.directory / "1.4.6.txt").write_text(text, encoding="utf-8")
                with self.assertRaises(ValueError):
                    manifest("1.4.6", 13, "a" * 64, self.directory)

    def test_rejects_invalid_release_metadata(self):
        for version, code, digest in (("../other", 13, "a" * 64), ("1.4.6", 0, "a" * 64), ("1.4.6", 13, "x" * 64)):
            with self.assertRaises(ValueError):
                manifest(version, code, digest, self.directory)
