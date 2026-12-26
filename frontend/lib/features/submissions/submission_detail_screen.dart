import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../auth/auth_provider.dart';
import '../wiki/wiki_article.dart';
import '../wiki/wiki_detail_screen.dart';
import '../wiki/wiki_repository.dart';
import 'submission_api.dart';
import 'submission_repository.dart';
import 'submission_widgets.dart';

class SubmissionDetailScreen extends StatefulWidget {
  const SubmissionDetailScreen({
    super.key,
    required this.owner,
    required this.item,
    required this.repository,
    required this.wiki,
  });

  final String owner;
  final SubmissionItem item;
  final SubmissionRepository repository;
  final WikiRepository wiki;

  @override
  State<SubmissionDetailScreen> createState() => _SubmissionDetailScreenState();
}

class _SubmissionDetailScreenState extends State<SubmissionDetailScreen> {
  late SubmissionItem _item = widget.item;
  WikiArticle? _predicted;
  WikiArticle? _confirmed;
  String? _notice;
  bool _loading = false;
  int _photoRevision = 0;

  @override
  void initState() {
    super.initState();
    unawaited(_load());
  }

  Future<void> _load({bool reloadPhoto = false}) async {
    final auth = context.read<AuthProvider>();
    final session = await auth.ensureFreshSession();
    if (!mounted) return;
    if (_loading || session == null || session.userId != widget.owner) return;
    setState(() {
      _loading = true;
      _notice = null;
      if (reloadPhoto) _photoRevision++;
    });
    var latest = _item;
    String? notice;
    try {
      latest = await widget.repository.detail(session, latest);
    } on SubmissionApiException catch (error) {
      if (error.needsSignIn) {
        auth.requireSignIn(
          session.accessToken,
          accessDenied: error.status == 403,
        );
        return;
      }
      notice = 'Chưa cập nhật được đóng góp. Đang hiển thị dữ liệu đã lưu.';
    } catch (_) {
      notice = 'Chưa cập nhật được đóng góp. Đang hiển thị dữ liệu đã lưu.';
    }
    if (!mounted || auth.session?.userId != widget.owner) return;
    setState(() {
      if (_item.confirmedSpeciesId != latest.confirmedSpeciesId) {
        _confirmed = null;
      }
      _item = latest;
      _notice = notice;
    });

    final predictedId = latest.predictedSpeciesId;
    final confirmedId = latest.confirmedSpeciesId;
    final articles = await Future.wait([
      _readSpecies(predictedId, latest.modelClassCode),
      if (confirmedId != null && confirmedId != predictedId)
        _readSpecies(confirmedId, null),
    ]);
    if (!mounted || auth.session?.userId != widget.owner) return;
    setState(() {
      _predicted = articles.first;
      _confirmed = confirmedId == null ? null : articles.last;
      _loading = false;
    });
  }

  Future<WikiArticle?> _readSpecies(String? id, String? code) async {
    try {
      if (id != null) return await widget.wiki.openForSubmission(id);
      if (code == null) return null;
      final catalog = await widget.repository.recognitionCatalog();
      final summary = catalog?[code];
      return summary == null
          ? null
          : await widget.wiki.openFromRecognition(summary);
    } catch (_) {
      // Loài thiếu Wiki vẫn được hiển thị theo tên và trạng thái của đóng góp.
      return null;
    }
  }

  void _openWiki(WikiArticle article) {
    Navigator.of(context).push<void>(
      MaterialPageRoute(
        builder: (_) => WikiDetailScreen(
          repository: widget.wiki,
          speciesId: article.id,
          articleRequest: Future.value(article),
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
    final item = _item;
    final confirmedName = item.confirmedSpeciesName;
    final confidence = item.confidence;
    final submittedAt = item.submittedAt;
    final rejectionReason = item.rejectionReason?.trim() ?? '';
    return Scaffold(
      appBar: AppBar(
        title: const Text('Chi tiết đóng góp'),
        actions: [
          IconButton(
            tooltip: 'Làm mới',
            icon: const Icon(Icons.refresh),
            onPressed: _loading ? null : () => _load(reloadPhoto: true),
          ),
        ],
      ),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.all(16),
          children: [
            SizedBox(
              height: 4,
              child: _loading ? const LinearProgressIndicator() : null,
            ),
            AspectRatio(
              aspectRatio: 4 / 3,
              child: SubmissionPhoto(
                key: ValueKey((item.id, item.serverId, _photoRevision)),
                load: () => widget.repository.photo(session, item),
              ),
            ),
            const SizedBox(height: 16),
            Align(
              alignment: Alignment.centerLeft,
              child: SubmissionStatusBadge(state: item.state),
            ),
            const SizedBox(height: 8),
            Text('Thời điểm chụp · ${formatSubmissionTime(item.capturedAt)}'),
            if (submittedAt != null)
              Text('Thời điểm gửi · ${formatSubmissionTime(submittedAt)}'),
            if (item.note != null) Text(item.note!),
            if (item.state == SubmissionState.rejected) ...[
              const SizedBox(height: 12),
              Text(
                'Lý do từ chối',
                style: Theme.of(context).textTheme.titleSmall,
              ),
              Text(
                rejectionReason.isEmpty
                    ? 'Máy chủ chưa trả lý do.'
                    : rejectionReason,
              ),
            ],
            if (_notice != null) Text(_notice!),
            const SizedBox(height: 16),
            if (confirmedName == null || item.speciesChanged)
              _speciesCard(
                'AI dự đoán',
                item.predictedSpeciesName,
                _predicted,
                confidence: confidence,
              ),
            if (confirmedName != null)
              _speciesCard(
                'Admin xác nhận',
                confirmedName,
                _confirmed ?? (item.speciesChanged ? null : _predicted),
                confidence: item.speciesChanged ? null : confidence,
              ),
          ],
        ),
      ),
    );
  }

  Widget _speciesCard(
    String title,
    String name,
    WikiArticle? article, {
    double? confidence,
  }) {
    final theme = Theme.of(context);
    final hazard = article?.hazardLabels.join(', ') ?? '';
    final advice = article?.text('safetyAdvice') ?? '';
    final summary = article?.text('summary') ?? '';
    final conservation = article?.conservationLabel ?? 'Chưa có thông tin';
    final source = article?.text('conservationSource') ?? '';
    final isThreatened = article?.isThreatened == true;
    return Card(
      margin: const EdgeInsets.only(bottom: 12),
      child: Padding(
        padding: const EdgeInsets.all(14),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(title, style: theme.textTheme.labelLarge),
            Text(name, style: theme.textTheme.titleMedium),
            if (confidence != null)
              Text('Độ tin cậy AI ${(confidence * 100).toStringAsFixed(2)}%'),
            const SizedBox(height: 8),
            Text(
              'Bảo tồn · $conservation',
              style: theme.textTheme.labelLarge?.copyWith(
                color: isThreatened ? theme.colorScheme.tertiary : null,
                fontWeight: isThreatened ? FontWeight.w700 : null,
              ),
            ),
            if (source.isNotEmpty) Text('Nguồn bảo tồn · $source'),
            if (hazard.isNotEmpty) Text('Cảnh báo · $hazard'),
            if (advice.isNotEmpty) Text(advice),
            if (summary.isNotEmpty)
              Text(summary, maxLines: 3, overflow: TextOverflow.ellipsis),
            if (article != null)
              Align(
                alignment: Alignment.centerLeft,
                child: TextButton.icon(
                  onPressed: () => _openWiki(article),
                  icon: const Icon(Icons.menu_book_outlined),
                  label: const Text('Xem Wiki'),
                ),
              ),
          ],
        ),
      ),
    );
  }
}
