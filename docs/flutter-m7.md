# M7 · Android Flutter 界面收尾

[试点构建](flutter-task-detail.md#构建)包含首次连接、全局导航和聊天试用。旧版 Android APK 继续从原生入口使用。

## 配对和导航

- 首次启动在连接页点「试用 Flutter 连接引导」。扫码、从相册选择配对码及手动输入都从 Flutter 开始。手填地址和密钥使用 Android 安全窗口，取消后回到配对页。
- 在全局菜单或平板侧栏启用「试用 Flutter 导航」。选择页面继续走同一个返回路径和未保存修改确认。打开全局菜单时，系统返回先关闭菜单。
- Flutter 使用宿主同步的文字大小、字体、配色和透明度。保留任务进度卡、各页的原生回退入口及渲染失败保护。

## 聊天

- 聊天顶栏包含模型、推理强度和会话内查找。关闭查找会恢复进入查找前的历史窗口和滚动位置。更早的历史按窗口浏览，超长正文和工具参数按段读取。
- 处理过程可按步骤查看原始参数和结果。失败消息可重试、编辑或移除。收集和扩写状态显示在输入栏，扩写由当前连接的电脑执行。
- 点麦克风开始录音。按住说话时向左滑取消，向上滑锁定。录制和权限由 Android 提供。
- 从消息进入 Flutter 预览可展开正文、表格、互动选项和附件状态，包括下载、取消、重试与打开文件。公网页面通过系统浏览器打开。
- 公式、HTML、流程图、完整图表编辑、地图和音视频播放使用对应的 Android 预览。大表格、过长富文本和超过展示上限的卡片提供完整预览入口。审批凭据继续使用 Android 安全窗口。

## 管理详情

- Flutter 定时执行详情可从执行历史和通知进入。按返回先回执行历史，再回定时列表。
- 后台详情可查看关联会话 ID 与元数据。渠道、技能和插件可在 Flutter 查看诊断，配置页可查看非敏感标量当前值。
- 含凭据的诊断、平台私有路径、超过展示限额的原文及复杂配置值，按需打开 Android 安全窗口查看。轨迹页支持参数与结果的格式化和复制。

## 验收记录

- `flutter analyze --no-pub` 通过，63 项 Flutter 测试通过。
- `:app:assembleDebug :app:testDebugUnitTest` 试点构建和 695 项 Android 单测通过，APK 使用 x86_64。
- Android API 37 模拟器实测手动配对、手机导航、平板侧栏和原生回退。在两个本地模拟电脑之间切换。切换后读取会话，在 245 条历史中定位第 110 条，并打开完整工具过程与结果。
- 模拟服务收到了模型切换、推理强度和互动卡片选项。Flutter 消息预览显示了下载完成状态。用通知参数冷启动，定位定时任务的单次执行，验证返回执行历史及定时列表。
- Chrome 实宽 320 像素验证配对和消息预览，900 像素验证平板侧栏。按住说话、诊断与后台元数据还有针对性的组件或单元测试覆盖。真实服务、物理设备和发布流程纳入 Android 验收里程碑。

| 场景 | Android 原生 | Flutter 试点 |
| --- | --- | --- |
| 首次连接 | ![原生首次连接](images/flutter-m7/pairing-native.png) | ![Flutter 首次连接](images/flutter-m7/pairing-flutter.png) |
| 手机导航 | ![原生全局菜单](images/flutter-m7/navigation-native.png) | ![Flutter 全局菜单](images/flutter-m7/navigation-flutter.png) |

[会话内历史搜索](images/flutter-m7/history-search.png) · [模型与推理强度](images/flutter-m7/model.png) · [互动卡片和下载](images/flutter-m7/interactive-card.png) · [定时执行](images/flutter-m7/cron.png) · [平板侧栏](images/flutter-m7/tablet.png)
