// API ứng dụng: đăng ký, đăng nhập, phiên, hồ sơ, ảnh đại diện, khóa tài khoản.
const { test, expect } = require('@playwright/test');
const fs = require('fs');
const path = require('path');
const { sql, motGiaTri, napLaiDuLieu, xoaDongGop, GOC } = require('../helpers/db');
const { ADMIN, USER01, USER02, matKhau, anh, anhNho, tokenApp } = require('../helpers/du-lieu');
const { phienAdmin, coGps } = require('../helpers/api');

const ID_USER01 = '00000000-0000-4000-a000-000000000003';
const E103 = 'Email hoặc mật khẩu không hợp lệ';
const E101 = 'Dữ liệu đăng nhập không hợp lệ';
const E102 = 'JSON xác thực không hợp lệ';
const E104 = 'Bearer token hợp lệ';
const E105 = 'Phiên làm mới không hợp lệ hoặc đã hết hạn. Vui lòng đăng nhập lại.';
const E108 = 'trường không được phép';

let admin, api;
test.beforeAll(async ({ playwright, baseURL }) => {
  napLaiDuLieu();
  api = await playwright.request.newContext({ baseURL });
  admin = await phienAdmin(api);
});
test.afterAll(() => api.dispose());

// Kiểm tra mã HTTP và các chữ phải có trong phản hồi.
async function mongDoi(res, ma, ...chu) {
  const than = await res.text();
  expect(res.status(), than.slice(0, 300)).toBe(ma);
  for (const c of chu) expect(than).toContain(c);
  return than.startsWith('{') ? JSON.parse(than) : than;
}
const soTaiKhoan = email => motGiaTri(`SELECT count(*) FROM users WHERE lower(email) = lower('${email}')`);
const dangKy = (request, data) => request.post('/api/auth/register', { data: { displayName: 'An', password: 'Abc12345', ...data } });
const dangNhap = (request, email, password = matKhau(email)) => request.post('/api/auth/login', { data: { email, password } });
const lamMoi = (request, refreshToken) => request.post('/api/auth/refresh', { data: { refreshToken } });
const layMe = (request, token) => request.get('/api/me', { headers: { Authorization: 'Bearer ' + token } });
const taoThu = async (request, email) => { // tài khoản thử, trả về kết quả đăng nhập
  await mongDoi(await dangKy(request, { email }), 201);
  return mongDoi(await dangNhap(request, email, 'Abc12345'), 200);
};

// ---------- Đăng ký ----------
test('TC-REG-01 Đăng ký với ba ô hợp lệ', async ({ request }) => {
  const email = 'tc.reg01@vnwildlife.test';
  const res = await dangKy(request, { email });
  await mongDoi(res, 201);
  expect(await res.text()).not.toMatch(/password|Abc12345|\$2[ab]\$/i);
  const phien = await mongDoi(await dangNhap(request, email, 'Abc12345'), 200);
  const me = await layMe(request, phien.accessToken);
  expect(await mongDoi(me, 200)).toMatchObject({ email, displayName: 'An', role: 'USER', status: 'ACTIVE' });
  expect(await me.text()).not.toMatch(/password|\$2[ab]\$/i);
});
test('TC-REG-02 Email viết hoa và có khoảng trắng được chuẩn hóa', async ({ request }) => {
  await mongDoi(await dangKy(request, { email: '  TC.Reg02@VnWildlife.Test  ' }), 201);
  expect(motGiaTri("SELECT count(*) FROM users WHERE email = 'tc.reg02@vnwildlife.test'")).toBe('1');
  await mongDoi(await dangNhap(request, 'tc.reg02@vnwildlife.test', 'Abc12345'), 200);
});
test('TC-REG-03 Email đã tồn tại, chỉ khác chữ hoa chữ thường', async ({ request }) => {
  await mongDoi(await dangKy(request, { email: 'USER01@vnwildlife.test' }), 409, 'Email đã được sử dụng');
  expect(soTaiKhoan(USER01)).toBe('1');
});
const email254 = d => `${'a'.repeat(64)}@${'b'.repeat(63)}.${'c'.repeat(63)}.${'d'.repeat(d)}.vn`;
for (const [ma, ten, data, oSai] of [
  ['04', 'Bỏ trống email', { email: '' }, 'email'],
  ['05', 'Email sai định dạng', { email: 'khong-phai-email' }, 'email'],
  ['07', 'Email dài 255 ký tự', { email: email254(59) }, 'email'],
  ['08', 'Tên hiển thị chỉ có khoảng trắng', { email: 'tc.reg08@vnwildlife.test', displayName: '   ' }, 'displayName'],
  ['11', 'Tên hiển thị 101 ký tự', { email: 'tc.reg11@vnwildlife.test', displayName: 'A'.repeat(101) }, 'displayName'],
  ['12', 'Mật khẩu 7 ký tự', { email: 'tc.reg12@vnwildlife.test', password: 'Abc1234' }, 'password'],
  ['15', 'Mật khẩu 73 byte', { email: 'tc.reg15@vnwildlife.test', password: 'a'.repeat(73) }, 'password'],
  ['17', 'Mật khẩu tiếng Việt 75 byte', { email: 'tc.reg17@vnwildlife.test', password: 'ệ'.repeat(25) }, '72 byte']
]) test(`TC-REG-${ma} ${ten}`, async ({ request }) => {
  const truoc = motGiaTri('SELECT count(*) FROM users');
  const loi = await mongDoi(await dangKy(request, data), 400, 'Dữ liệu đăng ký không hợp lệ');
  expect(loi.errors.join('; ')).toContain(oSai);
  expect(motGiaTri('SELECT count(*) FROM users')).toBe(truoc);
});
test('TC-REG-06 Email dài 254 ký tự', async ({ request }) => {
  const email = email254(58);
  expect(email).toHaveLength(254);
  try { await mongDoi(await dangKy(request, { email }), 201); }
  finally { sql(`DELETE FROM users WHERE email = '${email}'`); }
});
for (const [ma, n] of [['09', 1], ['10', 100]]) test(`TC-REG-${ma} Tên hiển thị ${n} ký tự`, async ({ request }) => {
  const email = `tc.reg${ma}@vnwildlife.test`;
  await mongDoi(await dangKy(request, { email, displayName: 'A'.repeat(n) }), 201);
  expect(motGiaTri(`SELECT display_name FROM users WHERE email = '${email}'`)).toBe('A'.repeat(n));
});
for (const [ma, ten, mk] of [['13', 'Mật khẩu 8 ký tự, không có chữ hoa và ký tự đặc biệt', 'abcdefgh'],
  ['14', 'Mật khẩu 72 byte', 'a'.repeat(72)], ['16', 'Mật khẩu tiếng Việt đúng 72 byte', 'ệ'.repeat(24)]])
  test(`TC-REG-${ma} ${ten}`, async ({ request }) => {
    const email = `tc.reg${ma}@vnwildlife.test`;
    await mongDoi(await dangKy(request, { email, password: mk }), 201);
    await mongDoi(await dangNhap(request, email, mk), 200, 'accessToken');
  });
for (const [ma, ten, them] of [['18', 'Tự gán vai trò ADMIN khi đăng ký', { role: 'ADMIN' }], ['19', 'Tự gán trạng thái khi đăng ký', { status: 'ACTIVE' }]])
  test(`TC-REG-${ma} ${ten}`, async ({ request }) => {
    const email = `tc.reg${ma}@vnwildlife.test`;
    await mongDoi(await dangKy(request, { email, ...them }), 400, E108);
    await mongDoi(await dangNhap(request, email, 'Abc12345'), 401);
    expect(soTaiKhoan(email)).toBe('0');
  });

// ---------- Đăng nhập ----------
test('TC-LOG-01 Tài khoản USER đang hoạt động, đúng mật khẩu', async ({ request }) => {
  const phien = await mongDoi(await dangNhap(request, USER01), 200);
  expect(phien).toMatchObject({ tokenType: 'Bearer', expiresIn: 900 });
  expect((await mongDoi(await layMe(request, phien.accessToken), 200)).email).toBe(USER01);
});
test('TC-LOG-02 Email đăng nhập viết hoa', async ({ request }) => {
  expect((await mongDoi(await dangNhap(request, USER01.toUpperCase(), matKhau(USER01)), 200)).accessToken).toBeTruthy();
});
test('TC-LOG-03 Tài khoản ADMIN đăng nhập được ứng dụng', async ({ request }) => {
  const phien = await mongDoi(await dangNhap(request, ADMIN), 200);
  expect((await mongDoi(await layMe(request, phien.accessToken), 200)).role).toBe('ADMIN');
});
for (const [ma, ten, email, mk, http, cau] of [
  ['04', 'Email không tồn tại', 'khongco@vnwildlife.test', 'Abc12345', 401, E103],
  ['05', 'Tài khoản đang hoạt động, sai mật khẩu', USER01, 'SaiMatKhau1', 401, E103],
  ['06', 'Mật khẩu đúng chữ nhưng sai hoa thường', USER01, matKhau(USER01).toLowerCase(), 401, E103],
  ['07', 'Tài khoản bị khóa, sai mật khẩu', 'blocked01@vnwildlife.test', 'SaiMatKhau1', 401, E103],
  ['08', 'Tài khoản bị khóa, đúng mật khẩu', 'blocked01@vnwildlife.test', undefined, 403, 'Tài khoản của bạn đã bị khóa. Vui lòng liên hệ quản trị viên.']
]) test(`TC-LOG-${ma} ${ten}`, async ({ request }) => {
  const res = await dangNhap(request, email, mk);
  await mongDoi(res, http, cau);
  expect(await res.text()).not.toContain('accessToken');
  if (http === 401) expect(await res.text()).not.toContain('khóa');
});
for (const [ma, ten, data, oSai] of [
  ['09', 'Thiếu email', { password: 'Abc12345' }, 'email'],
  ['10', 'Thiếu mật khẩu', { email: USER01 }, 'password'],
  ['11', 'Email đăng nhập sai định dạng', { email: 'khong-phai-email', password: 'Abc12345' }, 'email'],
  ['12', 'Mật khẩu đăng nhập dài 73 byte', { email: USER01, password: 'a'.repeat(73) }, 'password']
]) test(`TC-LOG-${ma} ${ten}`, async ({ request }) => {
  const loi = await mongDoi(await request.post('/api/auth/login', { data }), 400, E101);
  expect(loi.errors.join('; ')).toContain(oSai);
});
// Gửi nguyên chuỗi (Buffer) để Playwright không tự sửa JSON.
const guiJsonHong = request => request.post('/api/auth/login', { headers: { 'Content-Type': 'application/json' }, data: Buffer.from(`{"email":"${USER01}",`) });
test('TC-LOG-13 JSON đăng nhập bị hỏng', async ({ request }) => { await mongDoi(await guiJsonHong(request), 400, E102); });
test('TC-LOG-14 Đăng nhập kèm trường lạ', async ({ request }) => {
  const res = await request.post('/api/auth/login', { data: { email: USER01, password: matKhau(USER01), role: 'ADMIN' } });
  await mongDoi(res, 400, E102);
  expect(await res.text()).not.toContain('accessToken');
});
test('TC-LOG-15 Nhập sai nhiều lần không làm khóa tài khoản', async ({ request }) => {
  for (let i = 0; i < 10; i++) await mongDoi(await dangNhap(request, USER02, 'SaiMatKhau1'), 401);
  await mongDoi(await dangNhap(request, USER02), 200);
});
// Hai ca này cần token sống ngắn. Chạy backend với biến APP_JWT_ACCESS_TOKEN_TTL=PT40S rồi chạy riêng hai ca.
for (const [ma, ten, lech, http] of [['16', 'Dùng token ngay trước khi hết hạn', -10, 200], ['17', 'Dùng token sau khi hết hạn', 3, 401]])
  test(`TC-LOG-${ma} ${ten}`, async ({ request }) => {
    const phien = await mongDoi(await dangNhap(request, USER01), 200);
    test.skip(phien.expiresIn > 120, 'Cần chạy backend với APP_JWT_ACCESS_TOKEN_TTL=PT40S');
    test.setTimeout(180_000);
    await new Promise(r => setTimeout(r, Date.parse(phien.expiresAt) + lech * 1000 - Date.now()));
    await mongDoi(await layMe(request, phien.accessToken), http, http === 200 ? USER01 : E104);
  });
test('TC-LOG-18 Gọi API ứng dụng không có token', async ({ request }) => { await mongDoi(await request.get('/api/me'), 401, E104); });
test('TC-LOG-19 Token bị sửa nội dung', async ({ request }) => {
  const { accessToken } = await mongDoi(await dangNhap(request, USER01), 200);
  const giua = Math.floor(accessToken.length / 2);
  const sua = accessToken.slice(0, giua) + (accessToken[giua] === 'A' ? 'B' : 'A') + accessToken.slice(giua + 1);
  const res = await layMe(request, sua);
  await mongDoi(res, 401);
  expect(await res.text()).not.toContain(USER01);
});
test('TC-LOG-20 Gọi chức năng không thuộc phiên ứng dụng', async ({ request }) => {
  const headers = await tokenApp(request, USER01);
  await mongDoi(await request.delete('/api/me', { headers }), 403, 'Không đủ quyền truy cập');
  expect(await mongDoi(await request.get('/api/me', { headers }), 200)).toMatchObject({ email: USER01, status: 'ACTIVE' });
});
test('TC-LOG-30 Làm mới phiên bằng refresh token hợp lệ', async ({ request }) => {
  const cu = await mongDoi(await dangNhap(request, USER01), 200);
  const moi = await mongDoi(await lamMoi(request, cu.refreshToken), 200);
  expect(moi.expiresIn).toBe(900);
  expect(moi.refreshToken).not.toBe(cu.refreshToken);
  // Database lưu thời gian đến micro giây nên so theo mili giây.
  expect(Date.parse(moi.refreshExpiresAt)).toBe(Date.parse(cu.refreshExpiresAt));
  expect((await mongDoi(await layMe(request, moi.accessToken), 200)).email).toBe(USER01);
});
test('TC-LOG-31 Dùng lại refresh token cũ', async ({ request }) => {
  const cu = await mongDoi(await dangNhap(request, USER01), 200);
  await mongDoi(await lamMoi(request, cu.refreshToken), 200);
  await mongDoi(await lamMoi(request, cu.refreshToken), 401, E105);
});
test('TC-LOG-32 Refresh token sai định dạng', async ({ request }) => { await mongDoi(await lamMoi(request, 'abc'), 401, E105); });
test('TC-LOG-33 Refresh token để trống', async ({ request }) => {
  expect((await mongDoi(await lamMoi(request, ''), 400, E101)).errors.join()).toContain('refreshToken');
});
test('TC-LOG-34 Refresh token quá 7 ngày', async ({ request }) => {
  const phien = await mongDoi(await dangNhap(request, USER01), 200);
  sql(`UPDATE auth_refresh_sessions SET expires_at = now() - interval '1 minute' WHERE user_id = '${ID_USER01}'`);
  await mongDoi(await lamMoi(request, phien.refreshToken), 401, E105);
});
const dangXuat = (request, refreshToken) => request.post('/api/auth/logout', { data: { refreshToken } });
test('TC-LOG-35 Làm mới phiên sau khi đăng xuất', async ({ request }) => {
  const phien = await mongDoi(await dangNhap(request, USER01), 200);
  await mongDoi(await dangXuat(request, phien.refreshToken), 204);
  await mongDoi(await lamMoi(request, phien.refreshToken), 401, E105);
});
test('TC-LOG-36 JWT đã cấp sau khi đăng xuất', async ({ request }) => {
  const phien = await mongDoi(await dangNhap(request, USER01), 200);
  await mongDoi(await dangXuat(request, phien.refreshToken), 204);
  await mongDoi(await layMe(request, phien.accessToken), 200, USER01);
});

// ---------- Hồ sơ ----------
const doiTen = (request, headers, data) => request.patch('/api/me', { headers, data });
test('TC-PRO-01 Xem hồ sơ của mình', async ({ request }) => {
  const res = await request.get('/api/me', { headers: await tokenApp(request, USER01) });
  expect(await mongDoi(res, 200)).toMatchObject({ email: USER01, displayName: 'Người dùng 01', role: 'USER' });
  expect(await res.text()).not.toMatch(/password|\$2[ab]\$/i);
});
test('TC-PRO-02 Đổi tên có khoảng trắng hai đầu', async ({ request }) => {
  await mongDoi(await doiTen(request, await tokenApp(request, USER01), { displayName: '  Băng Tuyết  ' }), 200);
  const sau = await mongDoi(await request.get('/api/me', { headers: await tokenApp(request, USER01) }), 200);
  expect(sau).toMatchObject({ displayName: 'Băng Tuyết', email: USER01, role: 'USER' });
});
test('TC-PRO-03 Đổi tên không làm mất ảnh đại diện', async ({ request }) => {
  const headers = await tokenApp(request, USER01);
  await mongDoi(await doiAnh(request, headers, 'ok_small.jpg'), 200);
  const truoc = await (await request.get('/api/me/avatar', { headers })).body();
  expect((await mongDoi(await doiTen(request, headers, { displayName: 'Tên mới' }), 200)).displayName).toBe('Tên mới');
  expect(truoc.equals(await (await request.get('/api/me/avatar', { headers })).body())).toBe(true);
});
for (const [ma, ten, data] of [['04', 'Đổi tên chỉ có khoảng trắng', { displayName: '   ' }], ['07', 'Đổi tên dài 101 ký tự', { displayName: 'A'.repeat(101) }],
  ['08', 'Đổi tên gửi kèm email', { displayName: 'An', email: 'khac@vnwildlife.test' }]]) test(`TC-PRO-${ma} ${ten}`, async ({ request }) => {
  const headers = await tokenApp(request, USER02);
  await mongDoi(await doiTen(request, headers, data), 400, ...(ma === '04' ? ['displayName'] : []));
  expect(await mongDoi(await request.get('/api/me', { headers }), 200)).toMatchObject({ displayName: 'Người dùng 02', email: USER02 });
});
for (const [ma, n] of [['05', 1], ['06', 100]]) test(`TC-PRO-${ma} Đổi tên dài ${n} ký tự`, async ({ request }) => {
  expect((await mongDoi(await doiTen(request, await tokenApp(request, USER01), { displayName: 'A'.repeat(n) }), 200)).displayName).toBe('A'.repeat(n));
});

// ---------- Ảnh đại diện ----------
const doiAnh = (request, headers, tep) => request.put('/api/me/avatar', { headers, multipart: {
  image: { name: tep, mimeType: tep.endsWith('.png') ? 'image/png' : tep.endsWith('.gif') ? 'image/gif' : 'image/jpeg', buffer: fs.readFileSync(anh(tep)) } } });
// Thư mục ảnh đại diện mà backend kiểm thử đang dùng. Chạy backend kiểu khác thì đặt biến THU_MUC_AVATAR.
const tepAvatar = () => {
  const khoa = motGiaTri(`SELECT avatar_image_key FROM users WHERE id = '${ID_USER01}'`);
  return khoa && path.join(process.env.THU_MUC_AVATAR || path.join(GOC, 'postman/uploads-test/user-avatars'), khoa);
};
test('TC-AVA-01 Thay ảnh đại diện bằng JPEG', async ({ request }) => {
  const headers = await tokenApp(request, USER01);
  await mongDoi(await doiAnh(request, headers, 'ok_small.jpg'), 200);
  const cu = tepAvatar(), anhCu = await (await request.get('/api/me/avatar', { headers })).body();
  expect(fs.existsSync(cu), 'Không thấy ảnh cũ, kiểm tra biến THU_MUC_AVATAR').toBe(true);
  await mongDoi(await doiAnh(request, headers, 'ok_1MB.jpg'), 200);
  const res = await request.get('/api/me/avatar', { headers });
  expect(res.status()).toBe(200);
  expect(anhCu.equals(await res.body())).toBe(false);
  expect(fs.existsSync(tepAvatar())).toBe(true);
  expect(fs.existsSync(cu)).toBe(false);
});
test('TC-AVA-02 Ảnh đại diện PNG 10.000 × 2.000', async ({ request }) => {
  await mongDoi(await doiAnh(request, await tokenApp(request, USER01), 'wide_10000x2000.png'), 200);
});
for (const [ma, ten, tep, http, cau] of [
  ['03', 'Ảnh đại diện rộng 10.001 điểm ảnh', 'wide_10001.png', 400, 'Ảnh tối đa 20 triệu điểm ảnh, mỗi chiều không quá 10.000 pixel'],
  ['04', 'Tệp chữ đổi đuôi thành .jpg', 'text_as.jpg', 400, 'Chỉ nhận'],
  ['05', 'Ảnh đại diện GIF', 'a.gif', 400, 'Chỉ nhận'],
  ['06', 'Ảnh đại diện 5 MB cộng 1 byte', 'over_5MB.jpg', 413, 'Ảnh tối đa 5 MB, kể cả sau xử lý metadata']
]) test(`TC-AVA-${ma} ${ten}`, async ({ request }) => {
  const headers = await tokenApp(request, USER01);
  await mongDoi(await doiAnh(request, headers, 'ok_small.jpg'), 200);
  const cu = await (await request.get('/api/me/avatar', { headers })).body();
  await mongDoi(await doiAnh(request, headers, tep), http, cau);
  expect(cu.equals(await (await request.get('/api/me/avatar', { headers })).body())).toBe(true);
});
test('TC-AVA-07 Đổi ảnh nhưng không gửi tệp', async ({ request }) => {
  await mongDoi(await request.put('/api/me/avatar', { headers: await tokenApp(request, USER01), multipart: { khac: 'x' } }), 400, 'Vui lòng gửi ảnh trong trường image');
});
test('TC-AVA-08 Tải ảnh đại diện khi chưa có ảnh', async ({ request }) => {
  await mongDoi(await request.get('/api/me/avatar', { headers: await tokenApp(request, USER02) }), 404, 'Không tìm thấy ảnh');
});
test('TC-AVA-09 Gỡ ảnh đại diện đang có', async ({ request }) => {
  const headers = await tokenApp(request, USER01);
  await mongDoi(await doiAnh(request, headers, 'ok_small.jpg'), 200);
  const cu = tepAvatar();
  expect(fs.existsSync(cu), 'Không thấy ảnh cũ, kiểm tra biến THU_MUC_AVATAR').toBe(true);
  expect((await request.delete('/api/me/avatar', { headers })).ok()).toBe(true);
  await mongDoi(await request.get('/api/me/avatar', { headers }), 404);
  expect(fs.existsSync(cu)).toBe(false);
});
test('TC-AVA-10 Gỡ ảnh khi chưa có ảnh', async ({ request }) => {
  const headers = await tokenApp(request, USER02);
  const truoc = await mongDoi(await request.get('/api/me', { headers }), 200);
  expect((await request.delete('/api/me/avatar', { headers })).ok()).toBe(true);
  expect(await mongDoi(await request.get('/api/me', { headers }), 200)).toEqual(truoc);
});
test('TC-AVA-11 Ảnh đại diện trả về đã xóa GPS và không lưu đệm', async ({ request }) => {
  const headers = await tokenApp(request, USER01);
  expect(coGps(fs.readFileSync(anh('gps.jpg'))), 'Ảnh gốc phải có GPS').toBe(true);
  await mongDoi(await doiAnh(request, headers, 'gps.jpg'), 200);
  const res = await request.get('/api/me/avatar', { headers });
  expect(coGps(await res.body())).toBe(false);
  expect(res.headers()['cache-control']).toContain('no-store');
  expect(res.headers()['x-content-type-options']).toBe('nosniff');
});
test('TC-AVA-12 Quản trị viên xem ảnh đại diện của người dùng', async ({ request }) => {
  const headers = await tokenApp(request, USER01);
  await mongDoi(await doiAnh(request, headers, 'ok_small.jpg'), 200);
  const res = await api.get(`/api/admin/users/${ID_USER01}/avatar`);
  expect(res.status()).toBe(200);
  expect((await res.body()).equals(await (await request.get('/api/me/avatar', { headers })).body())).toBe(true);
});
test('TC-AVA-13 Người dùng khác lấy ảnh đại diện qua API quản trị', async ({ request }) => {
  await mongDoi(await doiAnh(request, await tokenApp(request, USER01), 'ok_small.jpg'), 200);
  await mongDoi(await request.get(`/api/admin/users/${ID_USER01}/avatar`, { headers: await tokenApp(request, USER02) }), 401, 'Vui lòng đăng nhập');
});

// ---------- Khóa và mở khóa ----------
const khoa = id => admin.goi('PATCH', `/api/admin/users/${id}/block`);
const moKhoa = id => admin.goi('PATCH', `/api/admin/users/${id}/unblock`);
const trangThai = id => motGiaTri(`SELECT status FROM users WHERE id = '${id}'`);
test('TC-LCK-03 Tự khóa chính mình', async () => {
  const id = motGiaTri(`SELECT id FROM users WHERE email = '${ADMIN}'`);
  await mongDoi(await khoa(id), 400, 'Không thể tự khóa tài khoản đang đăng nhập');
  expect(trangThai(id)).toBe('ACTIVE');
});
test('TC-LCK-04 Khóa tài khoản đã bị khóa', async () => {
  const id = '00000000-0000-4000-a000-000000000005';
  expect((await khoa(id)).ok()).toBe(true);
  expect(trangThai(id)).toBe('BLOCKED');
});
test('TC-LCK-05 Mở khóa tài khoản đang hoạt động', async ({ request }) => {
  const headers = await tokenApp(request, USER02), id = '00000000-0000-4000-a000-000000000004';
  expect((await moKhoa(id)).ok()).toBe(true);
  expect(trangThai(id)).toBe('ACTIVE');
  await mongDoi(await request.get('/api/me', { headers }), 200, USER02);
});
test('TC-LCK-06 Dùng token cũ khi tài khoản đang bị khóa', async ({ request }) => {
  const phien = await taoThu(request, 'tc.lck06@vnwildlife.test');
  expect((await khoa(phien.user.id)).ok()).toBe(true);
  const res = await layMe(request, phien.accessToken);
  await mongDoi(res, 401);
  expect(await res.text()).not.toContain('tc.lck06');
});
test('TC-LCK-07 Dùng token cũ sau khi mở khóa', async ({ request }) => {
  const email = 'tc.lck07@vnwildlife.test', cu = await taoThu(request, email);
  expect((await khoa(cu.user.id)).ok()).toBe(true);
  expect((await moKhoa(cu.user.id)).ok()).toBe(true);
  await mongDoi(await layMe(request, cu.accessToken), 401);
  const moi = await mongDoi(await dangNhap(request, email, 'Abc12345'), 200);
  await mongDoi(await layMe(request, moi.accessToken), 200, email);
});
test('TC-LCK-11 Làm mới phiên sau khi khóa rồi mở khóa', async ({ request }) => {
  const phien = await taoThu(request, 'tc.lck11@vnwildlife.test');
  expect((await khoa(phien.user.id)).ok()).toBe(true);
  await mongDoi(await lamMoi(request, phien.refreshToken), 401, E105);
  expect((await moKhoa(phien.user.id)).ok()).toBe(true);
  await mongDoi(await lamMoi(request, phien.refreshToken), 401, E105);
});

test('TC-NFR-12 Thông báo lỗi không lộ thông tin nội bộ', async ({ request }) => {
  const res = await guiJsonHong(request);
  await mongDoi(res, 400);
  expect(await res.text()).not.toMatch(/Exception|\bat org\.|\bat java\.|SELECT |INSERT |[A-Z]:[\\/]|\.java|jackson/i);
});
