import 'dart:async';
import 'dart:typed_data';

// Keep the embedded module SDK-only.
// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'appearance.dart';
import 'clover_mark.dart';

typedef ShellAction = void Function(String, [String]);

class PairingPage extends StatefulWidget {
  const PairingPage({super.key, required this.data, required this.action});

  final Map data;
  final ShellAction action;

  @override
  State<PairingPage> createState() => _PairingPageState();
}

class _PairingPageState extends State<PairingPage> {
  Timer? wait;
  bool formVisible = false;
  bool offerRetry = false;

  bool get reconnecting => !formVisible && widget.data['reconnecting'] == true;

  @override
  void initState() {
    super.initState();
    updateWait();
  }

  @override
  void didUpdateWidget(PairingPage oldWidget) {
    super.didUpdateWidget(oldWidget);
    updateWait();
  }

  void updateWait() {
    if (!reconnecting) {
      formVisible = true;
      wait?.cancel();
      wait = null;
    } else if (wait == null && !offerRetry) {
      wait = Timer(
        Duration(milliseconds: widget.data['waitMillis'] as int? ?? 8000),
        () => setState(() => offerRetry = true),
      );
    }
  }

  @override
  void dispose() {
    wait?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final action = widget.action;
    if (reconnecting) {
      return Center(
        child: ListView(
          shrinkWrap: true,
          padding: const EdgeInsets.all(24),
          children: [
            Center(child: CloverMark(size: 42, animate: !offerRetry)),
            const SizedBox(height: 16),
            Center(
              child: Semantics(
                liveRegion: true,
                child: Text(offerRetry ? '电脑连接比预期更久' : '正在连接…'),
              ),
            ),
            if (offerRetry)
              Center(
                child: Wrap(
                  alignment: WrapAlignment.center,
                  children: [
                    TextButton(
                      onPressed: () => action('pairingRetry'),
                      child: const Text('重试'),
                    ),
                    TextButton(
                      onPressed: () => setState(() {
                        formVisible = true;
                        updateWait();
                      }),
                      child: const Text('改地址或扫码'),
                    ),
                  ],
                ),
              )
            else
              Center(
                child: Text(
                  '连上后会显示上次的会话',
                  style: theme.textTheme.bodySmall?.copyWith(
                    color: theme.colorScheme.onSurfaceVariant,
                  ),
                ),
              ),
            Center(
              child: TextButton(
                onPressed: () => action('native'),
                child: const Text('切回原版'),
              ),
            ),
          ],
        ),
      );
    }
    final connecting = widget.data['connecting'] == true;
    final notice = widget.data['notice'] as String? ?? '';
    return ListView(
      padding: const EdgeInsets.symmetric(horizontal: 24, vertical: 32),
      children: [
        Text('连接电脑', style: theme.textTheme.headlineSmall),
        const SizedBox(height: 12),
        Text(
          '先扫电脑上的配对码，或填写地址和密钥。连上之后才能发消息。',
          style: theme.textTheme.bodyMedium?.copyWith(
            color: theme.colorScheme.onSurfaceVariant,
          ),
        ),
        const SizedBox(height: 12),
        FilledButton.icon(
          onPressed: connecting ? null : () => action('pairingScan'),
          icon: const Icon(Icons.qr_code_scanner),
          label: const Text('扫码'),
        ),
        const SizedBox(height: 12),
        TextButton(
          onPressed: connecting ? null : () => action('pairingGallery'),
          child: const Text('从相册选择配对码'),
        ),
        const SizedBox(height: 12),
        TextButton(
          onPressed: connecting ? null : () => action('pairingManual'),
          child: Text(widget.data['saved'] == true ? '修改地址和密钥' : '手动填写'),
        ),
        if (connecting) ...[
          const SizedBox(height: 12),
          Semantics(
            liveRegion: true,
            child: const Row(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                CloverMark(size: 18),
                SizedBox(width: 10),
                Text('正在连接…'),
              ],
            ),
          ),
        ],
        if (!connecting && notice.isNotEmpty) ...[
          const SizedBox(height: 12),
          Semantics(
            liveRegion: true,
            child: Text(
              notice,
              style: theme.textTheme.bodyMedium?.copyWith(
                color: theme.colorScheme.error,
              ),
            ),
          ),
        ],
        if (!connecting && widget.data['failed'] == true)
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton(
              onPressed: () => action('pairingRetry'),
              child: const Text('重试'),
            ),
          ),
        const SizedBox(height: 12),
        Align(
          alignment: Alignment.centerLeft,
          child: TextButton(
            onPressed: connecting ? null : () => action('pairingStandalone'),
            child: const Text('不用电脑，直接问模型'),
          ),
        ),
        Align(
          alignment: Alignment.centerLeft,
          child: TextButton(
            onPressed: () => action('native'),
            child: const Text('切回原版'),
          ),
        ),
      ],
    );
  }
}

class ShellNavigation extends StatelessWidget {
  const ShellNavigation({
    super.key,
    required this.data,
    required this.action,
    this.rail = false,
  });

  final Map data;
  final ShellAction action;
  final bool rail;

  static const icons = <String, IconData>{
    'Chat': Icons.chat_bubble_outline,
    'Cron': Icons.schedule_outlined,
    'Gateways': Icons.hub_outlined,
    'Plugins': Icons.widgets_outlined,
    'Skills': Icons.extension_outlined,
    'RuntimeConfig': Icons.code_outlined,
    'Settings': Icons.settings_outlined,
  };

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = theme.colorScheme;
    final appearance = CloverAppearance.of(context);
    final items = (data['items'] as List? ?? const []).cast<Map>();
    final chat = items.where((item) => item['target'] == 'Chat').firstOrNull;
    final settings =
        items.where((item) => item['target'] == 'Settings').firstOrNull;
    final computer = items.where((item) => item != chat && item != settings);
    final avatar = data['avatar'] as Uint8List?;
    final brand = _BrandMark(avatar: avatar, size: rail ? 42 : 38);
    final heading = Text(
      '这台电脑',
      style: theme.textTheme.labelSmall?.copyWith(
        color: colors.onSurfaceVariant,
        fontWeight: FontWeight.w600,
      ),
    );

    Widget destination(Map item) {
      final target = item['target'] as String;
      final label = item['label'] as String;
      final selected = data['selected'] == target;
      final badge = item['badge'] as int? ?? 0;
      final icon = Badge(
        isLabelVisible: badge != 0,
        backgroundColor: badge == 0 ? null : Color(badge),
        child: Icon(
          icons[target],
          color: selected ? colors.primary : colors.onSurfaceVariant,
        ),
      );
      final button = Semantics(
        button: true,
        selected: selected,
        child: InkWell(
          onTap: () => action('navigate', target),
          borderRadius: BorderRadius.circular(CloverRadii.segmentedOuter),
          child: rail
              ? Padding(
                  padding: const EdgeInsets.symmetric(
                    horizontal: CloverRadii.segmentedPadding,
                    vertical: CloverRadii.segmentedPadding,
                  ),
                  child: Column(
                    children: [
                      Container(
                        width: 56,
                        height: 30,
                        decoration: BoxDecoration(
                          color: selected
                              ? colors.primaryContainer
                              : Colors.transparent,
                          borderRadius:
                              BorderRadius.circular(CloverRadii.segmentedInner),
                        ),
                        child: Center(child: icon),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        label,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        textAlign: TextAlign.center,
                        style: theme.textTheme.labelSmall,
                      ),
                    ],
                  ),
                )
              : Ink(
                  height: 44,
                  decoration: BoxDecoration(
                    color: selected
                        ? colors.primary.withValues(alpha: .10)
                        : Colors.transparent,
                    borderRadius:
                        BorderRadius.circular(CloverRadii.segmentedOuter),
                  ),
                  child: Row(
                    children: [
                      const SizedBox(width: 16),
                      SizedBox(width: 32, child: icon),
                      const SizedBox(width: 12),
                      Expanded(
                        child: Text(label, style: theme.textTheme.labelLarge),
                      ),
                    ],
                  ),
                ),
        ),
      );
      return rail
          ? button
          : Padding(
              padding: const EdgeInsets.symmetric(vertical: 2),
              child: button,
            );
    }

    if (rail) {
      return Material(
        color: colors.surfaceContainer.withValues(
          alpha: appearance.drawerOpacity,
        ),
        child: ListView(
          padding: const EdgeInsets.symmetric(vertical: 16),
          children: [
            Center(child: brand),
            const SizedBox(height: 16),
            if (chat != null) destination(chat),
            const SizedBox(height: 12),
            Center(child: heading),
            for (final item in computer) destination(item),
            const SizedBox(height: 12),
            if (settings != null) destination(settings),
            Center(
              child: IconButton(
                onPressed: () => action('native'),
                tooltip: '切回原版导航',
                icon: const Icon(Icons.apps),
              ),
            ),
          ],
        ),
      );
    }

    final connection = data['connection'] as String? ?? '';
    final host =
        data['standalone'] == true ? '' : data['computer'] as String? ?? '';
    return Material(
      color: colors.surfaceContainer.withValues(
        alpha: appearance.drawerOpacity,
      ),
      child: Column(
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 22, 12, 16),
            child: Row(
              children: [
                brand,
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'LuckyAgent',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: theme.textTheme.titleMedium,
                      ),
                      Text('本地客户端', style: theme.textTheme.labelSmall),
                    ],
                  ),
                ),
                IconButton(
                  onPressed: () => action('native'),
                  tooltip: '切回原版导航',
                  icon: const Icon(Icons.apps),
                ),
                IconButton(
                  onPressed: () => action('closeNavigation'),
                  tooltip: '关闭导航',
                  icon: const Icon(Icons.close_outlined),
                ),
              ],
            ),
          ),
          Expanded(
            child: ListView(
              padding: const EdgeInsets.fromLTRB(12, 0, 12, 14),
              children: [
                Container(
                  margin: const EdgeInsets.fromLTRB(4, 0, 4, 14),
                  padding: const EdgeInsets.symmetric(
                    horizontal: 12,
                    vertical: 10,
                  ),
                  decoration: BoxDecoration(
                    color: colors.surface.withValues(alpha: .48),
                    border: Border.all(
                      color: colors.outlineVariant.withValues(alpha: .55),
                    ),
                    borderRadius:
                        BorderRadius.circular(CloverRadii.segmentedOuter),
                  ),
                  child: Row(
                    children: [
                      Icon(
                        Icons.circle,
                        size: 8,
                        color: data['live'] == true
                            ? colors.primary
                            : colors.error,
                      ),
                      const SizedBox(width: 9),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              data['standalone'] == true ? '独立聊天' : connection,
                              style: theme.textTheme.labelMedium,
                            ),
                            if (host.isNotEmpty)
                              Text(
                                host,
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: theme.textTheme.labelSmall,
                              ),
                          ],
                        ),
                      ),
                    ],
                  ),
                ),
                if (chat != null) destination(chat),
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 20, 0, 6),
                  child: heading,
                ),
                for (final item in computer) destination(item),
              ],
            ),
          ),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 8),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                for (final String line
                    in (data['resources'] as List? ?? const []))
                  Text(
                    line,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: theme.textTheme.labelSmall?.copyWith(
                      color: colors.onSurfaceVariant,
                    ),
                  ),
              ],
            ),
          ),
          const Divider(indent: 20, endIndent: 20, height: 1),
          if (settings != null)
            Padding(
              padding: const EdgeInsets.all(12),
              child: destination(settings),
            ),
        ],
      ),
    );
  }
}

class _BrandMark extends StatelessWidget {
  const _BrandMark({required this.avatar, required this.size});

  final Uint8List? avatar;
  final double size;

  @override
  Widget build(BuildContext context) {
    final colors = Theme.of(context).colorScheme;
    final mark = Container(
      width: size,
      height: size,
      alignment: Alignment.center,
      decoration: BoxDecoration(
        color: colors.primary,
        borderRadius: BorderRadius.circular(size / 3),
      ),
      child: Text(
        '✣',
        style: TextStyle(color: colors.onPrimary, fontWeight: FontWeight.bold),
      ),
    );
    if (avatar == null || avatar!.isEmpty) return mark;
    return ClipOval(
      child: Image.memory(
        avatar!,
        width: size,
        height: size,
        fit: BoxFit.cover,
        semanticLabel: '设置头像',
        errorBuilder: (context, error, stackTrace) => mark,
      ),
    );
  }
}

class StandaloneComputerPage extends StatelessWidget {
  const StandaloneComputerPage({
    super.key,
    required this.title,
    required this.showNavigation,
    required this.action,
  });

  final String title;
  final bool showNavigation;
  final ShellAction action;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final appearance = CloverAppearance.of(context);
    return Column(
      children: [
        ColoredBox(
          color: theme.colorScheme.surface.withValues(
            alpha: appearance.chromeOpacity,
          ),
          child: Row(
            children: [
              if (showNavigation)
                IconButton(
                  onPressed: () => action('openNavigation'),
                  tooltip: '打开导航',
                  icon: const Icon(Icons.menu),
                )
              else
                const SizedBox(width: 12),
              Expanded(
                child: Padding(
                  padding: const EdgeInsets.symmetric(
                    vertical: 8,
                    horizontal: 4,
                  ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(title, style: theme.textTheme.titleMedium),
                      Text('现在是独立聊天，不连电脑', style: theme.textTheme.bodySmall),
                    ],
                  ),
                ),
              ),
            ],
          ),
        ),
        Expanded(
          child: ListView(
            padding: const EdgeInsets.all(16),
            children: [
              Center(
                child: Text(
                  '独立聊天模式下看不到$title',
                  style: theme.textTheme.titleMedium,
                ),
              ),
              const SizedBox(height: 12),
              Text(
                '${title}从已连接的电脑读取。切回电脑模式后会自动读取；两种模式的设置互不覆盖。',
                textAlign: TextAlign.center,
              ),
              const SizedBox(height: 16),
              Center(
                child: FilledButton(
                  onPressed: () => action('switchRuntime'),
                  child: const Text('切回电脑模式'),
                ),
              ),
              Center(
                child: TextButton(
                  onPressed: () => action('native'),
                  child: const Text('切回原版'),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}
