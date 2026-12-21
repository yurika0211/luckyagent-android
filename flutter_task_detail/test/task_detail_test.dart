import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/main.dart';

Map<String, Object> snapshot(int version) => {
      'version': version,
      'id': 'task-123',
      'title': '任务 $version',
      'mode': '普通',
      'source': '聊天',
      'role': '',
      'status': '已完成',
      'action': '查看执行结果',
      'running': 0,
      'done': 1,
      'failed': 0,
      'progress': 1.0,
      'canOpen': true,
      'input': '输入内容',
      'result': '较长的结果' * 200,
      'error': '',
      'events': [
        {'title': '执行完成', 'body': '最后一条事件', 'time': '19:04'}
      ]
    };

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  final messenger =
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
  final calls = <(String, Object?)>[];
  setUp(() {
    calls.clear();
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add((call.method, call.arguments));
      return null;
    });
  });
  Future<void> push(Object data) async {
    await messenger.handlePlatformMessage(channel.name,
        channel.codec.encodeMethodCall(MethodCall('snapshot', data)), null);
  }

  testWidgets('窄屏显示完整结果和时间线，只回报实际显示的版本', (tester) async {
    await tester.binding.setSurfaceSize(const Size(280, 500));
    addTearDown(() => tester.binding.setSurfaceSize(null));
    await tester.pumpWidget(const TaskDetailHost());
    expect(calls, [('ready', null)]);
    await push(snapshot(1));
    expect(calls, hasLength(1));
    await tester.pump();
    expect(calls.last, ('rendered', 1));
    await push(snapshot(2));
    await push(snapshot(3));
    await push(snapshot(2));
    await tester.pump();
    expect(calls, [('ready', null), ('rendered', 1), ('rendered', 3)]);
    expect(find.text('任务 3'), findsOneWidget);
    await tester.tap(find.text('打开结果'));
    expect(calls.last, ('openResult', 3));
    await tester.scrollUntilVisible(find.text('最后一条事件'), 320);
    await tester.pumpAndSettle();
    expect(find.text('最后一条事件').hitTestable(), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets('页面动作只回报最新已渲染快照', (tester) async {
    await tester.pumpWidget(const TaskDetailHost());
    await push({'version': 7, 'page': 'trajectory', 'session': ''});
    await tester.pumpAndSettle();
    await push(snapshot(6));
    await tester.tap(find.text('返回聊天'));
    expect(calls.last.$1, 'action');
    expect(calls.last.$2, {'version': 7, 'name': 'chat', 'value': ''});
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets('轮询后确认隐藏使用原始记录和最新版本，系统返回只关闭弹窗', (tester) async {
    await tester.pumpWidget(const TaskDetailHost());
    const page = {
      'page': 'trajectory',
      'session': 'alpha',
      'records': [
        {'key': 'record1', 'name': 'read', 'ok': true, 'args': 'memo'},
      ],
    };
    await push({...page, 'version': 1});
    await tester.pumpAndSettle();
    await tester.tap(find.text('隐藏'));
    await tester.pumpAndSettle();
    expect(calls.last, ('overlay', true));
    await messenger.handlePlatformMessage(channel.name,
        channel.codec.encodeMethodCall(const MethodCall('back')), null);
    await tester.pumpAndSettle();
    expect(find.text('确认隐藏'), findsNothing);
    expect(calls.last, ('overlay', false));
    await tester.tap(find.text('隐藏'));
    await tester.pumpAndSettle();
    await push({...page, 'version': 2, 'error': '刷新失败'});
    await tester.pumpAndSettle();
    await tester.tap(find.text('确认隐藏'));
    await tester.pumpAndSettle();
    expect(calls.last.$2, {'version': 2, 'name': 'hide', 'value': 'record1'});
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets('无关联会话时不允许打开，解析失败后仅回退一次', (tester) async {
    await tester.pumpWidget(const TaskDetailHost());
    await push(snapshot(1)..['canOpen'] = false);
    await tester.pump();
    expect(find.text('打开结果'), findsNothing);
    expect(find.text('还没有关联的对话'), findsOneWidget);
    await push(snapshot(2)..['events'] = [{}]);
    await push(snapshot(3));
    await tester.pump();
    expect(calls, [('ready', null), ('rendered', 1), ('fallback', null)]);
    await tester.pumpWidget(const SizedBox());
  });
}
