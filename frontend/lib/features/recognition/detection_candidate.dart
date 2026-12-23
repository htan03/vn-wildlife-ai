class Candidate {
  const Candidate({
    required this.classId,
    required this.confidence,
    required this.centerX,
    required this.centerY,
    required this.width,
    required this.height,
  });
  final int classId;
  final double confidence;

  // Tọa độ trong ảnh letterbox 640 × 640
  final double centerX;
  final double centerY;
  final double width;
  final double height;

  double get left => centerX - width / 2;
  double get top => centerY - height / 2;
  double get right => centerX + width / 2;
  double get bottom => centerY + height / 2;

  double get area => width * height;
}
