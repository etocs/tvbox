import unittest
from check_version import check, runtime_file, version


def gradle(name, code):
    return f"android {{\n  versionName '{name}'\n  versionCode {code}\n}}\n"


class ReleaseVersions(unittest.TestCase):
    def test_docs_and_tests_do_not_trigger_release(self):
        current = gradle("1.4.4", 11)
        self.assertIn("no new APK", check(
            ["README.md", "app/src/test/java/LogicTest.java"], current, current))

    def test_app_and_worker_changes_need_both_version_increments(self):
        current = gradle("1.4.4", 11)
        for path in ("app/src/main/java/App.java", "cloudflare-worker/managed/worker.mjs"):
            with self.subTest(path=path):
                for name, code in (("1.4.4", 11), ("1.4.4", 12), ("1.4.5", 11), ("1.3.99", 12)):
                    with self.assertRaises(ValueError):
                        check([path], current, gradle(name, code))
                self.assertIn("1.4.5/12", check([path], current, gradle("1.4.5", 12)))

    def test_rejects_ambiguous_and_noncanonical_declarations(self):
        with self.assertRaises(ValueError):
            version(gradle("1.4.05", 12))
        with self.assertRaises(ValueError):
            version(gradle("1.4.4", 11) + gradle("1.4.5", 12))
        self.assertTrue(runtime_file("app/src/java/AndroidManifest.xml"))
        self.assertFalse(runtime_file("cloudflare-worker/managed/release-smoke.mjs"))


if __name__ == "__main__":
    unittest.main()
