import 'dart:typed_data';

import 'package:material_ui/material_ui.dart';

import 'submission_repository.dart';

String formatSubmissionTime(DateTime time) {
  final local = time.toLocal();
  String twoDigits(int value) => value.toString().padLeft(2, '0');
  return '${twoDigits(local.day)}/${twoDigits(local.month)}/${local.year} '
      '${twoDigits(local.hour)}:${twoDigits(local.minute)}';
}

class SubmissionStatusBadge extends StatelessWidget {
  const SubmissionStatusBadge({super.key, required this.state});

  final SubmissionState state;

  @override
  Widget build(BuildContext context) {
    final colors = Theme.of(context).colorScheme;
    final attention = switch (state) {
      SubmissionState.failed ||
      SubmissionState.unconfirmed ||
      SubmissionState.rejected ||
      SubmissionState.signInRequired => true,
      _ => false,
    };
    return DecoratedBox(
      decoration: BoxDecoration(
        color: attention ? colors.errorContainer : colors.secondaryContainer,
        borderRadius: BorderRadius.circular(8),
      ),
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
        child: Text(
          state.label,
          style: TextStyle(
            color: attention
                ? colors.onErrorContainer
                : colors.onSecondaryContainer,
          ),
        ),
      ),
    );
  }
}

class SubmissionPhoto extends StatefulWidget {
  const SubmissionPhoto({
    super.key,
    required this.load,
    this.thumbnail = false,
    this.displayWidth = 72,
    this.semanticLabel = 'Ảnh đóng góp',
  });

  final Future<Uint8List?> Function() load;
  final bool thumbnail;
  final double displayWidth;
  final String semanticLabel;

  @override
  State<SubmissionPhoto> createState() => _SubmissionPhotoState();
}

class _SubmissionPhotoState extends State<SubmissionPhoto> {
  late final _photo = widget.load();

  Widget _unavailable() => widget.thumbnail
      ? const Center(
          child: Icon(
            Icons.image_not_supported_outlined,
            semanticLabel: 'Không tải được ảnh',
          ),
        )
      : const Center(child: Text('Không tải được ảnh.'));

  @override
  Widget build(BuildContext context) {
    return ClipRRect(
      borderRadius: BorderRadius.circular(10),
      child: ColoredBox(
        color: Theme.of(context).colorScheme.surfaceContainerHighest,
        child: FutureBuilder<Uint8List?>(
          future: _photo,
          builder: (context, snapshot) {
            if (snapshot.connectionState == ConnectionState.waiting) {
              return widget.thumbnail
                  ? const Center(
                      child: SizedBox.square(
                        dimension: 18,
                        child: CircularProgressIndicator(strokeWidth: 2),
                      ),
                    )
                  : const Center(child: CircularProgressIndicator());
            }
            final bytes = snapshot.data;
            if (bytes == null || bytes.isEmpty) return _unavailable();
            return Image.memory(
              bytes,
              fit: widget.thumbnail ? BoxFit.cover : BoxFit.contain,
              cacheWidth: widget.thumbnail
                  ? (widget.displayWidth *
                            MediaQuery.devicePixelRatioOf(context))
                        .round()
                  : null,
              semanticLabel: widget.semanticLabel,
              errorBuilder: (_, _, _) => _unavailable(),
            );
          },
        ),
      ),
    );
  }
}
