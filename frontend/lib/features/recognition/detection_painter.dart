import 'dart:math' as math;

import 'package:material_ui/material_ui.dart';

import 'detection_candidate.dart';
import 'prepared_image.dart';

import 'recognition_labels.dart';

class DetectionPainter extends CustomPainter {
  DetectionPainter({
    required this.detections,
    required this.letterbox,
    required this.labels,
  });
  final List<Candidate> detections;
  final LetterboxInfo letterbox;
  final List<String> labels;

  static const _colors = <Color>[
    Colors.green,
    Colors.orange,
    Colors.cyan,
    Colors.pink,
    Colors.yellow,
    Colors.deepPurpleAccent,
    Colors.lightBlue,
    Colors.deepOrange,
    Colors.indigoAccent,
    Colors.lime,
    Colors.teal,
    Colors.amber,
    Colors.redAccent,
    Colors.purple,
    Colors.brown,
  ];

  static Color colorForClassId(int classId) =>
      _colors[classId % _colors.length];

  @override
  void paint(Canvas canvas, Size size) {
    // TODO: implement paint
    if (size.width <= 0 || size.height <= 0) return;
    final imageWidth = letterbox.originalWidth.toDouble();
    final imageHeight = letterbox.originalHeight.toDouble();

    final displayScale = math.min(
      size.width / imageWidth,
      size.height / imageHeight,
    );

    final displayWidth = imageWidth * displayScale;
    final displayHeight = imageHeight * displayScale;
    // tính khoảng cách phần đệm khi căn giữa
    final offsetX = (size.width - displayWidth) / 2;
    final offsetY = (size.height - displayHeight) / 2;

    for (final detection in detections) {
      final originalRect = letterbox.toOriginalRect(detection);
      if (originalRect.width <= 0 || originalRect.height <= 0) {
        continue;
      }

      final screenRect = Rect.fromLTRB(
        offsetX + originalRect.left * displayScale,
        offsetY + originalRect.top * displayScale,
        offsetX + originalRect.right * displayScale,
        offsetY + originalRect.bottom * displayScale,
      );

      final color = colorForClassId(detection.classId);

      final boxPaint = Paint()
        ..color = color
        ..style = PaintingStyle.stroke
        ..strokeWidth = 2.0;

      canvas.drawRect(screenRect, boxPaint);

      final classCode =
          detection.classId >= 0 && detection.classId < labels.length
          ? labels[detection.classId]
          : 'Class ${detection.classId}';

      final className = recognitionDisplayName(classCode);

      final percentage = (detection.confidence * 100).toStringAsFixed(2);

      final textPainter = TextPainter(
        text: TextSpan(
          text: '$className $percentage%',
          style: TextStyle(
            color:
                ThemeData.estimateBrightnessForColor(color) == Brightness.dark
                ? Colors.white
                : Colors.black,
            fontSize: 14,
            fontWeight: FontWeight.bold,
          ),
        ),
        textDirection: TextDirection.ltr,
        maxLines: 1,
        ellipsis: '…',
      );

      textPainter.layout(maxWidth: math.max(1.0, size.width - 16.0));

      final labelWidth = textPainter.width + 8.0;
      final labelHeight = textPainter.height + 4.0;

      final labelLeft = screenRect.left
          .clamp(0.0, math.max(0.0, size.width - labelWidth))
          .toDouble();

      final labelTop = (screenRect.top - labelHeight)
          .clamp(0.0, math.max(0.0, size.height - labelHeight))
          .toDouble();

      final backgroundPaint = Paint()..color = color;

      canvas.drawRect(
        Rect.fromLTWH(labelLeft, labelTop, labelWidth, labelHeight),
        backgroundPaint,
      );

      textPainter.paint(canvas, Offset(labelLeft + 4.0, labelTop + 2.0));

      textPainter.dispose();
    }
  }

  @override
  bool shouldRepaint(covariant DetectionPainter oldDelegate) {
    // TODO: implement shouldRepaint
    return oldDelegate.detections != detections ||
        oldDelegate.letterbox != letterbox ||
        oldDelegate.labels != labels;
  }
}
