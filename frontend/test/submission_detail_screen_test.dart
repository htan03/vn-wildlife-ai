import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:image/image.dart' as img;
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';
import 'package:vn_wildlife_frontend/features/auth/auth_api.dart';
import 'package:vn_wildlife_frontend/features/auth/auth_provider.dart';
import 'package:vn_wildlife_frontend/features/submissions/submission_api.dart';
import 'package:vn_wildlife_frontend/features/submissions/submission_repository.dart';
import 'package:vn_wildlife_frontend/features/submissions/submissions_screen.dart';
import 'package:vn_wildlife_frontend/features/wiki/wiki_article.dart';
import 'package:vn_wildlife_frontend/features/wiki/wiki_repository.dart';

class _History extends SubmissionRepository {
  _History(MockClient client, this.item) : super(SubmissionApi(client));

  final SubmissionItem item;
  final image = img.encodeJpg(img.Image(width: 20, height: 20));
  int photoReads = 0;

  @override
  Future<List<SubmissionItem>> items(String owner) async => [item];

  @override
  Future<void> refreshHistory(AuthSession session) async {}

  @override
  Future<SubmissionItem> detail(
    AuthSession session,
    SubmissionItem item,
  ) async => item;

  @override
  Future<Uint8List?> photo(AuthSession session, SubmissionItem item) async {
    photoReads++;
    return image;
  }
}

class _Wiki extends WikiRepository {
  _Wiki(super.client);

  String confirmedConservation = 'VU';

  @override
  Future<WikiArticle?> openForSubmission(String id) async => WikiArticle({
    'id': id,
    'active': true,
    'updatedAt': 'v1',
    'displayName': id == 'species-a' ? 'Loài A' : 'Loài B',
    'conservationStatus': id == 'species-a' ? 'LC' : confirmedConservation,
  }, hasDetails: true);
}

MockClient _loginClient() => MockClient((request) async {
  final response = switch (request.url.path) {
    '/api/auth/login' => {
      'accessToken': 'jwt-test',
      'expiresIn': 900,
      'tokenType': 'Bearer',
    },
    '/api/me' => {
      'id': 'owner-1',
      'email': 'user@example.test',
      'displayName': 'Người dùng',
    },
    _ => throw StateError('Request ngoài test: ${request.url.path}'),
  };
  return http.Response.bytes(utf8.encode(jsonEncode(response)), 200);
});

void main() {
  testWidgets(
    'Hiện ảnh và hai loài khi admin đổi, làm mới đọc mức bảo tồn mới',
    (tester) async {
      final client = _loginClient();
      final auth = AuthProvider(AuthApi(client));
      final wiki = _Wiki(client);
      addTearDown(client.close);
      addTearDown(auth.dispose);
      addTearDown(wiki.dispose);
      await auth.login('user@example.test', 'mat-khau');

      tester.view.devicePixelRatio = 1;
      tester.view.physicalSize = const Size(440, 1150);
      addTearDown(tester.view.resetDevicePixelRatio);
      addTearDown(tester.view.resetPhysicalSize);
      final history = _History(
        client,
        SubmissionItem.fromServer({
          'id': 'a1',
          'clientSubmissionId': 'client-1',
          'status': 'APPROVED',
          'capturedAt': '2026-12-25T10:00:00Z',
          'predictedSpeciesId': 'species-a',
          'predictedSpeciesName': 'Loài A',
          'confirmedSpeciesId': 'species-b',
          'confirmedSpeciesName': 'Loài B',
          'confidence': 0.92,
        }),
      );
      await tester.pumpWidget(
        ChangeNotifierProvider.value(
          value: auth,
          child: MaterialApp(
            home: SubmissionsScreen(
              repository: history,
              wiki: wiki,
              owner: 'owner-1',
            ),
          ),
        ),
      );
      await tester.pumpAndSettle();
      expect(find.byType(Image), findsOneWidget);
      expect(find.text('AI dự đoán · Loài A'), findsOneWidget);
      await tester.tap(find.text('Loài B'));
      await tester.pumpAndSettle();
      expect(find.text('Chi tiết đóng góp'), findsOneWidget);
      expect(find.text('Đã duyệt'), findsOneWidget);
      expect(find.text('AI dự đoán'), findsOneWidget);
      expect(find.text('Admin xác nhận'), findsOneWidget);
      expect(find.text('Độ tin cậy AI 92.00%'), findsOneWidget);
      expect(find.text('Bảo tồn · Sắp nguy cấp (VU)'), findsOneWidget);
      expect(find.text('Lý do từ chối'), findsNothing);

      wiki.confirmedConservation = 'EN';
      await tester.tap(find.byTooltip('Làm mới'));
      await tester.pumpAndSettle();
      expect(find.text('Bảo tồn · Nguy cấp (EN)'), findsOneWidget);
      expect(find.text('Bảo tồn · Sắp nguy cấp (VU)'), findsNothing);
      expect(history.photoReads, greaterThanOrEqualTo(2));
    },
  );

  testWidgets('Mở đóng góp bị từ chối để xem lý do kiểm duyệt', (tester) async {
    tester.view.devicePixelRatio = 1;
    tester.view.physicalSize = const Size(440, 950);
    addTearDown(tester.view.resetDevicePixelRatio);
    addTearDown(tester.view.resetPhysicalSize);
    final client = _loginClient();
    final auth = AuthProvider(AuthApi(client));
    final wiki = _Wiki(client);
    addTearDown(client.close);
    addTearDown(auth.dispose);
    addTearDown(wiki.dispose);
    await auth.login('user@example.test', 'mat-khau');
    final history = _History(
      client,
      SubmissionItem.fromServer({
        'id': 'a2',
        'clientSubmissionId': 'client-2',
        'status': 'REJECTED',
        'capturedAt': '2026-12-25T10:00:00Z',
        'predictedSpeciesId': 'species-a',
        'predictedSpeciesName': 'Loài A',
        'rejectionReason': 'Ảnh quá mờ để xác nhận',
      }),
    );
    await tester.pumpWidget(
      ChangeNotifierProvider.value(
        value: auth,
        child: MaterialApp(
          home: SubmissionsScreen(
            repository: history,
            wiki: wiki,
            owner: 'owner-1',
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();
    await tester.tap(find.text('Loài A'));
    await tester.pumpAndSettle();
    expect(find.text('Bị từ chối'), findsOneWidget);
    expect(find.text('Lý do từ chối'), findsOneWidget);
    expect(find.text('Ảnh quá mờ để xác nhận'), findsOneWidget);
  });
}
