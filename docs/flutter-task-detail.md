# M1 · Android 内嵌 Flutter 任务详情

> M6 试点的最新交互见 [聊天富媒体、审批和任务详情](flutter-m6.md)。以下保留早期试点记录。

原生包继续使用 Compose。内部试点包的应用 ID 增加 `.m1`，可与原生包并装，需要单独配对。试点包内的 Flutter 和原生界面共用一次配对。电脑仍使用现有的 `lh serve`。

## 构建

准备 Android SDK 35、JDK 17 或 21、Flutter stable 和 Android 引擎缓存。试点构建使用 Android NDK `28.2.13676358`，由 Android Gradle 插件在打包时剥离原生库的调试符号。开发验证使用 Flutter 3.50.3。把 `FLUTTER_ROOT` 设为 Flutter SDK 根目录，确保 `flutter` 在 PATH 中。

```sh
sdkmanager "ndk;28.2.13676358"
flutter precache --android
cd flutter_task_detail
flutter pub get
flutter analyze
flutter test
cd ..
./gradlew -PflutterTaskDetail=true -PflutterAbi=arm64-v8a :app:testDebugUnitTest :app:assembleDebug
```

`-PflutterAbi` 同时选择 Flutter AOT 编译目标、Flutter 引擎依赖和 APK 中的原生库架构。Android 真机可按设备架构使用 `arm64-v8a` 或 `armeabi-v7a`，x86_64 模拟器使用 `x86_64`。省略参数会构建包含三种架构的试点 APK。APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。默认构建与试点构建共用这个输出路径，安装前确认试点调试包 ID 为 `com.luckyagent.android.m1.debug`。

默认执行 `./gradlew :app:testDebugUnitTest :app:assembleDebug` 无需 Flutter。原生发布沿用默认构建。构建 ARM64 试点发布包时执行 `./gradlew -PflutterTaskDetail=true -PflutterAbi=arm64-v8a :app:assembleRelease`。APK 输出在 `app/build/outputs/apk/release/`，默认是未签名包。安装或覆盖升级前使用同一测试证书签名，并用 `apksigner verify` 验签。

## 试用与回退

1. 在试点包中连接测试电脑。找到当前会话顶部已完成的普通任务进度卡，点「打开详情」。首次显示原生正文。
2. 点「开启 Flutter 试用」，返回任务列表，再返回聊天。从同一张进度卡重新打开详情。原生标题与刷新按钮保持不变。页面显示任务状态、进度、输入、结果及普通事件。点击「打开结果」应进入任务的执行会话。
3. 点「关闭试用并切回原版」。应当立即看到同一任务的原生详情，无需重新进入页面。刷新后仍保持原生。进度卡的关闭、取消和结果跳转沿用原生语义。
4. 即使开关已开启，从任务列表、消息引用、后台任务、加载中的卡片或进行中的任务进入时也使用原生详情。

下面是同一条测试任务在 Android 模拟器上的两种显示效果。数据来自本地测试接口。

| Flutter 试用 | 切回原生 |
| --- | --- |
| ![Flutter 详情](images/flutter-m1/flutter.png) | ![原生详情](images/flutter-m1/native.png) |

## 适用范围与故障处理

- 只接入 Unified 的已完成根任务。含有子任务、规划记录、协作消息、共享黑板或复杂事件附件的详情仍由原生展示。普通时间线最多 100 条，展示文本合计不超过 65,536 个 UTF-16 代码单元。超出限制时直接使用原生正文，保留完整信息。
- Kotlin 负责连接、获取任务、刷新、返回及结果跳转。详情正文使用同一 Activity 中的 FlutterView。每次进入创建独立引擎，退出销毁。Flutter 只接收展示字段，不持有电脑密钥、执行会话 ID 或发送队列。
- 通道 `luckyagent/task_detail/v1` 在 Dart 就绪后接收带版本的快照。只有当前页面、当前版本的点击有效。解析失败、首帧或渲染确认超过 5 秒时，本次访问回到原生。若进程在试用中异常退出，下次启动关闭试用。系统直接回收进程也可能触发这一保护。
- 构建按本机 SDK 的引擎版本解析 Maven 组件，并用 `flutter assemble` 编译相同版本的 Dart 资源。模块无原生插件，加入插件前需要重新验证构建及宿主生命周期。
