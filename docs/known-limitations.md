# 已知限制与后续视觉规划（M3–M4）

本文档记录 M2 之后有意延期至后续里程碑（M3–M4）的 UI/UX 能力项，按优先级划分。

## P1（对话流畅度与多端交互）

- **流式块级渐进 Markdown 渲染**（目标：M3）：对长回复的流式 Markdown 解析与排版按块级增量更新，进一步降低高频流式输出时的局部重组开销。
- **输入栏斜杠命令面板与连续录音波形升级**（目标：M3）：补齐输入栏 `/` 快捷命令自动补全浮层，并将长按语音胶囊升级为输入栏原地变形（morphing）与连续实时录音波形可视化。
- **Flutter 客户端 OpenUI `Html` / `WebWidget` 原生嵌入式沙箱**（目标：M3）：当前 `flutter_task_detail` Rich Reader 将 `Html` / `WebWidget` 节点收敛为 `platform` 卡片（`查看互动演示`）并交由原生 `OpenUiTree` 弹窗渲染与回传交互，尚未在纯 Dart 视图层内嵌 WebView 沙箱。

## P2（高级图谱与大屏自适应）

- **后台黑板与记忆图谱惯性物理及 LOD**（目标：M4）：为力导向图画布增加拖拽惯性衰减、双指缩放中心锚定以及按缩放层级裁剪标签的 LOD（Level of Detail）策略。
- **平板 / 折叠屏 Master-Detail 双栏布局**（目标：M4）：在大屏设备上的任务、定时任务与设置等页面启用主从双栏同屏联动，提升宽屏空间利用率。
- **可选嵌入式 Flutter 试点页暂未重复打包内置文楷字体**：为避免在 `flutter_assets` 中重复打包 `clover_wenkai_*.ttf` 导致 APK 体积翻倍，默认关闭的可选 `flutter_task_detail` 试点页内暂回退使用系统字体；原生 Android 客户端与 OpenUI WebView 均已离线内置并启用温润文楷字体。
