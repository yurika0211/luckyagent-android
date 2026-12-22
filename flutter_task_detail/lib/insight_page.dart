import 'dart:async';
import 'dart:convert';
import 'dart:math' as math;

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'workspace_ui.dart';

List<Map> _rows(Map source, String key) =>
    (source[key] as List? ?? const []).cast<Map>();

String _label(Map row) => [
      row['title'],
      row['ref'],
      row['id'],
    ].whereType<String>().firstWhere((s) => s.isNotEmpty, orElse: () => '未命名');

class _TracePayload extends StatelessWidget {
  const _TracePayload({required this.label, required this.raw});
  final String label, raw;

  String get formatted {
    try {
      final value = jsonDecode(raw);
      if (value is Map || value is List) {
        return const JsonEncoder.withIndent('  ').convert(value);
      }
    } on FormatException {
      return raw;
    }
    return raw;
  }

  @override
  Widget build(BuildContext context) => ExpansionTile(
        tilePadding: EdgeInsets.zero,
        title: Text(label),
        subtitle: Text(raw, maxLines: 2, overflow: TextOverflow.ellipsis),
        expandedCrossAxisAlignment: CrossAxisAlignment.start,
        children: [
          TextButton.icon(
            onPressed: () async {
              await Clipboard.setData(ClipboardData(text: raw));
              if (context.mounted) {
                ScaffoldMessenger.of(context).showSnackBar(
                  const SnackBar(content: Text('已复制')),
                );
              }
            },
            icon: const Icon(Icons.copy, size: 16),
            label: const Text('复制'),
          ),
          SelectableText(formatted,
              style: const TextStyle(fontFamily: 'monospace')),
        ],
      );
}

class InsightPage extends StatelessWidget {
  const InsightPage({super.key, required this.data, required this.action});
  final Map data;
  final PageAction action;

  @override
  Widget build(BuildContext context) => data['page'] == 'trajectory'
      ? _Trajectory(key: ValueKey(data['session']), data: data, action: action)
      : _Memory(key: ValueKey(data['session']), data: data, action: action);
}

class _Hide extends StatelessWidget {
  const _Hide(this.action, this.id);
  final PageAction action;
  final String id;
  @override
  Widget build(BuildContext context) => TextButton(
        onPressed: () async {
          final confirmed = await showDialog<bool>(
            context: context,
            builder: (context) => AlertDialog(
              title: const Text('隐藏这条记录？'),
              content: const Text('仅在当前会话中隐藏，电脑上的数据会保留。'),
              actions: [
                TextButton(
                  onPressed: () => Navigator.pop(context, false),
                  child: const Text('取消'),
                ),
                FilledButton(
                  onPressed: () => Navigator.pop(context, true),
                  child: const Text('确认隐藏'),
                ),
              ],
            ),
          );
          if (confirmed == true) action('hide', id);
        },
        child: const Text('隐藏'),
      );
}

Widget _chat(PageAction action) =>
    TextButton(onPressed: () => action('chat'), child: const Text('返回聊天'));
List<Widget> _status(Map data) => [
      if (data['loading'] == true) const LinearProgressIndicator(),
      if ((data['error'] ?? '') != '') StateNotice(data['error'], error: true),
    ];

class _Trajectory extends StatefulWidget {
  const _Trajectory({super.key, required this.data, required this.action});
  final Map data;
  final PageAction action;
  @override
  State<_Trajectory> createState() => _TrajectoryState();
}

class _TrajectoryState extends State<_Trajectory> {
  late String query = widget.data['query'] ?? '';
  late String filter = widget.data['filter'] ?? 'All';

  @override
  Widget build(BuildContext context) {
    final d = widget.data, action = widget.action;
    if ((d['session'] ?? '') == '')
      return ListView(
        children: [const StateNotice('先打开一个会话，再查看工具调用。'), _chat(action)],
      );
    final search = query.trim().toLowerCase();
    final records = _rows(d, 'records')
        .where(
          (row) =>
              (filter == 'All' || row['ok'] == (filter == 'Success')) &&
              ['name', 'note', 'args', 'result', 'error'].any(
                (k) => (row[k] ?? '').toString().toLowerCase().contains(search),
              ),
        )
        .toList();
    return ListView.builder(
      padding: const EdgeInsets.all(16),
      itemCount: records.length + 1,
      itemBuilder: (context, index) {
        if (index == 0)
          return Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(d['session'], style: Theme.of(context).textTheme.labelSmall),
              ..._status(d),
              if (d['total'] != null)
                Padding(
                  padding: const EdgeInsets.symmetric(vertical: 12),
                  child: Wrap(
                    spacing: 12,
                    runSpacing: 8,
                    children: [
                      Text('调用 ${d['total']}'),
                      Text('成功 ${d['success']}'),
                      Text('失败 ${d['failure']}'),
                      if (d['rate'] != null) Text('成功率 ${d['rate']}%'),
                    ],
                  ),
                ),
              FilterBar(
                options: const {'All': '全部', 'Success': '成功', 'Failure': '失败'},
                selected: filter,
                onChanged: (v) {
                  setState(() => filter = v);
                  action('filter', v);
                },
              ),
              SearchField(
                value: query,
                hint: '搜索工具、参数或结果',
                onChanged: (v) => setState(() => query = v),
                onSubmitted: (v) => action('query', v),
              ),
              if (records.isEmpty &&
                  d['loading'] != true &&
                  (d['error'] ?? '') == '') ...[
                StateNotice((d['total'] ?? 0) == 0 ? '当前会话还没有工具调用' : '没有匹配的轨迹'),
                _chat(action),
              ],
            ],
          );
        final row = records[index - 1];
        return Padding(
          key: ValueKey((row['key'], index)),
          padding: const EdgeInsets.only(top: 10),
          child: SectionCard(
            children: [
              Row(
                children: [
                  Expanded(
                    child: Text(
                      (row['name'] ?? '') == '' ? '未命名工具' : row['name'],
                      style: Theme.of(context).textTheme.titleMedium,
                    ),
                  ),
                  StatusPill(row['ok'] ? '成功' : '失败'),
                  _Hide(action, row['key']),
                ],
              ),
              if (row['ms'] != null) Text('${row['ms']} ms'),
              if ((row['note'] ?? '') != '') Text(row['note']),
              for (final field in const {'args': '参数', 'result': '结果'}.entries)
                if ((row[field.key] ?? '') != '')
                  _TracePayload(label: field.value, raw: row[field.key]),
              if ((row['error'] ?? '') != '')
                StateNotice(row['error'], error: true),
            ],
          ),
        );
      },
    );
  }
}

class _Memory extends StatefulWidget {
  const _Memory({super.key, required this.data, required this.action});
  final Map data;
  final PageAction action;
  @override
  State<_Memory> createState() => _MemoryState();
}

class _MemoryState extends State<_Memory> {
  late String query = widget.data['query'] ?? '';
  late String traceQuery = widget.data['traceQuery'] ?? '';
  String search = '';
  String? selected;
  int head = 0, speed = 950;
  int seen = DateTime.now().millisecondsSinceEpoch;
  Timer? timer;

  Map get trace => widget.data['trace'] ?? const {};
  List<Map> get hops => _rows(trace, 'hops');
  int get depth => hops.isEmpty
      ? (trace['depth'] ?? 0)
      : hops.map((h) => h['depth'] as int).reduce(math.max);

  @override
  void initState() {
    super.initState();
    play();
  }

  @override
  void didUpdateWidget(_Memory old) {
    super.didUpdateWidget(old);
    if (old.data['trace'].toString() != trace.toString() &&
        !(old.data['trace'] == null && trace.isEmpty)) {
      selected = null;
      head = 0;
      play();
    }
  }

  @override
  void dispose() {
    timer?.cancel();
    super.dispose();
  }

  void stop() {
    timer?.cancel();
    timer = null;
  }

  void play() {
    stop();
    if (depth <= head) return;
    timer = Timer.periodic(
      Duration(milliseconds: speed),
      (_) => setState(() {
        head++;
        if (head >= depth) stop();
      }),
    );
  }

  void move(int target) => setState(() {
        stop();
        head = target;
      });

  Future<void> live(List<Map> traces) async {
    setState(() => seen = DateTime.now().millisecondsSinceEpoch);
    final id = await showDialog<String>(
      context: context,
      builder: (context) => SimpleDialog(
        title: const Text('实时召回'),
        children: [
          if (traces.isEmpty) const StateNotice('尚未收到实时召回记录'),
          for (final item in traces)
            SimpleDialogOption(
              onPressed: () => Navigator.pop(context, item['time'].toString()),
              child: Text(
                '${item['query']} · ${item['count']} 条\n${DateTime.fromMillisecondsSinceEpoch(item['time']).toLocal()}',
              ),
            ),
        ],
      ),
    );
    if (id != null && mounted) widget.action('live', id);
  }

  @override
  Widget build(BuildContext context) {
    final d = widget.data, action = widget.action;
    final entries = _rows(d, 'entries'),
        nodes = _rows(d, 'nodes'),
        traces = _rows(d, 'live');
    final edges = (d['edges'] as List? ?? const []).cast<List>();
    final unseen = traces.where((t) => t['time'] > seen).length;
    final summary = d['summary'] ?? '';
    String count(String key) =>
        RegExp('$key=([0-9]+)').firstMatch(summary)?.group(1) ?? '—';
    final info = <String, Map>{for (final n in nodes) n['id']: n};
    for (final h in hops) {
      for (final side in ['from', 'to']) {
        info.putIfAbsent(
          h[side],
          () => {'id': h[side], 'ref': h['${side}Ref']},
        );
      }
    }
    final results = _rows(trace, 'results'), seeds = _rows(trace, 'seeds');
    for (final n in [...seeds, ...results]) {
      info[n['id']] = {...?info[n['id']], ...n};
    }
    final neighbors = <String>{
      for (final e in edges)
        if (e.first == selected) e.last else if (e.last == selected) e.first,
    }.where(info.containsKey).toList()
      ..sort(
        (a, b) => (info[b]!['degree'] ?? 0).compareTo(info[a]!['degree'] ?? 0),
      );
    final detail = info[selected];
    final matches = nodes
        .where(
          (n) => [
            n['title'],
            n['category'],
            ...(n['tags'] ?? []),
          ].join(' ').toLowerCase().contains(search.trim().toLowerCase()),
        )
        .toList();
    final revealed = <String, int>{for (final n in seeds) n['id']: 0};
    for (final h in hops.where((h) => h['depth'] <= head)) {
      revealed.putIfAbsent(h['to'], () => h['depth']);
    }
    if (head >= depth) {
      for (final n in results) {
        revealed.putIfAbsent(n['id'], () => depth);
      }
    }
    Widget choices(Iterable<String> ids) => Wrap(
          spacing: 6,
          children: [
            for (final id in ids)
              ActionChip(
                label: Text(_label(info[id]!), overflow: TextOverflow.ellipsis),
                onPressed: () => setState(() => selected = id),
              ),
          ],
        );
    void run(String value) {
      if (d['tracing'] != true && value.trim().isNotEmpty)
        action('trace', value);
    }

    return ListView(
      padding: const EdgeInsets.all(16),
      children: [
        ..._status(d),
        Wrap(
          spacing: 14,
          runSpacing: 8,
          children: [
            Text('节点 ${nodes.length}'),
            Text('连接 ${edges.length}'),
            Text('孤立 ${count('isolated')}'),
            Text('未解析 ${count('unresolved')}'),
            Text('记忆总数 ${d['total'] ?? '—'}'),
          ],
        ),
        const SizedBox(height: 12),
        SectionCard(
          children: [
            const SectionTitle('召回追踪'),
            SearchField(
              value: traceQuery,
              hint: '输入要召回的内容',
              onChanged: (v) => setState(() => traceQuery = v),
              onSubmitted: run,
            ),
            FilterBar(
              options: const {'1': '1 跳', '2': '2 跳', '3': '3 跳'},
              selected: (d['traceDepth'] ?? 1).toString(),
              onChanged: (v) => action('depth', v),
            ),
            Wrap(
              children: [
                FilledButton(
                  onPressed: d['tracing'] == true || traceQuery.trim().isEmpty
                      ? null
                      : () => run(traceQuery),
                  child: Text(d['tracing'] == true ? '正在召回' : '召回'),
                ),
                TextButton(
                  onPressed: () => live(traces),
                  child: Text(
                    '实时 ${traces.length}${unseen > 0 ? ' · $unseen 新' : ''}',
                  ),
                ),
                if (trace.isNotEmpty)
                  TextButton(
                    onPressed: () => action('clear'),
                    child: const Text('清除'),
                  ),
              ],
            ),
            if ((d['traceError'] ?? '') != '')
              StateNotice(d['traceError'], error: true),
            if (trace.isNotEmpty) ...[
              Text(
                '${trace['query']} · $head/$depth 跳 · ${results.length} 条${trace['ms'] == null ? '' : ' · ${trace['ms']} ms'}',
              ),
              Wrap(
                children: [
                  TextButton(onPressed: () => move(0), child: const Text('重置')),
                  TextButton(
                    onPressed: () => setState(() {
                      if (timer != null) {
                        stop();
                      } else {
                        if (head == depth) head = 0;
                        play();
                      }
                    }),
                    child: Text(timer == null ? '播放' : '暂停'),
                  ),
                  TextButton(
                    onPressed: head < depth ? () => move(head + 1) : null,
                    child: const Text('单步'),
                  ),
                  TextButton(
                    onPressed: () => move(depth),
                    child: const Text('全部显示'),
                  ),
                ],
              ),
              FilterBar(
                options: const {'1700': '慢速', '950': '正常', '480': '快速'},
                selected: '$speed',
                onChanged: (v) => setState(() {
                  speed = int.parse(v);
                  if (timer != null) play();
                }),
              ),
              for (final layer in revealed.values.toSet().toList()..sort()) ...[
                Text(layer == 0 ? '起点' : '第 $layer 跳'),
                choices(revealed.keys.where((id) => revealed[id] == layer)),
              ],
              if (head >= depth && results.isNotEmpty) ...[
                const Text('最终结果'),
                choices(results.map<String>((n) => n['id'])),
              ],
            ],
          ],
        ),
        const SizedBox(height: 12),
        SectionCard(
          children: [
            const SectionTitle('记忆图谱'),
            SearchField(
              value: search,
              hint: '搜索标题、分类或标签',
              onChanged: (v) => setState(() => search = v),
            ),
            CheckboxListTile(
              contentPadding: EdgeInsets.zero,
              value: d['isolated'] == true,
              title: const Text('显示孤立节点'),
              onChanged: (v) => action('isolated', v.toString()),
            ),
            if (summary.contains('truncated')) const StateNotice('仅显示部分节点'),
            if (nodes.isEmpty && d['loading'] != true)
              const StateNotice('暂无图谱节点'),
            if (nodes.isNotEmpty)
              _Graph(
                nodes,
                edges,
                selected,
                revealed,
                {
                  for (final hop in hops)
                    if (hop['depth'] <= head)
                      (hop['from'] as String, hop['to'] as String),
                },
                search.trim().isEmpty
                    ? null
                    : matches.map<String>((n) => n['id']).toSet(),
                (id) => setState(() => selected = id),
              ),
            if (search.trim().isNotEmpty) ...[
              Text('匹配 ${matches.length} 个节点'),
              if (matches.isNotEmpty)
                SizedBox(
                  height: 56,
                  child: ListView(
                    scrollDirection: Axis.horizontal,
                    children: [
                      for (final n in matches)
                        TextButton(
                          onPressed: () => setState(() => selected = n['id']),
                          child: Text(_label(n)),
                        ),
                    ],
                  ),
                ),
            ],
            if (detail != null) ...[
              const Divider(),
              Text(
                _label(detail),
                style: Theme.of(context).textTheme.titleMedium,
              ),
              Text(detail['id']),
              if (detail['resolved'] == false) const Text('未解析'),
              for (final field in const {
                'category': '分类',
                'tier': '层级',
                'degree': '连接数',
                'importance': '重要性',
                'path': '路径',
                'rank': '排名',
                'score': '得分',
                'direct': '直接得分',
                'graph': '图谱得分',
              }.entries)
                if (detail[field.key] != null)
                  Text('${field.value}  ${detail[field.key]}'),
              if ((detail['tags'] ?? []).isNotEmpty)
                Text(detail['tags'].join(' · ')),
              if (detail['content'] != null) Text(detail['content']),
              Text('相邻节点 ${neighbors.length}'),
              choices(neighbors),
            ],
          ],
        ),
        const SizedBox(height: 16),
        SectionTitle('记忆检索 · ${entries.length}'),
        SearchField(
          value: query,
          hint: '检索记忆',
          onChanged: (v) => setState(() => query = v),
          onSubmitted: (v) => action('recall', v),
        ),
        TextButton(
          onPressed:
              d['loading'] == true ? null : () => action('recall', query),
          child: const Text('检索'),
        ),
        if (entries.isEmpty &&
            d['loading'] != true &&
            (d['error'] ?? '') == '') ...[
          const StateNotice('暂无匹配的记忆'),
          _chat(action),
        ],
        for (final e in entries)
          Padding(
            padding: const EdgeInsets.only(bottom: 10),
            child: SectionCard(
              children: [
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        e['category'] ?? '记忆',
                        style: Theme.of(context).textTheme.titleMedium,
                      ),
                    ),
                    if ((d['session'] ?? '') != '') _Hide(action, e['key']),
                  ],
                ),
                Text(e['content'] ?? '（空）'),
                Wrap(
                  spacing: 6,
                  runSpacing: 4,
                  children: [
                    if (e['tier'] != null) StatusPill(e['tier']),
                    if (e['importance'] != null)
                      StatusPill('重要性 ${e['importance']}'),
                    for (final tag in e['tags'] ?? []) StatusPill(tag),
                    if (e['state'] != null) StatusPill(e['state']),
                  ],
                ),
                if (e['id'] != null)
                  Text(e['id'], style: Theme.of(context).textTheme.labelSmall),
              ],
            ),
          ),
      ],
    );
  }
}

class _Graph extends StatelessWidget {
  const _Graph(
    this.nodes,
    this.edges,
    this.selected,
    this.revealed,
    this.path,
    this.matches,
    this.select,
  );
  final List<Map> nodes;
  final List<List> edges;
  final String? selected;
  final Map<String, int> revealed;
  final Set<(String, String)> path;
  final Set<String>? matches;
  final ValueChanged<String> select;

  @override
  Widget build(BuildContext context) => AspectRatio(
        aspectRatio: 1,
        child: LayoutBuilder(
          builder: (context, box) {
            final size = box.maxWidth;
            final center = Offset(size / 2, size / 2);
            final points = <String, Offset>{};
            // Equal-area spiral keeps positions stable during playback and searches.
            for (var i = 0; i < nodes.length; i++) {
              final radius = (size / 2 - 18) * math.sqrt(i / nodes.length);
              points[nodes[i]['id']] =
                  center + Offset.fromDirection(i * 2.39996323, radius);
            }
            final colors = Theme.of(context).colorScheme;
            return InteractiveViewer(
              maxScale: 12,
              child: GestureDetector(
                behavior: HitTestBehavior.opaque,
                onTapUp: (tap) {
                  double distance = 24;
                  String? id;
                  for (final point in points.entries) {
                    final delta = (tap.localPosition - point.value).distance;
                    if (delta < distance) {
                      distance = delta;
                      id = point.key;
                    }
                  }
                  if (id != null) select(id);
                },
                child: CustomPaint(
                  painter: _GraphPainter(
                    points,
                    edges,
                    selected,
                    revealed,
                    path,
                    matches,
                    colors,
                    nodes,
                  ),
                ),
              ),
            );
          },
        ),
      );
}

class _GraphPainter extends CustomPainter {
  _GraphPainter(
    this.points,
    this.edges,
    this.selected,
    this.revealed,
    this.path,
    this.matches,
    this.colors,
    this.nodes,
  );
  final Map<String, Offset> points;
  final List<List> edges;
  final String? selected;
  final Map<String, int> revealed;
  final Set<(String, String)> path;
  final Set<String>? matches;
  final ColorScheme colors;
  final List<Map> nodes;
  @override
  void paint(Canvas canvas, Size size) {
    final brush = Paint();
    for (final edge in edges) {
      final a = points[edge.first], b = points[edge.last];
      if (a == null || b == null) continue;
      final active = edge.contains(selected);
      brush.color = active ? colors.primary : colors.outlineVariant;
      brush.strokeWidth = active ? 1.5 : .6;
      canvas.drawLine(a, b, brush);
    }
    for (final (from, to) in path) {
      final a = points[from], b = points[to];
      if (a == null || b == null) continue;
      brush.color = colors.primary;
      brush.strokeWidth = 2;
      canvas.drawLine(a, b, brush);
    }
    final palette = [
      colors.primary,
      colors.tertiary,
      Colors.orange,
      Colors.purple,
    ];
    for (final n in nodes) {
      final id = n['id'], p = points[id]!;
      final active = id == selected || (matches?.contains(id) ?? false);
      final level = revealed[id];
      brush.color = active
          ? colors.primary
          : level != null
              ? palette[level.clamp(0, 3)]
              : matches != null || revealed.isNotEmpty
                  ? colors.outlineVariant
                  : colors.secondary;
      canvas.drawCircle(
        p,
        active
            ? 7
            : nodes.length > 80
                ? 3
                : 5,
        brush,
      );
      if (id == selected) {
        canvas.drawCircle(p, 3, Paint()..color = colors.surface);
      }
      if (nodes.length <= 10 || id == selected) {
        final label = TextPainter(
          text: TextSpan(
            text: _label(n),
            style: TextStyle(
              fontSize: 11,
              color: colors.onSurface,
              backgroundColor: colors.surface,
            ),
          ),
          textDirection: TextDirection.ltr,
          maxLines: 1,
          ellipsis: '…',
        )..layout(maxWidth: math.min(90.0, size.width));
        label.paint(
          canvas,
          Offset(
            (p.dx - label.width / 2)
                .clamp(0, size.width - label.width)
                .toDouble(),
            math.min(p.dy + 8, size.height - label.height),
          ),
        );
        label.dispose();
      }
    }
  }

  @override
  bool shouldRepaint(_GraphPainter old) => true;
}
