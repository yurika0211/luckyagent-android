"""Prepare the embedded Flutter trial and check it before attaching release assets."""
import base64
import hashlib
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import sys
import tempfile
from zipfile import ZipFile

APP_ID = "com.luckyagent.android.m1"
GRADLE = Path("app/build.gradle.kts")
UNSIGNED_APK = "app-release-unsigned.apk"
CODE = r'(?m)^([ \t]*versionCode[ \t]*=[ \t]*)([1-9][0-9]*)[ \t]*$'
NAME = r'(?m)^([ \t]*versionName[ \t]*=[ \t]*)"([0-9]+\.[0-9]+\.[0-9]+)"[ \t]*$'
ABI_ELF = {"arm64-v8a": (2, 183), "armeabi-v7a": (1, 40), "x86_64": (2, 62)}
MAX_APK_BYTES = 35 * 1024 * 1024
SIGNING_KEYS = ("KEYSTORE_BASE64", "KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")


def version(text):
    codes, names = re.findall(CODE, text), re.findall(NAME, text)
    if len(codes) != 1 or len(names) != 1:
        raise ValueError("Expected one literal Android release version")
    return codes[0][1], names[0][1]


def prepare(path, code, name):
    text = path.read_text()
    version(text)  # Fail closed if the branch changed its version configuration.
    text = re.sub(CODE, rf'\g<1>{code}', text)
    path.write_text(re.sub(NAME, rf'\g<1>"{name}"', text))


def validate_elf(data, abi, path):
    elf_class, machine = ABI_ELF[abi]
    if not data.startswith(b"\x7fELF" + bytes((elf_class, 1, 1))):
        raise ValueError(f"Invalid ELF format for {path}")

    if elf_class == 2:
        header = struct.Struct("<16sHHIQQQIHHHHHH")
        section = struct.Struct("<IIQQQQIIQQ")
    else:
        header = struct.Struct("<16sHHIIIIIHHHHHH")
        section = struct.Struct("<IIIIIIIIII")
    if len(data) < header.size:
        raise ValueError(f"Truncated ELF header in {path}")
    _, kind, actual_machine, version, _, _, table, _, _, _, _, entry_size, count, strings = header.unpack_from(data)
    if (kind, actual_machine, version) != (3, machine, 1):
        raise ValueError(f"Expected a shared library for {abi} in {path}")
    if (table < header.size or entry_size != section.size or not 0 < strings < count
            or table + count * entry_size > len(data)):
        raise ValueError(f"Invalid ELF section table in {path}")

    sections = list(section.iter_unpack(data[table:table + count * entry_size]))
    _, string_type, _, _, offset, size, *_ = sections[strings]
    if string_type != 3 or not size or offset + size > len(data):
        raise ValueError(f"Invalid ELF section names in {path}")
    names = data[offset:offset + size]
    retained = {}
    for name_offset, section_type, _, _, offset, size, *_ in sections:
        end = names.find(b"\0", name_offset)
        if end == -1:
            raise ValueError(f"Invalid ELF section name in {path}")
        name = names[name_offset:end]
        # SHT_SYMTAB holds the full symbol table. SHT_DYNSYM stays for linking.
        if section_type == 2 or name.startswith((b".debug", b".zdebug", b".gnu_debugdata")):
            raise ValueError(f"Unstripped ELF section {name!r} in {path}")
        if name in (b".dynsym", b".note.gnu.build-id") and 0 < offset < offset + size <= len(data):
            retained[name] = (section_type, offset, size)

    if retained.get(b".dynsym", (None,))[0] != 11:
        raise ValueError(f"Missing ELF dynamic symbol table in {path}")
    note_type, offset, size = retained.get(b".note.gnu.build-id", (None, 0, 0))
    if note_type != 7 or size < 16:
        raise ValueError(f"Missing GNU Build ID in {path}")
    name_size, id_size, kind = struct.unpack_from("<III", data, offset)
    if (name_size != 4 or kind != 3 or not 0 < id_size <= size - 16
            or data[offset + 12:offset + 16] != b"GNU\0"):
        raise ValueError(f"Invalid GNU Build ID in {path}")


def validate_size(apk):
    size = apk.stat().st_size
    if not 0 < size <= MAX_APK_BYTES:
        raise ValueError(f"{apk.name} is {size} bytes, expected 1–{MAX_APK_BYTES} bytes")
    return size


def validate(apk, badging, code, name, abi):
    validate_size(apk)
    expected = f"package: name='{APP_ID}' versionCode='{code}' versionName='{name}'"
    if not badging.startswith(expected):
        raise ValueError(f"Expected {expected}")
    with ZipFile(apk) as archive:
        entries = archive.namelist()
        arches = {match[1] for entry in entries if (match := re.fullmatch(r"lib/([^/]+)/[^/]+\.so", entry))}
        if arches != {abi}:
            raise ValueError(f"Expected only {abi} native libraries, found {sorted(arches)}")
        for lib in ("libapp.so", "libflutter.so"):
            path = f"lib/{abi}/{lib}"
            if entries.count(path) != 1:
                raise ValueError(f"Expected one {path}")
            validate_elf(archive.read(path), abi, path)
        assets = "assets/flutter_assets/AssetManifest.bin"
        if entries.count(assets) != 1 or not archive.getinfo(assets).file_size:
            raise ValueError("Empty Flutter assets")


def android_tools():
    return Path(os.environ["ANDROID_HOME"]) / "build-tools/35.0.0"


def validate_alignment(apk):
    subprocess.run([android_tools() / "zipalign", "-c", "-P", "16", "4", apk], check=True)


def validate_unsigned(apk, code, name, abi):
    tools = android_tools()
    badging = subprocess.check_output([tools / "aapt", "dump", "badging", apk], text=True)
    validate(apk, badging, code, name, abi)
    validate_alignment(apk)
    if subprocess.run([tools / "apksigner", "verify", apk], capture_output=True).returncode == 0:
        raise ValueError(f"Expected an unsigned build for {abi}")


def publish(tag, sha, code, name):
    if not re.fullmatch("[0-9a-f]{40}", sha):
        raise ValueError("Invalid Flutter commit")
    signer = android_tools() / "apksigner"
    credentials = [bool(os.getenv(key)) for key in SIGNING_KEYS]
    signed = all(credentials)
    if any(credentials) and not signed:
        raise ValueError("Incomplete Android signing credentials")

    sources = {}
    for abi in ABI_ELF:
        source = Path("incoming") / f"flutter-unsigned-{sha}-{abi}" / UNSIGNED_APK
        validate_unsigned(source, code, name, abi)
        sources[abi] = source

    assets = []
    with tempfile.TemporaryDirectory() as temp:
        store = Path(temp) / "release.jks"
        if signed:
            store.write_bytes(base64.b64decode(os.environ["KEYSTORE_BASE64"]))
        for abi, source in sources.items():
            build = "release" if signed else "release-unsigned"
            apk = Path(f"app-flutter-{build}-{abi}.apk")
            if signed:
                subprocess.run([signer, "sign", "--ks", store, "--ks-key-alias", os.environ["KEY_ALIAS"],
                                "--ks-pass", "env:KEYSTORE_PASSWORD", "--key-pass", "env:KEY_PASSWORD",
                                "--out", apk, source], check=True)
                subprocess.run([signer, "verify", "--print-certs", apk], check=True)
                validate_alignment(apk)
            else:
                source.replace(apk)

            size = validate_size(apk)
            manifest = apk.with_suffix(".json")
            with apk.open("rb") as packaged:
                digest = hashlib.file_digest(packaged, "sha256").hexdigest()
            metadata = dict(tag=tag, flutter_sha=sha, application_id=APP_ID, version_code=int(code),
                            version_name=name, abi=abi, signed=signed, apk=apk.name, size_bytes=size,
                            sha256=digest)
            manifest.write_text(json.dumps(metadata, indent=2) + "\n")
            print(manifest.read_text())
            assets.extend((apk, manifest))
    subprocess.run(["gh", "release", "upload", tag, *assets, "--clobber",
                    "--repo", os.environ["GITHUB_REPOSITORY"]], check=True)


def main(command):
    code, name = version(GRADLE.read_text())
    tag = os.environ["GITHUB_REF_NAME"]
    trial_dispatch = os.environ.get("GITHUB_EVENT_NAME") == "workflow_dispatch" and command in {"prepare", "check"}
    if not trial_dispatch and tag != f"v{name}":
        raise ValueError(f"Native version v{name} does not match {tag}")
    if command == "prepare":
        prepare(Path("trial") / GRADLE, code, name)
    elif command == "check":
        apk = Path("trial/app/build/outputs/apk/release") / UNSIGNED_APK
        validate_unsigned(apk, code, name, os.environ["FLUTTER_ABI"])
    elif command == "publish":
        publish(tag, os.environ["FLUTTER_SHA"], code, name)
    else:
        raise SystemExit("Expected prepare, check, or publish")


if __name__ == "__main__":
    main(sys.argv[1])
