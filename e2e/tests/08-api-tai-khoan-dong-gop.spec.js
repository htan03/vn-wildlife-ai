// Ca biên của API ứng dụng: tài khoản, ảnh đại diện, Wiki, gửi đóng góp, thông báo, nhật ký, bản đồ.
const { test, expect } = require('@playwright/test');
const fs = require('fs');
const { sql, motGiaTri, napLaiDuLieu, xoaDongGop } = require('../helpers/db');
const { USER01, matKhau, anh, anhNho, anhKhacNhau, tokenApp, guiDongGop } = require('../helpers/du-lieu');
const { phienAdmin, metadataDung, viTriDung, guiThang, taoPng, GIF } = require('../helpers/api');

let token;
test.beforeAll(async ({ playwright, baseURL }) => {
  napLaiDuLieu();
  const api = await playwright.request.newContext({ baseURL });
  token = await tokenApp(api, USER01);
  await api.dispose();
});
test.beforeEach(() => xoaDongGop());

// Kiểm tra mã HTTP và câu báo lỗi.
async function mongDoi(res, ma, chu) {
  const than = await res.text();
  expect(res.status(), than.slice(0, 300)).toBe(ma);
  if (chu) expect(than).toContain(chu);
}
const E107 = 'Dữ liệu đăng ký không hợp lệ';
const E111 = 'Chỉ nhận';
const E112 = '20 triệu điểm ảnh';
const E201 = 'page phải >= 0, size từ 1 đến 100';
const E301 = 'Metadata đóng góp không hợp lệ';
const E302 = 'Kiểm tra UUID, kiểu dữ liệu và hai part metadata';
const E304 = 'Mã lớp mô hình không tồn tại hoặc loài đã ngừng hiển thị';
const E314 = 'Khung nhìn cần đủ south, west, north, east và có diện tích hợp lệ.';
const E111_HONG = 'Nội dung ảnh hoặc metadata ảnh không hợp lệ';
const anhHong = () => anhNho().subarray(0, 300); // JPEG bị cắt cụt

// ---------- Đăng ký, đăng nhập ----------
test('TC-REG-23 Đăng ký thiếu mật khẩu', async ({ request }) => {
  await mongDoi(await request.post('/api/auth/register', { data: { displayName: 'An', email: 'tc.reg23@vnwildlife.test' } }), 400, E107);
  expect(motGiaTri("SELECT count(*) FROM users WHERE email = 'tc.reg23@vnwildlife.test'")).toBe('0');
});

test('TC-LOG-38 Mật khẩu đăng nhập đúng 72 byte', async ({ request }) => {
  const nd = { email: 'tc.log38@vnwildlife.test', password: 'a'.repeat(72) };
  await mongDoi(await request.post('/api/auth/register', { data: { displayName: 'An', ...nd } }), 201);
  await mongDoi(await request.post('/api/auth/login', { data: nd }), 200, 'accessToken');
});

test('TC-LOG-39 Làm mới phiên không kéo dài mốc 7 ngày', async ({ request }) => {
  const dn = await (await request.post('/api/auth/login', { data: { email: USER01, password: matKhau(USER01) } })).json();
  const ma = dn.refreshToken.split('.')[0].slice(0, 36);
  const hanCu = motGiaTri(`SELECT expires_at FROM auth_refresh_sessions WHERE id = '${ma}'`);
  const moi = await (await request.post('/api/auth/refresh', { data: { refreshToken: dn.refreshToken } })).json();
  expect(hanCu).toBeTruthy();
  const maMoi = moi.refreshToken.split('.')[0].slice(0, 36);
  expect(motGiaTri(`SELECT expires_at FROM auth_refresh_sessions WHERE id = '${maMoi}'`)).toBe(hanCu);
});

test('TC-LOG-40 Database không lưu refresh token gốc', async ({ request }) => {
  const dn = await (await request.post('/api/auth/login', { data: { email: USER01, password: matKhau(USER01) } })).json();
  const biMat = dn.refreshToken.slice(37);
  expect(biMat.length).toBeGreaterThan(10);
  expect(sql('SELECT secret_hash FROM auth_refresh_sessions').flat().join('\n')).not.toContain(biMat);
});

// ---------- Ảnh đại diện ----------
const doiAnh = (request, tep, name = 'a.jpg', mimeType = 'image/jpeg') =>
  request.put('/api/me/avatar', { headers: token, multipart: { image: { name, mimeType, buffer: tep } } });
const khoaDaiDien = () => motGiaTri(`SELECT avatar_image_key FROM users WHERE email = '${USER01}'`);

test('TC-AVA-16 Ảnh đại diện đúng 5 MB', async ({ request }) => {
  await mongDoi(await doiAnh(request, fs.readFileSync(anh('exact_5MB.jpg'))), 200);
});
for (const [ma, ten, tep, loi] of [
  ['TC-AVA-17', 'Ảnh đại diện 5.000 × 4.001 điểm ảnh', () => taoPng(5000, 4001), E112],
  ['TC-AVA-18', 'Ảnh đại diện JPEG bị hỏng', anhHong, E111_HONG]
]) {
  test(`${ma} ${ten}`, async ({ request }) => {
    await mongDoi(await doiAnh(request, anhNho()), 200);
    const cu = khoaDaiDien();
    await mongDoi(await doiAnh(request, tep()), 400, loi);
    expect(khoaDaiDien()).toBe(cu); // ảnh cũ giữ nguyên
  });
}

// ---------- Wiki ----------
const timLoai = async (request, params) => (await request.get('/api/species', { params })).json();
test('TC-WIK-29 Lọc riêng theo nhóm động vật', async ({ request }) => {
  const kq = await timLoai(request, { animalGroup: 'REPTILE', size: 100 });
  expect(String(kq.totalElements)).toBe(motGiaTri("SELECT count(*) FROM species WHERE active AND animal_group = 'REPTILE'"));
  expect(kq.content.every(x => x.animalGroup === 'REPTILE')).toBe(true);
});
test('TC-WIK-30 Tìm theo tên khoa học', async ({ request }) => {
  sql("UPDATE species SET scientific_name = 'Kiemthu khoahoc' WHERE display_name = 'Loài kiểm thử Khác'");
  const kq = await timLoai(request, { keyword: 'KIEMTHU KHOA' });
  sql("UPDATE species SET scientific_name = NULL WHERE display_name = 'Loài kiểm thử Khác'");
  expect(kq.content.map(x => x.displayName)).toEqual(['Loài kiểm thử Khác']);
});
test('TC-WIK-31 Từ khóa có khoảng trắng hai đầu', async ({ request }) => {
  const kq = await timLoai(request, { keyword: '  tê tê  ' });
  expect(kq.content.map(x => x.displayName)).toEqual(['Tê tê Java']);
});
test('TC-WIK-32 Số trang là chữ', async ({ request }) => {
  await mongDoi(await request.get('/api/species?page=abc'), 400, 'Kiểm tra JSON, UUID, kiểu dữ liệu và trường được phép');
});

// ---------- Gửi đóng góp: từng trường của metadata ----------
const dem = () => motGiaTri('SELECT count(*) FROM submissions');
const m = sua => ({ ...metadataDung(), ...sua });
const v = sua => m({ location: { ...viTriDung(), ...sua } });
const tuongLai = () => new Date(Date.now() + 3600_000).toISOString();
for (const [ma, ten, metadata, http, loi] of [
  ['TC-SUB-38', 'Điểm tin cậy -0,01', () => m({ confidence: -0.01 }), 400, E301],
  ['TC-SUB-39', 'Điểm tin cậy 0', () => m({ confidence: 0 }), 400, 'Điểm tin cậy phải đạt ngưỡng nhận đóng góp 0.70'],
  ['TC-SUB-40', 'Vĩ độ -90', () => v({ latitude: -90 }), 201],
  ['TC-SUB-41', 'Vĩ độ -90,1', () => v({ latitude: -90.1 }), 400, E301],
  ['TC-SUB-42', 'Kinh độ 180', () => v({ longitude: 180 }), 201],
  ['TC-SUB-43', 'Kinh độ 180,1', () => v({ longitude: 180.1 }), 400, E301],
  ['TC-SUB-44', 'Độ chính xác GPS bằng 0', () => v({ accuracyMeters: 0 }), 201],
  ['TC-SUB-45', 'Vị trí không có độ chính xác', () => v({ accuracyMeters: undefined }), 201],
  ['TC-SUB-46', 'Thời điểm lấy vị trí ở tương lai', () => v({ recordedAt: tuongLai() }), 400, E301],
  ['TC-SUB-47', 'Có vĩ độ nhưng thiếu kinh độ', () => v({ longitude: undefined }), 400, E301],
  ['TC-SUB-48', 'Thiếu thời điểm lấy vị trí', () => v({ recordedAt: undefined }), 400, E301],
  ['TC-SUB-49', 'Thiếu mã đóng góp', () => m({ clientSubmissionId: undefined }), 400, E301],
  ['TC-SUB-50', 'Thiếu thời điểm chụp', () => m({ capturedAt: undefined }), 400, E301],
  ['TC-SUB-51', 'Phiên bản mô hình để trống', () => m({ modelVersion: '' }), 400, E301],
  ['TC-SUB-52', 'Phiên bản mô hình có ký tự điều khiển', () => m({ modelVersion: 'yolo\u0007v3' }), 400],
  ['TC-SUB-53', 'Mã lớp mô hình để trống', () => m({ modelClassCode: '' }), 400, E301],
  ['TC-SUB-54', 'Mã lớp mô hình 100 ký tự không có trong danh mục', () => m({ modelClassCode: 'a'.repeat(100) }), 400, E304],
  ['TC-SUB-55', 'Mã lớp mô hình 101 ký tự', () => m({ modelClassCode: 'a'.repeat(101) }), 400, E301],
  ['TC-SUB-56', 'Thiếu điểm tin cậy', () => m({ confidence: undefined }), 400, E301],
  ['TC-SUB-57', 'Điểm tin cậy là chữ', () => m({ confidence: 'cao' }), 400, E302],
  ['TC-SUB-58', 'Thiếu phần metadata', () => null, 400, E302],
  ['TC-SUB-59', 'Metadata là JSON hỏng', () => '{"confidence": 0.85,', 400, E302]
]) {
  test(`${ma} ${ten}`, async ({ request }) => {
    await mongDoi(await guiThang(request, token, metadata()), http, loi);
    expect(dem()).toBe(http === 201 ? '1' : '0');
  });
}
for (const [ma, ten, tep, name, mime, http, loi] of [
  ['TC-SUB-60', 'Ảnh PNG hợp lệ', () => taoPng(640, 480), 'a.png', 'image/png', 201],
  ['TC-SUB-61', 'Ảnh 5.000 × 4.001 điểm ảnh', () => taoPng(5000, 4001), 'a.png', 'image/png', 400, E112],
  ['TC-SUB-62', 'Ảnh GIF', () => GIF, 'a.gif', 'image/gif', 400, E111],
  ['TC-SUB-63', 'Ảnh JPEG bị hỏng', anhHong, 'a.jpg', 'image/jpeg', 400, E111_HONG]
]) {
  test(`${ma} ${ten}`, async ({ request }) => {
    await mongDoi(await guiThang(request, token, m({}), tep(), name, mime), http, loi);
    expect(dem()).toBe(http === 201 ? '1' : '0');
  });
}

// ---------- Đóng góp của tôi ----------
for (const [ma, ten, thamSo, http] of [
  ['TC-MYS-14', 'Cỡ trang bằng 1', 'size=1', 200],
  ['TC-MYS-15', 'Cỡ trang bằng 100', 'size=100', 200],
  ['TC-MYS-16', 'Số trang âm', 'page=-1', 400]
]) {
  test(`${ma} ${ten}`, async ({ request }) => {
    await guiDongGop(request, token); await guiDongGop(request, token);
    const res = await request.get('/api/me/submissions?' + thamSo, { headers: token });
    await mongDoi(res, http, http === 400 ? E201 : null);
    if (http === 200) expect((await res.json()).content).toHaveLength(thamSo === 'size=1' ? 1 : 2);
  });
}

// ---------- Thông báo, nhật ký, bản đồ: cần đóng góp đã duyệt ----------
const loaiId = ma => motGiaTri(`SELECT id FROM species WHERE model_class_code = '${ma}'`);
async function daDuyet(request, admin, loai, chon = {}) {
  const id = await guiDongGop(request, token, { loai, viTri: [10.762, 106.66], ...chon });
  await admin.guiForm(`/admin/submissions/${id}/approve`, { speciesId: loaiId(chon.xacNhan || loai) });
  expect(motGiaTri(`SELECT status FROM submissions WHERE id = '${id}'`)).toBe('APPROVED');
  return id;
}

test('TC-NOT-14 Thông báo dùng tên loài đã xác nhận', async ({ request }) => {
  await daDuyet(request, await phienAdmin(request), 'Cheo_Cheo', { xacNhan: 'Khi_Duoi_Dai' });
  await mongDoi(await request.get('/api/me/notifications', { headers: token }), 200, 'Quản trị viên xác nhận loài: Khỉ đuôi dài.');
});
test('TC-NOT-15 Số chưa đọc giữ nguyên khi đăng nhập lại', async ({ request }) => {
  const admin = await phienAdmin(request);
  await daDuyet(request, admin, 'Soc_Bung_Do'); await daDuyet(request, admin, 'Cheo_Cheo');
  const ds = await (await request.get('/api/me/notifications', { headers: token })).json();
  await request.patch(`/api/me/notifications/${ds.content[0].id}/read`, { headers: token });
  const token2 = await tokenApp(request, USER01); // đăng nhập như trên một máy khác
  const so = await (await request.get('/api/me/notifications/unread-count', { headers: token2 })).text();
  expect(so).toMatch(/\b1\b/);
});
test('TC-DIA-08 Nhật ký dùng tên loài đã xác nhận', async ({ request }) => {
  await daDuyet(request, await phienAdmin(request), 'Cheo_Cheo', { xacNhan: 'Khi_Duoi_Dai' });
  await mongDoi(await request.get('/api/me/diary', { headers: token }), 200, 'Khỉ đuôi dài');
});
test('TC-DIA-09 Nhật ký vẫn có loài nhạy cảm, không có vị trí', async ({ request }) => {
  await daDuyet(request, await phienAdmin(request), 'Te_Te_Java', { viTri: null });
  const kq = await (await request.get('/api/me/diary', { headers: token })).json();
  expect(kq.totalElements).toBe(1);
  expect(JSON.stringify(kq)).toContain('Tê tê Java');
});

const vung = (request, thamSo = '') => request.get('/api/map/regions' + thamSo, { headers: token });
const luot = async res => (await res.json()).summary.count;
const NGAY = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Ho_Chi_Minh' });
const ngayChup = () => NGAY.format(new Date(Date.now() - 3600_000)); // guiDongGop chụp lúc một giờ trước
const cach = (ngay, so) => new Date(Date.parse(ngay) + so * 86400_000).toISOString().slice(0, 10);

test('TC-MAP-25 Kết hợp loài, khoảng ngày và ghi nhận của mình', async ({ request }) => {
  await daDuyet(request, await phienAdmin(request), 'Soc_Bung_Do');
  const n = ngayChup(), loai = loaiId('Soc_Bung_Do');
  expect(await luot(await vung(request, `?speciesId=${loai}&fromDate=${n}&toDate=${n}&mine=true`))).toBe(1);
  expect(await luot(await vung(request, `?speciesId=${loai}&fromDate=${cach(n, -9)}&toDate=${cach(n, -8)}&mine=true`))).toBe(0);
});
test('TC-MAP-26 Lọc chỉ có ngày bắt đầu', async ({ request }) => {
  await daDuyet(request, await phienAdmin(request), 'Soc_Bung_Do');
  expect(await luot(await vung(request, '?fromDate=' + ngayChup()))).toBe(1);
  expect(await luot(await vung(request, '?fromDate=' + cach(ngayChup(), 1)))).toBe(0);
});
test('TC-MAP-27 Lọc chỉ có ngày kết thúc', async ({ request }) => {
  await daDuyet(request, await phienAdmin(request), 'Soc_Bung_Do');
  expect(await luot(await vung(request, '?toDate=' + ngayChup()))).toBe(1);
  expect(await luot(await vung(request, '?toDate=' + cach(ngayChup(), -1)))).toBe(0);
});
for (const [ma, ten, thamSo] of [
  ['TC-MAP-28', 'Khung nhìn có cạnh nam bằng cạnh bắc', 'south=10&west=102&north=10&east=110'],
  ['TC-MAP-29', 'Khung nhìn có vĩ độ -90,1', 'south=-90.1&west=102&north=24&east=110'],
  ['TC-MAP-30', 'Khung nhìn có kinh độ 180,1', 'south=8&west=102&north=24&east=180.1']
]) {
  test(`${ma} ${ten}`, async ({ request }) => mongDoi(await vung(request, '?' + thamSo), 400, E314));
}
test('TC-MAP-31 Khung nhìn không chứa ghi nhận', async ({ request }) => {
  await daDuyet(request, await phienAdmin(request), 'Soc_Bung_Do');
  expect(await luot(await vung(request, '?south=8&west=102&north=24&east=110'))).toBe(1);
  expect(await luot(await vung(request, '?south=20&west=102&north=24&east=110'))).toBe(0);
});
test('TC-MAP-32 Lọc bằng loài nhạy cảm', async ({ request }) => {
  await daDuyet(request, await phienAdmin(request), 'Te_Te_Java');
  const res = await vung(request, '?speciesId=' + loaiId('Te_Te_Java'));
  await mongDoi(res, 200);
  expect(await luot(res)).toBe(0);
});
test('TC-MAP-33 Mã loài lọc sai định dạng', async ({ request }) =>
  mongDoi(await vung(request, '?speciesId=abc'), 400, 'Giá trị không hợp lệ cho tham số speciesId'));
test('TC-MAP-34 Cùng ảnh, hai loài đã duyệt tính hai lượt', async ({ request }) => {
  sql("UPDATE species SET location_visibility = 'PUBLIC', conservation_status = 'LC' WHERE model_class_code = 'Cheo_Cheo'");
  try {
    const admin = await phienAdmin(request), tep = anhKhacNhau();
    await daDuyet(request, admin, 'Soc_Bung_Do', { tep }); await daDuyet(request, admin, 'Cheo_Cheo', { tep });
    const kq = await (await vung(request)).json();
    expect([kq.summary.count, kq.summary.speciesCount, kq.regions.length]).toEqual([2, 2, 1]);
  } finally {
    sql("UPDATE species SET location_visibility = 'ADMIN_ONLY', conservation_status = 'UNKNOWN' WHERE model_class_code = 'Cheo_Cheo'");
  }
});
