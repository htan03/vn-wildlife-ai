// Ca biên của API quản trị: người dùng, loài, kiểm duyệt.
const { test, expect } = require('@playwright/test');
const fs = require('fs');
const { randomUUID } = require('crypto');
const { sql, motGiaTri, napLaiDuLieu, xoaDongGop } = require('../helpers/db');
const { USER01, USER02, anh, tokenApp, guiDongGop, anhKhacNhau } = require('../helpers/du-lieu');
const { phienAdmin, taoPng, GIF } = require('../helpers/api');

const ID_KHAC = '00000000-0000-4000-b000-000000000003';
let admin, token, api;
test.beforeAll(async ({ playwright, baseURL }) => {
  napLaiDuLieu();
  api = await playwright.request.newContext({ baseURL });
  admin = await phienAdmin(api);
  token = await tokenApp(api, USER01);
});
test.afterAll(() => api.dispose());

async function mongDoi(res, ma, ...chu) {
  const than = await res.text();
  expect(res.status(), than.slice(0, 300)).toBe(ma);
  for (const c of chu) expect(than).toContain(c);
}
const E502 = 'Dữ liệu người dùng không hợp lệ';
const E201 = 'page phải >= 0, size từ 1 đến 100';
const E506 = 'Thông tin động vật không hợp lệ';
const E204 = 'Kiểm tra JSON, UUID, kiểu dữ liệu và trường được phép';
const idCua = email => motGiaTri(`SELECT id FROM users WHERE email = '${email}'`);
const a = n => 'a'.repeat(n);

// ---------- Thêm người dùng ----------
// Email dài đúng n ký tự: phần tên 40 ký tự, tên miền gồm các đoạn tối đa 60 ký tự.
const emailDai = n => { let mien = 'vn.test'; while (41 + mien.length + 61 <= n) mien = a(60) + '.' + mien;
  const con = n - 41 - mien.length; if (con > 1) mien = a(con - 1) + '.' + mien; return 'tc.' + a(37) + '@' + mien; };
for (const [ma, ten, sua, http, o] of [
  ['TC-USR-26', 'Thêm người dùng với tên 1 ký tự', { displayName: 'A' }, 201],
  ['TC-USR-27', 'Thêm người dùng với tên 100 ký tự', { displayName: a(100) }, 201],
  ['TC-USR-28', 'Thêm người dùng với tên 101 ký tự', { displayName: a(101) }, 400, 'displayName'],
  ['TC-USR-29', 'Thêm người dùng với email 254 ký tự', { email: emailDai(254) }, 201],
  ['TC-USR-30', 'Thêm người dùng với email 255 ký tự', { email: emailDai(255) }, 400, 'email'],
  ['TC-USR-31', 'Thêm người dùng thiếu email', { email: undefined }, 400, 'email'],
  ['TC-USR-32', 'Thêm người dùng thiếu mật khẩu', { password: undefined }, 400, 'password'],
  ['TC-USR-33', 'Thêm người dùng với mật khẩu 8 ký tự', { password: 'Abc12345' }, 201],
  ['TC-USR-34', 'Thêm người dùng với mật khẩu 72 byte', { password: a(72) }, 201],
  ['TC-USR-35', 'Thêm người dùng với mật khẩu 73 byte', { password: a(73) }, 400, 'password'],
  ['TC-USR-36', 'Thêm người dùng với mật khẩu tiếng Việt 75 byte', { password: 'ệ'.repeat(25) }, 400, '72 byte']
]) {
  test(`${ma} ${ten}`, async () => {
    const nd = { displayName: 'An', email: `${ma.toLowerCase().replace(/-/g, '.')}@vnwildlife.test`, password: 'Abc12345', ...sua };
    if (sua.email) expect(nd.email).toHaveLength(Number(ten.match(/\d+/)[0]));
    const truoc = motGiaTri('SELECT count(*) FROM users');
    await mongDoi(await admin.goi('POST', '/api/admin/users', nd), http, ...(http === 400 ? [E502, o] : []));
    expect(Number(motGiaTri('SELECT count(*) FROM users')) - truoc).toBe(http === 201 ? 1 : 0);
    if (sua.email && http === 201) sql(`DELETE FROM users WHERE email = '${nd.email}'`);
  });
}

// ---------- Tìm, sửa, xem người dùng ----------
for (const [ma, ten, kyTu] of [['TC-USR-37', 'Ký tự _ được tìm như chữ thường', '_'], ['TC-USR-38', 'Ký tự ! được tìm như chữ thường', '!']]) {
  test(`${ma} ${ten}`, async () => {
    sql(`INSERT INTO users (id, email, password_hash, display_name, role, status, created_at) VALUES (gen_random_uuid(), '${ma.toLowerCase().replace(/-/g, '.')}@vnwildlife.test', 'x', 'Ten${kyTu}dac biet', 'USER', 'ACTIVE', now())`);
    const kq = await (await admin.goi('GET', '/api/admin/users?size=100&keyword=' + encodeURIComponent(kyTu))).json();
    expect(kq.content.map(x => x.displayName)).toEqual([`Ten${kyTu}dac biet`]);
  });
}
test('TC-USR-39 Lọc vai trò ngoài danh sách', async () =>
  mongDoi(await admin.goi('GET', '/api/admin/users?role=ABC'), 400, 'Request không hợp lệ: kiểm tra JSON, trường được phép, UUID, role và status'));

for (const [ma, ten, sua, o] of [
  ['TC-USR-40', 'Sửa tên thành khoảng trắng', { displayName: '   ' }, 'displayName'],
  ['TC-USR-41', 'Sửa tên dài 101 ký tự', { displayName: a(101) }, 'displayName'],
  ['TC-USR-42', 'Sửa email sai định dạng', { email: 'khong-phai-email' }, 'email']
]) {
  test(`${ma} ${ten}`, async () => {
    await mongDoi(await admin.goi('PUT', '/api/admin/users/' + idCua(USER02), { displayName: 'Người dùng 02', email: USER02, ...sua }), 400, E502, o);
    expect(sql(`SELECT display_name FROM users WHERE email = '${USER02}'`)).toEqual([['Người dùng 02']]);
  });
}
test('TC-USR-43 Sửa người dùng kèm vai trò ADMIN', async () => {
  await mongDoi(await admin.goi('PUT', '/api/admin/users/' + idCua(USER02), { displayName: 'Người dùng 02', email: USER02, role: 'ADMIN' }), 400);
  expect(motGiaTri(`SELECT role FROM users WHERE email = '${USER02}'`)).toBe('USER');
});
test('TC-USR-44 Sửa người dùng không tồn tại', async () =>
  mongDoi(await admin.goi('PUT', '/api/admin/users/' + randomUUID(), { displayName: 'An', email: 'tc.usr44@vnwildlife.test' }), 404, 'Không tìm thấy người dùng'));
test('TC-LCK-12 Khóa người dùng không tồn tại', async () =>
  mongDoi(await admin.goi('PATCH', `/api/admin/users/${randomUUID()}/block`), 404, 'Không tìm thấy người dùng'));

test('TC-ADM-13 Thao tác ghi với mã CSRF sai', async () => {
  const res = await api.patch(`/api/admin/users/${idCua(USER02)}/block`, { headers: { 'X-CSRF-TOKEN': 'sai-ma-csrf' } });
  await mongDoi(res, 403, 'Không đủ quyền hoặc CSRF không hợp lệ');
  expect(motGiaTri(`SELECT status FROM users WHERE email = '${USER02}'`)).toBe('ACTIVE');
});

// ---------- Loài: giới hạn từng ô ----------
const url = n => 'https://a.vn/' + a(n - 13);
const nhieu = (n, tao) => Array.from({ length: n }, (_, i) => tao(i));
const VAN_BAN = ['identificationFeatures', 'habitat', 'distributionText', 'dangerDescription'];
for (const [ma, ten, sua, http, loi, o] of [
  ['TC-SPC-35', 'Tên loài chỉ có khoảng trắng', { displayName: '   ' }, 400, E506, 'displayName'],
  ['TC-SPC-36', 'Tên khoa học 255 ký tự', { scientificName: a(255) }, 201],
  ['TC-SPC-37', 'Tên khoa học 256 ký tự', { scientificName: a(256) }, 400, E506, 'scientificName'],
  ['TC-SPC-38', 'Một tên địa phương 150 ký tự', { localNames: [a(150)] }, 201],
  ['TC-SPC-39', 'Một tên địa phương 151 ký tự', { localNames: [a(151)] }, 400, E506, 'localNames'],
  ['TC-SPC-40', 'Bốn ô mô tả dài đúng 10.000 ký tự', Object.fromEntries(VAN_BAN.map(x => [x, a(10000)])), 201],
  ['TC-SPC-41', 'Đặc điểm nhận biết 10.001 ký tự', { identificationFeatures: a(10001) }, 400, E506, 'identificationFeatures'],
  ['TC-SPC-42', 'Môi trường sống 10.001 ký tự', { habitat: a(10001) }, 400, E506, 'habitat'],
  ['TC-SPC-43', 'Mô tả phân bố 10.001 ký tự', { distributionText: a(10001) }, 400, E506, 'distributionText'],
  ['TC-SPC-44', 'Giải thích nguy cơ 10.001 ký tự', { dangerDescription: a(10001) }, 400, E506, 'dangerDescription'],
  ['TC-SPC-45', 'Nguồn đánh giá bảo tồn 1.000 ký tự', { conservationSource: a(1000) }, 201],
  ['TC-SPC-46', 'Nguồn đánh giá bảo tồn 1.001 ký tự', { conservationSource: a(1001) }, 400, E506, 'conservationSource'],
  ['TC-SPC-47', '30 URL tham khảo', { referenceSources: nhieu(30, i => 'https://a.vn/' + i) }, 201],
  ['TC-SPC-48', '31 URL tham khảo', { referenceSources: nhieu(31, i => 'https://a.vn/' + i) }, 400, E506, 'referenceSources'],
  ['TC-SPC-49', 'URL tham khảo 2.048 ký tự', { referenceSources: [url(2048)] }, 201],
  ['TC-SPC-50', 'URL tham khảo 2.049 ký tự', { referenceSources: [url(2049)] }, 400, E506, 'referenceSources'],
  ['TC-SPC-51', 'Nhóm động vật ngoài danh sách', { animalGroup: 'DINOSAUR' }, 400, E204],
  ['TC-SPC-52', 'Mức bảo tồn ngoài danh sách', { conservationStatus: 'ABC' }, 400],
  ['TC-SPC-53', 'Giá trị nguy cơ ngoài danh sách', { dangerStatus: 'MAYBE' }, 400, E204],
  ['TC-SPC-54', 'Loại nguy cơ ngoài danh sách', { hazardTags: ['FIRE'] }, 400, E204]
]) {
  test(`${ma} ${ten}`, async () => {
    const tenLoai = 'Loài kiểm thử ' + ma.slice(-2);
    await mongDoi(await admin.goi('POST', '/api/admin/species', { displayName: tenLoai, ...sua }), http, ...[loi, o].filter(Boolean));
    expect(motGiaTri(`SELECT count(*) FROM species WHERE display_name = '${tenLoai}'`)).toBe(http === 201 ? '1' : '0');
  });
}
test('TC-SPC-55 Chọn nhiều loại nguy cơ, công khai vị trí', async () => {
  const gui = { displayName: 'Loài kiểm thử 55', animalGroup: 'REPTILE', conservationStatus: 'LC', dangerStatus: 'YES',
    hazardTags: ['BITE', 'SCRATCH', 'VENOM', 'DEFENSIVE_ATTACK'], locationVisibility: 'PUBLIC' };
  const { id } = await (await admin.goi('POST', '/api/admin/species', gui)).json();
  const luu = await (await admin.goi('GET', '/api/admin/species/' + id)).json();
  expect({ ...luu, hazardTags: luu.hazardTags.sort() }).toMatchObject({ ...gui, hazardTags: gui.hazardTags.sort() });
});
test('TC-SPC-56 Bài Wiki có liên kết javascript', async () => {
  const { id } = await (await admin.goi('POST', '/api/admin/species',
    { displayName: 'Loài kiểm thử 56', descriptionHtml: '<p><a href="javascript:alert(1)">Bấm</a> <a href="https://a.vn">Nguồn</a></p>' })).json();
  const bai = (await (await admin.goi('GET', '/api/species/' + id)).json()).descriptionHtml;
  expect(bai).toContain('Bấm'); expect(bai).toContain('https://a.vn'); expect(bai).not.toContain('javascript:');
});
test('TC-SPC-57 Sửa loài không tồn tại', async () =>
  mongDoi(await admin.goi('PUT', '/api/admin/species/' + randomUUID(), { displayName: 'Loài kiểm thử 57' }), 404, 'Không tìm thấy mục động vật'));

const khoaBia = () => motGiaTri(`SELECT cover_image_key FROM species WHERE id = '${ID_KHAC}'`);
test('TC-SPC-58 Ảnh bìa đúng 5 MB', async () => {
  const cu = khoaBia();
  await mongDoi(await admin.guiAnhBia(`/api/admin/species/${ID_KHAC}/cover-image`, fs.readFileSync(anh('exact_5MB.jpg'))), 200);
  expect(khoaBia()).not.toBe(cu);
});
test('TC-SPC-59 Ảnh bìa GIF', async () => {
  const cu = khoaBia();
  await mongDoi(await admin.guiAnhBia(`/api/admin/species/${ID_KHAC}/cover-image`, GIF, 'a.gif', 'image/gif'), 400, 'JPG hoặc PNG');
  expect(khoaBia()).toBe(cu);
});
test('TC-SPC-60 Ảnh bìa 5.000 × 4.001 điểm ảnh', async () => {
  const cu = khoaBia();
  await mongDoi(await admin.guiAnhBia(`/api/admin/species/${ID_KHAC}/cover-image`, taoPng(5000, 4001), 'a.png', 'image/png'), 400, '20 triệu điểm ảnh');
  expect(khoaBia()).toBe(cu);
});

// ---------- Kiểm duyệt ----------
for (const [ma, ten, thamSo, http, so] of [
  ['TC-REV-28', 'Cỡ trang hàng chờ bằng 1', 'size=1', 200, 1],
  ['TC-REV-29', 'Cỡ trang hàng chờ bằng 100', 'size=100', 200, 2],
  ['TC-REV-30', 'Cỡ trang hàng chờ bằng 0', 'size=0', 400],
  ['TC-REV-31', 'Cỡ trang hàng chờ bằng 101', 'size=101', 400]
]) {
  test(`${ma} ${ten}`, async ({ request }) => {
    xoaDongGop();
    await guiDongGop(request, token); await guiDongGop(request, token);
    const res = await admin.goi('GET', '/api/admin/submissions/pending?' + thamSo);
    await mongDoi(res, http, ...(http === 400 ? [E201] : []));
    if (so) expect((await res.json()).content).toHaveLength(so);
  });
}
const tuChoi = (id, reason) => admin.guiForm(`/admin/submissions/${id}/reject`, { reason });
const lyDo = id => motGiaTri(`SELECT rejection_reason FROM submissions WHERE id = '${id}'`);
test('TC-REV-32 Gửi lại đúng lý do từ chối đã lưu', async ({ request }) => {
  xoaDongGop();
  const id = await guiDongGop(request, token);
  await tuChoi(id, 'Ảnh quá mờ');
  const than = await (await tuChoi(id, 'Ảnh quá mờ')).text();
  expect(than).not.toContain('Đóng góp đã được xử lý; vui lòng tải lại');
  expect(motGiaTri(`SELECT count(*) FROM notifications WHERE submission_id = '${id}'`)).toBe('1');
});
test('TC-REV-33 Từ chối lại bằng lý do khác', async ({ request }) => {
  xoaDongGop();
  const id = await guiDongGop(request, token);
  await tuChoi(id, 'Ảnh quá mờ');
  expect(await (await tuChoi(id, 'Không thấy con vật')).text()).toContain('Đóng góp đã được xử lý; vui lòng tải lại');
  expect(lyDo(id)).toBe('Ảnh quá mờ');
});
test('TC-REV-34 Duyệt ảnh giống nhau nhưng khác byte', async ({ request }) => {
  xoaDongGop();
  const loai = motGiaTri("SELECT id FROM species WHERE model_class_code = 'Soc_Bung_Do'");
  for (let i = 0; i < 2; i++) { // anhKhacNhau: cùng hình, khác phần ghi chú trong tệp
    const id = await guiDongGop(request, token, { tep: anhKhacNhau() });
    await admin.guiForm(`/admin/submissions/${id}/approve`, { speciesId: loai });
  }
  expect(motGiaTri("SELECT count(*) FROM submissions WHERE status = 'APPROVED'")).toBe('2');
});
