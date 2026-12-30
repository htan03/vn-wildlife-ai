// Chữ dài được rút gọn trong danh sách hoặc xuống dòng ở chi tiết,
// không kéo giãn bảng hay đẩy nút ra ngoài. Kiểm tra tại 1280 px và 1920 px (NFR-07).
const { test, expect } = require('@playwright/test');
const { sql, motGiaTri, napLaiDuLieu, traLaiChuGoc, xoaDongGop } = require('../helpers/db');
const { ADMIN, USER01, tokenApp, guiDongGop } = require('../helpers/du-lieu');
const { dangNhapAdmin, dungNenTrong, timTran } = require('../helpers/trang');
const { phienAdmin } = require('../helpers/api');

const A = n => 'A'.repeat(n);
const EMAIL_DAI = `${'a'.repeat(60)}@${'b'.repeat(60)}.${'c'.repeat(60)}.${'d'.repeat(58)}.vn`;
const LOAI = "model_class_code = 'Soc_Bung_Do'";
const ID_USER01 = '00000000-0000-4000-a000-000000000003';
let token, admin, api, idLoai;

const datLoai = gan => sql(`UPDATE species SET ${gan} WHERE ${LOAI}`);
const datNguoi = gan => sql(`UPDATE users SET ${gan} WHERE id = '${ID_USER01}'`);

test.beforeAll(async ({ playwright, baseURL }) => {
  napLaiDuLieu();
  api = await playwright.request.newContext({ baseURL });
  token = await tokenApp(api, USER01);
  admin = await phienAdmin(api);
  idLoai = motGiaTri(`SELECT id FROM species WHERE ${LOAI}`);
});
test.beforeEach(async ({ page }) => {
  xoaDongGop();
  await dungNenTrong(page);
  await dangNhapAdmin(page);
});
test.afterEach(traLaiChuGoc);
test.afterAll(() => api.dispose());

const rongBang = page => page.locator('table').first().evaluate(b => b.offsetWidth);
const KHO = [1280, 1920];

// Bảng: đo độ rộng với chữ ngắn, đổi sang chữ dài rồi đo lại. Cho phép rộng thêm tối đa 10%.
async function kiemTraBang(page, mo, datChuDai) {
  const truoc = {};
  for (const rong of KHO) { await page.setViewportSize({ width: rong, height: 900 }); await mo(); truoc[rong] = await rongBang(page); }
  await datChuDai();
  for (const rong of KHO) {
    await page.setViewportSize({ width: rong, height: 900 });
    await mo();
    expect.soft(await rongBang(page), `Độ rộng bảng ở ${rong} px (chữ ngắn: ${truoc[rong]} px)`).toBeLessThanOrEqual(truoc[rong] * 1.1);
    expect.soft(await timTran(page), `Chữ bị tràn ở ${rong} px`).toEqual([]);
  }
}
async function kiemTraTrang(page, mo, vung) {
  for (const rong of KHO) {
    await page.setViewportSize({ width: rong, height: 900 });
    await mo();
    expect.soft(await timTran(page, vung), `Chữ bị tràn ở ${rong} px`).toEqual([]);
  }
}
const moUrl = (page, url) => async () => { await page.goto(url); await expect(page.locator('main')).toBeVisible(); };
const moNguoiDung = page => async () => {
  await page.goto('/admin/users');
  await expect(page.locator('[data-users-loading]')).toBeHidden();
  await Promise.all([page.waitForResponse(r => r.url().includes('size=100')), page.getByLabel('Mỗi trang').selectOption('100')]);
  await expect(page.locator('[data-users-loading]')).toBeHidden();
};
const dongUser01 = page => page.locator('[data-users-body] tr').filter({ hasText: A(100) });
const duyet = id => admin.guiForm(`/admin/submissions/${id}/approve`, { speciesId: idLoai });
const tuChoi = (id, reason) => admin.guiForm(`/admin/submissions/${id}/reject`, { reason });

// ---------- Thanh đầu trang ----------
test('TC-ADM-18 Tên quản trị viên 100 ký tự trên thanh đầu trang', async ({ page }) => {
  sql(`UPDATE users SET display_name = '${A(100)}' WHERE email = '${ADMIN}'`);
  await page.context().clearCookies();
  await dangNhapAdmin(page);
  for (const trang of ['dashboard', 'submissions', 'species', 'users', 'map']) {
    await kiemTraTrang(page, moUrl(page, '/admin/' + trang), 'header');
  }
});

// ---------- Tổng quan ----------
test('TC-DAS-13 Tên loài 150 ký tự trong bảng ghi nhận mới', async ({ page, request }) => {
  await guiDongGop(request, token);
  await kiemTraBang(page, moUrl(page, '/admin/dashboard'), () => datLoai(`display_name = '${A(150)}'`));
});
test('TC-DAS-14 Tên người gửi 100 ký tự trong bảng ghi nhận mới', async ({ page, request }) => {
  await guiDongGop(request, token);
  await kiemTraBang(page, moUrl(page, '/admin/dashboard'), () => datNguoi(`display_name = '${A(100)}'`));
});

// ---------- Người dùng ----------
test('TC-USR-54 Tên 100 ký tự viết liền trong danh sách người dùng', async ({ page }) =>
  kiemTraBang(page, moNguoiDung(page), () => datNguoi(`display_name = '${A(100)}'`)));
test('TC-USR-55 Email dài viết liền trong danh sách người dùng', async ({ page }) =>
  kiemTraBang(page, moNguoiDung(page), () => datNguoi(`email = '${EMAIL_DAI}'`)));
test('TC-USR-56 Tên và email dài trong hộp chi tiết người dùng', async ({ page }) => {
  datNguoi(`display_name = '${A(100)}', email = '${EMAIL_DAI}'`);
  await kiemTraTrang(page, async () => {
    await moNguoiDung(page)();
    await dongUser01(page).getByRole('button', { name: 'Xem' }).click();
    await expect(page.locator('#userDetails')).toBeVisible();
  }, '#userDetails');
});
test('TC-LCK-15 Tên và email dài trong hộp xác nhận khóa', async ({ page }) => {
  datNguoi(`display_name = '${A(100)}', email = '${EMAIL_DAI}'`);
  await kiemTraTrang(page, async () => {
    await moNguoiDung(page)();
    await dongUser01(page).getByRole('button', { name: /^Khóa tài khoản/ }).click();
    await expect(page.locator('#userStatusConfirm')).toBeVisible();
  }, '#userStatusConfirm');
});

// ---------- Danh mục động vật ----------
const DS_LOAI = '/admin/species?keyword=Soc_Bung_Do';
test('TC-SPC-71 Tên loài 150 ký tự viết liền trong danh sách (TG-2)', async ({ page }) =>
  kiemTraBang(page, moUrl(page, DS_LOAI), () => datLoai(`display_name = '${A(150)}'`)));
test('TC-SPC-72 Tên khoa học 255 ký tự viết liền trong danh sách', async ({ page }) =>
  kiemTraBang(page, moUrl(page, DS_LOAI), () => datLoai(`scientific_name = '${A(255)}'`)));
test('TC-SPC-73 Tên loài 150 ký tự có khoảng trắng trong danh sách', async ({ page }) =>
  kiemTraBang(page, moUrl(page, DS_LOAI), () => datLoai(`display_name = '${'Voọc chà '.repeat(16)}Voọc c'`)));
test('TC-SPC-74 Tên loài 150 ký tự viết liền ở trang chi tiết', async ({ page }) => {
  datLoai(`display_name = '${A(150)}'`);
  await kiemTraTrang(page, moUrl(page, '/admin/species/' + idLoai));
});
test('TC-SPC-75 Tên khoa học 255 ký tự viết liền ở trang chi tiết', async ({ page }) => {
  datLoai(`scientific_name = '${A(255)}'`);
  await kiemTraTrang(page, moUrl(page, '/admin/species/' + idLoai));
});
test('TC-SPC-76 Các ô văn bản và URL dài viết liền ở trang chi tiết', async ({ page }) => {
  const res = await admin.goi('PUT', '/api/admin/species/' + idLoai, { displayName: 'Sóc bụng đỏ', conservationStatus: 'LC', locationVisibility: 'PUBLIC',
    localNames: [A(150)], habitat: A(3000), safetyAdvice: A(3000), conservationSource: A(1000), referenceSources: ['https://a.vn/' + A(2035)] });
  expect(res.status(), await res.text()).toBe(200);
  await kiemTraTrang(page, moUrl(page, '/admin/species/' + idLoai));
});
test('TC-SPC-77 Bài Wiki có chuỗi dài viết liền', async ({ page }) => {
  datLoai(`description_html = '<p>${A(3000)}</p>'`);
  await kiemTraTrang(page, moUrl(page, '/admin/species/' + idLoai));
});
test('TC-SPC-78 Tên loài dài trong hộp xác nhận ngừng hiển thị', async ({ page }) => {
  datLoai(`display_name = '${A(150)}'`);
  await kiemTraTrang(page, async () => {
    await page.goto(DS_LOAI);
    await page.locator('[data-toggle-active]').click();
    await expect(page.locator('dialog[open]')).toBeVisible();
  }, 'dialog[open]');
});

// ---------- Đóng góp ----------
test('TC-REV-43 Tên loài 150 ký tự ở tab Chờ xem xét', async ({ page, request }) => {
  await guiDongGop(request, token);
  await kiemTraBang(page, moUrl(page, '/admin/submissions'), () => datLoai(`display_name = '${A(150)}'`));
});
test('TC-REV-44 Tên và email người gửi dài ở tab Chờ xem xét', async ({ page, request }) => {
  await guiDongGop(request, token);
  await kiemTraBang(page, moUrl(page, '/admin/submissions'), () => datNguoi(`display_name = '${A(100)}', email = '${EMAIL_DAI}'`));
});
test('TC-REV-45 Tên loài 150 ký tự ở tab Đã duyệt', async ({ page, request }) => {
  await duyet(await guiDongGop(request, token));
  await kiemTraBang(page, moUrl(page, '/admin/submissions?status=APPROVED'), () => datLoai(`display_name = '${A(150)}'`));
});
test('TC-REV-46 Lý do 500 ký tự viết liền ở tab Đã từ chối', async ({ page, request }) => {
  const id = await guiDongGop(request, token);
  await tuChoi(id, 'Ảnh quá mờ');
  await kiemTraBang(page, moUrl(page, '/admin/submissions?status=REJECTED'), () => sql(`UPDATE submissions SET rejection_reason = '${A(500)}' WHERE id = '${id}'`));
  const lyDo = page.getByText('Lý do: ' + A(500), { exact: true });
  await expect(lyDo).toHaveCSS('text-overflow', 'ellipsis');
  await expect(lyDo).toHaveAttribute('title', A(500));
  expect(await lyDo.evaluate(el => el.scrollWidth > el.clientWidth)).toBe(true);
});
test('TC-REV-47 Tên loài 150 ký tự ở trang chi tiết đóng góp', async ({ page, request }) => {
  const id = await guiDongGop(request, token);
  datLoai(`display_name = '${A(150)}'`);
  await kiemTraTrang(page, moUrl(page, '/admin/submissions/' + id));
});
test('TC-REV-48 Người gửi và lý do dài ở trang chi tiết đóng góp', async ({ page, request }) => {
  const id = await guiDongGop(request, token);
  await tuChoi(id, A(500));
  datNguoi(`display_name = '${A(100)}', email = '${EMAIL_DAI}'`);
  await kiemTraTrang(page, moUrl(page, '/admin/submissions/' + id));
});
test('TC-REV-49 Tên loài dài trong ô Loài xác nhận', async ({ page, request }) => {
  const id = await guiDongGop(request, token, { loai: 'Cheo_Cheo' });
  datLoai(`display_name = '${A(150)}'`);
  await kiemTraTrang(page, moUrl(page, '/admin/submissions/' + id));
});

// ---------- Bản đồ nội bộ ----------
test('TC-AMP-10 Tên loài 150 ký tự trong khung chi tiết điểm', async ({ page, request }) => {
  await duyet(await guiDongGop(request, token, { viTri: [10.762, 106.66] }));
  datLoai(`display_name = '${A(150)}'`);
  await kiemTraTrang(page, async () => {
    await page.goto('/admin/map');
    await page.locator('#observationMap path.leaflet-interactive').first().click({ force: true });
    await expect(page.locator('.leaflet-popup-content')).toBeVisible();
    await page.waitForTimeout(400); // chờ bản đồ trượt xong
  }, '.leaflet-popup-content');
});
test('TC-AMP-11 Tên loài 150 ký tự trong ô lọc của bản đồ', async ({ page, request }) => {
  await duyet(await guiDongGop(request, token, { viTri: [10.762, 106.66] }));
  datLoai(`display_name = '${A(150)}'`);
  await kiemTraTrang(page, async () => {
    await page.goto('/admin/map');
    await expect(page.getByLabel('Loài xác nhận').locator('option')).toHaveCount(2);
  });
});

// ---------- Nút thao tác ở màn hình 1280 px, dữ liệu bình thường (NFR-07) ----------
async function thayNut(page, nut) {
  const khung = await page.locator('table').first().evaluate(b => b.parentElement.getBoundingClientRect().right);
  const hop = await nut.boundingBox();
  expect(Math.round(hop.x + hop.width), 'Mép phải của nút phải nằm trong khung bảng, không cần cuộn ngang').toBeLessThanOrEqual(Math.round(khung));
}
test('TC-USR-57 Thấy đủ nút thao tác người dùng ở 1280 px', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 900 });
  await page.goto('/admin/users');
  await page.getByLabel('Tên hoặc email').fill(USER01);
  await page.getByRole('button', { name: 'Tìm kiếm' }).click();
  await expect(page.locator('[data-users-body] tr')).toHaveCount(1);
  await thayNut(page, page.locator('[data-users-body]').getByRole('button', { name: /^Khóa tài khoản/ }));
});
test('TC-SPC-79 Thấy đủ nút thao tác loài ở 1280 px', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 900 });
  await page.goto(DS_LOAI);
  await thayNut(page, page.locator('[data-toggle-active]'));
});
test('TC-REV-50 Thấy đủ nút Xem chi tiết ở 1280 px', async ({ page, request }) => {
  await guiDongGop(request, token);
  await page.setViewportSize({ width: 1280, height: 900 });
  await page.goto('/admin/submissions');
  await thayNut(page, page.locator('.submission-table').getByRole('link', { name: 'Xem chi tiết' }));
});
