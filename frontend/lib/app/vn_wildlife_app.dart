import 'package:material_ui/material_ui.dart';
import 'package:http/http.dart' as http;
import 'package:provider/provider.dart';

import '../features/auth/auth_api.dart';
import '../features/auth/auth_provider.dart';
import '../features/auth/login_screen.dart';
import '../features/auth/register_screen.dart';
import '../features/home/home_screen.dart';
import '../features/profile/edit_profile_screen.dart';
import '../features/wiki/wiki_repository.dart';
import '../features/wiki/wiki_screen.dart';
import 'theme/app_theme.dart';

class VnWildlifeApp extends StatefulWidget {
  const VnWildlifeApp({super.key, this.client});
  // Đối tượng quản lý kết nối mạng
  final http.Client? client;

  @override
  State<VnWildlifeApp> createState() => _VnWildlifeAppState();
}

class _VnWildlifeAppState extends State<VnWildlifeApp> {
  late final _client = widget.client ?? http.Client();
  late final _api = AuthApi(_client);
  late final _wiki = WikiRepository(_client);

  Future<String?> _openRegister(BuildContext context) {
    // Đăng ký trả email về form đăng nhập. Chỉ đăng nhập thành công mới tạo phiên.
    return Navigator.of(context).push<String>(
      //MaterialPageRoute tạo hiệu ứng chuyển trang
      MaterialPageRoute(builder: (_) => RegisterScreen(api: _api)),
    );
  }

  void _openPublicWiki(BuildContext context) {
    Navigator.of(context).push<void>(
      MaterialPageRoute(
        builder: (_) => Scaffold(
          appBar: AppBar(),
          body: SafeArea(child: WikiScreen(repository: _wiki)),
        ),
      ),
    );
  }

  void _openProfile(BuildContext context) {
    Navigator.of(context).push<void>(
      MaterialPageRoute(
        builder: (context) {
          // dùng context của màn hình mới (EditProfileScreen) để lắng nghe provider
          final auth = context.watch<AuthProvider>();
          final session = auth.session;
          // chốt chặn nếu user hết thời hạn token, trả về widget sizebox 0x0
          // builder phải return về một widget
          if (session == null) return const SizedBox.shrink();
          return EditProfileScreen(
            displayName: session.displayName,
            email: session.email,
            avatar: auth.avatar,
            onSaveName: auth.updateDisplayName,
            onSaveAvatar: auth.replaceAvatar,
          );
        },
      ),
    );
  }

  Widget _buildHome(BuildContext context) {
    final auth = context.read<AuthProvider>();
    if (auth.session != null) {
      return HomeScreen(
        wiki: _wiki,
        onEditProfile: () => _openProfile(context),
        onLogout: auth.logout,
      );
    }
    return LoginScreen(
      onLogin: auth.login,
      onRegister: () => _openRegister(context),
      onOpenWiki: () => _openPublicWiki(context),
      notice: context.select((AuthProvider auth) => auth.notice),
    );
  }

  @override
  void dispose() {
    _wiki.dispose();
    if (widget.client == null) _client.close();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return ChangeNotifierProvider(
      create: (_) => AuthProvider(_api),
      builder: (context, _) {
        final signedIn = context.select(
          (AuthProvider auth) => auth.session != null,
        );
        return MaterialApp(
          key: ValueKey(signedIn),
          title: 'VN Wildlife',
          debugShowCheckedModeBanner: false,
          theme: AppTheme.light,
          home: Builder(builder: _buildHome),
        );
      },
    );
  }
}
