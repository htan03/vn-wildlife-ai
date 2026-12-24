import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import 'dart:convert';
import 'dart:typed_data';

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
import '../recognition/detection_nms.dart';

import '../recognition/detection_candidate.dart';
import '../recognition/prepared_image.dart';
import '../recognition/recognition_result_screen.dart';

import 'package:permission_handler/permission_handler.dart';
import 'package:image_picker/image_picker.dart';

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
  bool _isOpeningCamera = false;
  final ImagePicker _imagePicker = ImagePicker();
  bool _isRecognizing = false;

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

  void _showPermissionMessage(String message, {bool canOpenSettings = false}) {
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text(message),
        action: canOpenSettings
            ? SnackBarAction(
                label: 'Cài đặt',
                onPressed: () async {
                  await openAppSettings();
                },
              )
            : null,
      ),
    );
  }

  Future<void> _openCamera() async {
    // Chặn nhiều lần nhấn
    if (_isOpeningCamera) return;
    _isOpeningCamera = true;
    try {
      final cameraStatus = await Permission.camera.request();

      if (!mounted) return;
      // Kiểm tra quyền camera
      if (!cameraStatus.isGranted) {
        _showPermissionMessage(
          cameraStatus.isPermanentlyDenied
              ? 'Hãy mở cài đặt để cấp quyền camera.'
              : 'Ứng dụng cần quyền camera để chụp ảnh.',
          canOpenSettings: cameraStatus.isPermanentlyDenied,
        );
        return;
      }
      // Kiểm tra quyền vị trí (tùy chọn)
      final locationStatus = await Permission.locationWhenInUse.request();

      if (!mounted) return;

      if (!locationStatus.isGranted) {
        _showPermissionMessage(
          'Chưa có quyền vị trí. Bạn vẫn có thể chụp và gửi ảnh '
          'không kèm vị trí.',
          canOpenSettings: locationStatus.isPermanentlyDenied,
        );
      }

      debugPrint('Quyền truy cập camera: $cameraStatus');
      debugPrint('Quyền truy cập vị trí: $locationStatus');
      // await _recognizeSample();
      final XFile? photo = await _imagePicker.pickImage(
        source: ImageSource.camera,
        preferredCameraDevice: CameraDevice.rear,
        maxWidth: 2048,
        maxHeight: 2048,
        // mức nén
        imageQuality: 90,
      );

      if (!mounted) return;

      // Người dùng quay lại mà không xác nhận ảnh.

      if (photo == null) {
        debugPrint('Người dùng đã hủy chụp ảnh.');
        return;
      }

      // Hiện trạng thái xử lý sau khi người dùng xác nhận ảnh
      setState(() {
        _isRecognizing = true;
      });

      // Cho Flutter vẽ trạng thái chờ trước khi xử lý ảnh
      await WidgetsBinding.instance.endOfFrame;

      if (!mounted) return;
      final Uint8List imageBytes = await photo.readAsBytes();

      if (!mounted) return;
      await _recognizeImage(imageBytes);
    } catch (error, stackTrace) {
      debugPrint('Không thể mở camera hoặc đọc ảnh chụp: $error');
      debugPrintStack(stackTrace: stackTrace);

      if (!mounted) return;

      _showPermissionMessage(
        'Không thể mở camera hoặc đọc ảnh chụp. Vui lòng thử lại.',
      );
    } finally {
      _isOpeningCamera = false;
      if (mounted && _isRecognizing) {
        setState(() {
          _isRecognizing = false;
        });
      }
    }
  }

  Future<void> _recognizeImage(Uint8List imageBytes) async {
    final loader = ModelLoader();
    OrtSession? session;

    // Giữ kết quả để mở màn hình sau khi giải phóng tài nguyên mô hình.
    PreparedImage? previewImage;
    var previewDetections = <Candidate>[];
    var previewLabels = <String>[];

    try {
      // Tiền xử lý: nhận dữ liệu tensor, ảnh hiển thị và thông tin letterbox
      final preprocessor = ImagePreprocessor();
      final prepared = preprocessor.prepare(imageBytes);
      final inputData = prepared.inputData;

      final info = prepared.letterbox;

      debugPrint(
        'Kích thước ảnh gốc: ${info.originalWidth} x ${info.originalHeight}',
      );
      debugPrint(
        'Kích thước ảnh sau khi đổi kích thước: ${info.resizedWidth} x ${info.resizedHeight}',
      );
      debugPrint('Phần đệm: trái=${info.padLeft}, trên=${info.padTop}');
      debugPrint('Số phần tử tensor đầu vào: ${inputData.length}');

      // Đọc nhãn theo đúng thứ tự class ID của mô hình.
      final labelsText = await rootBundle.loadString(
        'assets/models/labels.json',
      );

      final labels = List<String>.from(jsonDecode(labelsText) as List);

      if (labels.length != OutputDecoder.classCount) {
        throw const FormatException('Số lượng nhãn không khớp với mô hình');
      }

      // Nạp mô hình và tạo tensor đầu vào.
      session = await loader.load();

      final inputTensor = await OrtValue.fromList(inputData, [1, 3, 640, 640]);

      try {
        final outputs = await session.run({'images': inputTensor});

        try {
          final output = outputs['output0'];

          if (output == null) {
            throw StateError('Mô hình không trả về đầu ra output0');
          }

          debugPrint('Kích thước tensor đầu ra: ${output.shape}');

          final rawOutput = await output.asFlattenedList();

          // Giải mã và loại khung trùng theo lớp.
          final candidates = OutputDecoder().decode(rawOutput);
          final detections = DetectionNms().apply(candidates);

          debugPrint('Số khung ứng viên trước NMS: ${candidates.length}');
          debugPrint('Số khung phát hiện sau NMS: ${detections.length}');

          for (final detection in detections.take(10)) {
            debugPrint(
              'Mã lớp: ${detection.classId}, '
              'độ tin cậy: ${detection.confidence.toStringAsFixed(4)}, '
              'tọa độ khung: ['
              '${detection.left.toStringAsFixed(1)}, '
              '${detection.top.toStringAsFixed(1)}, '
              '${detection.right.toStringAsFixed(1)}, '
              '${detection.bottom.toStringAsFixed(1)}'
              ']',
            );
          }

          // Lưu dữ liệu Dart để màn hình kết quả sử dụng.
          previewImage = prepared;
          previewDetections = List<Candidate>.unmodifiable(detections);
          previewLabels = List<String>.unmodifiable(labels);
        } finally {
          // Giải phóng mọi tensor đầu ra, kể cả khi giải mã gặp lỗi.
          for (final tensor in outputs.values) {
            await tensor.dispose();
          }
        }
      } finally {
        // Tensor đầu vào được giải phóng sau các tensor đầu ra.
        await inputTensor.dispose();
      }
    } catch (error, stackTrace) {
      debugPrint('Không thể nhận diện động vật: $error');
      debugPrintStack(stackTrace: stackTrace);
      return;
    } finally {
      await session?.close();
    }

    //Chỉ điều hướng sau khi tensor và session đã được giải phóng.
    final image = previewImage;

    if (!mounted) {
      return;
    }

    setState(() {
      _isRecognizing = false;
    });

    await Navigator.of(context).push<void>(
      MaterialPageRoute(
        builder: (_) => RecognitionResultScreen(
          image: image,
          detections: previewDetections,
          labels: previewLabels,
        ),
      ),
    );
  }

  void _selectTab(int index) {
    if (_tab != index) setState(() => _tab = index);
  }

  @override
  Widget build(BuildContext context) {
    final page = Scaffold(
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
    return PopScope(
      canPop: !_isRecognizing,
      // phủ toàn bộ màn hình, bao gồm navigation
      child: Stack(
        fit: StackFit.expand,
        children: [
          page,

          if (_isRecognizing) ...[
            const ModalBarrier(dismissible: false, color: Color(0x66000000)), // làm tối nền
            Center(
              child: Material(
                color: AppColors.paper,
                borderRadius: BorderRadius.circular(16),
                child: const Padding(
                  padding: EdgeInsets.symmetric(horizontal: 32, vertical: 24),
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      CircularProgressIndicator(
                        color: AppColors.forest,
                        semanticsLabel: 'Đang nhận diện ảnh',
                      ),
                      SizedBox(height: 16),
                      Text(
                        'Đang nhận diện ảnh…',
                        style: TextStyle(color: AppColors.forest, fontSize: 16),
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ],
        ],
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
