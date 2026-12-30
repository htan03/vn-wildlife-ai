import 'dart:async';

import 'package:material_ui/material_ui.dart' as material show CheckboxListTile;
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../auth/auth_provider.dart';
import '../submissions/submission_repository.dart';
import '../submissions/submissions_screen.dart';
import '../wiki/wiki_article.dart';
import '../wiki/wiki_detail_screen.dart';
import '../wiki/wiki_repository.dart';
import 'detection_candidate.dart';
import 'detection_painter.dart';
import 'prepared_image.dart';
import 'recognition_labels.dart';

class RecognitionResultScreen extends StatefulWidget {
  const RecognitionResultScreen({
    super.key,
    required this.image,
    required this.detections,
    required this.labels,
    required this.owner,
    required this.capturedAt,
    required this.modelVersion,
    required this.location,
    required this.submissions,
    required this.wiki,
  });

  final PreparedImage image;
  final List<Candidate> detections;
  final List<String> labels;
  final String? owner;
  final DateTime capturedAt;
  final String modelVersion;
  final Map<String, Object?>? location;
  final SubmissionRepository submissions;
  final WikiRepository wiki;

  @override
  State<RecognitionResultScreen> createState() =>
      _RecognitionResultScreenState();
}

class _RecognitionResultScreenState extends State<RecognitionResultScreen> {
  late final Map<String, double> _confidenceBySpecies;
  final Set<String> _selectedSpeciesCodes = <String>{};
  Map<String, WikiArticle?>? _catalog;
  bool _loadingCatalog = false;
  bool _isSaving = false;

  @override
  void initState() {
    super.initState();
    _confidenceBySpecies = _groupConfidenceBySpecies(
      widget.detections,
      widget.labels,
    );
    if (_confidenceBySpecies.isNotEmpty) unawaited(_readCatalog());
  }

  Future<void> _readCatalog() async {
    setState(() => _loadingCatalog = true);
    Map<String, WikiArticle?>? catalog;
    try {
      catalog = await widget.submissions.recognitionCatalog();
      if (catalog != null && catalog.containsValue(null)) {
        final cachedWiki = await widget.wiki.cachedRecognitionArticles();
        catalog = {
          for (final entry in catalog.entries)
            entry.key: entry.value ?? cachedWiki[entry.key],
        };
      }
    } catch (_) {
      // Khi chưa có danh mục, ảnh và khung vẫn xem được.
    }
    if (!mounted) return;
    setState(() {
      _catalog = catalog;
      _selectedSpeciesCodes.removeWhere(
        (code) => catalog?.containsKey(code) != true,
      );
      _loadingCatalog = false;
    });
  }

  void _openWiki(WikiArticle article) {
    final articleRequest = widget.wiki.openFromRecognition(article);
    Navigator.of(context).push<void>(
      MaterialPageRoute(
        builder: (_) => WikiDetailScreen(
          repository: widget.wiki,
          speciesId: article.id,
          articleRequest: articleRequest,
        ),
      ),
    );
  }

  void _setSpeciesSelected(String classCode, bool isSelected) {
    setState(() {
      if (isSelected) {
        _selectedSpeciesCodes.add(classCode);
      } else {
        _selectedSpeciesCodes.remove(classCode);
      }
    });
  }

  Future<void> _onSendPressed() async {
    final owner = widget.owner;
    if (_isSaving ||
        owner == null ||
        context.read<AuthProvider>().session?.userId != owner) {
      return;
    }
    final selections = Map.fromEntries(
      _confidenceBySpecies.entries.where(
        (entry) =>
            _selectedSpeciesCodes.contains(entry.key) &&
            _catalog?.containsKey(entry.key) == true,
      ),
    );
    if (selections.isEmpty) return;
    setState(() => _isSaving = true);
    try {
      final ids = await widget.submissions.enqueue(
        owner: owner,
        image: widget.image.displayBytes,
        capturedAt: widget.capturedAt,
        modelVersion: widget.modelVersion,
        selections: selections,
        location: widget.location,
      );
      if (!mounted) return;
      Navigator.of(context).pushReplacement<void, void>(
        MaterialPageRoute(
          builder: (_) => SubmissionsScreen(
            repository: widget.submissions,
            wiki: widget.wiki,
            owner: owner,
            initialIds: ids,
          ),
        ),
      );
    } catch (_) {
      if (!mounted) return;
      setState(() => _isSaving = false);
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text('Không thể lưu đóng góp trên máy. Vui lòng thử lại.'),
        ),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Kết quả nhận diện')),
      body: SafeArea(
        top: false,
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 620),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 20),
              children: [
                SizedBox(
                  height: (MediaQuery.sizeOf(context).height * .38).clamp(
                    180.0,
                    380.0,
                  ),
                  child: Stack(
                    fit: StackFit.expand,
                    children: [
                      Image.memory(
                        widget.image.displayBytes,
                        fit: BoxFit.contain,
                        alignment: Alignment.center,
                      ),
                      IgnorePointer(
                        child: CustomPaint(
                          painter: DetectionPainter(
                            detections: widget.detections,
                            letterbox: widget.image.letterbox,
                            labels: widget.labels,
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 16),
                Text(
                  'Dự đoán AI, chưa xác nhận',
                  style: Theme.of(context).textTheme.titleMedium,
                ),
                const SizedBox(height: 8),
                if (_confidenceBySpecies.isEmpty) const Text('Không xác định. Hãy chụp lại rõ hơn và đủ sáng.'),
                if (_loadingCatalog) const LinearProgressIndicator(),
                if (_confidenceBySpecies.isNotEmpty &&
                    !_loadingCatalog &&
                    _catalog == null)
                  TextButton(
                    onPressed: _readCatalog,
                    child: const Text('Chưa có danh mục loài. Tải lại'),
                  ),
                for (final entry in _confidenceBySpecies.entries)
                  _speciesCard(entry.key, entry.value),
              ],
            ),
          ),
        ),
      ),
      bottomNavigationBar: SafeArea(
        top: false,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 8),
          child: Center(
            heightFactor: 1,
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 588),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  if (widget.location == null &&
                      _confidenceBySpecies.isNotEmpty)
                    const Padding(
                      padding: EdgeInsets.only(bottom: 8),
                      child: Text(
                        'Chưa lấy được vị trí. Bạn vẫn có thể gửi đóng góp.',
                      ),
                    ),
                  FilledButton(
                    onPressed:
                        _isSaving ||
                            widget.owner == null ||
                            _selectedSpeciesCodes.isEmpty
                        ? null
                        : _onSendPressed,
                    child: Text(_isSaving ? 'Đang lưu…' : 'Gửi đóng góp'),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _speciesCard(String classCode, double confidence) {
    final article = _catalog?[classCode];
    final eligible = _catalog?.containsKey(classCode) == true;
    return _SpeciesResultCard(
      name: article?.name ?? recognitionDisplayName(classCode),
      confidence: confidence,
      color: DetectionPainter.colorForClassId(widget.labels.indexOf(classCode)),
      article: article,
      selected: _selectedSpeciesCodes.contains(classCode),
      onSelected: eligible && !_isSaving
          ? (value) => _setSpeciesSelected(classCode, value == true)
          : null,
      onOpenWiki: article == null ? null : () => _openWiki(article),
      showUnavailable: !_loadingCatalog && _catalog != null && !eligible,
    );
  }
}

class _SpeciesResultCard extends StatelessWidget {
  const _SpeciesResultCard({
    required this.name,
    required this.confidence,
    required this.color,
    required this.article,
    required this.selected,
    required this.onSelected,
    required this.onOpenWiki,
    required this.showUnavailable,
  });

  final String name;
  final double confidence;
  final Color color;
  final WikiArticle? article;
  final bool selected;
  final ValueChanged<bool?>? onSelected;
  final VoidCallback? onOpenWiki;
  final bool showUnavailable;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final summary = article?.text('summary') ?? '';
    final conservation = article?.conservationLabel ?? 'Chưa có thông tin';
    final isThreatened = article?.isThreatened == true;
    final hazards = article?.hazardLabels ?? const <String>[];
    final advice = article?.text('safetyAdvice') ?? '';
    final dangerDescription = article?.text('dangerDescription') ?? '';
    final dangerStatus = article?.text('dangerStatus');
    final hasDanger = dangerStatus == 'YES' || hazards.isNotEmpty;
    final warning = hasDanger
        ? 'Cảnh báo · ${hazards.isNotEmpty ? hazards.join(', ') : 'Có nguy hiểm'}'
        : dangerStatus == 'NO'
        ? 'Không ghi nhận nguy hiểm'
        : 'Chưa có thông tin an toàn';
    final warningDetail = advice.isNotEmpty ? advice : dangerDescription;

    return Card(
      margin: const EdgeInsets.only(bottom: 10),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          material.CheckboxListTile(
            value: selected,
            title: Row(
              children: [
                Icon(Icons.circle, size: 12, color: color),
                const SizedBox(width: 8),
                Expanded(child: Text(name)),
              ],
            ),
            subtitle: Text(
              'Độ tin cậy AI ${(confidence * 100).toStringAsFixed(2)}%',
            ),
            onChanged: onSelected,
          ),
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 0, 16, 8),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                DecoratedBox(
                  decoration: BoxDecoration(
                    color: hasDanger
                        ? theme.colorScheme.errorContainer
                        : theme.colorScheme.surfaceContainerHighest,
                    borderRadius: BorderRadius.circular(8),
                  ),
                  child: Padding(
                    padding: const EdgeInsets.all(8),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(warning, style: theme.textTheme.labelLarge),
                        if (warningDetail.isNotEmpty) Text(warningDetail),
                      ],
                    ),
                  ),
                ),
                Padding(
                  padding: const EdgeInsets.only(top: 6),
                  child: Text(
                    'Bảo tồn · $conservation',
                    style: theme.textTheme.labelLarge?.copyWith(
                      color: isThreatened ? theme.colorScheme.tertiary : null,
                      fontWeight: isThreatened ? FontWeight.w700 : null,
                    ),
                  ),
                ),
                if (summary.isNotEmpty)
                  Padding(
                    padding: const EdgeInsets.only(top: 8),
                    child: Text(
                      summary,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                    ),
                  ),
                if (showUnavailable)
                  const Padding(
                    padding: EdgeInsets.only(top: 8),
                    child: Text('Loài này chưa đủ điều kiện gửi đóng góp.'),
                  ),
                if (onOpenWiki != null)
                  TextButton.icon(
                    onPressed: onOpenWiki,
                    icon: const Icon(Icons.menu_book_outlined),
                    label: const Text('Xem Wiki'),
                  ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

// Gom confidience theo mã loài
Map<String, double> _groupConfidenceBySpecies(
  List<Candidate> detections,
  List<String> labels,
) {
  final confidenceBySpecies = <String, double>{};

  for (final detection in detections) {
    final classId = detection.classId;
    if (classId < 0 || classId >= labels.length) {
      continue;
    }

    final classCode = labels[classId];
    final previousConfidence = confidenceBySpecies[classCode];

    // Giữ điểm cao nhất trong các khung của cùng một loài
    if (previousConfidence == null ||
        detection.confidence > previousConfidence) {
      confidenceBySpecies[classCode] = detection.confidence;
    }
  }

  return confidenceBySpecies;
}
