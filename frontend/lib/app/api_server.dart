import 'package:flutter/foundation.dart';

// Chạy máy thật: flutter run --dart-define=API_BASE_URL=http://<ip>:8080
//flutter run -d 56c9a21 --dart-define=API_BASE_URL=http://127.0.0.1:8080
Uri apiServerAddress() {
  const configured = String.fromEnvironment('API_BASE_URL');
  if (configured.isNotEmpty) return Uri.parse(configured);
  //Kiểm tra việc mở web trên điện thoại "!kIsWeb"
  final android = !kIsWeb && defaultTargetPlatform == TargetPlatform.android;
  return Uri.http(android ? '10.0.2.2:8080' : '127.0.0.1:8080', '');
}
