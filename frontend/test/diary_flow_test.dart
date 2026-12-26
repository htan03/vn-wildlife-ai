import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:image/image.dart' as img;
import 'package:material_ui/material_ui.dart';
import 'package:vn_wildlife_frontend/app/api_server.dart';
import 'package:vn_wildlife_frontend/app/vn_wildlife_app.dart';

http.Response _json(Object value) => http.Response.bytes(
  utf8.encode(jsonEncode(value)),
  200,
  headers: {'content-type': 'application/json'},
);

void main() {
  for (final status in [403, 401]) {
    testWidgets('Nhật ký HTTP $status xử lý đúng phiên đăng nhập', (
      tester,
    ) async {
      var diaryStatus = status;
      final client = MockClient((request) async {
        switch (request.url.path) {
          case '/api/auth/login':
            return _json({
              'accessToken': 'journal-token',
              'tokenType': 'Bearer',
              'expiresIn': 900,
            });
          case '/api/me':
            return _json({
              'id': 'owner-1',
              'displayName': 'Người quan sát',
              'email': 'owner@example.test',
            });
          case '/api/me/diary':
            if (diaryStatus != 200) return http.Response('', diaryStatus);
            return _json({'content': [], 'number': 0, 'totalPages': 0});
          default:
            throw StateError(
              'Request ngoài phạm vi kiểm thử: ${request.url.path}',
            );
        }
      });
      addTearDown(client.close);
      await tester.pumpWidget(
        VnWildlifeApp(client: client, offline: () async => false),
      );
      await tester.enterText(
        find.byType(TextFormField).first,
        'owner@example.test',
      );
      await tester.enterText(find.byType(TextFormField).last, 'mat-khau');
      await tester.tap(find.widgetWithText(FilledButton, 'Đăng nhập'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Nhật ký'));
      await tester.pumpAndSettle();

      if (status == 403) {
        expect(find.text('Nhật ký của tôi'), findsOneWidget);
        expect(
          find.text('Máy chủ từ chối quyền truy cập Nhật ký.'),
          findsOneWidget,
        );
        expect(find.byType(TextFormField), findsNothing);
        diaryStatus = 200;
        await tester.tap(find.text('Thử lại'));
        await tester.pumpAndSettle();
        expect(find.text('Chưa có quan sát được xác nhận.'), findsOneWidget);
      } else {
        expect(find.text('Nhật ký của tôi'), findsNothing);
        expect(
          find.textContaining('Phiên đăng nhập đã kết thúc'),
          findsOneWidget,
        );
      }
      await tester.pumpWidget(const SizedBox.shrink());
    });
  }

  testWidgets('Nhật ký dùng loài đã xác nhận và mở được Wiki, đóng góp gốc', (
    tester,
  ) async {
    const entry = {
      'id': 'd1', 'submissionId': 'a1', 'speciesId': 'confirmed-species',
      'speciesName': 'Loài đã xác nhận', 'capturedAt': '2026-12-25T10:00:00Z',
      // App phải dùng API ảnh của đóng góp trên cùng máy chủ, không chuyển JWT theo URL này.
      'imageUrl': 'https://example.test/ignore.jpg',
    };
    final photo = img.encodeJpg(img.Image(width: 25, height: 25));
    final paths = <String>[];
    final client = MockClient((request) async {
      expect(request.url.host, apiServerAddress().host);
      paths.add(request.url.path);
      if (request.url.path.startsWith('/api/me/')) {
        expect(request.headers['authorization'], 'Bearer journal-token');
      }
      switch (request.url.path) {
        case '/api/auth/login':
          return _json({
            'accessToken': 'journal-token',
            'tokenType': 'Bearer',
            'expiresIn': 900,
          });
        case '/api/me':
          return _json({
            'id': 'owner-1',
            'displayName': 'Người quan sát',
            'email': 'owner@example.test',
          });
        case '/api/me/diary':
          final page = int.parse(request.url.queryParameters['page']!);
          final recent = request.url.queryParameters['size'] == '3';
          return _json({
            'content': page == 0
                ? [entry]
                : [
                    {
                      ...entry,
                      'id': 'd2',
                      'speciesName': 'Ghi nhận tháng trước',
                      'capturedAt': '2026-11-12T00:00:00Z',
                    },
                  ],
            'number': page,
            'totalPages': recent ? 1 : 2,
          });
        case '/api/me/diary/d1':
          return _json(entry);
        case '/api/me/submissions/a1/image':
          return http.Response.bytes(
            photo,
            200,
            headers: {'content-type': 'image/jpeg'},
          );
        case '/api/me/submissions/a1':
          return _json({
            'id': 'a1',
            'clientSubmissionId': 'client-1',
            'capturedAt': entry['capturedAt'],
            'status': 'APPROVED',
            'predictedSpeciesId': 'predicted-species',
            'predictedSpeciesName': 'Loài AI dự đoán',
            'confirmedSpeciesId': 'confirmed-species',
            'confirmedSpeciesName': entry['speciesName'],
            'confidence': 0.95,
          });
        case '/api/species/confirmed-species':
          return _json({
            'id': 'confirmed-species',
            'displayName': entry['speciesName'],
            'active': true,
            'updatedAt': 'v1',
            'conservationStatus': 'EN',
            'summary': 'Mô tả Wiki của loài.',
          });
        case '/api/species/predicted-species':
          return _json({
            'id': 'predicted-species',
            'displayName': 'Loài AI dự đoán',
            'active': true,
            'updatedAt': 'v1',
          });
        default:
          throw StateError(
            'Request ngoài phạm vi kiểm thử: ${request.url.path}',
          );
      }
    });
    addTearDown(client.close);
    tester.view.devicePixelRatio = 1;
    tester.view.physicalSize = const Size(450, 1100);
    addTearDown(tester.view.resetDevicePixelRatio);
    addTearDown(tester.view.resetPhysicalSize);
    await tester.pumpWidget(
      VnWildlifeApp(client: client, offline: () async => false),
    );
    await tester.enterText(
      find.byType(TextFormField).first,
      'owner@example.test',
    );
    await tester.enterText(find.byType(TextFormField).last, 'mat-khau');
    await tester.tap(find.widgetWithText(FilledButton, 'Đăng nhập'));
    await tester.pumpAndSettle();

    expect(find.text('Nhật ký gần đây'), findsOneWidget);
    expect(find.text('Loài đã xác nhận'), findsOneWidget);
    expect(find.text('Hạc cổ trắng'), findsNothing);
    await tester.tap(find.text('Nhật ký'));
    await tester.pumpAndSettle();
    expect(find.text('Tháng 12, 2026'), findsOneWidget);
    expect(find.text('Loài AI dự đoán'), findsNothing);
    await tester.tap(find.text('Xem thêm'));
    await tester.pumpAndSettle();
    expect(find.text('Tháng 11, 2026'), findsOneWidget);
    expect(find.text('Ghi nhận tháng trước'), findsOneWidget);

    await tester.tap(find.text('Loài đã xác nhận'));
    await tester.pumpAndSettle();
    expect(find.text('Ghi nhận'), findsOneWidget);
    expect(find.text('Bảo tồn · Nguy cấp (EN)'), findsOneWidget);
    expect(find.text('Loài AI dự đoán'), findsNothing);
    expect(find.text('Xem mật độ ghi nhận'), findsNothing);
    await tester.tap(find.text('Xem Wiki'));
    await tester.pumpAndSettle();
    expect(find.text('Chi tiết loài'), findsOneWidget);
    expect(find.text('Nguy cấp (EN)'), findsOneWidget);
    await tester.pageBack();
    await tester.pumpAndSettle();
    await tester.tap(find.text('Xem đóng góp gốc'));
    await tester.pumpAndSettle();
    expect(find.text('Chi tiết đóng góp'), findsOneWidget);
    expect(find.text('Loài AI dự đoán'), findsOneWidget);
    expect(paths, contains('/api/me/diary/d1'));
    expect(paths, contains('/api/me/submissions/a1/image'));
    await tester.pumpWidget(const SizedBox.shrink());
  });
}
