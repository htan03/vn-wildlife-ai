import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:image/image.dart' as img;
import 'package:material_ui/material_ui.dart';
import 'package:vn_wildlife_frontend/app/vn_wildlife_app.dart';

const _path = '/api/me/notifications';
const _date = '2026-12-25T10:00:00Z';
const _approved = {
  'id': 'n1',
  'type': 'APPROVED',
  'read': false,
  'createdAt': _date,
  'message': 'Loài được xác nhận: Bướm khế.',
  'confirmedSpeciesName': 'Bướm khế',
  'submissionId': 'a1',
  'diaryEntryId': 'd1',
};
const _rejected = {
  'id': 'n2',
  'type': 'REJECTED',
  'read': true,
  'createdAt': _date,
  'message': 'Lý do: Ảnh bị mờ.',
  'rejectionReason': 'Ảnh bị mờ.',
  'submissionId': 'a2',
  'diaryEntryId': null,
};

http.Response _json(Object value) =>
    http.Response.bytes(utf8.encode(jsonEncode(value)), 200);

Future<void> _signIn(
  WidgetTester tester,
  http.Response Function(http.Request) handle,
) async {
  final client = MockClient((request) async {
    if (request.url.path.startsWith(_path)) {
      expect(request.headers['authorization'], 'Bearer review-token');
    }
    return switch (request.url.path) {
      '/api/auth/login' => _json({
        'accessToken': 'review-token',
        'tokenType': 'Bearer',
        'expiresIn': 900,
      }),
      '/api/me' => _json({
        'id': 'owner-1',
        'displayName': 'Người quan sát',
        'email': 'owner@example.test',
      }),
      '/api/me/diary' => _json({'content': [], 'number': 0, 'totalPages': 0}),
      _ => handle(request),
    };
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
  await tester.tap(find.byTooltip('Kết quả kiểm duyệt, 2 chưa đọc'));
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('Mở từng thông báo và điều hướng theo kết quả kiểm duyệt', (
    tester,
  ) async {
    final markedRead = <String>[];
    final photo = img.encodeJpg(img.Image(width: 25, height: 25));
    await _signIn(tester, (request) {
      final path = request.url.path;
      if (request.method == 'PATCH') markedRead.add(path);
      return switch (path) {
        '$_path/unread-count' => _json({'unreadCount': 2}),
        _path => _json({
          'content': [_approved, _rejected],
          'number': 0,
          'totalPages': 1,
          'unreadCount': 2,
        }),
        '$_path/n1' => _json(_approved),
        '$_path/n2' => _json(_rejected),
        '$_path/n1/read' => _json({'id': 'n1', 'read': true, 'unreadCount': 3}),
        '/api/me/diary/d1' => _json({
          'id': 'd1',
          'submissionId': 'a1',
          'speciesId': 'buom-khe',
          'speciesName': 'Bướm khế',
          'capturedAt': _date,
        }),
        '/api/me/submissions/a2' => _json({
          'id': 'a2',
          'clientSubmissionId': 'client-2',
          'capturedAt': _date,
          'status': 'REJECTED',
          'rejectionReason': 'Ảnh bị mờ.',
        }),
        '/api/me/submissions/a1/image' ||
        '/api/me/submissions/a2/image' => http.Response.bytes(
          photo,
          200,
          headers: {'content-type': 'image/jpeg'},
        ),
        _ => http.Response('', 404),
      };
    });
    expect(markedRead, isEmpty);
    expect(find.text('Chưa đọc'), findsOneWidget);
    await tester.tap(find.text('Đóng góp đã được duyệt'));
    await tester.pumpAndSettle();
    expect(markedRead, ['$_path/n1/read']);
    expect(find.text('Quản trị viên xác nhận loài: Bướm khế.'), findsOneWidget);
    await tester.tap(find.text('Mở Nhật ký'));
    await tester.pumpAndSettle();
    expect(find.text('Ghi nhận'), findsOneWidget);
    await tester.pageBack();
    await tester.pumpAndSettle();
    await tester.pageBack();
    await tester.pumpAndSettle();
    expect(find.text('Chưa đọc'), findsNothing);

    await tester.tap(find.text('Đóng góp bị từ chối'));
    await tester.pumpAndSettle();
    expect(find.text('Lý do: Ảnh bị mờ.'), findsOneWidget);
    expect(find.text('Mở Nhật ký'), findsNothing);
    await tester.tap(find.text('Xem đóng góp'));
    await tester.pumpAndSettle();
    expect(find.text('Chi tiết đóng góp'), findsOneWidget);
    expect(markedRead, ['$_path/n1/read']);

    for (var i = 0; i < 3; i++) {
      await tester.pageBack();
      await tester.pumpAndSettle();
    }
    expect(find.byTooltip('Kết quả kiểm duyệt, 3 chưa đọc'), findsOneWidget);
    await tester.pumpWidget(const SizedBox.shrink());
  });

  testWidgets('Lỗi tải chi tiết hoặc xác nhận đọc giữ nguyên trạng thái', (
    tester,
  ) async {
    var detailAvailable = false;
    var readAttempts = 0;
    await _signIn(tester, (request) {
      switch (request.url.path) {
        case '$_path/unread-count':
          return _json({'unreadCount': 2});
        case _path:
          return _json({
            'content': [_approved],
            'number': 0,
            'totalPages': 1,
            'unreadCount': 2,
          });
        case '$_path/n1':
          return detailAvailable ? _json(_approved) : http.Response('', 503);
        case '$_path/n1/read':
          readAttempts++;
          return http.Response('', 503);
        default:
          return http.Response('', 404);
      }
    });
    await tester.tap(find.text('Đóng góp đã được duyệt'));
    await tester.pumpAndSettle();
    expect(readAttempts, 0);
    detailAvailable = true;
    await tester.tap(find.text('Thử lại'));
    await tester.pumpAndSettle();
    expect(readAttempts, 1);
    expect(
      find.text('Chưa xác nhận đã đọc. Vui lòng thử lại.'),
      findsOneWidget,
    );
    await tester.pageBack();
    await tester.pumpAndSettle();
    expect(find.text('Chưa đọc'), findsOneWidget);
    await tester.pageBack();
    await tester.pumpAndSettle();
    expect(find.byTooltip('Kết quả kiểm duyệt, 2 chưa đọc'), findsOneWidget);
    await tester.pumpWidget(const SizedBox.shrink());
  });
}
