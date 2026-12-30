import 'package:flutter/foundation.dart' show compute;
import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import 'dart:async';
import 'dart:convert';

import '../../app/theme/app_theme.dart';
import '../auth/auth_provider.dart';
import '../diary/diary_detail_screen.dart';
import '../diary/diary_repository.dart';
import '../diary/diary_screen.dart';
import '../field_map/density_map_repository.dart';
import '../field_map/density_map_screen.dart';
import '../notifications/notification_repository.dart';
import '../notifications/notifications_screen.dart';
import '../profile/widgets/profile_avatar.dart';
import '../submissions/submission_repository.dart';
import '../submissions/submissions_screen.dart';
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
import '../recognition/capture_location.dart';
import '../recognition/prepared_image.dart';
import '../recognition/recognition_result_screen.dart';

import 'package:permission_handler/permission_handler.dart';
import 'package:image_picker/image_picker.dart';

const _forest = AppColors.forest;

PreparedImage _prepareCameraImage(Uint8List bytes) =>
    ImagePreprocessor().prepare(bytes);

class HomeScreen extends StatefulWidget {
  const HomeScreen({
    super.key,
    required this.onEditProfile,
    required this.wiki,
    required this.submissions,
    required this.diary,
    required this.densityMap,
    required this.notifications,
    required this.onLogout,
  });

  final VoidCallback onLogout;
  final VoidCallback onEditProfile;
  final WikiRepository wiki;
  final SubmissionRepository submissions;
  final DiaryRepository diary;
  final DensityMapRepository densityMap;
  final NotificationRepository notifications;

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> with WidgetsBindingObserver {
  int _tab = 0;
  bool _isOpeningCamera = false;
  final ImagePicker _imagePicker = ImagePicker();
  bool _isRecognizing = false;

  int _unreadCount = 0;
  int _countRequest = 0;
  bool _notificationsOpen = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) unawaited(_loadUnreadCount());
    });
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed && !_notificationsOpen) {
      unawaited(_loadUnreadCount());
    }
  }

  Future<void> _loadUnreadCount() async {
    final auth = context.read<AuthProvider>();
    final session = await auth.ensureFreshSession();
    if (!mounted) return;
    if (session == null) return;
    final request = ++_countRequest;
    try {
      final count = await widget.notifications.unreadCount(session);
      if (mounted &&
          request == _countRequest &&
          auth.ownsToken(session.accessToken)) {
        setState(() => _unreadCount = count);
      }
    } on NotificationRequestException catch (error) {
      if (mounted && error.status == 401) {
        auth.requireSignIn(session.accessToken);
      }
    } catch (_) {
      // Giữ số chưa đọc gần nhất khi mất kết nối hoặc phản hồi không hợp lệ.
    }
  }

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
    final count = _unreadCount;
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
    if (_notificationsOpen) return;
    _notificationsOpen = true;
    // Ưu tiên số từ danh sách hoặc xác nhận đọc nếu request cũ còn đang chạy.
    _countRequest++;
    try {
      await Navigator.of(context).push<void>(
        MaterialPageRoute(
          builder: (_) => NotificationsScreen(
            repository: widget.notifications,
            diary: widget.diary,
            submissions: widget.submissions,
            wiki: widget.wiki,
            onUnreadCount: (count) {
              if (!mounted) return;
              _countRequest++;
              setState(() => _unreadCount = count);
            },
          ),
        ),
      );
    } finally {
      _notificationsOpen = false;
    }
  }

  void _openDensityMap() {
    Navigator.of(context).push<void>(
      MaterialPageRoute(
        builder: (_) =>
            DensityMapScreen(repository: widget.densityMap, wiki: widget.wiki),
      ),
    );
  }

  void _showPermissionMessage(String message, {bool canOpenSettings = false}) {
    final messenger = ScaffoldMessenger.of(context);
    // Xóa thông báo cũ để chụp nhiều lần không bị xếp hàng
    messenger.clearSnackBars();
    messenger.showSnackBar(
      SnackBar(
        content: Text(message),
        // Thông báo có nút mặc định không tự tắt, nên phải đặt false
        persist: false,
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
    final owner = context.read<AuthProvider>().session?.userId;
    _isOpeningCamera = true;
    try {
      final cameraStatus = await Permission.camera.request();

      if (!mounted) return;
      // Kiểm tra quyền camera
      if (!cameraStatus.isGranted) {
        _showPermissionMessage(
          'Cần quyền truy cập camera để chụp ảnh. '
          'Vui lòng cấp quyền trong phần Cài đặt.',
          canOpenSettings: cameraStatus.isPermanentlyDenied,
        );
        return;
      }
      // Kiểm tra quyền vị trí (tùy chọn)
      final locationStatus = await Permission.locationWhenInUse.request();

      if (!mounted) return;

      if (!locationStatus.isGranted) {
        _showPermissionMessage(
          'Không lấy được vị trí. Bạn vẫn có thể chụp và gửi '
          'không kèm vị trí.',
          canOpenSettings: locationStatus.isPermanentlyDenied,
        );
      }

      debugPrint('Quyền truy cập camera: $cameraStatus');
      debugPrint('Quyền truy cập vị trí: $locationStatus');
      final openedAt = DateTime.now();
      final XFile? photo = await _imagePicker.pickImage(
        source: ImageSource.camera,
        preferredCameraDevice: CameraDevice.rear,
      );

      if (!mounted) return;

      // Người dùng quay lại mà không xác nhận ảnh.

      if (photo == null) {
        debugPrint('Người dùng đã hủy chụp ảnh.');
        return;
      }

      final receivedAt = DateTime.now();
      final location = locationStatus.isGranted
          ? CaptureLocation.read()
          : Future<Map<String, Object?>?>.value();

      // Hiện trạng thái xử lý sau khi người dùng xác nhận ảnh
      setState(() {
        _isRecognizing = true;
      });

      // Cho Flutter vẽ trạng thái chờ trước khi xử lý ảnh
      await WidgetsBinding.instance.endOfFrame;

      if (!mounted) return;
      final Uint8List imageBytes = await photo.readAsBytes();
      var capturedAt = receivedAt;
      try {
        final modifiedAt = await photo.lastModified();
        if (!modifiedAt.isBefore(openedAt) && !modifiedAt.isAfter(receivedAt)) {
          capturedAt = modifiedAt;
        }
      } catch (_) {
        // Dùng lúc camera trả ảnh nếu tệp không cung cấp thời gian ghi.
      }

      if (!mounted) return;
      await _recognizeImage(
        imageBytes,
        owner: owner,
        capturedAt: capturedAt,
        location: location,
      );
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

  Future<void> _recognizeImage(
    Uint8List imageBytes, {
    required String? owner,
    required DateTime capturedAt,
    required Future<Map<String, Object?>?> location,
  }) async {
    final loader = ModelLoader();
    OrtSession? session;

    // Giữ kết quả để mở màn hình sau khi giải phóng tài nguyên mô hình.
    PreparedImage? previewImage;
    var previewDetections = <Candidate>[];
    var previewLabels = <String>[];
    late final String modelVersion;

    try {
      // Tiền xử lý: nhận dữ liệu tensor, ảnh hiển thị và thông tin letterbox
      final prepared = await compute(_prepareCameraImage, imageBytes);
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
      final modelInfo = jsonDecode(
        await rootBundle.loadString('assets/models/model_info.json'),
      ) as Map;
      modelVersion = modelInfo['modelVersion'] as String;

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
      if (mounted) {
        _showPermissionMessage(
          'Không thể xử lý ảnh nhận diện. Vui lòng thử lại.',
        );
      }
      return;
    } finally {
      await session?.close();
    }

    //Chỉ điều hướng sau khi tensor và session đã được giải phóng.
    final image = previewImage;
    final captureLocation = await location;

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
          owner: owner,
          capturedAt: capturedAt,
          modelVersion: modelVersion,
          location: captureLocation,
          submissions: widget.submissions,
          wiki: widget.wiki,
        ),
      ),
    );
  }

  void _openSubmissions() {
    final owner = context.read<AuthProvider>().session?.userId;
    if (owner == null) {
      _showPermissionMessage(
        'Chưa xác định được tài khoản. Vui lòng đăng nhập lại.',
      );
      return;
    }
    Navigator.of(context).push<void>(
      MaterialPageRoute(
        builder: (_) => SubmissionsScreen(
          repository: widget.submissions,
          wiki: widget.wiki,
          owner: owner,
        ),
      ),
    );
  }

  void _openDiaryEntry(DiaryEntry entry) {
    final owner = context.read<AuthProvider>().session?.userId;
    if (owner == null) return;
    Navigator.of(context).push<void>(
      MaterialPageRoute(
        builder: (_) => DiaryDetailScreen(
          owner: owner,
          entry: entry,
          repository: widget.diary,
          wiki: widget.wiki,
          submissions: widget.submissions,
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
                    child: switch (_tab) {
                      1 => WikiScreen(
                        key: const ValueKey('wiki'),
                        repository: widget.wiki,
                      ),
                      2 => DiaryScreen(
                        key: const ValueKey('diary'),
                        repository: widget.diary,
                        onOpenEntry: _openDiaryEntry,
                      ),
                      _ => ListView(
                        key: ValueKey(_tab),
                        padding: const EdgeInsets.fromLTRB(20, 24, 20, 28),
                        children: _pageContent(),
                      ),
                    },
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
            const ModalBarrier(
              dismissible: false,
              color: Color(0x66000000),
            ), // làm tối nền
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
      case 3:
        return [
          Tooltip(
            message: 'Chỉnh sửa hồ sơ',
            child: Material(
              color: AppColors.surface,
              borderRadius: BorderRadius.circular(14),
              clipBehavior: Clip.antiAlias,
              child: InkWell(
                onTap: widget.onEditProfile,
                child: Padding(
                  padding: const EdgeInsets.all(20),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      _profileAvatar(radius: 25),
                      const SizedBox(height: 12),
                      Text(
                        name.isEmpty ? 'Cá nhân' : name,
                        style: HomeStyles.heading,
                      ),
                      const SizedBox(height: 8),
                      const Wrap(
                        spacing: 6,
                        crossAxisAlignment: WrapCrossAlignment.center,
                        children: [
                          Icon(
                            Icons.edit_outlined,
                            size: 18,
                            color: AppColors.leaf,
                          ),
                          Text(
                            'Chỉnh sửa hồ sơ',
                            style: TextStyle(color: AppColors.leaf),
                          ),
                        ],
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ),
          const SizedBox(height: 16),
          HomeActionTile(
            title: 'Đóng góp của tôi',
            subtitle: 'Xem ảnh, trạng thái và lý do từ chối',
            icon: Icons.outbox_outlined,
            onTap: _openSubmissions,
          ),
          const SizedBox(height: 16),
          TextButton.icon(
            onPressed: widget.onLogout,
            icon: const Icon(Icons.logout),
            label: const Text('Đăng xuất'),
          ),
        ];
      default:
        return [
          HomeOverview(
            displayName: name,
            onOpenMap: _openDensityMap,
            onSelectTab: _selectTab,
            recentDiary: DiaryRecent(
              repository: widget.diary,
              onOpenEntry: _openDiaryEntry,
            ),
          ),
        ];
    }
  }
}
