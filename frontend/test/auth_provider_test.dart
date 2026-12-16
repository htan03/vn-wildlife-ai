import 'dart:async';
import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:vn_wildlife_frontend/features/auth/auth_api.dart';
import 'package:vn_wildlife_frontend/features/auth/auth_provider.dart';

void main() {
  test(
    'Phản hồi hồ sơ và ảnh của phiên trước không ảnh hưởng phiên mới',
    () async {
      final oldName = Completer<http.Response>();
      final oldAvatar = Completer<http.Response>();
      final avatarRequested = Completer<void>();
      var logins = 0;

      http.Response profile(String name, {bool hasAvatar = false}) =>
          http.Response(
            jsonEncode({
              'displayName': name,
              'email': '$name@example.com',
              'avatarUrl': hasAvatar ? '/api/me/avatar' : null,
            }),
            200,
          );

      final client = MockClient((request) async {
        if (request.url.path == '/api/auth/login') {
          return http.Response(
            jsonEncode({
              'accessToken': 'token-${++logins}',
              'expiresIn': 900,
              'tokenType': 'Bearer',
            }),
            200,
          );
        }
        if (request.url.path == '/api/me/avatar') {
          avatarRequested.complete();
          return oldAvatar.future;
        }
        if (request.method == 'PATCH') return oldName.future;
        final firstUser = request.headers['Authorization'] == 'Bearer token-1';
        return profile(firstUser ? 'An' : 'Mai', hasAvatar: firstUser);
      });
      final auth = AuthProvider(AuthApi(client));
      addTearDown(client.close);
      addTearDown(auth.dispose);

      await auth.login('An@example.com', 'password');
      await avatarRequested.future;
      final save = auth.updateDisplayName('An Nguyen');
      auth.logout();
      await auth.login('Mai@example.com', 'password');

      // Hai yêu cầu của An mới trả về sau khi Mai đăng nhập. Kể cả phản hồi
      // từ chối JWT cũ cũng chỉ thuộc về An, phiên của Mai vẫn hợp lệ.
      final savedTooLate = expectLater(
        save,
        throwsA(
          isA<AuthException>().having(
            (e) => e.sessionEnded,
            'sessionEnded',
            true,
          ),
        ),
      );
      oldName.complete(profile('An Nguyen'));
      oldAvatar.complete(http.Response('', 401));
      await savedTooLate;
      await Future<void>.delayed(Duration.zero);
      expect(auth.session?.displayName, 'Mai');
      expect(auth.session?.accessToken, 'token-2');
      expect(auth.avatar, isNull);
      expect(auth.notice, isNull);
    },
  );
}
