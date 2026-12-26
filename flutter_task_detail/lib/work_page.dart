import 'dart:async';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'appearance.dart';

import 'workspace_ui.dart';

class WorkPage extends StatefulWidget {
  const WorkPage({super.key, required this.data, required this.action});
  final Map data;
  final PageAction action;
  @override
  State<WorkPage> createState() => _WorkPageState();
}

class _WorkPageState extends State<WorkPage> {
  bool canvas = true;
  late bool filters = data['filter'] != 'All' || data['query'] != '';
  late String query = data['query'];
  Timer? debounce;

  Map get data => widget.data;
  PageAction get action => widget.action;
  bool get background => data['page'] == 'background';

  void search(String text) {
    query = text;
    debounce?.cancel();
    debounce = Timer(
      const Duration(milliseconds: 180),
      () => action('workQuery', text),
    );
  }

  @override
  void dispose() {
    debounce?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final rows = (data['rows'] as List).cast<Map>();
    final board = background && canvas;
    final nodes = background ? (data['nodes'] as List).cast<Map>() : <Map>[];
    final error = data['error'] as String;
    final loading = data['loading'] == true;
    final groups = <String, List<Map>>{'需要处理': [], '进行中': [], '最近任务': []};
    if (!background) {
      for (final row in rows) {
        groups[row['group']]!.add(row);
      }
    }
    final content = <Widget>[
      if (background)
        Wrap(
          spacing: 8,
          children: [
            ChoiceChip(
              label: const Text('画布'),
              selected: canvas,
              onSelected: (_) => setState(() => canvas = true),
            ),
            ChoiceChip(
              label: const Text('列表'),
              selected: !canvas,
              onSelected: (_) => setState(() => canvas = false),
            ),
            TextButton(
              onPressed: () => setState(() => filters = !filters),
              child: Text(
                data['filter'] != 'All' || query.isNotEmpty ? '筛选中' : '筛选',
              ),
            ),
          ],
        ),
      if (!background || filters) ...[
        FilterBar(
          options: background
              ? const {
                  'All': '全部',
                  'Ready': '待处理',
                  'Running': '运行中',
                  'Blocked': '阻塞',
                  'Done': '已完成',
                }
              : const {
                  'All': '全部',
                  'Active': '进行中',
                  'Completed': '已完成',
                  'Failed': '失败',
                  'Cancelled': '已取消',
                },
          selected: data['filter'],
          onChanged: (value) => action('workFilter', value),
        ),
        SearchField(
          value: query,
          hint: background ? '搜索任务、Worker 或状态' : '搜索任务、代理或状态',
          onChanged: search,
        ),
      ],
      if (error.isNotEmpty) ...[
        StateNotice(error, error: true),
        TextButton(
          onPressed: () => action('workRetry'),
          child: const Text('重试'),
        ),
      ],
      if (data['opening'] == true) const StateNotice('正在加载任务详情…'),
      if (loading && data['empty'] == true) const StateNotice('正在读取任务…'),
      if (board)
        _Board(data: data, nodes: nodes, rows: rows, action: action)
      else if (background) ...[
        ..._runtime(data, nodes.first, action),
        for (final node in nodes.where((n) => n['kind'] == 'Worker'))
          _worker(node, action),
        for (final row in rows) _WorkCard(row: row, action: action),
      ] else if (rows.isNotEmpty) ...[
        SectionCard(
          children: [
            const SectionTitle('这一轮'),
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                for (final metric in {
                  '需要处理': groups['需要处理']!.length,
                  '进行中': groups['进行中']!.length,
                  '已完成': rows.where((r) => r['completed'] == true).length,
                }.entries)
                  Expanded(
                    child: Column(
                      children: [
                        Text(
                          metric.value.toString(),
                          style: Theme.of(context)
                              .textTheme
                              .titleLarge
                              ?.copyWith(
                                color: metric.key == '需要处理' && metric.value > 0
                                    ? Theme.of(context).colorScheme.error
                                    : Theme.of(context).colorScheme.primary,
                              ),
                        ),
                        Text(
                          metric.key,
                          style: Theme.of(context).textTheme.labelMedium,
                        ),
                      ],
                    ),
                  ),
              ],
            ),
          ],
        ),
        for (final group in groups.entries.where(
          (e) => e.value.isNotEmpty,
        )) ...[
          SectionTitle(group.key),
          for (final row in group.value) _WorkCard(row: row, action: action),
        ],
      ],
      if (rows.isEmpty && !loading && error.isEmpty) ...[
        StateNotice(
          data['empty'] == true
              ? (background ? '还没有后台任务' : '还没有任务')
              : '没有匹配的任务',
        ),
        TextButton(
          onPressed: () => action('workChat'),
          child: const Text('回到聊天'),
        ),
      ],
    ];
    return ListView.separated(
      padding: const EdgeInsets.all(16),
      itemCount: content.length,
      separatorBuilder: (_, index) => const SizedBox(height: 10),
      itemBuilder: (_, i) => content[i],
    );
  }
}

class _WorkCard extends StatelessWidget {
  const _WorkCard({
    required this.row,
    required this.action,
    this.expanded = false,
  });
  final Map row;
  final PageAction action;
  final bool expanded;

  Future<void> hide(BuildContext context) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialog) => AlertDialog(
        title: const Text('隐藏这张卡片？'),
        content: const Text('只在当前会话中隐藏，电脑上的任务仍会保留。'),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialog, false),
            child: const Text('取消'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(dialog, true),
            child: const Text('确认隐藏'),
          ),
        ],
      ),
    );
    if (confirmed == true) action('workHide', row['id']);
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final progress = (row['progress'] as num?)?.toDouble();
    void open() => action('workOpen', row['id']);
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: open,
      child: SectionCard(
        children: [
          Wrap(
            spacing: 10,
            crossAxisAlignment: WrapCrossAlignment.center,
            children: [
              StatusPill(row['status']),
              Text(row['meta'], style: theme.textTheme.labelMedium),
            ],
          ),
          Text(
            row['title'],
            maxLines: 3,
            overflow: TextOverflow.ellipsis,
            style: theme.textTheme.titleMedium,
          ),
          if (row['title'] != row['id'])
            Text(
              row['id'],
              style: theme.textTheme.bodySmall,
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
            ),
          if (row['note'] != '')
            Text(row['note'], maxLines: 3, overflow: TextOverflow.ellipsis),
          if (expanded)
            for (final field in ['description', 'preview'])
              if (row[field] != '')
                Text(row[field], maxLines: 6, overflow: TextOverflow.ellipsis),
          if (progress != null)
            LinearProgressIndicator(
              value: progress,
              color: row['group'] == '需要处理' ? theme.colorScheme.error : null,
            ),
          Text(
            [
              if (progress != null) '${(progress * 100).toInt()}%',
              row['metrics'],
            ].join(' · '),
            style: theme.textTheme.bodySmall,
          ),
          Wrap(
            spacing: 4,
            children: [
              TextButton(onPressed: open, child: const Text('查看详情')),
              if (row['session'] == true)
                TextButton(
                  onPressed: () => action('workResult', row['id']),
                  child: const Text('打开结果'),
                ),
              TextButton(
                onPressed: () => hide(context),
                child: const Text('隐藏'),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

List<Widget> _runtime(Map data, Map root, PageAction action) => [
      SectionCard(
        children: [
          SectionTitle('共享任务黑板 · ${root['status']}'),
          Text(root['subtitle']),
          if (data['pool'] != '') Text(data['pool']),
          if (data['stopped'] == true)
            TextButton(
              onPressed: () => action('workSettings'),
              child: const Text('查看配置'),
            ),
        ],
      ),
      if ((data['heartbeat'] as List).isNotEmpty)
        SectionCard(
          children: [
            const SectionTitle('最近心跳'),
            for (final event in data['heartbeat']) Text(event),
          ],
        ),
    ];

Widget _worker(Map node, PageAction action) => SectionCard(
      children: [
        SectionTitle('Worker · ${node['title']}'),
        StatusPill(node['status']),
        Text(node['subtitle']),
        if (node['count'] != null) Text('累计处理 ${node['count']} 个任务'),
        if (node['current'] != '')
          TextButton(
            onPressed: () => action('workerTask', node['worker']),
            child: const Text('查看当前任务'),
          ),
        if (node['session'] == true)
          TextButton(
            onPressed: () => action('workerSession', node['worker']),
            child: const Text('打开 Worker 对话'),
          ),
      ],
    );

class _Board extends StatefulWidget {
  const _Board({
    required this.data,
    required this.nodes,
    required this.rows,
    required this.action,
  });
  final Map data;
  final List<Map> nodes;
  final List<Map> rows;
  final PageAction action;

  @override
  State<_Board> createState() => _BoardState();
}

class _BoardState extends State<_Board> {
  final camera = TransformationController();
  final panel = GlobalKey();
  String? selected;
  double width = 0;

  @override
  void dispose() {
    camera.dispose();
    super.dispose();
  }

  void focus(Map? node) {
    final scale = node == null ? width / 552 : (width / 290).clamp(.45, 1.3);
    final x =
        node == null ? 0.0 : width / 2 - (node['x'] + node['w'] / 2) * scale;
    final y = node == null ? 0.0 : 168.0 - (node['y'] + node['h'] / 2) * scale;
    camera.value = Matrix4.translationValues(x, y, 0)
      ..scaleByDouble(scale, scale, 1, 1);
    setState(() => selected = node?['id']);
    if (node != null) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        final context = panel.currentContext;
        if (context != null)
          Scrollable.ensureVisible(
            context,
            alignment: .35,
            duration: const Duration(milliseconds: 180),
          );
      });
    }
  }

  void zoom(double ratio) {
    final scale = camera.value.getMaxScaleOnAxis();
    final factor = (scale * ratio).clamp(.15, 3.0) / scale;
    camera.value = Matrix4.translationValues(
      width / 2 * (1 - factor),
      168 * (1 - factor),
      0,
    )
      ..scaleByDouble(factor, factor, 1, 1)
      ..multiply(camera.value);
  }

  @override
  Widget build(BuildContext context) {
    final nodes = widget.nodes;
    final active = nodes.where((node) => node['id'] == selected).firstOrNull;
    final scheme = Theme.of(context).colorScheme;
    final geometry = <String, Rect>{
      for (final node in nodes)
        node['id']: Rect.fromLTWH(node['x'], node['y'], node['w'], node['h']),
    };
    final height = geometry.values.last.bottom + 16;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Wrap(
          crossAxisAlignment: WrapCrossAlignment.center,
          children: [
            PopupMenuButton<String>(
              tooltip: '节点列表',
              onSelected: (id) =>
                  focus(nodes.where((n) => n['id'] == id).firstOrNull),
              itemBuilder: (_) => [
                for (final node in nodes)
                  PopupMenuItem<String>(
                    value: node['id'],
                    child: Text(
                      '${node['title']} · ${node['status']}',
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                    ),
                  ),
              ],
              child: Padding(
                padding: const EdgeInsets.symmetric(vertical: 12),
                child: Text('节点列表 (${nodes.length}) ▾'),
              ),
            ),
            IconButton(
              onPressed: () => zoom(.8),
              icon: const Icon(Icons.remove),
              tooltip: '缩小',
            ),
            IconButton(
              onPressed: () => zoom(1.25),
              icon: const Icon(Icons.add),
              tooltip: '放大',
            ),
            IconButton(
              onPressed: () => focus(null),
              icon: const Icon(Icons.center_focus_strong),
              tooltip: '重置视图',
            ),
          ],
        ),
        SizedBox(
          height: 336,
          child: LayoutBuilder(
            builder: (context, constraints) {
              if (width != constraints.maxWidth) {
                width = constraints.maxWidth;
                camera.value = Matrix4.diagonal3Values(
                  width / 552,
                  width / 552,
                  1,
                );
              }
              return ColoredBox(
                color: scheme.surfaceContainerLow,
                child: InteractiveViewer(
                  transformationController: camera,
                  minScale: .15,
                  maxScale: 3,
                  constrained: false,
                  boundaryMargin: const EdgeInsets.all(double.infinity),
                  child: SizedBox(
                    width: 552,
                    height: height,
                    child: CustomPaint(
                      painter: _Edges(
                        geometry,
                        widget.data['edges'],
                        scheme.outline,
                      ),
                      child: Stack(
                        children: [
                          for (final node in nodes)
                            Positioned.fromRect(
                              rect: geometry[node['id']]!,
                              child: Material(
                                color: selected == node['id']
                                    ? scheme.secondaryContainer
                                    : scheme.surface,
                                shape: RoundedRectangleBorder(
                                  borderRadius:
                                      BorderRadius.circular(CloverRadii.card),
                                  side: BorderSide(
                                    color: selected == node['id']
                                        ? scheme.primary
                                        : scheme.outlineVariant,
                                    width: 2,
                                  ),
                                ),
                                child: InkWell(
                                  onTap: () => focus(node),
                                  child: Padding(
                                    padding: const EdgeInsets.all(12),
                                    child: FittedBox(
                                      fit: BoxFit.scaleDown,
                                      alignment: Alignment.centerLeft,
                                      child: SizedBox(
                                        width: node['w'] - 24,
                                        child: Column(
                                          mainAxisSize: MainAxisSize.min,
                                          crossAxisAlignment:
                                              CrossAxisAlignment.start,
                                          children: [
                                            Text(
                                              node['status'],
                                              style: TextStyle(
                                                color: scheme.primary,
                                              ),
                                              maxLines: 1,
                                              overflow: TextOverflow.ellipsis,
                                            ),
                                            Text(
                                              node['title'],
                                              style: Theme.of(context)
                                                  .textTheme
                                                  .titleLarge,
                                              maxLines: 2,
                                              overflow: TextOverflow.ellipsis,
                                            ),
                                            Text(
                                              node['subtitle'],
                                              maxLines: 2,
                                              overflow: TextOverflow.ellipsis,
                                            ),
                                          ],
                                        ),
                                      ),
                                    ),
                                  ),
                                ),
                              ),
                            ),
                        ],
                      ),
                    ),
                  ),
                ),
              );
            },
          ),
        ),
        const SizedBox(height: 8),
        Text(
          '拖动画布或双指缩放，点击节点查看详情。虚线表示已完成任务或未上报的 Worker。',
          style: Theme.of(context).textTheme.bodySmall,
        ),
        SizedBox(key: panel, height: 10),
        if (active?['kind'] == 'Blackboard')
          ..._runtime(widget.data, nodes.first, widget.action),
        if (active?['kind'] == 'Worker') _worker(active!, widget.action),
        if (active?['kind'] == 'Task')
          for (final row in widget.rows.where(
            (r) => r['id'] == active!['task'],
          ))
            _WorkCard(row: row, action: widget.action, expanded: true),
      ],
    );
  }
}

class _Edges extends CustomPainter {
  const _Edges(this.nodes, this.edges, this.color);
  final Map<String, Rect> nodes;
  final List edges;
  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = color
      ..style = PaintingStyle.stroke
      ..strokeWidth = 2;
    for (final edge in edges) {
      final start = nodes[edge[0]]!.bottomCenter;
      final end = nodes[edge[1]]!.topCenter;
      final path = Path()..moveTo(start.dx, start.dy);
      // Route long connections in the gutters so intervening rows stay readable.
      if (end.dy - start.dy > 180) {
        final gutter = end.dx > 276 ? 544.0 : 8.0;
        path
          ..lineTo(start.dx, start.dy + 10)
          ..lineTo(gutter, start.dy + 10)
          ..lineTo(gutter, end.dy - 12)
          ..lineTo(end.dx, end.dy - 12);
      }
      path.lineTo(end.dx, end.dy);
      if (edge[2] == true) {
        for (final metric in path.computeMetrics()) {
          for (double i = 0; i < metric.length; i += 16) {
            canvas.drawPath(metric.extractPath(i, i + 8), paint);
          }
        }
      } else {
        canvas.drawPath(path, paint);
      }
    }
  }

  @override
  bool shouldRepaint(_Edges oldDelegate) =>
      oldDelegate.nodes != nodes ||
      oldDelegate.color != color ||
      oldDelegate.edges != edges;
}
