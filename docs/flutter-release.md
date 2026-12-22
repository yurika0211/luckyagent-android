# 同一版本发布原生包和 Flutter 试点包

在 main 上递增 app/build.gradle.kts 中的 versionCode，更新 versionName，使用相同版本打标签（例如 0.1.82 对应 v0.1.82）。推送 v* 标签触发 Android CI 的两条路径。分支推送、PR、手动运行和删除标签均不发布。

- 原生路径从标签提交构建，发布 app-release.apk 和 update.json。更新清单只列原生包，试点包需要单独下载安装。
- 试点路径在启动时锁定 flutter 分支的提交。构建任务只读仓库，不保存 checkout 凭证，不接触签名密钥。使用 JDK 17、Android SDK 35 和 Flutter stable 3.50.3，预缓存 Android 引擎，在 flutter_task_detail 中获取依赖、分析和测试。只在临时工作副本中对齐标签提交的版本名称与版本码，然后执行 ./gradlew -PflutterTaskDetail=true :app:assembleRelease。版本与标签不匹配时试点任务失败。
- 原生发布和试点构建都成功后，独立的发布任务使用标签中的脚本检查试点包 ID、版本、Flutter 资源和三种 ABI，使用 apksigner 签名并验签，再追加 APK 和同名 JSON。JSON 记录标签、flutter 提交、包名、版本、签名状态和 APK SHA-256。仅允许可信维护者向 flutter 分支合入待签名代码。

配置原生发布使用的 ANDROID_KEYSTORE_BASE64、ANDROID_KEYSTORE_PASSWORD、ANDROID_KEY_ALIAS 和 ANDROID_KEY_PASSWORD 后，签名包为 app-flutter-release.apk。保持同一签名并持续递增版本码，才能覆盖升级。四项都未配置时仅附加 app-flutter-release-unsigned.apk 和对应 JSON，未签名包无法直接安装。仅配置部分凭据时试点发布失败。

## 验证与重试

1. 在仓库根目录使用 Python 3.11 或更高版本执行 python3 -B scripts/test_flutter_release.py，使用 actionlint .github/workflows/android.yml 检查工作流。单测模拟 Android 工具与 GitHub 上传。
2. 在测试仓库使用独立密钥和新版本标签演练。试点任务失败时，确认原生发布成功并记录 app-release.apk 与 update.json 的 SHA-256。可在测试仓库暂时只配置 ANDROID_KEY_ALIAS 来模拟试点发布失败，然后补齐凭据。
3. 在 Actions 中单独重跑失败任务及其下游任务，保留原先锁定的提交。仅重跑发布任务时需保留未签名 Actions 产物（30 天），到期后从试点构建任务重跑。若需纳入修复后的分支提交，从 Pin Flutter source 开始重跑。上传只替换指定的试点文件，复核两份原生文件的校验值不变。
4. 核对 JSON 的提交和 APK 校验值，执行 adb install -r app-release.apk 和 adb install -r app-flutter-release.apk。检查 com.luckyagent.android 与 com.luckyagent.android.m1 可同时启动，试点包单独配对后开启 Flutter 聊天并切回原生。下一版本再次覆盖安装，确认配对保留。
