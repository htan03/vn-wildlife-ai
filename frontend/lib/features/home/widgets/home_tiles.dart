import 'package:material_ui/material_ui.dart';

import '../../../app/theme/app_theme.dart';
import '../home_styles.dart';

// Mỗi thẻ nhận hành động từ màn hình cha để cùng kiểu trình bày có thể mở nhiều nội dung.
class HomeActionTile extends StatelessWidget {
  const HomeActionTile({
    super.key,
    required this.title,
    required this.subtitle,
    required this.icon,
    required this.onTap,
    this.iconBackground = const Color(0xFFE5EDDF),
  });

  final String title;
  final String subtitle;
  final IconData icon;
  final VoidCallback onTap;
  final Color iconBackground;

  @override
  Widget build(BuildContext context) {
    return Material(
      color: AppColors.surface,
      borderRadius: BorderRadius.circular(14),
      clipBehavior: Clip.antiAlias,
      child: ListTile(
        onTap: onTap,
        contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 4),
        leading: CircleAvatar(
          backgroundColor: iconBackground,
          child: Icon(icon, color: AppColors.forest, size: 22),
        ),
        title: Text(
          title,
          style: const TextStyle(
            color: AppColors.ink,
            fontWeight: FontWeight.w600,
          ),
        ),
        subtitle: Text(
          subtitle,
          style: const TextStyle(color: HomeStyles.muted),
        ),
        trailing: const Icon(
          Icons.chevron_right,
          color: HomeStyles.muted,
          size: 20,
        ),
      ),
    );
  }
}
