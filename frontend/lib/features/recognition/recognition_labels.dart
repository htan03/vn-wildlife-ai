const recognitionDisplayNames = <String, String>{
  'Bo_Rua_7_Cham': 'Bọ rùa 7 chấm',
  'Boi_Ca_Thuong': 'Bói cá thường',
  'Buom_Khe': 'Bướm khế',
  'Cheo_Cheo': 'Cheo cheo',
  'Ech_Reu': 'Ếch rêu',
  'Ga_So_Nguc_Vay': 'Gà so ngực vảy',
  'Hac_Co_Trang': 'Hạc cổ trắng',
  'Hong_Hoang': 'Hồng hoàng',
  'Khi_Duoi_Dai': 'Khỉ đuôi dài',
  'Ky_Da_Hoa': 'Kỳ đà hoa',
  'Ran_Cap_Nia': 'Rắn cạp nia nam',
  'Ran_Luc': 'Rắn lục đuôi đỏ',
  'Rua_Nui_Vang': 'Rùa núi vàng',
  'Soc_Bung_Do': 'Sóc bụng đỏ',
  'Te_Te_Java': 'Tê tê Java',
};

String recognitionDisplayName(String classCode) {
  return recognitionDisplayNames[classCode] ?? classCode;
}