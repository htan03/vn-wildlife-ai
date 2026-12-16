import 'package:material_ui/material_ui.dart';

import '../../app/theme/app_theme.dart';
import 'widgets/login_form.dart';
import 'widgets/login_header.dart';

class LoginScreen extends StatelessWidget {
  const LoginScreen({
    super.key,
    required this.onLogin,
    required this.onRegister,
    required this.onOpenWiki,
    this.notice,
  });

  final Future<void> Function(String email, String password) onLogin;
  final Future<String?> Function() onRegister;
  final VoidCallback onOpenWiki;
  final String? notice;

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: SafeArea(
        child: Center(
          child: SingleChildScrollView(
            // ScrollViewKeyboardDismissBehavior.onDrag: vuốt để đóng bàn phím
            keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
            padding: const EdgeInsets.symmetric(horizontal: 28, vertical: 36),
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 420),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  const LoginHeader(),
                  const SizedBox(height: 36),
                  LoginForm(
                    onLogin: onLogin,
                    onRegister: onRegister,
                    notice: notice,
                  ),
                  const SizedBox(height: 36),
                  // Đường kẻ ngang
                  const Divider(color: AppColors.divider),
                  TextButton.icon(
                    onPressed: onOpenWiki,
                    icon: const Icon(Icons.menu_book_outlined),
                    label: const Text('Đọc Wiki động vật'),
                  ),
                  const SizedBox(height: 20),
                  const Text(
                    'Quan sát, thấu hiểu và bảo vệ.',
                    textAlign: TextAlign.center,
                    style: TextStyle(
                      color: AppColors.muted,
                      fontSize: 13,
                      height: 1.5,
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}
