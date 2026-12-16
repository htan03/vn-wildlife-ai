import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:http/http.dart' as http;

import '../../app/api_server.dart';

class AuthSession {
  const AuthSession({
    required this.accessToken,
    required this.expiresAt,
    required this.displayName,
    required this.email,
    required this.hasAvatar,
  });

  final String accessToken;
  final DateTime expiresAt;
  final String displayName;
  final String email;
  final bool hasAvatar;

  // Nhận dữ liệu từ API -> lọc -> gọi lại constructor
  factory AuthSession.fromProfile(
    String token,
    DateTime expiresAt,
    Map<String, dynamic> profile,
  ) {
    final name = profile['displayName'];
    final email = profile['email'];
    final avatarUrl = profile['avatarUrl'];
    if (name is! String ||
        email is! String ||
        (avatarUrl != null && avatarUrl != '/api/me/avatar')) {
      throw const AuthException('Máy chủ trả về hồ sơ không hợp lệ.');
    }
    return AuthSession(
      accessToken: token,
      expiresAt: expiresAt,
      displayName: name,
      email: email,
      hasAvatar: avatarUrl != null,
    );
  }
}

class AuthException implements Exception {
  const AuthException(this.message, {this.sessionEnded = false});

  final String message;
  final bool sessionEnded;
}

class AuthApi {
  static const maxAvatarBytes = 5 * 1024 * 1024;

  AuthApi(this._client, {Uri? baseUrl})
    : _baseUrl = baseUrl ?? apiServerAddress();

  final http.Client _client;
  final Uri _baseUrl;

  Future<AuthSession> login(String email, String password) async {
    final response = await _post('/api/auth/login', {
      'email': email.trim(),
      'password': password,
    });
    if (response.statusCode == 401 || response.statusCode == 403) {
      throw const AuthException(
        'Email hoặc mật khẩu sai, hoặc tài khoản đã bị khóa.',
      );
    }
    if (response.statusCode == 400) {
      throw const AuthException('Thông tin đăng nhập chưa hợp lệ.');
    }
    final tokenData = _jsonObject(response);
    final token = tokenData['accessToken'];
    final lifetime = tokenData['expiresIn'];
    if (token is! String ||
        token.isEmpty ||
        tokenData['tokenType'] != 'Bearer' ||
        lifetime is! int ||
        lifetime <= 0) {
      throw const AuthException('Máy chủ trả về thông tin phiên không hợp lệ.');
    }
    final expiresAt = DateTime.now().add(Duration(seconds: lifetime));

    final profile = _jsonObject(await _getPrivate('/api/me', token));
    return AuthSession.fromProfile(token, expiresAt, profile);
  }

  Future<http.Response> _post(String path, Map<String, String> fields) {
    final request = http.Request('POST', _baseUrl.resolve(path))
      ..headers['Content-Type'] = 'application/json; charset=utf-8'
      ..bodyBytes = utf8.encode(jsonEncode(fields));
    return _send(request);
  }

  Future<void> register(String name, String email, String password) async {
    final response = await _post('/api/auth/register', {
      'displayName': name.trim(),
      'email': email.trim(),
      'password': password,
    });
    if (response.statusCode == 409) {
      throw const AuthException('Email này đã được sử dụng.');
    }
    if (response.statusCode == 400) {
      throw const AuthException('Tên, email hoặc mật khẩu chưa hợp lệ.');
    }
    if (response.statusCode != 201) {
      throw const AuthException('Chưa thể tạo tài khoản. Vui lòng thử lại.');
    }
  }

  Future<Uint8List?> loadAvatar(AuthSession session) async {
    if (!session.hasAvatar) return null;
    final response = await _getPrivate('/api/me/avatar', session.accessToken);
    if (response.statusCode != 200 || response.bodyBytes.isEmpty) return null;
    return response.bodyBytes;
  }

  Future<http.Response> _getPrivate(String path, String token) async {
    return _sendPrivate(http.Request('GET', _baseUrl.resolve(path)), token);
  }

  Future<AuthSession> updateDisplayName(
    AuthSession session,
    String name,
  ) async {
    final request = http.Request('PATCH', _baseUrl.resolve('/api/me'))
      ..headers['Content-Type'] = 'application/json; charset=utf-8'
      ..bodyBytes = utf8.encode(jsonEncode({'displayName': name.trim()}));
    final response = await _sendPrivate(request, session.accessToken);
    if (response.statusCode == 400) {
      throw const AuthException('Tên hiển thị phải có từ 1 đến 100 ký tự.');
    }
    return AuthSession.fromProfile(
      session.accessToken,
      session.expiresAt,
      _jsonObject(response),
    );
  }

  Future<AuthSession> replaceAvatar(
    AuthSession session,
    Uint8List bytes,
  ) async {
    final request =
        http.MultipartRequest('PUT', _baseUrl.resolve('/api/me/avatar'))
          ..files.add(
            http.MultipartFile.fromBytes('image', bytes, filename: 'avatar'),
          );
    final response = await _sendPrivate(request, session.accessToken);
    if (response.statusCode == 413) {
      throw const AuthException(
        'Ảnh vượt quá 5 MB. Vui lòng chọn ảnh nhỏ hơn.',
      );
    }
    if (response.statusCode == 400 || response.statusCode == 415) {
      throw const AuthException(
        'Ảnh chưa hợp lệ. Chọn JPEG hoặc PNG, tối đa 20 triệu điểm ảnh và 10.000 pixel mỗi chiều.',
      );
    }
    return AuthSession.fromProfile(
      session.accessToken,
      session.expiresAt,
      _jsonObject(response),
    );
  }

  Future<http.Response> _sendPrivate(
    http.BaseRequest request,
    String token,
  ) async {
    request.headers['Authorization'] = 'Bearer $token';
    final response = await _send(request);
    if (response.statusCode == 401 || response.statusCode == 403) {
      throw const AuthException(
        'Phiên đăng nhập đã kết thúc. Vui lòng đăng nhập lại.',
        sessionEnded: true,
      );
    }
    return response;
  }

  Future<http.Response> _send(http.BaseRequest request) async {
    // Chặn tự động chuyển hướng sang url khác
    request.followRedirects = false;
    try {
      return await _client
          .send(request)
          .then(http.Response.fromStream)
          .timeout(const Duration(seconds: 12));
    } on TimeoutException {
      throw const AuthException('Máy chủ phản hồi chậm. Vui lòng thử lại.');
    } on http.ClientException {
      throw const AuthException(
        'Không kết nối được với máy chủ. Vui lòng kiểm tra kết nối.',
      );
    }
  }

  Map<String, dynamic> _jsonObject(http.Response response) {
    if (response.statusCode != 200) {
      throw const AuthException(
        'Máy chủ chưa xử lý được yêu cầu. Vui lòng thử lại.',
      );
    }
    try {
      // jsonDecode chuyển Json thành 
      final value = jsonDecode(utf8.decode(response.bodyBytes));
      //  Type Promotion: Tự động thăng cấp kiểu dữ liệu
      if (value is Map<String, dynamic>) return value;
    } on FormatException {
      // JSON sai cấu trúc được chuyển thành AuthException thống nhất bên dưới.
    }
    throw const AuthException('Phản hồi từ máy chủ không hợp lệ.');
  }
}
