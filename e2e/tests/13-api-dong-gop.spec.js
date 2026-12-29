// API ứng dụng: gửi đóng góp, đóng góp của tôi, thông báo, nhật ký và kiểm duyệt.
const { test, expect } = require('@playwright/test');
const fs = require('fs');
const { randomUUID } = require('crypto');
const { sql, motGiaTri, napLaiDuLieu, xoaDongGop } = require('../helpers/db');
const { USER01, USER02, anh, tokenApp, guiDongGop } = require('../helpers/du-lieu');
const { phienAdmin, metadataDung, viTriDung, guiThang, coGps } = require('../helpers/api');

const ID_KHAC = '00000000-0000-4000-b000-000000000003';
const E301 = 'Metadata đóng góp không hợp lệ';
const E302 = 'Kiểm tra UUID, kiểu dữ liệu và hai part metadata';
const E304 = 'Mã lớp mô hình không tồn tại hoặc loài đã ngừng hiển thị';
const E305 = 'clientSubmissionId đã được dùng với ảnh hoặc metadata khác';
const E306 = 'Ảnh tối đa 5 MB, toàn bộ request tối đa 6 MB';
const E403 = 'Đóng góp đã được xử lý; vui lòng tải lại';

let api, admin, t1, t2;
test.beforeAll(async ({ playwright, baseURL }) => {
  napLaiDuLieu();
  api = await playwright.request.newContext({ baseURL });
  admin = await phienAdmin(api);
  t1 = await tokenApp(api, USER01);
  t2 = await tokenApp(api, USER02);
});
test.afterAll(() => api.dispose());
test.beforeEach(() => xoaDongGop());

async function mongDoi(res, ma, ...chu) {
  const than = await res.text();
  expect(res.status(), than.slice(0, 300)).toBe(ma);
  for (const c of chu) expect(than).toContain(c);
  return than.startsWith('{') ? JSON.parse(than) : than;
}
const doc = ten => fs.readFileSync(anh(ten));
const soDongGop = () => motGiaTri('SELECT count(*) FROM submissions');
const lay = (request, url, token = t1) => request.get(url, { headers: token });
const layJson = async (request, url, token = t1) => mongDoi(await lay(request, url, token), 200);
const idLoai = ma => motGiaTri(`SELECT id FROM species WHERE model_class_code = '${ma}'`);
const trangThai = id => motGiaTri(`SELECT status FROM submissions WHERE id = '${id}'`);
const duyet = (id, speciesId = idLoai('Soc_Bung_Do')) => admin.guiForm(`/admin/submissions/${id}/approve`, { speciesId });
const tuChoi = (id, reason = 'Ảnh quá mờ') => admin.guiForm(`/admin/submissions/${id}/reject`, { reason });
const datHien = async (id, active) => expect((await admin.goi('PATCH', `/api/admin/species/${id}/active`, { active })).ok()).toBe(true);
const KHONG_LO = /latitude|longitude|accuracy|sha256|imageKey|image_key|location|uploads|10\.762|106\.66/i;

// ---------- Gửi đóng góp ----------
for (const [ma, ten, sua, tep] of [
  ['01', 'Gửi đóng góp có vị trí', () => ({ location: viTriDung() }), 'ok_1MB.jpg'],
  ['02', 'Gửi đóng góp không có vị trí', () => ({}), 'ok_1MB.jpg'],
  ['05', 'Điểm tin cậy 0,70', () => ({ confidence: 0.70 })],
  ['07', 'Điểm tin cậy 1', () => ({ confidence: 1 })],
  ['12', 'Vĩ độ 90', () => ({ location: { ...viTriDung(), latitude: 90 } })],
  ['14', 'Kinh độ -180', () => ({ location: { ...viTriDung(), longitude: -180 } })],
  ['17', 'Phiên bản mô hình 100 ký tự', () => ({ modelVersion: 'V'.repeat(100) })],
  ['22', 'Ảnh đúng 5 MB', () => ({}), 'exact_5MB.jpg'],
  ['25', 'Ảnh 10.000 × 2.000 điểm ảnh', () => ({}), 'wide_10000x2000.png']
]) test(`TC-SUB-${ma} ${ten}`, async ({ request }) => {
  const res = await guiThang(request, t1, { ...metadataDung(), ...sua() }, tep && doc(tep), tep, tep?.endsWith('png') ? 'image/png' : undefined);
  const dg = await mongDoi(res, 201);
  expect(dg.status).toBe('PENDING_REVIEW');
  expect(soDongGop()).toBe('1');
  expect(motGiaTri('SELECT count(*) FROM submission_locations')).toBe(sua().location ? '1' : '0');
  if (ma === '01') expect(await (await api.get('/admin/submissions')).text()).toContain(dg.id);
});
for (const [ma, ten, sua, http, cau, tep] of [
  ['06', 'Điểm tin cậy 0,69', () => ({ confidence: 0.69 }), 400, 'Điểm tin cậy phải đạt ngưỡng nhận đóng góp 0.70'],
  ['08', 'Điểm tin cậy 1,01', () => ({ confidence: 1.01 }), 400, E301],
  ['09', 'Mã lớp mô hình không có trong danh mục', () => ({ modelClassCode: 'Khong_Co' }), 400, E304],
  ['11', 'Thời điểm chụp ở tương lai', () => ({ capturedAt: new Date(Date.now() + 86400_000).toISOString() }), 400, E301],
  ['13', 'Vĩ độ 90,1', () => ({ location: { ...viTriDung(), latitude: 90.1 } }), 400, E301],
  ['15', 'Kinh độ -180,1', () => ({ location: { ...viTriDung(), longitude: -180.1 } }), 400, E301],
  ['16', 'Độ chính xác GPS âm', () => ({ location: { ...viTriDung(), accuracyMeters: -1 } }), 400, E301],
  ['18', 'Phiên bản mô hình 101 ký tự', () => ({ modelVersion: 'V'.repeat(101) }), 400, E301],
  ['19', 'Mã đóng góp không phải UUID', () => ({ clientSubmissionId: 'abc' }), 400, E302],
  ['20', 'Thiếu phần ảnh', () => ({}), 400, E302, null],
  ['21', 'Tự gán người gửi', () => ({ userId: '00000000-0000-4000-a000-000000000004' }), 400, E302],
  ['23', 'Ảnh 5 MB cộng 1 byte', () => ({}), 413, E306, 'over_5MB.jpg'],
  ['24', 'Cả request vượt 6 MB', () => ({}), 413, E306, 'over_6MB_request.jpg'],
  ['26', 'Ảnh rộng 10.001 điểm ảnh', () => ({}), 400, 'Ảnh tối đa 20 triệu điểm ảnh, mỗi chiều không quá 10.000 pixel', 'wide_10001.png'],
  ['27', 'Tệp chữ đổi đuôi thành .jpg', () => ({}), 400, 'Chỉ nhận', 'text_as.jpg'],
  ['28', 'Tệp ảnh rỗng', () => ({}), 400, '', 'empty.jpg']
]) test(`TC-SUB-${ma} ${ten}`, async ({ request }) => {
  const res = await guiThang(request, t1, { ...metadataDung(), ...sua() }, tep === null ? null : tep && doc(tep), tep || undefined);
  const loi = await mongDoi(res, http, cau);
  if (ma === '08') expect(loi.errors.join()).toContain('confidence');
  expect(soDongGop()).toBe('0');
  expect((await layJson(request, '/api/me/submissions')).totalElements).toBe(0);
});
test('TC-SUB-03 Gửi khi không có token', async ({ request }) => {
  await mongDoi(await guiThang(request, {}, metadataDung(), doc('ok_1MB.jpg')), 401);
  expect(soDongGop()).toBe('0');
});
test('TC-SUB-04 Gửi bằng tài khoản vừa bị khóa', async ({ request }) => {
  const tk = { displayName: 'An', email: 'tc.sub@vnwildlife.test', password: 'Abc12345' };
  await mongDoi(await request.post('/api/auth/register', { data: tk }), 201);
  const id = motGiaTri(`SELECT id FROM users WHERE email = '${tk.email}'`);
  const token = await tokenApp(request, tk.email, tk.password);
  expect((await admin.goi('PATCH', `/api/admin/users/${id}/block`)).ok()).toBe(true);
  await mongDoi(await guiThang(request, token, metadataDung(), doc('ok_1MB.jpg')), 401);
  expect(soDongGop()).toBe('0');
});
test('TC-SUB-10 Gửi mới loài đang bị ẩn', async ({ request }) => {
  const id = idLoai('Cheo_Cheo');
  await datHien(id, false);
  try {
    await mongDoi(await guiThang(request, t1, { ...metadataDung(), modelClassCode: 'Cheo_Cheo' }), 400, E304);
    expect(soDongGop()).toBe('0');
  } finally { await datHien(id, true); }
});
test('TC-SUB-29 Gửi lại cùng mã, cùng ảnh, cùng thông tin', async ({ request }) => {
  const m = metadataDung(), tep = doc('ok_1MB.jpg');
  const dau = await mongDoi(await guiThang(request, t1, m, tep), 201);
  expect((await mongDoi(await guiThang(request, t1, m, tep), 200)).id).toBe(dau.id);
  expect((await layJson(request, '/api/me/submissions')).totalElements).toBe(1);
});
for (const [ma, ten, sua, tep2] of [['30', 'Gửi lại cùng mã nhưng đổi thông tin', { confidence: 0.99 }, 'ok_1MB.jpg'], ['31', 'Gửi lại cùng mã nhưng đổi ảnh', {}, 'ok_small.jpg']])
  test(`TC-SUB-${ma} ${ten}`, async ({ request }) => {
    const m = metadataDung();
    const dau = await mongDoi(await guiThang(request, t1, m, doc('ok_1MB.jpg')), 201);
    const truoc = await layJson(request, '/api/me/submissions/' + dau.id);
    const anhCu = await (await lay(request, `/api/me/submissions/${dau.id}/image`)).body();
    await mongDoi(await guiThang(request, t1, { ...m, ...sua }, doc(tep2)), 409, E305);
    expect(await layJson(request, '/api/me/submissions/' + dau.id)).toEqual(truoc);
    expect(anhCu.equals(await (await lay(request, `/api/me/submissions/${dau.id}/image`)).body())).toBe(true);
    expect(soDongGop()).toBe('1');
  });
test('TC-SUB-32 Hai người dùng trùng mã đóng góp', async ({ request }) => {
  const m = metadataDung();
  const a = await mongDoi(await guiThang(request, t1, m), 201);
  const b = await mongDoi(await guiThang(request, t2, m), 201);
  expect(b.id).not.toBe(a.id);
  expect((await layJson(request, '/api/me/submissions', t2)).content.map(x => x.id)).toEqual([b.id]);
});
test('TC-SUB-33 Gửi lại đóng góp đã nhận sau khi loài bị ẩn', async ({ request }) => {
  const m = { ...metadataDung(), modelClassCode: 'Cheo_Cheo' }, tep = doc('ok_small.jpg'), loai = idLoai('Cheo_Cheo');
  const dau = await mongDoi(await guiThang(request, t1, m, tep), 201);
  await datHien(loai, false);
  try {
    expect(await mongDoi(await guiThang(request, t1, m, tep), 200)).toMatchObject({ id: dau.id, status: 'PENDING_REVIEW' });
    expect(soDongGop()).toBe('1');
  } finally { await datHien(loai, true); }
});

// ---------- Đóng góp của tôi ----------
test('TC-MYS-01 Trang đầu có 20 mục mới nhất', async ({ request }) => {
  const ids = [];
  for (let i = 0; i < 25; i++) ids.unshift(await guiDongGop(request, t1));
  const dau = await layJson(request, '/api/me/submissions'), sau = await layJson(request, '/api/me/submissions?page=1');
  expect(dau.content.map(x => x.id)).toEqual(ids.slice(0, 20));
  expect(sau.content.map(x => x.id)).toEqual(ids.slice(20));
});
for (const [ma, size] of [['02', 0], ['03', 101]]) test(`TC-MYS-${ma} Cỡ trang bằng ${size}`, async ({ request }) => {
  await mongDoi(await lay(request, '/api/me/submissions?size=' + size), 400, 'page phải >= 0, size từ 1 đến 100');
});
test('TC-MYS-04 Chi tiết không trả tọa độ', async ({ request }) => {
  const id = await guiDongGop(request, t1, { viTri: [10.762, 106.66] });
  const res = await lay(request, '/api/me/submissions/' + id);
  await mongDoi(res, 200, id);
  expect(await res.text()).not.toMatch(KHONG_LO);
});
test('TC-MYS-05 Mở đóng góp của người khác', async ({ request }) => {
  await mongDoi(await lay(request, '/api/me/submissions/' + await guiDongGop(request, t1), t2), 404, 'Không tìm thấy đóng góp');
});
test('TC-MYS-06 Mở ảnh đóng góp của người khác', async ({ request }) => {
  await mongDoi(await lay(request, `/api/me/submissions/${await guiDongGop(request, t1)}/image`, t2), 404, 'Không tìm thấy đóng góp');
});
test('TC-MYS-07 Đóng góp không tồn tại', async ({ request }) => {
  await mongDoi(await lay(request, '/api/me/submissions/' + randomUUID()), 404, 'Không tìm thấy đóng góp');
});
test('TC-MYS-08 Ảnh đóng góp đã xóa GPS và không lưu đệm', async ({ request }) => {
  expect(coGps(doc('gps.jpg')), 'Ảnh gốc phải có GPS').toBe(true);
  const id = await guiDongGop(request, t1, { tep: doc('gps.jpg') });
  const res = await lay(request, `/api/me/submissions/${id}/image`);
  expect(res.status()).toBe(200);
  expect(coGps(await res.body())).toBe(false);
  expect(res.headers()['cache-control']).toContain('no-store');
  expect(res.headers()['x-content-type-options']).toBe('nosniff');
});
test('TC-SPC-34 Ẩn loài không làm mất đóng góp cũ', async ({ request }) => {
  const id = await guiDongGop(request, t1, { loai: 'Cheo_Cheo' }), loai = idLoai('Cheo_Cheo');
  await datHien(loai, false);
  try {
    expect((await layJson(request, '/api/me/submissions/' + id)).predictedSpeciesName).toBe('Cheo cheo');
    const res = await lay(request, `/api/me/submissions/${id}/image`);
    expect(res.status()).toBe(200);
    expect((await res.body()).length).toBeGreaterThan(100);
  } finally { await datHien(loai, true); }
});

// ---------- Thông báo ----------
const chuaDoc = async request => (await layJson(request, '/api/me/notifications/unread-count')).unreadCount;
const danhDau = (request, id, token = t1) => request.patch(`/api/me/notifications/${id}/read`, { headers: token });
// Tạo hai thông báo chưa đọc cho user01: một duyệt, một từ chối.
async function haiThongBao(request) {
  const a = await guiDongGop(request, t1), b = await guiDongGop(request, t1);
  await duyet(a); await tuChoi(b);
  const ds = (await layJson(request, '/api/me/notifications')).content;
  expect(ds.map(x => x.submissionId)).toEqual([b, a]);
  expect(await chuaDoc(request)).toBe(2);
  return ds;
}
test('TC-NOT-01 Mở danh sách không đánh dấu đã đọc', async ({ request }) => {
  await haiThongBao(request);
  await layJson(request, '/api/me/notifications');
  expect(await chuaDoc(request)).toBe(2);
});
test('TC-NOT-02 Mở chi tiết không tự đánh dấu đã đọc', async ({ request }) => {
  const [tb] = await haiThongBao(request);
  expect(await layJson(request, '/api/me/notifications/' + tb.id)).toMatchObject({ type: 'REJECTED', message: 'Lý do: Ảnh quá mờ', read: false });
  expect(await chuaDoc(request)).toBe(2);
});
test('TC-NOT-03 Đánh dấu đã đọc lần đầu', async ({ request }) => {
  const [tb] = await haiThongBao(request);
  expect((await danhDau(request, tb.id)).ok()).toBe(true);
  expect(await chuaDoc(request)).toBe(1);
});
test('TC-NOT-04 Đánh dấu đã đọc lần hai', async ({ request }) => {
  const [tb] = await haiThongBao(request);
  for (let i = 0; i < 2; i++) expect((await danhDau(request, tb.id)).ok()).toBe(true);
  expect(await chuaDoc(request)).toBe(1);
});
test('TC-NOT-05 Mở thông báo của người khác', async ({ request }) => {
  const [tb] = await haiThongBao(request);
  await mongDoi(await lay(request, '/api/me/notifications/' + tb.id, t2), 404, 'Không tìm thấy thông báo');
});
test('TC-NOT-06 Đánh dấu đọc thông báo của người khác', async ({ request }) => {
  const [tb] = await haiThongBao(request);
  await mongDoi(await danhDau(request, tb.id, t2), 404);
  expect(await chuaDoc(request)).toBe(2);
});
test('TC-NOT-07 Thông báo không tồn tại', async ({ request }) => {
  await mongDoi(await lay(request, '/api/me/notifications/' + randomUUID()), 404, 'Không tìm thấy thông báo');
});

// ---------- Nhật ký ----------
const nhatKy = async (request, token = t1) => (await layJson(request, '/api/me/diary', token)).content;
test('TC-DIA-01 Có nhật ký ngay sau khi duyệt', async ({ request }) => {
  const m = { ...metadataDung(), capturedAt: '2026-12-20T03:00:00Z' };
  const { id } = await mongDoi(await guiThang(request, t1, m), 201);
  await duyet(id);
  const ds = await nhatKy(request);
  expect(ds).toHaveLength(1);
  expect(ds[0].submissionId).toBe(id);
  expect(Date.parse(ds[0].capturedAt)).toBe(Date.parse(m.capturedAt));
  expect(await chuaDoc(request)).toBe(1);
});
test('TC-DIA-02 Nhật ký sắp theo ngày chụp', async ({ request }) => {
  const id = {};
  for (const ngay of ['12', '20', '15']) { // thứ tự gửi khác thứ tự chụp
    id[ngay] = (await mongDoi(await guiThang(request, t1, { ...metadataDung(), capturedAt: `2026-12-${ngay}T03:00:00Z` }), 201)).id;
    await duyet(id[ngay]);
  }
  expect((await nhatKy(request)).map(x => x.submissionId)).toEqual([id['20'], id['15'], id['12']]);
});
test('TC-DIA-03 Đóng góp bị từ chối không vào nhật ký', async ({ request }) => {
  const id = await guiDongGop(request, t1);
  await tuChoi(id);
  expect(trangThai(id)).toBe('REJECTED');
  expect(await nhatKy(request)).toEqual([]);
});
test('TC-DIA-04 Nhật ký không trả tọa độ', async ({ request }) => {
  await duyet(await guiDongGop(request, t1, { viTri: [10.762, 106.66] }));
  const [muc] = await nhatKy(request);
  const res = await lay(request, '/api/me/diary/' + muc.id);
  await mongDoi(res, 200, muc.id);
  expect(await res.text()).not.toMatch(KHONG_LO);
});
test('TC-DIA-05 Mở mục nhật ký của người khác', async ({ request }) => {
  await duyet(await guiDongGop(request, t1));
  const [muc] = await nhatKy(request);
  await mongDoi(await lay(request, '/api/me/diary/' + muc.id, t2), 404, 'Không tìm thấy mục nhật ký');
});
test('TC-DIA-06 Mục nhật ký không tồn tại', async ({ request }) => {
  await mongDoi(await lay(request, '/api/me/diary/' + randomUUID()), 404, 'Không tìm thấy mục nhật ký');
});

// ---------- Kiểm duyệt ----------
const dem = () => sql('SELECT (SELECT count(*) FROM notifications), (SELECT count(*) FROM diary_entries)')[0].join('/');
test('TC-REV-06 Chi tiết đóng góp không tồn tại', async () => {
  await mongDoi(await api.get('/api/admin/submissions/' + randomUUID()), 404, 'Không tìm thấy đóng góp');
});
test('TC-REV-09 Duyệt tạo đúng một thông báo và một nhật ký', async ({ request }) => {
  const id = await guiDongGop(request, t1);
  expect(dem()).toBe('0/0');
  await duyet(id);
  const tb = (await layJson(request, '/api/me/notifications')).content, nk = await nhatKy(request);
  expect([tb.length, nk.length]).toEqual([1, 1]);
  expect(tb[0]).toMatchObject({ type: 'APPROVED', submissionId: id, confirmedSpeciesName: 'Sóc bụng đỏ' });
  expect(nk[0]).toMatchObject({ submissionId: id, speciesName: 'Sóc bụng đỏ' });
});
test('TC-REV-10 Duyệt bằng loài không tồn tại', async ({ request }) => {
  const id = await guiDongGop(request, t1);
  await mongDoi(await duyet(id, randomUUID()), 200, 'Loài xác nhận không hợp lệ');
  expect(trangThai(id)).toBe('PENDING_REVIEW');
});
test('TC-REV-11 Duyệt bằng loài đang ẩn', async ({ request }) => {
  const id = await guiDongGop(request, t1);
  await datHien(ID_KHAC, false);
  try { await mongDoi(await duyet(id, ID_KHAC), 200, 'Loài xác nhận không hợp lệ'); }
  finally { await datHien(ID_KHAC, true); }
  expect(trangThai(id)).toBe('PENDING_REVIEW');
});
test('TC-REV-14 Lý do từ chối 500 ký tự', async ({ request }) => {
  const id = await guiDongGop(request, t1);
  await tuChoi(id, 'a'.repeat(500));
  expect(trangThai(id)).toBe('REJECTED');
  expect(motGiaTri(`SELECT length(rejection_reason) FROM submissions WHERE id = '${id}'`)).toBe('500');
});
test('TC-REV-15 Lý do từ chối 501 ký tự', async ({ request }) => {
  const id = await guiDongGop(request, t1);
  await mongDoi(await tuChoi(id, 'a'.repeat(501)), 200, 'Vui lòng nhập lý do từ chối (5 đến 500 ký tự)');
  expect(trangThai(id)).toBe('PENDING_REVIEW');
});
test('TC-REV-19 Gửi lại đúng quyết định duyệt', async ({ request }) => {
  const id = await guiDongGop(request, t1);
  await duyet(id);
  const res = await duyet(id);
  await mongDoi(res, 200);
  expect(await res.text()).not.toContain(E403);
  expect(dem()).toBe('1/1');
});
test('TC-REV-20 Từ chối đóng góp đã duyệt', async ({ request }) => {
  const id = await guiDongGop(request, t1);
  await duyet(id);
  await mongDoi(await tuChoi(id), 200, E403);
  expect(trangThai(id)).toBe('APPROVED');
});
test('TC-REV-21 Duyệt lại bằng loài khác', async ({ request }) => {
  const id = await guiDongGop(request, t1);
  await duyet(id);
  await mongDoi(await duyet(id, idLoai('Te_Te_Java')), 200, E403);
  expect(motGiaTri(`SELECT confirmed_species_id FROM submissions WHERE id = '${id}'`)).toBe(idLoai('Soc_Bung_Do'));
});
test('TC-REV-22 Duyệt đóng góp đã bị từ chối', async ({ request }) => {
  const id = await guiDongGop(request, t1);
  await tuChoi(id);
  await mongDoi(await duyet(id), 200, E403);
  expect(trangThai(id)).toBe('REJECTED');
});
test('TC-REV-25 Duyệt thiếu mã CSRF', async ({ request }) => {
  const id = await guiDongGop(request, t1);
  await mongDoi(await api.post(`/admin/submissions/${id}/approve`, { form: { speciesId: idLoai('Soc_Bung_Do') } }), 403);
  expect(trangThai(id)).toBe('PENDING_REVIEW');
});
