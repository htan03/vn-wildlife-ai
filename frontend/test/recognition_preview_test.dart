import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/testing.dart';
import 'package:image/image.dart' as img;
import 'package:material_ui/material_ui.dart';
import 'package:vn_wildlife_frontend/features/recognition/detection_candidate.dart';
import 'package:vn_wildlife_frontend/features/recognition/detection_painter.dart';
import 'package:vn_wildlife_frontend/features/recognition/prepared_image.dart';
import 'package:vn_wildlife_frontend/features/recognition/recognition_result_screen.dart';
import 'package:vn_wildlife_frontend/features/submissions/submission_api.dart';
import 'package:vn_wildlife_frontend/features/submissions/submission_repository.dart';
import 'package:vn_wildlife_frontend/features/wiki/wiki_article.dart';
import 'package:vn_wildlife_frontend/features/wiki/wiki_repository.dart';

class _PreviewSubmissions extends SubmissionRepository {
  _PreviewSubmissions(MockClient client, this.catalog)
    : super(SubmissionApi(client));

  final Map<String, WikiArticle?>? catalog;

  @override
  Future<Map<String, WikiArticle?>?> recognitionCatalog() async => catalog;
}

class _PreviewWiki extends WikiRepository {
  _PreviewWiki(super.client);

  final opened = <String>[];

  @override
  Future<WikiArticle?> openFromRecognition(WikiArticle summary) async {
    opened.add(summary.id);
    return WikiArticle({
      ...summary.fields,
      'habitat': 'Sinh cảnh kiểm thử',
    }, hasDetails: true);
  }
}

void main() {
  const labels = ['Khi_Duoi_Dai', 'Buom_Khe'];
  const detections = [
    Candidate(
      classId: 0,
      confidence: 0.81,
      centerX: 140,
      centerY: 150,
      width: 80,
      height: 80,
    ),
    Candidate(
      classId: 0,
      confidence: 0.92,
      centerX: 320,
      centerY: 330,
      width: 90,
      height: 90,
    ),
    Candidate(
      classId: 1,
      confidence: 0.88,
      centerX: 480,
      centerY: 490,
      width: 70,
      height: 70,
    ),
  ];
  final image = PreparedImage(
    inputData: Float32List(0),
    displayBytes: img.encodeJpg(img.Image(width: 20, height: 20)),
    letterbox: const LetterboxInfo(
      originalWidth: 20,
      originalHeight: 20,
      resizedWidth: 640,
      resizedHeight: 640,
      padLeft: 0,
      padTop: 0,
    ),
  );

  Future<_PreviewWiki> openPreview(
    WidgetTester tester,
    Map<String, WikiArticle?>? catalog,
  ) async {
    tester.view.devicePixelRatio = 1;
    tester.view.physicalSize = const Size(440, 1050);
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    final client = MockClient(
      (request) async =>
          throw StateError('Request ngoài phạm vi test: ${request.url}'),
    );
    final wiki = _PreviewWiki(client);
    addTearDown(client.close);
    await tester.pumpWidget(
      MaterialApp(
        home: RecognitionResultScreen(
          image: image,
          detections: detections,
          labels: labels,
          owner: 'owner-1',
          capturedAt: DateTime.utc(2026, 12, 25),
          modelVersion: 'V3',
          location: null,
          submissions: _PreviewSubmissions(client, catalog),
          wiki: wiki,
        ),
      ),
    );
    await tester.pumpAndSettle();
    return wiki;
  }

  testWidgets(
    'Gom loài, dùng đúng màu khung và giữ lựa chọn khi quay về từ Wiki',
    (tester) async {
      final wiki = await openPreview(tester, {
        labels[0]: WikiArticle({
          'active': true,
          'id': 'monkey',
          'displayName': 'Khỉ đuôi dài',
          'updatedAt': 'v1',
          'summary': 'Mô tả ngắn của khỉ.',
          'dangerStatus': 'YES',
          'hazardTags': ['BITE'],
          'safetyAdvice': 'Khuyến cáo thử nghiệm.',
        }, hasDetails: false),
        labels[1]: WikiArticle({
          'active': true,
          'id': 'butterfly',
          'displayName': 'Bướm khế',
          'updatedAt': 'v1',
          'dangerStatus': 'UNKNOWN',
          // Giá trị giả lập để kiểm tra hiển thị, không phải đánh giá loài thực tế.
          'conservationStatus': 'EN',
        }, hasDetails: false),
      });
      expect(find.text('Khỉ đuôi dài'), findsOneWidget);
      expect(
        find.text('Chưa lấy được vị trí. Bạn vẫn có thể gửi đóng góp.'),
        findsOneWidget,
      );
      expect(find.text('Độ tin cậy AI 92.00%'), findsOneWidget);
      expect(find.text('Mô tả ngắn của khỉ.'), findsOneWidget);
      expect(find.text('Cảnh báo · Cắn'), findsOneWidget);
      expect(find.text('Chưa có thông tin an toàn'), findsOneWidget);
      expect(find.text('Bảo tồn · Chưa có thông tin'), findsOneWidget);
      expect(find.text('Bảo tồn · Nguy cấp (EN)'), findsOneWidget);
      expect(
        tester
            .widgetList<Icon>(find.byIcon(Icons.circle))
            .map((icon) => icon.color),
        [
          DetectionPainter.colorForClassId(0),
          DetectionPainter.colorForClassId(1),
        ],
      );
      final painter = tester
          .widgetList<CustomPaint>(find.byType(CustomPaint))
          .map((paint) => paint.painter)
          .whereType<DetectionPainter>()
          .single;
      expect(painter.detections, hasLength(3));

      await tester.tap(find.text('Khỉ đuôi dài'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Xem Wiki').first);
      await tester.pumpAndSettle();
      expect(wiki.opened, ['monkey']);
      expect(find.text('Sinh cảnh kiểm thử'), findsOneWidget);
      await tester.pageBack();
      await tester.pumpAndSettle();
      expect(
        tester
            .widget<CheckboxListTile>(find.byType(CheckboxListTile).first)
            .value,
        isTrue,
      );
      expect(
        tester
            .widget<FilledButton>(
              find.widgetWithText(FilledButton, 'Gửi đóng góp'),
            )
            .onPressed,
        isNotNull,
      );
    },
  );

  testWidgets(
    'Chưa tải danh mục vẫn thấy tên và khung nhưng không cho chọn gửi',
    (tester) async {
      await openPreview(tester, null);
      expect(find.text('Chưa có danh mục loài. Tải lại'), findsOneWidget);
      expect(find.text('Khỉ đuôi dài'), findsOneWidget);
      expect(find.text('Xem Wiki'), findsNothing);
      expect(
        tester
            .widget<CheckboxListTile>(find.byType(CheckboxListTile).first)
            .onChanged,
        isNull,
      );
      expect(
        tester
            .widget<FilledButton>(
              find.widgetWithText(FilledButton, 'Gửi đóng góp'),
            )
            .onPressed,
        isNull,
      );
    },
  );
}
