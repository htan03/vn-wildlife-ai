import 'dart:async';
import 'dart:typed_data';

import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../app/theme/app_theme.dart';
import '../auth/auth_provider.dart';
import '../submissions/submission_widgets.dart';
import 'diary_repository.dart';

class DiaryScreen extends StatefulWidget {
  const DiaryScreen({
    super.key,
    required this.repository,
    required this.onOpenEntry,
  });

  final DiaryRepository repository;
  final ValueChanged<DiaryEntry> onOpenEntry;

  @override
  State<DiaryScreen> createState() => _DiaryScreenState();
}

class _DiaryScreenState extends State<DiaryScreen> {
  final List<DiaryEntry> _entries = [];
  late final String? _owner;
  bool _loading = false;
  bool _hasMore = true;
  int _nextPage = 0;
  int _photoRevision = 0;
  final _photoCache = PhotoCache();
  String? _notice;

  @override
  void initState() {
    super.initState();
    _owner = context.read<AuthProvider>().session?.userId;
    unawaited(_load(reset: true));
  }

  Future<void> _load({bool reset = false}) async {
    if (_loading || (!reset && !_hasMore)) return;
    final auth = context.read<AuthProvider>();
    final session = await auth.ensureFreshSession();
    if (!mounted) return;
    if (session == null || _owner == null || session.userId != _owner) {
      setState(() => _notice = 'Vui lòng đăng nhập lại để xem Nhật ký.');
      return;
    }
    if (!session.expiresAt.isAfter(DateTime.now())) {
      setState(
        () => _notice = session.refreshToken == null
            ? 'Phiên đã hết hạn. Đăng nhập lại để cập nhật Nhật ký.'
            : 'Chưa làm mới được phiên. Kiểm tra kết nối để cập nhật Nhật ký.',
      );
      return;
    }
    final page = reset ? 0 : _nextPage;
    setState(() {
      _loading = true;
      _notice = null;
    });
    try {
      final result = await widget.repository.page(session, page: page);
      if (!mounted || auth.session?.userId != session.userId) return;
      setState(() {
        if (reset) {
          _entries.clear();
          _photoRevision++;
          _photoCache.clear();
        }
        final known = _entries.map((entry) => entry.id).toSet();
        _entries.addAll(result.entries.where((entry) => known.add(entry.id)));
        _hasMore = result.hasMore;
        _nextPage = page + 1;
      });
    } on DiaryRequestException catch (error) {
      if (error.needsSignIn) {
        auth.requireSignIn(session.accessToken);
      } else if (mounted) {
        setState(() {
          if (error.accessDenied) {
            _entries.clear();
            _nextPage = 0;
            _hasMore = true;
          }
          _notice = error.message;
        });
      }
    } catch (_) {
      if (mounted) setState(() => _notice = 'Chưa tải được Nhật ký.');
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final auth = context.watch<AuthProvider>();
    final session = auth.session;
    if (session?.userId != _owner) return const SizedBox.shrink();
    final byMonth = <(int, int), List<DiaryEntry>>{};
    for (final entry in _entries) {
      final date = entry.capturedAt.toLocal();
      (byMonth[(date.year, date.month)] ??= []).add(entry);
    }
    return LayoutBuilder(
      builder: (context, constraints) {
        const inset = 18.0;
        const gap = 12.0;
        final scaledText = MediaQuery.textScalerOf(context).scale(16);
        final columns = constraints.maxWidth < 350 || scaledText > 21 ? 1 : 2;
        final width =
            (constraints.maxWidth - 2 * inset - (columns - 1) * gap) / columns;
        return RefreshIndicator(
          onRefresh: () => _load(reset: true),
          child: CustomScrollView(
            physics: const AlwaysScrollableScrollPhysics(),
            slivers: [
              SliverToBoxAdapter(
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(inset, 18, 8, 6),
                  child: Row(
                    children: [
                      Expanded(
                        child: Text(
                          'Nhật ký của tôi',
                          style: Theme.of(context).textTheme.headlineSmall,
                        ),
                      ),
                      IconButton(
                        tooltip: 'Làm mới Nhật ký',
                        onPressed: _loading ? null : () => _load(reset: true),
                        icon: const Icon(Icons.refresh),
                      ),
                    ],
                  ),
                ),
              ),
              if (_entries.isEmpty)
                SliverFillRemaining(
                  hasScrollBody: false,
                  child: Center(
                    child: Padding(
                      padding: const EdgeInsets.all(24),
                      child: _loading
                          ? const CircularProgressIndicator()
                          : Column(
                              mainAxisSize: MainAxisSize.min,
                              children: [
                                Text(
                                  _notice ?? 'Chưa có quan sát được xác nhận.',
                                  textAlign: TextAlign.center,
                                ),
                                if (session != null &&
                                    !session.expiresAt.isAfter(DateTime.now()))
                                  TextButton(
                                    onPressed: session.refreshToken == null
                                        ? () => auth.requireSignIn(
                                            session.accessToken,
                                          )
                                        : () => _load(reset: true),
                                    child: Text(
                                      session.refreshToken == null
                                          ? 'Đăng nhập lại'
                                          : 'Thử lại',
                                    ),
                                  ),
                                if (_notice != null &&
                                    session?.userId != null &&
                                    session!.expiresAt.isAfter(DateTime.now()))
                                  TextButton(
                                    onPressed: () => _load(reset: true),
                                    child: const Text('Thử lại'),
                                  ),
                              ],
                            ),
                    ),
                  ),
                )
              else if (session != null) ...[
                for (final group in byMonth.entries) ...[
                  SliverToBoxAdapter(
                    child: Padding(
                      padding: const EdgeInsets.fromLTRB(inset, 16, inset, 10),
                      child: Text(
                        'Tháng ${group.key.$2}, ${group.key.$1}',
                        style: Theme.of(context).textTheme.titleMedium,
                      ),
                    ),
                  ),
                  SliverPadding(
                    padding: const EdgeInsets.symmetric(horizontal: inset),
                    sliver: SliverGrid.builder(
                      gridDelegate: SliverGridDelegateWithFixedCrossAxisCount(
                        crossAxisCount: columns,
                        crossAxisSpacing: gap,
                        mainAxisSpacing: 12,
                        mainAxisExtent: width * .72 + scaledText * 3.8 + 16,
                      ),
                      itemCount: group.value.length,
                      itemBuilder: (context, index) {
                        final entry = group.value[index];
                        return _ObservationTile(
                          key: ValueKey((entry.id, _photoRevision)),
                          entry: entry,
                          width: width,
                          saved: _photoCache.saved((entry.id, _photoRevision)),
                          load: () => _photoCache.load(
                            (entry.id, _photoRevision),
                            () => widget.repository.photo(session, entry),
                          ),
                          onTap: () => widget.onOpenEntry(entry),
                        );
                      },
                    ),
                  ),
                ],
                SliverToBoxAdapter(
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(inset, 10, inset, 22),
                    child: Column(
                      children: [
                        if (_notice != null) Text(_notice!),
                        if (_loading) const LinearProgressIndicator(),
                        if (!_loading && _hasMore)
                          OutlinedButton(
                            onPressed: _load,
                            child: const Text('Xem thêm'),
                          ),
                      ],
                    ),
                  ),
                ),
              ],
            ],
          ),
        );
      },
    );
  }
}

class DiaryRecent extends StatefulWidget {
  const DiaryRecent({
    super.key,
    required this.repository,
    required this.onOpenEntry,
  });

  final DiaryRepository repository;
  final ValueChanged<DiaryEntry> onOpenEntry;

  @override
  State<DiaryRecent> createState() => _DiaryRecentState();
}

class _DiaryRecentState extends State<DiaryRecent> {
  Future<DiaryPage>? _recent;
  late final String? _owner;

  @override
  void initState() {
    super.initState();
    final session = context.read<AuthProvider>().session;
    _owner = session?.userId;
    if (session?.userId != null && session!.expiresAt.isAfter(DateTime.now())) {
      _recent = widget.repository.page(session, page: 0, size: 3);
    }
  }

  @override
  Widget build(BuildContext context) {
    final session = context.watch<AuthProvider>().session;
    if (session == null || session.userId != _owner) {
      return const SizedBox.shrink();
    }
    return FutureBuilder<DiaryPage>(
      future: _recent,
      builder: (context, snapshot) {
        if (snapshot.connectionState == ConnectionState.waiting) {
          return const LinearProgressIndicator();
        }
        final error = snapshot.error;
        if (error is DiaryRequestException) {
          return Text(error.message);
        }
        if (error != null) {
          return const Text('Chưa tải được Nhật ký gần đây.');
        }
        final entries = snapshot.data?.entries ?? const <DiaryEntry>[];
        if (entries.isEmpty) {
          return const Text('Chưa có quan sát được xác nhận.');
        }
        return Column(
          children: [
            for (final entry in entries)
              ListTile(
                contentPadding: EdgeInsets.zero,
                leading: SizedBox.square(
                  dimension: 48,
                  child: SubmissionPhoto(
                    key: ValueKey(entry.id),
                    thumbnail: true,
                    displayWidth: 48,
                    load: () => widget.repository.photo(session, entry),
                    semanticLabel: 'Ảnh quan sát ${entry.speciesName}',
                  ),
                ),
                title: Text(entry.speciesName),
                subtitle: Text(_shortDate(entry.capturedAt)),
                trailing: const Icon(Icons.chevron_right),
                onTap: () => widget.onOpenEntry(entry),
              ),
          ],
        );
      },
    );
  }
}

class _ObservationTile extends StatelessWidget {
  const _ObservationTile({
    super.key,
    required this.entry,
    required this.width,
    required this.saved,
    required this.load,
    required this.onTap,
  });

  final DiaryEntry entry;
  final double width;
  final Uint8List? saved;
  final Future<Uint8List?> Function() load;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Material(
      color: AppColors.paper,
      borderRadius: BorderRadius.circular(10),
      clipBehavior: Clip.antiAlias,
      child: InkWell(
        onTap: onTap,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            SizedBox(
              height: width * .72,
              child: SubmissionPhoto(
                saved: saved,
                load: load,
                thumbnail: true,
                displayWidth: width,
                semanticLabel: 'Ảnh quan sát ${entry.speciesName}',
              ),
            ),
            const SizedBox(height: 7),
            Text(
              entry.speciesName,
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
              style: theme.textTheme.titleSmall,
            ),
            Text(
              _shortDate(entry.capturedAt),
              style: theme.textTheme.bodySmall,
            ),
          ],
        ),
      ),
    );
  }
}

String _shortDate(DateTime time) {
  final date = time.toLocal();
  return '${date.day.toString().padLeft(2, '0')}/${date.month.toString().padLeft(2, '0')}/${date.year}';
}
