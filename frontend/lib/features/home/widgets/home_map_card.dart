import 'package:material_ui/material_ui.dart';

import '../../../app/theme/app_theme.dart';

// Thẻ bản đồ minh họa
class HomeMapCard extends StatelessWidget {
  const HomeMapCard({super.key, required this.onTap});

  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Material(
      color: AppColors.forest,
      borderRadius: BorderRadius.circular(18),
      clipBehavior: Clip.antiAlias,
      child: InkWell(
        onTap: onTap,
        child: Stack(
          children: [
            const Positioned.fill(
              child: IgnorePointer(
                child: CustomPaint(painter: _ContourPainter()),
              ),
            ),
            Padding(
              padding: const EdgeInsets.all(22),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  const Icon(Icons.map_outlined, color: Color(0xFFC6DCAD)),
                  const SizedBox(height: 24),
                  const Text(
                    'Bản đồ thực địa',
                    style: TextStyle(
                      color: Colors.white,
                      fontSize: 26,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  const SizedBox(height: 6),
                  const Text(
                    'Khám phá các khu vực đã ghi nhận động vật.',
                    style: TextStyle(
                      color: Color(0xFFE0EBDF),
                      fontSize: 15,
                      height: 1.4,
                    ),
                  ),
                  const SizedBox(height: 18),
                  Container(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 16,
                      vertical: 10,
                    ),
                    decoration: BoxDecoration(
                      color: AppColors.paper,
                      borderRadius: BorderRadius.circular(9),
                    ),
                    child: const Text(
                      'Mở bản đồ',
                      style: TextStyle(
                        color: AppColors.forest,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

// Đường đồng mức trang trí ở góc thẻ, không cần tải ảnh hoặc bản đồ.
class _ContourPainter extends CustomPainter {
  const _ContourPainter();

  @override
  void paint(Canvas canvas, Size size) {
    final pen = Paint()
      ..color = const Color(0xFF416654)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.2;

    canvas.save();
    canvas.translate(size.width * 0.94, size.height * 0.06);
    canvas.rotate(-0.45);
    for (int i = 0; i < 7; i++) {
      final r = 19.0 + i * 13;
      final path = Path()
        ..moveTo(-r, 0)
        ..cubicTo(-r * 1.15, -r, r * 0.5, -r * 0.85, r, -r * 0.2)
        ..cubicTo(r * 1.4, r * 0.55, r * 0.3, r, -r * 0.25, r * 0.7)
        ..cubicTo(-r * 0.8, r * 0.5, -r, r * 0.3, -r, 0)
        ..close();
      canvas.drawPath(path, pen);
    }
    canvas.restore();
  }

  @override
  bool shouldRepaint(_ContourPainter oldDelegate) => false;
}
