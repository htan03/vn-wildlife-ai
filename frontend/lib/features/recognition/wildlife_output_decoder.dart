import '../recognition/detection_candidate.dart';

class OutputDecoder {
  static const int classCount = 15;
  static const int candidateCount = 8400;
  static const double confidenceThreshold = 0.70;

  // Mảng 1 chiều
  // 8400 phần tử đầu tiên lưu Cx
  // Tiếp theo lưu 8400 Cy, width, height,...
  double _valueAt(List<dynamic> data, int channel, int boxIndex) {
    final index = channel * candidateCount + boxIndex;
    final value = (data[index] as num).toDouble();
    // chặn NaN, vô cực
    if (!value.isFinite) {
      throw const FormatException('Đầu ra chứa giá trị không hữu hạn');
    }
    return value;
  }

  List<DetectionCandidate> decode(List<dynamic> output) {
    final expectedLenght = (4 + classCount) * candidateCount;
    if (output.length != expectedLenght) {
      throw const FormatException('Độ dài output không đạt mong đợi');
    }
    final candidates = <DetectionCandidate>[];

    for (var boxIndex = 0; boxIndex < candidateCount; boxIndex++) {
      var bestClassId = 0;
      var bestConfidence = 0.0;

      for (var classId = 0; classId < classCount; classId++) {
        final score = _valueAt(output, 4 + classId, boxIndex);

        // tìm giá trị max ở mỗi lần, gán lại max
        if (score > bestConfidence) {
          bestConfidence = score;
          bestClassId = classId;
        }
      }
      // lọc ngưỡng 0.7
      if (bestConfidence < confidenceThreshold) {
        continue;
      }

      final centerX = _valueAt(output, 0, boxIndex);
      final centerY = _valueAt(output, 1, boxIndex);
      final width = _valueAt(output, 2, boxIndex);
      final height = _valueAt(output, 3, boxIndex);

      // lọc giá trị khung không hợp lệ
      if (width <= 0 || height <= 0) {
        continue;
      }
      candidates.add(
        DetectionCandidate(
          classId: bestClassId,
          confidence: bestConfidence,
          centerX: centerX,
          centerY: centerY,
          width: width,
          height: height,
        ),
      );
    }
    return candidates;
  }
}
