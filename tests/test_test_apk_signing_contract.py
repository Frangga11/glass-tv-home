"""Test APKs must install over each other: one signing key for every CI run, checked before upload."""
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CI = (ROOT / ".github/workflows/ci.yml").read_text(encoding="utf-8")


class TestApkSigningContractTest(unittest.TestCase):
    def test_key_is_restored_before_the_build(self):
        keep = CI.index("path: ~/.android/debug.keystore")
        make = CI.index("keytool -genkeypair")
        build = CI.index("testReleaseUnitTest assembleRelease")
        self.assertLess(keep, make)
        self.assertLess(make, build)

    def test_apk_is_verified_before_it_is_published(self):
        self.assertLess(CI.index('apksigner" verify'), CI.index("Publish the test APK"))

    def test_gradle_uses_the_kept_key(self):
        self.assertIn("ANDROID_USER_HOME: /home/runner/.android", CI)
        self.assertIn("The APK is not signed with the kept test key", CI)

    def test_no_key_file_in_the_repository(self):
        found = [p for ext in ("*.jks", "*.keystore", "*.p12") for p in ROOT.rglob(ext)]
        self.assertEqual([], found)


if __name__ == "__main__":
    unittest.main()
