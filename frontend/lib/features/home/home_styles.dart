import 'package:material_ui/material_ui.dart';

import '../../app/theme/app_theme.dart';

// Các tab giữ cùng kiểu tiêu đề, chữ phụ và đường phân cách của trang chủ.
abstract final class HomeStyles {
  static const muted = Color(0xFF596A61);
  static const divider = Color(0xFFD9DFD5);

  static const heading = TextStyle(
    color: AppColors.ink,
    fontSize: 23,
    fontWeight: FontWeight.w700,
    letterSpacing: -0.6,
  );

  static const body = TextStyle(color: muted, fontSize: 15, height: 1.45);
}
