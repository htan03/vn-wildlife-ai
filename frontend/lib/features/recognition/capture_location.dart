import 'dart:async';

import 'package:flutter/services.dart';

class CaptureLocation {
  static const _channel = MethodChannel('vn_wildlife/capture_location');

  static Future<Map<String, Object?>?> read() async {
    try {
      final result = await _channel
          .invokeMapMethod<String, Object?>('getFreshLocation')
          .timeout(const Duration(seconds: 5));
      if (result == null) return null;
      final latitude = result['latitude'] as num;
      final longitude = result['longitude'] as num;
      final accuracy = result['accuracyMeters'] as num?;
      final recordedAt = DateTime.fromMillisecondsSinceEpoch(
        result['recordedAtMillis'] as int,
        isUtc: true,
      );
      if (!latitude.isFinite ||
          latitude.abs() > 90 ||
          !longitude.isFinite ||
          longitude.abs() > 180 ||
          recordedAt.isAfter(DateTime.now())) {
        return null;
      }
      return {
        'latitude': latitude,
        'longitude': longitude,
        if (accuracy != null && accuracy.isFinite && accuracy >= 0)
          'accuracyMeters': accuracy,
        'recordedAt': recordedAt.toIso8601String(),
      };
    } on PlatformException {
      return null;
    } on MissingPluginException {
      return null;
    } on TimeoutException {
      return null;
    } on TypeError {
      return null;
    }
  }
}
