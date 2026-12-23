import 'dart:typed_data';
import 'dart:ui';

import 'detection_candidate.dart';

class LetterboxInfo {
  const LetterboxInfo({
    required this.originalWidth,
    required this.originalHeight,
    required this.resizedWidth,
    required this.resizedHeight,
    required this.padLeft,
    required this.padTop,
  });

  final int originalWidth;
  final int originalHeight;
  final int resizedWidth;
  final int resizedHeight;
  final int padLeft;
  final int padTop;

  // Dùng kích thước resize thực tế sau khi làm tròn.
  double get scaleX => resizedWidth / originalWidth;
  double get scaleY => resizedHeight / originalHeight;

  Rect toOriginalRect(Candidate candidate) {
    // sau khi trừ đi đệm, Rect có thể lớn hơn ảnh gốc hoặc âm
    // .clamp giúp giới hạn giá trị biên
    final left = ((candidate.left - padLeft) / scaleX)
        .clamp(0.0, originalWidth.toDouble())
        .toDouble();

    final top = ((candidate.top - padTop) / scaleY)
        .clamp(0.0, originalHeight.toDouble())
        .toDouble();

    final right = ((candidate.right - padLeft) / scaleX)
        .clamp(0.0, originalWidth.toDouble())
        .toDouble();

    final bottom = ((candidate.bottom - padTop) / scaleY)
        .clamp(0.0, originalHeight.toDouble())
        .toDouble();
    return Rect.fromLTRB(left, top, right, bottom);
  }
}

// Class đóng gói
class PreparedImage {
  const PreparedImage({
    required this.inputData,
    required this.displayBytes,
    required this.letterbox,
  });

  final Float32List inputData;
  final Uint8List displayBytes;
  final LetterboxInfo letterbox;
}
