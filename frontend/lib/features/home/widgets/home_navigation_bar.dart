import 'package:material_ui/material_ui.dart';

import '../../../app/theme/app_theme.dart';
import '../home_styles.dart';

// Thanh điều hướng chỉ báo lựa chọn về HomeScreen.
class HomeNavigationBar extends StatelessWidget {
  const HomeNavigationBar({
    super.key,
    required this.selectedIndex,
    required this.onTabSelected,
    required this.onCamera,
  });

  final int selectedIndex;
  final ValueChanged<int> onTabSelected;
  final VoidCallback onCamera;

  static const _tabs = ['Trang chủ', 'Wiki', 'Nhật ký', 'Cá nhân'];

  @override
  Widget build(BuildContext context) {
    return Material(
      color: AppColors.surface,
      child: SafeArea(
        top: false,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            const Divider(height: 1, color: HomeStyles.divider),
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 5),
              child: Row(
                children: [
                  _navItem(0, Icons.home_outlined, Icons.home_rounded),
                  _navItem(1, Icons.menu_book_outlined, Icons.menu_book),
                  Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 4),
                    child: IconButton.filled(
                      tooltip: 'Chụp ảnh ghi nhận',
                      onPressed: onCamera,
                      style: IconButton.styleFrom(
                        backgroundColor: AppColors.forest,
                        foregroundColor: Colors.white,
                        minimumSize: const Size(58, 58),
                      ),
                      icon: const Icon(Icons.camera_alt_outlined, size: 28),
                    ),
                  ),
                  _navItem(2, Icons.book_outlined, Icons.book),
                  _navItem(3, Icons.person_outline, Icons.person),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _navItem(int index, IconData icon, IconData activeIcon) {
    final selected = index == selectedIndex;
    return Expanded(
      child: Semantics(
        button: true,
        selected: selected,
        child: InkWell(
          onTap: () => onTabSelected(index),
          borderRadius: BorderRadius.circular(12),
          child: Padding(
            padding: const EdgeInsets.symmetric(vertical: 5),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                AnimatedContainer(
                  duration: const Duration(milliseconds: 180),
                  padding: const EdgeInsets.symmetric(
                    horizontal: 11,
                    vertical: 3,
                  ),
                  decoration: BoxDecoration(
                    color: selected
                        ? const Color(0xFFDFEBDD)
                        : Colors.transparent,
                    borderRadius: BorderRadius.circular(18),
                  ),
                  child: Icon(
                    selected ? activeIcon : icon,
                    size: 21,
                    color: selected ? AppColors.forest : HomeStyles.muted,
                  ),
                ),
                const SizedBox(height: 3),
                Text(
                  _tabs[index],
                  textAlign: TextAlign.center,
                  style: TextStyle(
                    fontSize: 11,
                    color: selected ? AppColors.forest : HomeStyles.muted,
                    fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
