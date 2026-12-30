import 'dart:async';
import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:hive_ce_flutter/hive_flutter.dart';
import 'package:http/http.dart' as http;

import '../../app/api_server.dart';
import '../../app/network_status.dart';
import 'wiki_article.dart';

class WikiRepository extends ChangeNotifier {
  WikiRepository(
    this._client, {
    Uri? server,
    Future<bool> Function()? offline,
    // Box<String> tương tự Map<String, String>, ghi cache
    Future<Box<String>> Function()? openCache,
  }) : _server = server ?? apiServerAddress(), // sau dấu ":" danh sách khởi tạo
       _offline = offline ?? isNetworkUnavailable,
       _openCache = openCache ?? _openWikiBox;
  // Khởi tạo _client để tái sử dụng kết nối
  final http.Client _client;
  final Uri _server;
  final Future<bool> Function() _offline;
  final Future<Box<String>> Function() _openCache;
  // Tham chiếu database hive
  Box<String>? _box;
  // dùng địa chỉ gốc của máy chủ làm khóa: local/product
  String get _cacheKey => _server.origin;
  Map<String, WikiArticle> _articles = {};
  // Iterable bảo vệ tính toàn vẹn, không add, remove
  Iterable<WikiArticle> get articles => _articles.values;
  WikiArticle? byId(String id) => _articles[id];
  bool hasCatalog = false; // đã có danh mục chưa?
  bool syncing = false; // có đang đồng bộ không?
  int revision = 0; // đếm lượt cập nhật vẽ lại giao diện, không so sánh toàn bộ phần tử trong box
  String? notice;
  bool _disposed = false; // đã kết thúc vòng đời wiki chưa?
  Future<void>? _pending; // có đang thực hiện tác vụ refresh
  // Ảnh bìa đã tải, dùng lại khi cuộn danh sách. Ảnh mới luôn có đường dẫn mới.
  static const _maxCovers = 50;
  final Map<String, Uint8List> _covers = {};
  // Ảnh đang tải, để cùng một ảnh không bị gọi hai lần
  final Map<String, Future<Uint8List?>> _coverRequests = {};

  static Future<Box<String>> _openWikiBox() async {
    await Hive.initFlutter();
    return Hive.openBox<String>('public_wiki_v1');
  }

  Future<void> refresh() =>
      _pending ??= _synchronize().whenComplete(() => _pending = null);

  void _publish() {
    if (!_disposed) notifyListeners();
  }

  Future<void> _restore() async {
    _box ??= await _openCache();
    if (hasCatalog) return;
    // lấy toàn bộ value (danh sách wiki) dưới dạng String json
    // Key: _cacheKey, Value: '[{"id":"1","name":"Hổ"}, ...]'
    final saved = _box!.get(_cacheKey);
    if (saved == null) return;
    // decode, ép thành list
    /* rows: List
    └── phần tử đầu: Map
            ├── full: bool (có chi tiết hay không)
            └── fields: Map dữ liệu bài
            */
    final rows = jsonDecode(saved) as List;
    final restored = <String, WikiArticle>{};
    for (final row in rows) {
      final article = WikiArticle(
        row['fields'],
        hasDetails: row['full'] == true,
      );
      restored[article.id] = article;
    }
    _articles = restored;
    hasCatalog = true;
    _publish();
  }

  Future<http.Response> _get(Uri uri) =>
      _client.get(uri).timeout(const Duration(seconds: 10));

  Map<String, dynamic> _json(http.Response response) {
    if (response.statusCode != 200) {
      throw http.ClientException('HTTP ${response.statusCode}');
    }
    // nếu dùng response.body sẽ tự động decode bằng chuẩn Latin-1 (mất tiếng Việt)
    final value = jsonDecode(utf8.decode(response.bodyBytes));
    if (value is! Map<String, dynamic>) {
      throw const FormatException('Sai cấu trúc dữ liệu Wiki.');
    }
    return value;
  }

  Future<Map<String, WikiArticle>> _readCatalog() async {
    final catalog = <String, WikiArticle>{};
    int? expectedTotal;
    for (var page = 0; ; page++) {
      final uri = _server
          .resolve('/api/species')
          // gán thêm ?page=0&size=100
          .replace(queryParameters: {'page': '$page', 'size': '100'});
      final data = _json(await _get(uri));
      final rows = data['content'];
      final total = data['totalElements'];
      if (data['number'] != page ||
          rows is! List ||
          total is! int ||
          total < 0 ||
          (expectedTotal != null && expectedTotal != total) ||
          data['last'] is! bool) {
        throw const FormatException('Danh mục thay đổi trong khi tải.');
      }
      expectedTotal = total;
      for (final row in rows) {
        if (row is! Map<String, dynamic>) throw const FormatException();
        final item = WikiArticle(row, hasDetails: false);
        if (catalog.containsKey(item.id)) {
          throw const FormatException('Trang danh mục bị trùng.');
        }
        catalog[item.id] = item;
      }
      if (data['last'] == true) {
        if (catalog.length != total) {
          throw const FormatException('Chưa nhận đủ danh mục.');
        }
        return catalog;
      }
      if (rows.isEmpty || catalog.length >= total) {
        throw const FormatException('Phân trang không hợp lệ.');
      }
    }
  }

  Future<WikiArticle?> _readDetails(String id) async {
    final response = await _get(
      _server.resolve('/api/species/${Uri.encodeComponent(id)}'),
    );
    // Admin có thể ẩn loài giữa lúc Flutter đọc danh sách và đọc chi tiết.
    if (response.statusCode == 404) return null;
    final item = WikiArticle(_json(response), hasDetails: true);
    if (item.id != id) throw const FormatException('Sai ID bài Wiki.');
    return item;
  }

  Future<WikiArticle?> openFromRecognition(WikiArticle summary) =>
      _openArticle(summary.id, summary: summary);

  Future<WikiArticle?> openForSubmission(String id) => _openArticle(id);

  Future<WikiArticle?> _openArticle(String id, {WikiArticle? summary}) async {
    if (!await _offline()) {
      try {
        // Trong nhánh thành công, 404 nghĩa là bài đã bị ẩn hoặc không còn.
        return await _readDetails(id);
      } on Exception {
        // Dùng bản đã lưu hoặc thông tin cơ bản của danh mục nhận diện.
      }
    }
    try {
      await _restore();
    } catch (_) {
      // Lỗi cache không làm mất nội dung cơ bản đã có trên preview.
    }
    final cached = byId(id);
    if (summary == null) return cached;
    return cached != null &&
            cached.version == summary.version &&
            cached.hasDetails
        ? cached
        : summary;
  }

  Future<Map<String, WikiArticle>> cachedRecognitionArticles() async {
    try {
      await _restore();
    } catch (_) {
      // Khi cache không đọc được, vẫn dùng các bài đã có trong bộ nhớ.
    }
    return {
      for (final article in articles)
        if (article.text('modelClassCode').isNotEmpty)
          article.text('modelClassCode'): article,
    };
  }

  /* Đồng bộ dữ liệu Wiki theo cơ chế Offline-First & cập nhật từng phần
  1. Bật trạng thái đang tải (syncing = true), xóa thông báo cũ và báo UI cập nhật
  2. Khôi phục dữ liệu cũ từ Hive (_restore) để người dùng xem ngay lập tức
  3. Tải danh mục tóm tắt mới nhất từ Server (_readCatalog), đối chiếu với cache:
      - Giữ lại bài cũ nếu đã đủ chi tiết (hasDetails) và trùng version
      - Gom ID các bài mới hoặc bị sửa đổi vào danh sách changed
      - Cập nhật ngay danh mục lên UI (hasCatalog = true) trong lúc chờ tải chi tiết
  4. Tải chi tiết các bài trong list changed theo từng nhóm 4 request song song (batchSize = 4):
      - Bài nào bị xóa trên server (null) thì gỡ khỏi "next"
      - Nếu cả nhóm 4 bài cùng lỗi thì dừng tải ngay
  5. Tăng revision và lưu toàn bộ bản mới xuống Hive (chỉ ghi đè nếu thay đổi)
  6. Bắt lỗi mạng tổng quát để hiện notice phù hợp, và luôn tắt syncing = false ở finally*/
  Future<void> _synchronize() async {
    syncing = true;
    notice = null;
    _publish();
    try {
      try {
        await _restore();
      } catch (_) {
        // Cache bị hỏng hoặc trình duyệt chặn lưu trữ vẫn cho phép đọc từ mạng.
      }
      //
      // tải từ server (chưa có detail)
      final catalog = await _readCatalog();
      // đọc từ hive
      final previous = _articles;
      // list id những bài cần lấy nội dung chi tiết
      final changed = <String>[];
      final next = <String, WikiArticle>{};
      for (final summaryWiki in catalog.values) {
        // Tra id từ server trong map cũ
        final cached = previous[summaryWiki.id];
        final reusable = cached != null && cached.hasDetails;
        next[summaryWiki.id] = reusable ? cached : summaryWiki;
        if (!reusable || cached.version != summaryWiki.version) {
          changed.add(summaryWiki.id);
        }
      }
      _articles = next;
      hasCatalog = true;
      _publish();
      // Giới hạn bốn yêu cầu cùng lúc để tránh tải dồn
      const batchSize = 4;
      for (var start = 0; start < changed.length; start += batchSize) {
        final batch = changed.skip(start).take(batchSize);
        var failures = 0;
        // await Future.wait sẽ chờ tất cả request hoàn thành
        // mỗi request đều chạy đồng thời, không tuần tự
        await Future.wait(
          batch.map((id) async {
            try {
              final article = await _readDetails(id);
              if (article == null) {
                next.remove(id);
              } else {
                next[id] = article;
              }
            } on Exception {
              failures++;
            }
          }),
        );
        _publish();
        if (failures > 0) {
          notice = 'Một số bài chưa cập nhật. Bạn có thể thử lại.';
          // Một bài lỗi riêng lẻ không ngăn tải các bài khác. Dừng nếu cả nhóm
          // không trả được dữ liệu để tránh chờ hết hạn liên tiếp khi đã mất mạng.
          if (failures == batch.length) break;
        }
      }
      revision++;
      // lưu danh mục trong ram xuống hive
      try {
        //box ở đây đã có giá trị do gọi _restore nhưng _restore có thể lỗi, thử lại nếu null
        final box = _box ??= await _openCache();
        // Ghi danh mục và bài viết cùng nhau
        // Tạo danh sách dữ liệu cần lưu vào cache
        final List<Map<String, dynamic>> listData = [
          for (final item in next.values)
            {'full': item.hasDetails, 'fields': item.fields},
        ];
        // Chuyển toàn bộ danh sách thành chuỗi JSON
        final String encoded = jsonEncode(listData);
        if (box.get(_cacheKey) != encoded) await box.put(_cacheKey, encoded);
      } catch (_) {
        notice = 'Đã tải Wiki nhưng chưa lưu được trên thiết bị.';
      }
    } on Exception {
      notice = hasCatalog
          ? 'Chưa kết nối được máy chủ. Đang hiển thị bản đã tải.'
          : 'Chưa tải được Wiki. Hãy kết nối mạng và thử lại.';
    } finally {
      syncing = false;
      _publish();
    }
  }

    // Trả ảnh có sẵn ngay, không phải chờ
  Uint8List? cachedCover(String path) => _covers[path];

  Future<Uint8List?> fetchCover(String path) async {
    final saved = _covers[path];
    if (saved != null) return saved;
    return _coverRequests[path] ??= _downloadCover(path).whenComplete(() {
      _coverRequests.remove(path);
    });
  }

  Future<Uint8List?> _downloadCover(String path) async {
    if (!RegExp(r'^/media/species/[\w-]+\.(jpg|jpeg|png)$').hasMatch(path)) {
      return null;
    }
    try {
      final response = await _get(_server.resolve(path));
      if (response.statusCode == 200 &&
          // ?. sử dụng phương thức an toàn, nếu headers null trả về null
          response.headers['content-type']?.startsWith('image/') == true) {
        // Đủ số lượng thì bỏ ảnh cũ nhất để không tốn bộ nhớ
        if (_covers.length >= _maxCovers) _covers.remove(_covers.keys.first);
        // bodyBytes giữ nguyên mảng byte gốc
        return _covers[path] = response.bodyBytes;
      }
    } on Exception {
      // Ảnh chỉ tải khi có mạng, lỗi tải ảnh không làm mất nội dung Wiki
    }
    return null;
  }

  @override
  void dispose() {
    _disposed = true;
    super.dispose();
  }
}
