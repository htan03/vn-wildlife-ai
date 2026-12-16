import 'package:material_ui/material_ui.dart';

import '../../../app/theme/app_theme.dart';
import '../home_styles.dart';

// Danh sách quan sát minh họa của Nhật ký và trang chủ.
class ObservationTiles extends StatelessWidget {
  const ObservationTiles({super.key, required this.onShowDetails});

  final void Function(String title, String detail) onShowDetails;

  // Dữ liệu minh họa
  static const _observations = [
    (
      species: 'Hạc cổ trắng',
      date: '18/11/2026',
      icon: Icons.flutter_dash,
      color: Color(0xFFDCE8DD),
    ),
    (
      species: 'Rùa núi vàng',
      date: '16/11/2026',
      icon: Icons.spa_outlined,
      color: Color(0xFFECE2CB),
    ),
  ];

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (final item in _observations)
          Padding(
            padding: const EdgeInsets.only(bottom: 8),
            child: HomeActionTile(
              title: item.species,
              subtitle: '${item.date} · Đã xác nhận',
              icon: item.icon,
              iconBackground: item.color,
              onTap: () => onShowDetails(
                item.species,
                'Ngày quan sát: ${item.date}.\n'
                'Trạng thái: Đã được quản trị viên xác nhận.',
              ),
            ),
          ),
      ],
    );
  }
}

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
