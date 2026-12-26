import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../app/theme/app_theme.dart';
import '../auth/auth_provider.dart';
import '../diary/diary_detail_screen.dart';
import '../diary/diary_repository.dart';
import '../submissions/submission_api.dart';
import '../submissions/submission_detail_screen.dart';
import '../submissions/submission_repository.dart';
import '../wiki/wiki_repository.dart';
import 'notification_repository.dart';

class NotificationsScreen extends StatefulWidget {
  const NotificationsScreen({
    super.key,
    required this.repository,
    required this.diary,
    required this.submissions,
    required this.wiki,
    required this.onUnreadCount,
  });

  final NotificationRepository repository;
  final DiaryRepository diary;
  final SubmissionRepository submissions;
  final WikiRepository wiki;
  final ValueChanged<int> onUnreadCount;

  @override
  State<NotificationsScreen> createState() => _NotificationsScreenState();
}

class _NotificationsScreenState extends State<NotificationsScreen>
    with WidgetsBindingObserver {
  final _items = <String, ReviewNotification>{};
  final _readInDetail = <String>{};
  int _readRevision = 0;
  int _nextPage = 0;
  bool _hasMore = false;
  bool _loading = true;
  bool _openingDetail = false;
  bool _refreshAfterDetail = false;
  String? _notice;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    unawaited(_load());
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state != AppLifecycleState.resumed) return;
    if (ModalRoute.of(context)?.isCurrent != true) {
      _refreshAfterDetail = true;
    } else if (!_loading) {
      unawaited(_load());
    }
  }

  Future<void> _load({bool more = false}) async {
    final auth = context.read<AuthProvider>();
    final session = await auth.ensureFreshSession();
    if (!mounted) return;
    if (session == null) return;
    final page = more ? _nextPage : 0;
    final readRevision = _readRevision;
    setState(() {
      _loading = true;
      _notice = null;
    });
    try {
      final result = await widget.repository.page(session, page);
      if (!mounted || !auth.ownsToken(session.accessToken)) return;
      setState(() {
        if (!more) _items.clear();
        for (final item in result.items) {
          _items[item.id] = item;
        }
        _nextPage = page + 1;
        _hasMore = result.hasMore;
      });
      // Phản hồi danh sách cũ có thể về sau khi một mục đã được đánh dấu đọc.
      if (readRevision == _readRevision) {
        widget.onUnreadCount(result.unreadCount);
      }
    } on NotificationRequestException catch (error) {
      if (error.status == 401) {
        if (mounted) auth.requireSignIn(session.accessToken);
      } else if (mounted) {
        setState(() => _notice = error.message);
      }
    } catch (_) {
      if (mounted) setState(() => _notice = 'Chưa tải được thông báo.');
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _open(ReviewNotification item) async {
    if (_openingDetail) return;
    _openingDetail = true;
    try {
      final onUnreadCount = widget.onUnreadCount;
      await Navigator.of(context).push<void>(
        MaterialPageRoute(
          builder: (_) => _NotificationDetailScreen(
            id: item.id,
            repository: widget.repository,
            diary: widget.diary,
            submissions: widget.submissions,
            wiki: widget.wiki,
            onRead: (count) {
              if (mounted) setState(() => _readInDetail.add(item.id));
              if (count != null) {
                _readRevision++;
                onUnreadCount(count);
              }
            },
          ),
        ),
      );
    } finally {
      _openingDetail = false;
    }
    if (mounted && _refreshAfterDetail) {
      _refreshAfterDetail = false;
      await _load();
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('Thông báo'),
        actions: [
          IconButton(
            tooltip: 'Làm mới thông báo',
            onPressed: _loading ? null : _load,
            icon: const Icon(Icons.refresh),
          ),
        ],
      ),
      body: RefreshIndicator(
        onRefresh: () => _loading ? Future<void>.value() : _load(),
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.symmetric(vertical: 12),
          children: [
            if (_loading) const LinearProgressIndicator(),
            if (_notice case final notice?)
              ListTile(
                title: Text(notice),
                trailing: TextButton(
                  onPressed: _load,
                  child: const Text('Thử lại'),
                ),
              ),
            if (!_loading && _notice == null && _items.isEmpty)
              const ListTile(title: Text('Chưa có thông báo kiểm duyệt.')),
            for (final item in _items.values)
              ListTile(
                leading: Icon(
                  item.approved
                      ? Icons.check_circle_outline
                      : Icons.info_outline,
                ),
                title: Text(
                  item.title,
                  style: item.read || _readInDetail.contains(item.id)
                      ? null
                      : const TextStyle(fontWeight: FontWeight.bold),
                ),
                subtitle: Text(
                  '${item.message}\n${_formatDate(context, item.createdAt)}',
                ),
                trailing: item.read || _readInDetail.contains(item.id)
                    ? null
                    : const Text('Chưa đọc'),
                onTap: () => _open(item),
              ),
            if (_hasMore && !_loading)
              TextButton(
                onPressed: () => _load(more: true),
                child: const Text('Tải thêm thông báo'),
              ),
          ],
        ),
      ),
    );
  }
}

class _NotificationDetailScreen extends StatefulWidget {
  const _NotificationDetailScreen({
    required this.id,
    required this.repository,
    required this.diary,
    required this.submissions,
    required this.wiki,
    required this.onRead,
  });

  final String id;
  final NotificationRepository repository;
  final DiaryRepository diary;
  final SubmissionRepository submissions;
  final WikiRepository wiki;
  final ValueChanged<int?> onRead;

  @override
  State<_NotificationDetailScreen> createState() =>
      _NotificationDetailScreenState();
}

class _NotificationDetailScreenState extends State<_NotificationDetailScreen> {
  ReviewNotification? _item;
  bool _loading = true;
  bool _opening = false;
  String? _notice;

  @override
  void initState() {
    super.initState();
    unawaited(_load());
  }

  Future<void> _load() async {
    final auth = context.read<AuthProvider>();
    final session = await auth.ensureFreshSession();
    if (!mounted) return;
    if (session == null) return;
    setState(() {
      _loading = true;
      _notice = null;
    });
    try {
      final item = _item ?? await widget.repository.detail(session, widget.id);
      if (!mounted || !auth.ownsToken(session.accessToken)) return;
      setState(() => _item = item);
      if (item.read) {
        widget.onRead(null);
        return;
      }

      // Chờ nội dung chi tiết được vẽ rồi mới xác nhận đã đọc với máy chủ.
      await WidgetsBinding.instance.endOfFrame;
      if (!mounted || ModalRoute.of(context)?.isCurrent != true) return;
      final count = await widget.repository.markRead(session, item.id);
      if (auth.ownsToken(session.accessToken)) {
        widget.onRead(count);
      }
    } on NotificationRequestException catch (error) {
      if (mounted && error.status == 401) {
        auth.requireSignIn(session.accessToken);
      } else if (mounted) {
        setState(() => _notice = _item == null ? error.message : _readError);
      }
    } catch (_) {
      if (mounted) {
        setState(
          () =>
              _notice = _item == null ? 'Chưa tải được chi tiết.' : _readError,
        );
      }
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  static const _readError = 'Chưa xác nhận đã đọc. Vui lòng thử lại.';

  Future<void> _openRelated(ReviewNotification item) async {
    final auth = context.read<AuthProvider>();
    final session = await auth.ensureFreshSession();
    if (!mounted) return;
    final owner = session?.userId;
    if (_opening || session == null || owner == null) return;
    setState(() => _opening = true);
    try {
      final Widget screen;
      if (item.approved) {
        final entry = await widget.diary.detail(session, item.diaryEntryId!);
        screen = DiaryDetailScreen(
          owner: owner,
          entry: entry,
          repository: widget.diary,
          wiki: widget.wiki,
          submissions: widget.submissions,
        );
      } else {
        final submission = await widget.submissions.openByServerId(
          session,
          item.submissionId,
        );
        screen = SubmissionDetailScreen(
          owner: owner,
          item: submission,
          repository: widget.submissions,
          wiki: widget.wiki,
        );
      }
      if (!mounted || !auth.ownsToken(session.accessToken)) return;
      await Navigator.of(context)
          .push<void>(MaterialPageRoute(builder: (_) => screen));
    } on DiaryRequestException catch (error) {
      if (mounted && error.needsSignIn) {
        auth.requireSignIn(session.accessToken);
      } else if (mounted) {
        _showOpenError(item);
      }
    } on SubmissionApiException catch (error) {
      if (mounted && error.status == 401) {
        auth.requireSignIn(session.accessToken);
      } else if (mounted) {
        _showOpenError(item);
      }
    } catch (_) {
      if (mounted) _showOpenError(item);
    } finally {
      if (mounted) setState(() => _opening = false);
    }
  }

  void _showOpenError(ReviewNotification item) {
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text(
          item.approved
              ? 'Chưa mở được mục Nhật ký.'
              : 'Chưa mở được đóng góp.',
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final item = _item;
    return Scaffold(
      backgroundColor: AppColors.paper,
      appBar: AppBar(title: const Text('Chi tiết thông báo')),
      body: ListView(
        padding: const EdgeInsets.all(20),
        children: [
          if (item != null) ...[
            Text(item.title, style: Theme.of(context).textTheme.titleLarge),
            Text(_formatDate(context, item.createdAt)),
            const SizedBox(height: 16),
            Text(item.message),
          ],
          if (_loading || _opening) const LinearProgressIndicator(),
          if (_notice case final notice?) ...[
            Padding(
              padding: const EdgeInsets.only(top: 12),
              child: Text(notice),
            ),
            TextButton(
              onPressed: _loading ? null : _load,
              child: const Text('Thử lại'),
            ),
          ],
          if (item != null &&
              (!item.approved || item.diaryEntryId != null)) ...[
            const SizedBox(height: 20),
            OutlinedButton(
              onPressed: _loading || _opening ? null : () => _openRelated(item),
              child: Text(item.approved ? 'Mở Nhật ký' : 'Xem đóng góp'),
            ),
          ],
        ],
      ),
    );
  }
}

String _formatDate(BuildContext context, DateTime date) {
  final local = date.toLocal();
  final time = MaterialLocalizations.of(
    context,
  ).formatTimeOfDay(TimeOfDay.fromDateTime(local), alwaysUse24HourFormat: true);
  return '${local.day}/${local.month}/${local.year} · $time';
}
