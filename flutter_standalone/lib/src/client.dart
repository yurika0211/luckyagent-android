import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:uuid/uuid.dart';

import 'conversation.dart';
import 'gateway.dart';
import 'models.dart';
import 'storage.dart';

class Client extends ChangeNotifier {
  Client(this.computersStore, this.conversationsStore);

  final ComputerStore computersStore;
  final ConversationStore conversationsStore;
  final _workspaces = <String, Workspace>{};
  Future<void> _selection = Future.value();
  Gateway? _verification;
  int _generation = 0;
  bool _disposed = false;
  bool storageReady = false;
  bool restoring = true;
  bool pairing = false;
  String? error;
  List<Computer> computers = const [];
  Workspace? current;

  bool get canCancelPairing => _verification != null;

  void _changed() {
    if (!_disposed) notifyListeners();
  }

  Future<void> restore() async {
    restoring = true;
    error = null;
    _changed();
    try {
      final saved = await computersStore.read();
      if (_disposed) return;
      computers = saved.computers;
      storageReady = true;
      final selected =
          computers.where((item) => item.id == saved.activeId).firstOrNull;
      if (selected != null) _activate(selected);
    } on Exception {
      error = '无法读取系统凭据，请重试';
    } finally {
      restoring = false;
      _changed();
    }
  }

  void _activate(Computer computer) {
    final workspace = _workspaces.putIfAbsent(
        computer.id, () => Workspace(Gateway(computer), conversationsStore));
    if (identical(current, workspace)) return;
    current?.deactivate();
    current = workspace;
    workspace.activate();
  }

  Future<bool> _select(Computer computer, int generation) async {
    final pending = _selection.then((_) async {
      if (_disposed || generation != _generation) return false;
      final target = computers
              .where((item) => item.hasSameCredentials(
                  computer.address, computer.key, computer.bearer))
              .firstOrNull ??
          computer;
      final updated = [
        for (final item in computers)
          if (item.id != target.id) item,
        target,
      ];
      // Once started, a successful secure-store write commits the selection.
      // A newer attempt can replace it only by committing its own selection.
      await computersStore.write(updated, target.id);
      if (_disposed) return false;
      computers = updated;
      _activate(target);
      _changed();
      return generation == _generation;
    });
    _selection = pending.then<void>((_) {}, onError: (Object _) {});
    return pending;
  }

  Future<bool> pair(String address, String key,
      {required bool bearer, String? name}) async {
    if (!storageReady) return false;
    final generation = ++_generation;
    _verification?.close();
    _verification = null;
    error = null;
    pairing = true;
    _changed();
    Gateway? probe;
    try {
      final endpoint = Computer.parseAddress(address);
      final secret = key.trim();
      if (secret.isEmpty || RegExp(r'[\r\n]').hasMatch(secret)) {
        throw const GatewayException('请输入有效的连接密钥');
      }
      final computer = computers
              .where(
                  (item) => item.hasSameCredentials(endpoint, secret, bearer))
              .firstOrNull ??
          Computer(
              id: const Uuid().v4(),
              address: endpoint,
              key: secret,
              bearer: bearer,
              name: name);
      probe = Gateway(computer);
      _verification = probe;
      _changed();
      await probe.verify();
      if (_disposed || generation != _generation) return false;
      _verification = null;
      _changed();
      return await _select(computer, generation);
    } on FormatException {
      if (generation == _generation) error = '请输入完整的 HTTP 或 HTTPS 服务地址';
      return false;
    } on Exception catch (failure) {
      if (generation == _generation) error = displayError(failure);
      return false;
    } finally {
      probe?.close();
      if (generation == _generation) {
        _verification = null;
        pairing = false;
        _changed();
      }
    }
  }

  Future<Map<String, String>> recoverComputers(
      Map<String, Computer> legacy, String? activeSource) {
    if (!storageReady || _disposed || pairing) {
      throw const GatewayException('请等待配对存储就绪后重试');
    }
    final pending = _selection.then((_) async {
      if (_disposed || pairing) {
        throw const GatewayException('配对正在切换，请重试恢复');
      }
      final mapped = <String, String>{};
      final next = List.of(computers);
      for (final entry in legacy.entries) {
        final sample = entry.value;
        final existing = next
            .where((item) => item.hasSameCredentials(
                sample.address, sample.key, sample.bearer))
            .firstOrNull;
        if (existing != null) {
          mapped[entry.key] = existing.id;
        } else {
          final added = Computer(
              id: const Uuid().v4(),
              address: sample.address,
              key: sample.key,
              bearer: sample.bearer);
          next.add(added);
          mapped[entry.key] = added.id;
        }
      }
      final selected = current?.gateway.computer ??
          next.where((item) => item.id == mapped[activeSource]).firstOrNull ??
          (current == null ? next.firstOrNull : null);
      if (next.length != computers.length ||
          (current == null && selected != null)) {
        await computersStore.write(next, selected?.id);
        if (_disposed) return mapped;
        computers = next;
        if (selected != null) _activate(selected);
        _changed();
      }
      return mapped;
    });
    _selection = pending.then<void>((_) {}, onError: (Object _) {});
    return pending;
  }

  void cancelPairing() {
    if (_verification == null) return;
    _generation++;
    _verification?.close();
    _verification = null;
    pairing = false;
    error = null;
    _changed();
  }

  Future<bool> select(Computer computer) async {
    cancelPairing();
    final generation = ++_generation;
    error = null;
    try {
      return await _select(computer, generation);
    } on Exception {
      if (generation == _generation) error = '无法保存电脑选择，请重试';
      return false;
    } finally {
      _changed();
    }
  }

  @override
  void dispose() {
    _disposed = true;
    _verification?.close();
    for (final workspace in _workspaces.values) {
      workspace.dispose();
    }
    super.dispose();
  }
}

class Workspace extends ChangeNotifier {
  Workspace(this.gateway, this.store);

  final Gateway gateway;
  final ConversationStore store;
  final _opened = <String, Conversation>{};
  int _sessionsRevision = 0;
  bool _active = false;
  bool _closed = false;
  bool busy = false;
  String? error;
  List<Session> sessions = const [];
  Conversation? selected;

  bool get active => _active && !_closed;

  void _changed() {
    if (!_closed) notifyListeners();
  }

  void activate() {
    _active = true;
    // Only conversations with work need a background socket.
    for (final conversation in _opened.values) {
      if (conversation.canStop || identical(conversation, selected)) {
        conversation.enable();
      }
    }
    unawaited(refresh());
  }

  void deactivate() {
    _active = false;
    gateway.cancelManagement();
    for (final conversation in _opened.values) {
      conversation.disable();
    }
    // Management screens must invalidate sensitive data immediately, even
    // when the same computer is selected again before an HTTP request ends.
    _changed();
  }

  Conversation open(Session session) {
    final previous = selected;
    if (previous != null &&
        previous.sessionId != session.id &&
        !previous.canStop) {
      previous.disable();
    }
    final next = _opened.putIfAbsent(
        session.id, () => Conversation(gateway, store, session.id));
    selected = next;
    if (_active) {
      // A deep link or task may provide only an ID. Never seed a preview from
      // another workspace's Session object, even if it has the same ID.
      final local = sessions.where((row) => row.id == session.id).firstOrNull;
      next.enable(recap: local?.recap);
    }
    return next;
  }

  void leave(Conversation conversation) {
    if (!identical(selected, conversation)) return;
    selected = null;
    if (!conversation.canStop) conversation.disable();
  }

  Future<void> refresh() async {
    final revision = ++_sessionsRevision;
    busy = true;
    error = null;
    _changed();
    try {
      final result = await gateway.sessions();
      if (_closed || revision != _sessionsRevision) return;
      sessions = result;
    } on Exception catch (failure) {
      if (revision == _sessionsRevision) error = displayError(failure);
    } finally {
      if (revision == _sessionsRevision) {
        busy = false;
        _changed();
      }
    }
  }

  Future<Session> create(String title) async {
    final created = await gateway.createSession(title);
    await refresh();
    return created;
  }

  Future<void> rename(Session session, String title) async {
    await gateway.renameSession(session.id, title);
    await refresh();
  }

  @override
  void dispose() {
    _closed = true;
    for (final conversation in _opened.values) {
      conversation.dispose();
    }
    gateway.close();
    super.dispose();
  }
}
