class DetectionCandidate {
  const DetectionCandidate({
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
}