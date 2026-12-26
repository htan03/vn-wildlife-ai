import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../app/theme/app_theme.dart';
import '../auth/auth_provider.dart';
import '../submissions/submission_api.dart';
import '../submissions/submission_detail_screen.dart';
import '../submissions/submission_repository.dart';
import '../submissions/submission_widgets.dart';
import '../wiki/wiki_article.dart';
import '../wiki/wiki_detail_screen.dart';
import '../wiki/wiki_repository.dart';
import 'diary_repository.dart';

class DiaryDetailScreen extends StatefulWidget {
  const DiaryDetailScreen({
    super.key,
    required this.owner,
    required this.entry,
    required this.repository,
    required this.wiki,
    required this.submissions,
  });

  final String owner;
  final DiaryEntry entry;
  final DiaryRepository repository;
  final WikiRepository wiki;
  final SubmissionRepository submissions;

  @override
  State<DiaryDetailScreen> createState() => _DiaryDetailScreenState();
}

class _DiaryDetailScreenState extends State<DiaryDetailScreen> {
  late DiaryEntry _entry = widget.entry;
  WikiArticle? _article;
  bool _loading = true;
  bool _unavailable = false;
  bool _openingSubmission = false;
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
    if (session == null || session.userId != widget.owner) return;
    if (!session.expiresAt.isAfter(DateTime.now())) {
      setState(() {
        _loading = false;
        _notice = session.refreshToken == null
            ? 'Phiên đã hết hạn. Đăng nhập lại để cập nhật ghi nhận.'
            : 'Chưa làm mới được phiên. Kiểm tra kết nối để cập nhật ghi nhận.';
      });
      return;
    }
    var entry = _entry;
    String? notice;
    try {
      entry = await widget.repository.detail(session, entry.id);
    } on DiaryRequestException catch (error) {
      if (error.needsSignIn) {
        auth.requireSignIn(session.accessToken);
        return;
      }
      if (error.status == 404 || error.accessDenied) {
        if (mounted) {
          setState(() {
            _unavailable = true;
            _notice = error.accessDenied
                ? error.message
                : 'Không tìm thấy mục Nhật ký.';
          });
        }
        return;
      }
      notice = 'Chưa cập nhật được ghi nhận.';
    } catch (_) {
      notice = 'Chưa cập nhật được ghi nhận.';
    }
    if (!mounted || auth.session?.userId != widget.owner) return;
    setState(() {
      _entry = entry;
      _notice = notice;
    });
    WikiArticle? article;
    try {
      article = await widget.wiki.openForSubmission(entry.speciesId);
    } catch (_) {
      // Thông tin Wiki chưa tải được không cản việc đọc quan sát của chính mình.
    }
    if (!mounted || auth.session?.userId != widget.owner) return;
    setState(() {
      _article = article;
      _loading = false;
    });
  }

  Future<void> _openSubmission() async {
    final auth = context.read<AuthProvider>();
    final session = await auth.ensureFreshSession();
    if (!mounted) return;
    if (_openingSubmission ||
        session == null ||
        session.userId != widget.owner) {
      return;
    }
    setState(() => _openingSubmission = true);
    try {
      final submission = await widget.submissions.openByServerId(
        session,
        _entry.submissionId,
      );
      if (!mounted || auth.session?.userId != widget.owner) return;
      await Navigator.of(context).push<void>(
        MaterialPageRoute(
          builder: (_) => SubmissionDetailScreen(
            owner: widget.owner,
            item: submission,
            repository: widget.submissions,
            wiki: widget.wiki,
          ),
        ),
      );
    } on SubmissionApiException catch (error) {
      if (error.status == 401) {
        auth.requireSignIn(session.accessToken);
      } else if (mounted) {
        _showNotice(
          error.status == 403
              ? 'Máy chủ từ chối quyền truy cập đóng góp gốc.'
              : 'Chưa mở được đóng góp gốc.',
        );
      }
    } catch (_) {
      if (mounted) _showNotice('Chưa mở được đóng góp gốc.');
    } finally {
      if (mounted) setState(() => _openingSubmission = false);
    }
  }

  void _showNotice(String message) {
    ScaffoldMessenger.of(context)
        .showSnackBar(SnackBar(content: Text(message)));
  }

  void _openWiki() {
    Navigator.of(context).push<void>(
      MaterialPageRoute(
        builder: (_) => WikiDetailScreen(
          repository: widget.wiki,
          speciesId: _entry.speciesId,
          articleRequest: Future.value(_article),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final session = context.watch<AuthProvider>().session;
    if (session == null || session.userId != widget.owner) {
      return const SizedBox.shrink();
    }
    final theme = Theme.of(context);
    final summary = _article?.text('summary') ?? '';
    return Scaffold(
      backgroundColor: AppColors.paper,
      appBar: AppBar(
        title: const Text('Ghi nhận'),
        backgroundColor: AppColors.paper,
      ),
      body: _unavailable
          ? Center(child: Text(_notice ?? 'Không tìm thấy mục Nhật ký.'))
          : SafeArea(
              top: false,
              child: Center(
                child: ConstrainedBox(
                  constraints: const BoxConstraints(maxWidth: 620),
                  child: ListView(
                    padding: const EdgeInsets.fromLTRB(18, 8, 18, 24),
                    children: [
                      Text(
                        'Loài đã xác nhận',
                        style: theme.textTheme.labelLarge?.copyWith(
                          color: AppColors.leaf,
                        ),
                      ),
                      const SizedBox(height: 4),
                      Text(
                        _entry.speciesName,
                        style: theme.textTheme.headlineSmall,
                      ),
                      const SizedBox(height: 6),
                      Text(
                        'Quan sát lúc ${formatSubmissionTime(_entry.capturedAt)}',
                        style: theme.textTheme.bodyMedium,
                      ),
                      const SizedBox(height: 14),
                      SizedBox(
                        height: (MediaQuery.sizeOf(context).height * .44).clamp(
                          220.0,
                          440.0,
                        ),
                        child: SubmissionPhoto(
                          key: ValueKey(_entry.submissionId),
                          load: () => widget.repository.photo(session, _entry),
                          semanticLabel: 'Ảnh quan sát ${_entry.speciesName}',
                        ),
                      ),
                      const SizedBox(height: 20),
                      if (_notice != null) Text(_notice!),
                      if (_loading)
                        const LinearProgressIndicator()
                      else ...[
                        Text(
                          'Bảo tồn · ${_article?.conservationLabel ?? 'Chưa có thông tin'}',
                          style: theme.textTheme.titleSmall,
                        ),
                        if (summary.isNotEmpty)
                          Padding(
                            padding: const EdgeInsets.only(top: 8),
                            child: Text(summary),
                          ),
                      ],
                      const SizedBox(height: 12),
                      Wrap(
                        spacing: 10,
                        runSpacing: 6,
                        children: [
                          if (_article != null)
                            OutlinedButton.icon(
                              onPressed: _openWiki,
                              icon: const Icon(Icons.menu_book_outlined),
                              label: const Text('Xem Wiki'),
                            ),
                          const SizedBox(
                            width: double.infinity,
                            child: Divider(height: 24),
                          ),
                          TextButton.icon(
                            onPressed: _openingSubmission
                                ? null
                                : _openSubmission,
                            icon: const Icon(Icons.outbox_outlined),
                            label: Text(
                              _openingSubmission
                                  ? 'Đang mở…'
                                  : 'Xem đóng góp gốc',
                            ),
                          ),
                        ],
                      ),
                    ],
                  ),
                ),
              ),
            ),
    );
  }
}
