// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'workspace_ui.dart';

class PreferencesPage extends StatelessWidget {
  const PreferencesPage({super.key, required this.data, required this.action});

  final Map data;
  final PageAction action;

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
    onTap: () => action(name),
  );

  Widget _toggle(String title, String subtitle, String name) => SwitchListTile(
    contentPadding: EdgeInsets.zero,
    title: Text(title),
    subtitle: Text(subtitle),
    value: data[name] == true,
    onChanged: (value) => action(name, value.toString()),
  );

  Widget _button(String title, String name, [String value = '']) =>
      TextButton(onPressed: () => action(name, value), child: Text(title));
}
