import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:vn_wildlife_frontend/features/auth/register_screen_preview.dart';

void main() {
  testWidgets('Preview đăng ký hiển thị form và không gửi đăng ký thật', (
    tester,
  ) async {
    await tester.pumpWidget(registerScreenPreview());
    expect(find.text('Đăng ký'), findsOneWidget);
    expect(find.byType(TextFormField), findsNWidgets(4));

    // Nhập dữ liệu hợp lệ để kiểm tra nhánh gửi form riêng của preview.
    final fields = find.byType(TextFormField);
    await tester.enterText(fields.at(0), 'Người xem trước');
    await tester.enterText(fields.at(1), 'preview@example.test');
    await tester.enterText(fields.at(2), 'Test123!');
    await tester.enterText(fields.at(3), 'Test123!');
    final submit = find.widgetWithText(FilledButton, 'Tạo tài khoản');
    await tester.ensureVisible(submit);
    await tester.tap(submit);
    await tester.pumpAndSettle();

    expect(
      find.text(
        'Đây là bản xem trước. Yêu cầu đăng ký không được gửi lên máy chủ.',
      ),
      findsOneWidget,
    );
    expect(find.text('Đăng ký'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });
}
