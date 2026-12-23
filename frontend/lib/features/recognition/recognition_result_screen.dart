import 'package:material_ui/material_ui.dart';

import 'detection_candidate.dart';
import 'detection_painter.dart';
import 'prepared_image.dart';

class RecognitionResultScreen extends StatelessWidget {
  const RecognitionResultScreen({
    super.key,
    required this.image,
    required this.detections,
    required this.labels,
  });

  final PreparedImage image;
  final List<Candidate> detections;
  final List<String> labels;

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Kết quả nhận diện')),
      body: SafeArea(
        child: Column(
          children: [
            Expanded(
              child: Stack(
                fit: StackFit.expand,
                children: [
                  Image.memory(
                    image.displayBytes,
                    fit: BoxFit.contain,
                    alignment: Alignment.center,
                  ),
                  IgnorePointer(
                    child: CustomPaint(
                      painter: DetectionPainter(
                        detections: detections,
                        letterbox: image.letterbox,
                        labels: labels,
                      ),
                    ),
                  ),
                ],
              ),
            ),
            Padding(
              padding: const EdgeInsets.all(16),
              child: Text(
                detections.isEmpty
                    ? 'Không xác định'
                    : 'Có ${detections.length} khung sau NMS'
              ),
            ),
          ],
        ),
      ),
    );
  }
}
