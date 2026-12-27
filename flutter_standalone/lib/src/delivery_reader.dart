part of 'gateway.dart';

const _formats = {
  'image/png': {'png'},
  'image/jpeg': {'jpg', 'jpeg'},
  'image/webp': {'webp'},
  'image/gif': {'gif'},
  'video/mp4': {'mp4'},
  'video/webm': {'webm'},
  'audio/mpeg': {'mp3'},
  'audio/wave': {'wav'},
  'audio/wav': {'wav'},
  'audio/x-wav': {'wav'},
};

String _normalMime(String? value) =>
    value?.split(';').first.trim().toLowerCase() ?? '';

/// The endpoint is reconstructed by the same Gateway that bound the card.
/// Neither the widget nor the platform player can supply a URI or headers.
final class DeliveryMedia {
  DeliveryMedia._(this._owner, this.file, this._uri, this.mime, this.size);

  final Gateway _owner;
  final Uri _uri;
  final ChatAttachment file;
  final String mime;
  final int size;

  String get kind => mime.split('/').first;
}

final class DeliveryReader {
  DeliveryReader._(this.media);

  static const maxChunk = 256 * 1024;
  final DeliveryMedia media;
  final _http = HttpClient()
    ..connectionTimeout = Gateway._timeout
    ..autoUncompress = false;
  bool _closed = false;

  Future<Uint8List> read(int start, int length) async {
    final image = media.kind == 'image';
    if (_closed ||
        start < 0 ||
        start >= media.size ||
        length <= 0 ||
        length > media.size - start ||
        (image ? length != media.size : length > maxChunk)) {
      throw const GatewayException('无法读取该文件范围');
    }
    final end = start + length - 1;
    final whole = length == media.size;
    try {
      final request = await _http.getUrl(media._uri).timeout(Gateway._timeout);
      request.followRedirects = false;
      request.headers.set(HttpHeaders.acceptEncodingHeader, 'identity');
      if (!image) {
        request.headers.set(HttpHeaders.rangeHeader, 'bytes=$start-$end');
      }
      media._owner._headers.forEach(request.headers.set);
      final response = await request.close().timeout(Gateway._timeout);
      final headers = response.headers;
      final range = headers.value(HttpHeaders.contentRangeHeader);
      final valid = switch (response.statusCode) {
        HttpStatus.ok => whole && range == null,
        HttpStatus.partialContent => range == 'bytes $start-$end/${media.size}',
        _ => false,
      };
      if (!valid ||
          _normalMime(headers.value(HttpHeaders.contentTypeHeader)) !=
              media.mime ||
          response.contentLength != length ||
          (headers.value(HttpHeaders.contentEncodingHeader) ?? 'identity') !=
              'identity') {
        throw const GatewayException('预览响应与交付文件不匹配');
      }
      final bytes = Uint8List(length);
      var received = 0;
      await for (final chunk in response.timeout(Gateway._timeout)) {
        if (_closed || chunk.length > length - received) {
          throw const GatewayException('预览数据无效');
        }
        bytes.setRange(received, received + chunk.length, chunk);
        received += chunk.length;
      }
      if (_closed || received != length) {
        throw const GatewayException('预览数据不完整');
      }
      return bytes;
    } catch (_) {
      close();
      throw const GatewayException('无法读取交付文件，请检查连接后重试');
    }
  }

  void close() {
    if (_closed) return;
    _closed = true;
    media._owner._deliveryReaders.remove(this);
    _http.close(force: true);
  }
}
