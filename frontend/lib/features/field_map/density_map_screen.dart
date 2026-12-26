import 'dart:async';

import 'package:flutter_map/flutter_map.dart';
import 'package:latlong2/latlong.dart';
import 'package:material_ui/material_ui.dart';
import 'package:permission_handler/permission_handler.dart';
import 'package:provider/provider.dart';

import '../../app/theme/app_theme.dart';
import '../auth/auth_provider.dart';
import '../recognition/capture_location.dart';
import '../wiki/wiki_detail_screen.dart';
import '../wiki/wiki_repository.dart';
import '../wiki/wiki_thumbnail.dart';
import 'density_map_repository.dart';

enum _Period {
  all('Thời gian'),
  days30('30 ngày'),
  days90('90 ngày'),
  custom('Tùy chọn');

  const _Period(this.label);
  final String label;
}

class DensityMapScreen extends StatefulWidget {
  const DensityMapScreen({
    super.key,
    required this.repository,
    required this.wiki,
  });

  final DensityMapRepository repository;
  final WikiRepository wiki;

  @override
  State<DensityMapScreen> createState() => _DensityMapScreenState();
}

class _DensityMapScreenState extends State<DensityMapScreen> {
  final _map = MapController();
  final _sheet = DraggableScrollableController();
  MapRegions? _result;
  MapRegion? _selected;
  MapSummary? _detail;
  MapSpecies? _species;
  List<MapSpecies>? _catalog;
  LatLng? _position;
  MapBounds? _bounds;
  DateTimeRange? _dates;
  _Period _period = _Period.all;
  bool _mine = false;
  bool _mapReady = false;
  bool _moved = false;
  bool _loading = false;
  bool _loadingDetail = false;
  bool _locating = false;
  bool _loadingCatalog = false;
  String? _error;
  String? _detailError;
  int _searchVersion = 0;
  int _detailVersion = 0;

  @override
  void initState() {
    super.initState();
    unawaited(_load());
  }

  @override
  void dispose() {
    _map.dispose();
    _sheet.dispose();
    super.dispose();
  }

  String _date(DateTime date) => [
    date.year,
    date.month.toString().padLeft(2, '0'),
    date.day.toString().padLeft(2, '0'),
  ].join('-');

  // Các mốc ngày của API theo giờ Việt Nam, kể cả khi thiết bị ở múi giờ khác.
  DateTime get _today => DateTime.now().toUtc().add(const Duration(hours: 7));

  Map<String, String> get _filter => {
    if (_species case final species?) 'speciesId': species.id,
    if (_mine) 'mine': 'true',
    if (_dates case final dates?) 'fromDate': _date(dates.start),
    if (_dates case final dates?) 'toDate': _date(dates.end),
    if (_bounds case final bounds?) ...bounds.query,
  };

  String _errorMessage(Object error, AuthProvider auth, String token) {
    if (error is MapDensityRequestException) {
      if (error.status == 401) auth.requireSignIn(token);
      return error.message;
    }
    return 'Chưa tải được ghi nhận. Vui lòng thử lại.';
  }

  Future<void> _load({bool clear = false}) async {
    final auth = context.read<AuthProvider>();
    final session = await auth.ensureFreshSession();
    if (!mounted) return;
    if (session == null) return;
    final version = ++_searchVersion;
    final firstLoad = version == 1;
    ++_detailVersion;
    setState(() {
      _loading = true;
      _error = null;
      _selected = null;
      _detail = null;
      _detailError = null;
      _loadingDetail = false;
      if (clear) _result = null;
    });
    try {
      final data = await widget.repository.regions(session, _filter);
      if (!mounted ||
          version != _searchVersion ||
          !auth.ownsToken(session.accessToken)) {
        return;
      }
      setState(() => _result = data);
      if (firstLoad && data.regions.isNotEmpty) {
        WidgetsBinding.instance.addPostFrameCallback((_) {
          if (!mounted || !_mapReady || _moved || version != _searchVersion) {
            return;
          }
          _map.fitCamera(
            CameraFit.coordinates(
              coordinates: data.regions
                  .map((region) => LatLng(region.latitude, region.longitude))
                  .toList(),
              maxZoom: 10,
              padding: const EdgeInsets.fromLTRB(40, 36, 40, 95),
            ),
          );
        });
      }
    } catch (error) {
      if (!mounted ||
          version != _searchVersion ||
          !auth.ownsToken(session.accessToken)) {
        return;
      }
      final message = _errorMessage(error, auth, session.accessToken);
      setState(() {
        _error = message;
        if (error is MapDensityRequestException && error.status == 403) {
          _result = null;
        }
      });
    } finally {
      if (mounted && version == _searchVersion) {
        setState(() => _loading = false);
      }
    }
  }

  Future<void> _selectRegion(MapRegion region) async {
    final auth = context.read<AuthProvider>();
    final session = await auth.ensureFreshSession();
    if (!mounted) return;
    if (session == null || _loading) return;
    final version = ++_detailVersion;
    setState(() {
      _selected = region;
      _detail = null;
      _detailError = null;
      _loadingDetail = true;
    });
    if (_sheet.isAttached && _sheet.size < .42) {
      unawaited(
        _sheet.animateTo(
          .42,
          duration: const Duration(milliseconds: 240),
          curve: Curves.easeOut,
        ),
      );
    }
    try {
      final detail = await widget.repository.region(
        session,
        region.id,
        _filter,
      );
      if (!mounted ||
          version != _detailVersion ||
          !auth.ownsToken(session.accessToken)) {
        return;
      }
      setState(() => _detail = detail);
    } catch (error) {
      if (!mounted ||
          version != _detailVersion ||
          !auth.ownsToken(session.accessToken)) {
        return;
      }
      final message = _errorMessage(error, auth, session.accessToken);
      setState(() => _detailError = message);
    } finally {
      if (mounted && version == _detailVersion) {
        setState(() => _loadingDetail = false);
      }
    }
  }

  void _clearRegion() {
    ++_detailVersion;
    setState(() {
      _selected = null;
      _detail = null;
      _detailError = null;
      _loadingDetail = false;
    });
  }

  Future<void> _chooseSpecies() async {
    final auth = context.read<AuthProvider>();
    final session = await auth.ensureFreshSession();
    if (!mounted) return;
    if (session == null || _loadingCatalog) return;
    if (_catalog == null) {
      setState(() => _loadingCatalog = true);
      try {
        final species = await widget.repository.species(session);
        if (!mounted || !auth.ownsToken(session.accessToken)) {
          return;
        }
        setState(() => _catalog = species);
      } catch (error) {
        if (mounted && auth.ownsToken(session.accessToken)) {
          _notice(_errorMessage(error, auth, session.accessToken));
        }
        return;
      } finally {
        if (mounted) setState(() => _loadingCatalog = false);
      }
    }
    if (!mounted) return;
    final selection = await showModalBottomSheet<String>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (context) => FractionallySizedBox(
        heightFactor: .65,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(16, 12, 16, 24),
          children: [
            ListTile(
              contentPadding: const EdgeInsets.symmetric(horizontal: 12),
              title: const Text('Tất cả loài'),
              onTap: () => Navigator.pop(context, ''),
            ),
            if (_catalog!.isNotEmpty)
              const Divider(height: 16, color: AppColors.divider),
            for (final species in _catalog!)
              ListTile(
                contentPadding: const EdgeInsets.symmetric(
                  horizontal: 12,
                  vertical: 6,
                ),
                leading: _thumbnail(species),
                title: Text(species.name),
                selected: species.id == _species?.id,
                onTap: () => Navigator.pop(context, species.id),
              ),
          ],
        ),
      ),
    );
    if (!mounted || selection == null || !auth.ownsToken(session.accessToken)) {
      return;
    }
    setState(
      () => _species = _catalog!
          .where((item) => item.id == selection)
          .firstOrNull,
    );
    unawaited(_load(clear: true));
  }

  Future<void> _choosePeriod() async {
    final period = await showModalBottomSheet<_Period>(
      context: context,
      useSafeArea: true,
      builder: (context) => ListView(
        shrinkWrap: true,
        children: [
          for (final period in _Period.values)
            ListTile(
              title: Text(
                period == _Period.all ? 'Tất cả thời gian' : period.label,
              ),
              selected: period == _period,
              onTap: () => Navigator.pop(context, period),
            ),
        ],
      ),
    );
    if (!mounted || period == null) return;
    final vietnamNow = _today;
    final today = DateTime(vietnamNow.year, vietnamNow.month, vietnamNow.day);
    DateTimeRange? dates;
    if (period == _Period.custom) {
      dates = await showDateRangePicker(
        context: context,
        firstDate: DateTime(1900),
        lastDate: today,
        initialDateRange: _dates,
      );
      if (!mounted || dates == null) return;
    } else if (period != _Period.all) {
      final days = period == _Period.days30 ? 30 : 90;
      dates = DateTimeRange(
        start: DateTime(today.year, today.month, today.day - days + 1),
        end: today,
      );
    }
    setState(() {
      _period = period;
      _dates = dates;
    });
    unawaited(_load(clear: true));
  }

  void _notice(String text) =>
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));

  Future<void> _locate() async {
    if (_locating || !_mapReady) return;
    setState(() => _locating = true);
    try {
      final permission = await Permission.locationWhenInUse.request();
      if (!mounted) return;
      if (!permission.isGranted) {
        _notice('Bạn có thể tiếp tục khám phá khi chưa cấp quyền vị trí.');
        return;
      }
      final location = await CaptureLocation.read();
      if (!mounted) return;
      if (location == null) {
        _notice('Chưa lấy được vị trí thiết bị.');
        return;
      }
      final point = LatLng(
        (location['latitude'] as num).toDouble(),
        (location['longitude'] as num).toDouble(),
      );
      setState(() {
        _position = point;
        _moved = true;
      });
      _map.move(point, 11);
    } catch (_) {
      if (mounted) _notice('Chưa lấy được vị trí thiết bị.');
    } finally {
      if (mounted) setState(() => _locating = false);
    }
  }

  void _searchHere() {
    if (!_mapReady) return;
    final visible = _map.camera.visibleBounds;
    setState(() {
      _bounds = MapBounds(
        visible.south,
        visible.west,
        visible.north,
        visible.east,
      );
      _moved = false;
    });
    unawaited(_load(clear: true));
  }

  void _openWiki(MapSpecies species) {
    final article = widget.wiki.openForSubmission(species.id);
    Navigator.of(context).push<void>(
      MaterialPageRoute(
        builder: (_) => WikiDetailScreen(
          repository: widget.wiki,
          speciesId: species.id,
          articleRequest: article,
        ),
      ),
    );
  }

  Widget _thumbnail(MapSpecies species) => WikiThumbnail(
    key: ValueKey((species.id, species.coverUrl)),
    repository: widget.wiki,
    path: species.coverUrl ?? '',
    revision: widget.wiki.revision,
  );

  @override
  Widget build(BuildContext context) {
    final selected = _selected;
    final summary = selected == null ? _result?.summary : _detail;
    return Scaffold(
      appBar: AppBar(
        title: const Text('Khám phá bản đồ'),
        actions: [
          IconButton(
            tooltip: 'Làm mới ghi nhận',
            onPressed: _loading ? null : () => _load(),
            icon: const Icon(Icons.refresh),
          ),
        ],
      ),
      body: SafeArea(
        child: Column(
          children: [
            _filters(),
            Expanded(
              child: Stack(
                fit: StackFit.expand,
                children: [
                  FlutterMap(
                    mapController: _map,
                    options: MapOptions(
                      initialCenter: const LatLng(16, 107.8),
                      initialZoom: 5.5,
                      minZoom: 3,
                      maxZoom: 19,
                      onMapReady: () => _mapReady = true,
                      onPositionChanged: (_, hasGesture) {
                        if (hasGesture && !_moved) {
                          setState(() => _moved = true);
                        }
                      },
                      interactionOptions: const InteractionOptions(
                        flags: InteractiveFlag.all & ~InteractiveFlag.rotate,
                      ),
                    ),
                    children: [
                      ColorFiltered(
                        colorFilter: const ColorFilter.matrix([
                          .76,
                          .20,
                          .04,
                          0,
                          0,
                          .07,
                          .89,
                          .04,
                          0,
                          0,
                          .07,
                          .20,
                          .73,
                          0,
                          0,
                          0,
                          0,
                          0,
                          1,
                          0,
                        ]),
                        child: TileLayer(
                          urlTemplate:
                              'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
                          userAgentPackageName:
                              'org.vnwildlife.vn_wildlife_frontend',
                        ),
                      ),
                      MarkerLayer(
                        markers: [
                          for (final region
                              in _result?.regions ?? const <MapRegion>[])
                            Marker(
                              point: LatLng(region.latitude, region.longitude),
                              width: 48,
                              height: 48,
                              child: _regionMarker(
                                region,
                                selected?.id == region.id,
                              ),
                            ),
                          if (_position case final point?)
                            Marker(
                              point: point,
                              width: 19,
                              height: 19,
                              child: Semantics(
                                label: 'Vị trí thiết bị của bạn',
                                child: const DecoratedBox(
                                  decoration: BoxDecoration(
                                    color: Colors.blue,
                                    shape: BoxShape.circle,
                                    border: Border.fromBorderSide(
                                      BorderSide(color: Colors.white, width: 2),
                                    ),
                                  ),
                                ),
                              ),
                            ),
                        ],
                      ),
                    ],
                  ),
                  if (_loading)
                    const Positioned(
                      top: 0,
                      left: 0,
                      right: 0,
                      child: LinearProgressIndicator(),
                    ),
                  const Positioned(
                    top: 4,
                    right: 0,
                    child: IgnorePointer(
                      child: ColoredBox(
                        color: AppColors.surface,
                        child: Padding(
                          padding: EdgeInsets.symmetric(horizontal: 6),
                          child: Text(
                            '© OpenStreetMap contributors',
                            style: TextStyle(fontSize: 11),
                          ),
                        ),
                      ),
                    ),
                  ),
                  Positioned(
                    right: 12,
                    top: 24,
                    child: FloatingActionButton.small(
                      heroTag: null,
                      tooltip: 'Vị trí của tôi',
                      onPressed: _locating ? null : _locate,
                      child: _locating
                          ? const SizedBox.square(
                              dimension: 18,
                              child: CircularProgressIndicator(strokeWidth: 2),
                            )
                          : const Icon(Icons.my_location),
                    ),
                  ),
                  if (_moved)
                    Positioned(
                      left: 12,
                      right: 64,
                      top: 24,
                      child: Align(
                        alignment: Alignment.topCenter,
                        child: FilledButton.tonal(
                          onPressed: _searchHere,
                          child: const Text('Tìm trong khu vực này'),
                        ),
                      ),
                    ),
                  DraggableScrollableSheet(
                    controller: _sheet,
                    initialChildSize: .23,
                    minChildSize: .18,
                    maxChildSize: .84,
                    builder: (context, controller) => Material(
                      color: AppColors.surface,
                      elevation: 4,
                      borderRadius: const BorderRadius.vertical(
                        top: Radius.circular(22),
                      ),
                      clipBehavior: Clip.antiAlias,
                      child: ListView(
                        controller: controller,
                        padding: const EdgeInsets.fromLTRB(16, 7, 16, 18),
                        children: [
                          Center(
                            child: Container(
                              width: 32,
                              height: 4,
                              decoration: BoxDecoration(
                                color: AppColors.fieldOutline,
                                borderRadius: BorderRadius.circular(4),
                              ),
                            ),
                          ),
                          if (selected != null)
                            ListTile(
                              contentPadding: EdgeInsets.zero,
                              title: const Text('Vùng đang chọn'),
                              trailing: IconButton(
                                tooltip: 'Bỏ chọn vùng',
                                onPressed: _clearRegion,
                                icon: const Icon(Icons.close),
                              ),
                            ),
                          if (summary != null) ...[
                            Text(
                              [
                                '${summary.count} lượt ghi nhận',
                                '${summary.speciesCount} loài',
                              ].join(' · '),
                              style: Theme.of(context).textTheme.titleMedium,
                            ),
                            if (summary.count == 0)
                              const Text('Chưa có ghi nhận phù hợp.'),
                            if (selected != null && summary.latest != null)
                              Text(
                                'Ghi nhận gần nhất ${_date(summary.latest!.toUtc().add(const Duration(hours: 7)))}',
                              ),
                          ] else if (selected != null)
                            Text('${selected.count} lượt ghi nhận')
                          else
                            Text(
                              _loading
                                  ? 'Đang tải ghi nhận…'
                                  : 'Ghi nhận trong khu vực',
                            ),
                          if (_loadingDetail) const LinearProgressIndicator(),
                          if ((_detailError ?? _error) case final message?)
                            ListTile(
                              contentPadding: EdgeInsets.zero,
                              title: Text(message),
                              trailing: TextButton(
                                onPressed: selected == null
                                    ? () => _load()
                                    : () => _selectRegion(selected),
                                child: const Text('Thử lại'),
                              ),
                            ),
                          for (final species
                              in summary?.species ?? const <MapSpecies>[])
                            ListTile(
                              contentPadding: EdgeInsets.zero,
                              leading: _thumbnail(species),
                              title: Text(species.name),
                              subtitle: Text('${species.count} lượt ghi nhận'),
                              trailing: const Icon(Icons.chevron_right),
                              onTap: () => _openWiki(species),
                            ),
                        ],
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _filters() => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      Padding(
        padding: const EdgeInsets.symmetric(horizontal: 12),
        child: OutlinedButton(
          onPressed: _loadingCatalog ? null : _chooseSpecies,
          child: Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              Expanded(
                child: Text(
                  _species?.name ?? 'Tất cả loài',
                  overflow: TextOverflow.ellipsis,
                ),
              ),
              const Icon(Icons.expand_more, size: 18),
            ],
          ),
        ),
      ),
      SingleChildScrollView(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 4),
        child: Row(
          spacing: 8,
          children: [
            ChoiceChip(
              label: const Text('Tất cả ghi nhận'),
              selected: !_mine,
              onSelected: (_) => _setMine(false),
            ),
            ChoiceChip(
              label: const Text('Của tôi'),
              selected: _mine,
              onSelected: (_) => _setMine(true),
            ),
            FilterChip(
              label: Text(
                _period == _Period.custom && _dates != null
                    ? '${_date(_dates!.start)} – ${_date(_dates!.end)}'
                    : _period.label,
              ),
              selected: _dates != null,
              onSelected: (_) => _choosePeriod(),
            ),
            if (_species != null || _mine || _dates != null)
              ActionChip(
                label: const Text('Xóa bộ lọc'),
                onPressed: () {
                  setState(() {
                    _species = null;
                    _mine = false;
                    _period = _Period.all;
                    _dates = null;
                  });
                  unawaited(_load(clear: true));
                },
              ),
          ],
        ),
      ),
    ],
  );

  void _setMine(bool mine) {
    if (mine == _mine) return;
    setState(() => _mine = mine);
    unawaited(_load(clear: true));
  }

  Widget _regionMarker(MapRegion region, bool selected) => Semantics(
    button: true,
    selected: selected,
    label: 'Vùng có ${region.count} lượt ghi nhận',
    child: Material(
      color: selected
          ? AppColors.forest
          : AppColors.leaf.withValues(alpha: .82),
      shape: CircleBorder(
        side: BorderSide(
          color: selected ? Colors.white : AppColors.forest,
          width: selected ? 3 : 1,
        ),
      ),
      child: InkWell(
        customBorder: const CircleBorder(),
        onTap: () => _selectRegion(region),
        child: Center(
          child: FittedBox(
            fit: BoxFit.scaleDown,
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 6),
              child: Text(
                region.count.toString(),
                style: const TextStyle(
                  color: Colors.white,
                  fontWeight: FontWeight.w700,
                ),
              ),
            ),
          ),
        ),
      ),
    ),
  );
}
