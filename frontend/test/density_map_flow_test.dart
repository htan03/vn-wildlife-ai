import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:material_ui/material_ui.dart';
import 'package:vn_wildlife_frontend/app/vn_wildlife_app.dart';

import 'login_flow_test.dart' show jsonResponse, loginResponse, submit, token;

const _species = {'speciesId': 'bird', 'name': 'Bói cá thường'};
const _summary = {
  'count': 7,
  'speciesCount': 1,
  'latestCapturedAt': '2026-12-25T07:00:00Z',
  'species': [
    {..._species, 'count': 7},
  ],
};
const _regions = {
  'cellSize': 0.1,
  'summary': _summary,
  'regions': [
    {
      'regionId': '107:1066',
      'latitude': 10.75,
      'longitude': 106.65,
      'count': 7,
      'speciesCount': 1,
    },
  ],
};
const _empty = {
  'cellSize': 0.1,
  'summary': {'count': 0, 'speciesCount': 0, 'species': []},
  'regions': [],
};

Future<void> _openMap(
  WidgetTester tester,
  FutureOr<http.Response> Function(http.Request) mapResponse,
) async {
  final client = MockClient((request) async {
    switch (request.url.path) {
      case '/api/auth/login':
        return loginResponse();
      case '/api/me':
        return jsonResponse({
          'id': 'owner-1',
          'displayName': 'Người quan sát',
          'email': 'user@example.com',
        });
      case '/api/species/bird':
        return jsonResponse({
          'id': 'bird',
          'displayName': 'Bói cá thường',
          'summary': 'Bài Wiki của loài.',
          'active': true,
          'updatedAt': '2026-12-25T07:00:00Z',
        });
      default:
        if (request.url.path.startsWith('/api/map/')) {
          expect(request.method, 'GET');
          expect(request.headers['authorization'], 'Bearer $token');
          return mapResponse(request);
        }
        return http.Response('', 404);
    }
  });
  addTearDown(client.close);
  await tester.pumpWidget(
    VnWildlifeApp(client: client, offline: () async => false),
  );
  await submit(tester);
  await tester.tap(find.text('Mở bản đồ'));
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('Chọn vùng và mở Wiki của loài đã xác nhận', (tester) async {
    await _openMap(tester, (request) {
      if (request.url.pathSegments.last == '107:1066') {
        return jsonResponse({'summary': _summary});
      }
      expect(request.url.path, '/api/map/regions');
      return jsonResponse(_regions);
    });
    expect(find.text('Khám phá bản đồ'), findsOneWidget);
    expect(find.text('7 lượt ghi nhận · 1 loài'), findsOneWidget);
    await tester.tap(find.text('7'));
    await tester.pumpAndSettle();
    expect(find.text('Vùng đang chọn'), findsOneWidget);
    expect(find.text('Ghi nhận gần nhất 2026-12-25'), findsOneWidget);
    final species = find.text('Bói cá thường');
    await tester.ensureVisible(species);
    await tester.tap(species);
    await tester.pumpAndSettle();
    expect(find.text('Bài Wiki của loài.'), findsOneWidget);
  });

  testWidgets(
    'Kết hợp loài, lịch, Của tôi và khung nhìn khi người dùng xác nhận',
    (tester) async {
      final searches = <Map<String, String>>[];
      await _openMap(tester, (request) {
        if (request.url.path == '/api/map/species') {
          return jsonResponse([_species]);
        }
        searches.add(request.url.queryParameters);
        return jsonResponse(_empty);
      });
      await tester.tap(find.text('Tất cả loài'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Bói cá thường'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Của tôi'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Thời gian'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('90 ngày'));
      await tester.pumpAndSettle();
      expect(searches.last, containsPair('speciesId', 'bird'));
      expect(searches.last, containsPair('mine', 'true'));
      final start = DateTime.parse(searches.last['fromDate']!);
      final end = DateTime.parse(searches.last['toDate']!);
      expect(end.difference(start).inDays, 89);

      final count = searches.length;
      await tester.dragFrom(
        tester.getTopLeft(find.byType(FlutterMap)) + const Offset(280, 85),
        const Offset(95, 0),
      );
      await tester.pumpAndSettle();
      expect(searches, hasLength(count));
      await tester.tap(find.text('Tìm trong khu vực này'));
      await tester.pumpAndSettle();
      expect(searches, hasLength(count + 1));
      expect(
        searches.last.keys,
        containsAll([
          'speciesId',
          'mine',
          'fromDate',
          'toDate',
          'south',
          'north',
          'west',
          'east',
        ]),
      );
      expect(find.text('Chưa có ghi nhận phù hợp.'), findsOneWidget);
      final reset = find.text('Xóa bộ lọc');
      await tester.ensureVisible(reset);
      await tester.tap(reset);
      await tester.pumpAndSettle();
      expect(
        searches.last.keys,
        unorderedEquals(['south', 'north', 'west', 'east']),
      );
    },
  );

  testWidgets('Làm mới không đổi kích thước bản đồ, 403 có thể thử lại', (
    tester,
  ) async {
    final refresh = Completer<http.Response>();
    var requests = 0;
    await _openMap(tester, (_) {
      requests++;
      if (requests == 2) return refresh.future;
      return jsonResponse(_regions);
    });
    final map = find.byType(FlutterMap);
    final bounds = tester.getRect(map);
    await tester.tap(find.byTooltip('Làm mới ghi nhận'));
    await tester.pump();
    expect(find.byType(LinearProgressIndicator), findsOneWidget);
    expect(tester.getRect(map), bounds);
    refresh.complete(http.Response('', 403));
    await tester.pumpAndSettle();
    expect(tester.getRect(map), bounds);
    final retry = find.text('Thử lại');
    await tester.ensureVisible(retry);
    await tester.tap(retry);
    await tester.pumpAndSettle();
    expect(tester.getRect(map), bounds);
    expect(find.text('7 lượt ghi nhận · 1 loài'), findsOneWidget);
  });

  testWidgets('Từ chối quyền vị trí vẫn dùng được bản đồ', (tester) async {
    const permissions = MethodChannel(
      'flutter.baseflow.com/permissions/methods',
    );
    final messenger = tester.binding.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(permissions, (_) async => {5: 0});
    addTearDown(() => messenger.setMockMethodCallHandler(permissions, null));
    await _openMap(tester, (_) => jsonResponse(_empty));
    await tester.tap(find.byTooltip('Vị trí của tôi'));
    await tester.pumpAndSettle();
    expect(
      find.text('Bạn có thể tiếp tục khám phá khi chưa cấp quyền vị trí.'),
      findsOneWidget,
    );
    expect(find.byType(FlutterMap), findsOneWidget);
    expect(find.text('Của tôi'), findsOneWidget);
  });

  testWidgets('Định vị đưa camera về GPS mà chưa tải lại vùng', (tester) async {
    const permissions = MethodChannel(
      'flutter.baseflow.com/permissions/methods',
    );
    const gps = MethodChannel('vn_wildlife/capture_location');
    final messenger = tester.binding.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(permissions, (_) async => {5: 1});
    messenger.setMockMethodCallHandler(gps, (call) async {
      expect(call.method, 'getFreshLocation');
      return {
        'latitude': 11.424,
        'longitude': 107.432,
        'recordedAtMillis': DateTime.now().millisecondsSinceEpoch,
      };
    });
    addTearDown(() {
      messenger.setMockMethodCallHandler(permissions, null);
      messenger.setMockMethodCallHandler(gps, null);
    });
    var searches = 0;
    await _openMap(tester, (_) {
      searches++;
      return jsonResponse(_empty);
    });
    await tester.tap(find.byTooltip('Vị trí của tôi'));
    await tester.pumpAndSettle();
    final map = tester.widget<FlutterMap>(find.byType(FlutterMap));
    expect(map.mapController!.camera.center.latitude, closeTo(11.424, 0.001));
    expect(map.mapController!.camera.center.longitude, closeTo(107.432, 0.001));
    expect(find.text('Tìm trong khu vực này'), findsOneWidget);
    expect(searches, 1);
  });

  testWidgets('401 đưa người dùng về đăng nhập', (tester) async {
    await _openMap(tester, (_) => http.Response('', 401));
    expect(find.textContaining('Phiên đăng nhập đã kết thúc'), findsOneWidget);
    expect(find.byType(FlutterMap), findsNothing);
  });
}
