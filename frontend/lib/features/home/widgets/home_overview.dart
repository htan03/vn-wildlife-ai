import 'package:material_ui/material_ui.dart';

import '../../../app/theme/app_theme.dart';
import '../home_styles.dart';
import 'home_map_card.dart';
import 'home_tiles.dart';

// Tab Trang chủ gửi các thao tác mở chi tiết và chuyển tab về HomeScreen.
class HomeOverview extends StatelessWidget {
  const HomeOverview({
    super.key,
    required this.displayName,
    required this.onOpenMap,
    required this.onSelectTab,
    required this.recentDiary,
  });

  final String displayName;
  final VoidCallback onOpenMap;
  final ValueChanged<int> onSelectTab;
  final Widget recentDiary;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(
          displayName.isEmpty ? 'Chào bạn!' : 'Chào $displayName!',
          style: HomeStyles.heading.copyWith(fontSize: 30),
        ),
        const SizedBox(height: 6),
        const Text(
          'Hôm nay bạn quan sát được loài nào?',
          style: HomeStyles.body,
        ),
        const SizedBox(height: 22),

        HomeMapCard(onTap: onOpenMap),

        const SizedBox(height: 14),
        HomeActionTile(
          title: 'Tra cứu loài',
          subtitle: 'Tên gọi, đặc điểm và tình trạng bảo tồn',
          icon: Icons.menu_book_outlined,
          onTap: () => onSelectTab(1),
        ),

        const SizedBox(height: 24),
        Row(
          children: [
            const Expanded(
              child: Text(
                'Nhật ký gần đây',
                style: TextStyle(
                  color: AppColors.ink,
                  fontSize: 19,
                  fontWeight: FontWeight.w700,
                ),
              ),
            ),
            TextButton(
              onPressed: () => onSelectTab(2),
              child: const Text('Xem tất cả'),
            ),
          ],
        ),
        recentDiary,
      ],
    );
  }
}
