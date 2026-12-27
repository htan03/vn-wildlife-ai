// REQ-23: đăng nhập, đăng xuất trang quản trị.
const { test, expect } = require('@playwright/test');
const { ADMIN, USER01, matKhau } = require('../helpers/du-lieu');
const { dienDangNhap, dangNhapAdmin } = require('../helpers/trang');

const E501 = 'Thông tin đăng nhập không hợp lệ hoặc tài khoản không được phép truy cập.';
const BI_KHOA = 'pw.admin.blocked.an@vnwildlife.test';

test('TC-ADM-01 Quản trị viên đăng nhập đúng', async ({ page }) => {
  await dienDangNhap(page, ADMIN, matKhau(ADMIN));
  await expect(page.getByRole('heading', { name: 'Ghi nhận từ thiên nhiên.' })).toBeVisible();
  await page.getByLabel('Mở tài khoản quản trị').click();
  await expect(page.locator('[data-user-email]')).toHaveText(ADMIN);
});

test('TC-ADM-02 Email quản trị viết hoa, có khoảng trắng', async ({ page }) => {
  await dienDangNhap(page, '  ADMIN@vnwildlife.test  ', matKhau(ADMIN));
  await expect(page).toHaveURL(/\/admin\/dashboard$/);
});

// Bốn ca sai cho cùng một thông báo, nên dùng chung các bước.
for (const [ma, ten, email, mk] of [
  ['TC-ADM-03', 'Quản trị viên nhập sai mật khẩu', ADMIN, 'SaiMatKhau1'],
  ['TC-ADM-04', 'Email quản trị không tồn tại', 'khongco@vnwildlife.test', 'Abc12345'],
  ['TC-ADM-05', 'Tài khoản USER vào trang quản trị', USER01, matKhau(USER01)],
  ['TC-ADM-06', 'Quản trị viên đang bị khóa', BI_KHOA, matKhau(BI_KHOA)]
]) {
  test(`${ma} ${ten}`, async ({ page }) => {
    await dienDangNhap(page, email, mk);
    await expect(page).toHaveURL(/\/admin\/login/);
    await expect(page.getByRole('alert')).toHaveText(E501);
  });
}

test('TC-ADM-07 Đăng xuất rồi bấm Back', async ({ page }) => {
  await dangNhapAdmin(page);
  await page.getByLabel('Mở tài khoản quản trị').click();
  await page.getByRole('button', { name: 'Đăng xuất' }).click();
  await expect(page.getByText('Bạn đã đăng xuất an toàn.')).toBeVisible();
  await page.goBack();
  await expect(page.getByRole('heading', { name: 'Ghi nhận từ thiên nhiên.' })).toBeHidden();
  await page.reload();
  await expect(page).toHaveURL(/\/admin\/login/);
});

test('TC-ADM-08 Mở trang quản trị khi chưa đăng nhập', async ({ page }) => {
  await page.goto('/admin/dashboard');
  await expect(page).toHaveURL(/\/admin\/login/);
});

test('TC-ADM-14 Bỏ trống ô đăng nhập', async ({ page }) => {
  await page.goto('/admin/login');
  await page.getByRole('button', { name: 'Đăng nhập' }).click();
  // Trình duyệt chặn gửi form và đưa con trỏ về ô trống đầu tiên.
  await expect(page.getByLabel('Email quản trị')).toBeFocused();
  await page.getByLabel('Email quản trị').fill(ADMIN);
  await page.getByRole('button', { name: 'Đăng nhập' }).click();
  await expect(page.getByLabel('Mật khẩu', { exact: true })).toBeFocused();
  await expect(page).toHaveURL(/\/admin\/login$/);
});

test('TC-ADM-15 Hiện và ẩn mật khẩu quản trị', async ({ page }) => {
  await page.goto('/admin/login');
  const o = page.getByLabel('Mật khẩu', { exact: true });
  await o.fill('Abc12345');
  await expect(o).toHaveAttribute('type', 'password');
  await page.getByRole('button', { name: 'Hiện mật khẩu' }).click();
  await expect(o).toHaveAttribute('type', 'text');
  await page.getByRole('button', { name: 'Ẩn mật khẩu' }).click();
  await expect(o).toHaveAttribute('type', 'password');
});

test('TC-ADM-16 Mở từng trang quản trị khi chưa đăng nhập', async ({ page }) => {
  for (const duongDan of ['submissions', 'species', 'species/new', 'users', 'map']) {
    await page.goto('/admin/' + duongDan);
    await expect(page, duongDan).toHaveURL(/\/admin\/login/);
  }
});

test('TC-ADM-17 Đăng xuất ở một trình duyệt không ảnh hưởng trình duyệt khác', async ({ page, browser }) => {
  const trinhDuyet2 = await browser.newContext();
  const page2 = await trinhDuyet2.newPage();
  await dangNhapAdmin(page);
  await dangNhapAdmin(page2);
  await page.getByLabel('Mở tài khoản quản trị').click();
  await page.getByRole('button', { name: 'Đăng xuất' }).click();
  await expect(page.getByText('Bạn đã đăng xuất an toàn.')).toBeVisible();
  await page2.goto('/admin/users');
  await expect(page2.getByRole('heading', { name: 'Người dùng', exact: true })).toBeVisible();
  await trinhDuyet2.close();
});
