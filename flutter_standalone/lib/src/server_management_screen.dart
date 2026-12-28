import 'dart:async';
import 'dart:convert';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:task_detail/config_editor.dart';
import 'package:task_detail/management_page.dart';

import 'gateway.dart';
import 'management_screen.dart';
import 'models.dart';
import 'reading_screen.dart';
import 'runtime_config.dart';

class RuntimeConfigScreen extends ManagementScreen {
  const RuntimeConfigScreen({super.key, required super.workspace});

  @override
  State<RuntimeConfigScreen> createState() => _RuntimeConfigScreenState();
}

class _RuntimeConfigScreenState extends ManagementState<RuntimeConfigScreen> {
  RuntimeConfig? config;
  String report = '';
  String? error;
  int revision = 0;

  @override
  void initState() {
    super.initState();
    unawaited(_act('refresh'));
  }

  @override
  void clearData() {
    config = null;
    report = '';
    error = null;
  }

  @override
  void onReadCancelled() => report = '已取消读取';

  Future<void> _act(String action, [String payload = '']) async {
    if (!current || busy || action == 'dirty') return;
    final gateway = owner.gateway;
    final snapshot = config;
    if (action == 'inspect') {
      if (snapshot?.fields[payload]?.secret != false) return;
      await Navigator.of(context).push<void>(MaterialPageRoute(
          builder: (_) => scopedDetail(ReadingScreen(
                title: payload,
                load: () async => [
                  ReadingSection(
                      '当前值',
                      const JsonEncoder.withIndent('  ')
                          .convert(snapshot!.fieldValue(payload))),
                ],
              ))));
      return;
    }
    final call = begin(reading: action == 'refresh');
    setState(() {
      error = null;
      report = '';
    });
    try {
      switch (action) {
        case 'reload' || 'refresh':
          if (action == 'reload') {
            await gateway.reloadConfig(call: call);
            if (!owns(call)) return;
          }
          final next = await gateway.runtimeConfig(call: call);
          if (!owns(call)) return;
          config = next;
          revision++;
        case 'preview' || 'save' when snapshot != null:
          final preview = action == 'preview';
          final result = await gateway.changeRuntimeConfig(
              snapshot.patch(object(jsonDecode(payload)), preview: preview),
              call: call);
          if (!owns(call)) return;
          if (preview) {
            if (result['dry_run'] != true) {
              throw const GatewayException('电脑未确认校验预览');
            }
          } else {
            if (result['persisted'] != true) {
              throw const GatewayException('电脑未确认已保存配置');
            }
            config = snapshot.updated(
                object(result['config']), requiredString(result, 'version'));
            revision++;
          }
          final restart = result['restart_required'];
          report = restart is List && restart.isNotEmpty
              ? '需要重启后生效 ${restart.whereType<String>().join('、')}'
              : (preview ? '校验通过' : '已保存');
      }
    } on Exception catch (failure) {
      if (owns(call)) error = displayError(failure);
    } finally {
      finish(call);
    }
  }

  @override
  Widget buildPage(BuildContext context) {
    final snapshot = config;
    return Scaffold(
      appBar: AppBar(title: const Text('服务器配置'), actions: [
        if (cancelButton case final button?) button,
      ]),
      body: Column(children: [
        if (error case final String message) ListTile(title: Text(message)),
        if (report.isNotEmpty) ListTile(title: Text(report)),
        if (snapshot != null && snapshot.version == null)
          const ListTile(title: Text('电脑未返回配置版本')),
        Expanded(
          child: ConfigEditor(
              data: {
                'rows': snapshot?.fields.values
                        .map((field) => field.editorRow)
                        .toList() ??
                    const <Json>[],
                'revision': revision,
                'ready': current && snapshot?.version != null,
                'loading': busy,
                'failed': false,
                'report': '',
              },
              action: (action, [String payload = '']) =>
                  unawaited(_act(action, payload))),
        ),
      ]),
    );
  }
}

class PluginsScreen extends ManagementScreen {
  const PluginsScreen({super.key, required super.workspace});

  @override
  State<PluginsScreen> createState() => _PluginsScreenState();
}

class _PluginsScreenState extends ManagementState<PluginsScreen> {
  List<Json> plugins = const [];
  bool loaded = false;
  String error = '';
  String summary = '';

  @override
  void initState() {
    super.initState();
    unawaited(_act('refresh'));
  }

  @override
  void clearData() {
    plugins = const [];
    error = summary = '';
    loaded = false;
  }

  @override
  void onReadCancelled() => summary = '已取消读取';

  Json _row(Json plugin) {
    final name = requiredString(plugin, 'name');
    final enabled = plugin['enabled'] == true;
    final version = text(plugin['version']);
    return {
      'id': name,
      'title': name,
      'subtitle': text(plugin['description']) ?? '',
      'group': '',
      'status': enabled ? '已启用' : '已停用',
      'created': text(plugin['installed_at']) ?? '',
      'target': Gateway.pluginState(plugin),
      'details': [
        if (version != null) '版本 $version',
        plugin['trusted'] == true ? '已授予执行信任' : '未授予执行信任',
        if (text(plugin['error']) case final String error) error,
      ],
      'actions': [
        enabled ? 'disable' : 'enable',
        'update',
        'remove',
        'metadata'
      ],
    };
  }

  Future<void> _act(String action, [String payload = '']) async {
    if (!current || busy) return;
    final gateway = owner.gateway;
    if (action == 'metadata' || action == 'pageDiagnostic') {
      final fields =
          plugins.where((item) => item['name'] == payload).firstOrNull;
      final detail = action == 'metadata'
          ? const JsonEncoder.withIndent('  ').convert(fields ?? const {})
          : error;
      await Navigator.of(context).push<void>(MaterialPageRoute(
          builder: (_) => scopedDetail(ReadingScreen(
                title: action == 'metadata' ? '安装详情' : '异常详情',
                load: () async => [ReadingSection('插件', detail)],
              ))));
      return;
    }
    final call = begin(reading: action == 'refresh');
    setState(() {
      summary = '';
      error = '';
    });
    try {
      var restart = false;
      if (action != 'refresh') {
        final Json value = switch (action) {
          'install' || 'update' => object(jsonDecode(payload)),
          _ => {'id': payload},
        };
        if (action != 'install') {
          final name = requiredString(value, 'id');
          final target =
              plugins.where((item) => item['name'] == name).firstOrNull;
          if (target == null) {
            throw const GatewayException('插件状态已变化，请先刷新');
          }
          final expected = Gateway.pluginState(target);
          if (action == 'update' && value['target'] != expected) {
            throw const GatewayException('插件状态已变化，请先刷新');
          }
          await gateway.verifyPluginState(name, expected, call: call);
          if (!owns(call)) return;
        }
        final result = await gateway.changePlugin(action, value, call: call);
        if (!owns(call)) return;
        restart = result['runtime_restart_required'] == true;
      }
      final result = await gateway.plugins(call: call);
      if (!owns(call)) return;
      plugins = objects(result['plugins'])
          .where((row) => text(row['name']) != null)
          .toList(growable: false);
      loaded = true;
      summary = restart ? '配置已写入，重启服务后生效' : '';
    } on Exception catch (failure) {
      if (owns(call)) error = displayError(failure);
    } finally {
      finish(call);
    }
  }

  @override
  Widget buildPage(BuildContext context) => Scaffold(
        appBar: AppBar(title: const Text('插件'), actions: [
          if (cancelButton case final button?) button,
          if (!busy)
            IconButton(
              tooltip: '刷新',
              onPressed: () => unawaited(_act('refresh')),
              icon: const Icon(Icons.refresh),
            ),
        ]),
        body: ManagementPage(
            data: {
              'kind': 'Plugins',
              'rows': plugins.map(_row).toList(),
              'loading': busy,
              'error': error,
              'summary': summary,
              if (loaded) 'primary': 'install',
            },
            action: (action, [String payload = '']) =>
                unawaited(_act(action, payload))),
      );
}
