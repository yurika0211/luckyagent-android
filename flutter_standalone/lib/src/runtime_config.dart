import 'dart:convert';

import 'models.dart';

class ConfigField {
  ConfigField.fromJson(Json json)
      : path = requiredString(json, 'path'),
        type = requiredString(json, 'type'),
        application = text(json['apply']) ?? 'unknown',
        secret = json['secret'] == true;

  final String path, type, application;
  final bool secret;

  Json get editorRow => {
        'path': path,
        'type': type,
        'secret': secret,
        'group': switch (application) {
          'hot' => '热更新',
          'restart' => '需要重启',
          _ => '由服务判断',
        },
      };

  Object parse(String input) {
    final Object? value = switch (type) {
      'boolean' => switch (input) {
          'true' => true,
          'false' => false,
          _ => null
        },
      'integer' => int.tryParse(input),
      'number' => double.tryParse(input),
      'array' || 'object' => jsonDecode(input),
      'string' => input,
      _ => null,
    };
    if (value == null ||
        (value is num && !value.isFinite) ||
        (type == 'array' && value is! List) ||
        (type == 'object' && value is! Json)) {
      throw const GatewayException('配置字段的值与服务端类型不匹配');
    }
    return value;
  }
}

class RuntimeConfig {
  RuntimeConfig(Json schema, this.values, String? version)
      : version = strongVersion(version),
        fields = {
          for (final entry
              in objects(schema['fields']).map(ConfigField.fromJson))
            entry.path: entry,
        };

  RuntimeConfig._(this.fields, this.values, this.version);

  final Map<String, ConfigField> fields;
  final Json values;
  final String? version;

  static String? strongVersion(Object? value) {
    if (value is! String) return null;
    final version = value.trim();
    return version != '"*"' && RegExp(r'^"[!#-~]+"$').hasMatch(version)
        ? version
        : null;
  }

  RuntimeConfig updated(Json values, String version) {
    final raw = version.trim();
    final tag = raw.startsWith('"') ? raw : '"$raw"';
    return RuntimeConfig._(fields, values, strongVersion(tag));
  }

  Object? fieldValue(String path) {
    var value = values as Object?;
    for (final segment in path.split('.')) {
      if (value is! Json) return null;
      value = value[segment];
    }
    return value;
  }

  Json patch(Json edits, {required bool preview}) {
    final etag = version;
    if (etag == null) {
      throw const GatewayException('电脑未返回配置版本，请刷新或升级服务');
    }
    final changes = <String, Object?>{};
    final clear = <String>[];
    for (final MapEntry(key: path, value: raw) in edits.entries) {
      final field = fields[path];
      if (field == null || (raw == null && !field.secret)) {
        throw const GatewayException('配置字段已变化，请刷新后重新编辑');
      }
      if (raw == null) {
        clear.add(path);
        continue;
      }
      if (raw is! String) throw const FormatException();
      final value = field.parse(raw);
      final parts = path.split('.');
      var target = changes;
      for (final part in parts.take(parts.length - 1)) {
        final child = target.putIfAbsent(part, () => <String, Object?>{});
        if (child is! Json) throw const FormatException();
        target = child;
      }
      target[parts.last] = value;
    }
    return {
      'patch': changes,
      'clear_secrets': clear,
      'if_match': etag,
      'dry_run': preview,
    };
  }
}
