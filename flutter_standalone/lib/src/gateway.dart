import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:http/http.dart' show MultipartFile, MultipartRequest;

import 'memory.dart';
import 'models.dart';
import 'runtime_config.dart';
import 'server_task.dart';
import 'terminal_monitor.dart';

part 'delivery_reader.dart';

/// One management action, including any parallel reads it owns. Dart's
/// request.abort() no longer aborts the response after its headers arrive.
/// Give this action its own connections so closing a stalled response cannot
/// interrupt the workspace socket, pairing, or another management page.
final class ManagementCall {
  ManagementCall._(this._owner);

  final Gateway _owner;
  final _http = HttpClient()..connectionTimeout = Gateway._timeout;
  bool _closed = false;

  HttpClient _clientFor(Gateway gateway) {
    if (_closed || !identical(gateway, _owner)) {
      throw const GatewayException('管理请求已失效');
    }
    return _http;
  }

  void close() {
    if (_closed) return;
    _closed = true;
    _owner._management.remove(this);
    _http.close(force: true);
  }
}

class Gateway {
  Gateway(this.computer);

  static const _api = ['api', 'v1'];
  static const _timeout = Duration(seconds: 12);
  static const _fileTimeout = Duration(seconds: 90);
  static const _maxFileBytes = 31 * 1024 * 1024;

  final Computer computer;
  final _deliveryReaders = <DeliveryReader>{};
  final _management = <ManagementCall>{};
  bool _closed = false;
  final _http = HttpClient()..connectionTimeout = _timeout;

  ManagementCall startManagement() {
    if (_closed) throw const GatewayException('电脑连接已关闭');
    final call = ManagementCall._(this);
    _management.add(call);
    return call;
  }

  void cancelManagement() {
    for (final call in _management.toList()) {
      call.close();
    }
  }

  Map<String, String> get _headers => {
        if (computer.bearer)
          HttpHeaders.authorizationHeader: 'Bearer ${computer.key}'
        else
          'X-API-Key': computer.key,
      };

  Future<Json> _request(
    String method,
    List<String> path, {
    Map<String, String>? query,
    Json? body,
    MultipartRequest? multipart,
    Duration timeout = _timeout,
    int? maxResponseBytes,
    void Function(HttpHeaders)? onHeaders,
    ManagementCall? call,
  }) async {
    if (_closed) throw const GatewayException('电脑连接已关闭');
    final uri = computer.endpoint([..._api, ...path], query);
    HttpClientRequest? request;
    try {
      final http = call?._clientFor(this) ?? _http;
      request = await http.openUrl(method, uri).timeout(_timeout);
      call?._clientFor(this);
      request.followRedirects = false;
      request.headers.set(HttpHeaders.acceptHeader, 'application/json');
      _headers.forEach(request.headers.set);
      if (multipart != null) {
        final content = multipart.finalize();
        multipart.headers.forEach(request.headers.set);
        request.contentLength = multipart.contentLength;
        await request.addStream(content).timeout(timeout);
      } else if (body != null) {
        request.headers.contentType = ContentType.json;
        request.write(jsonEncode(body));
      }
      final response = await request.close().timeout(timeout);
      call?._clientFor(this);
      final status = response.statusCode;
      if (status < 200 || status >= 300) {
        request.abort();
        throw GatewayException(switch (status) {
          401 || 403 => '电脑拒绝了请求，请检查连接密钥和权限',
          404 => '电脑上找不到这个目标',
          409 => '服务状态已变化，请刷新后重试',
          _ => '电脑返回错误（HTTP $status）',
        });
      }
      onHeaders?.call(response.headers);
      Stream<List<int>> bytes = response;
      if (maxResponseBytes != null) {
        var received = 0;
        bytes = response.map((chunk) {
          received += chunk.length;
          if (received > maxResponseBytes) {
            request?.abort();
            throw const GatewayException('响应超过读取上限');
          }
          return chunk;
        });
      }
      final payload = await utf8.decoder.bind(bytes).join().timeout(timeout);
      call?._clientFor(this);
      if (payload.trim().isEmpty) return const {};
      return object(jsonDecode(payload));
    } on TimeoutException {
      request?.abort();
      throw const GatewayException('电脑响应超时，请检查网络后重试');
    } on SocketException {
      throw const GatewayException('无法连接电脑，请检查地址和网络');
    } on HandshakeException {
      throw const GatewayException('验证电脑的 HTTPS 证书失败');
    } on FormatException {
      throw const GatewayException('电脑返回了无法读取的数据');
    }
  }

  Future<void> verify() async {
    final result = await _request('GET', ['sessions'], query: {'limit': '1'});
    if (result['sessions'] is! List) {
      throw const GatewayException('该地址没有返回 LuckyAgent 会话列表');
    }
  }

  Future<List<Session>> sessions() async {
    const limit = 200;
    final result = <String, Session>{};
    var offset = 0;
    for (var page = 0; page < 500; page++) {
      final body = await _request(
        'GET',
        ['sessions'],
        query: {'limit': '$limit', 'offset': '$offset'},
      );
      final rows = objects(body['sessions']);
      for (final row in rows) {
        final session = Session.fromJson(row);
        result[session.id] = session;
      }
      offset += rows.length;
      final total = body['total'];
      final more = switch (body['has_more']) {
        final bool more => more,
        _ => total is int ? offset < total : rows.length == limit,
      };
      if (!more || rows.isEmpty) return result.values.toList(growable: false);
    }
    throw const GatewayException('会话列表过长，请刷新后重试');
  }

  Future<Session> createSession(String title) async => Session.fromJson(
      await _request('POST', ['sessions'], body: {'title': title}));

  Future<void> renameSession(String session, String title) async {
    await _request('PATCH', ['sessions', session], body: {'title': title});
  }

  Future<HistoryPage> history(String session,
      {int offset = 0, int limit = 40, bool full = false}) async {
    final value = await _request(
      'GET',
      ['sessions', session],
      query: {
        'limit': '$limit',
        'offset': '$offset',
        if (full) 'include': 'full',
      },
    );
    if ((value['id'] != null && value['id'] != session) ||
        (value['session_id'] != null && value['session_id'] != session)) {
      throw const GatewayException('历史与当前会话不匹配');
    }
    return HistoryPage.fromJson(value, offset: offset, limit: limit);
  }

  Future<ChatAttachment> uploadFile(
      String fileName, int size, Stream<List<int>> content) async {
    if (size < 0 || size > _maxFileBytes) {
      throw const GatewayException('文件不能超过 31 MB');
    }
    final name = fileName
        .split(RegExp(r'[/\\]'))
        .last
        .replaceAll(RegExp(r'[\x00-\x1f]'), '_');
    final form =
        MultipartRequest('POST', computer.endpoint([..._api, 'uploads']));
    form.files.add(MultipartFile('file', content, size,
        filename: name.isEmpty ? '附件' : name));
    final result = await _request('POST', ['uploads'],
        multipart: form, timeout: _fileTimeout);
    final item = ChatAttachment.list(result['attachments']).firstOrNull;
    if (item == null || !item.canSend) {
      throw const GatewayException('电脑未返回可发送的附件');
    }
    return item;
  }

  Uri _artifactUri(ChatAttachment item) {
    final target = computer.endpoint([..._api, 'artifacts']);
    final source = Uri.tryParse(item.url ?? '');
    if (source == null ||
        source.hasFragment ||
        source.userInfo.isNotEmpty ||
        ((source.hasScheme || source.hasAuthority) &&
            (!source.hasAuthority ||
                !const {'https', 'http'}.contains(source.scheme) ||
                source.origin != target.origin))) {
      throw const GatewayException('附件不属于当前电脑');
    }
    final relativeRoute = !source.hasAuthority &&
        const {'/api/v1/artifacts', 'api/v1/artifacts'}.contains(source.path);
    final query = source.queryParametersAll;
    if ((source.path != target.path && !relativeRoute) ||
        query.length != 1 ||
        query['path']?.length != 1 ||
        query['path']!.single.isEmpty) {
      throw const GatewayException('电脑返回的附件地址无效');
    }
    return target.replace(queryParameters: {'path': query['path']!.single});
  }

  String? deliverableId(ChatAttachment item) {
    try {
      final path = _artifactUri(item).queryParameters['path']!;
      final match =
          RegExp(r'^workspace/deliverables/([0-9a-f]{16})\.[A-Za-z0-9]{1,12}$')
              .firstMatch(path);
      if (match == null) return null;
      final itemPath = item.filePath?.replaceAll('\\', '/');
      if (itemPath != null &&
          (itemPath.split('/').any((part) => part == '.' || part == '..') ||
              itemPath.contains('://') ||
              (itemPath != path && !itemPath.endsWith('/$path')))) {
        return null;
      }
      final id = match.group(1)!;
      final storedName = path.split('/').last;
      return item.fileId == null ||
              item.fileId == id ||
              item.fileId == storedName
          ? id
          : null;
    } on GatewayException {
      return null;
    } on FormatException {
      return null;
    }
  }

  DeliveryMedia? bindDelivery(ChatAttachment item, Json initial) {
    if (_closed || initial.containsKey('file_url')) return null;
    final id = deliverableId(item);
    final mime = _normalMime(text(initial['mime_type']));
    final size = initial['file_size'];
    if (id == null ||
        id != initial['deliverable_id'] ||
        size is! int ||
        size <= 0 ||
        item.size != size ||
        _normalMime(item.mime) != mime ||
        initial['preview_kind'] != mime.split('/').first ||
        (mime.startsWith('image/') && size > 12 * 1024 * 1024)) {
      return null;
    }
    final uri = _artifactUri(item);
    final extension =
        uri.queryParameters['path']!.split('.').last.toLowerCase();
    if (_formats[mime]?.contains(extension) != true) return null;
    return DeliveryMedia._(this, item, uri, mime, size);
  }

  DeliveryReader openDelivery(DeliveryMedia media) {
    if (_closed || !identical(media._owner, this)) {
      throw const GatewayException('交付文件不属于当前连接');
    }
    final reader = DeliveryReader._(media);
    _deliveryReaders.add(reader);
    return reader;
  }

  Future<Uint8List> readAttachment(ChatAttachment item) async {
    if (_closed) throw const GatewayException('电脑连接已关闭');
    final uri = _artifactUri(item);
    HttpClientRequest? request;
    try {
      request = await _http.getUrl(uri).timeout(_timeout);
      request.followRedirects = false;
      _headers.forEach(request.headers.set);
      final response = await request.close().timeout(_timeout);
      if (response.statusCode != HttpStatus.ok) {
        request.abort();
        throw GatewayException('无法读取附件（HTTP ${response.statusCode}）');
      }
      if (response.contentLength > _maxFileBytes) {
        throw const GatewayException('文件不能超过 31 MB');
      }
      final bytes = BytesBuilder(copy: false);
      await for (final chunk in response.timeout(_timeout)) {
        if (bytes.length + chunk.length > _maxFileBytes) {
          throw const GatewayException('文件不能超过 31 MB');
        }
        bytes.add(chunk);
      }
      return bytes.takeBytes();
    } on Exception {
      request?.abort();
      rethrow;
    }
  }

  Future<List<Json>> activity(String session) async {
    final response = await _request('GET', ['sessions', session, 'activity']);
    final runs = objects(response['runs']);
    bool foreign(Json value) =>
        value['session_id'] != null && value['session_id'] != session;
    if (foreign(response) || runs.any(foreign)) {
      throw const GatewayException('活动状态与当前会话不匹配');
    }
    return runs;
  }

  Future<List<Approval>> approvals() async =>
      objects((await _request('GET', ['approvals']))['approvals'])
          .map(Approval.fromJson)
          .toList(growable: false);

  Future<void> resolve(Approval approval, String decision, String input) async {
    await _request('POST', [
      'approvals'
    ], body: {
      'provider': approval.provider,
      'approval_id': approval.id,
      'decision': decision,
      'input': input,
    });
  }

  Future<TerminalOutput> terminalOutput(
      String session, String task, int offset) async {
    if (session.trim().isEmpty ||
        !validTerminalTask(task) ||
        !validTerminalOffset(offset)) {
      throw const GatewayException('终端任务或读取位置无效');
    }
    final value = await _request('GET', ['terminal', 'tasks', task, 'output'],
        query: {
          'session_id': session,
          'offset': '$offset',
          'limit': '$terminalPageSize',
        },
        // Allow JSON escaping of every byte while bounding the decoded body.
        maxResponseBytes: 64 * 1024);
    return TerminalOutput.parse(value, session, task, offset);
  }

  Future<List<ServerTask>> tasks() async => objects(
          (await _request('GET', ['tasks'], query: {'limit': '200'}))['tasks'])
      .map(ServerTask.fromJson)
      .toList(growable: false);

  Future<ServerTaskDetails> taskDetails(String task) async {
    final results = await Future.wait([
      _request('GET', ['tasks', task, 'tree']),
      _request('GET', ['tasks', task, 'events']),
    ]);
    return ServerTaskDetails(
        id: task, rawTree: results[0], rawEvents: results[1]);
  }

  Future<void> cancelTask(String task) async {
    await _request('POST', ['tasks', task, 'cancel'],
        body: {'reason': 'cancelled by user'});
  }

  Future<RuntimeConfig> runtimeConfig({ManagementCall? call}) async {
    String? version;
    final responses = await Future.wait([
      _request('GET', ['config', 'schema'], call: call),
      _request('GET', ['config'],
          call: call,
          onHeaders: (headers) =>
              version = headers.value(HttpHeaders.etagHeader)),
    ], eagerError: true);
    return RuntimeConfig(responses[0], responses[1], version);
  }

  Future<Json> changeRuntimeConfig(Json patch, {ManagementCall? call}) {
    if (RuntimeConfig.strongVersion(patch['if_match']) == null) {
      throw const GatewayException('配置版本无效，请刷新后重新编辑');
    }
    return _request('PATCH', ['config'], body: patch, call: call);
  }

  Future<void> reloadConfig({ManagementCall? call}) async {
    await _request('POST', ['config', 'reload'], body: const {}, call: call);
  }

  Future<int?> memoryTotal({ManagementCall? call}) async {
    final response = await _request('GET', ['memory'], call: call);
    final stats = response['stats'];
    if (stats == null) return null;
    final total = object(stats)['total'];
    if (total == null) return null;
    if (total is int && total >= 0) return total;
    throw const GatewayException('无法读取记忆统计');
  }

  Future<List<MemoryEntry>> recallMemory(String query,
      {ManagementCall? call}) async {
    final result = await _request('GET', ['memory', 'recall'],
        call: call,
        query: {
          'q': MemoryEntry.normalizeQuery(query),
          'limit': '50',
        });
    return MemoryEntry.fromResponse(result);
  }

  Future<Json> plugins({ManagementCall? call}) =>
      _request('GET', ['plugins'], call: call);

  static String pluginState(Json plugin) => jsonEncode([
        for (final field in [
          'name',
          'source',
          'ref',
          'subdir',
          'revision',
          'version',
          'digest',
          'installed_at',
          'enabled',
          'trusted',
          'requires_trust'
        ])
          plugin[field],
      ]);

  Future<void> verifyPluginState(String name, String expected,
      {ManagementCall? call}) async {
    final matches = objects((await plugins(call: call))['plugins'])
        .where((plugin) => plugin['name'] == name)
        .toList(growable: false);
    if (matches.length != 1 || pluginState(matches.single) != expected) {
      throw const GatewayException('插件状态已变化，请先刷新');
    }
  }

  Future<Json> changePlugin(String action, Json value, {ManagementCall? call}) {
    const timeout = Duration(seconds: 110);
    final trusted = value['trust'] == true;
    if (action == 'install') {
      final source = requiredString(value, 'source').trim();
      if (source.isEmpty) throw const GatewayException('请输入插件来源');
      return _request('POST', ['plugins'],
          call: call,
          timeout: timeout,
          body: {
            'source': source,
            'ref': text(value['ref']) ?? '',
            'subdir': text(value['subdir']) ?? '',
            'trust': trusted,
          });
    }

    final name = requiredString(value, 'id');
    if (name.length > 48 ||
        !RegExp(r'^[a-z0-9]+(?:-[a-z0-9]+)*$').hasMatch(name)) {
      throw const GatewayException('插件名称无效');
    }
    return switch (action) {
      'enable' || 'disable' => _request('POST', ['plugins', name, action],
          call: call, timeout: timeout, body: const {}),
      'update' => _request('POST', ['plugins', name, 'update'],
          call: call, timeout: timeout, body: {'trust': trusted}),
      'remove' =>
        _request('DELETE', ['plugins', name], call: call, timeout: timeout),
      _ => throw const GatewayException('未知插件操作'),
    };
  }

  Future<List<CronJob>> cronJobs() async =>
      objects((await _request('GET', ['cron']))['jobs'])
          .map(CronJob.fromJson)
          .toList(growable: false);

  Future<void> setCronEnabled(String cron, bool enabled) async {
    await _request('PATCH', [
      'cron',
      cron
    ], body: {
      'action': enabled ? 'resume' : 'pause',
    });
  }

  Future<WebSocket> socket(String session) async {
    final uri =
        computer.endpoint([..._api, 'ws'], {'session': session}).replace(
      scheme: computer.address.scheme == 'https' ? 'wss' : 'ws',
    );
    // dart:io follows redirects unless the HTTP request disables them. A
    // redirected upgrade must never forward the connection's API key.
    final pending = WebSocket.connect(
      uri.toString(),
      headers: _headers,
      customClient: _UpgradeClient(_http),
    );
    try {
      final socket = await pending.timeout(_timeout);
      socket.pingInterval = const Duration(seconds: 20);
      return socket;
    } on TimeoutException {
      unawaited(pending.then<void>((socket) => socket.close(),
          onError: (Object _) {}));
      throw const GatewayException('聊天连接超时');
    } on Exception {
      throw const GatewayException('聊天连接失败，请检查电脑和密钥');
    }
  }

  void close() {
    _closed = true;
    cancelManagement();
    for (final reader in _deliveryReaders.toList()) {
      reader.close();
    }
    _http.close(force: true);
  }
}

class _UpgradeClient implements HttpClient {
  _UpgradeClient(this._delegate);
  final HttpClient _delegate;

  @override
  Future<HttpClientRequest> openUrl(String method, Uri url) async =>
      (await _delegate.openUrl(method, url))..followRedirects = false;

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}
