import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/main.dart';
import 'package:luckyagent_standalone/src/client.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/storage.dart';

class _EmptyComputers implements ComputerStore {
  @override
  Future<({List<Computer> computers, String? activeId})> read() async =>
      (computers: const <Computer>[], activeId: null);

  @override
  Future<void> write(List<Computer> computers, String? activeId) async {}
}

void main() {
  testWidgets('cold start opens the Dart pairing screen', (tester) async {
    await tester.pumpWidget(StandaloneApp(
      client: Client(_EmptyComputers(), const FileConversationStore()),
    ));
    await tester.pump();
    expect(find.text('连接电脑'), findsOneWidget);
    expect(find.text('电脑地址'), findsOneWidget);
    expect(find.text('连接密钥'), findsOneWidget);
  });
}
