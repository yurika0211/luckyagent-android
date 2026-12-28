// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'client.dart';
import 'legacy_recovery.dart';
import 'models.dart';
import 'reading_screen.dart';

class LegacyRecoveryScreen extends StatelessWidget {
  const LegacyRecoveryScreen({
    super.key,
    required this.recovery,
    required this.client,
  });

  final LegacyRecovery recovery;
  final Client client;

  Future<void> _restore(BuildContext context) async {
    final snapshot = await recovery.preview();
    if (!context.mounted || snapshot == null) return;
    final scopeCount = snapshot.computers.length;
    final draftCount = snapshot.unassigned.length +
        snapshot.localDrafts.length +
        snapshot.scopes.fold<int>(
            0, (count, scope) => count + objects(scope['drafts']).length);
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('恢复旧版数据'),
        content: Text('可恢复 $scopeCount 个配对、$draftCount 份草稿和 '
            '${snapshot.local.length} 个本地会话。旧版记录会在本机保留。'),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('取消'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, true),
            child: const Text('恢复'),
          ),
        ],
      ),
    );
    if (context.mounted &&
        confirmed == true &&
        await recovery.restore(snapshot, client) &&
        context.mounted) {
      ScaffoldMessenger.of(context)
          .showSnackBar(const SnackBar(content: Text('旧版数据已恢复')));
    }
  }

  Future<void> _remove(BuildContext context) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('移除恢复档案'),
        content: const Text('移除本机的恢复档案。已恢复的配对和认领的草稿继续可用。'),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context, false),
              child: const Text('取消')),
          FilledButton(
              onPressed: () => Navigator.pop(context, true),
              child: const Text('移除')),
        ],
      ),
    );
    if (confirmed == true) await recovery.removeArchive();
  }

  void _readSession(BuildContext context, Json session) {
    final title = text(session['title']) ?? text(session['id']) ?? '旧版会话';
    Navigator.of(context).push<void>(MaterialPageRoute(
      builder: (_) => ReadingScreen(
        title: title,
        load: () async => [
          if (text(session['summary']) case final String summary)
            ReadingSection('旧版会话摘要', summary),
          for (final message in objects(session['messages']))
            ReadingSection(
              [
                switch (message['role']) {
                  'user' => '用户',
                  'assistant' => '助手',
                  'tool' => '工具',
                  _ => '消息',
                },
                if (message['preview'] == true) '缓存预览',
                if (message['kind'] == 'search') '搜索记录',
              ].join(' · '),
              text(message['content']) ?? '',
            ),
        ],
      ),
    ));
  }

  void _readOutbox(BuildContext context, List<Json> rows) {
    Navigator.of(context).push<void>(MaterialPageRoute(
      builder: (_) => ReadingScreen(
        title: '旧版待发档案',
        load: () async => [
          for (final row in rows)
            ReadingSection(
              [
                text(row['session']) ?? '',
                text(row['status']) ?? '',
                text(row['id']) ?? '',
              ].join(' · '),
              [
                if (text(row['message']) case final String message) message,
                if (text(row['request']) case final String request)
                  '原请求 $request',
                for (final file in objects(row['attachments']))
                  if (text(file['file_name']) case final String label) label,
              ].join('\n'),
            ),
        ],
      ),
    ));
  }

  void _readDraft(BuildContext context, Json draft) {
    Navigator.of(context).push<void>(MaterialPageRoute(
      builder: (_) => ReadingScreen(
        title: text(draft['session']) ?? '旧版草稿',
        load: () async => [
          if (text(draft['text']) case final String body)
            ReadingSection('草稿', body),
          if (text(draft['quote']) case final String quote)
            ReadingSection('旧版引用', quote),
          for (final media in objects(draft['media']))
            if (text(media['fileName']) case final String file)
              ReadingSection('旧版附件', file),
        ],
      ),
    ));
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: const Text('旧版数据')),
        body: SafeArea(
          child: ListenableBuilder(
            listenable: recovery,
            builder: (context, _) => ListView(
              padding: const EdgeInsets.all(16),
              children: [
                if (recovery.error case final String error)
                  ListTile(title: Text(error)),
                if (recovery.working) const LinearProgressIndicator(),
                if (recovery.detected)
                  FilledButton(
                    onPressed:
                        recovery.working ? null : () => _restore(context),
                    child:
                        Text(recovery.archive == null ? '预览并恢复' : '重新读取旧版数据'),
                  ),
                for (final scope in recovery.scopes)
                  ExpansionTile(
                    title: Text(text(scope['name']) ??
                        text(scope['address']) ??
                        '旧版电脑'),
                    subtitle:
                        scope['computer'] == null ? const Text('配对待确认') : null,
                    children: [
                      for (final session in objects(scope['sessions']))
                        ListTile(
                          title: Text(text(session['title']) ??
                              text(session['id']) ??
                              '旧版会话'),
                          subtitle: const Text('缓存历史'),
                          onTap: () => _readSession(context, session),
                        ),
                      for (final draft in objects(scope['drafts']))
                        ListTile(
                          leading: const Icon(Icons.edit_note),
                          title: Text(text(draft['session']) ?? '旧版草稿'),
                          onTap: () => _readDraft(context, draft),
                        ),
                      if (objects(scope['outbox']).isNotEmpty)
                        ListTile(
                          title: const Text('查看旧版待发档案'),
                          onTap: () =>
                              _readOutbox(context, objects(scope['outbox'])),
                        ),
                    ],
                  ),
                for (final session in recovery.local)
                  ListTile(
                    leading: const Icon(Icons.forum_outlined),
                    title: Text(text(session['title']) ??
                        text(session['id']) ??
                        '旧版本地会话'),
                    subtitle: const Text('手机本地历史'),
                    onTap: () => _readSession(context, session),
                  ),
                if (recovery.localDrafts.isNotEmpty)
                  ExpansionTile(
                    title: const Text('手机独立模型草稿'),
                    subtitle: const Text('仅供在本机查看'),
                    children: [
                      for (final draft in recovery.localDrafts)
                        ListTile(
                          title: Text(text(draft['session']) ?? '旧版草稿'),
                          onTap: () => _readDraft(context, draft),
                        ),
                    ],
                  ),
                if (recovery.unassigned.isNotEmpty)
                  ExpansionTile(
                    title: const Text('待认领草稿'),
                    children: [
                      for (final draft in recovery.unassigned)
                        ListTile(
                          title: Text(text(draft['session']) ?? '旧版草稿'),
                          onTap: () => _readDraft(context, draft),
                        ),
                    ],
                  ),
                if (recovery.archive != null)
                  TextButton(
                    onPressed: recovery.working ? null : () => _remove(context),
                    child: const Text('移除恢复档案'),
                  ),
              ],
            ),
          ),
        ),
      );
}
