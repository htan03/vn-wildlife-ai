import 'dart:async';
import 'dart:convert';

import 'package:material_ui/material_ui.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:vn_wildlife_frontend/app/vn_wildlife_app.dart';
import 'package:vn_wildlife_frontend/features/home/home_screen.dart';

const token = 'test-token';
const password = ' Mật-khẩu ';

http.Response jsonResponse(Object value) => http.Response.bytes(
  utf8.encode(jsonEncode(value)),
  200,
  headers: {'content-type': 'application/json'},
);

http.Response loginResponse({int seconds = 900}) => jsonResponse({
  'accessToken': token,
  'tokenType': 'Bearer',
  'expiresIn': seconds,
});

Future<void> submit(WidgetTester tester) async {
  await tester.enterText(
    find.byType(TextFormField).first,
    ' user@example.com ',
  );
  await tester.enterText(find.byType(TextFormField).last, password);
  final button = find.widgetWithText(FilledButton, 'Đăng nhập');
  await tester.ensureVisible(button);
  await tester.tap(button);
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('Đăng ký, đăng nhập riêng, đăng xuất rồi mở lại form sạch', (
    tester,
  ) async {
    final paths = <String>[];
    var duplicate = true;
    await tester.pumpWidget(
      VnWildlifeApp(
        offline: () async => false,
        client: MockClient((request) async {
          paths.add(request.url.path);
          if (request.url.path == '/api/auth/register') {
            expect(jsonDecode(utf8.decode(request.bodyBytes)), {
              'email': 'user@example.com',
              'displayName': 'Mai',
              'password': password,
            });
            if (duplicate) {
              duplicate = false;
              return http.Response('', 409);
            }
            return http.Response('', 201);
          }
          if (request.url.path == '/api/auth/login') return loginResponse();
          expect(request.headers['Authorization'], 'Bearer $token');
          if (request.url.path == '/api/me/notifications/unread-count') {
            return jsonResponse({'unreadCount': 0});
          }
          return jsonResponse({
            'displayName': 'Mai',
            'email': 'user@example.com',
            'avatarUrl': null,
          });
        }),
      ),
    );
    Future<void> tap(Finder target) async {
      await tester.ensureVisible(target);
      await tester.pumpAndSettle();
      await tester.tap(target);
      await tester.pumpAndSettle();
    }

    await tap(find.text('Đăng ký'));
    final fields = find.byType(TextFormField);
    await tester.enterText(fields.at(0), 'Mai');
    await tester.enterText(fields.at(1), 'user@example.com');
    await tester.enterText(fields.at(2), password);
    await tester.enterText(fields.at(3), 'khác');
    await tap(find.text('Tạo tài khoản'));
    expect(find.text('Hai mật khẩu chưa khớp.'), findsOneWidget);
    expect(paths, isEmpty);
    await tester.enterText(fields.at(3), password);
    await tap(find.text('Tạo tài khoản'));
    expect(find.text('Email này đã được sử dụng.'), findsOneWidget);
    await tap(find.text('Tạo tài khoản'));
    expect(find.byType(HomeScreen), findsNothing);
    expect(
      tester.widget<TextFormField>(fields.first).controller!.text,
      'user@example.com',
    );
    expect(tester.widget<TextFormField>(fields.last).controller!.text, isEmpty);
    await submit(tester);
    expect(find.text('Chào Mai!'), findsOneWidget);
    await tap(find.byTooltip('Mở hồ sơ cá nhân'));
    await tap(find.text('Đăng xuất'));
    expect(find.byType(HomeScreen), findsNothing);
    expect(find.widgetWithText(FilledButton, 'Đăng nhập'), findsOneWidget);
    expect(tester.widget<TextFormField>(fields.last).controller!.text, isEmpty);
    expect(
      tester.state<NavigatorState>(find.byType(Navigator)).canPop(),
      isFalse,
    );
    expect(find.byType(HomeScreen), findsNothing);
    expect(paths, [
      '/api/auth/register',
      '/api/auth/register',
      '/api/auth/login',
      '/api/me',
      '/api/me/notifications/unread-count',
    ]);
  });

  // Bao phủ cả hai nhánh của cùng một luồng để phát hiện việc gửi JWT sai nơi
  // hoặc hiển thị sai tên, ảnh sau khi chuyển từ form sang trang chủ.
  for (final hasAvatar in [false, true]) {
    testWidgets('Đăng nhập và mở hồ sơ (có ảnh: $hasAvatar)', (tester) async {
      final paths = <String>[];
      final client = MockClient((request) async {
        paths.add(request.url.path);
        if (request.url.path == '/api/auth/login') {
          expect(request.method, 'POST');
          expect(request.headers['Authorization'], isNull);
          expect(jsonDecode(utf8.decode(request.bodyBytes)), {
            'email': 'user@example.com',
            'password': password,
          });
          return loginResponse();
        }
        expect(request.method, 'GET');
        expect(request.headers['Authorization'], 'Bearer $token');
        if (request.url.path == '/api/me/notifications/unread-count') {
          return jsonResponse({'unreadCount': 0});
        }
        if (request.url.path == '/api/me') {
          return jsonResponse({
            'displayName': 'Mai Nguyễn',
            'email': 'user@example.com',
            'avatarUrl': hasAvatar ? '/api/me/avatar' : null,
          });
        }
        return http.Response.bytes(
          base64Decode(
            'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=',
          ),
          200,
        );
      });
      await tester.pumpWidget(
        VnWildlifeApp(client: client, offline: () async => false),
      );
      expect(find.byType(HomeScreen), findsNothing);
      await submit(tester);
      expect(paths, [
        '/api/auth/login',
        '/api/me',
        if (hasAvatar) '/api/me/avatar',
        '/api/me/notifications/unread-count',
      ]);
      expect(find.text('Chào Mai Nguyễn!'), findsOneWidget);
      await tester.tap(find.byTooltip('Mở hồ sơ cá nhân'));
      await tester.pumpAndSettle();
      expect(find.text('Mai Nguyễn'), findsOneWidget);
      final avatars = find.byWidgetPredicate(
        (widget) =>
            widget is CircleAvatar &&
            (widget.radius == 17 || widget.radius == 25),
      );
      expect(avatars, findsNWidgets(2));
      expect(
        find.descendant(
          of: avatars,
          matching: find.byIcon(Icons.person_outline),
        ),
        hasAvatar ? findsNothing : findsNWidgets(2),
      );
      expect(
        find.descendant(of: avatars, matching: find.byType(Image)),
        hasAvatar ? findsNWidgets(2) : findsNothing,
      );
      await tester.pumpWidget(const SizedBox());
    });
  }

  testWidgets('Sai thông tin, gửi nhiều lần và thử lại sau lỗi kết nối', (
    tester,
  ) async {
    final pending = Completer<http.Response>();
    var calls = 0;
    await tester.pumpWidget(
      VnWildlifeApp(
        client: MockClient((request) {
          expect(request.url.path, '/api/auth/login');
          calls++;
          if (calls == 1) return pending.future;
          throw http.ClientException('offline');
        }),
      ),
    );
    await submit(tester);
    expect(
      tester.widget<FilledButton>(find.byType(FilledButton)).onPressed,
      isNull,
    );
    await tester.testTextInput.receiveAction(TextInputAction.done);
    expect(calls, 1);
    pending.complete(http.Response('', 401));
    await tester.pumpAndSettle();
    expect(find.text('Email hoặc mật khẩu không hợp lệ.'), findsOneWidget);
    await submit(tester);
    expect(calls, 2);
    expect(find.textContaining('Không kết nối được'), findsOneWidget);
    expect(find.byType(HomeScreen), findsNothing);
  });

  for (final deniedPath in ['/api/me', '/api/me/avatar']) {
    testWidgets('Yêu cầu bị từ chối tại $deniedPath đưa về form', (
      tester,
    ) async {
      await tester.pumpWidget(
        VnWildlifeApp(
          client: MockClient((request) async {
            if (request.url.path == '/api/auth/login') return loginResponse();
            if (request.url.path == deniedPath) return http.Response('', 401);
            return jsonResponse({
              'displayName': 'An',
              'email': 'user@example.com',
              'avatarUrl': '/api/me/avatar',
            });
          }),
        ),
      );
      await submit(tester);
      expect(find.byType(HomeScreen), findsNothing);
      expect(
        find.textContaining('Phiên đăng nhập đã kết thúc'),
        findsOneWidget,
      );
    });
  }

  testWidgets(
    'Ảnh bị thiếu vẫn mở được Home, hết hạn phiên quay về đăng nhập',
    (tester) async {
      await tester.pumpWidget(
        VnWildlifeApp(
          offline: () async => false,
          client: MockClient((request) async {
            if (request.url.path == '/api/auth/login') {
              return loginResponse(seconds: 60);
            }
            if (request.url.path == '/api/me/notifications/unread-count') {
              return jsonResponse({'unreadCount': 0});
            }
            if (request.url.path == '/api/me/notifications') {
              return jsonResponse({
                'content': [],
                'number': 0,
                'totalPages': 0,
                'unreadCount': 0,
              });
            }
            if (request.url.path == '/api/me') {
              return jsonResponse({
                'displayName': 'An',
                'email': 'user@example.com',
                'avatarUrl': '/api/me/avatar',
              });
            }
            return http.Response('', 404);
          }),
        ),
      );
      await submit(tester);
      expect(find.byType(HomeScreen), findsOneWidget);
      expect(
        find.descendant(
          of: find.byTooltip('Mở hồ sơ cá nhân'),
          matching: find.byIcon(Icons.person_outline),
        ),
        findsOneWidget,
      );
      await tester.tap(find.byTooltip('Kết quả kiểm duyệt, 0 chưa đọc'));
      await tester.pumpAndSettle();
      expect(find.text('Thông báo'), findsOneWidget);
      await tester.pump(const Duration(seconds: 61));
      await tester.pumpAndSettle();
      expect(find.text('Thông báo'), findsNothing);
      expect(find.byType(HomeScreen), findsNothing);
      expect(
        find.textContaining('Phiên đăng nhập đã kết thúc'),
        findsOneWidget,
      );
    },
  );

  testWidgets('JWT hết hạn ngoại tuyến vẫn giữ màn hình ghi nhận', (
    tester,
  ) async {
    await tester.pumpWidget(
      VnWildlifeApp(
        offline: () async => true,
        client: MockClient((request) async {
          if (request.url.path == '/api/auth/login') {
            return loginResponse(seconds: 60);
          }
          expect(request.url.path, '/api/me');
          return jsonResponse({
            'id': 'owner-1',
            'displayName': 'An',
            'email': 'user@example.com',
          });
        }),
      ),
    );
    await submit(tester);
    await tester.pump(const Duration(seconds: 61));
    await tester.pumpAndSettle();
    expect(find.byType(HomeScreen), findsOneWidget);
    expect(find.byTooltip('Chụp ảnh ghi nhận'), findsOneWidget);
  });
}
