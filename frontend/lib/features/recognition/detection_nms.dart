import 'dart:math' as math;

import '../recognition/detection_candidate.dart';

class DetectionNms {
  static const double iouThreshold = 0.70;
  static const int maxDetections = 300;

  double _iou(Candidate a, Candidate b) {
    //  O(0,0) ─────────────────────────────────────────────> X
    //  │
    //  │        a.left          b.left         a.right            b.right
    //  │          ▼               ▼              ▼                  ▼
    //  │          ┌──────────────────────────────┐                     ◄ a.top
    //  │          │   Box A                      │
    //  │          │               ┌──────────────┼──────────────────┐  ◄ b.top
    //  │          │               │//////////////│                  │
    //  │          │               │//// GIAO ////│                  │
    //  │          │               │//////////////│      Box B       │
    //  │          └───────────────┼──────────────┘                  │  ◄ a.bottom
    //  │                          │                                 │
    //  │                          └─────────────────────────────────┘  ◄ b.bottom
    //  ▼
    //  Y
    final intersectionLeft = math.max(a.left, b.left);
    final intersectionTop = math.max(a.top, b.top);
    final intersectionRight = math.min(a.right, b.right);
    final intersectionBottom = math.min(a.bottom, b.bottom);

    // nếu giá trị âm thì lấy 0.0, tức không giao nhau
    final intersectionWidth = math.max(
      0.0,
      intersectionRight - intersectionLeft,
    );

    final intersectionHeight = math.max(
      0.0,
      intersectionBottom - intersectionTop,
    );

    final intersectionArea = intersectionWidth * intersectionHeight;
    final unionAren = a.area + b.area - intersectionArea;

    if (unionAren < 0) return 0.0;

    return intersectionArea / unionAren;
  }

  List<Candidate> apply(List<Candidate> candidates) {
    // bản sao
    final sorted = List<Candidate>.of(candidates);
    // sắp xếp giảm dần theo confidence
    sorted.sort((a, b) => b.confidence.compareTo(a.confidence));

    final kept = <Candidate>[];

    for (final candidate in sorted) {
      var shouldSkip = false;

      for (final selected in kept) {
        // Khác lớp thì không loại nhau
        if (candidate.classId != selected.classId) {
          continue;
        }

        final overlap = _iou(candidate, selected);

        if (overlap > iouThreshold) {
          shouldSkip = true;
          break;
        }
      }

      if (shouldSkip) {
        continue;
      }

      kept.add(candidate);

      // Danh sách đã giảm dần theo confidence trên toàn ảnh
      if (kept.length >= maxDetections) {
        break;
      }
    }

    return kept;
  }
}
