import 'dart:typed_data';

import 'package:material_ui/material_ui.dart';
import 'package:flutter_widget_from_html_core/flutter_widget_from_html_core.dart';

import 'wiki_repository.dart';

class WikiDetailScreen extends StatelessWidget {
  const WikiDetailScreen({
    super.key,
    required this.repository,
    required this.speciesId,
  });
  final WikiRepository repository;
  final String speciesId;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(title: const Text('Chi tiết loài')),
      body: ListenableBuilder(
        listenable: repository,
        builder: (context, _) {
          // Tra lại theo ID khi danh mục thay đổi, kể cả lúc admin vừa ẩn bài đang mở
          final item = repository.byId(speciesId);
          if (item == null) {
            return const Center(child: Text('Loài này không còn trong Wiki.'));
          }
          final description = item.text('descriptionHtml');
          final hazards = item
              .items('hazardTags')
              .map(
                (tag) =>
                    const {
                      'VENOM': 'Có độc',
                      'BITE': 'Cắn',
                      'SCRATCH': 'Cào',
                      'DEFENSIVE_ATTACK': 'Tấn công tự vệ',
                    }[tag] ?? tag,
              )
              .join(', ');
          final sections = {
            'Tên gọi khác': item.items('localNames').join(', '),
            'Đặc điểm nhận dạng': item.text('identificationFeatures'),
            'Sinh cảnh': item.text('habitat'),
            'Phân bố': item.text('distributionText'),
            'Tình trạng bảo tồn': item.text('conservationStatus') == 'UNKNOWN'
                ? 'Chưa có thông tin'
                : item.text('conservationStatus'),
            'Nguồn bảo tồn': item.text('conservationSource'),
            'Mức độ nguy hiểm':
                const {
                  'YES': 'Có nguy hiểm',
                  'NO': 'Không ghi nhận nguy hiểm',
                  'UNKNOWN': 'Chưa xác định',
                }[item.text('dangerStatus')] ??
                '',
            'Nguy cơ': hazards,
            'Mô tả nguy cơ': item.text('dangerDescription'),
            'Khuyến cáo an toàn': item.text('safetyAdvice'),
            'Nguồn tham khảo': item.items('referenceSources').join('\n'),
          };
          final cover = item.text('coverImageUrl');
          return Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 620),
              child: ListView(
                padding: const EdgeInsets.all(20),
                children: [
                  Text(item.name, style: theme.textTheme.headlineMedium),
                  Text(
                    [
                      item.group,
                      if (item.text('scientificName').isNotEmpty)
                        item.text('scientificName'),
                    ].join(' · '),
                  ),
                  if (cover.isNotEmpty)
                    _WikiCover(
                      key: ValueKey((cover, repository.revision)),
                      path: cover,
                      repository: repository,
                    ),
                  if (!item.hasDetails)
                    const Padding(
                      padding: EdgeInsets.only(top: 12),
                      child: Text('Phần chi tiết chưa được tải về.'),
                    ),
                  if (item.text('summary').isNotEmpty)
                    Padding(
                      padding: const EdgeInsets.only(top: 16),
                      child: Text(item.text('summary')),
                    ),
                  if (description.isNotEmpty)
                    Padding(
                      padding: const EdgeInsets.only(top: 12),
                        // MaterialUiCompatibilityBridge: bọc HtmlWiget vì flutter đang thay đổi thư viện
                        // ignore: deprecated_member_use
                      child: MaterialUiCompatibilityBridge(
                        child: HtmlWidget(description),
                      ),
                    ),
                    // Collection for
                    // bắt đầu vòng lặp
                  for (final entry in sections.entries.where(
                    (entry) => entry.value.isNotEmpty,
                  )) ...[ // ... toán tử trải phẳng
                    const SizedBox(height: 16),
                    Text(entry.key, style: theme.textTheme.titleMedium),
                    SelectableText(entry.value),
                  ], // kết thúc vòng lặp
                ],
              ),
            ),
          );
        },
      ),
    );
  }
}

class _WikiCover extends StatefulWidget {
  const _WikiCover({super.key, required this.path, required this.repository});
  final String path;
  final WikiRepository repository;
  @override
  State<_WikiCover> createState() => _WikiCoverState();
}

class _WikiCoverState extends State<_WikiCover> {
  // Cache Wiki trên đĩa chỉ chứa nội dung chữ và URL ảnh
  late final _image = widget.repository.fetchCover(widget.path);
  @override
  Widget build(BuildContext context){
    return FutureBuilder<Uint8List?>(
    future: _image,
    builder: (context, snapshot) {
      final bytes = snapshot.data;
      if (bytes == null) return const SizedBox.shrink();
      return Padding(
        padding: const EdgeInsets.only(top: 16),
        child: ClipRRect(
          borderRadius: BorderRadius.circular(12),
          child: Image.memory(
            bytes,
            height: 210,
            fit: BoxFit.cover,
            semanticLabel: 'Ảnh bìa loài',
            errorBuilder: (_, _, _) => const SizedBox.shrink(),
          ),
        ),
      );
    },
  );
  }
}
