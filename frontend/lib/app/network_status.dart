import 'package:connectivity_plus/connectivity_plus.dart';
import 'package:flutter/services.dart';

Future<bool> isNetworkUnavailable() async {
  try {
    final connections = await Connectivity().checkConnectivity().timeout(
      const Duration(seconds: 1),
      onTimeout: () => const [],
    );
    // Có mạng Wi-Fi chưa chắc đã kết nối được với máy chủ.
    return connections.isNotEmpty &&
        connections.every((value) => value == ConnectivityResult.none);
  } on PlatformException {
    return false;
  } on MissingPluginException {
    return false;
  }
}
