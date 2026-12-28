import 'dart:convert';

import 'models.dart';

const maxInboundChars = 4 * 1024 * 1024;

String? _id(Object? value) =>
    value is String && value.trim().isNotEmpty ? value : null;

/// Only event_id identifies a unique event. The fallback id can be reused for
/// every fragment of a single request and must not suppress its later chunks.
class InboundHeader {
  const InboundHeader._(this.eventId, this._fallback, this.replay);

  final String? eventId;
  final String? _fallback;
  final bool replay;

  String? checkpoint(bool hasLiveCursor) =>
      replay && hasLiveCursor ? null : eventId ?? _fallback;

  static InboundHeader? decoded(Json frame, String session) {
    if (text(frame['type']) == null ||
        (frame['session_id'] != null && frame['session_id'] != session)) {
      return null;
    }
    final data = frame['data'];
    final replay = data is Json ? data['replay'] : null;
    return InboundHeader._(_id(frame['event_id']), _id(frame['id']),
        replay == true || replay == 'true');
  }

  static InboundHeader? oversized(String raw, String session) {
    try {
      return _HeaderReader(raw, session).read();
    } on FormatException {
      return null;
    }
  }
}

/// Bounded JSON walk for discarded frames. Only the envelope and data.replay
/// can affect the checkpoint. Skipped strings and containers are never copied.
class _HeaderReader {
  _HeaderReader(this.raw, this.session);

  final String raw;
  final String session;
  int _i = 0;
  String? _event;
  String? _fallback;
  bool _replay = false;
  static final _special = RegExp(r'["\\\x00-\x1f]');
  static final _number = RegExp(r'-?(?:0|[1-9]\d*)(?:\.\d+)?(?:[eE][+-]?\d+)?');
  static final _escape = RegExp(r'\\(?:["\\/bfnrt]|u[0-9a-fA-F]{4})');

  InboundHeader read() {
    _object(0);
    if (_peek() != -1) throw const FormatException();
    return InboundHeader._(_event, _fallback, _replay);
  }

  int _peek() {
    while (_i < raw.length) {
      final c = raw.codeUnitAt(_i);
      if (c != 32 && c != 9 && c != 10 && c != 13) return c;
      _i++;
    }
    return -1;
  }

  void _expect(int c) {
    if (_peek() != c) throw const FormatException();
    _i++;
  }

  String? _string([int limit = 0, bool decodeEscapes = false]) {
    _expect(34);
    final start = _i;
    var escaped = false;
    while (true) {
      final end = raw.indexOf(_special, _i);
      if (end < 0) throw const FormatException();
      if (raw.codeUnitAt(end) == 34) {
        _i = end + 1;
        if (limit == 0 || end - start > limit) return null;
        if (!escaped) return raw.substring(start, end);
        // Escaped cursor values cannot be sent back verbatim.
        return decodeEscapes
            ? jsonDecode(raw.substring(start - 1, _i)) as String
            : null;
      }
      final match = _escape.matchAsPrefix(raw, end);
      if (match == null) throw const FormatException();
      _i = match.end;
      escaped = true;
    }
  }

  void _object(int depth, {bool data = false}) {
    _expect(123); // {
    final root = depth == 0;
    final seen = root || data ? <String>{} : null;
    if (_peek() != 125) {
      while (true) {
        final key = _string(seen == null ? 0 : 96, true);
        _expect(58); // :
        final c = _peek();
        if (key != null &&
            ((root &&
                    const {'event_id', 'id', 'session_id', 'data'}
                        .contains(key)) ||
                (data && key == 'replay')) &&
            !seen!.add(key)) {
          throw const FormatException();
        }
        if (root && key == 'data' && c == 123) {
          _object(1, data: true);
        } else if (root && key == 'session_id' && c != 110) {
          if (_string(6 * session.length, true) != session) {
            throw const FormatException();
          }
        } else if (root && key == 'event_id' && c == 34) {
          _event = _id(_string(512));
        } else if (root && key == 'id' && c == 34) {
          _fallback = _id(_string(512));
        } else if (data && key == 'replay' && c == 34) {
          _replay = _string(24, true) == 'true';
        } else {
          if (data && key == 'replay') _replay = c == 116;
          _skip(depth + 1);
        }
        if (_peek() != 44) break;
        _i++;
      }
    }
    _expect(125); // }
  }

  void _skip(int depth) {
    if (depth > 128) throw const FormatException();
    switch (_peek()) {
      case 34:
        _string();
      case 123:
        _object(depth);
      case 91: // [
        _i++;
        if (_peek() != 93) {
          while (true) {
            _skip(depth + 1);
            if (_peek() != 44) break;
            _i++;
          }
        }
        _expect(93);
      default:
        for (final word in const ['true', 'false', 'null']) {
          if (raw.startsWith(word, _i)) {
            _i += word.length;
            return;
          }
        }
        final number = _number.matchAsPrefix(raw, _i);
        if (number == null) throw const FormatException();
        _i = number.end;
    }
  }
}
