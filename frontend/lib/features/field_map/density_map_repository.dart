import 'dart:convert';

import 'package:http/http.dart' as http;

import '../../app/api_server.dart';
import '../../app/network_status.dart';
import '../auth/auth_api.dart';

class MapSpecies {
  MapSpecies.fromJson(Map<String, dynamic> json)
    : id = json['speciesId'] as String,
      name = json['name'] as String,
      coverUrl = json['coverImageUrl'] as String?,
      count = json['count'] as int?;

  final String id, name;
  final String? coverUrl;
  final int? count;
}

class MapRegion {
  MapRegion.fromJson(Map<String, dynamic> json)
    : id = json['regionId'] as String,
      latitude = (json['latitude'] as num).toDouble(),
      longitude = (json['longitude'] as num).toDouble(),
      count = json['count'] as int {
    if (!latitude.isFinite ||
        latitude.abs() > 90 ||
        !longitude.isFinite ||
        longitude.abs() > 180 ||
        count < 1) {
      throw const FormatException('Vùng ghi nhận không hợp lệ.');
    }
  }

  final String id;
  final double latitude, longitude;
  final int count;
}

class MapSummary {
  MapSummary.fromJson(Map<String, dynamic> json)
    : count = json['count'] as int,
      speciesCount = json['speciesCount'] as int,
      latest = json['latestCapturedAt'] == null
          ? null
          : DateTime.parse(json['latestCapturedAt'] as String),
      species = _listOf(json['species'], MapSpecies.fromJson);

  final int count, speciesCount;
  final DateTime? latest;
  final List<MapSpecies> species;
}

class MapRegions {
  MapRegions.fromJson(Map<String, dynamic> json)
    : summary = MapSummary.fromJson(json['summary'] as Map<String, dynamic>),
      regions = _listOf(json['regions'], MapRegion.fromJson);

  final MapSummary summary;
  final List<MapRegion> regions;
}

List<T> _listOf<T>(Object? json, T Function(Map<String, dynamic>) parse) =>
    List.unmodifiable(
      (json as List<dynamic>).map(
        (item) => parse(item as Map<String, dynamic>),
      ),
    );

class MapBounds {
  const MapBounds(this.south, this.west, this.north, this.east);

  final double south, west, north, east;

  Map<String, String> get query => {
    'south': '$south',
    'west': '$west',
    'north': '$north',
    'east': '$east',
  };
}

class MapDensityRequestException implements Exception {
  const MapDensityRequestException(this.status);

  final int status;

  String get message => switch (status) {
    0 => 'Bạn đang ngoại tuyến. Hãy kết nối mạng và thử lại.',
    403 => 'Máy chủ từ chối quyền truy cập bản đồ.',
    404 => 'Vùng này không còn ghi nhận phù hợp. Hãy cập nhật bản đồ.',
    _ => 'Chưa tải được ghi nhận. Vui lòng thử lại.',
  };
}

class DensityMapRepository {
  DensityMapRepository(this._client, {Future<bool> Function()? offline})
    : _offline = offline ?? isNetworkUnavailable,
      _server = apiServerAddress();

  final http.Client _client;
  final Future<bool> Function() _offline;
  final Uri _server;

  Future<List<MapSpecies>> species(AuthSession session) async =>
      _listOf(await _get('species', session), MapSpecies.fromJson);

  Future<MapRegions> regions(
    AuthSession session,
    Map<String, String> filter,
  ) async => MapRegions.fromJson(
    await _get('regions', session, filter) as Map<String, dynamic>,
  );

  Future<MapSummary> region(
    AuthSession session,
    String id,
    Map<String, String> filter,
  ) async {
    final data = await _get(
      'regions/${Uri.encodeComponent(id)}',
      session,
      filter,
    ) as Map<String, dynamic>;
    return MapSummary.fromJson(data['summary'] as Map<String, dynamic>);
  }

  Future<Object?> _get(
    String path,
    AuthSession session, [
    Map<String, String>? filter,
  ]) async {
    if (await _offline()) throw const MapDensityRequestException(0);
    if (!session.expiresAt.isAfter(DateTime.now())) {
      throw const MapDensityRequestException(401);
    }
    final uri = _server
        .resolve('/api/map/$path')
        .replace(queryParameters: filter);
    final request = http.Request('GET', uri)
      ..followRedirects = false
      ..headers['Authorization'] = 'Bearer ${session.accessToken}';
    final response = await _client
        .send(request)
        .then(http.Response.fromStream)
        .timeout(const Duration(seconds: 8));
    if (response.statusCode != 200) {
      throw MapDensityRequestException(response.statusCode);
    }
    return jsonDecode(utf8.decode(response.bodyBytes));
  }
}
