import 'dart:async';
import 'dart:convert';
import 'dart:math';
import 'dart:typed_data';

import 'package:hive_ce_flutter/hive_flutter.dart';
import 'package:http/http.dart' as http;

import '../../app/network_status.dart';
import '../auth/auth_api.dart';
import '../recognition/recognition_labels.dart';
import '../wiki/wiki_article.dart';
import 'submission_api.dart';

enum SubmissionState {
  queued('Chờ gửi'),
  sending('Đang gửi'),
  failed('Gửi thất bại'),
  unconfirmed('Chưa xác nhận kết quả gửi'),
  signInRequired('Cần đăng nhập lại'),
  pendingReview('Chờ duyệt'),
  approved('Đã duyệt'),
  rejected('Bị từ chối');

  const SubmissionState(this.label);
  final String label;

  bool get canRetry => switch (this) {
    queued || failed || unconfirmed || signInRequired => true,
    _ => false,
  };
}

class SubmissionItem {
  const SubmissionItem(
    this.id,
    this.predictedSpeciesName,
    this.capturedAt,
    this.state, {
    this.note,
    this.rejectionReason,
    this.serverId,
    this.predictedSpeciesId,
    this.confirmedSpeciesId,
    this.confirmedSpeciesName,
    this.modelClassCode,
    this.confidence,
    this.submittedAt,
  });

  final String id;
  final String predictedSpeciesName;
  final DateTime capturedAt;
  final SubmissionState state;
  final String? note;
  final String? rejectionReason;
  final String? serverId;
  final String? predictedSpeciesId;
  final String? confirmedSpeciesId;
  final String? confirmedSpeciesName;
  final String? modelClassCode;
  final double? confidence;
  final DateTime? submittedAt;

  String get name => confirmedSpeciesName ?? predictedSpeciesName;

  bool get speciesChanged {
    if (confirmedSpeciesName == null) return false;
    if (predictedSpeciesId != null && confirmedSpeciesId != null) {
      return confirmedSpeciesId != predictedSpeciesId;
    }
    return confirmedSpeciesName != predictedSpeciesName;
  }

  factory SubmissionItem.fromServer(Map data) => SubmissionItem(
    data['clientSubmissionId'] as String,
    data['predictedSpeciesName'] as String? ?? 'Chưa có dự đoán AI',
    DateTime.parse(data['capturedAt'] as String),
    switch (data['status']) {
      'PENDING_REVIEW' => SubmissionState.pendingReview,
      'APPROVED' => SubmissionState.approved,
      'REJECTED' => SubmissionState.rejected,
      _ => throw const FormatException('Trạng thái đóng góp không hợp lệ'),
    },
    rejectionReason: data['rejectionReason'] as String?,
    serverId: data['id'] as String?,
    predictedSpeciesId: data['predictedSpeciesId'] as String?,
    confirmedSpeciesId: data['confirmedSpeciesId'] as String?,
    confirmedSpeciesName: data['confirmedSpeciesName'] as String?,
    confidence: (data['confidence'] as num?)?.toDouble(),
    submittedAt: DateTime.tryParse(data['submittedAt'] as String? ?? ''),
  );
}

class SubmissionRepository {
  SubmissionRepository(
    this._api, {
    Future<Box<dynamic>> Function()? openStore,
    Future<bool> Function()? offline,
  }) : _openStore = openStore ?? _openBox,
       _offline = offline ?? isNetworkUnavailable;

  final SubmissionApi _api;
  final Future<Box<dynamic>> Function() _openStore;
  final Future<bool> Function() _offline;
  final Set<String> _inFlight = {};
  Future<Box<dynamic>>? _opening;

  static Future<Box<dynamic>> _openBox() async {
    await Hive.initFlutter();
    return Hive.openBox<dynamic>('submissions_v1');
  }

  Future<Box<dynamic>> _store() async {
    try {
      return await (_opening ??= _openStore());
    } catch (_) {
      _opening = null;
      rethrow;
    }
  }

  String _batchPrefix(String owner) => 'queue:$owner:';
  String _historyKey(String owner) => 'history:$owner';

  Future<Map<String, WikiArticle?>?> recognitionCatalog() async {
    final store = await _store();
    if (!await _offline()) {
      try {
        final rows = await _api.recognitionSpecies();
        final catalog = _recognitionArticles(rows);
        await store.put('catalog', rows);
        return catalog;
      } on Exception {
        // Dùng danh mục đã lưu nếu lần đồng bộ này thất bại.
      } on TypeError {
        // Phản hồi sai cấu trúc không thay thế bản đã lưu.
      }
    }
    final cached = store.get('catalog') as List?;
    return cached == null ? null : _recognitionArticles(cached);
  }

  Map<String, WikiArticle?> _recognitionArticles(List rows) {
    final articles = <String, WikiArticle?>{};
    for (final row in rows) {
      if (row is String) {
        // Bản cũ chỉ lưu mã để xét quyền gửi, chưa có dữ liệu Wiki đi kèm.
        articles[row] = null;
      } else {
        final fields = Map<String, dynamic>.from(row as Map);
        final code = fields['modelClassCode'];
        if (code is! String || code.isEmpty || articles.containsKey(code)) {
          throw const FormatException('Mã loài nhận diện không hợp lệ.');
        }
        // Endpoint nhận diện đã lọc loài đang hoạt động.
        articles[code] = WikiArticle({
          ...fields,
          'active': true,
        }, hasDetails: false);
      }
    }
    return articles;
  }

  Future<List<String>> enqueue({
    required String owner,
    required Uint8List image,
    required DateTime capturedAt,
    required String modelVersion,
    required Map<String, double> selections,
    required Map<String, Object?>? location,
  }) async {
    if (selections.isEmpty) return const [];
    final store = await _store();
    final entries = <String, Map<String, Object?>>{};
    for (final selection in selections.entries) {
      final id = _uuid();
      entries[id] = {
        'state': SubmissionState.queued.name,
        'metadata': jsonEncode({
          'clientSubmissionId': id,
          'capturedAt': capturedAt.toUtc().toIso8601String(),
          'modelVersion': modelVersion,
          'modelClassCode': selection.key,
          'confidence': selection.value,
          'location': ?location,
        }),
      };
    }
    // Một bản ghi Hive giữ ảnh và tất cả loài đã chọn trước lần gửi đầu tiên.
    await store.put('${_batchPrefix(owner)}${_uuid()}', {
      'image': image,
      'entries': entries,
    });
    return entries.keys.toList();
  }

  Future<void> refreshHistory(AuthSession session) async {
    final owner = session.userId;
    if (owner == null ||
        !session.expiresAt.isAfter(DateTime.now()) ||
        await _offline()) {
      return;
    }
    final records = await _api.listMine(session.accessToken);
    for (final record in records) {
      SubmissionItem.fromServer(record);
    }
    final store = await _store();
    for (final record in records) {
      final id = record['clientSubmissionId'] as String;
      final batchKey = _findBatch(store, owner, id);
      if (batchKey != null && !_inFlight.contains(id)) {
        final entries = _batch(store, batchKey)['entries'] as Map;
        if ((entries[id] as Map)['receipt'] == null) {
          await _update(
            store,
            batchKey,
            id,
            SubmissionState.pendingReview,
            receipt: record,
          );
        }
      }
    }
    await store.put(_historyKey(owner), records);
  }

  Future<List<SubmissionItem>> items(String owner) async {
    final store = await _store();
    final items = <String, SubmissionItem>{};
    for (final key in _batchKeys(store, owner)) {
      final entries = _batch(store, key)['entries'] as Map;
      for (final row in entries.entries) {
        final id = row.key as String;
        final data = row.value as Map;
        final receipt = data['receipt'] as Map?;
        if (receipt != null) {
          items[id] = SubmissionItem.fromServer(receipt);
          continue;
        }
        final metadata = jsonDecode(data['metadata'] as String) as Map;
        items[id] = SubmissionItem(
          id,
          recognitionDisplayName(metadata['modelClassCode'] as String),
          DateTime.parse(metadata['capturedAt'] as String),
          _inFlight.contains(id)
              ? SubmissionState.sending
              : SubmissionState.values.byName(data['state'] as String),
          note: data['note'] as String?,
          modelClassCode: metadata['modelClassCode'] as String,
          confidence: (metadata['confidence'] as num?)?.toDouble(),
        );
      }
    }
    for (final record in (store.get(_historyKey(owner)) as List? ?? const [])) {
      final item = SubmissionItem.fromServer(record as Map);
      items[item.id] = item;
    }
    return items.values.toList()
      ..sort((a, b) => b.capturedAt.compareTo(a.capturedAt));
  }

  Future<SubmissionItem> detail(
    AuthSession session,
    SubmissionItem item,
  ) async {
    var current = item;
    final owner = session.userId;
    if (current.serverId == null && owner != null) {
      // Người dùng có thể đã mở chi tiết trong lúc mục này đang được gửi.
      current = (await items(owner))
          .firstWhere((entry) => entry.id == item.id, orElse: () => item);
    }
    final serverId = current.serverId;
    if (serverId == null ||
        !session.expiresAt.isAfter(DateTime.now()) ||
        await _offline()) {
      return current;
    }
    final latest = SubmissionItem.fromServer(
      await _api.detail(session.accessToken, serverId),
    );
    if (latest.id != item.id || latest.serverId != serverId) {
      throw const FormatException('Mã đóng góp trong phản hồi không khớp.');
    }
    return latest;
  }

  Future<SubmissionItem> openByServerId(
    AuthSession session,
    String serverId,
  ) async {
    if (session.userId == null || !session.expiresAt.isAfter(DateTime.now())) {
      throw const SubmissionApiException(401, 'Phiên đăng nhập đã hết hạn.');
    }
    final item = SubmissionItem.fromServer(
      await _api.detail(session.accessToken, serverId),
    );
    if (item.serverId != serverId) {
      throw const FormatException('Mã đóng góp trong phản hồi không khớp.');
    }
    return item;
  }

  Future<Uint8List?> photo(AuthSession session, SubmissionItem item) async {
    final owner = session.userId;
    if (owner == null) return null;
    final serverId = item.serverId;
    if (serverId != null && session.expiresAt.isAfter(DateTime.now())) {
      try {
        return await _api.image(session.accessToken, serverId);
      } on SubmissionApiException catch (error) {
        if (error.needsSignIn) rethrow;
      } on Exception {
        // Khi mất mạng, ảnh dùng chung có thể vẫn còn trong hàng chờ.
      }
    }
    final store = await _store();
    final key = _findBatch(store, owner, item.id);
    if (key != null) {
      // Các loài cùng lần chụp dùng chung ảnh đang lưu bền vững trong hàng chờ.
      return _batch(store, key)['image'] as Uint8List?;
    }
    return null;
  }

  Future<void> send(
    String owner,
    String id, {
    required AuthSession? Function() currentSession,
    bool Function(String token)? ownsToken,
  }) async {
    if (!_inFlight.add(id)) return;
    try {
      final store = await _store();
      final key = _findBatch(store, owner, id);
      if (key == null) return;
      final batch = _batch(store, key);
      final entry = (batch['entries'] as Map)[id] as Map;
      if (entry['receipt'] != null) return;
      final previous = SubmissionState.values.byName(entry['state'] as String);
      final unknown = previous == SubmissionState.unconfirmed;
      if (await _offline()) {
        await _update(
          store,
          key,
          id,
          unknown ? previous : SubmissionState.queued,
          note: 'Đang ngoại tuyến. Hãy gửi lại khi có kết nối.',
        );
        return;
      }
      final session = currentSession();
      if (session == null ||
          session.userId != owner ||
          !session.expiresAt.isAfter(DateTime.now())) {
        final canRefresh =
            session?.userId == owner && session?.refreshToken != null;
        await _update(
          store,
          key,
          id,
          unknown
              ? previous
              : (canRefresh
                    ? SubmissionState.queued
                    : SubmissionState.signInRequired),
          note: canRefresh
              ? 'Chưa làm mới được phiên. Hãy gửi lại khi có kết nối.'
              : 'Hãy đăng nhập lại bằng tài khoản đã tạo đóng góp.',
        );
        if (session?.userId == owner && !canRefresh) {
          throw const SubmissionApiException(
            401,
            'Phiên đăng nhập đã hết hạn.',
          );
        }
        return;
      }

      // Nếu ứng dụng dừng giữa chừng, lần mở sau phải xem lần gửi này là chưa xác nhận.
      await _update(
        store,
        key,
        id,
        SubmissionState.unconfirmed,
        note: 'Có thể máy chủ đã nhận. Dùng Gửi lại để đối soát.',
      );
      final active = currentSession();
      final sameLogin =
          active != null &&
          active.userId == owner &&
          (ownsToken?.call(session.accessToken) ??
              (active.accessToken == session.accessToken));
      if (!sameLogin || !active.expiresAt.isAfter(DateTime.now())) {
        final canRefresh = sameLogin && active.refreshToken != null;
        await _update(
          store,
          key,
          id,
          unknown
              ? previous
              : (canRefresh
                    ? SubmissionState.queued
                    : SubmissionState.signInRequired),
          note: canRefresh
              ? 'Chưa làm mới được phiên. Hãy gửi lại khi có kết nối.'
              : 'Hãy đăng nhập lại bằng tài khoản đã tạo đóng góp.',
        );
        if (sameLogin && !canRefresh) {
          throw const SubmissionApiException(
            401,
            'Phiên đăng nhập đã hết hạn.',
          );
        }
        return;
      }
      Map<String, dynamic> receipt;
      try {
        receipt = await _api.submit(
          token: active.accessToken,
          metadata: entry['metadata'] as String,
          image: batch['image'] as Uint8List,
        );
        if (SubmissionItem.fromServer(receipt).id != id) {
          throw const FormatException('Mã đóng góp trong phản hồi không khớp');
        }
      } on SubmissionApiException catch (error) {
        final next = unknown || error.uncertain || error.status == 409
            ? SubmissionState.unconfirmed
            : error.needsSignIn
            ? SubmissionState.signInRequired
            : SubmissionState.failed;
        await _update(store, key, id, next, note: error.message);
        if (error.needsSignIn) rethrow;
        return;
      } on TimeoutException {
        return;
      } on http.ClientException {
        return;
      } on FormatException {
        return;
      } on TypeError {
        return;
      }
      await _update(
        store,
        key,
        id,
        SubmissionState.pendingReview,
        receipt: receipt,
      );
    } finally {
      _inFlight.remove(id);
    }
  }

  Iterable<String> _batchKeys(Box<dynamic> store, String owner) => store.keys
      .whereType<String>()
      .where((key) => key.startsWith(_batchPrefix(owner)));

  Map _batch(Box<dynamic> store, String key) => store.get(key) as Map;

  String? _findBatch(Box<dynamic> store, String owner, String id) {
    for (final key in _batchKeys(store, owner)) {
      if ((_batch(store, key)['entries'] as Map).containsKey(id)) return key;
    }
    return null;
  }

  Future<void> _update(
    Box<dynamic> store,
    String key,
    String id,
    SubmissionState state, {
    String? note,
    Map<String, dynamic>? receipt,
  }) async {
    final batch = _batch(store, key);
    final entries = Map.of(batch['entries'] as Map);
    final entry = entries[id] as Map;
    entries[id] = {
      ...entry,
      'state': state.name,
      'note': note,
      'receipt': receipt,
    };
    await store.put(key, {
      'entries': entries,
      // Các mục chưa được xác nhận vẫn cần đúng byte ảnh khi gửi lại.
      if (entries.values.any((value) => (value as Map)['receipt'] == null))
        'image': batch['image'],
    });
  }

  static String _uuid() {
    final random = Random.secure();
    final bytes = List.generate(16, (_) => random.nextInt(256));
    bytes[6] = (bytes[6] & 0x0f) | 0x40;
    bytes[8] = (bytes[8] & 0x3f) | 0x80;
    final hex = bytes
        .map((byte) => byte.toRadixString(16).padLeft(2, '0'))
        .join();
    return '${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-'
        '${hex.substring(16, 20)}-${hex.substring(20)}';
  }
}
