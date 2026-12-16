import 'dart:typed_data';

import 'package:file_selector/file_selector.dart';
import 'package:material_ui/material_ui.dart';

import '../auth/auth_api.dart';
import 'widgets/profile_avatar.dart';

Future<XFile?> _pickAvatar() => openFile(
  acceptedTypeGroups: const [
    XTypeGroup(
      label: 'JPEG, PNG',
      extensions: ['jpg', 'jpeg', 'png'],
      mimeTypes: ['image/jpeg', 'image/png'],
      uniformTypeIdentifiers: ['public.jpeg', 'public.png'],
    ),
  ],
);

class EditProfileScreen extends StatefulWidget {
  const EditProfileScreen({
    super.key,
    required this.displayName,
    required this.email,
    required this.avatar,
    required this.onSaveName,
    required this.onSaveAvatar,
    this.pickAvatar = _pickAvatar,
  });

  final String displayName;
  final String email;
  final ImageProvider<Object>? avatar;
  final Future<String> Function(String name) onSaveName;
  final Future<void> Function(Uint8List bytes) onSaveAvatar;
  final Future<XFile?> Function() pickAvatar;

  @override
  State<EditProfileScreen> createState() => _EditProfileScreenState();
}

class _EditProfileScreenState extends State<EditProfileScreen> {
  final _formKey = GlobalKey<FormState>();
  late final _name = TextEditingController(text: widget.displayName);
  late String _savedName = widget.displayName;
  bool _busy = false;
  String? _notice;
  bool _failed = false;

  @override
  void dispose() {
    _name.dispose();
    super.dispose();
  }

  Future<void> _saveName() async {
    if (_busy || !_formKey.currentState!.validate()) return;
    await _run(() async {
      final savedName = await widget.onSaveName(_name.text.trim());
      if (!mounted) return null;
      _savedName = savedName;
      _name.text = savedName;
      return 'Đã lưu tên hiển thị.';
    });
  }

  Future<void> _changeAvatar() async {
    if (_busy) return;
    await _run(() async {
      // Hủy hộp chọn ảnh là thao tác bình thường. Kiểm tra kích thước trước khi
      // đọc vào bộ nhớ, rồi gửi bytes để dùng cùng một luồng trên Chrome và Android.
      final file = await widget.pickAvatar();
      if (file == null ||
          !mounted ||
          ModalRoute.of(context)?.isCurrent != true) {
        return null;
      }
      if (await file.length() > AuthApi.maxAvatarBytes) {
        throw const AuthException(
          'Ảnh vượt quá 5 MB. Vui lòng chọn ảnh nhỏ hơn.',
        );
      }
      final bytes = await file.readAsBytes();
      if (!mounted || ModalRoute.of(context)?.isCurrent != true) return null;
      await widget.onSaveAvatar(bytes);
      return 'Đã lưu ảnh đại diện.';
    });
  }

  Future<void> _run(Future<String?> Function() action) async {
    setState(() {
      _busy = true;
      _notice = null;
      _failed = false;
    });
    try {
      final message = await action();
      if (mounted) setState(() => _notice = message);
    } on AuthException catch (error) {
      if (mounted && !error.sessionEnded) _showError(error.message);
    } on Exception {
      if (mounted) _showError('Chưa thể hoàn tất thao tác. Vui lòng thử lại.');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _showError(String message) => setState(() {
    _notice = message;
    _failed = true;
  });

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return PopScope(
      canPop: !_busy,
      child: Scaffold(
        appBar: AppBar(title: const Text('Chỉnh sửa hồ sơ')),
        body: SafeArea(
          child: Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 480),
              child: Form(
                key: _formKey,
                child: ListView(
                  padding: const EdgeInsets.all(24),
                  children: [
                    Center(
                      child: ProfileAvatar(
                        radius: 42,
                        image: widget.avatar,
                        iconSize: 44,
                      ),
                    ),
                    Center(
                      child: TextButton.icon(
                        onPressed: _busy ? null : _changeAvatar,
                        icon: const Icon(Icons.photo_outlined),
                        label: const Text('Đổi ảnh'),
                      ),
                    ),
                    const Center(child: Text('JPEG hoặc PNG, tối đa 5 MB')),
                    const SizedBox(height: 24),
                    Text('Email', style: theme.textTheme.labelLarge),
                    SelectableText(widget.email),
                    const SizedBox(height: 20),
                    TextFormField(
                      controller: _name,
                      enabled: !_busy,
                      decoration: const InputDecoration(
                        labelText: 'Tên hiển thị',
                      ),
                      textInputAction: TextInputAction.done,
                      onChanged: (_) => setState(() => _notice = null),
                      onFieldSubmitted: (_) {
                        if (_name.text.trim() != _savedName) _saveName();
                      },
                      validator: (value) {
                        final name = value?.trim() ?? '';
                        if (name.isEmpty || name.length > 100) {
                          return 'Tên hiển thị phải có từ 1 đến 100 ký tự.';
                        }
                        return null;
                      },
                    ),
                    const SizedBox(height: 16),
                    FilledButton(
                      onPressed: _busy || _name.text.trim() == _savedName
                          ? null
                          : _saveName,
                      child: const Text('Lưu tên'),
                    ),
                    if (_busy) const LinearProgressIndicator(),
                    if (_notice != null)
                      Padding(
                        padding: const EdgeInsets.only(top: 12),
                        child: Semantics(
                          liveRegion: true,
                          child: Text(
                            _notice!,
                            style: TextStyle(
                              color: _failed
                                  ? theme.colorScheme.error
                                  : theme.colorScheme.primary,
                            ),
                          ),
                        ),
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
