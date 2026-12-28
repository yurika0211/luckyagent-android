import 'conversation.dart';
import 'models.dart';
import 'storage.dart';

/// Project only this conversation's current activity into the pet renderer.
/// Failed sends remain in the outbox for inspection but are no longer work.
Json petActivity(Conversation conversation, int revision) {
  final connected = conversation.link == LinkState.online;
  final approvals = connected ? conversation.approvals.length : 0;
  var phase = 'offline';
  String? task;
  String? event;
  if (connected) {
    final pending = conversation.pending;
    final active = pending.where((item) => item.inFlight).firstOrNull;
    final queued =
        pending.where((item) => item.state == SendState.queued).firstOrNull;
    final runs = conversation.activity;
    final running = runs.where((row) => row['state'] == 'running');
    final local = active == null
        ? null
        : runs.where((row) => row['run_id'] == active.targetRun).firstOrNull;
    final result = conversation.liveResult;
    if (active?.state == SendState.dispatched && local?['state'] != 'queued') {
      task = active!.targetRun;
      phase = 'running';
    } else if (running.isNotEmpty) {
      task = text(running.first['run_id']);
      phase = 'running';
    } else if (runs.isNotEmpty || active != null || queued != null) {
      task = active?.targetRun ??
          text(runs.firstOrNull?['run_id']) ??
          queued?.targetRun;
      phase = 'waiting';
    } else if (result != null) {
      task = result.runId;
      event = result.eventId;
      phase = result.failed ? 'failed' : 'done';
    } else {
      phase = 'idle';
    }
    if (approvals > 0) phase = 'waiting';
  }
  return {
    'version': revision,
    'connectionKey': conversation.computerId,
    'sessionId': conversation.sessionId,
    'connected': connected,
    'phase': phase,
    'activeTaskId': task ?? '',
    'eventId': event ?? '',
    'pendingApprovalCount': approvals,
    'visible': true,
  };
}
