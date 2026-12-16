import 'package:flutter/widget_previews.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';

import '../../app/theme/app_theme.dart';
import 'auth_api.dart';
import 'register_screen.dart';

/// Hàm công khai ở cấp file để Previewer tạo màn hình mà không cần chạy main().
/// Kích thước này chỉ giới hạn vùng xem trước, không đổi bố cục của ứng dụng.
@Preview(name: 'Màn hình Đăng ký', group: 'Xác thực', size: Size(390, 844))
Widget registerScreenPreview() {
  return MaterialApp(
    debugShowCheckedModeBanner: false,
    theme: AppTheme.light,
    home: const _RegisterPreviewHost(),
  );
}

class _RegisterPreviewHost extends StatefulWidget {
  const _RegisterPreviewHost();

  @override
  State<_RegisterPreviewHost> createState() => _RegisterPreviewHostState();
}

class _RegisterPreviewHostState extends State<_RegisterPreviewHost> {
  late final http.Client _client;
  late final AuthApi _api;

  @override
  void initState() {
    super.initState();
    _client = http.Client();
    _api = _PreviewAuthApi(_client);
  }

  @override
  void dispose() {
    // Preview có thể được tạo lại nhiều lần; đóng client khi widget bị gỡ.
    _client.close();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => RegisterScreen(api: _api);
}

class _PreviewAuthApi extends AuthApi {
  _PreviewAuthApi(super.client);

  @override
  Future<void> register(String name, String email, String password) async {
    // Chỉ thay hành vi trong preview: vẫn kiểm tra form nhưng không tạo user thật.
    // Ứng dụng chạy bình thường tiếp tục nhận AuthApi thật qua constructor.
    throw const AuthException(
      'Đây là bản xem trước. Yêu cầu đăng ký không được gửi lên máy chủ.',
    );
  }
}
