# 日常手机 QA APK

QA 构建使用 release 的 R8 代码优化和资源压缩。桌面名称为 **LuckyAgent QA**，版本名带 `-qa`。原生和 Flutter QA 使用各自的应用 ID，可与正式版和普通 debug 同时安装，配对和应用数据各自独立。需要断点调试或开发预览时使用普通 `:app:assembleDebug`。

## 构建安装

使用 JDK 17 和 Android SDK 35 构建原生 QA。

```sh
./gradlew :app:assembleQa
adb install -r app/build/outputs/apk/qa/app-qa.apk
```

在 Windows PowerShell 中，可直接运行项目 Wrapper。将 `JAVA_HOME` 设为 JDK 17 根目录，并按常规方式配置 Android SDK。

```powershell
& "$env:JAVA_HOME\bin\java.exe" -classpath gradle\wrapper\gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:assembleQa
```

Flutter QA 使用已有的 [Flutter 构建环境](flutter-task-detail.md#构建)，以试点 release 的 Dart AOT 运行验收。热重载和断点调试沿用 JIT 模式的普通 Flutter debug 入口 `./gradlew -PflutterTaskDetail=true -PflutterAbi=<abi> :app:assembleDebug`。常见 ARM64 手机使用 `arm64-v8a`。

```sh
./gradlew -PflutterTaskDetail=true -PflutterAbi=arm64-v8a :app:assembleQa
```

x86_64 模拟器使用 `-PflutterAbi=x86_64`。支持的旧 32 位 ARM 设备使用 `-PflutterAbi=armeabi-v7a`。可运行 `adb shell getprop ro.product.cpu.abilist` 查看设备架构。

| APK | 应用 ID | 输出 |
| --- | --- | --- |
| 原生 QA | `com.luckyagent.android.qa` | `app/build/outputs/apk/qa/app-qa.apk` |
| Flutter QA | `com.luckyagent.android.m1.qa` | `app/build/outputs/apk/qa/app-qa.apk` |

构建原生和 Flutter QA 时会复用该输出路径。需要保留多份产物时，先保存 APK 再切换构建参数。QA 使用 Android Gradle 插件的本机 debug 测试签名，覆盖安装需复用相同证书。应用内的正式更新入口用于正式版 APK，QA 使用 `adb install -r` 手动覆盖。

## 对比 APK 大小

同一工作树上构建两份 APK 并运行单测。测量 Flutter 时为同一命令增加 `-PflutterTaskDetail=true -PflutterAbi=<abi>`，两份 APK 共用该 ABI。

```sh
./gradlew :app:assembleDebug :app:assembleQa :app:testDebugUnitTest :app:testQaUnitTest
```

APK 总长度和各 ZIP 条目的压缩后长度以字节计。容器开销包括 ZIP 元数据、对齐填充和 APK 签名。

```sh
python3 - app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/qa/app-qa.apk <<'PY'
from collections import Counter
from pathlib import Path
from sys import argv
from zipfile import ZipFile

def category(name):
    if name.endswith(".dex") and "/" not in name:
        return "DEX"
    if name.startswith("lib/"):
        return {
            "libflutter.so": "Flutter engine",
            "libapp.so": "Flutter AOT",
        }.get(name.rsplit("/", 1)[-1], "Other native libraries")
    if name.startswith("assets/flutter_assets/"):
        return "Flutter assets"
    if name.startswith("assets/"):
        return "Other assets"
    if name == "resources.arsc" or name.startswith("res/"):
        return "Android resources"
    return "Other entries"

for argument in argv[1:]:
    apk = Path(argument)
    total = apk.stat().st_size
    with ZipFile(apk) as archive:
        sizes = Counter()
        for entry in archive.infolist():
            sizes[category(entry.filename)] += entry.compress_size
    sizes["APK container overhead"] = total - sum(sizes.values())
    print(f"{apk} {total:,} bytes ({total / 1_000_000:.2f} MB)")
    for label, value in sorted(sizes.items()):
        print(f"  {label:<24} {value:>12,} bytes")
PY
```

可在 Android SDK Build Tools 中运行 `apksigner verify --print-certs path/to/app-qa.apk` 和 `aapt dump badging path/to/app-qa.apk`，核对签名、应用 ID 与 ABI。
