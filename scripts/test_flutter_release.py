import hashlib
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from zipfile import ZipFile

import flutter_release as release


class ReleaseTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.addCleanup(os.chdir, Path.cwd())
        os.chdir(temp.name)
        self.enterContext(patch.dict(os.environ, {
            "ANDROID_HOME": "/sdk", "GITHUB_REPOSITORY": "org/app"
        }, clear=True))
        self.run_tool = self.enterContext(patch("subprocess.run"))
        self.run_tool.return_value.returncode = 1  # unsigned input
        self.badging = self.enterContext(patch("subprocess.check_output", return_value=(
            "package: name='com.luckyagent.android.m1' versionCode='69' versionName='0.1.82'"
        )))
        self.source = Path("incoming/app-release-unsigned.apk")
        self.source.parent.mkdir()
        self.make_apk()
        self.args = ("v0.1.82", "a" * 40, "69", "0.1.82")

    def make_apk(self, arches=("arm64-v8a", "armeabi-v7a", "x86_64")):
        with ZipFile(self.source, "w") as apk:
            for abi in arches:
                for lib in ("libapp.so", "libflutter.so"):
                    apk.writestr(f"lib/{abi}/{lib}", b"elf")
            apk.writestr("assets/flutter_assets/AssetManifest.bin", b"assets")

    def test_version_only_changes_release_literals(self):
        path = Path("build.gradle.kts")
        path.write_text('    versionCode = 68\n    versionName = "0.1.81"\n    versionNameSuffix = "-debug"')
        release.prepare(path, "69", "0.1.82")
        self.assertEqual(release.version(path.read_text()), ("69", "0.1.82"))
        self.assertIn('versionNameSuffix = "-debug"', path.read_text())
        with self.assertRaises(ValueError):
            release.version(path.read_text() * 2)

    def test_retry_after_invalid_apk_uploads_only_trial_files(self):
        self.make_apk(("arm64-v8a",))
        with self.assertRaises(KeyError):
            release.publish(*self.args)
        self.run_tool.assert_not_called()
        self.make_apk()
        release.publish(*self.args)
        self.check_upload("app-flutter-release-unsigned", False)

    def test_sign_before_upload(self):
        os.environ.update(KEYSTORE_BASE64="YWJj", KEYSTORE_PASSWORD="p", KEY_ALIAS="key", KEY_PASSWORD="p")

        def simulate(args, **kwargs):
            if args[1] == "sign":
                Path(args[-2]).write_bytes(self.source.read_bytes() + b"signed")
            return type("Result", (), {"returncode": 1})

        self.run_tool.side_effect = simulate
        release.publish(*self.args)
        self.assertEqual(self.run_tool.call_args_list[-2].args[0][1], "verify")
        self.check_upload("app-flutter-release", True)

    def check_upload(self, stem, signed):
        apk, manifest = Path(stem + ".apk"), Path(stem + ".json")
        self.run_tool.assert_called_with(["gh", "release", "upload", self.args[0], apk, manifest,
                                          "--clobber", "--repo", "org/app"], check=True)
        data = json.loads(manifest.read_text())
        self.assertEqual(data["signed"], signed)
        self.assertEqual(data["flutter_sha"], self.args[1])
        self.assertEqual(data["sha256"], hashlib.sha256(apk.read_bytes()).hexdigest())

    def test_wrong_package_or_version(self):
        for value in ("m1", "69", "0.1.82"):
            with self.subTest(value=value), self.assertRaises(ValueError):
                release.validate(self.source, self.badging.return_value.replace(value, "x"), "69", "0.1.82")
        self.run_tool.assert_not_called()

    def test_partial_credentials_abort(self):
        os.environ["KEY_ALIAS"] = "key"
        with self.assertRaises(ValueError):
            release.publish(*self.args)
        self.assertEqual(self.run_tool.call_count, 1)


if __name__ == "__main__":
    unittest.main()
