import 'package:http/http.dart' as http;

import 'auth_provider.dart';

class AuthenticatedClient extends http.BaseClient {
  AuthenticatedClient(this._inner, this._auth, this._server);

  final http.Client _inner;
  final AuthProvider _auth;
  final Uri _server;

  @override
  Future<http.StreamedResponse> send(http.BaseRequest request) async {
    final uri = request.url;
    final header = request.headers['Authorization'];
    if (uri.origin != _server.origin ||
        header == null ||
        !header.startsWith('Bearer ')) {
      return _inner.send(request);
    }

    final token = header.substring(7);
    if (!_auth.ownsToken(token)) return _empty(401);
    if (_auth.session?.refreshToken == null) return _inner.send(request);
    final version = _auth.sessionVersion;
    final session = await _auth.ensureFreshSession();
    if (version != _auth.sessionVersion || session == null) return _empty(401);
    if (!session.expiresAt.isAfter(DateTime.now())) return _empty(503);

    // Gửi lại đúng nội dung (kể cả multipart) chỉ khi JWT bị từ chối 401.
    final bytes = await request.finalize().toBytes();
    Future<http.StreamedResponse> sendWith(String accessToken) {
      if (version != _auth.sessionVersion) return Future.value(_empty(401));
      final copy = http.Request(request.method, uri)
        ..followRedirects = false
        ..persistentConnection = request.persistentConnection
        ..bodyBytes = bytes
        ..headers.addAll(request.headers)
        ..headers['Authorization'] = 'Bearer $accessToken';
      return _inner.send(copy);
    }

    final response = await sendWith(session.accessToken);
    if (response.statusCode != 401 || version != _auth.sessionVersion) {
      return response;
    }
    await response.stream.drain<void>();
    final updated = await _auth.ensureFreshSession(
      rejectedToken: session.accessToken,
    );
    if (version != _auth.sessionVersion || updated == null) return _empty(401);
    if (updated.accessToken == session.accessToken) return _empty(503);
    final retry = await sendWith(updated.accessToken);
    if (retry.statusCode == 401) _auth.invalidateToken(updated.accessToken);
    return retry;
  }

  http.StreamedResponse _empty(int status) =>
      http.StreamedResponse(const Stream<List<int>>.empty(), status);
}
