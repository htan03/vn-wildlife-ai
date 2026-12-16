import 'package:material_ui/material_ui.dart';

import '../../../app/theme/app_theme.dart';
import 'package:flutter_svg/flutter_svg.dart';

class LoginHeader extends StatelessWidget {
  const LoginHeader({super.key});

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          children: [
            Container(
              padding: const EdgeInsets.all(5),
              width: 56,
              height: 56,
              decoration: BoxDecoration(
                color: AppColors.forest,
                borderRadius: BorderRadius.circular(16),
              ),
              child: SvgPicture.asset(
                'assets/icons/logo_project.svg',
                width: 36,
                height: 36,
                fit: BoxFit.contain,
              ),
            ),
            const SizedBox(width: 14),
            const Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'VN Wildlife',
                    style: TextStyle(
                      color: AppColors.forest,
                      fontSize: 24,
                      fontWeight: FontWeight.w700,
                      letterSpacing: -0.6,
                    ),
                  ),
                  SizedBox(height: 3),
                  Text(
                    'Nhật ký sinh thái',
                    style: TextStyle(color: AppColors.muted, fontSize: 14),
                  ),
                ],
              ),
            ),
          ],
        ),
        const SizedBox(height: 48),
        const Text(
          'Chào mừng\nbạn trở lại.',
          style: TextStyle(
            color: AppColors.ink,
            fontSize: 36,
            height: 1.15,
            fontWeight: FontWeight.w700,
            letterSpacing: -1,
          ),
        ),
        const SizedBox(height: 14),
        const Text(
          'Tiếp tục lưu lại những lần gặp gỡ thiên nhiên.',
          style: TextStyle(color: AppColors.muted, fontSize: 16, height: 1.5),
        ),
      ],
    );
  }
}
