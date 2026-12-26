import 'dart:async';
import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:vn_wildlife_frontend/features/auth/auth_api.dart';
import 'package:vn_wildlife_frontend/features/auth/auth_provider.dart';
import 'package:vn_wildlife_frontend/features/auth/auth_session_store.dart';
import 'package:vn_wildlife_frontend/features/auth/authenticated_client.dart';

const _profile = {
  'id': 'owner',
  'email': 'user@example.test',
  'displayName': 'An',
};
final _server = Uri.parse('http://localhost:8080');

class _Store implements AuthSessionStore {
  _Store([this.stored]);
  AuthSession? stored;

  @override
  Future<AuthSession?> read() async => stored;

  @override
  Future<void> write(AuthSession? session) async => stored = session;
}

http.Response _json(Map<String, Object?> data) =>
    http.Response(jsonEncode(data), 200);

Map<String, Object?> _tokens(String access, String refresh) => {
  'accessToken': access,
  'tokenType': 'Bearer',
  'expiresIn': 900,
  'refreshToken': refresh,
  'refreshExpiresAt': DateTime.now()
      .add(const Duration(days: 7))
      .toIso8601String(),
  'user': _profile,
};

Future<void> _restored(AuthProvider auth) async {
  if (!auth.restoring) return;
  final ready = Completer<void>();
  void listener() {
    if (!auth.restoring && !ready.isCompleted) ready.complete();
  }

  auth.addListener(listener);
  await ready.future;
  auth.removeListener(listener);
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test(
    'Hai phản hồi 401 cùng dùng một lần refresh và giữ nguyên nội dung gửi lại',
    () async {
      final store = _Store();
      final oldRequests = Completer<void>();
      final allowedToRefresh = Completer<void>();
      final requestBodies = <String>[];
      var refreshes = 0;
      var rejected = 0;
      final client = MockClient((request) async {
        switch (request.url.path) {
          case '/api/auth/login':
            return _json(_tokens('jwt-1', 'rotate-1'));
          case '/api/me':
            return _json(_profile);
          case '/api/auth/refresh':
            ++refreshes;
            expect(request.headers['authorization'], isNull);
            expect(jsonDecode(request.body), {'refreshToken': 'rotate-1'});
            await allowedToRefresh.future;
            return _json(_tokens('jwt-2', 'rotate-2'));
          case '/api/auth/logout':
            expect(jsonDecode(request.body), {'refreshToken': 'rotate-2'});
            return http.Response('', 204);
          default:
            requestBodies.add(request.body);
            if (request.headers['authorization'] == 'Bearer jwt-1') {
              if (++rejected == 2) oldRequests.complete();
              return http.Response('', 401);
            }
            expect(request.headers['authorization'], 'Bearer jwt-2');
            return http.Response('', 200);
        }
      });
      final auth = AuthProvider(
        AuthApi(client, baseUrl: _server),
        offline: () async => false,
        store: store,
      );
      addTearDown(auth.dispose);
      await _restored(auth);
      await auth.login('user@example.test', 'password');
      expect(store.stored?.refreshToken, 'rotate-1');

      final authenticated = AuthenticatedClient(client, auth, _server);
      final results = [
        authenticated.post(
          _server.resolve('/api/submissions'),
          headers: {'Authorization': 'Bearer jwt-1'},
          body: 'ghi nhận',
        ),
        authenticated.get(
          _server.resolve('/api/map/regions'),
          headers: {'Authorization': 'Bearer jwt-1'},
        ),
      ];
      await oldRequests.future;
      allowedToRefresh.complete();
      expect((await Future.wait(results)).map((r) => r.statusCode), [200, 200]);
      expect(refreshes, 1);
      expect(requestBodies.where((body) => body == 'ghi nhận'), hasLength(2));
      expect(store.stored?.refreshToken, 'rotate-2');
      auth.logout();
      await Future<void>.delayed(Duration.zero);
      expect(store.stored, isNull);
    },
  );

  test('Mở lại app ngoại tuyến giữ danh tính; có mạng thì làm mới phiên đã hết hạn JWT', () async {
    final store = _Store(
      AuthSession.fromProfile(
        'old',
        DateTime.now().subtract(const Duration(minutes: 1)),
        _profile,
        refreshToken: 'restore',
        refreshExpiresAt: DateTime.now().add(const Duration(days: 1)),
      ),
    );
    var offline = true;
    var reject = false;
    var refreshes = 0;
    final client = MockClient((request) async {
      expect(request.url.path, '/api/auth/refresh');
      ++refreshes;
      return reject
          ? http.Response('', 401)
          : _json(_tokens('new', 'new-refresh'));
    });
    final auth = AuthProvider(
      AuthApi(client, baseUrl: _server),
      offline: () async => offline,
      store: store,
    );
    addTearDown(auth.dispose);
    await _restored(auth);
    expect(auth.session?.userId, 'owner');
    expect(auth.session?.accessToken, 'old');
    expect(refreshes, 0);

    offline = false;
    expect((await auth.ensureFreshSession())?.accessToken, 'new');
    expect(store.stored?.refreshToken, 'new-refresh');
    reject = true;
    expect(await auth.ensureFreshSession(rejectedToken: 'new'), isNull);
    await Future<void>.delayed(Duration.zero);
    expect(auth.session, isNull);
    expect(store.stored, isNull);
  });
}
