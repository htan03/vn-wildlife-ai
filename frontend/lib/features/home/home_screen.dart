import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../app/theme/app_theme.dart';
import '../auth/auth_provider.dart';
import '../profile/widgets/profile_avatar.dart';
import '../wiki/wiki_repository.dart';
import '../wiki/wiki_screen.dart';
import 'home_styles.dart';
import 'widgets/home_navigation_bar.dart';
import 'widgets/home_overview.dart';
import 'widgets/home_tiles.dart';

import 'package:flutter_onnxruntime/flutter_onnxruntime.dart';

import '../recognition/wildlife_model_loader.dart';
import '../recognition/wildlife_image_preprocessor.dart';
import '../recognition/wildlife_output_decoder.dart';

const _forest = AppColors.forest;
const _surface = AppColors.surface;

class HomeScreen extends StatefulWidget {
  const HomeScreen({
    super.key,
    required this.onEditProfile,
    required this.wiki,
    required this.onLogout,
  });

  final VoidCallback onLogout;
  final VoidCallback onEditProfile;
  final WikiRepository wiki;

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  int _tab = 0;

  // Hai kết quả mẫu để thử luồng kiểm duyệt trước khi kết nối API.
  final _results = const [
    (
      id: 1,
      title: 'Hạc cổ trắng · Đã duyệt',
      detail: 'Loài được xác nhận: Hạc cổ trắng.',
    ),
    (
      id: 2,
      title: 'Đóng góp bị từ chối',
      detail: 'Lý do: Ảnh quá mờ để xác định loài.',
    ),
  ];
  final _readResultIds = <int>{};

  Widget _profileAvatar({double radius = 17}) {
    return Selector<AuthProvider, MemoryImage?>(
      selector: (_, auth) => auth.avatar,
      builder: (_, image, _) => ProfileAvatar(
        radius: radius,
        backgroundColor: const Color(0xFFDFE8DC),
        foregroundColor: _forest,
        image: image,
      ),
    );
  }

  Widget _reviewBell() {
    final count = _results
        .where((result) => !_readResultIds.contains(result.id))
        .length;
    return IconButton(
      tooltip: 'Kết quả kiểm duyệt, $count chưa đọc',
      onPressed: _openReviewResults,
      icon: Badge(
        isLabelVisible: count > 0,
        label: Text(count > 99 ? '99+' : '$count'),
        child: const Icon(Icons.notifications_outlined, color: _forest),
      ),
    );
  }

  Future<void> _openReviewResults() async {
    final resultId = await showModalBottomSheet<int>(
      context: context,
      backgroundColor: _surface,
      showDragHandle: true,
      builder: (sheetContext) => SafeArea(
        child: ListView(
          shrinkWrap: true,
          children: [
            const ListTile(title: Text('Kết quả kiểm duyệt')),
            for (final result in _results)
              ListTile(
                title: Text(result.title),
                trailing: _readResultIds.contains(result.id)
                    ? null
                    : const Text('Mới'),
                onTap: () => Navigator.pop(sheetContext, result.id),
              ),
          ],
        ),
      ),
    );

    if (!mounted || resultId == null) return;
    final result = _results.firstWhere((result) => result.id == resultId);
    _showDetails(result.title, result.detail);
    setState(() => _readResultIds.add(result.id));
  }

  void _showDetails(String title, String text) {
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: _surface,
      showDragHandle: true,
      builder: (sheetContext) => SafeArea(
        top: false,
        child: SingleChildScrollView(
          padding: const EdgeInsets.fromLTRB(24, 0, 24, 24),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(title, style: HomeStyles.heading),
              const SizedBox(height: 12),
              Text(text, style: HomeStyles.body),
              const SizedBox(height: 20),
              Align(
                alignment: Alignment.centerRight,
                child: TextButton(
                  onPressed: () => Navigator.pop(sheetContext),
                  child: const Text('Đóng'),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  void _openCamera() async {
    final loader = ModelLoader();
    OrtSession? session;
    try {
      session = await loader.load();
      const samplePath =
          'assets/samples/Buom_Khe_720450598_jpg.rf.8d7787aaad8c6409f470ee89e174d056.jpg';
      // Đọc một file tĩnh đã khai báo trong pubspec.yaml (rootBundle.load)
      final asset = await rootBundle.load(samplePath);
      // Lấy đúng vùng dữ liệu của file dưới dạng Uint8List.
      final imageBytes = asset.buffer.asUint8List(
        asset.offsetInBytes, // vị trí
        asset.lengthInBytes, // độ dài
      );
      // Giải mã, letterbox, sắp xếp CHW và chuẩn hóa màu
      final preprocessor = ImagePreprocessor();
      final inputData = preprocessor.prepare(imageBytes);

      debugPrint('Image bytes: ${imageBytes.length}');
      debugPrint('Input elements: ${inputData.length}');
      debugPrint('First values: ${inputData.take(6).toList()}');

      // Bọc mảng Float32List thành đối tượng Tensor (OrtValue)
      final inputTensor = await OrtValue.fromList(inputData, [1, 3, 640, 640]);

      try {
        debugPrint('Tensor type: ${inputTensor.dataType}');
        debugPrint('Tensor shape: ${inputTensor.shape}');

        final outputs = await session.run({'images': inputTensor});

        try {
          debugPrint('Output names: ${outputs.keys.toList()}');
          // lấy tensor đầu ra
          final output = outputs['output0'];
          if (output == null) throw StateError('Kết quả không được trả về');
          debugPrint('Output type: ${output.dataType}');
          debugPrint('Output shape: ${output.shape}');

          // Đọc dữ liệu đầu ra thành mảng 1 chiều
          final rawOutput = await output.asFlattenedList();
          debugPrint('Output elements: ${rawOutput.length}');
          debugPrint('First output values: ${rawOutput.take(6).toList()}');

          // debug:
          final decoder = OutputDecoder();
          final candidates = decoder.decode(rawOutput);

          debugPrint('Candidates before NMS: ${candidates.length}');

          for (final candidate in candidates.take(10)) {
            debugPrint(
              'Class ID: ${candidate.classId}, '
              'confidence: ${candidate.confidence.toStringAsFixed(4)}',
            );
          }

          if (candidates.isEmpty) {
            debugPrint('No candidates reached the confidence threshold');
          }
        } finally {
          // Giải phóng mọi tensor đầu ra sau khi đọc xong
          for (final tesor in outputs.values) {
            await tesor.dispose();
          }
        }
      } finally {
        // Giải phóng tài nguyên tensor sau khi kiểm tra
        await inputTensor.dispose();
      }
    } catch (error, stackTrace) {
      debugPrint('Cannot load wildlife model: $error');
      debugPrintStack(stackTrace: stackTrace);
    } finally {
      await session?.close();
    }
  }

  void _selectTab(int index) {
    if (_tab != index) setState(() => _tab = index);
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppColors.paper,
      body: SafeArea(
        bottom: false,
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 620),
            child: Column(
              children: [
                Padding(
                  padding: const EdgeInsets.fromLTRB(20, 8, 12, 8),
                  child: Row(
                    children: [
                      const Icon(Icons.eco_outlined, color: _forest, size: 27),
                      const SizedBox(width: 8),
                      const Expanded(
                        child: Text(
                          'VN Wildlife',
                          style: TextStyle(
                            color: _forest,
                            fontSize: 19,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                      ),
                      _reviewBell(),
                      IconButton(
                        tooltip: 'Mở hồ sơ cá nhân',
                        onPressed: () => _selectTab(3),
                        icon: _profileAvatar(),
                      ),
                    ],
                  ),
                ),
                const Divider(height: 1, color: HomeStyles.divider),
                Expanded(
                  child: AnimatedSwitcher(
                    duration: const Duration(milliseconds: 180),
                    child: _tab == 1
                        ? WikiScreen(
                            key: const ValueKey('wiki'),
                            repository: widget.wiki,
                          )
                        : ListView(
                            key: ValueKey(_tab),
                            padding: const EdgeInsets.fromLTRB(20, 24, 20, 28),
                            children: _pageContent(),
                          ),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
      bottomNavigationBar: HomeNavigationBar(
        selectedIndex: _tab,
        onTabSelected: _selectTab,
        onCamera: _openCamera,
      ),
    );
  }

  List<Widget> _pageContent() {
    final name = context.select(
      (AuthProvider auth) => auth.session?.displayName.trim() ?? '',
    );
    switch (_tab) {
      case 2:
        return [
          const Text('Nhật ký của tôi', style: HomeStyles.heading),
          const SizedBox(height: 6),
          const Text('Các quan sát đã được xác nhận.', style: HomeStyles.body),
          const SizedBox(height: 16),
          ObservationTiles(onShowDetails: _showDetails),
        ];
      case 3:
        return [
          ListTile(
            contentPadding: EdgeInsets.zero,
            leading: _profileAvatar(radius: 25),
            title: Text(
              name.isEmpty ? 'Cá nhân' : name,
              style: HomeStyles.heading,
            ),
            subtitle: const Text('Hồ sơ cá nhân'),
            trailing: IconButton(
              tooltip: 'Chỉnh sửa hồ sơ',
              icon: const Icon(Icons.edit_outlined),
              onPressed: widget.onEditProfile,
            ),
            onTap: widget.onEditProfile,
          ),
          const SizedBox(height: 16),
          HomeActionTile(
            title: 'Đóng góp của tôi',
            subtitle: 'Theo dõi ảnh đã gửi và kết quả xét duyệt',
            icon: Icons.outbox_outlined,
            onTap: () => _showDetails(
              'Đóng góp của tôi',
              'Một đóng góp có thể đang chờ duyệt, đã được duyệt '
                  'hoặc bị từ chối. Chỉ ghi nhận đã duyệt mới xuất hiện '
                  'trong nhật ký.',
            ),
          ),
          const SizedBox(height: 16),
          OutlinedButton.icon(
            onPressed: widget.onLogout,
            icon: const Icon(Icons.logout),
            label: const Text('Đăng xuất'),
          ),
        ];
      default:
        return [
          HomeOverview(
            displayName: name,
            onShowDetails: _showDetails,
            onSelectTab: _selectTab,
          ),
        ];
    }
  }
}
