import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:hive_ce_flutter/hive_flutter.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:vn_wildlife_frontend/features/auth/auth_api.dart';
import 'package:vn_wildlife_frontend/features/submissions/submission_api.dart';
import 'package:vn_wildlife_frontend/features/submissions/submission_repository.dart';

void main() {
  late Directory directory;
  late Box<dynamic> store;
  const owner = 'owner-1';
  final capturedAt = DateTime.utc(2026, 12, 25);
  const location = {
    'latitude': 10.85,
    'longitude': 106.77,
    'accuracyMeters': 25,
    'recordedAt': '2026-12-25T00:00:02.000Z',
  };

  setUp(() async {
    directory = await Directory.systemTemp.createTemp('submission_queue_test_');
    Hive.init(directory.path);
    store = await Hive.openBox<dynamic>('queue_test');
  });

  tearDown(() async {
    await Hive.close();
    await directory.delete(recursive: true);
  });

  AuthSession session({String user = owner, bool expired = false}) =>
      AuthSession(
        accessToken: 'token-for-$user',
        expiresAt: DateTime.now().add(Duration(minutes: expired ? -1 : 15)),
        displayName: 'Tài khoản kiểm thử',
        email: 'user@example.test',
        hasAvatar: false,
        userId: user,
      );

  test('Ảnh chờ gửi theo tài khoản, ảnh đã gửi đọc từ API có JWT', () async {
    const serverId = 'd4764b0d-ab45-4d55-b418-84adc430db87';
    final bytes = Uint8List.fromList([255, 216, 255, 217]);
    final requests = <String>[];
    final record = {
      'id': serverId,
      'clientSubmissionId': 'client-server',
      'status': 'APPROVED',
      'capturedAt': capturedAt.toIso8601String(),
      'predictedSpeciesId': 'species-a',
      'predictedSpeciesName': 'Loài A',
      'confirmedSpeciesId': 'species-b',
      'confirmedSpeciesName': 'Loài B',
      'confidence': 0.91,
    };
    final item = SubmissionItem.fromServer(record);
    final repository = SubmissionRepository(
      SubmissionApi(
        MockClient((request) async {
          requests.add(request.url.path);
          expect(request.headers['authorization'], 'Bearer token-for-$owner');
          if (request.url.path == '/api/me/submissions/$serverId') {
            return http.Response.bytes(
              utf8.encode(jsonEncode(record)),
              200,
              headers: {'content-type': 'application/json'},
            );
          }
          expect(request.url.path, '/api/me/submissions/$serverId/image');
          return http.Response.bytes(
            bytes,
            200,
            headers: {'content-type': 'image/jpeg'},
          );
        }),
      ),
      openStore: () async => store,
      offline: () async => false,
    );
    await repository.enqueue(
      owner: owner,
      image: bytes,
      capturedAt: capturedAt,
      modelVersion: 'V3',
      selections: const {'Buom_Khe': 0.93},
      location: null,
    );
    final pending = (await repository.items(owner)).single;
    expect(await repository.photo(session(expired: true), pending), bytes);
    expect(await repository.photo(session(user: 'owner-2'), pending), isNull);
    expect(requests, isEmpty);
    expect(item.speciesChanged, isTrue);
    expect(item.predictedSpeciesName, 'Loài A');
    expect(item.name, 'Loài B');
    expect(item.confidence, 0.91);
    expect(await repository.photo(session(), item), bytes);
    expect(
      (await repository.detail(session(), item)).confirmedSpeciesId,
      'species-b',
    );
    expect(requests, [
      '/api/me/submissions/$serverId/image',
      '/api/me/submissions/$serverId',
    ]);
  });

  test(
    'Danh mục nhận diện đọc được cache mã cũ và lưu dữ liệu cảnh báo mới',
    () async {
      await store.put('catalog', ['Buom_Khe']);
      var offline = true;
      final repository = SubmissionRepository(
        SubmissionApi(
          MockClient((request) async {
            expect(request.url.path, '/api/species/recognition-catalog');
            return http.Response(
              jsonEncode([
                {
                  'id': 'butterfly',
                  'modelClassCode': 'Buom_Khe',
                  'displayName': 'Bướm khế',
                  'updatedAt': 'v1',
                  'summary': 'Thông tin tổng quan.',
                  'dangerStatus': 'UNKNOWN',
                },
              ]),
              200,
              headers: {'content-type': 'application/json; charset=utf-8'},
            );
          }),
        ),
        openStore: () async => store,
        offline: () async => offline,
      );
      expect(await repository.recognitionCatalog(), {'Buom_Khe': null});
      offline = false;
      final loaded = (await repository.recognitionCatalog())!['Buom_Khe']!;
      expect(loaded.id, 'butterfly');
      expect(loaded.text('summary'), 'Thông tin tổng quan.');
      offline = true;
      final cached = (await repository.recognitionCatalog())!['Buom_Khe']!;
      expect(cached.text('dangerStatus'), 'UNKNOWN');
    },
  );

  Future<List<String>> enqueue(
    SubmissionRepository repository, {
    bool withLocation = true,
  }) => repository.enqueue(
    owner: owner,
    image: Uint8List.fromList([255, 216, 255, 217]),
    capturedAt: capturedAt,
    modelVersion: 'V3',
    selections: const {'Buom_Khe': 0.91, 'Khi_Duoi_Dai': 0.85},
    location: withLocation ? location : null,
  );

  test(
    'Mất phản hồi sau POST, mở lại hàng chờ rồi gửi lại cùng ảnh và mã',
    () async {
      final requests = <String>[];
      final client = MockClient((request) async {
        expect(request.url.path, '/api/submissions');
        expect(request.headers['authorization'], 'Bearer token-for-$owner');
        final body = latin1.decode(request.bodyBytes);
        expect(body, contains('application/json'));
        expect(body, contains('image/jpeg'));
        expect(body, contains(latin1.decode([255, 216, 255, 217])));
        final metadata = RegExp(r'\{[^\r\n]+\}').firstMatch(body)!.group(0)!;
        requests.add(metadata);
        if (requests.length == 1) throw http.ClientException('Mất phản hồi');
        final id = (jsonDecode(metadata) as Map)['clientSubmissionId'];
        return http.Response(
          jsonEncode({
            'clientSubmissionId': id,
            'capturedAt': capturedAt.toIso8601String(),
            'predictedSpeciesName': 'Bướm khế',
            'status': 'PENDING_REVIEW',
          }),
          200,
          headers: {'content-type': 'application/json; charset=utf-8'},
        );
      });
      SubmissionRepository repository() => SubmissionRepository(
        SubmissionApi(client),
        openStore: () async => store,
        offline: () async => false,
      );
      final first = repository();
      final ids = await enqueue(first);
      expect(ids.toSet(), hasLength(2));
      await first.send(owner, ids.first, currentSession: () => session());
      expect(
        (await first.items(owner))
            .firstWhere((item) => item.id == ids.first)
            .state,
        SubmissionState.unconfirmed,
      );
      await store.close();
      store = await Hive.openBox<dynamic>('queue_test');
      final reopened = repository();
      await reopened.send(owner, ids.first, currentSession: () => session());
      expect(requests, [requests.first, requests.first]);
      expect((jsonDecode(requests.first) as Map)['location'], location);
      final items = await reopened.items(owner);
      expect(
        items.firstWhere((item) => item.id == ids.first).state,
        SubmissionState.pendingReview,
      );
      expect(
        items.firstWhere((item) => item.id == ids.last).state,
        SubmissionState.queued,
      );
    },
  );

  test('Ngoại tuyến, hết hạn và sai tài khoản không phát POST', () async {
    var offline = true;
    var calls = 0;
    final repository = SubmissionRepository(
      SubmissionApi(
        MockClient((request) async {
          calls++;
          final body = latin1.decode(request.bodyBytes);
          expect(body, isNot(contains('"location"')));
          return http.Response(
            '{"detail":"Loài đã bị ẩn"}',
            400,
            headers: {'content-type': 'application/json; charset=utf-8'},
          );
        }),
      ),
      openStore: () async => store,
      offline: () async => offline,
    );
    final id = (await enqueue(repository, withLocation: false)).first;
    Future<SubmissionItem> item() async =>
        (await repository.items(owner)).firstWhere((item) => item.id == id);
    await repository.send(
      owner,
      id,
      currentSession: () => session(expired: true),
    );
    expect((await item()).state, SubmissionState.queued);
    offline = false;
    await expectLater(
      repository.send(owner, id, currentSession: () => session(expired: true)),
      throwsA(
        isA<SubmissionApiException>().having(
          (error) => error.status,
          'status',
          401,
        ),
      ),
    );
    expect((await item()).state, SubmissionState.signInRequired);
    await repository.send(
      owner,
      id,
      currentSession: () => session(user: 'owner-2'),
    );
    expect(await repository.items('owner-2'), isEmpty);
    expect(calls, 0);
    await repository.send(owner, id, currentSession: () => session());
    expect(calls, 1);
    expect((await item()).state, SubmissionState.failed);
    expect((await item()).note, 'Loài đã bị ẩn');
  });

  test(
    'Lịch sử đối soát theo client ID và hiển thị trạng thái kiểm duyệt',
    () async {
      late List<String> ids;
      final repository = SubmissionRepository(
        SubmissionApi(
          MockClient((request) async {
            if (request.method == 'POST') {
              throw http.ClientException('Mất phản hồi');
            }
            expect(request.url.path, '/api/me/submissions');
            final records = [
              {
                'clientSubmissionId': ids.first,
                'status': 'APPROVED',
                'confirmedSpeciesName': 'Loài xác nhận',
              },
              {'clientSubmissionId': ids.last, 'status': 'REJECTED'},
            ];
            return http.Response(
              jsonEncode({
                'content': [
                  for (final record in records)
                    {
                      'predictedSpeciesName': 'Loài dự đoán',
                      'capturedAt': capturedAt.toIso8601String(),
                      ...record,
                    },
                ],
                'last': true,
              }),
              200,
              headers: {'content-type': 'application/json; charset=utf-8'},
            );
          }),
        ),
        openStore: () async => store,
        offline: () async => false,
      );
      ids = await enqueue(repository);
      for (final id in ids) {
        await repository.send(owner, id, currentSession: () => session());
      }
      await repository.refreshHistory(session());
      final items = await repository.items(owner);
      expect(items, hasLength(2));
      expect(
        items.firstWhere((item) => item.id == ids.first).state,
        SubmissionState.approved,
      );
      expect(
        items.firstWhere((item) => item.id == ids.first).name,
        'Loài xác nhận',
      );
      expect(
        items.firstWhere((item) => item.id == ids.last).state,
        SubmissionState.rejected,
      );
    },
  );
}
