import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:connectivity_plus/connectivity_plus.dart';
import 'package:material_ui/material_ui.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:hive_ce_flutter/hive_flutter.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:vn_wildlife_frontend/features/wiki/wiki_repository.dart';
import 'package:vn_wildlife_frontend/features/wiki/wiki_screen.dart';

void main() {
  testWidgets(
    'Danh sách tải ảnh theo thẻ, hiện biểu tượng khi thiếu ảnh và thử lại khi làm mới',
    (tester) async {
      tester.view.physicalSize = const Size(400, 600);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);

      final imageBytes = base64Decode(
        'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=',
      );
      const visibleCover = '/media/species/visible.png';
      const missingCover = '/media/species/missing.png';
      const offscreenCover = '/media/species/offscreen.png';
      final coverRequests = <String>[];
      var coverRestored = false;
      final rows = [
        for (var i = 0; i < 15; i++)
          {
            'id': '$i',
            'displayName': 'Loài $i',
            'active': true,
            'updatedAt': 'v1',
            'coverImageUrl': const {
              0: visibleCover,
              2: missingCover,
              14: offscreenCover,
            }[i],
          },
      ];
      final connections = StreamController<List<ConnectivityResult>>();
      final client = MockClient((request) async {
        final path = request.url.path;
        if (path.startsWith('/media/species/')) {
          coverRequests.add(path);
          if (path == missingCover && !coverRestored) {
            return http.Response('', 404);
          }
          return http.Response.bytes(
            imageBytes,
            200,
            headers: {'content-type': 'image/png'},
          );
        }
        final body = path == '/api/species'
            ? {
                'number': 0,
                'totalElements': rows.length,
                'last': true,
                'content': rows,
              }
            : rows[int.parse(request.url.pathSegments.last)];
        return http.Response.bytes(utf8.encode(jsonEncode(body)), 200);
      });
      final repo = WikiRepository(
        client,
        openCache: () =>
            Hive.openBox<String>('wiki_thumbnail_test', bytes: Uint8List(0)),
      );
      addTearDown(client.close);
      addTearDown(repo.dispose);
      addTearDown(connections.close);

      await tester.pumpWidget(
        MaterialApp(
          home: Scaffold(
            body: WikiScreen(
              repository: repo,
              connectivityChanges: connections.stream,
            ),
          ),
        ),
      );
      await tester.pumpAndSettle();

      Finder inTile(int index, Finder widget) => find.descendant(
        of: find.widgetWithText(ListTile, 'Loài $index'),
        matching: widget,
      );
      final placeholder = find.byIcon(Icons.menu_book_outlined);
      expect(inTile(0, find.byType(Image)), findsOneWidget);
      expect(inTile(1, placeholder), findsOneWidget);
      expect(inTile(2, placeholder), findsOneWidget);
      expect(coverRequests, contains(missingCover));
      expect(coverRequests, isNot(contains(offscreenCover)));

      // Mô phỏng ảnh đã có lại trên server. Làm mới chỉ thử lại ảnh từng lỗi
      // khi URL các ảnh thành công đang hiển thị vẫn giữ nguyên.
      coverRestored = true;
      await tester.tap(find.byTooltip('Làm mới Wiki'));
      await tester.pumpAndSettle();
      expect(inTile(2, find.byType(Image)), findsOneWidget);
      expect(coverRequests.where((path) => path == visibleCover), hasLength(1));

      await tester.scrollUntilVisible(
        find.text('Loài 14'),
        250,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.pumpAndSettle();
      expect(coverRequests, contains(offscreenCover));
      expect(inTile(14, find.byType(Image)), findsOneWidget);
      await tester.pumpWidget(const SizedBox());
    },
  );

  testWidgets('Wiki tự tải lại khi có mạng và cập nhật cả bài đang mở', (
    tester,
  ) async {
    final connections = StreamController<List<ConnectivityResult>>.broadcast();
    var offline = true;
    var visible = true;
    final row = {
      'id': 'a',
      'displayName': 'Hạc cổ trắng',
      'active': true,
      'updatedAt': 'v1',
      'animalGroup': 'BIRD',
    };
    final repo = WikiRepository(
      MockClient((request) async {
        if (offline) throw http.ClientException('offline');
        final body = request.url.path == '/api/species'
            ? {
                'number': 0,
                'totalElements': visible ? 1 : 0,
                'last': true,
                'content': [if (visible) row],
              }
            : {
                ...row,
                'habitat': 'Đầm lầy',
                'descriptionHtml': '<p>Loài chim nước.</p>',
              };
        return http.Response.bytes(utf8.encode(jsonEncode(body)), 200);
      }),
      openCache: () =>
          Hive.openBox<String>('wiki_widget_test', bytes: Uint8List(0)),
    );
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: WikiScreen(
            repository: repo,
            connectivityChanges: connections.stream,
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.textContaining('Chưa tải được Wiki'), findsOneWidget);
    offline = false;
    connections.add([ConnectivityResult.wifi]);
    await tester.pumpAndSettle();
    expect(find.text('Hạc cổ trắng'), findsOneWidget);
    await tester.tap(find.text('Hạc cổ trắng'));
    await tester.pumpAndSettle();
    expect(find.text('Đầm lầy'), findsOneWidget);
    visible = false;
    connections.add([ConnectivityResult.none]);
    connections.add([ConnectivityResult.wifi]);
    await tester.pumpAndSettle();
    expect(find.text('Loài này không còn trong Wiki.'), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
    await connections.close();
    repo.dispose();
  });
}
