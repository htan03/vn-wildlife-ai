// REQ-29: trang Tổng quan.
const { test, expect } = require('@playwright/test');
const { sql, motGiaTri, napLaiDuLieu, xoaDongGop } = require('../helpers/db');
const { USER01, tokenApp, guiDongGop } = require('../helpers/du-lieu');
const { dangNhapAdmin, bamDuyet } = require('../helpers/trang');

let token;
test.beforeAll(async ({ playwright, baseURL }) => {
  napLaiDuLieu();
  const api = await playwright.request.newContext({ baseURL });
  token = await tokenApp(api, USER01);
  await api.dispose();
});
test.beforeEach(async ({ page }) => {
  xoaDongGop();
  await dangNhapAdmin(page);
});
const dongHienThi = page => page.locator('[data-submission-row]:visible');

test('TC-DAS-01 Bốn thẻ số liệu khớp database', async ({ page, request }) => {
  await guiDongGop(request, token);
  await guiDongGop(request, token);
  await bamDuyet(page, await guiDongGop(request, token));
  await expect(page.getByText('Đã duyệt đóng góp.')).toBeVisible();
  // Ẩn một loài để kiểm tra thẻ Mục động vật tính cả loài đang ẩn.
  sql("UPDATE species SET active = FALSE WHERE display_name = 'Loài kiểm thử Khác'");
  await page.goto('/admin/dashboard');
  const the = ten => page.locator(`[data-stat="${ten}"]`);
  await expect(the('pendingCount')).toHaveText(motGiaTri("SELECT count(*) FROM submissions WHERE status = 'PENDING_REVIEW'"));
  await expect(the('approvedCount')).toHaveText(motGiaTri("SELECT count(*) FROM submissions WHERE status = 'APPROVED'"));
  await expect(the('taxonCount')).toHaveText(motGiaTri('SELECT count(*) FROM species'));
  await expect(the('userCount')).toHaveText(motGiaTri('SELECT count(*) FROM users'));
});

test('TC-DAS-02 Bảng ghi nhận mới có tối đa 10 dòng', async ({ page, request }) => {
  const ma = [];
  for (let i = 0; i < 12; i++) ma.push(await guiDongGop(request, token));
  await page.goto('/admin/dashboard');
  const link = page.locator('[data-submission-row] a.row-action');
  await expect(link).toHaveCount(10);
  const maTrenBang = await link.evaluateAll(ds => ds.map(a => a.pathname.split('/').pop()));
  expect(maTrenBang).toEqual(ma.reverse().slice(0, 10)); // mới gửi nhất ở trên
  await link.first().click();
  await expect(page).toHaveURL(new RegExp(ma[0] + '$'));
});

test('TC-DAS-03 Không có đóng góp chờ duyệt', async ({ page }) => {
  await page.goto('/admin/dashboard');
  await expect(page.getByRole('heading', { name: 'Không có đóng góp chờ duyệt' })).toBeVisible();
  await expect(page.locator('[data-submission-row]')).toHaveCount(0);
});

for (const [ma, ten, loai, diem, conLai] of [
  ['TC-DAS-04', 'Lọc Cần chú ý giữ điểm dưới 0,80', 'Soc_Bung_Do', 0.79, 1],
  ['TC-DAS-05', 'Lọc Cần chú ý bỏ điểm 0,80 của loài thường', 'Soc_Bung_Do', 0.80, 0],
  ['TC-DAS-06', 'Lọc Cần chú ý giữ loài nhạy cảm', 'Te_Te_Java', 0.95, 1]
]) {
  test(`${ma} ${ten}`, async ({ page, request }) => {
    await guiDongGop(request, token, { loai, diem });
    await page.goto('/admin/dashboard');
    await expect(dongHienThi(page)).toHaveCount(1);
    await page.getByRole('button', { name: 'Cần chú ý' }).click();
    await expect(dongHienThi(page)).toHaveCount(conLai);
  });
}

test('TC-DAS-07 Tìm nhanh trong bảng ghi nhận mới', async ({ page, request }) => {
  for (const loai of ['Soc_Bung_Do', 'Te_Te_Java', 'Soc_Bung_Do', 'Cheo_Cheo']) await guiDongGop(request, token, { loai });
  await page.goto('/admin/dashboard');
  await expect(dongHienThi(page)).toHaveCount(4);
  await page.getByLabel('Tìm trong các đóng góp đang hiển thị').fill('Sóc bụng đỏ');
  await expect(dongHienThi(page)).toHaveCount(2);
  for (const dong of await dongHienThi(page).all()) await expect(dong).toContainText('Sóc bụng đỏ');
});

test('TC-DAS-08 Tìm nhanh theo mã đóng góp', async ({ page, request }) => {
  await guiDongGop(request, token);
  const id = await guiDongGop(request, token);
  await page.goto('/admin/dashboard');
  await page.getByLabel('Tìm trong các đóng góp đang hiển thị').fill(id);
  await expect(dongHienThi(page)).toHaveCount(1);
  await expect(dongHienThi(page).locator(`a[href$="${id}"]`).first()).toBeVisible();
});

test('TC-DAS-09 Tìm nhanh không có kết quả', async ({ page, request }) => {
  await guiDongGop(request, token);
  await page.goto('/admin/dashboard');
  await page.getByLabel('Tìm trong các đóng góp đang hiển thị').fill('khongcoloainay');
  await expect(dongHienThi(page)).toHaveCount(0);
  await expect(page.locator('[data-empty-search]')).toBeVisible();
});

test('TC-DAS-10 Bấm lại Tất cả sau khi lọc Cần chú ý', async ({ page, request }) => {
  await guiDongGop(request, token, { diem: 0.95 });
  await guiDongGop(request, token, { diem: 0.75 });
  await page.goto('/admin/dashboard');
  await page.getByRole('button', { name: 'Cần chú ý' }).click();
  await expect(dongHienThi(page)).toHaveCount(1);
  await page.getByRole('button', { name: 'Tất cả' }).click();
  await expect(dongHienThi(page)).toHaveCount(2);
});

// Loài nhạy cảm: mức bảo tồn VU, EN, CR, EW, EX hoặc vị trí chỉ quản trị viên được xem.
for (const [ma, ten, muc, quyen] of [
  ['TC-DAS-11', 'Lọc Cần chú ý giữ loài chỉ quản trị viên xem vị trí', 'LC', 'ADMIN_ONLY'],
  ['TC-DAS-12', 'Lọc Cần chú ý giữ loài mức VU dù công khai vị trí', 'VU', 'PUBLIC']
]) {
  test(`${ma} ${ten}`, async ({ page, request }) => {
    sql(`UPDATE species SET conservation_status = '${muc}', location_visibility = '${quyen}' WHERE model_class_code = 'Cheo_Cheo'`);
    try {
      await guiDongGop(request, token, { loai: 'Cheo_Cheo', diem: 0.95 });
      await page.goto('/admin/dashboard');
      await page.getByRole('button', { name: 'Cần chú ý' }).click();
      await expect(dongHienThi(page)).toHaveCount(1);
    } finally {
      sql("UPDATE species SET conservation_status = 'UNKNOWN', location_visibility = 'ADMIN_ONLY' WHERE model_class_code = 'Cheo_Cheo'");
    }
  });
}
