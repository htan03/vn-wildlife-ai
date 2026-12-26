import 'package:material_ui/material_ui.dart';
import 'package:flutter/foundation.dart';
import 'package:http/http.dart' as http;
import 'package:provider/provider.dart';

import '../features/auth/auth_api.dart';
import '../features/auth/auth_provider.dart';
import '../features/auth/auth_session_store.dart';
import '../features/auth/authenticated_client.dart';
import 'api_server.dart';
import '../features/auth/login_screen.dart';
import '../features/auth/register_screen.dart';
import '../features/diary/diary_repository.dart';
import '../features/field_map/density_map_repository.dart';
import '../features/home/home_screen.dart';
import '../features/notifications/notification_repository.dart';
import '../features/profile/edit_profile_screen.dart';
import '../features/submissions/submission_api.dart';
import '../features/submissions/submission_repository.dart';
import '../features/wiki/wiki_repository.dart';
import '../features/wiki/wiki_screen.dart';
import 'theme/app_theme.dart';

class VnWildlifeApp extends StatefulWidget {
  const VnWildlifeApp({
    super.key,
    this.client,
    this.offline,
    this.sessionStore,
  });
  // Đối tượng quản lý kết nối mạng
  final http.Client? client;
  final AuthSessionStore? sessionStore;
  final Future<bool> Function()? offline;

  @override
  State<VnWildlifeApp> createState() => _VnWildlifeAppState();
}

class _VnWildlifeAppState extends State<VnWildlifeApp> {
  late final _client = widget.client ?? http.Client();
  late final _api = AuthApi(_client);
  late final _auth = AuthProvider(
    _api,
    offline: widget.offline,
    store:
        widget.sessionStore ??
        (widget.client == null &&
                !kIsWeb &&
                defaultTargetPlatform == TargetPlatform.android
            ? AndroidAuthSessionStore(apiServerAddress().origin)
            : null),
  );
  late final _authenticatedClient = AuthenticatedClient(
    _client,
    _auth,
    apiServerAddress(),
  );
  late final _wiki = WikiRepository(_client, offline: widget.offline);
  late final _submissionApi = SubmissionApi(_authenticatedClient);
  late final _submissions = SubmissionRepository(
    _submissionApi,
    offline: widget.offline,
  );
  late final _diary = DiaryRepository(
    _authenticatedClient,
    _submissionApi,
    offline: widget.offline,
  );
  late final _densityMap = DensityMapRepository(
    _authenticatedClient,
    offline: widget.offline,
  );
  late final _notifications = NotificationRepository(
    _authenticatedClient,
    offline: widget.offline,
  );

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
        submissions: _submissions,
        diary: _diary,
        densityMap: _densityMap,
        notifications: _notifications,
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
    _auth.dispose();
    _wiki.dispose();
    if (widget.client == null) _client.close();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return ChangeNotifierProvider.value(
      value: _auth,
      builder: (context, _) {
        final signedIn = context.select(
          (AuthProvider auth) => auth.session != null,
        );
        final restoring = context.select((AuthProvider auth) => auth.restoring);
        return MaterialApp(
          key: ValueKey(signedIn),
          title: 'VN Wildlife',
          debugShowCheckedModeBanner: false,
          theme: AppTheme.light,
          home: restoring
              ? const Scaffold(body: Center(child: CircularProgressIndicator()))
              : Builder(builder: _buildHome),
        );
      },
    );
  }
}
