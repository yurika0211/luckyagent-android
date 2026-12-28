import 'dart:io';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../workspace_ui.dart';
import 'pet_atlas.dart';
import 'pet_pack.dart';
import 'pet_settings.dart';

class PetManager extends StatefulWidget {
  const PetManager({super.key, required this.open, required this.reduceMotion});
  final Future<PetStore> Function() open;
  final bool reduceMotion;

  @override
  State<PetManager> createState() => _PetManagerState();
}

class _PetManagerState extends State<PetManager> {
  late PetStore store;
  PetSettings? settings;
  List<PetInfo> installed = [];
  PetPack? current;
  String? error;
  bool busy = false;

  @override
  void initState() {
    super.initState();
    run(initialize);
  }

  @override
  void dispose() {
    current?.dispose();
    super.dispose();
  }

  Future<void> run(Future<void> Function() operation) async {
    if (busy) return;
    setState(() {
      busy = true;
      error = null;
    });
    try {
      await operation();
    } on FormatException catch (e) {
      error = e.message;
    } on PlatformException catch (e) {
      error = e.code == 'too_large' ? '文件超过 8 MiB' : '无法读取文件，请重新选择';
    } on FileSystemException {
      error = '无法读写角色包，请检查存储空间后重试';
    } catch (_) {
      error = '暂时无法加载角色，请重试';
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> initialize() async {
    store = await widget.open();
    final saved = await store.read();
    installed = await store.repository.list();
    try {
      replace(await store.load(saved.id));
      settings = saved;
    } catch (_) {
      if (saved.id == builtinPet) rethrow;
      replace(await store.load(builtinPet));
      settings = saved.copyWith(id: builtinPet);
      error = '上次的角色无法读取，暂用内置角色';
    }
  }

  void replace(PetPack pack) {
    if (!mounted) {
      pack.dispose();
      return;
    }
    final old = current;
    setState(() => current = pack);
    WidgetsBinding.instance.addPostFrameCallback((_) => old?.dispose());
  }

  Future<void> select(String id) async {
    final next = await store.load(id);
    try {
      settings = await store.save(id: id, enabled: true);
    } catch (_) {
      next.dispose();
      rethrow;
    }
    replace(next);
  }

  Future<void> remove(PetInfo info) async {
    final active = settings!.id == info.id;
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        scrollable: true,
        title: Text('移除「${info.displayName}」？'),
        content: Text(active ? '移除后将切回内置四叶草。' : '可以重新导入原文件来恢复角色。'),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context), child: const Text('取消')),
          FilledButton(
              onPressed: () => Navigator.pop(context, true),
              child: const Text('移除')),
        ],
      ),
    );
    if (ok != true || !mounted) return;
    if (active) {
      settings = await store.save(id: builtinPet);
      replace(await store.load(builtinPet));
    }
    await store.repository.remove(info.id, expectedVersion: info.version);
    installed = await store.repository.list();
  }

  Future<void> importPack() async {
    final bytes = await store.pick();
    if (bytes == null || !mounted) return;
    final candidate = await PetPackLoader().load(bytes);
    var adopted = false;
    try {
      if (!mounted) return;
      final prior = installed.where((p) => p.id == candidate.id).firstOrNull;
      if (prior != null && prior.version >= candidate.version) {
        throw const FormatException('已安装相同或更高版本，原角色未改变');
      }
      final route = MaterialPageRoute<bool>(
          builder: (context) => _InstallPreview(
              pack: candidate,
              previous: prior,
              reduceMotion: widget.reduceMotion));
      final accepted = await Navigator.push(context, route);
      // Keep the image alive until the reverse transition finishes.
      await route.completed;
      if (!mounted || accepted != true) return;
      await store.repository
          .install(candidate, replacingVersion: prior?.version);
      if (settings!.id == candidate.id) {
        replace(candidate);
        adopted = true;
      }
      installed = await store.repository.list();
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(SnackBar(
          content: Text('已安装 ${candidate.displayName}'),
          action: adopted
              ? null
              : SnackBarAction(
                  label: '设为当前角色',
                  onPressed: () {
                    if (mounted) run(() => select(candidate.id));
                  },
                ),
        ));
      }
    } finally {
      if (!adopted) candidate.dispose();
    }
  }

  Widget row(String id, String name, [PetInfo? info]) {
    final selected = settings!.id == id;
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      ListTile(
        contentPadding: EdgeInsets.zero,
        leading: info == null
            ? const Icon(Icons.filter_vintage_outlined, size: 40)
            : Image.memory(info.icon,
                width: 40,
                height: 40,
                errorBuilder: (_, __, ___) =>
                    const Icon(Icons.broken_image_outlined)),
        title: Text(name),
        subtitle: Text(info == null ? '内置' : '$id · v${info.version}'),
        trailing: selected
            ? Icon(Icons.check_circle,
                color: Theme.of(context).colorScheme.primary)
            : null,
        selected: selected,
        onTap: busy || selected ? null : () => run(() => select(id)),
      ),
      Wrap(alignment: WrapAlignment.end, spacing: 8, children: [
        if (info != null)
          TextButton(
              onPressed: busy ? null : () => run(() => remove(info)),
              child: const Text('移除')),
        if (!selected)
          FilledButton.tonal(
              onPressed: busy ? null : () => run(() => select(id)),
              child: const Text('设为当前角色')),
      ]),
    ]);
  }

  @override
  Widget build(BuildContext context) {
    final prefs = settings;
    return Scaffold(
      appBar: AppBar(title: const Text('桌宠管理')),
      body: SafeArea(
          child: ListView(padding: const EdgeInsets.all(16), children: [
        if (busy) const LinearProgressIndicator(),
        if (error != null) StateNotice(error!, error: true),
        if (prefs == null && !busy)
          TextButton(onPressed: () => run(initialize), child: const Text('重试')),
        if (prefs != null) ...[
          SectionCard(children: [
            SwitchListTile(
              contentPadding: EdgeInsets.zero,
              title: const Text('显示桌宠'),
              subtitle: const Text('仅在应用内的聊天和任务列表显示'),
              value: prefs.enabled,
              onChanged: busy
                  ? null
                  : (v) => run(() async {
                        settings = await store.save(enabled: v);
                      }),
            ),
            if (current != null) ...[
              Center(
                  child: PetSprite(
                      pack: current!,
                      action: 'idle',
                      size: prefs.size,
                      preview: true,
                      reduceMotion: widget.reduceMotion)),
              Center(child: Text(current!.displayName)),
            ],
            Wrap(alignment: WrapAlignment.center, spacing: 8, children: [
              for (final size in [72.0, 84.0, 96.0])
                ChoiceChip(
                    label: Text({72: '小', 84: '中', 96: '大'}[size]!),
                    selected: prefs.size == size,
                    onSelected: busy
                        ? null
                        : (_) => run(() async {
                              settings = await store.save(size: size);
                            })),
              TextButton(
                  onPressed: busy
                      ? null
                      : () => run(() async {
                            settings = await store.save(
                                position: defaultPosition, size: 84);
                          }),
                  child: const Text('复位')),
            ]),
          ]),
          const SectionTitle('我的角色'),
          FilledButton.icon(
              icon: const Icon(Icons.file_open_outlined),
              onPressed: busy ? null : () => run(importPack),
              label: const Text('导入文件')),
          const StateNotice('选择 .luckypet 文件（最多 8 MiB），验证后可预览和安装。'),
          SectionCard(children: [
            row(builtinPet, '四叶草'),
            for (final pack in installed) ...[
              const Divider(),
              row(pack.id, pack.displayName, pack),
            ],
          ]),
        ]
      ])),
    );
  }
}

class _InstallPreview extends StatefulWidget {
  const _InstallPreview(
      {required this.pack, required this.previous, required this.reduceMotion});
  final PetPack pack;
  final PetInfo? previous;
  final bool reduceMotion;
  @override
  State<_InstallPreview> createState() => _InstallPreviewState();
}

class _InstallPreviewState extends State<_InstallPreview> {
  String action = 'idle';
  int direction = 0;
  int play = 0;

  @override
  Widget build(BuildContext context) {
    final pack = widget.pack;
    final previous = widget.previous;
    return Scaffold(
      appBar: AppBar(title: const Text('预览角色')),
      body: SafeArea(
          child: ListView(padding: const EdgeInsets.all(16), children: [
        SectionCard(children: [
          Center(
              child: PetSprite(
                  key: ValueKey(play),
                  pack: pack,
                  size: 112,
                  action: action,
                  direction: direction,
                  preview: true,
                  reduceMotion: widget.reduceMotion)),
          Center(
              child: Text(pack.displayName,
                  style: Theme.of(context).textTheme.titleLarge)),
          Center(child: Text('${pack.id} · v${pack.version}')),
          const SizedBox(height: 12),
          Wrap(
              spacing: 6,
              runSpacing: 4,
              alignment: WrapAlignment.center,
              children: [
                for (final item in {
                  'idle': '空闲',
                  'running': '执行',
                  'review': '检查',
                  'waiting': '等待',
                  'jumping': '完成',
                  'failed': '失败',
                  'waving': '挥手',
                  'running-left': '向左',
                  'running-right': '向右',
                  if (pack.look.isNotEmpty) 'look': '朝向',
                  if (pack.neutral != null) 'neutral': '静止',
                }.entries)
                  ChoiceChip(
                      label: Text(item.value),
                      selected: action == item.key,
                      onSelected: (_) => setState(() {
                            action = item.key;
                            play++;
                          })),
              ]),
          if (action == 'look' && pack.look.length > 1)
            Slider(
                value: direction.toDouble(),
                max: (pack.look.length - 1).toDouble(),
                divisions: pack.look.length - 1,
                onChanged: (v) => setState(() => direction = v.round())),
          Text('来源  ${pack.source}'),
          Text('授权  ${pack.license}'),
        ]),
        if (previous != null)
          StateNotice(
              '已安装「${previous.displayName}」v${previous.version}，确认后将替换同 ID 的角色。'),
        FilledButton(
            onPressed: () => Navigator.pop(context, true),
            child: Text(previous == null ? '安装' : '确认更新到 v${pack.version}')),
      ])),
    );
  }
}
