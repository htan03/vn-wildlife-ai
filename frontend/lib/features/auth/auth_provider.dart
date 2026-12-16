import 'dart:async';
import 'dart:typed_data';

import 'package:flutter/foundation.dart' show ChangeNotifier;
import 'package:flutter/painting.dart';

import 'auth_api.dart';

/// Giữ phiên JWT và hồ sơ đã được máy chủ xác nhận trong bộ nhớ của ứng dụng.
/// Các màn hình đọc chung đối tượng này. Việc gửi HTTP vẫn do AuthApi thực hiện.
class AuthProvider extends ChangeNotifier {
  AuthProvider(this._api);

  final AuthApi _api;
  AuthSession? _session;
  MemoryImage? _avatar;
  String? _notice;
  Timer? _expiryTimer;

  // Mỗi lượt đăng nhập có một số riêng. Khi đăng xuất hoặc hủy Provider,tăng số này để phản hồi đang đi trên mạng không cập nhật nhầm tài khoản.
  int _sessionVersion = 0;

  AuthSession? get session => _session;
  MemoryImage? get avatar => _avatar;
  String? get notice => _notice;

  static const _expiredMessage =
      'Phiên đăng nhập đã kết thúc. Vui lòng đăng nhập lại.';

  Future<void> login(String email, String password) async {
    final version = ++_sessionVersion;
    final session = await _api.login(email, password);
    if (version != _sessionVersion) return;

    _session = session;
    _avatar = null;
    _notice = null;
    // Thời gian, hành động. Timer được đặt trong Event Loop của Dả
    _expiryTimer?.cancel();
    _expiryTimer = Timer(
      session.expiresAt.difference(DateTime.now()),
      () => _endSession(notice: _expiredMessage),
    );
    notifyListeners();
    // Trang chủ có thể hiện tên ngay trong lúc ứng dụng tải ảnh có bảo vệ bằng JWT.
    if (session.hasAvatar) unawaited(_loadAvatar(session));
  }

  Future<void> _loadAvatar(AuthSession session) async {
    final version = _sessionVersion;
    final previousImage = _avatar;
    try {
      final bytes = await _api.loadAvatar(session);
      // Trong cùng một phiên, ảnh cũ tải chậm có thể về sau lần đổi ảnh mới.
      if (version != _sessionVersion ||
          previousImage != _avatar ||
          bytes == null) {
        return;
      }
      _avatar = MemoryImage(bytes);
      notifyListeners();
    } on AuthException catch (error) {
      if (version == _sessionVersion && error.sessionEnded) {
        _endSession(notice: _expiredMessage);
      }
    }
  }

  AuthSession get _currentSession =>
      _session ??
      (throw const AuthException(_expiredMessage, sessionEnded: true));

  Future<String> updateDisplayName(String name) async {
    final updated = await _saveProfile(
      _api.updateDisplayName(_currentSession, name),
    );
    return updated.displayName;
  }

  Future<void> replaceAvatar(Uint8List bytes) async {
    await _saveProfile(
      _api.replaceAvatar(_currentSession, bytes),
      uploadedAvatar: bytes,
    );
  }

  Future<AuthSession> _saveProfile(
    Future<AuthSession> request, {
    Uint8List? uploadedAvatar,
  }) async {
    final version = _sessionVersion;
    try {
      final updated = await request;
      if (version != _sessionVersion) {
        throw const AuthException(_expiredMessage, sessionEnded: true);
      }
      _session = updated;
      // Sau khi máy chủ lưu thành công, hiện ngay ảnh đã chọn. Lần tải tiếp
      if (uploadedAvatar != null) _avatar = MemoryImage(uploadedAvatar);
      notifyListeners();
      if (uploadedAvatar != null) unawaited(_loadAvatar(updated));
      return updated;
    } on AuthException catch (error) {
      if (version == _sessionVersion && error.sessionEnded) {
        _endSession(notice: _expiredMessage);
      }
      rethrow;
    }
  }

  void logout() => _endSession();

  void _endSession({String? notice}) {
    _sessionVersion++;
    _expiryTimer?.cancel();
    _session = null;
    _avatar = null;
    _notice = notice;
    notifyListeners();
  }

  @override
  void dispose() {
    _sessionVersion++;
    _expiryTimer?.cancel();
    super.dispose();
  }
}
