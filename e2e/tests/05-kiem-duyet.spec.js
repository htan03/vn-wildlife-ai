// REQ-17, REQ-18: hàng chờ, chi tiết, duyệt và từ chối đóng góp.
const { test, expect } = require('@playwright/test');
const { sql, motGiaTri, napLaiDuLieu, xoaDongGop } = require('../helpers/db');
const { USER01, USER02, tokenApp, guiDongGop, anhKhacNhau } = require('../helpers/du-lieu');
const { dangNhapAdmin, bamDuyet, bamTuChoi } = require('../helpers/trang');

const DA_DUYET = 'Đã duyệt đóng góp.';
const trangThai = id => motGiaTri(`SELECT status FROM submissions WHERE id = '${id}'`);
const o = (page, ten) => page.locator('dt', { hasText: new RegExp(`^${ten}$`) }).locator('xpath=following-sibling::dd');
let token1, token2;

test.beforeAll(async ({ playwright, baseURL }) => {
  napLaiDuLieu();
  const api = await playwright.request.newContext({ baseURL });
  token1 = await tokenApp(api, USER01);
  token2 = await tokenApp(api, USER02);
  await api.dispose();
});
test.beforeEach(async ({ page }) => {
  xoaDongGop();
  await dangNhapAdmin(page);
});

test('TC-REV-01 Hàng chờ mới gửi nhất ở trên', async ({ page, request }) => {
  await bamDuyet(page, await guiDongGop(request, token1));
  await bamTuChoi(page, await guiDongGop(request, token1), 'Ảnh quá mờ');
  const ma = [];
  for (let i = 0; i < 22; i++) ma.push(await guiDongGop(request, token1));
  await page.goto('/admin/submissions');
  await expect(page.locator('.panel-count')).toHaveText('22 đóng góp');
  const link = page.getByRole('link', { name: 'Xem chi tiết' });
  await expect(link).toHaveCount(20);
  expect(await link.evaluateAll(ds => ds.map(a => a.pathname.split('/').pop()))).toEqual(ma.reverse().slice(0, 20));
});

test('TC-REV-02 Số trang lớn hơn trang cuối', async ({ page, request }) => {
  for (let i = 0; i < 22; i++) await guiDongGop(request, token1);
  await page.goto('/admin/submissions?page=999');
  await expect(page.getByText('Trang 2 / 2')).toBeVisible();
  await expect(page.getByRole('link', { name: 'Xem chi tiết' })).toHaveCount(2);
});

test('TC-REV-03 Hàng chờ trống', async ({ page }) => {
  await page.goto('/admin/submissions');
  await expect(page.getByText('Chưa có đóng góp đang chờ xem xét.')).toBeVisible();
});

test('TC-REV-04 Chi tiết đóng góp có vị trí', async ({ page, request }) => {
  const id = await guiDongGop(request, token1, { viTri: [10.762, 106.66] });
  await page.goto('/admin/submissions');
  await page.getByRole('link', { name: 'Xem chi tiết' }).click();
  await expect(page.getByText('Dự đoán AI — chưa xác nhận')).toBeVisible();
  await expect.poll(() => page.locator('.submission-photo').evaluate(i => i.naturalWidth)).toBeGreaterThan(0);
  await expect(o(page, 'Người gửi')).toHaveText('Người dùng 01');
  await expect(o(page, 'Email')).toHaveText(USER01);
  await expect(o(page, 'Loài AI dự đoán')).toHaveText('Sóc bụng đỏ');
  await expect(o(page, 'Confidence tham khảo')).toHaveText(/^91[.,]0%$/);
  await expect(o(page, 'Phiên bản mô hình')).toHaveText('yolov8n-v3');
  await expect(o(page, 'Thời điểm chụp')).not.toBeEmpty();
  await expect(o(page, 'Thời điểm gửi lên server')).not.toBeEmpty();
  await expect(o(page, 'Vĩ độ')).toHaveText('10.762');
  await expect(o(page, 'Kinh độ')).toHaveText('106.66');
  await expect(o(page, 'Độ chính xác GPS')).toHaveText('12.5 m');
  await expect(o(page, 'Thời điểm lấy vị trí')).not.toBeEmpty();
  // REQ-17 yêu cầu hiện mã đóng góp trên trang.
  await expect(page.locator('main'), 'Trang chi tiết phải hiện mã đóng góp (REQ-17)').toContainText(id);
});

test('TC-REV-05 Chi tiết đóng góp không có vị trí', async ({ page, request }) => {
  await page.goto('/admin/submissions/' + await guiDongGop(request, token1));
  await expect(page.getByText('Đóng góp không kèm vị trí GPS.')).toBeVisible();
});

test('TC-REV-07 Duyệt giữ loài AI dự đoán', async ({ page, request }) => {
  const id = await guiDongGop(request, token1);
  await page.goto('/admin/submissions/' + id);
  await expect(page.getByLabel('Loài xác nhận').locator('option:checked')).toHaveText('Sóc bụng đỏ');
  await page.getByRole('button', { name: 'Duyệt đóng góp' }).click();
  await expect(page.getByText(DA_DUYET)).toBeVisible();
  await expect(page).toHaveURL(/\/admin\/submissions$/);
  await expect(page.locator(`a[href$="${id}"]`)).toHaveCount(0);
});

test('TC-REV-08 Duyệt và đổi sang loài khác', async ({ page, request }) => {
  await bamDuyet(page, await guiDongGop(request, token1, { loai: 'Cheo_Cheo' }), 'Khỉ đuôi dài');
  await page.getByRole('link', { name: 'Đã duyệt', exact: true }).click();
  const dong = page.locator('.submission-table tbody tr');
  await expect(dong).toHaveCount(1);
  await expect(dong).toContainText('Loài xác nhận: Khỉ đuôi dài');
  await expect(dong.locator('td').nth(2)).toContainText('Cheo cheo'); // cột loài AI dự đoán
});

test('TC-REV-12 Lý do từ chối 4 ký tự', async ({ page, request }) => {
  const id = await guiDongGop(request, token1);
  await bamTuChoi(page, id, '  abcd  ');
  await expect(page.getByRole('alert')).toHaveText('Vui lòng nhập lý do từ chối (5 đến 500 ký tự)');
  expect(trangThai(id)).toBe('PENDING_REVIEW');
});

test('TC-REV-13 Lý do từ chối 5 ký tự', async ({ page, request }) => {
  await bamTuChoi(page, await guiDongGop(request, token1), 'abcde');
  await expect(page.getByText('Đã từ chối đóng góp.')).toBeVisible();
  const thongBao = await (await request.get('/api/me/notifications', { headers: token1 })).text();
  expect(thongBao).toContain('Lý do: abcde');
});

test('TC-REV-16 Duyệt trùng cùng người, cùng ảnh, cùng loài', async ({ page, request }) => {
  const tep = anhKhacNhau();
  await bamDuyet(page, await guiDongGop(request, token1, { tep }));
  await expect(page.getByText(DA_DUYET)).toBeVisible();
  const muc2 = await guiDongGop(request, token1, { tep });
  await bamDuyet(page, muc2);
  await expect(page.getByRole('alert')).toHaveText('Ảnh này đã có ghi nhận được duyệt cho loài đã chọn');
  await expect(page.getByLabel(/^Lý do/)).toHaveValue('Trùng ghi nhận cùng ảnh và loài');
  expect(trangThai(muc2)).toBe('PENDING_REVIEW');
});

test('TC-REV-17 Duyệt cùng ảnh nhưng khác loài', async ({ page, request }) => {
  const tep = anhKhacNhau();
  await bamDuyet(page, await guiDongGop(request, token1, { tep }));
  await expect(page.getByText(DA_DUYET)).toBeVisible();
  const muc3 = await guiDongGop(request, token1, { tep });
  await bamDuyet(page, muc3, 'Tê tê Java');
  await expect(page.getByText(DA_DUYET)).toBeVisible();
  expect(trangThai(muc3)).toBe('APPROVED');
  const nhatKy = await (await request.get('/api/me/diary', { headers: token1 })).json();
  expect(nhatKy.totalElements).toBe(2);
});

test('TC-REV-18 Duyệt cùng ảnh, cùng loài nhưng khác người gửi', async ({ page, request }) => {
  const tep = anhKhacNhau();
  await bamDuyet(page, await guiDongGop(request, token1, { tep }));
  await expect(page.getByText(DA_DUYET)).toBeVisible();
  const cuaUser02 = await guiDongGop(request, token2, { tep });
  await bamDuyet(page, cuaUser02);
  await expect(page.getByText(DA_DUYET)).toBeVisible();
  expect(trangThai(cuaUser02)).toBe('APPROVED');
});

test('TC-REV-26 Duyệt đóng góp của tài khoản đã bị khóa', async ({ page, request }) => {
  const id = await guiDongGop(request, token2);
  sql(`UPDATE users SET status = 'BLOCKED' WHERE email = '${USER02}'`);
  try {
    await bamDuyet(page, id);
    await expect(page.getByText(DA_DUYET)).toBeVisible();
    expect(trangThai(id)).toBe('APPROVED');
  } finally {
    sql(`UPDATE users SET status = 'ACTIVE' WHERE email = '${USER02}'`);
  }
});

const DONG = '.submission-table tbody tr';

test('TC-REV-35 Tab Đã từ chối hiện lý do và người duyệt', async ({ page, request }) => {
  await bamTuChoi(page, await guiDongGop(request, token1), 'Ảnh quá mờ');
  await page.getByRole('link', { name: 'Đã từ chối', exact: true }).click();
  await expect(page.locator(DONG)).toHaveCount(1);
  await expect(page.locator(DONG)).toContainText('Lý do: Ảnh quá mờ');
  await expect(page.locator(DONG)).toContainText('Bởi Quản trị viên');
});

test('TC-REV-36 Chuyển trang giữ đúng tab', async ({ page, request }) => {
  for (let i = 0; i < 3; i++) await guiDongGop(request, token1);
  // Đổi thẳng trong database để có ba mục ở tab Đã từ chối.
  sql(`UPDATE submissions SET status = 'REJECTED', rejection_reason = 'Ảnh quá mờ', reviewed_at = now(),
       reviewed_by = (SELECT id FROM users WHERE email = 'admin@vnwildlife.test')`);
  await page.goto('/admin/submissions?status=REJECTED&size=2');
  await expect(page.locator(DONG)).toHaveCount(2);
  await page.getByRole('link', { name: 'Sau', exact: true }).click();
  await expect(page.getByText('Trang 2 / 2')).toBeVisible();
  await expect(page.getByRole('link', { name: 'Đã từ chối', exact: true })).toHaveAttribute('aria-current', 'page');
  await expect(page.locator(DONG)).toHaveCount(1);
  await page.getByRole('link', { name: 'Trước', exact: true }).click();
  await expect(page.locator(DONG)).toHaveCount(2);
});

test('TC-REV-37 Đóng góp đã quyết định không còn nút duyệt', async ({ page, request }) => {
  const id = await guiDongGop(request, token1);
  await bamDuyet(page, id);
  await expect(page.getByText(DA_DUYET)).toBeVisible();
  await page.goto('/admin/submissions/' + id);
  await expect(o(page, 'Trạng thái')).toHaveText('Đã duyệt');
  await expect(o(page, 'Người quyết định')).toHaveText('Quản trị viên');
  await expect(page.getByRole('button', { name: 'Duyệt đóng góp' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Từ chối đóng góp' })).toHaveCount(0);
  await page.getByRole('link', { name: 'Về danh sách' }).click();
  await expect(page).toHaveURL(/status=APPROVED/);
});

test('TC-REV-38 Xem chi tiết không làm đổi trạng thái', async ({ page, request }) => {
  const id = await guiDongGop(request, token1);
  await page.goto('/admin/submissions/' + id);
  await page.reload();
  expect(trangThai(id)).toBe('PENDING_REVIEW');
  expect(motGiaTri('SELECT count(*) FROM notifications')).toBe('0');
});

test('TC-REV-39 Chưa chọn loài xác nhận', async ({ page, request }) => {
  const id = await guiDongGop(request, token1);
  await page.goto('/admin/submissions/' + id);
  await page.getByLabel('Loài xác nhận').selectOption({ label: '-- Chọn loài --' });
  await page.getByRole('button', { name: 'Duyệt đóng góp' }).click();
  await expect(page.getByLabel('Loài xác nhận')).toBeFocused(); // trình duyệt chặn gửi form
  expect(trangThai(id)).toBe('PENDING_REVIEW');
});

test('TC-REV-40 Bỏ trống lý do từ chối', async ({ page, request }) => {
  const id = await guiDongGop(request, token1);
  await page.goto('/admin/submissions/' + id);
  await page.getByRole('button', { name: 'Từ chối đóng góp' }).click();
  await expect(page.getByLabel(/^Lý do/)).toBeFocused();
  expect(trangThai(id)).toBe('PENDING_REVIEW');
});

test('TC-REV-41 Loài đang ẩn không có trong ô Loài xác nhận', async ({ page, request }) => {
  const id = await guiDongGop(request, token1);
  sql("UPDATE species SET active = FALSE WHERE display_name = 'Loài kiểm thử Khác'");
  try {
    await page.goto('/admin/submissions/' + id);
    const ten = await page.getByLabel('Loài xác nhận').locator('option').allTextContents();
    expect(ten).toContain('Sóc bụng đỏ');
    expect(ten).not.toContain('Loài kiểm thử Khác');
  } finally {
    sql("UPDATE species SET active = TRUE WHERE display_name = 'Loài kiểm thử Khác'");
  }
});

test('TC-REV-42 Lý do từ chối chứa thẻ HTML', async ({ page, request }) => {
  let coHopThoai = false;
  page.on('dialog', async d => { coHopThoai = true; await d.dismiss(); });
  await bamTuChoi(page, await guiDongGop(request, token1), '<script>alert(1)</script>');
  await page.goto('/admin/submissions?status=REJECTED');
  await expect(page.locator(DONG)).toContainText('Lý do: <script>alert(1)</script>');
  expect(coHopThoai).toBe(false);
});
