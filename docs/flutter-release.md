# 同一版本发布原生包和 Flutter 试点包

在 `main` 上递增 `app/build.gradle.kts` 中的 `versionCode`，更新 `versionName`，使用相同版本打标签（例如 `0.1.82` 对应 `v0.1.82`）。推送 `v*` 标签触发 Android CI 的两条发布路径。首次发布分架构试点包前，先将发布工作流合入 `main`，并将支持 `-PflutterAbi` 和 Release 符号剥离的构建配置合入 `flutter`。

- 原生路径从标签提交构建，发布 app-release.apk 和 update.json。更新清单只列原生包，试点包需要单独下载安装。
- 试点路径在启动时锁定 `flutter` 分支的提交，使用 JDK 17、Android SDK 35、NDK `28.2.13676358` 和 Flutter `3.50.3`。在临时工作副本中对齐标签提交的版本名称与版本码，然后针对 `arm64-v8a`、`armeabi-v7a`、`x86_64` 分别运行 `./gradlew -PflutterTaskDetail=true -PflutterAbi=<abi> :app:assembleRelease`。项目分析和测试由 `arm64-v8a` 作业执行。构建任务拥有仓库只读权限，且不接触签名密钥。
- 每份试点 APK 必须匹配包名和版本，包含对应 ABI 的有效 `libapp.so`、`libflutter.so` 及 Flutter 资源。发布脚本检查 ELF 文件已剥离完整符号表和调试节，并保留动态符号表和 GNU Build ID。脚本通过 `zipalign -c -P 16 4` 检查 APK ZIP 对齐，并限制每份 APK 为 35 MiB。原生发布和三个试点构建均成功后，发布任务复查、签名、验签并附加 APK 和同名 JSON。JSON 记录 ABI、APK 字节数、SHA-256、签名状态、标签、Flutter 提交、包名及版本。仅允许可信维护者向 `flutter` 分支合入待签名代码。

配置原生发布使用的 `ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS` 和 `ANDROID_KEY_PASSWORD` 后，签名包为 `app-flutter-release-<abi>.apk`。保持同一签名并持续递增版本码，才能覆盖升级。四项均未配置时会附加 `app-flutter-release-unsigned-<abi>.apk` 和对应 JSON，安装前需另行签名。仅配置部分凭据时试点发布失败。

## 验证与重试

1. 在仓库根目录使用 Python 3.11 或更高版本执行 python3 -B scripts/test_flutter_release.py，使用 actionlint .github/workflows/android.yml 检查工作流。单测模拟 Android 工具与 GitHub 上传。
2. 在 Actions 手动运行 Android CI，启用 `build_flutter_trial`。留空 `flutter_sha` 时使用 `flutter` 当前提交，填写时使用仓库中指定的完整提交 SHA。使用触发工作流分支的原生版本构建，在 Actions 下载三份已通过构建检查的未签名产物。这次试跑不会创建 GitHub Release 或签名。
3. 在测试仓库使用独立密钥和新版本标签演练签名发布。可暂时仅配置 `ANDROID_KEY_ALIAS` 模拟试点发布失败，确认原生发布成功并记录 `app-release.apk` 与 `update.json` 的 SHA-256，再补齐凭据。
4. 在 Actions 中重跑失败任务及其下游任务会保留原先锁定的提交。仅重跑发布任务时需保留三份未签名 Actions 产物（30 天），到期后从试点构建任务重跑。需要采用修复后的提交时，重新运行 Pin Flutter source，它会重新解析 `flutter` 分支并锁定当时的 SHA。发布重试使用相同的签名模式，以覆盖该模式下同名的试点资产。重试后复核两份原生文件的校验值。
5. 核对 JSON 的提交、ABI 和 APK 校验值。运行 `adb shell getprop ro.product.cpu.abilist` 确认可用 ABI，安装对应签名包，例如 `adb install -r app-flutter-release-arm64-v8a.apk`。执行 `adb install -r app-release.apk` 后，检查 `com.luckyagent.android` 与 `com.luckyagent.android.m1` 均可启动。试点包单独配对后开启 Flutter 聊天并切回原生。下一版本再次覆盖安装，确认配对保留。
