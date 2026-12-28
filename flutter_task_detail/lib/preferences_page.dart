import 'dart:convert';

import 'package:flutter/foundation.dart' show mapEquals;
// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'package:flutter/services.dart';

import 'workspace_ui.dart';
import 'pet/pet_manager.dart';
import 'pet/pet_settings.dart';

class PreferencesPage extends StatefulWidget {
  const PreferencesPage({super.key, required this.data, required this.action, this.petChannel});
  final MethodChannel? petChannel;

  final Map data;
  final PageAction action;

  @override
  State<PreferencesPage> createState() => _PreferencesPageState();
}

class _PreferencesPageState extends State<PreferencesPage> {
  Map get data => widget.data;
  PageAction get action => widget.action;
  late final live = ValueNotifier(widget);

  @override
  void didUpdateWidget(PreferencesPage oldWidget) {
    super.didUpdateWidget(oldWidget);
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) live.value = widget;
    });
  }

  @override
  void dispose() {
    live.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final endpoints = (data['endpoints'] as List).cast<Map>();
    final session = data['session'] as String;
    final diagnostics = data['diagnostics'] == true;
    final collecting = data['collecting'] == true;
    final update = switch (data['updatePhase']) {
      'Checking' => '检查中',
      'Available' => '发现新版本',
      'Downloading' => '下载中 ${data["progress"]}%',
      'ReadyToInstall' => '等待安装',
      'UpToDate' => '已是最新版本',
      'Error' => '更新失败',
      _ => '检查更新',
    };

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 8, 16, 32),
      children: [
        SectionTitle('连接'),
        SectionCard(
          children: [
            if (data['standalone'] == true)
              StatusPill('独立聊天模式')
            else ...[
              Wrap(
                spacing: 8,
                runSpacing: 6,
                children: [
                  StatusPill(data['connection']),
                  StatusPill(data['auth']),
                ],
              ),
              if (data['warning'] != '')
                StateNotice(data['warning'], error: true),
              Wrap(
                children: [
                  _button('检查服务', 'probe'),
                  _button('重新连接', 'reconnect'),
                  _button('服务响应', 'live'),
                ],
              ),
            ],
            for (final endpoint in endpoints) ...[
              const Divider(),
              Wrap(
                spacing: 8,
                runSpacing: 4,
                children: [
                  Text(
                    (endpoint['name'] as String).isEmpty
                        ? '默认'
                        : endpoint['name'],
                    style: Theme.of(context).textTheme.titleMedium,
                  ),
                  if (endpoint['active'] == true) StatusPill('当前'),
                ],
              ),
              if (endpoint['host'] != '') Text(endpoint['host']),
              Wrap(
                children: [
                  if (endpoint['active'] != true)
                    _button('切换', 'switch', endpoint['id']),
                  _button('编辑', 'edit', endpoint['id']),
                  if (endpoints.length > 1)
                    _button('删除', 'delete', endpoint['id']),
                ],
              ),
            ],
            const Divider(),
            const Text('扫描电脑上 lh qr 生成的二维码，或手动添加连接。临时密钥默认有效期 24 小时，API 重启后失效。'),
            Wrap(
              children: [
                _button('扫码', 'scan'),
                _button('相册', 'pickQr'),
                _button('添加连接', 'add'),
              ],
            ),
            _entry(
              '独立聊天',
              data['standalone'] == true ? '使用独立模型' : '使用电脑',
              'standalone',
            ),
            _entry(
              '会话 ID',
              session.isEmpty ? 'android-main' : session,
              'session',
              trailing: session.isEmpty ? null : _button('复制', 'copySession'),
            ),
          ],
        ),
        SectionTitle('外观与通知'),
        SectionCard(
          children: [
            _entry(
              '外观',
              '${data["font"]} · ${data["fontPercent"]}% · 背景与头像',
              'appearance',
            ),
            if (widget.petChannel != null)
              ListTile(
                contentPadding: EdgeInsets.zero,
                title: const Text('桌宠管理'),
                subtitle: const Text('导入角色、切换和显示设置'),
                trailing: const Icon(Icons.chevron_right),
                onTap: () => Navigator.push(context, MaterialPageRoute<void>(
                  builder: (context) => PetManager(
                    open: () => PetStore.open(widget.petChannel!),
                    reduceMotion: (data['appearance'] as Map?)?['reduceMotion'] == true,
                  ),
                )),
              ),
            _entry('通知', '已开启 ${data["notifications"]} 项', 'notifications'),
          ],
        ),
        SectionTitle('性能诊断'),
        SectionCard(
          children: [
            _toggle(
              '允许性能诊断上传',
              '只在手动开始采集后记录接口、滚动和 Markdown 数据，每 15 分钟上传到当前电脑。关闭后停止采集和上传。',
              'diagnostics',
            ),
            if (diagnostics) ...[
              _toggle('仅 Wi-Fi', '开启后不使用移动数据上传。', 'wifiOnly'),
              OutlinedButton(
                onPressed: () => action('collecting', (!collecting).toString()),
                child: Text(collecting ? '停止诊断采集' : '开始诊断采集'),
              ),
            ],
          ],
        ),
        SectionTitle('版本与关于'),
        SectionCard(
          children: [
            _entry('应用更新', '${data["currentVersion"]} · $update', 'update'),
            const Text(
              '连接电脑时，聊天、轨迹、渠道、技能和记忆都通过电脑上的 LuckyAgent 读写。渠道的启动和停止在网关页。',
            ),
          ],
        ),
      ],
    );
  }

  Widget _entry(
    String title,
    String subtitle,
    String name, {
    Widget? trailing,
  }) => ListTile(
    contentPadding: EdgeInsets.zero,
    title: Text(title),
    subtitle: Text(subtitle),
    trailing: trailing ?? const Icon(Icons.chevron_right),
    onTap: () => _open(title, name),
  );

  Widget _toggle(String title, String subtitle, String name) => SwitchListTile(
    contentPadding: EdgeInsets.zero,
    title: Text(title),
    subtitle: Text(subtitle),
    value: data[name] == true,
    onChanged: (value) => action(name, value.toString()),
  );

  Widget _button(String title, String name, [String value = '']) => TextButton(
    onPressed: () {
      if (name == 'probe') action(name);
      if (const {'edit', 'add', 'delete', 'probe', 'live'}.contains(name)) {
        _open(name == 'probe' ? '服务响应' : title, name, value);
      } else {
        action(name, value);
      }
    },
    child: Text(title),
  );

  void _open(String title, String name, [String id = '']) {
    final endpoint = (data['endpoints'] as List)
        .cast<Map>()
        .where((e) => e['id'] == id)
        .firstOrNull;
    var draft = switch (name) {
      'session' => data['session'] as String,
      'standalone' => data['model'] as String? ?? '',
      _ => endpoint?['name'] as String? ?? '',
    };
    var bearer = endpoint?['bearer'] != false;
    showDialog<void>(
      context: context,
      builder: (dialog) => ValueListenableBuilder<PreferencesPage>(
        valueListenable: live,
        builder: (context, page, _) {
          final d = page.data;
          final send = page.action;
          void close() => Navigator.pop(dialog);
          void save(String op, String value) {
            send(op, value);
            close();
          }

          Widget field(String label) => TextFormField(
            initialValue: draft,
            onChanged: (v) => draft = v,
            decoration: InputDecoration(labelText: label),
          );
          Widget button(String label, String op, [bool enabled = true]) =>
              OutlinedButton(
                onPressed: enabled ? () => send(op) : null,
                child: Text(label),
              );
          final standalone = d['standalone'] == true;
          final busy = d['busy'] == true;
          final content = <Widget>[];
          String? submit;
          switch (name) {
            case 'add':
            case 'edit':
            case 'delete':
              final current = (d['endpoints'] as List).cast<Map>();
              if (name != 'add' &&
                  (endpoint == null ||
                      !current.any((e) => mapEquals(e, endpoint)) ||
                      (name == 'delete' && current.length < 2))) {
                content.add(const Text('连接已变化，请重新打开。'));
                break;
              }
              if (name == 'delete') {
                content.add(Text('从本机移除“${endpoint!["name"]}”？'));
                submit = '删除';
                break;
              }
              String payload() => jsonEncode({
                'id': id,
                'name': draft.trim(),
                'bearer': bearer,
              });
              content.addAll([
                field('连接名称'),
                StatefulBuilder(
                  builder: (context, refresh) => SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    title: const Text('Bearer'),
                    subtitle: Text(bearer ? 'Authorization' : 'X-API-Key'),
                    value: bearer,
                    onChanged: (v) => refresh(() => bearer = v),
                  ),
                ),
                if (endpoint != null)
                  Text(
                    '${endpoint["host"]} · ${endpoint["keySet"] == true ? "已设置密钥" : "没有密钥"}',
                  ),
                const Text('完整地址、WebSocket 和密钥仅在 Android 中编辑。'),
                OutlinedButton(
                  onPressed: () => save(name, payload()),
                  child: Text(name == 'add' ? '下一步：地址与密钥' : '编辑地址与密钥'),
                ),
                if (name == 'edit')
                  FilledButton(
                    onPressed: () => save('saveEndpoint', payload()),
                    child: const Text('保存'),
                  ),
              ]);
            case 'session':
              content.add(field('会话 ID'));
              submit = '保存';
            case 'standalone':
              content.addAll([
                Wrap(
                  spacing: 6,
                  children: [
                    button('电脑', 'runtime', standalone),
                    button('独立', 'standalone', !standalone),
                  ],
                ),
                Text(
                  d['modelKey'] == true
                      ? '${d["modelHost"]} · 已设置密钥'
                      : '尚未设置模型密钥',
                ),
                field('模型名'),
                const Text('留空使用第一个模型。保存并检查会切换到独立聊天。'),
                OutlinedButton(
                  onPressed: () => save('modelCredentials', draft.trim()),
                  child: const Text('编辑模型地址与密钥'),
                ),
                if (d['modelKey'] == true)
                  FilledButton(
                    onPressed: () => send('saveModel', draft.trim()),
                    child: const Text('保存并检查'),
                  ),
                if (standalone) Text(d['health'] ?? '暂无检查结果'),
              ]);
            case 'live':
            case 'probe':
              content.addAll([
                Text(d['connection']),
                if (d['warning'] != '') StateNotice(d['warning'], error: true),
                Text(standalone ? '当前使用独立模型' : d['health'] ?? '暂无检查结果'),
                if (!standalone) ...[
                  button('检查服务', 'probe'),
                  button('重新连接', 'reconnect'),
                  if (d['hasResponse'] == true) button('在本机查看原文', 'response'),
                ],
              ]);
            case 'notifications':
              content.addAll([
                for (final item in const {
                  'notifyChat': '对话完成',
                  'notifyCron': '定时消息',
                  'notifySubagent': '子代理',
                  'notifyBackground': '后台任务',
                  'notifyProgress': '连进度一起通知',
                }.entries)
                  SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    title: Text(item.value),
                    value: d[item.key] == true,
                    onChanged: (v) => send(item.key, v.toString()),
                  ),
                const Text('进度更新保持静音。定时消息还需开启系统通知和定时渠道。'),
                button('定时通知状态', 'notificationStatus'),
                button('申请通知权限', 'permission'),
              ]);
            case 'appearance':
              Widget slider(
                String key,
                String label, {
                int min = 0,
                int max = 100,
              }) => _SettingSlider(
                key: ValueKey(key),
                label: label,
                value: d[key] ?? min,
                min: min,
                max: max,
                change: (v) => send(key, v.toString()),
              );
              content.addAll([
                const Text('背景和头像只保存在本机。'),
                if (busy) const Text('图片处理中'),
                button('选择背景', 'pickBackground', !busy),
                if (d['background'] == true) ...[
                  button('恢复默认背景', 'clearBackground', !busy),
                  slider('dim', '遮罩', max: 70),
                ],
                button('选择头像', 'pickAvatar', !busy),
                if (d['avatar'] == true) button('恢复默认头像', 'clearAvatar', !busy),
                button('预览背景与头像', 'preview', !busy),
                SectionTitle('阅读字体'),
                Wrap(
                  spacing: 6,
                  children: [
                    for (final item in const {
                      'wenkai': '温润文楷',
                      'serif': '典雅衬线',
                      'sans': '现代无衬线',
                    }.entries)
                      ChoiceChip(
                        label: Text(item.value),
                        selected: d['font'] == item.value,
                        onSelected: (_) => send('font', item.key),
                      ),
                  ],
                ),
                slider('fontPercent', '字号 %', min: 85, max: 135),
                SectionTitle('组件透明度'),
                const Text('0 全透明，100 不透明'),
                for (final item in const {
                  'composer': '输入条',
                  'bubble': '消息气泡',
                  'chrome': '顶栏',
                  'card': '卡片',
                  'drawer': '侧栏',
                  'recap': '回顾',
                }.entries)
                  slider(item.key, item.value),
              ]);
            case 'update':
              content.add(Text('当前版本 ${d["currentVersion"]}'));
              if ((d['notes'] ?? '') != '') content.add(Text(d['notes']));
              switch (d['updatePhase']) {
                case 'Checking':
                  content.add(const Text('检查中'));
                case 'Downloading':
                  content.addAll([
                    Text('下载中 ${d["progress"]}%'),
                    LinearProgressIndicator(
                      value: (d['progress'] as int) / 100,
                    ),
                    button('取消下载', 'cancelDownload'),
                  ]);
                case 'Available':
                  content.addAll([
                    Text('发现新版本 ${d["release"]}'),
                    button('下载 APK', 'download', d['downloadAllowed'] == true),
                    button('查看发布页', 'openRelease'),
                  ]);
                case 'ReadyToInstall':
                  if (d['installBlocked'] == true)
                    content.add(const Text('当前无法安装'));
                  content.add(
                    button('安装', 'install', d['installBlocked'] == false),
                  );
                default:
                  if (d['updatePhase'] == 'Error')
                    content.add(const Text('更新失败，请重试'));
                  if (d['updatePhase'] == 'UpToDate')
                    content.add(const Text('已是最新版本'));
                  content.add(button('检查更新', 'checkUpdate'));
              }
          }
          return AlertDialog(
            insetPadding: const EdgeInsets.symmetric(
              horizontal: 12,
              vertical: 16,
            ),
            title: Text(title),
            scrollable: true,
            content: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: content,
            ),
            actions: [
              TextButton(
                onPressed: close,
                child: Text(
                  const {
                        'add',
                        'edit',
                        'session',
                        'delete',
                        'standalone',
                      }.contains(name)
                      ? '取消'
                      : '完成',
                ),
              ),
              if (submit != null)
                FilledButton(
                  onPressed: () =>
                      save(name, name == 'delete' ? id : draft.trim()),
                  child: Text(submit),
                ),
            ],
          );
        },
      ),
    );
  }
}

class _SettingSlider extends StatefulWidget {
  const _SettingSlider({
    super.key,
    required this.label,
    required this.value,
    required this.min,
    required this.max,
    required this.change,
  });
  final String label;
  final int value, min, max;
  final ValueChanged<int> change;
  @override
  State<_SettingSlider> createState() => _SettingSliderState();
}

class _SettingSliderState extends State<_SettingSlider> {
  int? drag;
  @override
  Widget build(BuildContext context) {
    final value = drag ?? widget.value;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text('${widget.label} $value'),
        Slider(
          min: widget.min.toDouble(),
          max: widget.max.toDouble(),
          value: value.toDouble(),
          onChanged: (v) => setState(() => drag = v.round()),
          onChangeEnd: (v) {
            setState(() => drag = null);
            widget.change(v.round());
          },
        ),
      ],
    );
  }
}
