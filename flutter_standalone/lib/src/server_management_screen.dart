import 'dart:async';
import 'dart:convert';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:task_detail/config_editor.dart';
import 'package:task_detail/management_page.dart';

import 'client.dart';
import 'gateway.dart';
import 'models.dart';
import 'reading_screen.dart';
import 'runtime_config.dart';

class RuntimeConfigScreen extends StatefulWidget {
  const RuntimeConfigScreen({super.key, required this.workspace});

  final Workspace workspace;

  @override
  State<RuntimeConfigScreen> createState() => _RuntimeConfigScreenState();
}

class _RuntimeConfigScreenState extends State<RuntimeConfigScreen> {
  RuntimeConfig? config;
  String report = '';
  String? error;
  int revision = 0;
  bool busy = false;

  @override
  void initState() {
    super.initState();
    unawaited(_act('refresh'));
  }

  bool get _current => mounted && widget.workspace.active;

  Future<void> _act(String action, [String payload = '']) async {
    if (!_current || busy || action == 'dirty') return;
    final gateway = widget.workspace.gateway;
    final snapshot = config;
    if (action == 'inspect') {
      if (snapshot?.fields[payload]?.secret != false) return;
      await Navigator.of(context).push<void>(MaterialPageRoute(
          builder: (_) => ReadingScreen(
                title: payload,
                load: () async => [
                  ReadingSection(
                      '当前值',
                      const JsonEncoder.withIndent('  ')
                          .convert(snapshot!.fieldValue(payload))),
                ],
              )));
      return;
    }
    setState(() {
      busy = true;
      error = null;
      report = '';
    });
    try {
      switch (action) {
        case 'reload' || 'refresh':
          if (action == 'reload') await gateway.reloadConfig();
          final next = await gateway.runtimeConfig();
          if (!_current) return;
          config = next;
          revision++;
        case 'preview' || 'save' when snapshot != null:
          final preview = action == 'preview';
          final result = await gateway.changeRuntimeConfig(
              snapshot.patch(object(jsonDecode(payload)), preview: preview));
          if (!_current) return;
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
      if (_current) error = displayError(failure);
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final snapshot = config;
    return Scaffold(
      appBar: AppBar(title: const Text('服务器配置')),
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
                'ready': _current && snapshot?.version != null,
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

class PluginsScreen extends StatefulWidget {
  const PluginsScreen({super.key, required this.workspace});

  final Workspace workspace;

  @override
  State<PluginsScreen> createState() => _PluginsScreenState();
}

class _PluginsScreenState extends State<PluginsScreen> {
  List<Json> plugins = const [];
  bool busy = false;
  bool loaded = false;
  String error = '';
  String summary = '';

  @override
  void initState() {
    super.initState();
    unawaited(_act('refresh'));
  }

  bool get _current => mounted && widget.workspace.active;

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
    if (!_current || busy) return;
    final gateway = widget.workspace.gateway;
    if (action == 'metadata' || action == 'pageDiagnostic') {
      final fields =
          plugins.where((item) => item['name'] == payload).firstOrNull;
      final detail = action == 'metadata'
          ? const JsonEncoder.withIndent('  ').convert(fields ?? const {})
          : error;
      await Navigator.of(context).push<void>(MaterialPageRoute(
          builder: (_) => ReadingScreen(
                title: action == 'metadata' ? '安装详情' : '异常详情',
                load: () async => [ReadingSection('插件', detail)],
              )));
      return;
    }
    setState(() {
      busy = true;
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
          await gateway.verifyPluginState(name, expected);
          if (!_current) return;
        }
        final result = await gateway.changePlugin(action, value);
        restart = result['runtime_restart_required'] == true;
      }
      final result = await gateway.plugins();
      if (!_current) return;
      plugins = objects(result['plugins'])
          .where((row) => text(row['name']) != null)
          .toList(growable: false);
      loaded = true;
      summary = restart ? '配置已写入，重启服务后生效' : '';
    } on Exception catch (failure) {
      if (_current) error = displayError(failure);
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: const Text('插件')),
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
