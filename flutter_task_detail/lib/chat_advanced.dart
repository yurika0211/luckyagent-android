// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'dart:async';
import 'package:flutter/gestures.dart';

import 'appearance.dart';
import 'chat_markdown.dart';
import 'workspace_ui.dart';

class FlutterChatChrome extends StatefulWidget {
  const FlutterChatChrome({
    super.key,
    required this.data,
    required this.action,
    required this.openModels,
  });

  final Map data;
  final PageAction action;
  final VoidCallback openModels;

  @override
  State<FlutterChatChrome> createState() => _FlutterChatChromeState();
}

class _FlutterChatChromeState extends State<FlutterChatChrome> {
  final query = TextEditingController();

  @override
  void initState() {
    super.initState();
    query.text = widget.data['search']?['query'] ?? '';
  }

  @override
  void didUpdateWidget(FlutterChatChrome oldWidget) {
    super.didUpdateWidget(oldWidget);
    final search = widget.data['search'] as Map? ?? const {};
    final previous = oldWidget.data['search'] as Map? ?? const {};
    if (search.isEmpty || previous.isEmpty) {
      final value = search['query'] as String? ?? '';
      if (value != query.text) query.text = value;
    }
  }

  @override
  void dispose() {
    query.dispose();
    super.dispose();
  }

  Future<void> openBrowser() async {
    var input = '';
    final url = await showDialog<String>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('打开网页'),
        content: TextField(
          autofocus: true,
          keyboardType: TextInputType.url,
          textInputAction: TextInputAction.go,
          onChanged: (text) => input = text,
          onSubmitted: (text) => Navigator.pop(context, text),
          decoration: const InputDecoration(labelText: '网址'),
        ),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context), child: const Text('取消')),
          TextButton(
              onPressed: () => Navigator.pop(context, input),
              child: const Text('打开')),
        ],
      ),
    );
    if (mounted && url != null) widget.action('topBrowser', url);
  }

  @override
  Widget build(BuildContext context) {
    final data = widget.data;
    final search = data['search'] as Map? ?? const {};
    final colors = Theme.of(context).colorScheme;
    final chrome = colors.surfaceContainerLow.withValues(
        alpha: ((data['opacity'] as num? ?? 100) / 100).clamp(0.0, 1.0));
    return Container(
      color: chrome,
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        if (data['wallpaper'] != true) const Divider(height: 1, thickness: 1),
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 10),
          child: SizedBox(
            height: 56,
            child: Row(children: [
              if (data['sessions'] == true && search.isEmpty)
                IconButton(
                  tooltip: '打开会话',
                  icon: const Icon(Icons.menu),
                  onPressed: () => widget.action('topSessions'),
                ),
              Expanded(
                child: search.isNotEmpty
                    ? TextField(
                        controller: query,
                        autofocus: true,
                        textInputAction: TextInputAction.search,
                        onChanged: (text) => widget.action('searchQuery', text),
                        onSubmitted: (_) => widget.action('searchStep', '1'),
                        decoration: const InputDecoration(
                          isDense: true,
                          border: InputBorder.none,
                          hintText: '搜索此会话',
                        ),
                      )
                    : Align(
                        alignment: Alignment.centerLeft,
                        child: TextButton(
                          style: TextButton.styleFrom(
                              foregroundColor: colors.onSurface),
                          onPressed: data['switching'] == true
                              ? null
                              : data['connect'] == true
                                  ? () => widget.action('topConnect')
                                  : widget.openModels,
                          child: Row(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              if (data['connect'] == true)
                                const Padding(
                                  padding: EdgeInsets.only(right: 8),
                                  child: Icon(Icons.refresh, size: 17),
                                ),
                              Flexible(
                                child: Column(
                                  mainAxisSize: MainAxisSize.min,
                                  crossAxisAlignment: CrossAxisAlignment.start,
                                  children: [
                                    Text(
                                      data['connect'] == true
                                          ? (data['setup'] == true
                                              ? '设置电脑'
                                              : '连接电脑')
                                          : data['model'] ?? '模型',
                                      maxLines: 1,
                                      overflow: TextOverflow.ellipsis,
                                      style: const TextStyle(
                                          fontWeight: FontWeight.w600),
                                    ),
                                    if (data['connect'] == true)
                                      Text(data['status'] ?? '',
                                          style: Theme.of(context)
                                              .textTheme
                                              .labelSmall),
                                  ],
                                ),
                              ),
                              if (data['connect'] != true)
                                const Icon(Icons.expand_more, size: 18),
                            ],
                          ),
                        ),
                      ),
              ),
              if (search.isNotEmpty) ...[
                IconButton(
                  tooltip: '上一条',
                  icon: const Icon(Icons.keyboard_arrow_up),
                  onPressed: search['count'] == 0
                      ? null
                      : () => widget.action('searchStep', '-1'),
                ),
                IconButton(
                  tooltip: '下一条',
                  icon: const Icon(Icons.keyboard_arrow_down),
                  onPressed: search['count'] == 0
                      ? null
                      : () => widget.action('searchStep', '1'),
                ),
                IconButton(
                  tooltip: '关闭搜索',
                  icon: const Icon(Icons.close),
                  onPressed: () => widget.action('searchClose'),
                ),
              ] else
                PopupMenuButton<String>(
                  tooltip: '更多',
                  position: PopupMenuPosition.under,
                  shape: RoundedRectangleBorder(
                    borderRadius: BorderRadius.circular(16),
                    side: BorderSide(
                      color: Theme.of(context)
                          .colorScheme
                          .outlineVariant
                          .withValues(alpha: .65),
                    ),
                  ),
                  icon: const Icon(Icons.more_vert),
                  onSelected: (item) {
                    if (item == 'topBrowser') {
                      openBrowser();
                    } else if (item == 'topConnect') {
                      widget.action('topConnect', 'force');
                    } else {
                      widget.action(item);
                    }
                  },
                  itemBuilder: (context) => [
                    for (final (name, title, icon) in [
                      ('native', '切回原版聊天', Icons.apps),
                      ('searchOpen', '搜索此会话', Icons.search),
                      ('topBrowser', '打开网页', Icons.language),
                      ('topNew', '新建会话', Icons.add),
                      if (data['navigation'] == true)
                        ('topNavigation', '这台电脑', Icons.apps),
                      ('topSettings', '设置', Icons.settings_outlined),
                      ('topConnect', '重新连接', Icons.refresh),
                      ('topCanvas', '多 agent 画布', Icons.account_tree_outlined),
                    ])
                      PopupMenuItem(
                        value: name,
                        child: Row(children: [
                          Icon(icon, size: 20),
                          const SizedBox(width: 12),
                          Text(title),
                        ]),
                      ),
                  ],
                ),
            ]),
          ),
        ),
        if (search.isNotEmpty)
          Padding(
            padding: const EdgeInsets.fromLTRB(14, 0, 14, 6),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                SingleChildScrollView(
                  scrollDirection: Axis.horizontal,
                  child: Row(children: [
                    for (final (tab, label) in [
                      ('Messages', '消息'),
                      ('Media', '图片和文件'),
                      ('Links', '链接'),
                    ])
                      Padding(
                        padding: const EdgeInsets.only(right: 6),
                        child: ChoiceChip(
                          label: Text(label),
                          selected: search['tab'] == tab,
                          onSelected: (_) => widget.action('searchTab', tab),
                        ),
                      ),
                  ]),
                ),
                Row(children: [
                  Expanded(
                    child: Text(
                      (search['position'] as int? ?? 0) > 0
                          ? "${search['position']}/${search['count']} · ${search['status']}"
                          : search['status'] ?? '',
                      style: Theme.of(context).textTheme.labelSmall,
                    ),
                  ),
                  if (search['retry'] == true)
                    TextButton(
                        onPressed: () => widget.action('searchRetry'),
                        child: const Text('重试')),
                ]),
                if ((search['label'] as String? ?? '').isNotEmpty)
                  Text(search['label'],
                      style: Theme.of(context).textTheme.bodySmall,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis),
              ],
            ),
          ),
        if (data['wallpaper'] != true) const Divider(height: 1, thickness: 1),
      ]),
    );
  }
}

class ChatModelSheet extends StatefulWidget {
  const ChatModelSheet({super.key, required this.data, required this.action});

  final Map data;
  final PageAction action;

  @override
  State<ChatModelSheet> createState() => _ChatModelSheetState();
}

class _ChatModelSheetState extends State<ChatModelSheet> {
  bool other = false;
  bool effortOpen = false;

  @override
  Widget build(BuildContext context) {
    final data = widget.data;
    final sections = (data['sections'] as List? ?? const []).cast<Map>();
    final options = (data['effortOptions'] as List? ?? const []).cast<String>();
    final others = sections.where((section) => section['chat'] != true).length;
    return ListView(
        padding: const EdgeInsets.fromLTRB(18, 0, 18, 24),
        children: [
          const ChatSheetTitle('选择功能模型'),
          if (data.isEmpty || data['loading'] == true)
            const LinearProgressIndicator(),
          if (data['error'] == true)
            ListTile(
              contentPadding: EdgeInsets.zero,
              title: const Text('模型列表读取失败'),
              trailing: TextButton(
                  onPressed: () => widget.action('modelRetry'),
                  child: const Text('重试')),
            ),
          if (data.isNotEmpty &&
              data['loading'] != true &&
              data['error'] != true &&
              sections.isEmpty)
            const StateNotice('服务器未返回可用模型'),
          for (final section
              in sections.where((section) => section['chat'] == true))
            modelGroup(context, section),
          if (others > 0)
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: const Icon(Icons.more_horiz),
              title: const Text('其他功能模型'),
              subtitle: Text('已配置 $others 类'),
              trailing: Icon(other ? Icons.expand_less : Icons.expand_more),
              onTap: () => setState(() => other = !other),
            ),
          if (other)
            for (final section
                in sections.where((section) => section['chat'] != true))
              modelGroup(context, section),
          ListTile(
            contentPadding: EdgeInsets.zero,
            leading: const Icon(Icons.schedule),
            title: const Text('推理强度'),
            subtitle: Text(
              data['effortLoading'] == true && data['effortAvailable'] != true
                  ? '正在读取…'
                  : data['effortSupported'] != true
                      ? (data['effortAvailable'] == true ? '不支持' : '不可用')
                      : ((data['effort'] ?? '') == '' ||
                              data['effort'] == 'auto'
                          ? '自动'
                          : data['effort']),
            ),
            trailing: data['effortSaving'] == true
                ? const SizedBox.square(
                    dimension: 16,
                    child: CircularProgressIndicator(strokeWidth: 2))
                : Icon(effortOpen ? Icons.expand_less : Icons.expand_more),
            onTap: data['effortSupported'] == true &&
                    options.isNotEmpty &&
                    data['effortSaving'] != true
                ? () => setState(() => effortOpen = !effortOpen)
                : null,
          ),
          if (data['effortError'] == true)
            ListTile(
              contentPadding: EdgeInsets.zero,
              title: const Text('推理强度读取或设置失败'),
              trailing: TextButton(
                  onPressed: () => widget.action('effortRetry'),
                  child: const Text('重试')),
            ),
          if (effortOpen && data['effortSupported'] == true)
            for (final option in options)
              ListTile(
                title: Text(option),
                enabled: data['effortSaving'] != true &&
                    option.toLowerCase() !=
                        (data['effort'] as String?)?.toLowerCase(),
                trailing: option.toLowerCase() ==
                        (data['effort'] as String?)?.toLowerCase()
                    ? const Icon(Icons.check)
                    : null,
                onTap: () {
                  setState(() => effortOpen = false);
                  widget.action('effortSelect', option);
                },
              ),
        ]);
  }

  Widget modelGroup(BuildContext context, Map section) {
    final current = widget.data['switching'] == true;
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      Padding(
        padding: const EdgeInsets.symmetric(vertical: 6),
        child: Text(section['label'],
            style: Theme.of(context).textTheme.labelLarge),
      ),
      Card(
        child: Column(children: [
          for (final model in (section['models'] as List).cast<Map>())
            ListTile(
              leading: CircleAvatar(child: Text(model['icon'] ?? '')),
              title: Text(model['label'],
                  maxLines: 1, overflow: TextOverflow.ellipsis),
              subtitle: Text(model['vision'] == true ? 'GF · 多模态' : 'GF'),
              enabled: !current && model['selected'] != true,
              trailing: model['switching'] == true
                  ? const SizedBox.square(
                      dimension: 20,
                      child: CircularProgressIndicator(strokeWidth: 2))
                  : model['selected'] == true
                      ? const Icon(Icons.check, semanticLabel: '当前模型')
                      : null,
              onTap: () => widget.action('modelSelect', model['key']),
            ),
        ]),
      ),
    ]);
  }
}

class ChatSheetTitle extends StatelessWidget {
  const ChatSheetTitle(this.title, {super.key});

  final String title;

  @override
  Widget build(BuildContext context) => Row(children: [
        const SizedBox(width: 48),
        Expanded(
            child: Text(title,
                textAlign: TextAlign.center,
                style: Theme.of(context).textTheme.titleLarge)),
        IconButton(
          tooltip: '关闭',
          onPressed: () => Navigator.pop(context),
          icon: const Icon(Icons.close),
        ),
      ]);
}

class ChatProcessSheet extends StatelessWidget {
  const ChatProcessSheet({super.key, required this.data, required this.action});

  final Map data;
  final PageAction action;

  @override
  Widget build(BuildContext context) {
    final detail = data['detail'] as Map? ?? const {};
    final steps = (data['steps'] as List? ?? const []).cast<Map>();
    final listPage = data['listPage'] as int? ?? 0;
    final listPages = data['listPages'] as int? ?? 0;
    return Column(children: [
      ChatSheetTitle(data['title'] ?? '处理过程'),
      if (data.isEmpty)
        const Expanded(child: Center(child: StateNotice('正在读取处理过程…')))
      else if (detail.isEmpty) ...[
        if (listPages > 1)
          Row(mainAxisAlignment: MainAxisAlignment.center, children: [
            IconButton(
              tooltip: '上一页步骤',
              onPressed: listPage > 0
                  ? () => action('processListPage', '${listPage - 1}')
                  : null,
              icon: const Icon(Icons.chevron_left),
            ),
            Text('${listPage + 1} / $listPages'),
            IconButton(
              tooltip: '下一页步骤',
              onPressed: listPage + 1 < listPages
                  ? () => action('processListPage', '${listPage + 1}')
                  : null,
              icon: const Icon(Icons.chevron_right),
            ),
          ]),
        Expanded(
          child: ListView(
              key: ValueKey(listPage),
              padding: const EdgeInsets.fromLTRB(18, 0, 18, 12),
              children: [
                for (final task
                    in (data['tasks'] as List? ?? const []).cast<Map>())
                  Card(
                    child: ListTile(
                      leading: const Icon(Icons.account_tree_outlined),
                      title: Text(task['title']),
                      subtitle: Text("${task['tree']} · ${task['status']}"),
                      onTap: () {
                        action('processTask', task['id']);
                        Navigator.pop(context);
                      },
                    ),
                  ),
                for (final step in steps)
                  ListTile(
                    title: Text(step['title']),
                    subtitle: step['state'] == '' ? null : Text(step['state']),
                    trailing: const Icon(Icons.chevron_right),
                    onTap: () => action('processStep', step['id']),
                  ),
              ]),
        ),
      ] else ...[
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 12),
          child: SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            child: Row(children: [
              TextButton.icon(
                  onPressed: () => action('processList'),
                  icon: const Icon(Icons.arrow_back),
                  label: const Text('步骤')),
              if (detail['args'] == true || detail['result'] == true)
                for (final (key, label) in [
                  ('body', '正文'),
                  if (detail['args'] == true) ('args', '参数'),
                  if (detail['result'] == true) ('result', '结果'),
                ])
                  TextButton(
                      onPressed: detail['field'] == key
                          ? null
                          : () => action('processField', key),
                      child: Text(label)),
            ]),
          ),
        ),
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 12),
          child: Wrap(children: [
            TextButton(
                onPressed: () => action('historyCopy', detail['id']),
                child: const Text('复制')),
            TextButton(
                onPressed: () {
                  action('historyQuote', detail['id']);
                  Navigator.pop(context);
                },
                child: const Text('引用')),
            if (detail['media'] == true)
              TextButton(
                  onPressed: () => action('historyMedia', detail['id']),
                  child: const Text('查看附件')),
          ]),
        ),
        Expanded(child: ChatDetailReading(data: detail, action: action)),
      ],
    ]);
  }
}

class ChatDetailReading extends StatelessWidget {
  const ChatDetailReading(
      {super.key, required this.data, required this.action});

  final Map data;
  final PageAction action;

  @override
  Widget build(BuildContext context) {
    final page = data['page'] as int? ?? 0;
    final pages = data['pages'] as int? ?? 0;
    final body = data['body'] as String? ?? '';
    final code = data['field'] == 'args' || data['field'] == 'result';
    return Column(children: [
      if (data['loading'] == true) const LinearProgressIndicator(),
      if (data['truncated'] == true && data['loading'] != true)
        TextButton(
            onPressed: () => action('detailLoad', data['id']),
            child: const Text('读取完整正文')),
      if (data['truncated'] == true &&
          (data['status'] as String? ?? '').isNotEmpty)
        StateNotice(data['status']),
      if (pages > 1)
        Row(mainAxisAlignment: MainAxisAlignment.center, children: [
          IconButton(
            tooltip: '上一页正文',
            icon: const Icon(Icons.chevron_left),
            onPressed:
                page > 0 ? () => action('detailPage', '${page - 1}') : null,
          ),
          Text('${page + 1} / $pages',
              style: cloverNumeric(Theme.of(context).textTheme.bodyMedium)),
          IconButton(
            tooltip: '下一页正文',
            icon: const Icon(Icons.chevron_right),
            onPressed: page + 1 < pages
                ? () => action('detailPage', '${page + 1}')
                : null,
          ),
        ]),
      Expanded(
        child: ListView(
          key: ValueKey("${data['id']}/${data['field']}/$page"),
          padding: const EdgeInsets.fromLTRB(18, 6, 18, 18),
          children: [
            if (body.isEmpty)
              StateNotice(
                  data.isEmpty || data['loading'] == true ? '正在读取正文…' : '没有正文')
            else if (code)
              SelectableText(body,
                  style: CloverAppearance.of(context).prose.code)
            else
              SelectionArea(
                child: ChatMarkdown(body,
                    style: CloverAppearance.of(context).prose.body),
              ),
          ],
        ),
      ),
    ]);
  }
}

class ChatComposerStatus extends StatelessWidget {
  const ChatComposerStatus({
    super.key,
    required this.data,
    required this.action,
  });

  final Map data;
  final PageAction action;

  @override
  Widget build(BuildContext context) {
    final failed = (data['failed'] as List? ?? const []).cast<Map>();
    final collect = data['collectLabel'] as String? ?? '';
    final retry = data['collectFailed'] as String? ?? '';
    final error = data['expandError'] as String? ?? '';
    final download = data['download'] as Map? ?? const {};
    final percent = download['percent'] as int? ?? -1;
    final notice = data['notice'] as String? ?? '';
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      if (download.isNotEmpty)
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 0, 16, 8),
          child:
              Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            LinearProgressIndicator(
                minHeight: 3,
                semanticsLabel: '附件下载进度',
                value: percent < 0 ? null : percent.clamp(0, 100) / 100),
            if (download['label'] != '')
              Text(download['label'],
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: Theme.of(context).textTheme.labelSmall),
          ]),
        ),
      if (notice.isNotEmpty)
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 16),
          child: Text(notice,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.labelSmall?.copyWith(
                  color: data['noticeError'] == true
                      ? Theme.of(context).colorScheme.error
                      : Theme.of(context).colorScheme.primary)),
        ),
      if (failed.isNotEmpty)
        SingleChildScrollView(
          scrollDirection: Axis.horizontal,
          padding: const EdgeInsets.symmetric(horizontal: 12),
          child: Row(children: [
            for (final item in failed)
              Padding(
                padding: const EdgeInsets.only(right: 6),
                child: PopupMenuButton<String>(
                  tooltip: '管理未送达消息',
                  onSelected: (choice) async {
                    final id = item['id'] as String;
                    if (choice == 'queueRemove') {
                      final confirmed = await showDialog<bool>(
                        context: context,
                        builder: (context) => AlertDialog(
                          title: const Text('移除未送达消息？'),
                          actions: [
                            TextButton(
                                onPressed: () => Navigator.pop(context),
                                child: const Text('取消')),
                            TextButton(
                                onPressed: () => Navigator.pop(context, true),
                                child: const Text('移除')),
                          ],
                        ),
                      );
                      if (confirmed != true || !context.mounted) return;
                    }
                    action(choice, id);
                  },
                  itemBuilder: (context) => const [
                    PopupMenuItem(value: 'queueRetry', child: Text('重试发送')),
                    PopupMenuItem(value: 'queueRestore', child: Text('恢复到输入框')),
                    PopupMenuItem(value: 'queueRemove', child: Text('移除')),
                  ],
                  child: Chip(
                    avatar: Icon(Icons.error_outline,
                        color: Theme.of(context).colorScheme.error),
                    label: ConstrainedBox(
                      constraints: const BoxConstraints(maxWidth: 220),
                      child: Text("未送达 · ${item['label']}",
                          maxLines: 1, overflow: TextOverflow.ellipsis),
                    ),
                  ),
                ),
              ),
          ]),
        ),
      if (collect.isNotEmpty)
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 14),
          child: Row(children: [
            Expanded(
                child: Text(collect,
                    style: Theme.of(context).textTheme.labelSmall)),
            if (retry.isNotEmpty)
              TextButton(
                  onPressed: () => action('luckyRetry', retry),
                  child: const Text('重试')),
          ]),
        ),
      if (data['collecting'] == true)
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 12),
          child: Wrap(children: [
            for (final command
                in (data['luckyActions'] as List? ?? const []).cast<Map>())
              TextButton(
                onPressed: () => action('luckyCommand', command['command']),
                child: Text(command['label']),
              ),
          ]),
        ),
      if (data['expand'] == true)
        const StateNotice('正在扩写…')
      else if (error.isNotEmpty)
        StateNotice(error, error: true),
    ]);
  }
}

class ChatHoldMic extends StatefulWidget {
  const ChatHoldMic({super.key, required this.action, required this.active});

  final PageAction action;
  final bool active;

  @override
  State<ChatHoldMic> createState() => _ChatHoldMicState();
}

class _ChatHoldMicState extends State<ChatHoldMic> {
  int? pointer;
  Timer? timer;
  Offset origin = Offset.zero;
  Offset delta = Offset.zero;
  bool held = false;

  void sendPosition(String name) => widget.action(
      name, "${delta.dx.toStringAsFixed(1)},${delta.dy.toStringAsFixed(1)}");

  void start() {
    if (pointer == null || held) return;
    held = true;
    timer?.cancel();
    sendPosition('voiceHold');
  }

  void finish(PointerEvent event, {required bool canceled}) {
    if (pointer != event.pointer) return;
    pointer = null;
    timer?.cancel();
    if (held) {
      sendPosition(canceled ? 'voiceHoldCancel' : 'voiceRelease');
    } else if (!canceled) {
      widget.action('voice');
    }
    held = false;
  }

  @override
  void dispose() {
    timer?.cancel();
    final cancel = held && pointer != null;
    pointer = null;
    held = false;
    if (cancel) sendPosition('voiceHoldCancel');
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Semantics(
        label: '按住说话',
        button: true,
        onTap: () => widget.action('voice'),
        child: Tooltip(
          message: '录音',
          triggerMode: TooltipTriggerMode.manual,
          child: Listener(
            behavior: HitTestBehavior.opaque,
            onPointerDown: (event) {
              if (pointer != null || widget.active) return;
              pointer = event.pointer;
              origin = event.position;
              delta = Offset.zero;
              held = false;
              timer = Timer(kLongPressTimeout, start);
            },
            onPointerMove: (event) {
              if (event.pointer != pointer) return;
              delta = event.position - origin;
              if (held) {
                sendPosition('voiceHold');
              } else if (delta.distance >= kTouchSlop) {
                start();
              }
            },
            onPointerUp: (event) => finish(event, canceled: false),
            onPointerCancel: (event) => finish(event, canceled: true),
            child: SizedBox.square(
              dimension: 42,
              child: Icon(Icons.mic_none,
                  color: widget.active
                      ? Theme.of(context).colorScheme.primary
                      : null),
            ),
          ),
        ),
      );
}
