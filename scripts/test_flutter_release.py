import hashlib
import json
import os
from pathlib import Path
import struct
import subprocess
import tempfile
import unittest
from unittest.mock import patch
from zipfile import ZipFile

import flutter_release as release


def library(abi, extra_section=None, dynamic=True, build_id=True):
    elf_class, machine = {"arm64-v8a": (2, 183), "armeabi-v7a": (1, 40), "x86_64": (2, 62)}[abi]
    header_format = "<16sHHIQQQIHHHHHH" if elf_class == 2 else "<16sHHIIIIIHHHHHH"
    section_format = "<IIQQQQIIQQ" if elf_class == 2 else "<IIIIIIIIII"
    section_size = struct.calcsize(section_format)
    table = struct.calcsize(header_format)
    entries = []
    if dynamic:
        entries.append((b".dynsym", 11, bytes(24 if elf_class == 2 else 16)))
    if build_id:
        note = struct.pack("<III", 4, 20, 3) + b"GNU\0" + bytes(range(20))
        entries.append((b".note.gnu.build-id", 7, note))
    if extra_section:
        entries.append((*extra_section, b""))

    count = 2 + len(entries)
    names = b"\0.shstrtab\0"
    for name, _, _ in entries:
        names += name + b"\0"
    ident = b"\x7fELF" + bytes((elf_class, 1, 1))
    header = struct.pack(header_format, ident, 3, machine, 1, 0, 0, table,
                         0, table, 0, 0, section_size, count, 1)
    strings_offset = table + count * section_size
    strings = struct.pack(section_format, 1, 3, 0, 0, strings_offset, len(names), 0, 0, 1, 0)
    sections = bytearray(bytes(section_size) + strings)
    data = bytearray(names)
    for name, kind, content in entries:
        sections.extend(struct.pack(section_format, names.index(name), kind, 0, 0,
                                    strings_offset + len(data), len(content), 0, 0, 1, 0))
        data.extend(content)
    return header + sections + data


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
        self.abis = ("arm64-v8a", "armeabi-v7a", "x86_64")
        self.args = ("v0.1.82", "a" * 40, "69", "0.1.82")
        for abi in self.abis:
            self.make_apk(abi)

    def source(self, abi):
        return Path(f"incoming/flutter-unsigned-{self.args[1]}-{abi}/app-release-unsigned.apk")

    def make_apk(self, abi, extra_abi=None, libapp=None, libflutter=True):
        source = self.source(abi)
        source.parent.mkdir(parents=True, exist_ok=True)
        with ZipFile(source, "w") as apk:
            apk.writestr(f"lib/{abi}/libapp.so", library(abi) if libapp is None else libapp)
            if libflutter:
                apk.writestr(f"lib/{abi}/libflutter.so", library(abi))
            if extra_abi:
                apk.writestr(f"lib/{extra_abi}/libextra.so", library(extra_abi))
            apk.writestr("assets/flutter_assets/AssetManifest.bin", b"assets")

    def test_version_only_changes_release_literals(self):
        path = Path("build.gradle.kts")
        path.write_text('    versionCode = 68\n    versionName = "0.1.81"\n    versionNameSuffix = "-debug"')
        release.prepare(path, "69", "0.1.82")
        self.assertEqual(release.version(path.read_text()), ("69", "0.1.82"))
        self.assertIn('versionNameSuffix = "-debug"', path.read_text())
        with self.assertRaises(ValueError):
            release.version(path.read_text() * 2)

    def test_dispatch_uses_workflow_ref_version_for_trial(self):
        os.environ.update(GITHUB_REF_NAME="candidate-workflow", GITHUB_EVENT_NAME="workflow_dispatch",
                          FLUTTER_ABI="x86_64")
        release.GRADLE.parent.mkdir()
        release.GRADLE.write_text('versionCode = 69\nversionName = "0.1.82"\n')
        trial_gradle = Path("trial") / release.GRADLE
        trial_gradle.parent.mkdir(parents=True)
        trial_gradle.write_text('versionCode = 1\nversionName = "0.1.0"\n')
        release.main("prepare")
        self.assertEqual(release.version(trial_gradle.read_text()), ("69", "0.1.82"))
        with patch.object(release, "validate_unsigned") as check:
            release.main("check")
        check.assert_called_once_with(Path("trial/app/build/outputs/apk/release/app-release-unsigned.apk"),
                                      "69", "0.1.82", "x86_64")
        with self.assertRaisesRegex(ValueError, "does not match"):
            release.main("publish")

    def test_retry_after_invalid_apk_uploads_only_trial_files(self):
        self.make_apk("arm64-v8a", extra_abi="x86_64")
        with self.assertRaisesRegex(ValueError, "Expected only arm64-v8a"):
            release.publish(*self.args)
        self.run_tool.assert_not_called()
        self.make_apk("arm64-v8a")
        release.publish(*self.args)
        self.check_upload(False)

    def test_sign_before_upload(self):
        os.environ.update(KEYSTORE_BASE64="YWJj", KEYSTORE_PASSWORD="p", KEY_ALIAS="key", KEY_PASSWORD="p")

        def simulate(args, **kwargs):
            if args[1] == "sign":
                Path(args[-2]).write_bytes(Path(args[-1]).read_bytes() + b"signed")
            return subprocess.CompletedProcess(args, 0 if kwargs.get("check") else 1)

        self.run_tool.side_effect = simulate
        release.publish(*self.args)
        commands = [call.args[0] for call in self.run_tool.call_args_list]
        for abi in self.abis:
            apk = Path(f"app-flutter-release-{abi}.apk")
            verify = [Path("/sdk/build-tools/35.0.0/apksigner"), "verify", "--print-certs", apk]
            align = [Path("/sdk/build-tools/35.0.0/zipalign"), "-c", "-P", "16", "4", apk]
            self.assertLess(commands.index(verify), commands.index(align))
        self.check_upload(True)

    def check_upload(self, signed):
        assets = []
        for abi in self.abis:
            build = "release" if signed else "release-unsigned"
            apk = Path(f"app-flutter-{build}-{abi}.apk")
            manifest = apk.with_suffix(".json")
            data = json.loads(manifest.read_text())
            self.assertEqual(data["abi"], abi)
            self.assertEqual(data["signed"], signed)
            self.assertEqual(data["apk"], apk.name)
            self.assertEqual(data["flutter_sha"], self.args[1])
            self.assertEqual(data["size_bytes"], apk.stat().st_size)
            self.assertEqual(data["sha256"], hashlib.sha256(apk.read_bytes()).hexdigest())
            assets.extend((apk, manifest))
        self.run_tool.assert_called_with(["gh", "release", "upload", self.args[0], *assets,
                                          "--clobber", "--repo", "org/app"], check=True)

    def test_size_limit(self):
        with patch.object(release, "MAX_APK_BYTES", 1), self.assertRaisesRegex(ValueError, "bytes"):
            release.publish(*self.args)
        self.run_tool.assert_not_called()

    def test_library_must_be_present_and_match_abi(self):
        abi = "arm64-v8a"
        for data, engine, error in ((b"", True, "Invalid ELF"),
                                    (library("x86_64"), True, "Expected a shared library"),
                                    (library(abi), False, "Expected one lib")):
            with self.subTest(error=error), self.assertRaisesRegex(ValueError, error):
                self.make_apk(abi, libapp=data, libflutter=engine)
                release.publish(*self.args)
        self.run_tool.assert_not_called()

    def test_unstripped_library_rejected(self):
        abi = "armeabi-v7a"
        for extra in ((b".symtab", 2), (b".debug_info", 1), (b".zdebug_line", 1)):
            with self.subTest(section=extra), self.assertRaisesRegex(ValueError, "Unstripped ELF section"):
                release.validate_elf(library(abi, extra), abi, "libapp.so")

    def test_dynamic_symbols_and_build_id_must_be_retained(self):
        abi = "arm64-v8a"
        for options, missing in (({"dynamic": False}, "dynamic symbol table"),
                                 ({"build_id": False}, "GNU Build ID")):
            with self.subTest(missing=missing), self.assertRaisesRegex(ValueError, missing):
                release.validate_elf(library(abi, **options), abi, "libapp.so")

    def test_alignment_failure_blocks_upload(self):
        self.run_tool.side_effect = subprocess.CalledProcessError(1, "zipalign")
        with self.assertRaises(subprocess.CalledProcessError):
            release.publish(*self.args)
        self.run_tool.assert_called_once_with([Path("/sdk/build-tools/35.0.0/zipalign"),
                                               "-c", "-P", "16", "4", self.source("arm64-v8a")], check=True)

    def test_wrong_package_or_version(self):
        for value in ("m1", "69", "0.1.82"):
            with self.subTest(value=value), self.assertRaises(ValueError):
                release.validate(self.source("arm64-v8a"), self.badging.return_value.replace(value, "x"),
                                 "69", "0.1.82", "arm64-v8a")
        self.run_tool.assert_not_called()

    def test_partial_credentials_abort(self):
        os.environ["KEY_ALIAS"] = "key"
        with self.assertRaises(ValueError):
            release.publish(*self.args)
        self.run_tool.assert_not_called()


if __name__ == "__main__":
    unittest.main()
