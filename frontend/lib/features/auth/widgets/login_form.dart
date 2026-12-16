import 'package:material_ui/material_ui.dart';

import '../../../app/theme/app_theme.dart';
import '../auth_api.dart';

class LoginForm extends StatefulWidget {
  const LoginForm({
    super.key,
    required this.onLogin,
    required this.onRegister,
    this.notice,
  });

  final Future<void> Function(String email, String password) onLogin;
  final Future<String?> Function() onRegister;
  final String? notice;

  @override
  State<LoginForm> createState() => _LoginFormState();
}

class _LoginFormState extends State<LoginForm> {
  // Biểu thức chính quy cho email
  static final _emailPattern = RegExp(r'^[^\s@]+@[^\s@]+\.[^\s@]+$');
  static const _fieldTextStyle = TextStyle(color: AppColors.ink, fontSize: 16);

  final _formKey = GlobalKey<FormState>();
  // TextEditingController: lắng nghe sự kiện bàn phím
  final _email = TextEditingController();
  final _password = TextEditingController();
  String? _error;
  bool _submitting = false;
  bool _hidePassword = true;

  @override
  void dispose() {
    // Hủy lắng nghe trước khi đóng màn hình
    _email.dispose();
    _password.dispose();
    super.dispose();
  }

  String? _validateEmail(String? value) {
    final email = value?.trim() ?? '';
    if (email.isEmpty) {
      return 'Vui lòng nhập email.';
    }
    if (!_emailPattern.hasMatch(email)) {
      return 'Địa chỉ email chưa hợp lệ.';
    }
    return null;
  }

  String? _validatePassword(String? value) {
    if (value == null || value.trim().isEmpty) {
      return 'Vui lòng nhập mật khẩu.';
    }
    return null;
  }

  Future<void> _openRegister() async {
    final email = await widget.onRegister();
    if (!mounted || email == null) return;
    // .reset: xóa toàn bộ field, err
    _formKey.currentState?.reset();
        // Chỉ điền sẵn email vừa tạo. Người dùng tự nhập mật khẩu để nhận JWT.
    _email.text = email;
    _password.clear();
    setState(() => _error = null);
    ScaffoldMessenger.of(context).showSnackBar(
      const SnackBar(
        content: Text('Đăng ký thành công. Hãy đăng nhập để tiếp tục.'),
      ),
    );
  }

// không cần dùng Navigator.pop để chuyển trang
// nếu login thành công, session != null, VnWildlifeApp tự động vẽ lại giao diện, vào thẳng homeScreen
  Future<void> _submit() async {
    if (_submitting || !_formKey.currentState!.validate()) {
      return;
    }
    // Đóng bàn phím
    FocusScope.of(context).unfocus();
    setState(() {
      _submitting = true;
      _error = null;
    });
    try {
      // Giữ nguyên mật khẩu người dùng nhập, kể cả khoảng trắng đầu hoặc cuối.
      await widget.onLogin(_email.text, _password.text);
    } on AuthException catch (error) {
      if (mounted) setState(() => _error = error.message);
    } finally {
      if (mounted) setState(() => _submitting = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final message = _submitting ? null : (_error ?? widget.notice);
    // AutofillGroup: tự động điền mật khẩu hệ thống
    return AutofillGroup(
      // không tự động hỏi lưu mật khẩu
      onDisposeAction: AutofillContextAction.cancel,
      child: Form(
        key: _formKey,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            TextFormField(
              controller: _email,
              readOnly: _submitting,
              keyboardType: TextInputType.emailAddress,
              textInputAction: TextInputAction.next,
              autofillHints: const [AutofillHints.username],
              autocorrect: false,
              enableSuggestions: false,
              style: _fieldTextStyle,
              validator: _validateEmail,
              decoration: const InputDecoration(
                labelText: 'Email',
                hintText: 'user@example.com',
                prefixIcon: Icon(Icons.mail_outline_rounded, size: 21),
              ),
            ),
            const SizedBox(height: 20),
            TextFormField(
              controller: _password,
              readOnly: _submitting,
              obscureText: _hidePassword,
              autocorrect: false,
              enableSuggestions: false,
              textInputAction: TextInputAction.done,
              autofillHints: const [AutofillHints.password],
              style: _fieldTextStyle,
              validator: _validatePassword,
              onFieldSubmitted: (_) => _submit(),
              decoration: InputDecoration(
                labelText: 'Mật khẩu',
                hintText: 'Nhập mật khẩu',
                prefixIcon: const Icon(Icons.lock_outline_rounded, size: 21),
                suffixIcon: IconButton(
                  // tooltip: hiển thị gợi ý nếu nhấn giữ
                  tooltip: _hidePassword ? 'Hiện mật khẩu' : 'Ẩn mật khẩu',
                  onPressed: () =>
                      setState(() => _hidePassword = !_hidePassword),
                  icon: Icon(
                    _hidePassword
                        ? Icons.visibility_outlined
                        : Icons.visibility_off_outlined,
                    size: 22,
                  ),
                ),
              ),
            ),
            const SizedBox(height: 4),
            Align(
              alignment: Alignment.centerRight,
              child: TextButton(
                onPressed: _submitting
                    ? null
                    : () => ScaffoldMessenger.of(context).showSnackBar(
                        const SnackBar(
                          content: Text('Chưa có chức năng quên mật khẩu.'),
                        ),
                      ),
                child: const Text('Quên mật khẩu?'),
              ),
            ),
            const SizedBox(height: 12),
            if (message != null)
              Padding(
                padding: const EdgeInsets.only(bottom: 12),
                child: Semantics(
                  liveRegion: true,
                  child: Text(
                    message,
                    style: TextStyle(
                      color: Theme.of(context).colorScheme.error,
                    ),
                  ),
                ),
              ),
            FilledButton(
              onPressed: _submitting ? null : _submit,
              style: FilledButton.styleFrom(
                minimumSize: const Size.fromHeight(56),
                shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(12),
                ),
                textStyle: const TextStyle(
                  fontSize: 16,
                  fontWeight: FontWeight.w600,
                ),
              ),
              child: Text(_submitting ? 'Đang đăng nhập…' : 'Đăng nhập'),
            ),
            const SizedBox(height: 20),
            Wrap(
              alignment: WrapAlignment.center,
              crossAxisAlignment: WrapCrossAlignment.center,
              children: [
                const Text(
                  'Chưa có tài khoản?',
                  style: TextStyle(color: AppColors.muted, fontSize: 14),
                ),
                TextButton(
                  onPressed: _submitting ? null : _openRegister,
                  child: const Text('Đăng ký'),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}
