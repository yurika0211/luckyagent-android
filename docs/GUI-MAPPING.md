# GUI → Android mapping

Source of truth for UX: `lucky-agent/UI/GUI`.

| GUI | Android |
|-----|---------|
| `App.tsx` shell / sidebar nav | `LuckyAgentAppRoot` + `LayoutBreakpoints`。支持窄屏三页滑动、`700–899dp` 侧滑覆盖会话抽屉与 `>=900dp` 常驻会话栏；侧边栏底部与导航页展示 `HostTelemetryMiniCard` 主机延迟与资源遥测。导航只放「这台电脑」（含服务器配置）；任务、轨迹、记忆和后台黑板从当前会话卡进入 |
| Chat view + composer + bubbles | `ChatScreen`（含 `SlashCommandPopup` 与长按/锁定语音胶囊） |
| Runtime chat affordances | `ChatScreen`。未连接时顶栏让出连接入口；上下文环和 Lucky 控件只在 runtime WebSocket 已连接时显示；待审批固定在输入框上方并提示折叠数量；独立聊天不显示 runtime 控件 |
| Sessions list / search | `SessionDrawer` / `SessionDrawerRowContent`（持久化分组展开状态、相对时间戳、草稿与未读胶囊徽章、`WorkspaceSkeletonList` 骨架屏） |
| Workspace master-detail & skeletons | `TasksScreen`、`BackgroundScreen`、`CronScreen` 在除去导航栏后的内容区宽度 `>=760dp`（含 `88dp` 侧边导航栏即窗口总宽 `>=848dp`）时启用 `CloverMasterDetailLayout` 主从双栏；各工作区列表初始加载统一使用 `WorkspaceSkeletonList` |
| Flutter pilot (M1–M7, default-off) | 可选构建参数 `-PflutterTaskDetail=true`（`BuildConfig.FLUTTER_TASK_DETAIL`）开启按页渐进试用并支持随时回退到 Compose 原生页，详见 [flutter-task-detail.md](flutter-task-detail.md)、[flutter-workspace.md](flutter-workspace.md)、[flutter-chat.md](flutter-chat.md)、[flutter-management.md](flutter-management.md)、[flutter-editing.md](flutter-editing.md)、[flutter-m6.md](flutter-m6.md)、[flutter-m7.md](flutter-m7.md) 与 [flutter-release.md](flutter-release.md) |
| WebSocket `/api/v1/ws` | `LuckyAgentWsClient` |
| `fetchRuntime('/v1/sessions')` | `LuckyAgentApi.listSessions` |
| Settings (server addr, models…) | `SettingsScreen` overview by default; hosts/tokens/session open via **打开详细设置**。连接状态与导航、聊天共用「未连接 / 连接中 / 已连接 / 正在回复」 |
| Task card status | 状态芯片、任务模式、来源、角色与阶段文案统一走中文 |
| Memory graph | `MemoryScreen`，导航和页标题为「记忆」 |
| Skills / Gateways / Trajectory | `SkillsScreen` / `GatewaysScreen` / `TrajectoryScreen` |
| clover CSS tokens | `ui/theme/Color.kt` + `ui/theme/Theme.kt` + `ui/theme/Type.kt` + `ui/theme/Shape.kt` + `res/values/colors.xml` + `res/values-night/*` |

Non-goals for v0:

- Embed Go runtime on device
- Public gRPC without TLS/auth
- Shipping provider API keys on phone

## WS event map (runtime → Android)

| Server (`message.go`) | Android handler |
|-----------------------|-----------------|
| stream_chunk | assistant bubble append (also accepts assistant_delta) |
| stream_end | finalize assistant (full_response) |
| tool_call | tool card (name + args/params/display) |
| tool_result | merge into same step card |
| status / reasoning | activity line |
| error | error bubble |
| cancel status | stop streaming |
