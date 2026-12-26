import 'dart:typed_data';

import 'package:material_ui/material_ui.dart';
import 'package:flutter_widget_from_html_core/flutter_widget_from_html_core.dart';

import 'wiki_article.dart';
import 'wiki_repository.dart';

class WikiDetailScreen extends StatelessWidget {
  const WikiDetailScreen({
    super.key,
    required this.repository,
    required this.speciesId,
    this.articleRequest,
  });
  final WikiRepository repository;
  final String speciesId;
  final Future<WikiArticle?>? articleRequest;

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Chi tiết loài')),
      body: articleRequest == null
          ? ListenableBuilder(
              listenable: repository,
              builder: (context, _) =>
                  _articleBody(context, repository.byId(speciesId)),
            )
          : FutureBuilder<WikiArticle?>(
              future: articleRequest,
              builder: (context, snapshot) {
                if (snapshot.connectionState == ConnectionState.waiting) {
                  return const Center(child: CircularProgressIndicator());
                }
                if (snapshot.hasError) {
                  return const Center(child: Text('Chưa tải được bài Wiki.'));
                }
                return _articleBody(context, snapshot.data);
              },
            ),
    );
  }

  Widget _articleBody(BuildContext context, WikiArticle? item) {
    if (item == null) {
      return const Center(child: Text('Loài này không còn trong Wiki.'));
    }
    final theme = Theme.of(context);
    final description = item.text('descriptionHtml');
    final sections = {
      'Tên gọi khác': item.items('localNames').join(', '),
      'Đặc điểm nhận dạng': item.text('identificationFeatures'),
      'Sinh cảnh': item.text('habitat'),
      'Phân bố': item.text('distributionText'),
      'Tình trạng bảo tồn': item.conservationLabel,
      'Nguồn bảo tồn': item.text('conservationSource'),
      'Mức độ nguy hiểm': item.dangerLabel,
      'Nguy cơ': item.hazardLabels.join(', '),
      'Mô tả nguy cơ': item.text('dangerDescription'),
      'Khuyến cáo an toàn': item.text('safetyAdvice'),
      'Nguồn tham khảo': item.items('referenceSources').join('\n'),
    };
    final cover = item.text('coverImageUrl');
    return SafeArea(
      top: false,
      child: Center(
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 620),
          child: ListView(
            padding: const EdgeInsets.all(20),
            children: [
              Text(
                item.group,
                style: theme.textTheme.labelLarge?.copyWith(
                  color: theme.colorScheme.primary,
                ),
              ),
              const SizedBox(height: 4),
              Text(item.name, style: theme.textTheme.headlineMedium),
              if (item.text('scientificName').isNotEmpty)
                Text(
                  item.text('scientificName'),
                  style: theme.textTheme.bodyLarge?.copyWith(
                    fontStyle: FontStyle.italic,
                  ),
                ),
              if (cover.isNotEmpty)
                _WikiCover(
                  key: ValueKey((cover, repository.revision)),
                  path: cover,
                  repository: repository,
                ),
              if (item.text('summary').isNotEmpty)
                Padding(
                  padding: const EdgeInsets.only(top: 16),
                  child: Text(
                    item.text('summary'),
                    style: theme.textTheme.bodyLarge?.copyWith(height: 1.5),
                  ),
                ),
              if (!item.hasDetails)
                const Padding(
                  padding: EdgeInsets.only(top: 12),
                  child: Text('Phần chi tiết chưa được tải về.'),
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
              )) ...[
                if (const {
                  'Tên gọi khác',
                  'Tình trạng bảo tồn',
                  'Mức độ nguy hiểm',
                  'Nguồn tham khảo',
                }.contains(entry.key)) ...[
                  const SizedBox(height: 24),
                  Text(
                    const {
                      'Tên gọi khác': 'Nhận dạng và sinh cảnh',
                      'Tình trạng bảo tồn': 'Bảo tồn',
                      'Mức độ nguy hiểm': 'An toàn khi quan sát',
                      'Nguồn tham khảo': 'Tài liệu tham khảo',
                    }[entry.key]!,
                    style: theme.textTheme.titleLarge,
                  ),
                ],
                // ... toán tử trải phẳng
                const SizedBox(height: 20),
                const Divider(height: 1),
                const SizedBox(height: 12),
                Text(
                  entry.key,
                  style: theme.textTheme.titleSmall?.copyWith(
                    color: theme.colorScheme.primary,
                  ),
                ),
                const SizedBox(height: 4),
                SelectableText(
                  entry.value,
                  style: theme.textTheme.bodyMedium?.copyWith(height: 1.5),
                ),
              ], // kết thúc vòng lặp
            ],
          ),
        ),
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
  Widget build(BuildContext context) {
    final color = Theme.of(context).colorScheme.surfaceContainerHighest;
    const unavailable = Center(
      child: Icon(
        Icons.image_not_supported_outlined,
        semanticLabel: 'Không tải được ảnh bìa',
      ),
    );
    return Padding(
      padding: const EdgeInsets.only(top: 16),
      child: ClipRRect(
        borderRadius: BorderRadius.circular(12),
        child: ColoredBox(
          color: color,
          child: AspectRatio(
            aspectRatio: 4 / 3,
            child: LayoutBuilder(
              builder: (context, constraints) {
                final pixelRatio = MediaQuery.devicePixelRatioOf(context);
                return FutureBuilder<Uint8List?>(
                  future: _image,
                  builder: (context, snapshot) {
                    if (snapshot.connectionState == ConnectionState.waiting) {
                      return const Center(
                        child: Icon(
                          Icons.image_outlined,
                          semanticLabel: 'Đang tải ảnh bìa',
                        ),
                      );
                    }
                    final bytes = snapshot.data;
                    if (bytes == null || bytes.isEmpty) return unavailable;
                    // Giữ vùng ảnh cố định và chỉ giải mã tới kích thước hiển thị.
                    return Image(
                      image: ResizeImage(
                        MemoryImage(bytes),
                        width: (constraints.maxWidth * pixelRatio).ceil(),
                        height: (constraints.maxHeight * pixelRatio).ceil(),
                        policy: ResizeImagePolicy.fit,
                      ),
                      fit: BoxFit.contain,
                      semanticLabel: 'Ảnh bìa loài',
                      errorBuilder: (_, _, _) => unavailable,
                    );
                  },
                );
              },
            ),
          ),
        ),
      ),
    );
  }
}
