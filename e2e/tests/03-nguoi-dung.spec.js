// REQ-24, REQ-25: quản lý người dùng, khóa và mở khóa tài khoản.
const { test, expect } = require('@playwright/test');
const { sql, motGiaTri, napLaiDuLieu } = require('../helpers/db');
const { ADMIN2, USER01, USER02 } = require('../helpers/du-lieu');
const { dangNhapAdmin, timNguoiDung } = require('../helpers/trang');

const DS = '[data-users-body] tr';
const THU = 'tc.lck@vnwildlife.test';
const MK_THU = 'Abc12345';

// Tạo người dùng bằng form trên trang.
async function themNguoiDung(page, ten, email, mk) {
  await page.goto('/admin/users');
  await page.getByRole('button', { name: '+ Thêm người dùng' }).click();
  const form = page.getByRole('dialog', { name: 'Thêm người dùng' });
  await form.getByLabel('Tên hiển thị').fill(ten);
  await form.getByLabel('Email').fill(email);
  await form.getByLabel('Mật khẩu').fill(mk);
  await form.getByRole('button', { name: 'Thêm người dùng' }).click();
  await expect(page.getByText('Đã thêm người dùng.')).toBeVisible();
}

async function doiTrangThai(page, email, nut, thongBao) {
  const dong = await timNguoiDung(page, email);
  await dong.getByRole('button', { name: nut }).click();
  await page.getByRole('dialog').getByRole('button', { name: nut }).click();
  await expect(page.getByText(thongBao)).toBeVisible();
  return dong;
}

test.beforeEach(async ({ page }) => {
  napLaiDuLieu();
  await dangNhapAdmin(page);
});

test('TC-USR-01 Danh sách người dùng mới nhất ở trên', async ({ page }) => {
  // Dữ liệu mẫu có 15 tài khoản, thêm 10 tài khoản để đủ hơn một trang.
  sql(`INSERT INTO users (id, email, password_hash, display_name, role, status, created_at)
       SELECT gen_random_uuid(), 'tc.ds' || i || '@vnwildlife.test', 'x', 'Danh sách ' || i, 'USER', 'ACTIVE', now() + (i || ' seconds')::interval
       FROM generate_series(1, 10) i`);
  await page.goto('/admin/users');
  await expect(page.locator(DS)).toHaveCount(20);
  await expect(page.locator('.users-table thead th'))
    .toHaveText(['TÊN HIỂN THỊ', 'EMAIL', 'VAI TRÒ', 'TRẠNG THÁI', 'NGÀY TẠO', 'THAO TÁC']);
  const dung = sql('SELECT email FROM users ORDER BY created_at DESC, id DESC LIMIT 20').map(d => d[0]);
  await expect(page.locator(`${DS} td.users-email`)).toHaveText(dung);
});

test('TC-USR-02 Tìm người dùng theo email', async ({ page }) => {
  await page.goto('/admin/users');
  await expect(page.locator('[data-users-loading]')).toBeHidden();
  await page.getByLabel('Tên hoặc email').fill('USER01');
  await page.getByRole('button', { name: 'Tìm kiếm' }).click();
  await expect(page.locator(`${DS} td.users-email`)).toHaveText([USER01]);
});

test('TC-USR-04 Lọc tài khoản đang bị khóa', async ({ page }) => {
  const tong = motGiaTri("SELECT count(*) FROM users WHERE status = 'BLOCKED'");
  await page.goto('/admin/users');
  await expect(page.locator('[data-users-loading]')).toBeHidden();
  await page.getByLabel('Trạng thái').selectOption({ label: 'Đã khóa' });
  await page.getByRole('button', { name: 'Tìm kiếm' }).click();
  await expect(page.locator('[data-users-total]')).toHaveText(`${tong} người dùng`);
  await expect(page.locator(`${DS} .users-state`)).toHaveText(Array(Number(tong)).fill('Đã khóa'));
});

test('TC-USR-16 Thêm người dùng hợp lệ', async ({ page }) => {
  await themNguoiDung(page, 'Người thử', 'TC.usr16@vnwildlife.test', MK_THU);
  const dong = await timNguoiDung(page, 'tc.usr16@vnwildlife.test');
  await expect(dong.locator('td.users-email')).toHaveText('tc.usr16@vnwildlife.test'); // đã đổi sang chữ thường
  await expect(dong).toContainText('Người dùng');
  await expect(dong).toContainText('Đang hoạt động');
});

test('TC-USR-17 Form thêm người dùng không có ô vai trò, trạng thái', async ({ page }) => {
  await page.goto('/admin/users');
  await page.getByRole('button', { name: '+ Thêm người dùng' }).click();
  const o = page.getByRole('dialog', { name: 'Thêm người dùng' }).locator('input:visible, select:visible, textarea:visible');
  await expect(o).toHaveCount(3);
  expect(await o.evaluateAll(ds => ds.map(x => x.name))).toEqual(['displayName', 'email', 'password']);
});

test('TC-USR-23 Sửa tên, giữ nguyên email', async ({ page }) => {
  const dong = await timNguoiDung(page, USER02);
  await dong.getByRole('button', { name: 'Sửa' }).click();
  const form = page.getByRole('dialog', { name: 'Sửa thông tin người dùng' });
  await expect(form.getByLabel('Email')).toHaveValue(USER02);
  await form.getByLabel('Tên hiển thị').fill('Tên đã sửa');
  await form.getByRole('button', { name: 'Lưu thay đổi' }).click();
  await expect(page.getByText('Đã cập nhật thông tin người dùng.')).toBeVisible();
  expect(sql(`SELECT display_name, role, status FROM users WHERE email = '${USER02}'`)).toEqual([['Tên đã sửa', 'USER', 'ACTIVE']]);
});

test('TC-USR-24 Sửa email trùng tài khoản khác', async ({ page }) => {
  const id = motGiaTri(`SELECT id FROM users WHERE email = '${USER02}'`);
  const dong = await timNguoiDung(page, USER02);
  await dong.getByRole('button', { name: 'Sửa' }).click();
  const form = page.getByRole('dialog', { name: 'Sửa thông tin người dùng' });
  await expect(form.getByLabel('Email')).toHaveValue(USER02);
  await form.getByLabel('Email').fill(USER01);
  await form.getByRole('button', { name: 'Lưu thay đổi' }).click();
  await expect(form.getByRole('alert')).toContainText('Email đã được sử dụng');
  expect(motGiaTri(`SELECT email FROM users WHERE id = '${id}'`)).toBe(USER02);
});

test('TC-LCK-01 Khóa tài khoản đang hoạt động', async ({ page }) => {
  await themNguoiDung(page, 'Tài khoản thử khóa', THU, MK_THU);
  const dong = await doiTrangThai(page, THU, 'Khóa tài khoản', 'Đã khóa tài khoản.');
  await expect(dong.locator('.users-state')).toHaveText('Đã khóa');
});

test('TC-LCK-02 Mở khóa tài khoản', async ({ page, request }) => {
  await themNguoiDung(page, 'Tài khoản thử khóa', THU, MK_THU);
  await doiTrangThai(page, THU, 'Khóa tài khoản', 'Đã khóa tài khoản.');
  const dangNhapApp = () => request.post('/api/auth/login', { data: { email: THU, password: MK_THU } });
  expect((await dangNhapApp()).status()).toBe(403);
  const dong = await doiTrangThai(page, THU, 'Mở khóa tài khoản', 'Đã mở khóa tài khoản.');
  await expect(dong.locator('.users-state')).toHaveText('Đang hoạt động');
  expect((await dangNhapApp()).status()).toBe(200);
});

test('TC-LCK-08 Phiên web của quản trị viên bị khóa', async ({ page, browser }) => {
  // Trình duyệt thứ hai, có cookie riêng, dành cho admin2.
  const trinhDuyet2 = await browser.newContext();
  const page2 = await trinhDuyet2.newPage();
  await dangNhapAdmin(page2, ADMIN2);
  await doiTrangThai(page, ADMIN2, 'Khóa tài khoản', 'Đã khóa tài khoản.');
  await page2.getByRole('link', { name: 'Đóng góp', exact: true }).click();
  await expect(page2).toHaveURL(/\/admin\/login/);
  await doiTrangThai(page, ADMIN2, 'Mở khóa tài khoản', 'Đã mở khóa tài khoản.');
  await page2.goto('/admin/dashboard');
  await expect(page2).toHaveURL(/\/admin\/login/);
  await trinhDuyet2.close();
});

const taiXong = page => expect(page.locator('[data-users-loading]')).toBeHidden();

test('TC-USR-45 Chuyển trang danh sách người dùng', async ({ page }) => {
  await page.goto('/admin/users');
  await page.getByLabel('Mỗi trang').selectOption('10');
  await expect(page.locator(DS)).toHaveCount(10);
  const email = () => page.locator(`${DS} td.users-email`).allTextContents();
  const trang1 = await email();
  await expect(page.getByRole('button', { name: 'Trước' })).toBeDisabled();
  await page.getByRole('button', { name: 'Sau' }).click();
  await expect(page.locator('[data-page-label]')).toHaveText(/^Trang 2 \//);
  expect((await email()).some(e => trang1.includes(e))).toBe(false); // không lặp người của trang 1
  await page.getByRole('button', { name: 'Trước' }).click();
  await expect(page.locator('[data-page-label]')).toHaveText(/^Trang 1 \//);
  expect(await email()).toEqual(trang1);
});

test('TC-USR-46 Đặt lại bộ lọc người dùng', async ({ page }) => {
  await page.goto('/admin/users');
  await taiXong(page);
  await page.getByLabel('Tên hoặc email').fill('user01');
  await page.getByLabel('Vai trò').selectOption('USER');
  await page.getByRole('button', { name: 'Tìm kiếm' }).click();
  await expect(page.locator(DS)).toHaveCount(1);
  await page.getByRole('button', { name: 'Đặt lại bộ lọc' }).click();
  await expect(page.locator('[data-users-total]')).toHaveText(motGiaTri('SELECT count(*) FROM users') + ' người dùng');
  await expect(page.getByLabel('Tên hoặc email')).toHaveValue('');
  await expect(page.getByLabel('Vai trò')).toHaveValue('');
});

test('TC-USR-47 Không có người dùng phù hợp', async ({ page }) => {
  await page.goto('/admin/users');
  await taiXong(page);
  await page.getByLabel('Tên hoặc email').fill('khongconguoinay');
  await page.getByRole('button', { name: 'Tìm kiếm' }).click();
  await expect(page.getByText('Không tìm thấy người dùng phù hợp.')).toBeVisible();
});

test('TC-USR-48 Xem chi tiết người dùng', async ({ page }) => {
  const dong = await timNguoiDung(page, USER01);
  await dong.getByRole('button', { name: 'Xem' }).click();
  const hop = page.getByRole('dialog', { name: 'Chi tiết người dùng' });
  for (const [o, chu] of [['displayName', 'Người dùng 01'], ['email', USER01], ['role', 'Người dùng'], ['status', 'Đang hoạt động']]) {
    await expect(hop.locator(`[data-detail="${o}"]`)).toHaveText(chu);
  }
  await expect(hop.locator('[data-detail="createdAt"]')).toHaveText(/\d/);
  await expect(hop.getByRole('img', { name: 'Ảnh đại diện' })).toBeVisible();
  await hop.getByRole('button', { name: 'Đóng', exact: true }).click();
  await expect(hop).toBeHidden();
});

test('TC-USR-49 Mở Sửa thông tin từ chi tiết', async ({ page }) => {
  const dong = await timNguoiDung(page, USER02);
  await dong.getByRole('button', { name: 'Xem' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Sửa thông tin' }).click();
  const form = page.getByRole('dialog', { name: 'Sửa thông tin người dùng' });
  await expect(form.getByLabel('Tên hiển thị')).toHaveValue('Người dùng 02');
  await expect(form.getByLabel('Email')).toHaveValue(USER02);
});

test('TC-USR-50 Hủy form thêm người dùng', async ({ page }) => {
  const truoc = motGiaTri('SELECT count(*) FROM users');
  await page.goto('/admin/users');
  await page.getByRole('button', { name: '+ Thêm người dùng' }).click();
  const form = page.getByRole('dialog', { name: 'Thêm người dùng' });
  await form.getByLabel('Tên hiển thị').fill('Không lưu');
  await form.getByRole('button', { name: 'Hủy' }).click();
  await expect(form).toBeHidden();
  await page.getByRole('button', { name: '+ Thêm người dùng' }).click();
  await expect(form.getByLabel('Tên hiển thị')).toHaveValue(''); // mở lại thì form trống
  expect(motGiaTri('SELECT count(*) FROM users')).toBe(truoc);
});

test('TC-USR-51 Lỗi trùng email hiện trong form và giữ dữ liệu', async ({ page }) => {
  await page.goto('/admin/users');
  await page.getByRole('button', { name: '+ Thêm người dùng' }).click();
  const form = page.getByRole('dialog', { name: 'Thêm người dùng' });
  await form.getByLabel('Tên hiển thị').fill('Trùng email');
  await form.getByLabel('Email').fill(USER01);
  await form.getByLabel('Mật khẩu').fill(MK_THU);
  await form.getByRole('button', { name: 'Thêm người dùng' }).click();
  await expect(form.getByRole('alert')).toContainText('Email đã được sử dụng');
  await expect(form.getByLabel('Tên hiển thị')).toHaveValue('Trùng email');
  await expect(form.getByLabel('Email')).toHaveValue(USER01);
});

test('TC-USR-52 Tên người dùng chứa thẻ HTML', async ({ page }) => {
  const ten = '<img src=x onerror=alert(1)>';
  let coHopThoai = false;
  page.on('dialog', async d => { coHopThoai = true; await d.dismiss(); });
  await themNguoiDung(page, ten, 'tc.usr52@vnwildlife.test', MK_THU);
  const dong = await timNguoiDung(page, 'tc.usr52@vnwildlife.test');
  await expect(dong.locator('.users-name')).toHaveText(ten); // hiện thành chữ, không thành thẻ
  expect(coHopThoai).toBe(false);
});

test('TC-USR-53 Chi tiết người dùng có nút khóa tài khoản', async ({ page }) => {
  const dong = await timNguoiDung(page, USER01);
  await dong.getByRole('button', { name: 'Xem' }).click();
  // SRS 5.1: hộp chi tiết có "Sửa thông tin" và "Khóa tài khoản" (hoặc mở khóa).
  await expect(page.getByRole('dialog', { name: 'Chi tiết người dùng' }).getByRole('button', { name: 'Khóa tài khoản' })).toBeVisible();
});

test('TC-LCK-13 Hủy hộp xác nhận khóa', async ({ page }) => {
  const dong = await timNguoiDung(page, USER01);
  await dong.getByRole('button', { name: 'Khóa tài khoản' }).click();
  const hop = page.getByRole('dialog', { name: 'Khóa tài khoản' });
  await expect(hop).toContainText(USER01);
  await hop.getByRole('button', { name: 'Hủy' }).click();
  await expect(hop).toBeHidden();
  await expect(dong.locator('.users-state')).toHaveText('Đang hoạt động');
  expect(motGiaTri(`SELECT status FROM users WHERE email = '${USER01}'`)).toBe('ACTIVE');
});

test('TC-LCK-14 Nút khóa của tài khoản đang đăng nhập bị tắt', async ({ page }) => {
  await page.goto('/admin/users');
  await page.getByLabel('Mỗi trang').selectOption('100');
  const dong = page.locator(DS).filter({ hasText: 'Tài khoản của bạn' });
  await expect(dong).toHaveCount(1);
  await expect(dong.locator('td.users-email')).toHaveText('admin@vnwildlife.test');
  await expect(dong.getByRole('button', { name: /^Khóa tài khoản/ })).toBeDisabled();
});
