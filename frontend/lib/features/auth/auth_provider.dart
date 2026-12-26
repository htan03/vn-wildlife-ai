import 'dart:async';
import 'dart:typed_data';

import 'package:flutter/widgets.dart';

import '../../app/network_status.dart';
import 'auth_api.dart';
import 'auth_session_store.dart';

class AuthProvider extends ChangeNotifier with WidgetsBindingObserver {
  AuthProvider(
    this._api, {
    Future<bool> Function()? offline,
    AuthSessionStore? store,
  }) : _offline = offline ?? isNetworkUnavailable,
       _store = store,
       _restoring = store != null {
    if (store != null) {
      WidgetsBinding.instance.addObserver(this);
      unawaited(_restore());
    }
  }

  final AuthApi _api;
  final Future<bool> Function() _offline;
  final AuthSessionStore? _store;
  final _sessionTokens = <String>{};
  Future<void> _storageQueue = Future.value();
  Future<AuthSession?>? _refreshing;
  AuthSession? _session;
  MemoryImage? _avatar;
  String? _notice;
  Timer? _expiryTimer;
  bool _restoring;
  bool _disposed = false;

  // Đổi số khi kết thúc hoặc thay phiên; không đổi số khi thay JWT trong cùng phiên.
  int _sessionVersion = 0;
  int get sessionVersion => _sessionVersion;
  AuthSession? get session => _session;
  MemoryImage? get avatar => _avatar;
  String? get notice => _notice;
  bool get restoring => _restoring;

  static const _expiredMessage =
      'Phiên đăng nhập đã kết thúc. Vui lòng đăng nhập lại.';
  static const _refreshAhead = Duration(seconds: 20);

  bool ownsToken(String token) =>
      _session != null && _sessionTokens.contains(token);

  Future<void> _persist(AuthSession? session) {
    final store = _store;
    if (store == null) return Future.value();
    // Ghi/xóa theo thứ tự để phản hồi cũ không ghi đè lần đăng xuất.
    _storageQueue = _storageQueue.then((_) async {
      try {
        await store.write(session);
      } catch (_) {
        if (session != null) {
          try {
            await store.write(null);
          } catch (_) {
            // Vẫn cho dùng phiên trong RAM nếu vùng lưu an toàn gặp lỗi.
          }
        }
      }
    });
    return _storageQueue;
  }

  Future<void> _restore() async {
    final version = _sessionVersion;
    try {
      final saved = await _store!.read();
      if (_disposed || version != _sessionVersion || saved == null) return;
      if (!(saved.refreshExpiresAt?.isAfter(DateTime.now()) ?? false) ||
          saved.refreshToken == null ||
          saved.userId == null) {
        await _persist(null);
        return;
      }
      _session = saved;
      _sessionTokens.add(saved.accessToken);
      await ensureFreshSession();
      if (version != _sessionVersion || _disposed) return;
      _schedule();
      final active = _session;
      if (active != null &&
          active.hasAvatar &&
          active.expiresAt.isAfter(DateTime.now())) {
        unawaited(_loadAvatar(active));
      }
    } on FormatException {
      if (version == _sessionVersion) await _persist(null);
    } on TypeError {
      if (version == _sessionVersion) await _persist(null);
    } catch (_) {
      // Lỗi vùng lưu không ngăn người dùng đăng nhập lại.
    } finally {
      if (!_disposed) {
        _restoring = false;
        notifyListeners();
      }
    }
  }

  Future<void> login(String email, String password) async {
    final version = ++_sessionVersion;
    final session = await _api.login(email, password);
    if (version != _sessionVersion) {
      unawaited(_revoke(session.refreshToken));
      return;
    }
    _refreshing = null;
    _sessionTokens
      ..clear()
      ..add(session.accessToken);
    _session = session;
    _avatar = null;
    _notice = null;
    _schedule();
    await _persist(session);
    if (version != _sessionVersion) return;
    notifyListeners();
    if (session.hasAvatar) unawaited(_loadAvatar(session));
  }

  void _schedule({bool retry = false}) {
    _expiryTimer?.cancel();
    final session = _session;
    if (session == null) return;
    final refreshExpiry = session.refreshExpiresAt;
    final now = DateTime.now();
    var nextCheck = retry
        ? now.add(const Duration(seconds: 30))
        : session.expiresAt.subtract(
            session.refreshToken == null ? Duration.zero : _refreshAhead,
          );
    if (refreshExpiry != null && refreshExpiry.isBefore(nextCheck)) {
      nextCheck = refreshExpiry;
    }
    _expiryTimer = Timer(nextCheck.difference(now), () async {
      if (!identical(_session, session)) return;
      if (session.refreshToken == null) {
        final offline = await _offline();
        if (!identical(_session, session)) return;
        if (offline) {
          notifyListeners();
        } else {
          requireSignIn(session.accessToken);
        }
        return;
      }
      await ensureFreshSession();
    });
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) unawaited(ensureFreshSession());
  }

  Future<AuthSession?> ensureFreshSession({String? rejectedToken}) {
    final session = _session;
    if (session == null || session.refreshToken == null) {
      return Future.value(session);
    }
    if (rejectedToken != null && !ownsToken(rejectedToken)) {
      return Future.value(null);
    }
    final now = DateTime.now();
    if (!session.refreshExpiresAt!.isAfter(now)) {
      _endSession(notice: _expiredMessage);
      return Future.value(null);
    }
    final force = rejectedToken == session.accessToken;
    if (!force && session.expiresAt.isAfter(now.add(_refreshAhead))) {
      return Future.value(session);
    }
    // Tất cả yêu cầu chờ cùng một lần đổi refresh token.
    return _refreshing ??= _refresh(session, _sessionVersion).whenComplete(() {
      if (ownsToken(session.accessToken)) _refreshing = null;
    });
  }

  Future<AuthSession?> _refresh(AuthSession session, int version) async {
    try {
      if (await _offline()) {
        if (version != _sessionVersion) return null;
        _schedule(retry: true);
        return _session;
      }
      if (version != _sessionVersion) return null;
      final refreshed = await _api.refresh(session);
      if (version != _sessionVersion) {
        // Server có thể đã đổi token cùng lúc người dùng bấm đăng xuất.
        unawaited(_revoke(refreshed.refreshToken));
        return null;
      }
      _session = refreshed;
      _sessionTokens.add(refreshed.accessToken);
      _schedule();
      await _persist(refreshed);
      if (version != _sessionVersion) return null;
      notifyListeners();
      return _session;
    } catch (error) {
      if (version != _sessionVersion) return null;
      if (error is AuthException && error.sessionEnded) {
        _endSession(notice: _expiredMessage);
        return null;
      }
      _schedule(retry: true);
      return _session;
    }
  }

  Future<void> _loadAvatar(AuthSession session) async {
    final previousImage = _avatar;
    try {
      final bytes = await _api.loadAvatar(session);
      if (!ownsToken(session.accessToken) ||
          previousImage != _avatar ||
          bytes == null) {
        return;
      }
      _avatar = MemoryImage(bytes);
      notifyListeners();
    } on AuthException catch (error) {
      if (ownsToken(session.accessToken) && error.sessionEnded) {
        requireSignIn(session.accessToken);
      }
    }
  }

  void invalidateToken(String token) {
    if (_session?.accessToken == token) _endSession(notice: _expiredMessage);
  }

  void requireSignIn(String token, {bool accessDenied = false}) {
    if (_session?.accessToken != token) return;
    if (!accessDenied && _session?.refreshToken != null) {
      unawaited(ensureFreshSession(rejectedToken: token));
      return;
    }
    _endSession(
      notice: accessDenied
          ? 'Tài khoản hiện không có quyền truy cập. Vui lòng kiểm tra lại.'
          : _expiredMessage,
    );
  }

  Future<String> updateDisplayName(String name) async {
    final updated = await _saveProfile(
      (session) => _api.updateDisplayName(session, name),
    );
    return updated.displayName;
  }

  Future<void> replaceAvatar(Uint8List bytes) async {
    await _saveProfile(
      (session) => _api.replaceAvatar(session, bytes),
      uploadedAvatar: bytes,
    );
  }

  Future<AuthSession> _saveProfile(
    Future<AuthSession> Function(AuthSession) request, {
    Uint8List? uploadedAvatar,
  }) async {
    final version = _sessionVersion;
    final active = _session;
    final session =
        active != null &&
            active.expiresAt.isAfter(DateTime.now().add(_refreshAhead))
        ? active
        : await ensureFreshSession();
    if (session == null || !session.expiresAt.isAfter(DateTime.now())) {
      throw AuthException(
        session == null
            ? _expiredMessage
            : 'Chưa làm mới được phiên. Vui lòng thử lại.',
        sessionEnded: session == null,
      );
    }
    if (version != _sessionVersion) {
      throw const AuthException(_expiredMessage, sessionEnded: true);
    }
    try {
      AuthSession profile;
      try {
        profile = await request(session);
      } on AuthException catch (error) {
        if (!error.sessionEnded ||
            session.refreshToken == null ||
            version != _sessionVersion) {
          rethrow;
        }
        final refreshed = await ensureFreshSession(
          rejectedToken: session.accessToken,
        );
        if (refreshed == null ||
            refreshed.accessToken == session.accessToken ||
            version != _sessionVersion) {
          rethrow;
        }
        profile = await request(refreshed);
      }
      if (version != _sessionVersion) {
        throw const AuthException(_expiredMessage, sessionEnded: true);
      }
      final updated = _session!.withProfile(profile);
      _session = updated;
      _schedule();
      if (uploadedAvatar != null) _avatar = MemoryImage(uploadedAvatar);
      await _persist(updated);
      if (version != _sessionVersion) {
        throw const AuthException(_expiredMessage, sessionEnded: true);
      }
      notifyListeners();
      if (uploadedAvatar != null) unawaited(_loadAvatar(updated));
      return updated;
    } on AuthException catch (error) {
      if (version == _sessionVersion &&
          error.sessionEnded &&
          session.refreshToken == null) {
        _endSession(notice: _expiredMessage);
      }
      rethrow;
    }
  }

  Future<void> _revoke(String? refreshToken) async {
    if (refreshToken == null) return;
    try {
      await _api.revoke(refreshToken);
    } catch (_) {
      // Đăng xuất trên thiết bị vẫn thành công khi ngoại tuyến.
    }
  }

  void logout() {
    final token = _session?.refreshToken;
    _endSession();
    unawaited(_revoke(token));
  }

  void _endSession({String? notice}) {
    _sessionVersion++;
    _expiryTimer?.cancel();
    _refreshing = null;
    _sessionTokens.clear();
    _session = null;
    _avatar = null;
    _notice = notice;
    unawaited(_persist(null));
    notifyListeners();
  }

  @override
  void dispose() {
    _disposed = true;
    _sessionVersion++;
    _session = null;
    _sessionTokens.clear();
    _expiryTimer?.cancel();
    if (_store != null) WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }
}
