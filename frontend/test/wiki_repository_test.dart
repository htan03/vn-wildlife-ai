import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart' show kIsWeb;
import 'package:flutter_test/flutter_test.dart';
import 'package:hive_ce_flutter/hive_flutter.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:vn_wildlife_frontend/features/wiki/wiki_repository.dart';

Map<String, dynamic> species(String id, String name, String version) => {
  'id': id,
  'displayName': name,
  'active': true,
  'updatedAt': version,
  'animalGroup': 'BIRD',
  'coverImageUrl': '/media/species/test.png',
};

http.Response jsonReply(Object body) => http.Response.bytes(
  utf8.encode(jsonEncode(body)),
  200,
  headers: {'content-type': 'application/json'},
);

void main() {
  test(
    'Lưu bài lên đĩa, mở lại ngoại tuyến rồi cập nhật thay đổi và loại loài đã ẩn',
    () async {
      final directory = kIsWeb
          ? null
          : await Directory.systemTemp.createTemp('wiki-test-');
      final boxName = 'wiki_test_${DateTime.now().microsecondsSinceEpoch}';
      Future<Box<String>> open() =>
          Hive.openBox<String>(boxName, path: directory?.path);
      addTearDown(() async {
        await (await open()).deleteFromDisk();
        await directory?.delete(recursive: true);
      });
      var rows = [species('a', 'Chim A', 'v1'), species('b', 'Chim B', 'v1')];
      var offline = false;
      var failSecondPage = false;
      var missingArticle = '';
      var failingArticle = '';
      final details = <String>[];
      var covers = 0;
      final client = MockClient((request) async {
        expect(request.method, 'GET');
        expect(request.headers.containsKey('Authorization'), isFalse);
        if (offline) throw http.ClientException('offline');
        if (request.url.path == '/media/species/test.png') {
          covers++;
          return http.Response.bytes(
            [1, 2, 3],
            200,
            headers: {'content-type': 'image/png'},
          );
        }
        if (request.url.path == '/api/species') {
          final page = int.parse(request.url.queryParameters['page']!);
          if (page == 1 && failSecondPage) return http.Response('', 503);
          return jsonReply({
            'content': rows.skip(page).take(1).toList(),
            'number': page,
            'totalElements': rows.length,
            'last': page + 1 >= rows.length,
          });
        }
        final id = request.url.pathSegments.last;
        details.add(id);
        if (id == missingArticle) return http.Response('', 404);
        if (id == failingArticle) return http.Response('', 503);
        final row = rows.firstWhere((row) => row['id'] == id);
        return jsonReply({...row, 'habitat': 'Rừng ${row['updatedAt']}'});
      });
      WikiRepository repository() => WikiRepository(
        client,
        server: Uri.parse('http://wiki.test'),
        openCache: open,
      );
      final first = repository();
      await first.refresh();
      expect(first.notice, isNull);
      expect(first.byId('b')!.text('habitat'), 'Rừng v1');
      expect(details, ['a', 'b']);
      expect(covers, 0);
      expect(await first.fetchCover('/media/species/test.png'), [1, 2, 3]);
      expect(covers, 1);
      first.dispose();
      await (await open()).close();

      // Một repository mới chỉ có thể phục hồi dữ liệu bằng cách mở lại file cache.
      offline = true;
      final second = repository();
      await second.refresh();
      expect(second.byId('a')!.text('habitat'), 'Rừng v1');
      expect(second.notice, contains('bản đã tải'));
      expect(await second.fetchCover('/media/species/test.png'), isNull);

      offline = false;
      details.clear();
      rows = [species('a', 'A mới', 'v2'), species('c', 'Chim C', 'v1')];
      failSecondPage = true;
      await second.refresh();
      expect(second.byId('b'), isNotNull);
      expect(second.byId('a')!.name, 'Chim A');
      failSecondPage = false;
      await second.refresh();
      expect(second.byId('a')!.text('habitat'), 'Rừng v2');
      expect(second.byId('b'), isNull);
      expect(details, ['a', 'c']);
      details.clear();
      await second.refresh();
      expect(details, isEmpty);
      expect(covers, 1);
      rows = [species('c', 'Chim C', 'v2')];
      missingArticle = 'c';
      await second.refresh();
      expect(second.articles, isEmpty);
      rows = [for (var i = 0; i < 6; i++) species('$i', 'Loài $i', 'v1')];
      failingArticle = '1';
      await second.refresh();
      expect(second.byId('1')!.hasDetails, isFalse);
      expect(second.byId('5')!.hasDetails, isTrue);
      details.clear();
      failingArticle = '';
      await second.refresh();
      expect(details, ['1']);
      second.dispose();
    },
  );
}
