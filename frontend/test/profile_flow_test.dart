import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:file_selector/file_selector.dart';
import 'package:material_ui/material_ui.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:vn_wildlife_frontend/app/vn_wildlife_app.dart';
import 'package:vn_wildlife_frontend/features/auth/auth_api.dart';
import 'package:vn_wildlife_frontend/features/home/home_screen.dart';
import 'package:vn_wildlife_frontend/features/profile/edit_profile_screen.dart';
import 'package:vn_wildlife_frontend/features/profile/widgets/profile_avatar.dart';

import 'login_flow_test.dart' show jsonResponse, loginResponse, submit, token;

// PNG có hai pixel trong suốt để kiểm tra biểu tượng người không lộ qua ảnh.
final _png = base64Decode(
  'iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAYAAABytg0kAAAAEklEQVR4nGP4zwAG/4GQAcwGACfqA/1+e7QZAAAAAElFTkSuQmCC',
);

// Widget test điều khiển đồng hồ ảo. Mô phỏng đúng hai thao tác của tệp đã
// chọn để kết quả không phụ thuộc vào thời điểm FileReader của Chrome trả về.
class _PickedFile extends Fake implements XFile {
  _PickedFile(this.size);
  final int size;

  @override
  Future<int> length() async => size;

  @override
  Future<Uint8List> readAsBytes() async {
    if (size != _png.length) {
      throw StateError('Không được đọc ảnh vượt giới hạn.');
    }
    return _png;
  }
}

Future<void> _openEditor(WidgetTester tester, MockClient client) async {
  await tester.pumpWidget(VnWildlifeApp(client: client));
  await submit(tester);
  await tester.tap(find.byTooltip('Mở hồ sơ cá nhân'));
  await tester.pumpAndSettle();
  await tester.tap(find.byTooltip('Chỉnh sửa hồ sơ'));
  await tester.pumpAndSettle();
}

void main() {
  testWidgets(
    'Ảnh lỗi hiện biểu tượng, đổi sang PNG trong suốt thì chỉ còn ảnh',
    (tester) async {
      final broken = MemoryImage(Uint8List(0));
      final valid = MemoryImage(_png);
      final frame = Completer<ImageInfo>();
      // Chủ động báo lỗi sau khi widget đã lắng nghe kết quả giải mã ảnh.
      PaintingBinding.instance.imageCache.putIfAbsent(
        broken,
        () => OneFrameImageStreamCompleter(frame.future),
      );
      Future<void> showAvatar(MemoryImage photo) => tester.pumpWidget(
        MaterialApp(
          home: Center(child: ProfileAvatar(image: photo, radius: 42)),
        ),
      );
      await showAvatar(broken);
      frame.completeError(const FormatException('Ảnh hỏng'));
      await tester.pump();
      expect(find.byIcon(Icons.person_outline), findsOneWidget);

      await tester.runAsync(
        () => precacheImage(valid, tester.element(find.byType(ProfileAvatar))),
      );
      await showAvatar(valid);
      await tester.pump();
      expect(find.byIcon(Icons.person_outline), findsNothing);
      expect(tester.widget<RawImage>(find.byType(RawImage)).image, isNotNull);
    },
  );

  testWidgets(
    'Lưu tên và ảnh bằng JWT, trở lại hồ sơ và trang chủ thấy dữ liệu mới',
    (tester) async {
      var name = 'Mai';
      var hasAvatar = false;
      String? avatarAfterUpload;
      final privateHeaders = <String?>[];
      final client = MockClient((request) async {
        if (request.url.path == '/api/auth/login') return loginResponse();
        if (request.url.path == '/api/me/notifications/unread-count') {
          return jsonResponse({'unreadCount': 0});
        }
        privateHeaders.add(request.headers['Authorization']);
        if (request.method == 'PATCH') {
          expect(request.url.path, '/api/me');
          expect(jsonDecode(utf8.decode(request.bodyBytes)), {
            'displayName': 'Hải An',
          });
          name = 'Hải An';
        }
        if (request.url.path == '/api/me/avatar') {
          if (request.method == 'GET') {
            avatarAfterUpload = request.url.path;
            return http.Response.bytes(_png, 200);
          }
          expect(request.method, 'PUT');
          expect(
            request.headers['content-type'],
            startsWith('multipart/form-data; boundary='),
          );
          expect(latin1.decode(request.bodyBytes), contains('name="image"'));
          expect(
            latin1.decode(request.bodyBytes),
            contains(latin1.decode(_png)),
          );
          hasAvatar = true;
        }
        return jsonResponse({
          'email': 'user@example.com',
          'displayName': name,
          'avatarUrl': hasAvatar ? '/api/me/avatar' : null,
        });
      });
      await _openEditor(tester, client);
      expect(find.text('user@example.com'), findsOneWidget);
      final field = find.byType(TextFormField);
      await tester.enterText(field, '  ');
      await tester.pump();
      await tester.tap(find.text('Lưu tên'));
      await tester.pumpAndSettle();
      expect(find.textContaining('1 đến 100'), findsOneWidget);
      await tester.enterText(field, '  Hải An  ');
      await tester.pumpAndSettle();
      await tester.tap(find.text('Lưu tên'));
      await tester.pumpAndSettle();
      expect(find.text('Đã lưu tên hiển thị.'), findsOneWidget);

      final screen = tester.widget<EditProfileScreen>(
        find.byType(EditProfileScreen),
      );
      await screen.onSaveAvatar(_png);
      await tester.pumpAndSettle();
      expect(avatarAfterUpload, '/api/me/avatar');
      expect(privateHeaders, List.filled(4, 'Bearer $token'));
      final editorAvatar = find.byType(CircleAvatar);
      expect(
        find.descendant(
          of: editorAvatar,
          matching: find.byIcon(Icons.person_outline),
        ),
        findsNothing,
      );
      expect(
        find.descendant(of: editorAvatar, matching: find.byType(Image)),
        findsOneWidget,
      );
      await tester.pageBack();
      await tester.pumpAndSettle();
      expect(find.text('Hải An'), findsOneWidget);
      final profileAvatars = find.byWidgetPredicate(
        (widget) =>
            widget is CircleAvatar &&
            (widget.radius == 17 || widget.radius == 25),
      );
      expect(
        find.descendant(
          of: profileAvatars,
          matching: find.byIcon(Icons.person_outline),
        ),
        findsNothing,
      );
      expect(
        find.descendant(of: profileAvatars, matching: find.byType(Image)),
        findsNWidgets(2),
      );
      await tester.tap(find.text('Trang chủ'));
      await tester.pumpAndSettle();
      expect(find.text('Chào Hải An!'), findsOneWidget);
      await tester.pumpWidget(const SizedBox());
    },
  );

  testWidgets(
    'Hủy chọn ảnh, ảnh quá lớn và lỗi tải lên giữ nguyên bản nháp tên',
    (tester) async {
      XFile? selected;
      var uploads = 0;
      final file = _PickedFile(_png.length);
      await tester.pumpWidget(
        MaterialApp(
          home: EditProfileScreen(
            displayName: 'Mai',
            email: 'mai@example.com',
            avatar: null,
            pickAvatar: () async => selected,
            onSaveName: (name) async => name,
            onSaveAvatar: (bytes) async {
              expect(bytes, _png);
              if (++uploads == 1) throw const AuthException('Lỗi tải ảnh.');
            },
          ),
        ),
      );
      await tester.enterText(find.byType(TextFormField), 'Mai Anh');
      Future<void> change() async {
        await tester.tap(find.text('Đổi ảnh'));
        await tester.pumpAndSettle();
      }

      await change();
      expect(uploads, 0);
      selected = _PickedFile(AuthApi.maxAvatarBytes + 1);
      await change();
      expect(find.textContaining('vượt quá 5 MB'), findsOneWidget);
      expect(uploads, 0);
      selected = file;
      await change();
      expect(find.text('Lỗi tải ảnh.'), findsOneWidget);
      expect(find.text('Mai Anh'), findsOneWidget);
      await change();
      expect(find.text('Đã lưu ảnh đại diện.'), findsOneWidget);
      expect(uploads, 2);
      expect(find.text('Mai Anh'), findsOneWidget);
    },
  );

  testWidgets(
    'JWT hết hiệu lực khi lưu tên đóng màn chỉnh sửa và yêu cầu đăng nhập lại',
    (tester) async {
      final response = Completer<http.Response>();
      final client = MockClient((request) async {
        if (request.url.path == '/api/auth/login') return loginResponse();
        if (request.method == 'PATCH') return response.future;
        return jsonResponse({
          'email': 'user@example.com',
          'displayName': 'Mai',
          'avatarUrl': null,
        });
      });
      await _openEditor(tester, client);
      await tester.enterText(find.byType(TextFormField), 'An');
      await tester.pump();
      await tester.tap(find.text('Lưu tên'));
      await tester.pump();
      expect(
        tester.widget<FilledButton>(find.byType(FilledButton)).onPressed,
        isNull,
      );
      response.complete(http.Response('', 401));
      await tester.pumpAndSettle();
      expect(find.byType(HomeScreen), findsNothing);
      expect(find.byType(EditProfileScreen), findsNothing);
      expect(
        find.textContaining('Phiên đăng nhập đã kết thúc'),
        findsOneWidget,
      );
    },
  );
}
