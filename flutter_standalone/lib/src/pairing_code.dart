import 'dart:convert';

import 'models.dart';

class PairingCode {
  const PairingCode._(this.address, this.token, this.name, this.expiresAt);

  final Uri address;
  final String token;
  final String? name;
  final DateTime? expiresAt;

  bool expiredAt(DateTime time) => expiresAt?.isAfter(time) == false;

  static PairingCode parse(String raw, {required DateTime now}) {
    const invalid = FormatException('这不是有效的 LuckyAgent 配对码');
    if (raw.length > 8192) throw invalid;
    final Json fields;
    try {
      fields = object(jsonDecode(raw));
    } on FormatException {
      throw invalid;
    }
    final url = text(fields['url']);
    final token = text(fields['token'])?.trim();
    if (fields['v'] is! int ||
        fields['v'] != 1 ||
        url == null ||
        token == null ||
        token.isEmpty ||
        RegExp(r'[^\x21-\x7e]').hasMatch(token)) {
      throw invalid;
    }
    final address = Computer.parseAddress(url);
    final timestamp = fields['expires_at'];
    DateTime? expiresAt;
    if (timestamp != null && timestamp != '') {
      if (timestamp is! String ||
          !RegExp(r'(?:[zZ]|[+-]\d{2}:\d{2})$').hasMatch(timestamp)) {
        throw invalid;
      }
      expiresAt = DateTime.tryParse(timestamp);
      if (expiresAt == null) throw invalid;
    }
    final name = text(fields['name'])?.trim();
    final code = PairingCode._(
      address,
      token,
      name != null &&
              name.isNotEmpty &&
              name.length <= 96 &&
              !RegExp(r'[\x00-\x1f\x7f]').hasMatch(name)
          ? name
          : null,
      expiresAt,
    );
    if (code.expiredAt(now)) throw const FormatException('配对码已过期');
    return code;
  }
}
