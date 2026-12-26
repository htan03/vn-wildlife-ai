import 'dart:convert';
import 'dart:typed_data';

import 'package:http/http.dart' as http;

import '../../app/api_server.dart';
import '../../app/network_status.dart';
import '../auth/auth_api.dart';
import '../submissions/submission_api.dart';

class DiaryEntry {
  const DiaryEntry({
    required this.id,
    required this.submissionId,
    required this.speciesId,
    required this.speciesName,
    required this.capturedAt,
  });

  factory DiaryEntry.fromJson(Map<String, dynamic> json) => DiaryEntry(
    id: json['id'] as String,
    submissionId: json['submissionId'] as String,
    speciesId: json['speciesId'] as String,
    speciesName: json['speciesName'] as String,
    capturedAt: DateTime.parse(json['capturedAt'] as String),
  );

  final String id;
  final String submissionId;
  final String speciesId;
  final String speciesName;
  final DateTime capturedAt;
}

class DiaryPage {
  const DiaryPage(this.entries, {required this.hasMore});

  final List<DiaryEntry> entries;
  final bool hasMore;
}

class DiaryRequestException implements Exception {
  const DiaryRequestException(this.status);

  final int status;
  // Backend trả 401 khi phiên hết hạn hoặc tài khoản bị khóa, 403 khi cấm tài nguyên này.
  bool get needsSignIn => status == 401;
  bool get accessDenied => status == 403;

  String get message => switch (status) {
    403 => 'Máy chủ từ chối quyền truy cập Nhật ký.',
    404 => 'API Nhật ký chưa khả dụng trên máy chủ.',
    _ => 'Chưa tải được Nhật ký.',
  };
}

class DiaryRepository {
  DiaryRepository(
    this._client,
    this._submissions, {
    Uri? server,
    Future<bool> Function()? offline,
  }) : _server = server ?? apiServerAddress(),
       _offline = offline ?? isNetworkUnavailable;

  final http.Client _client;
  final SubmissionApi _submissions;
  final Uri _server;
  final Future<bool> Function() _offline;

  Future<DiaryPage> page(
    AuthSession session, {
    required int page,
    int size = 20,
  }) async {
    final json = await _read(
      session,
      _server
          .resolve('/api/me/diary')
          .replace(queryParameters: {'page': '$page', 'size': '$size'}),
    );
    final rows = json['content'];
    final totalPages = json['totalPages'];
    if (json['number'] != page ||
        rows is! List ||
        totalPages is! int ||
        totalPages < 0 ||
        (page + 1 < totalPages && rows.isEmpty)) {
      throw const FormatException('Dữ liệu phân trang Nhật ký không hợp lệ.');
    }
    return DiaryPage(
      rows
          .map((row) => DiaryEntry.fromJson(row as Map<String, dynamic>))
          .toList(),
      hasMore: page + 1 < totalPages,
    );
  }

  Future<DiaryEntry> detail(AuthSession session, String id) async {
    if (!RegExp(r'^[a-fA-F0-9-]+$').hasMatch(id)) {
      throw const FormatException('Mã mục Nhật ký không hợp lệ.');
    }
    final entry = DiaryEntry.fromJson(
      await _read(session, _server.resolve('/api/me/diary/$id')),
    );
    if (entry.id != id) {
      throw const FormatException('Mã mục Nhật ký trong phản hồi không khớp.');
    }
    return entry;
  }

  Future<Uint8List?> photo(AuthSession session, DiaryEntry entry) async {
    if (session.userId == null || !session.expiresAt.isAfter(DateTime.now())) {
      return null;
    }
    // Ảnh giữ quyền đọc của đóng góp gốc. Không gửi JWT tới URL tùy ý trong JSON.
    return _submissions.image(session.accessToken, entry.submissionId);
  }

  Future<Map<String, dynamic>> _read(AuthSession session, Uri uri) async {
    if (session.userId == null || !session.expiresAt.isAfter(DateTime.now())) {
      throw const DiaryRequestException(401);
    }
    if (await _offline()) throw const DiaryRequestException(0);
    final request = http.Request('GET', uri)
      ..followRedirects = false
      ..headers['Authorization'] = 'Bearer ${session.accessToken}';
    final response = await _client
        .send(request)
        .then(http.Response.fromStream)
        .timeout(const Duration(seconds: 8));
    if (response.statusCode != 200) {
      throw DiaryRequestException(response.statusCode);
    }
    return jsonDecode(utf8.decode(response.bodyBytes)) as Map<String, dynamic>;
  }
}
