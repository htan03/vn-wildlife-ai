// API: Wiki, danh mục nhận diện, bản đồ, quản trị người dùng và loài.
const { test, expect } = require('@playwright/test');
const fs = require('fs');
const { randomUUID } = require('crypto');
const { sql, motGiaTri, napLaiDuLieu, xoaDongGop } = require('../helpers/db');
const { ADMIN, USER01, USER02, anh, tokenApp, guiDongGop } = require('../helpers/du-lieu');
const { phienAdmin, metadataDung, viTriDung, guiThang } = require('../helpers/api');

const ID_LUC = '00000000-0000-4000-b000-000000000001';
const ID_KHAC = '00000000-0000-4000-b000-000000000003';
const E201 = 'page phải >= 0, size từ 1 đến 100';
const E204 = 'Kiểm tra JSON, UUID, kiểu dữ liệu và trường được phép';
const E308 = 'Vui lòng đăng nhập';
const E506 = 'Thông tin động vật không hợp lệ';
const E507 = 'Nguồn tham khảo phải là URL http/https đầy đủ, không chứa thông tin đăng nhập';

let api, admin, t1, t2;
test.beforeAll(async ({ playwright, baseURL }) => {
  napLaiDuLieu();
  api = await playwright.request.newContext({ baseURL });
  admin = await phienAdmin(api);
  t1 = await tokenApp(api, USER01);
  t2 = await tokenApp(api, USER02);
});
test.afterAll(() => api.dispose());

async function mongDoi(res, ma, ...chu) {
  const than = await res.text();
  expect(res.status(), than.slice(0, 300)).toBe(ma);
  for (const c of chu) expect(than).toContain(c);
  return /^[{[]/.test(than) ? JSON.parse(than) : than;
}
const idLoai = ma => motGiaTri(`SELECT id FROM species WHERE model_class_code = '${ma}'`);
const datHien = async (id, active) => expect((await admin.goi('PATCH', `/api/admin/species/${id}/active`, { active })).ok()).toBe(true);
const timLoai = async (request, params) => mongDoi(await request.get('/api/species', { params }), 200);
const ten = trang => trang.content.map(x => x.displayName);

// ---------- Wiki ----------
test('TC-WIK-01 Khách xem danh sách loài', async ({ request }) => {
  await datHien(ID_KHAC, false);
  try {
    const trang = await timLoai(request);
    expect(trang.size).toBe(20);
    expect(ten(trang)).toEqual(sql('SELECT display_name FROM species WHERE active ORDER BY display_name LIMIT 20').map(d => d[0]));
    expect(trang.content.every(x => x.active)).toBe(true);
    expect(ten(await timLoai(request, { size: 100 }))).not.toContain('Loài kiểm thử Khác');
  } finally { await datHien(ID_KHAC, true); }
});
for (const [ma, tieuDe, keyword, co] of [
  ['02', 'Tìm theo tên không phân biệt hoa thường', 'TÊ TÊ', 'Tê tê Java'],
  ['04', 'Tìm theo mã lớp mô hình', 'TE_TE', 'Tê tê Java'],
  ['05', 'Tìm theo tên địa phương', 'trút', 'Loài kiểm thử Lục %']
]) test(`TC-WIK-${ma} ${tieuDe}`, async ({ request }) => { expect(ten(await timLoai(request, { keyword }))).toContain(co); });
test('TC-WIK-03 Tìm không dấu thì không khớp tên có dấu', async ({ request }) => {
  expect(ten(await timLoai(request, { keyword: 'te te', size: 100 }))).not.toContain('Tê tê Java');
});
test('TC-WIK-06 Từ khóa chỉ có khoảng trắng', async ({ request }) => {
  expect((await timLoai(request, { keyword: '   ' })).totalElements).toBe((await timLoai(request)).totalElements);
});
for (const [ma, kyTu] of [['07', '%'], ['08', '_']]) test(`TC-WIK-${ma} Ký tự ${kyTu} được tìm như chữ thường`, async ({ request }) => {
  const { content } = await timLoai(request, { keyword: kyTu, size: 100 });
  expect(content.length).toBeGreaterThan(0);
  for (const x of content) expect(x.displayName + (x.modelClassCode || '')).toContain(kyTu);
  expect(ten({ content })).toContain('Loài kiểm thử Lục ' + kyTu);
  expect(ten({ content })).not.toContain('Loài kiểm thử Khác');
});
for (const [ma, tieuDe, keyword] of [['09', 'Không có loài phù hợp', 'khongcoloainay'], ['12', 'Từ khóa 255 ký tự', 'a'.repeat(255)]])
  test(`TC-WIK-${ma} ${tieuDe}`, async ({ request }) => {
    expect(await timLoai(request, { keyword })).toMatchObject({ content: [], totalElements: 0 });
  });
test('TC-WIK-10 Kết hợp từ khóa và nhóm động vật', async ({ request }) => {
  expect(ten(await timLoai(request, { keyword: 'Loài kiểm thử Lục', animalGroup: 'REPTILE' }))).toEqual(['Loài kiểm thử Lục %']);
});
for (const [ma, tieuDe, params, cau] of [
  ['11', 'Nhóm động vật ngoài danh sách', { animalGroup: 'DRAGON' }, E204],
  ['13', 'Từ khóa 256 ký tự', { keyword: 'a'.repeat(256) }, 'Từ khóa tối đa 255 ký tự'],
  ['14', 'Số trang âm', { page: -1 }, E201],
  ['15', 'Cỡ trang bằng 0', { size: 0 }, E201],
  ['18', 'Cỡ trang bằng 101', { size: 101 }, E201]
]) test(`TC-WIK-${ma} ${tieuDe}`, async ({ request }) => { await mongDoi(await request.get('/api/species', { params }), 400, cau); });
test('TC-WIK-16 Cỡ trang bằng 1', async ({ request }) => { expect((await timLoai(request, { size: 1 })).content).toHaveLength(1); });
test('TC-WIK-17 Cỡ trang bằng 100', async ({ request }) => {
  const trang = await timLoai(request, { size: 100 });
  expect(trang.size).toBe(100);
  expect(trang.content).toHaveLength(Math.min(100, trang.totalElements));
});
test('TC-WIK-19 Xem chi tiết loài đang hoạt động', async ({ request }) => {
  const [loai] = (await timLoai(request, { keyword: 'Tê tê Java' })).content;
  const ct = await mongDoi(await request.get('/api/species/' + loai.id), 200);
  expect(ct).toMatchObject({ id: loai.id, displayName: 'Tê tê Java', conservationStatus: 'CR' });
  for (const o of ['dangerStatus', 'hazardTags', 'safetyAdvice']) expect(ct).toHaveProperty(o);
});
test('TC-WIK-20 Loài không tồn tại', async ({ request }) => { await mongDoi(await request.get('/api/species/' + randomUUID()), 404, 'Không tìm thấy mục động vật'); });
test('TC-WIK-21 Xem chi tiết loài đang ẩn', async ({ request }) => {
  await datHien(ID_KHAC, false);
  try { await mongDoi(await request.get('/api/species/' + ID_KHAC), 404, 'Không tìm thấy mục động vật'); }
  finally { await datHien(ID_KHAC, true); }
});
test('TC-WIK-22 Mã loài sai định dạng', async ({ request }) => { await mongDoi(await request.get('/api/species/not-a-uuid'), 400, E204); });
test('TC-NFR-13 Từ khóa chứa câu SQL không làm đổi truy vấn', async ({ request }) => {
  expect(await timLoai(request, { keyword: "' OR '1'='1" })).toMatchObject({ content: [], totalElements: 0 });
});

// ---------- Danh mục nhận diện ----------
const danhMuc = async request => (await mongDoi(await request.get('/api/species/recognition-catalog'), 200)).map(x => x.modelClassCode);
test('TC-REC-01 Danh mục nhận diện có đúng 15 loài', async ({ request }) => {
  const ma = await danhMuc(request);
  expect(ma).toHaveLength(15);
  expect(ma.every(Boolean)).toBe(true);
  // So với thứ tự của database, vì PostgreSQL xếp chữ theo tiếng Việt (Ky đứng trước Khi).
  expect(ma).toEqual(sql('SELECT model_class_code FROM species WHERE model_class_code IS NOT NULL AND active ORDER BY model_class_code').map(d => d[0]));
});
test('TC-REC-02 Loài bị ẩn không còn trong danh mục nhận diện', async ({ request }) => {
  const id = idLoai('Cheo_Cheo');
  await datHien(id, false);
  try {
    const ma = await danhMuc(request);
    expect(ma).toHaveLength(14);
    expect(ma).not.toContain('Cheo_Cheo');
  } finally { await datHien(id, true); }
  expect(await danhMuc(request)).toContain('Cheo_Cheo');
  expect(await danhMuc(request)).toHaveLength(15);
});

// ---------- Bản đồ ----------
const goiMap = (request, duongDan, params, headers = t1) => request.get('/api/map/' + duongDan, { params, headers });
const oDam = async request => (await mongDoi(await goiMap(request, 'density'), 200)).cells;
const vung = async (request, params, token) => mongDoi(await goiMap(request, 'regions', params, token), 200);
const tong = ds => ds.reduce((s, x) => s + x.count, 0);
const demO = (ds, vi, kinh) => ds.find(o => Math.abs(o.latitude - vi) < 1e-6 && Math.abs(o.longitude - kinh) < 1e-6)?.count || 0;
const duyet = async (id, ma) => {
  await admin.guiForm(`/admin/submissions/${id}/approve`, { speciesId: idLoai(ma) });
  expect(motGiaTri(`SELECT status FROM submissions WHERE id = '${id}'`)).toBe('APPROVED');
};
async function ghiNhan(request, { ma = 'Soc_Bung_Do', viTri = [10.762, 106.66], token = t1, coDuyet = true } = {}) {
  const id = await guiDongGop(request, token, { loai: ma, viTri });
  if (coDuyet) await duyet(id, ma);
  return id;
}
test.describe('Bản đồ', () => {
  test.beforeEach(() => xoaDongGop());
  for (const [ma, tieuDe, viTri, tam] of [['01', 'Ghi nhận đủ năm điều kiện được đếm', [10.762, 106.66], [10.75, 106.65]], ['06', 'Điểm nằm đúng ranh giới ô', [10.8, 106.66], [10.85, 106.65]]])
    test(`TC-MAP-${ma} ${tieuDe}`, async ({ request }) => {
      const truoc = await oDam(request);
      await ghiNhan(request, { viTri });
      const sau = await oDam(request);
      expect(demO(sau, ...tam)).toBe(demO(truoc, ...tam) + 1);
      expect(tong(sau)).toBe(tong(truoc) + 1);
    });
  for (const [ma, tieuDe, gn] of [['02', 'Loài nhạy cảm không được đếm', { ma: 'Te_Te_Java' }], ['04', 'Đóng góp chưa duyệt không được đếm', { coDuyet: false }], ['05', 'Đóng góp không có vị trí không được đếm', { viTri: null }]])
    test(`TC-MAP-${ma} ${tieuDe}`, async ({ request }) => {
      const truoc = tong(await oDam(request));
      await ghiNhan(request, gn);
      expect(tong(await oDam(request))).toBe(truoc);
    });
  test('TC-MAP-03 Loài chỉ quản trị viên xem vị trí không được đếm', async ({ request }) => {
    const [[muc, quyen]] = sql("SELECT conservation_status, location_visibility FROM species WHERE model_class_code = 'Cheo_Cheo'");
    sql("UPDATE species SET conservation_status = 'LC', location_visibility = 'ADMIN_ONLY' WHERE model_class_code = 'Cheo_Cheo'");
    try {
      const truoc = tong(await oDam(request));
      await ghiNhan(request, { ma: 'Cheo_Cheo' });
      expect(tong(await oDam(request))).toBe(truoc);
    } finally { sql(`UPDATE species SET conservation_status = '${muc}', location_visibility = '${quyen}' WHERE model_class_code = 'Cheo_Cheo'`); }
  });
  test('TC-MAP-07 Dữ liệu chỉ có tâm ô và số lượt', async ({ request }) => {
    await ghiNhan(request);
    const kq = await mongDoi(await goiMap(request, 'density'), 200);
    expect(Object.keys(kq).sort()).toEqual(['cellSize', 'cells']);
    expect(kq.cells).toHaveLength(1);
    expect(Object.keys(kq.cells[0]).sort()).toEqual(['count', 'latitude', 'longitude']);
    expect(kq.cells[0]).not.toMatchObject({ latitude: 10.762 });
  });
  test('TC-MAP-08 Xem bản đồ khi không có token', async ({ request }) => { await mongDoi(await goiMap(request, 'density', {}, {}), 401); });
  test('TC-MAP-11 Loài đã ẩn không được đếm', async ({ request }) => {
    await ghiNhan(request);
    const id = idLoai('Soc_Bung_Do');
    await datHien(id, false);
    try {
      expect(tong(await oDam(request))).toBe(0);
      expect((await vung(request)).summary.count).toBe(0);
    } finally { await datHien(id, true); }
    expect(tong(await oDam(request))).toBe(1);
    expect((await vung(request)).summary.count).toBe(1);
  });
  test('TC-MAP-12 Xem vùng không dùng bộ lọc', async ({ request }) => {
    await ghiNhan(request);
    await ghiNhan(request, { viTri: [21.03, 105.85] });
    const kq = await vung(request);
    expect(kq.regions).toHaveLength(2);
    for (const v of kq.regions) for (const o of ['latitude', 'longitude', 'count', 'speciesCount']) expect(typeof v[o]).toBe('number');
    expect(tong(kq.regions)).toBe(kq.summary.count);
  });
  test('TC-MAP-13 Danh sách loài để lọc', async ({ request }) => {
    const id = idLoai('Soc_Bung_Do');
    const dung = sql("SELECT id FROM species WHERE active AND location_visibility = 'PUBLIC' AND conservation_status NOT IN ('CR','EN','VU')").map(d => d[0]);
    const kq = (await mongDoi(await goiMap(request, 'species'), 200)).map(x => x.speciesId);
    expect(kq).toContain(id);
    expect(kq).not.toContain(idLoai('Te_Te_Java'));
    for (const x of kq) expect(dung).toContain(x);
    await datHien(id, false);
    try { expect((await mongDoi(await goiMap(request, 'species'), 200)).map(x => x.speciesId)).not.toContain(id); }
    finally { await datHien(id, true); }
  });
  test('TC-MAP-14 Lọc theo loài', async ({ request }) => {
    const [[muc, quyen]] = sql("SELECT conservation_status, location_visibility FROM species WHERE model_class_code = 'Cheo_Cheo'");
    sql("UPDATE species SET conservation_status = 'LC', location_visibility = 'PUBLIC' WHERE model_class_code = 'Cheo_Cheo'");
    try {
      await ghiNhan(request);
      await ghiNhan(request, { ma: 'Cheo_Cheo' });
      expect((await vung(request)).summary.count).toBe(2);
      const id = idLoai('Soc_Bung_Do'), loc = await vung(request, { speciesId: id });
      expect(loc.summary.count).toBe(1);
      expect(loc.summary.species.map(x => x.speciesId)).toEqual([id]);
    } finally { sql(`UPDATE species SET conservation_status = '${muc}', location_visibility = '${quyen}' WHERE model_class_code = 'Cheo_Cheo'`); }
  });
  test('TC-MAP-15 Ngày đầu và ngày cuối được tính', async ({ request }) => {
    // 00:00 và 23:59 ngày 20/12/2026 giờ Việt Nam được tính; 23:59 ngày 19 và 00:00 ngày 21 thì không.
    for (const capturedAt of ['2026-12-19T16:59:00Z', '2026-12-19T17:00:00Z', '2026-12-20T16:59:00Z', '2026-12-20T17:00:00Z']) {
      const { id } = await mongDoi(await guiThang(request, t1, { ...metadataDung(), capturedAt, location: { ...viTriDung(), recordedAt: capturedAt } }), 201);
      await duyet(id, 'Soc_Bung_Do');
    }
    expect((await vung(request)).summary.count).toBe(4);
    expect((await vung(request, { fromDate: '2026-12-20', toDate: '2026-12-20' })).summary.count).toBe(2);
  });
  test('TC-MAP-16 Lọc ghi nhận của mình', async ({ request }) => {
    await ghiNhan(request);
    await ghiNhan(request, { token: t2 });
    await ghiNhan(request, { token: t2 });
    expect((await vung(request)).summary.count).toBe(3);
    expect((await vung(request, { mine: true })).summary.count).toBe(1);
  });
  for (const [ma, tieuDe, params, cau] of [
    ['17', 'Ngày bắt đầu sau ngày kết thúc', { fromDate: '2026-12-31', toDate: '2026-12-01' }, 'Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.'],
    ['18', 'Khung nhìn thiếu cạnh', { south: 8 }, 'Khung nhìn cần đủ south, west, north, east và có diện tích hợp lệ.'],
    ['23', 'Ngày sai định dạng', { fromDate: 'abc' }, 'Giá trị không hợp lệ cho tham số fromDate']
  ]) test(`TC-MAP-${ma} ${tieuDe}`, async ({ request }) => { await mongDoi(await goiMap(request, 'regions', params), 400, cau); });
  test('TC-MAP-19 Chi tiết vùng không lộ vị trí', async ({ request }) => {
    const id = await ghiNhan(request);
    const res = await goiMap(request, 'regions/107:1066'), kq = await mongDoi(res, 200);
    expect(kq.region).toMatchObject({ count: 1, regionId: '107:1066' });
    expect(kq.region.latitude).toBeCloseTo(10.75, 6);
    expect(kq.region.longitude).toBeCloseTo(106.65, 6);
    expect(kq.summary.species.map(x => x.name)).toEqual(['Sóc bụng đỏ']);
    const chu = await res.text();
    for (const x of [id, '10.762', '106.66', USER01, 'Người dùng 01']) expect(chu).not.toContain(x);
  });
  test('TC-MAP-20 Mã vùng sai', async ({ request }) => {
    for (const x of ['abc', '900:0']) await mongDoi(await goiMap(request, 'regions/' + x), 400, 'Mã vùng bản đồ không hợp lệ.');
  });
  test('TC-MAP-21 Vùng không có ghi nhận', async ({ request }) => { await mongDoi(await goiMap(request, 'regions/0:0'), 404); });
  test('TC-MAP-22 Xem vùng khi không có token', async ({ request }) => {
    for (const x of ['regions', 'species']) await mongDoi(await goiMap(request, x, {}, {}), 401);
  });
});

// ---------- Phân quyền quản trị ----------
test('TC-ADM-09 Gọi API quản trị khi chưa đăng nhập', async ({ request }) => { await mongDoi(await request.get('/api/admin/users'), 401, E308); });
test('TC-ADM-10 Dùng token ứng dụng cho API quản trị', async ({ request }) => {
  const res = await request.get('/api/admin/users', { headers: await tokenApp(request, ADMIN) });
  await mongDoi(res, 401, E308);
  expect(await res.text()).not.toContain('content');
});
test('TC-ADM-11 Dùng phiên quản trị cho API ứng dụng', async () => { await mongDoi(await api.get('/api/me'), 401); });
test('TC-ADM-12 Thao tác ghi thiếu mã CSRF', async () => {
  const data = { displayName: 'An', email: 'tc.csrf@vnwildlife.test', password: 'Abc12345' };
  await mongDoi(await api.post('/api/admin/users', { data }), 403, 'Không đủ quyền hoặc CSRF không hợp lệ');
  expect(motGiaTri("SELECT count(*) FROM users WHERE email = 'tc.csrf@vnwildlife.test'")).toBe('0');
});
test('TC-AMP-05 Lấy tọa độ khi chưa đăng nhập quản trị', async ({ request }) => {
  const res = await request.get('/api/admin/map/observations');
  await mongDoi(res, 401, E308);
  expect(await res.text()).not.toContain('latitude');
});

// ---------- Quản lý người dùng ----------
const timNguoi = async params => mongDoi(await api.get('/api/admin/users', { params }), 200);
test('TC-USR-03 Ký tự % được tìm như chữ thường', async () => { expect((await timNguoi({ keyword: '%' })).totalElements).toBe(0); });
for (const [ma, tieuDe, params, co] of [
  ['05', 'Lọc USER, đang hoạt động, không từ khóa, 10 dòng', { role: 'USER', status: 'ACTIVE', size: 10 }, []],
  ['06', 'Lọc ADMIN, bị khóa, từ khóa An, 20 dòng', { role: 'ADMIN', status: 'BLOCKED', keyword: 'An', size: 20 }, ['pw.admin.blocked.an']],
  ['07', 'Lọc USER, đang hoạt động, từ khóa An, 20 dòng', { role: 'USER', status: 'ACTIVE', keyword: 'An', size: 20 }, ['pw.user.active.an']],
  ['08', 'Lọc ADMIN, bị khóa, không từ khóa, 10 dòng', { role: 'ADMIN', status: 'BLOCKED', size: 10 }, ['pw.admin.blocked.an', 'pw.admin.blocked.binh']],
  ['09', 'Lọc USER, bị khóa, không từ khóa, 20 dòng', { role: 'USER', status: 'BLOCKED', size: 20 }, ['blocked01', 'blocked02', 'blocked03']],
  ['10', 'Lọc ADMIN, đang hoạt động, từ khóa An, 10 dòng', { role: 'ADMIN', status: 'ACTIVE', keyword: 'An', size: 10 }, ['pw.admin.active.an']]
]) test(`TC-USR-${ma} ${tieuDe}`, async () => {
  const { content } = await timNguoi(params);
  expect(content.length).toBeGreaterThan(0);
  expect(content.length).toBeLessThanOrEqual(params.size);
  for (const u of content) {
    expect(u).toMatchObject({ role: params.role, status: params.status });
    if (params.keyword) expect((u.email + ' ' + u.displayName).toLowerCase()).toContain('an');
  }
  for (const x of co) expect(content.map(u => u.email)).toContain(x + '@vnwildlife.test');
});
for (const [ma, tieuDe, params] of [['11', 'Số trang âm', { page: -1 }], ['12', 'Cỡ trang bằng 0', { size: 0 }], ['15', 'Cỡ trang bằng 101', { size: 101 }]])
  test(`TC-USR-${ma} ${tieuDe}`, async () => { await mongDoi(await api.get('/api/admin/users', { params }), 400, 'page phải >= 0, size phải từ 1 đến 100'); });
test('TC-USR-13 Cỡ trang bằng 1', async () => { expect((await timNguoi({ size: 1 })).content).toHaveLength(1); });
test('TC-USR-14 Cỡ trang bằng 100', async () => { expect((await timNguoi({ size: 100 })).size).toBe(100); });
const themNguoi = data => admin.goi('POST', '/api/admin/users', { displayName: 'An', password: 'Abc12345', ...data });
test('TC-USR-18 Thêm người dùng tự gán vai trò ADMIN', async () => {
  await mongDoi(await themNguoi({ email: 'tc.usr18@vnwildlife.test', role: 'ADMIN' }), 400);
  expect((await timNguoi({ keyword: 'tc.usr18' })).totalElements).toBe(0);
});
for (const [ma, tieuDe, data, o] of [['19', 'tên trống', { displayName: '', email: 'tc.usr19@vnwildlife.test' }, 'displayName'],
  ['20', 'email sai định dạng', { email: 'abc' }, 'email'], ['21', 'mật khẩu 7 ký tự', { email: 'tc.usr21@vnwildlife.test', password: 'Abc1234' }, 'password']])
  test(`TC-USR-${ma} Thêm người dùng với ${tieuDe}`, async () => {
    expect((await mongDoi(await themNguoi(data), 400, 'Dữ liệu người dùng không hợp lệ')).errors.join()).toContain(o);
  });
test('TC-USR-22 Thêm người dùng trùng email khác hoa thường', async () => { await mongDoi(await themNguoi({ email: 'USER01@vnwildlife.test' }), 409, 'Email đã được sử dụng'); });
test('TC-USR-25 Xem người dùng không tồn tại', async () => { await mongDoi(await api.get('/api/admin/users/' + randomUUID()), 404, 'Không tìm thấy người dùng'); });

// ---------- Quản lý loài ----------
const themLoai = data => admin.goi('POST', '/api/admin/species', data);
const soLoai = () => motGiaTri('SELECT count(*) FROM species');
const L = n => 'Loài kiểm thử ' + n, a = n => 'a'.repeat(n);
test('TC-SPC-02 Loài mới có ở Wiki nhưng không có trong danh mục nhận diện', async ({ request }) => {
  await mongDoi(await themLoai({ displayName: 'Loài kiểm thử Voọc chà vá' }), 201);
  expect(ten(await timLoai(request, { keyword: 'voọc' }))).toContain('Loài kiểm thử Voọc chà vá');
  expect(await danhMuc(request)).toHaveLength(15);
});
for (const [ma, tieuDe, data] of [
  ['04', 'Tên loài 150 ký tự', { displayName: L('').padEnd(150, 'A') }],
  ['06', '30 tên địa phương', { displayName: L('06'), localNames: Array.from({ length: 30 }, (_, i) => 'Tên ' + i) }],
  ['09', 'Mô tả ngắn 500 ký tự', { displayName: L('09'), summary: a(500) }],
  ['11', 'Bài Wiki 100.000 ký tự', { displayName: L('11'), descriptionHtml: a(100000) }],
  ['13', 'Hướng dẫn an toàn 10.000 ký tự', { displayName: L('13'), safetyAdvice: a(10000) }],
  ['15', 'URL tham khảo http và https', { displayName: L('15'), referenceSources: ['https://iucnredlist.org/species/1', 'http://vncreatures.net'] }]
]) test(`TC-SPC-${ma} ${tieuDe}`, async () => { expect(await mongDoi(await themLoai(data), 201)).toMatchObject(data); });
for (const [ma, tieuDe, data, cau, o] of [
  ['03', 'Thêm loài thiếu tên', { displayName: '' }, E506, 'displayName'],
  ['05', 'Tên loài 151 ký tự', { displayName: L('').padEnd(151, 'A') }, E506, 'displayName'],
  ['07', '31 tên địa phương', { displayName: L('07'), localNames: Array.from({ length: 31 }, (_, i) => 'Tên ' + i) }, E506, 'localNames'],
  ['10', 'Mô tả ngắn 501 ký tự', { displayName: L('10'), summary: a(501) }, E506, 'summary'],
  ['12', 'Bài Wiki 100.001 ký tự', { displayName: L('12'), descriptionHtml: a(100001) }, E506, 'descriptionHtml'],
  ['14', 'Hướng dẫn an toàn 10.001 ký tự', { displayName: L('14'), safetyAdvice: a(10001) }, E506, 'safetyAdvice'],
  ['17', 'URL tham khảo dùng javascript', { displayName: L('17'), referenceSources: ['javascript:alert(1)'] }, E507],
  ['18', 'URL tham khảo có tên đăng nhập', { displayName: L('18'), referenceSources: ['https://user:pass@a.vn'] }, E507],
  ['19', 'URL tham khảo thiếu tên miền', { displayName: L('19'), referenceSources: ['https:/khong-co-host'] }, E507],
  ['20', 'Gửi kèm mã lớp mô hình', { displayName: L('20'), modelClassCode: 'Te_Te_Java' }, E204]
]) test(`TC-SPC-${ma} ${tieuDe}`, async () => {
  const truoc = soLoai(), loi = await mongDoi(await themLoai(data), 400, cau);
  if (o) expect(loi.errors.join()).toContain(o);
  expect(soLoai()).toBe(truoc);
});
const guiBia = (id, tep) => admin.guiAnhBia(`/api/admin/species/${id}/cover-image`, fs.readFileSync(anh(tep)), tep, tep.endsWith('.png') ? 'image/png' : 'image/jpeg');
const khoaBia = id => motGiaTri(`SELECT cover_image_key FROM species WHERE id = '${id}'`);
for (const [ma, tieuDe, tep, http, cau] of [['29', 'Ảnh bìa 5 MB cộng 1 byte', 'over_5MB.jpg', 413, 'Ảnh không được vượt quá 5 MB'],
  ['30', 'Ảnh bìa rộng 10.001 điểm ảnh', 'wide_10001.png', 400, 'Ảnh tối đa 20 triệu điểm ảnh, mỗi chiều không quá 10.000']])
  test(`TC-SPC-${ma} ${tieuDe}`, async () => {
    expect((await guiBia(ID_LUC, 'ok_small.jpg')).ok()).toBe(true);
    const cu = khoaBia(ID_LUC);
    expect(cu).toBeTruthy();
    await mongDoi(await guiBia(ID_LUC, tep), http, cau);
    expect(khoaBia(ID_LUC)).toBe(cu);
  });
test('TC-SPC-33 Khách tải ảnh bìa của loài đang ẩn', async ({ request }) => {
  expect((await guiBia(ID_LUC, 'ok_small.jpg')).ok()).toBe(true);
  const { coverImageUrl } = await mongDoi(await request.get('/api/species/' + ID_LUC), 200);
  expect((await request.get(coverImageUrl)).status()).toBe(200);
  await datHien(ID_LUC, false);
  try { await mongDoi(await request.get(coverImageUrl), 404, 'Không tìm thấy ảnh'); }
  finally { await datHien(ID_LUC, true); }
});
