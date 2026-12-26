# Android 聊天对照与验收 #344

基线为 verify 8d36307，参考 app/src/main/java/com/luckyagent/android/ui/screens/ChatScreen.kt，目标为 flutter_task_detail 的内嵌试点。下表记录改动前检查及验收条件。源码有对应入口只说明链路存在，运行证据单列。独立客户端、#339 的跨页缓存修剪、#341 的 WebWidget 手势和换行、#342 的 QA 包以及 #343 的桌宠分别跟踪。#337 的视觉基础已随 b6f9e3e 进入 verify。

| 项目与入口 | 视觉 | 状态 | 事件 | 行为验收 | 数据来源与基线差异 |
|---|---|---|---|---|---|
| 回顾 ChatConversation / chat_page | 8dp 圆角，44dp 标题，四语标签 | 会话内折叠，回复中隐藏 | 点击展开、收起，切换原版 | 切会话重置，回复后恢复 | sessionRecap 匹配 endpoint/session，原桥只给截断文本，缺 recapOpacity |
| 推荐条 | 标题、摘要、关闭 | 首条有效推荐 | 打开、关闭 | 过期事件忽略 | proactiveBanners 与 recommendationId 已校验 |
| 输入和草稿 | 52dp 胶囊、44dp 控件、透明度 | IME 合成、待发、命令、生成 | 编辑、发送、停止 | 新草稿不被旧回执覆盖，停止绑定 run | ChatInput + composerActivityLabel，缺命令占位、忙时上下文 |
| 引用、Lucky、独立聊天 | 引用卡、收集提示、用量 | 草稿扩写、收集、压缩 | 清除、提交、放弃、压缩 | 不跨批次发送，独立模式限制附件 | pendingQuote、luckyPending、standaloneTokens，原通知覆盖用量 |
| 模型 ChatAdvanced / chat_advanced | 分组、当前勾、切换进度 | 空、加载、失败、保存 | 重试、切模型、选强度 | 选择模型收起，强度不重复提交 | modelSheetSections 和 provider+kind+id，原无单行进度 |
| 消息 BubbleRow / chat_history | 气泡、搜索、系统、用量 | 末条助手、历史、流式 | 复制、引用、选择、朗读、信息、删除 | 旧页不冒充最新，删除二次确认 | 原固定 92% 且旧消息缺选择、信息和删除 |
| 失败与中断 | 消息行错误与重试 | Failed 和 interrupted 分开 | 重发、半截继续、恢复、删除 | 草稿/录音/新任务不覆盖 | 原只有历史重试和队列管理，无 retryAssistantResponseFromPartial |
| 工具与思考 ProcessTimeline | 标题、当前轮 160dp 内滚 | 归属本轮、压缩、协作、执行 | 点击步骤、参数与结果、分页 | 旧轮不显示新轮状态 | 原过程标题只有计数，详情按 24 项、文本按 12Ki 分页 |
| 任务及会话卡 | 进度、状态、入口 | 前后台、可取消、终态 | 取消、详情、结果、隐藏 | 校验任务和会话，隐藏前确认 | visibleWorkCard、chatPanelLinks 已投影 |
| 审批 FlutterApprovals / chat_approvals | 决策卡、错误提示 | 待批、失效、安全输入 | 详情、确认、重试 | 过期令牌拒绝，敏感输入留原生 | pendingApprovals，原有安全窗口与令牌检查 |
| 录音及附件 chat_media | 计时、锁定与暂停提示、缩略图 | 权限、锁定、取消、上传 | 点按、长按滑动、停止、原图 | 绑定 recording id 与 uploadGeneration | 共用 HoldTalk，原缺二次停止与提示 |
| 下载及分享 FlutterRichMessage | 文件、进度、结果 | 运行、完成、失败 | 预览、下载、取消、打开、分享、ZIP | 不可下载隐藏，文件分享走原生交付卡 | 原仅预览有进度，聊天缺 attachmentNotice |
| Markdown / chat_markdown | 标题、代码、引用、列表 | 缓存、截断、流式 | 代码复制、选择、全文 | 复杂块进入原生阅读器 | 本地轻量解析，原代码无独立复制 |
| OpenUI / chat_rich_preview | 内联节点、完整预览 | 历史、流式、已选、请求中 | 选择、链接、图表、演示 | 复核树和选项，网页留在沙盒 | 原时间线只有标题按钮，预览已有 richDisplay 和原生节点 |
| 抽屉 ChatSessions / chat_sessions | 分组、草稿、未读、工作态 | 当前、固定角色、离线 | 过滤、切换、新建、改名、置顶、移动、删除 | 过时编辑校验，分组限制一致 | sessionDrawerRowContent 及 drawerEdit 共用 Kotlin 状态 |
| 搜索与分页 | 搜索栏、高亮、历史进度 | 标签、命中、历史未完 | 上下条、重试、清除、返回 | 命中定位，退出恢复，搜索不触发翻页 | ChatSearch + 160 行 / 96Ki 有界快照 |
| 滑动与阅读 | 顶部对齐、未读线、回底 | 离底、刷新、追随 | 拖动、上翻、回尾、切页 | 阅读时不抢位置，尾部更新游标 | Flutter 反向列表与 Compose LazyColumn 滚动模型不同 |
| 主题与连接 | 温润文楷、暗色、壁纸、状态条 | 空、离线、刷新失败 | 重连、打开设置、恢复原版 | 长历史也能看到离线状态 | appearance / socketState / SessionCachePolicy，原离线提示只在最早一行 |
