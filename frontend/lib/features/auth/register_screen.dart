import 'dart:convert';

import 'package:material_ui/material_ui.dart';

import 'auth_api.dart';

class RegisterScreen extends StatefulWidget {
  const RegisterScreen({super.key, required this.api});
  final AuthApi api;
  @override
  State<RegisterScreen> createState() => _RegisterScreenState();
}

class _RegisterScreenState extends State<RegisterScreen> {
  // validate toàn bộ 4 ô nhập liệu
  final _form = GlobalKey<FormState>();
  String _name = '', _email = '', _password = '';
  String? _error;
  // _busy = true: đang gửi request, khóa ô nhập liệu
  bool _busy = false;

  Future<void> _register() async {
    if (_busy || !_form.currentState!.validate()) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await widget.api.register(_name, _email, _password);
      // Màn hình đăng nhập chỉ nhận lại email, mật khẩu nằm trong form đang đóng.
      if (mounted && ModalRoute.of(context)?.isCurrent == true) {
        Navigator.pop(context, _email.trim());
      }
    } on AuthException catch (error) {
      if (mounted) setState(() => _error = error.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  String? _validateEmail(String? text) {
    final email = text?.trim() ?? '';
    if (email.length > 254 ||
        !RegExp(r'^[^\s@]+@[^\s@]+\.[^\s@]+$').hasMatch(email)) {
      return 'Vui lòng nhập email hợp lệ.';
    }
    return null;
  }

  String? _validatePassword(String? value) {
    final password = value ?? '';
    // BCrypt giới hạn theo byte UTF-8
    if (password.trim().isEmpty ||
        password.length < 8 ||
        utf8.encode(password).length > 72) {
      return 'Mật khẩu cần ít nhất 8 ký tự và tối đa 72 byte UTF-8.';
    }
    return null;
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Đăng ký')),
      body: SafeArea(
        child: Center(
          child: SingleChildScrollView(
            padding: const EdgeInsets.all(24),
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 420),
              child: Form(
                key: _form,
                child: Column(
                  spacing: 16,
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    TextFormField(
                      decoration: const InputDecoration(
                        labelText: 'Tên hiển thị',
                      ),
                      readOnly: _busy,
                      // TextInputAction.next: nút Enter -> chuyển sang trường tiếp theo
                      textInputAction: TextInputAction.next,
                      onChanged: (value) => _name = value,
                      validator: (value) =>
                          value == null ||
                              value.trim().isEmpty ||
                              value.trim().length > 100
                          ? 'Tên cần từ 1 đến 100 ký tự.'
                          : null,
                    ),
                    TextFormField(
                      decoration: const InputDecoration(labelText: 'Email'),
                      readOnly: _busy,
                      keyboardType: TextInputType.emailAddress,
                      textInputAction: TextInputAction.next,
                      validator: _validateEmail,
                      onChanged: (value) => _email = value,
                    ),
                    TextFormField(
                      decoration: const InputDecoration(labelText: 'Mật khẩu'),
                      readOnly: _busy,
                      obscureText: true,
                      enableSuggestions: false,
                      autocorrect: false,
                      textInputAction: TextInputAction.next,
                      validator: _validatePassword,
                      onChanged: (value) => _password = value,
                    ),
                    TextFormField(
                      decoration: const InputDecoration(
                        labelText: 'Nhập lại mật khẩu',
                      ),
                      readOnly: _busy,
                      obscureText: true,
                      enableSuggestions: false,
                      autocorrect: false,
                      validator: (value) =>
                          value == _password ? null : 'Hai mật khẩu chưa khớp.',
                      onFieldSubmitted: (_) => _register(),
                    ),
                    if (_error != null)
                      Semantics(
                        liveRegion: true,
                        child: Text(
                          _error!,
                          style: TextStyle(
                            color: Theme.of(context).colorScheme.error,
                          ),
                        ),
                      ),
                    FilledButton(
                      onPressed: _busy ? null : _register,
                      child: Text(_busy ? 'Đang xử lý…' : 'Tạo tài khoản'),
                    ),
                  ],
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
