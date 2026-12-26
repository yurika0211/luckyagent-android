import 'package:flutter/foundation.dart';

/// Consumes the host's monotonically versioned snapshots for one FlutterEngine.
/// No task actions or connection requests originate here.
class PetController extends ChangeNotifier {
  int _version = -1;
  String _connection = '';
  String _session = '';
  String _task = '';
  String _phase = 'offline';
  bool _visible = false;
  int _feedbackVersion = 0;
  final _seen = <(String, String, String, String)>{};

  (String, String, String) get scope => (_connection, _session, _task);
  String get taskId => _task;
  bool get visible => _visible;
  String get phase => _phase;

  /// A new value starts one terminal animation for an already mounted pet.
  int get feedbackVersion => _feedbackVersion;

  String get label => switch (_phase) {
        'waiting' => '等待处理',
        'running' => '执行中',
        'review' => '检查中',
        'done' => '已完成',
        'failed' => '执行失败',
        'idle' => '空闲',
        _ => '已离线',
      };

  String get action => switch (_phase) {
        'offline' => 'neutral',
        'waiting' || 'running' || 'review' => _phase,
        _ => 'idle',
      };

  void update(Map pet) {
    final version = pet['version'];
    if (version is! int || version <= _version) return;
    _version = version;
    final previous = (scope, _phase, _visible);
    final wasActive =
        _phase == 'running' || _phase == 'waiting' || _phase == 'review';
    String field(String key) => pet[key] is String ? pet[key] as String : '';
    _connection = field('connectionKey');
    _session = field('sessionId');
    _visible = pet['visible'] == true;
    final phase = field('phase');
    final pending = pet['pendingApprovalCount'];
    if (pet['connected'] != true || phase == 'offline') {
      _phase = 'offline';
      _task = '';
    } else {
      _task = field('activeTaskId');
      _phase = pending is int && pending > 0
          ? 'waiting'
          : switch (phase) {
              'running' || 'waiting' || 'review' || 'done' || 'failed' => phase,
              _ => 'idle',
            };
    }
    final changed = (scope, _phase, _visible) != previous;
    if (changed) _feedbackVersion = 0;
    if (_phase == 'done' || _phase == 'failed') {
      final event = field('eventId');
      // Remember history even when hidden. Reopening, switching sessions or
      // reconnecting on a terminal snapshot must not celebrate an old result.
      if (_task.isNotEmpty &&
          event.isNotEmpty &&
          _seen.add((_connection, _session, _task, event))) {
        if (_seen.length > 128) _seen.remove(_seen.first);
        if (wasActive && previous.$1 == scope && previous.$3 && _visible) {
          _feedbackVersion = version;
        }
      }
    }
    if (changed) notifyListeners();
  }
}
