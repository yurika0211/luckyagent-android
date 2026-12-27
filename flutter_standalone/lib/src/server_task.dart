import 'models.dart';

class ServerTask {
  ServerTask.fromJson(Json data)
      : id = requiredString(data, 'id'),
        title = text(data['description']) ?? requiredString(data, 'id'),
        status = text(data['status']) ?? '',
        mode = text(data['mode']) ?? '',
        role = text(data['role']) ?? '',
        source = text(data['source']) ?? '',
        input = text(data['input']) ?? '',
        executionSession = text(data['execution_session_id']),
        parentSession =
            text(data['parent_session_id']) ?? text(data['session_id']);

  final String id, title, status, mode, role, source, input;
  final String? executionSession, parentSession;

  bool get live => status == 'pending' || status == 'running';

  bool get canCancel => live || status == 'blocked' || status == 'partial';

  String get statusLabel => switch (status) {
        'pending' => '等待执行',
        'running' => '运行中',
        'completed' => '已完成',
        'partial' => '部分完成',
        'failed' => '失败',
        'blocked' => '已阻塞',
        'cancelled' => '已取消',
        'timeout' => '已超时',
        _ => status.isEmpty ? '状态未知' : status,
      };
}

class ServerTaskTree {
  ServerTaskTree.fromJson(Json data)
      : task = ServerTask.fromJson(object(data['task'])),
        children =
            objects(data['children']).map(ServerTaskTree.fromJson).toList(),
        observation = switch (data['observation']) {
          final Json fields => fields,
          _ => const <String, Object?>{},
        },
        result = text(data['result']) ?? '';

  final ServerTask task;
  final List<ServerTaskTree> children;
  final Json observation;
  final String result;

  double get progress => switch (observation['progress']) {
        final num percent when percent.isFinite =>
          percent.clamp(0, 1).toDouble(),
        _ => 0,
      };

  int count(String key) => switch (observation[key]) {
        final int count when count >= 0 => count,
        _ => 0,
      };
}

class ServerTaskDetails {
  ServerTaskDetails(
      {required String id, required this.rawTree, required this.rawEvents})
      : tree = ServerTaskTree.fromJson(rawTree),
        events = objects(rawEvents['events']) {
    if (tree.task.id != id ||
        (rawEvents['task_id'] != null && rawEvents['task_id'] != id)) {
      throw const GatewayException('电脑返回的任务和请求不一致');
    }
  }

  final ServerTaskTree tree;
  final List<Json> events;
  final Json rawTree, rawEvents;
}
