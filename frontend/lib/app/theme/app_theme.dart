import 'package:material_ui/material_ui.dart';

// Bảng màu dùng chung
abstract final class AppColors {
  static const forest = Color(0xFF163C32);
  static const leaf = Color(0xFF285D47);
  static const paper = Color(0xFFF4F3ED);
  static const surface = Color(0xFFFFFEFA);
  static const ink = Color(0xFF263A31);
  static const muted = Color(0xFF626F67);
  static const divider = Color(0xFFD3DAD1);
  static const fieldOutline = Color(0xFF7C8B80);
}

abstract final class AppTheme {
  static final ThemeData light = _buildLightTheme();

  static ThemeData _buildLightTheme() {
    final fieldBorder = OutlineInputBorder(
      borderRadius: BorderRadius.circular(12),
    );

    return ThemeData(
      useMaterial3: true,
      scaffoldBackgroundColor: AppColors.paper,
      colorScheme: ColorScheme.fromSeed(
        seedColor: AppColors.forest,
        primary: AppColors.leaf,
        surface: AppColors.surface,
      ),
      textButtonTheme: TextButtonThemeData(
        style: TextButton.styleFrom(
          foregroundColor: AppColors.leaf,
          textStyle: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600),
        ),
      ),
      inputDecorationTheme: InputDecorationThemeData(
        labelStyle: const TextStyle(color: AppColors.muted),
        hintStyle: const TextStyle(
          color: AppColors.muted,
          fontWeight: FontWeight.w400,
        ),
        filled: true,
        fillColor: AppColors.surface,
        prefixIconColor: AppColors.muted,
        suffixIconColor: AppColors.muted,
        contentPadding: const EdgeInsets.symmetric(
          horizontal: 16,
          vertical: 19,
        ),
        border: fieldBorder,
        enabledBorder: fieldBorder.copyWith(
          borderSide: const BorderSide(color: AppColors.fieldOutline),
        ),
        focusedBorder: fieldBorder.copyWith(
          borderSide: const BorderSide(color: AppColors.leaf, width: 1.8),
        ),
      ),
    );
  }
}
