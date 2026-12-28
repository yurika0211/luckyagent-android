# LuckyAgent 独立 Flutter 试用客户端

Android 应用 ID 为 `com.luckyagent.luckyagent_standalone`。可以与原生版及内嵌 Flutter 试点并装。启动入口在 `lib/main.dart`。配对、会话、历史、流式聊天、停止、常规审批和定时启停由 Dart 直接调用 `lh serve`。

跨平台 Runner 共用同一入口。配对密钥保存在系统凭据库。待发消息和已处理游标保存在应用私有目录，按电脑和会话隔离。网络日志和错误提示会隐藏密钥。独立包使用现有 Flutter 主题、聊天 Markdown、审批及任务详情组件。

## 构建与试用

开发验证使用 Flutter 3.50.3、JDK 17 或 21、Android SDK 36 和 NDK 28.2.13676358。

```sh
cd flutter_standalone
flutter pub get
flutter analyze --no-pub
flutter test --no-pub
flutter build apk --debug
flutter run -d <android-device>
```

打开「连接电脑」，输入隔离测试服务的完整 HTTP 或 HTTPS 地址和连接密钥。「使用 Bearer 鉴权」对应服务的鉴权设置。远程地址配置 HTTPS。用「新建会话」进入聊天，随后可以同步历史、停止当前会话、处理服务提供的常规审批。在会话列表可修改会话名或打开定时任务。

```sh
flutter test integration_test/standalone_test.dart -d <android-device>
```

集成测试从 Dart 配对页开始，使用设备内回环 HTTP/WS 和独立测试凭据键。它覆盖聊天、运行详情、确认或关闭审批窗口，以及重新加载后恢复配对和历史。

## 平台能力

| 平台 | 运行命令与依赖 |
| --- | --- |
| Android | `flutter run -d <android-device>`，通过系统 Keystore 保存密钥 |
| Windows | `flutter run -d windows`，需要 Visual Studio 的 C++ 桌面工具链 |
| Linux | `flutter run -d linux`，需要 Flutter Linux 工具链、GTK、libsecret 和桌面 Secret Service |
| iOS | `flutter run -d <ios-device>`，需要 macOS/Xcode、设备和试用签名设置 |
| macOS | `flutter run -d macos`，需要 macOS/Xcode 和钥匙串 |

连接断开时客户端以当前电脑和会话的游标请求事件重放，并重新获取活动状态与服务端历史。可能已到达服务端的消息保持待核对状态。刷新历史可以显示该会话的权威记录，停止可取消该会话仍在执行或待发的请求。

扫码、附件、录音、富媒体编辑、安全凭据审批、通知和原生数据导入属于后续验收。任务详情当前展示聊天运行信息。Android 候选发布和 iOS 签名分发使用各自的后续验收流程。

## 旧版 Android 数据恢复

同应用 ID、同签名的 Android 覆盖升级可以在聊天入口打开「旧版数据」。恢复读取已存在的 Android 加密设置和只读会话缓存，配对凭据转存系统安全存储。恢复档案保存本地会话、缓存预览、草稿和待发记录，凭据不写入档案。

有归属的草稿从对应电脑的聊天页认领。无归属的旧草稿需要在当前会话确认认领，已有草稿或附件优先保留。旧待发记录可按原顺序和请求 ID 查看，发送权交接由独立的升级步骤完成。

测试构建可以指定 Gradle 属性 luckyagentLegacyUpgradeFixture=true，使用隔离的 com.luckyagent.migrationfixture 应用身份和版本码 2。合成原生样本使用相同测试签名和版本码 1，原生回退样本使用版本码 3。普通独立测试包仍由默认配置构建。

## 二维码配对

在连接页选择「二维码配对」，读取剪贴板中的 `lh qr` 内容，或在 Android 和 iOS 选择二维码图片。独立客户端会校验版本与有效期，显示配对地址，并在确认后通过现有的 API Key 鉴权建立连接。连接成功后由安全存储保存凭据。iOS 图片识别需要在 Xcode 构建和设备上验收。
