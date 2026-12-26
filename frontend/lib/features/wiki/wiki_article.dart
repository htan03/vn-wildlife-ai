class WikiArticle {
  WikiArticle(this.fields, {required this.hasDetails}) {
    if (fields['active'] != true ||
        text('id').isEmpty ||
        text('displayName').isEmpty ||
        text('updatedAt').isEmpty) {
      throw const FormatException('Bài Wiki không hợp lệ.');
    }
  }

  final Map<String, dynamic> fields;
  final bool hasDetails;

  String text(String key) =>
      fields[key] is String ? (fields[key] as String).trim() : '';

  List<String> items(String key) {
    final value = fields[key];
    return value is List ? value.whereType<String>().toList() : const [];
  }

  String get id => text('id');
  String get name => text('displayName');
  String get version => text('updatedAt');

  String get conservationLabel =>
      const {
        'NE': 'Chưa đánh giá (NE)',
        'DD': 'Thiếu dữ liệu (DD)',
        'LC': 'Ít quan tâm (LC)',
        'NT': 'Sắp bị đe dọa (NT)',
        'VU': 'Sắp nguy cấp (VU)',
        'EN': 'Nguy cấp (EN)',
        'CR': 'Cực kỳ nguy cấp (CR)',
        'EW': 'Tuyệt chủng ngoài tự nhiên (EW)',
        'EX': 'Tuyệt chủng (EX)',
      }[text('conservationStatus')] ??
      'Chưa có thông tin';

  bool get isThreatened =>
      const {'VU', 'EN', 'CR'}.contains(text('conservationStatus'));

  List<String> get hazardLabels => items('hazardTags')
      .map(
        (tag) =>
            const {
              'VENOM': 'Có độc',
              'BITE': 'Cắn',
              'SCRATCH': 'Cào',
              'DEFENSIVE_ATTACK': 'Tấn công tự vệ',
            }[tag] ??
            tag,
      )
      .toList();

  String get dangerLabel =>
      const {
        'YES': 'Có nguy hiểm',
        'NO': 'Không ghi nhận nguy hiểm',
        'UNKNOWN': 'Chưa xác định',
      }[text('dangerStatus')] ??
      '';
  String get group =>
      const {
        'MAMMAL': 'Thú',
        'BIRD': 'Chim',
        'REPTILE': 'Bò sát',
        'AMPHIBIAN': 'Lưỡng cư',
        'FISH': 'Cá',
        'INSECT': 'Côn trùng',
        'OTHER': 'Nhóm khác',
      }[text('animalGroup')] ??
      'Chưa phân loại';
}
