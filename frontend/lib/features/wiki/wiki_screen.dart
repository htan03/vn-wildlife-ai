import 'dart:async';

import 'package:connectivity_plus/connectivity_plus.dart';
import 'package:material_ui/material_ui.dart';

import 'wiki_detail_screen.dart';
import 'wiki_repository.dart';
import 'wiki_thumbnail.dart';

class WikiScreen extends StatefulWidget {
  const WikiScreen({
    super.key,
    required this.repository,
    this.connectivityChanges,
  });

  final WikiRepository repository;
  final Stream<List<ConnectivityResult>>? connectivityChanges;

  @override
  State<WikiScreen> createState() => _WikiScreenState();
}

// Mixin các hàm có sẵn của WidgetsBindingObserver
class _WikiScreenState extends State<WikiScreen> with WidgetsBindingObserver {
  // StreamSubscription: đối tượng quản lý Stream
  late final StreamSubscription<List<ConnectivityResult>> _connection;
  String _query = '';

  @override
  void initState() {
    super.initState();
    // Đăng ký nhận thông báo
    WidgetsBinding.instance.addObserver(this);
    final changes =
        widget.connectivityChanges ?? Connectivity().onConnectivityChanged;
    _connection = changes.listen((listConnect) {
      // Kiểm tra có ít nhất 1 kết nối khác với trạng thái mất mạng (none)
      if (listConnect.any((type) => type != ConnectivityResult.none)) {
        _refreshOnConnection();
      }
    }, onError: (Object _) {});
    // khởi tạo callback sau khi màn hình (build) được vẽ xong
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) widget.repository.refresh();
    });
  }

  Future<void> _refreshOnConnection() async {
    final repository = widget.repository;
    //Kiểm tra repository có đang syncing không
    final wasSyncing = repository.syncing;
    await repository.refresh();
    // Nếu kết nối trở lại đúng lúc request cũ đang hết hạn, thử một lần nữa trên kết nối mới.
    if (mounted && wasSyncing && repository.notice != null) {
      await repository.refresh();
    }
  }

  // Người dùng quay lại ứng dụng để tương tác
  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) widget.repository.refresh();
  }

  @override
  void dispose() {
    _connection.cancel();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final repository = widget.repository;
    final theme = Theme.of(context);
    return Center(
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 620),
        // Widget lắng nghe ChangeNotifier
        child: ListenableBuilder(
          listenable: repository,
          builder: (context, _) {
            final matches = repository.articles
                .where(
                  (item) => [
                    item.name,
                    item.text('scientificName'),
                    // "..." Biến mảng [localNames] thành các String ngang hàng với scientificName
                    // Dùng để tra cứu. List không .toLowerCase được
                    ...item.items('localNames'),
                  ].any((name) => name.toLowerCase().contains(_query)),
                )
                .toList();
            return RefreshIndicator(
              onRefresh: repository.refresh,
              child: CustomScrollView(
                // List quá   ngắn sẽ bị khóa trượt
                // AlwaysScrollableScrollPhysics cho người dùng kéo trượt mọi lúc
                physics: const AlwaysScrollableScrollPhysics(),
                slivers: [
                  SliverPadding(
                    padding: const EdgeInsets.fromLTRB(20, 16, 20, 8),
                    sliver: SliverToBoxAdapter(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          Row(
                            children: [
                              Expanded(
                                child: Text(
                                  'Wiki động vật',
                                  style: theme.textTheme.headlineSmall,
                                ),
                              ),
                              IconButton(
                                tooltip: 'Làm mới Wiki',
                                onPressed: repository.syncing
                                    ? null
                                    : repository.refresh,
                                icon: const Icon(Icons.refresh),
                              ),
                            ],
                          ),
                          TextField(
                            decoration: const InputDecoration(
                              prefixIcon: Icon(Icons.search),
                              hintText: 'Tìm theo tên loài',
                            ),
                            onChanged: (value) => setState(
                              () => _query = value.trim().toLowerCase(),
                            ),
                          ),
                          if (repository.syncing)
                            const Padding(
                              padding: EdgeInsets.only(top: 8),
                              child: LinearProgressIndicator(),
                            ),
                          if (repository.notice != null)
                            Padding(
                              padding: const EdgeInsets.symmetric(vertical: 12),
                              child: Text(
                                repository.notice!,
                                style: theme.textTheme.bodyMedium,
                              ),
                            ),
                          if (matches.isEmpty && repository.hasCatalog)
                            Padding(
                              padding: const EdgeInsets.only(top: 12),
                              child: Text(
                                _query.isEmpty
                                    ? 'Chưa có loài nào được công bố.'
                                    : 'Không tìm thấy loài phù hợp.',
                              ),
                            ),
                        ],
                      ),
                    ),
                  ),
                  SliverPadding(
                    padding: const EdgeInsets.fromLTRB(20, 0, 20, 24),
                    sliver: SliverList.builder(
                      itemCount: matches.length,
                      itemBuilder: (context, index) {
                        final item = matches[index];
                        final cover = item.text('coverImageUrl');
                        return Card(
                          child: ListTile(
                            leading: WikiThumbnail(
                              key: ValueKey((repository, item.id, cover)),
                              repository: repository,
                              path: cover,
                              revision: repository.revision,
                            ),
                            title: Text(item.name),
                            subtitle: Text(
                              [
                                item.group,
                                if (item.text('scientificName').isNotEmpty)
                                  item.text('scientificName'),
                              ].join(' · '),
                            ),
                            trailing: const Icon(Icons.chevron_right),
                            onTap: () => Navigator.of(context).push(
                              MaterialPageRoute<void>(
                                  // Closure, giữ lại biến cục bộ ở từng dòng (item)
                                builder: (_) => WikiDetailScreen(
                                  repository: repository,
                                  speciesId: item.id,
                                ),
                              ),
                            ),
                          ),
                        );
                      },
                    ),
                  ),
                ],
              ),
            );
          },
        ),
      ),
    );
  }
}
