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
