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
  
  String text(String key) => fields[key] is String ? (fields[key] as String).trim() : '';
  
  List<String> items(String key) {
    final value = fields[key];
    return value is List ? value.whereType<String>().toList() : const [];
  }

  String get id => text('id');
  String get name => text('displayName');
  String get version => text('updatedAt');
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
