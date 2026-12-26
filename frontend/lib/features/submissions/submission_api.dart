import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:http/http.dart' as http;
import 'package:http_parser/http_parser.dart';

import '../../app/api_server.dart';

class SubmissionApiException implements Exception {
  const SubmissionApiException(this.status, this.message);

  final int status;
  final String message;

  bool get needsSignIn => status == 401 || status == 403;
  bool get uncertain => status == 408 || status >= 500;
}

class SubmissionApi {
  SubmissionApi(this._client, {Uri? server})
    : _server = server ?? apiServerAddress();

  final http.Client _client;
  final Uri _server;

  Future<Map<String, dynamic>> submit({
    required String token,
    required String metadata,
    required Uint8List image,
  }) async {
    final abort = Completer<void>();
    final request = http.AbortableMultipartRequest(
      'POST',
      _server.resolve('/api/submissions'),
      abortTrigger: abort.future,
    );
    request.headers['Authorization'] = 'Bearer $token';
    request.files.addAll([
      http.MultipartFile.fromString(
        'metadata',
        metadata,
        contentType: MediaType('application', 'json', {'charset': 'utf-8'}),
      ),
      http.MultipartFile.fromBytes(
        'image',
        image,
        filename: 'observation.jpg',
        contentType: MediaType('image', 'jpeg'),
      ),
    ]);
    final response = await _client
        .send(request)
        .then(http.Response.fromStream)
        .timeout(
          const Duration(seconds: 20),
          onTimeout: () {
            abort.complete();
            throw TimeoutException('Chưa nhận được phản hồi gửi đóng góp');
          },
        );
    _expect(response, const {200, 201});
    return _object(jsonDecode(utf8.decode(response.bodyBytes)));
  }

  Future<List<Map<String, dynamic>>> recognitionSpecies() async {
    final response = await _client
        .get(_server.resolve('/api/species/recognition-catalog'))
        .timeout(const Duration(seconds: 5));
    _expect(response, const {200});
    final rows = jsonDecode(utf8.decode(response.bodyBytes)) as List;
    return rows.map(_object).toList();
  }

  Future<List<Map<String, dynamic>>> listMine(String token) async {
    final submissions = <Map<String, dynamic>>[];
    for (var page = 0; ; page++) {
      final uri = _server
          .resolve('/api/me/submissions')
          .replace(queryParameters: {'page': '$page', 'size': '50'});
      final response = await _client
          .get(uri, headers: {'Authorization': 'Bearer $token'})
          .timeout(const Duration(seconds: 8));
      _expect(response, const {200});
      final data = _object(jsonDecode(utf8.decode(response.bodyBytes)));
      submissions.addAll((data['content'] as List).map(_object));
      if (data['last'] as bool) return submissions;
    }
  }

  Future<Map<String, dynamic>> detail(String token, String serverId) async {
    final response = await _readOwned(token, serverId);
    return _object(jsonDecode(utf8.decode(response.bodyBytes)));
  }

  Future<Uint8List> image(String token, String serverId) async {
    final response = await _readOwned(token, serverId, image: true);
    final contentType = response.headers['content-type'] ?? '';
    if ((!contentType.startsWith('image/jpeg') &&
            !contentType.startsWith('image/png')) ||
        response.bodyBytes.isEmpty) {
      throw const FormatException('Ảnh đóng góp không hợp lệ.');
    }
    return response.bodyBytes;
  }

  Future<http.Response> _readOwned(
    String token,
    String serverId, {
    bool image = false,
  }) async {
    if (!RegExp(r'^[a-fA-F0-9-]+$').hasMatch(serverId)) {
      throw const FormatException('Mã đóng góp trên máy chủ không hợp lệ.');
    }
    final path = '/api/me/submissions/$serverId${image ? '/image' : ''}';
    // Chỉ gửi JWT đến API cùng máy chủ và không theo chuyển hướng.
    final request = http.Request('GET', _server.resolve(path))
      ..followRedirects = false
      ..headers['Authorization'] = 'Bearer $token';
    final response = await _client
        .send(request)
        .then(http.Response.fromStream)
        .timeout(const Duration(seconds: 8));
    _expect(response, const {200});
    return response;
  }

  static Map<String, dynamic> _object(Object? value) =>
      Map<String, dynamic>.from(value as Map);

  void _expect(http.Response response, Set<int> expected) {
    if (expected.contains(response.statusCode)) return;
    String? detail;
    try {
      detail =
          _object(jsonDecode(utf8.decode(response.bodyBytes)))['detail']
              as String?;
    } on FormatException {
      // Máy chủ trung gian có thể trả HTML.
    } on TypeError {
      // Dùng thông báo chung khi phản hồi thiếu cấu trúc lỗi.
    }
    throw SubmissionApiException(
      response.statusCode,
      detail ?? 'Máy chủ trả lỗi HTTP ${response.statusCode}.',
    );
  }
}
