import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../auth/auth_api.dart';
import '../auth/auth_provider.dart';
import '../wiki/wiki_repository.dart';
import 'submission_api.dart';
import 'submission_detail_screen.dart';
import 'submission_repository.dart';
import 'submission_widgets.dart';

class SubmissionsScreen extends StatefulWidget {
  const SubmissionsScreen({
    super.key,
    required this.repository,
    required this.wiki,
    required this.owner,
    this.initialIds = const [],
  });

  final SubmissionRepository repository;
  final WikiRepository wiki;
  final String owner;
  final List<String> initialIds;

  @override
  State<SubmissionsScreen> createState() => _SubmissionsScreenState();
}

class _SubmissionsScreenState extends State<SubmissionsScreen> {
  List<SubmissionItem> _items = const [];
  final Set<String> _sending = {};
  bool _isLoading = true;
  int _photoRevision = 0;
  final _photoCache = PhotoCache();
  String? _notice;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) unawaited(_start());
    });
  }

  Future<void> _start() async {
    final auth = context.read<AuthProvider>();
    if (auth.session?.userId != widget.owner) return;
    try {
      await _readLocal();
    } catch (_) {
      if (mounted) setState(() => _notice = 'Không thể đọc hàng chờ trên máy.');
    } finally {
      if (mounted) setState(() => _isLoading = false);
    }
    // Chỉ tự gửi các mục vừa được người dùng xác nhận ở màn hình nhận diện.
    for (final id in widget.initialIds) {
      if (!mounted || auth.session?.userId != widget.owner) return;
      await _send(id, auth);
    }
    if (mounted) await _refresh();
  }

  Future<void> _readLocal() async {
    final items = await widget.repository.items(widget.owner);
    if (mounted) setState(() => _items = items);
  }

  Future<void> _refresh({bool reloadPhotos = false}) async {
    final auth = context.read<AuthProvider>();
    final session = await auth.ensureFreshSession();
    if (!mounted) return;
    if (session == null || session.userId != widget.owner) return;
    setState(() {
      _notice = null;
      if (reloadPhotos) {
        _photoRevision++;
        _photoCache.clear();
      }
    });
    try {
      await widget.repository.refreshHistory(session);
      await _readLocal();
    } on SubmissionApiException catch (error) {
      if (error.needsSignIn) {
        auth.requireSignIn(
          session.accessToken,
          accessDenied: error.status == 403,
        );
      } else if (mounted) {
        setState(
          () => _notice = 'Chưa cập nhật được lịch sử. ${error.message}',
        );
      }
    } catch (_) {
      if (mounted) {
        setState(() => _notice = 'Chưa cập nhật được lịch sử từ máy chủ.');
      }
    }
  }

  Future<void> _openDetail(SubmissionItem item) async {
    await Navigator.of(context).push<void>(
      MaterialPageRoute(
        builder: (_) => SubmissionDetailScreen(
          owner: widget.owner,
          item: item,
          repository: widget.repository,
          wiki: widget.wiki,
        ),
      ),
    );
    if (mounted) await _refresh();
  }

  Future<void> _send(String id, AuthProvider auth) async {
    if (!_sending.add(id)) return;
    if (mounted) setState(() => _notice = null);
    String? token;
    try {
      token = (await auth.ensureFreshSession())?.accessToken;
      if (!mounted) return;
      await widget.repository.send(
        widget.owner,
        id,
        currentSession: () => auth.session,
        ownsToken: auth.ownsToken,
      );
    } on SubmissionApiException catch (error) {
      if (error.needsSignIn && token != null) {
        auth.requireSignIn(token, accessDenied: error.status == 403);
      }
    } catch (_) {
      if (mounted) {
        setState(() => _notice = 'Không thể cập nhật hàng chờ trên máy.');
      }
    } finally {
      _sending.remove(id);
      if (mounted) {
        try {
          await _readLocal();
        } catch (_) {
          if (mounted) {
            setState(() => _notice = 'Không thể đọc hàng chờ trên máy.');
          }
        }
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final auth = context.watch<AuthProvider>();
    final session = auth.session;
    if (session == null || session.userId != widget.owner) {
      return const SizedBox.shrink();
    }
    final expired = !session.expiresAt.isAfter(DateTime.now());
    final headers = [
      if (expired)
        ListTile(
          title: Text(
            session.refreshToken == null
                ? 'Phiên đã hết hạn. Đăng nhập lại để gửi đóng góp.'
                : 'Chưa làm mới được phiên. Đóng góp vẫn được giữ trên máy.',
          ),
          trailing: TextButton(
            onPressed: session.refreshToken == null
                ? () => auth.requireSignIn(session.accessToken)
                : _refresh,
            child: Text(session.refreshToken == null ? 'Đăng nhập' : 'Thử lại'),
          ),
        ),
      if (_notice != null)
        Padding(
          padding: const EdgeInsets.only(bottom: 12),
          child: Text(_notice!),
        ),
      if (_items.isEmpty) const Text('Chưa có đóng góp.'),
    ];
    return Scaffold(
      appBar: AppBar(
        title: const Text('Đóng góp của tôi'),
        actions: [
          IconButton(
            onPressed: () => _refresh(reloadPhotos: true),
            icon: const Icon(Icons.refresh),
            tooltip: 'Làm mới',
          ),
        ],
      ),
      body: SafeArea(
        child: _isLoading
            ? const Center(child: CircularProgressIndicator())
            : RefreshIndicator(
                onRefresh: () => _refresh(reloadPhotos: true),
                child: ListView.builder(
                  physics: const AlwaysScrollableScrollPhysics(),
                  padding: const EdgeInsets.all(16),
                  itemCount: headers.length + _items.length,
                  itemBuilder: (context, index) => index < headers.length
                      ? headers[index]
                      : _buildItem(
                          _items[index - headers.length],
                          auth,
                          session,
                        ),
                ),
              ),
      ),
    );
  }

  Widget _buildItem(
    SubmissionItem item,
    AuthProvider auth,
    AuthSession session,
  ) {
    final state = _sending.contains(item.id)
        ? SubmissionState.sending
        : item.state;
    final photoKey = (item.id, item.serverId, _photoRevision);
    return Card(
      key: ValueKey(item.id),
      clipBehavior: Clip.antiAlias,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          InkWell(
            onTap: () => _openDetail(item),
            child: Padding(
              padding: const EdgeInsets.all(12),
              child: Row(
                children: [
                  SizedBox.square(
                    dimension: 72,
                    child: SubmissionPhoto(
                      key: ValueKey(photoKey),
                      thumbnail: true,
                      saved: _photoCache.saved(photoKey),
                      load: () => _photoCache.load(
                        photoKey,
                        () => widget.repository.photo(session, item),
                      ),
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          item.name,
                          style: Theme.of(context).textTheme.titleMedium,
                        ),
                        if (item.speciesChanged)
                          Text('AI dự đoán · ${item.predictedSpeciesName}'),
                        Text(formatSubmissionTime(item.capturedAt)),
                        const SizedBox(height: 6),
                        SubmissionStatusBadge(state: state),
                      ],
                    ),
                  ),
                  const Icon(Icons.chevron_right),
                ],
              ),
            ),
          ),
          if (state == SubmissionState.sending) const LinearProgressIndicator(),
          if (state != SubmissionState.sending && item.note != null)
            Padding(
              padding: const EdgeInsets.fromLTRB(12, 0, 12, 8),
              child: Text(item.note!),
            ),
          if (state.canRetry)
            Align(
              alignment: Alignment.centerRight,
              child: TextButton(
                onPressed: () => _send(item.id, auth),
                child: const Text('Gửi lại'),
              ),
            ),
        ],
      ),
    );
  }
}
