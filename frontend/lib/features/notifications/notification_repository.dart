import 'dart:convert';

import 'package:http/http.dart' as http;

import '../../app/api_server.dart';
import '../../app/network_status.dart';
import '../auth/auth_api.dart';

class ReviewNotification {
  const ReviewNotification({
    required this.id,
    required this.approved,
    required this.read,
    required this.createdAt,
    required this.message,
    required this.submissionId,
    required this.diaryEntryId,
  });

  factory ReviewNotification.fromJson(Map<String, dynamic> json) {
    return ReviewNotification(
      id: json['id'] as String,
      approved: switch (json['type']) {
        'APPROVED' => true,
        'REJECTED' => false,
        _ => throw const FormatException('Loại thông báo không hợp lệ.'),
      },
      read: json['read'] as bool,
      createdAt: DateTime.parse(json['createdAt'] as String),
      message: _reviewMessage(json),
      submissionId: json['submissionId'] as String,
      diaryEntryId: json['diaryEntryId'] as String?,
    );
  }

  final String id;
  final bool approved;
  final bool read;
  final DateTime createdAt;
  final String message;
  final String submissionId;
  final String? diaryEntryId;

  String get title =>
      approved ? 'Đóng góp đã được duyệt' : 'Đóng góp bị từ chối';

  static String _reviewMessage(Map<String, dynamic> json) {
    final species = (json['confirmedSpeciesName'] as String?)?.trim();
    final reason = (json['rejectionReason'] as String?)?.trim();
    if (json['type'] == 'APPROVED' && species != null && species.isNotEmpty) {
      return 'Quản trị viên xác nhận loài: $species.';
    }
    if (json['type'] == 'REJECTED' && reason != null && reason.isNotEmpty) {
      return 'Lý do: $reason';
    }
    return json['message'] as String;
  }
}

typedef NotificationPage = ({
  List<ReviewNotification> items,
  int unreadCount,
  bool hasMore,
});

class NotificationRequestException implements Exception {
  const NotificationRequestException(this.status);

  final int status;

  String get message => switch (status) {
    0 => 'Bạn đang ngoại tuyến. Hãy kết nối mạng và thử lại.',
    403 => 'Máy chủ từ chối quyền truy cập thông báo.',
    404 => 'Không tìm thấy thông báo hoặc API chưa khả dụng.',
    _ => 'Chưa tải được thông báo. Vui lòng thử lại.',
  };
}

class NotificationRepository {
  NotificationRepository(this._client, {Future<bool> Function()? offline})
    : _server = apiServerAddress(),
      _offline = offline ?? isNetworkUnavailable;

  final http.Client _client;
  final Uri _server;
  final Future<bool> Function() _offline;

  static const _path = '/api/me/notifications';

  Future<int> unreadCount(AuthSession session) async {
    final json = await _request(session, 'GET', '$_path/unread-count');
    return _countFrom(json);
  }

  Future<NotificationPage> page(AuthSession session, int page) async {
    final json = await _request(session, 'GET', '$_path?page=$page&size=20');
    final rows = json['content'] as List<dynamic>;
    final totalPages = json['totalPages'] as int;
    if (json['number'] != page || totalPages < 0) {
      throw const FormatException('Phân trang thông báo không hợp lệ.');
    }
    return (
      items: rows
          .map(
            (row) => ReviewNotification.fromJson(row as Map<String, dynamic>),
          )
          .toList(),
      unreadCount: _countFrom(json),
      hasMore: page + 1 < totalPages,
    );
  }

  Future<ReviewNotification> detail(AuthSession session, String id) async {
    final item = ReviewNotification.fromJson(
      await _request(session, 'GET', '$_path/${Uri.encodeComponent(id)}'),
    );
    if (item.id != id) {
      throw const FormatException('Mã thông báo trong phản hồi không khớp.');
    }
    return item;
  }

  Future<int> markRead(AuthSession session, String id) async {
    final json = await _request(
      session,
      'PATCH',
      '$_path/${Uri.encodeComponent(id)}/read',
    );
    if (json['id'] != id || json['read'] != true) {
      throw const FormatException('Máy chủ chưa xác nhận đã đọc thông báo.');
    }
    return _countFrom(json);
  }

  int _countFrom(Map<String, dynamic> json) {
    final count = json['unreadCount'] as int;
    if (count < 0) throw const FormatException('Số chưa đọc không hợp lệ.');
    return count;
  }

  Future<Map<String, dynamic>> _request(
    AuthSession session,
    String method,
    String path,
  ) async {
    if (await _offline()) throw const NotificationRequestException(0);
    if (!session.expiresAt.isAfter(DateTime.now())) {
      throw const NotificationRequestException(401);
    }
    final request = http.Request(method, _server.resolve(path))
      ..followRedirects = false
      ..headers['Authorization'] = 'Bearer ${session.accessToken}';
    final response = await _client
        .send(request)
        .then(http.Response.fromStream)
        .timeout(const Duration(seconds: 8));
    if (response.statusCode != 200) {
      throw NotificationRequestException(response.statusCode);
    }
    return jsonDecode(utf8.decode(response.bodyBytes)) as Map<String, dynamic>;
  }
}
