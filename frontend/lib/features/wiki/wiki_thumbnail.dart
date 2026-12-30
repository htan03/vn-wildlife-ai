import 'dart:async';
import 'dart:typed_data';

import 'package:material_ui/material_ui.dart';
import 'wiki_repository.dart';

const _thumbnailSize = 56.0;
const _thumbnailPlaceholder = SizedBox.square(
  dimension: _thumbnailSize,
  child: Center(child: Icon(Icons.menu_book_outlined)),
);

class WikiThumbnail extends StatefulWidget {
  const WikiThumbnail({
    required super.key,
    required this.repository,
    required this.path,
    required this.revision,
  });


  final WikiRepository repository;
  final String path;
  final int revision;

  @override
  State<WikiThumbnail> createState() => _WikiThumbnailState();
}

class _WikiThumbnailState extends State<WikiThumbnail> {
  bool _needsRetry = false;
  late Future<Uint8List?> _cover = _loadCover();

  Future<Uint8List?> _loadCover() async {
    _needsRetry = false;
    final bytes = await widget.repository.fetchCover(widget.path);
    _needsRetry = bytes == null;
    return bytes;
  }

  @override
  void didUpdateWidget(covariant WikiThumbnail oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.revision != widget.revision && _needsRetry) {
      _cover = _loadCover();
    }
  }

  @override
  Widget build(BuildContext context) {
    // Thu nhỏ ảnh phù hợp với từng màn hình, ceil -> làm tròn (int)
    final pixels = (_thumbnailSize * MediaQuery.devicePixelRatioOf(context))
        .ceil();
    return FutureBuilder<Uint8List?>(
      future: _cover,
      initialData: widget.repository.cachedCover(widget.path),
      builder: (context, snapshot) {
        final bytes = snapshot.data;
        if (bytes == null) return _thumbnailPlaceholder;
        return ClipRRect(
          borderRadius: BorderRadius.circular(8), // bo tròn 4 góc
          child: Image(
            image: ResizeImage(
              MemoryImage(bytes),
              width: pixels,
              height: pixels,
              policy: ResizeImagePolicy.fit,
            ),
            width: _thumbnailSize,
            height: _thumbnailSize,
            fit: BoxFit.cover,
            excludeFromSemantics: true,
            errorBuilder: (_, _, _) => _thumbnailPlaceholder,
          ),
        );
      },
    );
  }
}
