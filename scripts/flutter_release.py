"""Prepare the embedded Flutter trial and check it before attaching release assets."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from zipfile import ZipFile

APP_ID = "com.luckyagent.android.m1"
GRADLE = Path("app/build.gradle.kts")
CODE = r'(?m)^([ \t]*versionCode[ \t]*=[ \t]*)([1-9][0-9]*)[ \t]*$'
NAME = r'(?m)^([ \t]*versionName[ \t]*=[ \t]*)"([0-9]+\.[0-9]+\.[0-9]+)"[ \t]*$'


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


def validate(apk, badging, code, name):
    expected = f"package: name='{APP_ID}' versionCode='{code}' versionName='{name}'"
    if not badging.startswith(expected):
        raise ValueError(f"Expected {expected}")
    with ZipFile(apk) as archive:
        for abi in ("arm64-v8a", "armeabi-v7a", "x86_64"):
            for lib in ("libapp.so", "libflutter.so"):
                if not archive.getinfo(f"lib/{abi}/{lib}").file_size:
                    raise ValueError(f"Empty {abi}/{lib}")
        if not archive.getinfo("assets/flutter_assets/AssetManifest.bin").file_size:
            raise ValueError("Empty Flutter assets")


def publish(tag, sha, code, name):
    if not re.fullmatch("[0-9a-f]{40}", sha):
        raise ValueError("Invalid flutter commit")
    tools = Path(os.environ["ANDROID_HOME"]) / "build-tools/35.0.0"
    signer = tools / "apksigner"
    source = Path("incoming/app-release-unsigned.apk")
    badging = subprocess.check_output([tools / "aapt", "dump", "badging", source], text=True)
    validate(source, badging, code, name)
    if subprocess.run([signer, "verify", source], capture_output=True).returncode == 0:
        raise ValueError("Expected an unsigned build")
    keys = ("KEYSTORE_BASE64", "KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")
    signed = all(os.getenv(key) for key in keys)
    if signed:
        import base64
        import tempfile
        with tempfile.TemporaryDirectory() as temp:
            store = Path(temp) / "release.jks"
            store.write_bytes(base64.b64decode(os.environ["KEYSTORE_BASE64"]))
            apk = Path("app-flutter-release.apk")
            subprocess.run([signer, "sign", "--ks", store, "--ks-key-alias", os.environ["KEY_ALIAS"],
                            "--ks-pass", "env:KEYSTORE_PASSWORD", "--key-pass", "env:KEY_PASSWORD",
                            "--out", apk, source], check=True)
            subprocess.run([signer, "verify", "--print-certs", apk], check=True)
    elif any(os.getenv(key) for key in keys):
        raise ValueError("Incomplete Android signing credentials")
    else:
        apk = source.rename("app-flutter-release-unsigned.apk")
    manifest = apk.with_suffix(".json")
    metadata = dict(tag=tag, flutter_sha=sha, application_id=APP_ID, version_code=int(code),
                    version_name=name, signed=signed, apk=apk.name,
                    sha256=hashlib.sha256(apk.read_bytes()).hexdigest())
    manifest.write_text(json.dumps(metadata, indent=2) + "\n")
    print(manifest.read_text())
    subprocess.run(["gh", "release", "upload", tag, apk, manifest, "--clobber",
                    "--repo", os.environ["GITHUB_REPOSITORY"]], check=True)


if __name__ == "__main__":
    code, name = version(GRADLE.read_text())
    tag = os.environ["GITHUB_REF_NAME"]
    if tag != f"v{name}":
        raise ValueError(f"Native version v{name} does not match {tag}")
    if sys.argv[1] == "prepare":
        prepare(Path("trial") / GRADLE, code, name)
    elif sys.argv[1] == "publish":
        publish(tag, os.environ["FLUTTER_SHA"], code, name)
    else:
        raise SystemExit("Expected prepare or publish")
