// REQ-26, REQ-27: thêm, sửa, ẩn, hiện loài và ảnh bìa.
const { test, expect } = require('@playwright/test');
const fs = require('fs');
const path = require('path');
const { sql, motGiaTri, napLaiDuLieu, GOC } = require('../helpers/db');
const { anh, anhNho } = require('../helpers/du-lieu');
const { dangNhapAdmin } = require('../helpers/trang');

const KHAC = 'Loài kiểm thử Khác';
const ID_KHAC = '00000000-0000-4000-b000-000000000003';
const DA_LUU = 'Đã lưu thông tin động vật.';
// Thư mục ảnh bìa của backend kiểm thử (đặt trong chay-backend-test.ps1).
const THU_MUC_BIA = process.env.THU_MUC_BIA || path.join(GOC, 'postman/uploads-test/species-covers');

const luu = page => page.getByRole('button', { name: 'Lưu thông tin' }).click();
const muc = (page, ten) => page.locator('dt', { hasText: new RegExp(`^${ten}$`) }).locator('xpath=following-sibling::dd');
const khoaAnh = () => motGiaTri(`SELECT cover_image_key FROM species WHERE id = '${ID_KHAC}'`);

async function moFormThem(page, ten) {
  await page.goto('/admin/species');
  await page.getByRole('link', { name: '+ Thêm mục Wiki' }).click();
  await page.getByLabel('Tên tiếng Việt chính').fill(ten);
}

// Mở trang chi tiết của loài vừa thêm.
async function moLai(page, ten) {
  await page.goto('/admin/species?keyword=' + encodeURIComponent(ten));
  await page.getByRole('row', { name: ten }).getByRole('link', { name: 'Xem' }).click();
  await expect(page.getByRole('heading', { level: 1 })).toHaveText(ten);
}

// Đổi ảnh bìa bằng form sửa của Loài kiểm thử Khác.
async function luuAnhBia(page, tep) {
  await page.goto(`/admin/species/${ID_KHAC}/edit`);
  await page.getByLabel('Ảnh đại diện').setInputFiles(tep);
}

async function doiHienThi(page, nut) {
  await page.goto('/admin/species?keyword=' + encodeURIComponent(KHAC));
  const dong = page.getByRole('row', { name: KHAC });
  await dong.getByRole('button', { name: nut }).click();
  await page.getByRole('dialog').getByRole('button', { name: nut }).click();
  return dong;
}

const khachTimThay = async request =>
  (await (await request.get('/api/species', { params: { keyword: KHAC } })).text()).includes(KHAC);

test.beforeEach(async ({ page }) => {
  napLaiDuLieu();
  await dangNhapAdmin(page);
});

test('TC-SPC-01 Thêm loài chỉ với tên bắt buộc', async ({ page }) => {
  await moFormThem(page, 'Loài kiểm thử 01');
  await luu(page);
  await expect(page.getByText(DA_LUU)).toBeVisible();
  await moLai(page, 'Loài kiểm thử 01');
  await expect(muc(page, 'Quyền công bố vị trí')).toHaveText('Chỉ quản trị viên');
  await expect(page.getByRole('button', { name: 'Ngừng hiển thị' })).toBeVisible(); // nghĩa là đang hoạt động
  expect(sql("SELECT animal_group, location_visibility, active FROM species WHERE display_name = 'Loài kiểm thử 01'"))
    .toEqual([['UNKNOWN', 'ADMIN_ONLY', 't']]);
});

test('TC-SPC-08 Dòng trống trong ô tên địa phương bị bỏ qua', async ({ page }) => {
  await moFormThem(page, 'Loài kiểm thử 08');
  await page.getByLabel('Tên địa phương / tên gọi khác').fill('Trút\n\nXuyên sơn giáp');
  await luu(page);
  await expect(page.getByText(DA_LUU)).toBeVisible();
  await moLai(page, 'Loài kiểm thử 08');
  await expect(page.locator('dt', { hasText: 'Tên gọi khác' }).locator('xpath=following-sibling::dd').locator('li'))
    .toHaveText(['Trút', 'Xuyên sơn giáp']);
});

test('TC-SPC-16 URL tham khảo dùng ftp', async ({ page }) => {
  await moFormThem(page, 'Loài kiểm thử 16');
  await page.getByLabel('URL tham khảo').fill('ftp://a.vn');
  await luu(page);
  await expect(page.getByRole('alert').filter({ hasText: 'Nguồn tham khảo phải là URL http/https đầy đủ, không chứa thông tin đăng nhập' })).toBeVisible();
  await expect(page.getByLabel('Tên tiếng Việt chính')).toHaveValue('Loài kiểm thử 16');
  await expect(page.getByLabel('URL tham khảo')).toHaveValue('ftp://a.vn');
});

test('TC-SPC-22 Bài Wiki chứa script được làm sạch', async ({ page, request }) => {
  let coHopThoai = false;
  page.on('dialog', async d => { coHopThoai = true; await d.dismiss(); });
  await moFormThem(page, 'Loài kiểm thử 22');
  // Trình soạn thảo tự bỏ thẻ lạ, nên gửi thẳng form để kiểm tra máy chủ cũng lọc.
  await page.locator('[data-species-form]').evaluate(form => {
    form.elements.descriptionHtml.value = '<p onclick="alert(1)">An toàn</p><script>alert(1)</script>';
    HTMLFormElement.prototype.submit.call(form); // không chạy sự kiện submit của trang
  });
  await expect(page.getByText(DA_LUU)).toBeVisible();
  await moLai(page, 'Loài kiểm thử 22');
  const bai = page.locator('.species-wiki');
  await expect(bai).toHaveText('An toàn');
  await bai.getByText('An toàn').click();
  expect(await bai.innerHTML()).not.toMatch(/<script|onclick/i);
  const id = motGiaTri("SELECT id FROM species WHERE display_name = 'Loài kiểm thử 22'");
  const noiDung = (await (await request.get('/api/species/' + id)).json()).descriptionHtml;
  expect(noiDung).toContain('An toàn');
  expect(noiDung).not.toMatch(/<script|onclick/i);
  expect(coHopThoai).toBe(false);
});

test('TC-SPC-23 Nhiều ô sai được báo cùng lúc, giữ dữ liệu đã nhập', async ({ page }) => {
  await moFormThem(page, '');
  await page.getByLabel('URL tham khảo').fill('ftp://a.vn');
  await page.getByLabel('Môi trường sống').fill('Rừng');
  // Tắt kiểm tra có sẵn của trình duyệt (required) để xem máy chủ báo lỗi.
  await page.locator('[data-species-form]').evaluate(form => { form.noValidate = true; });
  await luu(page);
  const loi = page.getByRole('alert').filter({ hasText: 'Thông tin chưa hợp lệ. Vui lòng kiểm tra các trường bên dưới.' });
  await expect(loi).toBeVisible();
  await expect(loi.locator('li')).toHaveCount(2);
  await expect(page.getByLabel('Môi trường sống')).toHaveValue('Rừng');
});

test('TC-SPC-24 Sửa loài', async ({ page, request }) => {
  await page.goto('/admin/species?keyword=' + encodeURIComponent(KHAC));
  await page.getByRole('row', { name: KHAC }).getByRole('link', { name: 'Sửa' }).click();
  await page.getByLabel('Môi trường sống').fill('Rừng ngập mặn');
  await luu(page);
  await expect(page.getByText(DA_LUU)).toBeVisible();
  expect((await (await request.get('/api/species/' + ID_KHAC)).json()).habitat).toBe('Rừng ngập mặn');
});

test('TC-SPC-25 Lọc loài ngừng hiển thị', async ({ page }) => {
  sql(`UPDATE species SET active = FALSE WHERE id = '${ID_KHAC}'`);
  const tong = Number(motGiaTri('SELECT count(*) FROM species WHERE NOT active'));
  await page.goto('/admin/species');
  await page.getByLabel('Trạng thái', { exact: true }).selectOption({ label: 'Ngừng hiển thị' });
  await page.getByRole('button', { name: 'Tìm kiếm' }).click();
  await expect(page.locator('.panel-count')).toHaveText(`${tong} mục`);
  await expect(page.locator('.species-badge')).toHaveText(Array(Math.min(tong, 20)).fill('Ngừng hiển thị'));
  await expect(page.getByText(KHAC)).toBeVisible();
});

test('TC-SPC-26 Không có loài phù hợp', async ({ page }) => {
  await page.goto('/admin/species');
  await page.getByLabel('Tên hoặc mã lớp').fill('khongcoloainay');
  await page.getByRole('button', { name: 'Tìm kiếm' }).click();
  await expect(page.getByText('Không có mục động vật phù hợp.')).toBeVisible();
});

test('TC-SPC-27 Thay ảnh bìa', async ({ page }) => {
  await luuAnhBia(page, { name: 'cu.jpg', mimeType: 'image/jpeg', buffer: anhNho() });
  await luu(page);
  await expect(page.getByText(DA_LUU)).toBeVisible();
  const cu = khoaAnh();
  expect(fs.existsSync(path.join(THU_MUC_BIA, cu))).toBe(true);

  await luuAnhBia(page, anh('ok_1MB.jpg'));
  await luu(page);
  await expect(page.getByText(DA_LUU)).toBeVisible();
  const moi = khoaAnh();
  expect(moi).not.toBe(cu);
  await page.goto('/admin/species/' + ID_KHAC);
  const bia = page.locator('.species-detail-cover');
  await expect(bia).toHaveAttribute('src', new RegExp(moi));
  await expect.poll(() => bia.evaluate(i => i.naturalWidth)).toBeGreaterThan(0); // ảnh mở được
  expect(fs.existsSync(path.join(THU_MUC_BIA, moi))).toBe(true);
  expect(fs.existsSync(path.join(THU_MUC_BIA, cu))).toBe(false);
});

test('TC-SPC-28 Thông tin đúng nhưng ảnh bìa sai', async ({ page }) => {
  await luuAnhBia(page, { name: 'cu.jpg', mimeType: 'image/jpeg', buffer: anhNho() });
  await luu(page);
  await expect(page.getByText(DA_LUU)).toBeVisible();
  const cu = khoaAnh();
  await luuAnhBia(page, anh('text_as.jpg'));
  await page.getByLabel('Môi trường sống').fill('Rừng tre');
  await luu(page);
  await expect(page.getByRole('alert').filter({ hasText: /Thông tin đã lưu nhưng ảnh chưa được cập nhật\. .+/ })).toBeVisible();
  expect(motGiaTri(`SELECT habitat FROM species WHERE id = '${ID_KHAC}'`)).toBe('Rừng tre');
  expect(khoaAnh()).toBe(cu);
});

test('TC-SPC-31 Ngừng hiển thị loài', async ({ page, request }) => {
  expect(await khachTimThay(request)).toBe(true);
  const dong = await doiHienThi(page, 'Ngừng hiển thị');
  await expect(dong.locator('.species-badge')).toHaveText('Ngừng hiển thị');
  expect(await khachTimThay(request)).toBe(false);
});

test('TC-SPC-32 Kích hoạt lại loài', async ({ page, request }) => {
  sql(`UPDATE species SET active = FALSE WHERE id = '${ID_KHAC}'`);
  expect(await khachTimThay(request)).toBe(false);
  const dong = await doiHienThi(page, 'Kích hoạt lại');
  await expect(dong.locator('.species-badge')).toHaveText('Đang hoạt động');
  expect(await khachTimThay(request)).toBe(true);
});

const locLoai = async (page, { tu, nhom, trangThai }) => {
  await page.goto('/admin/species');
  if (tu) await page.getByLabel('Tên hoặc mã lớp').fill(tu);
  if (nhom) await page.getByLabel('Nhóm động vật').selectOption({ label: nhom });
  if (trangThai) await page.getByLabel('Trạng thái', { exact: true }).selectOption({ label: trangThai });
  await page.getByRole('button', { name: 'Tìm kiếm' }).click();
};
const tenLoai = page => page.locator('.species-name');

test('TC-SPC-61 Lọc danh mục theo nhóm động vật', async ({ page }) => {
  await locLoai(page, { nhom: 'Bò sát' });
  const dung = Number(motGiaTri("SELECT count(*) FROM species WHERE animal_group = 'REPTILE'"));
  await expect(page.locator('.panel-count')).toHaveText(`${dung} mục`);
  await expect(page.locator('.species-group')).toHaveText(Array(dung).fill('Bò sát'));
});

test('TC-SPC-62 Kết hợp từ khóa, nhóm và trạng thái', async ({ page }) => {
  sql(`UPDATE species SET active = FALSE WHERE id = '${ID_KHAC}'`);
  await locLoai(page, { tu: 'loài kiểm thử', nhom: 'Bò sát', trangThai: 'Ngừng hiển thị' });
  await expect(tenLoai(page)).toHaveText([KHAC]);
});

test('TC-SPC-63 Chuyển trang danh mục giữ bộ lọc', async ({ page }) => {
  await locLoai(page, { trangThai: 'Đang hoạt động' });
  await page.getByLabel('Mỗi trang').selectOption('10');
  await expect(tenLoai(page)).toHaveCount(10);
  const trang1 = await tenLoai(page).allTextContents();
  await page.getByRole('link', { name: 'Sau', exact: true }).click();
  await expect(page.getByText(/^Trang 2 \//)).toBeVisible();
  await expect(page.getByLabel('Trạng thái', { exact: true }).locator('option:checked')).toHaveText('Đang hoạt động');
  expect((await tenLoai(page).allTextContents()).some(t => trang1.includes(t))).toBe(false);
  await page.getByRole('link', { name: 'Trước', exact: true }).click();
  await expect(tenLoai(page)).toHaveText(trang1);
});

test('TC-SPC-64 Đặt lại bộ lọc danh mục', async ({ page }) => {
  await locLoai(page, { tu: 'tê tê', trangThai: 'Đang hoạt động' });
  await expect(tenLoai(page)).toHaveText(['Tê tê Java']);
  await page.getByLabel('Đặt lại bộ lọc').click();
  await expect(page.locator('.panel-count')).toHaveText(motGiaTri('SELECT count(*) FROM species') + ' mục');
  await expect(page.getByLabel('Tên hoặc mã lớp')).toHaveValue('');
});

test('TC-SPC-65 Hủy hộp xác nhận ngừng hiển thị', async ({ page }) => {
  await page.goto('/admin/species?keyword=' + encodeURIComponent(KHAC));
  const dong = page.getByRole('row', { name: KHAC });
  await dong.getByRole('button', { name: 'Ngừng hiển thị' }).click();
  const hop = page.getByRole('dialog', { name: 'Xác nhận trạng thái' });
  await expect(hop).toContainText(`Ngừng hiển thị “${KHAC}”?`);
  await hop.getByRole('button', { name: 'Hủy' }).click();
  await expect(hop).toBeHidden();
  expect(motGiaTri(`SELECT active FROM species WHERE id = '${ID_KHAC}'`)).toBe('t');
});

test('TC-SPC-66 Hủy form sửa loài', async ({ page }) => {
  const cu = motGiaTri(`SELECT coalesce(habitat, '') FROM species WHERE id = '${ID_KHAC}'`);
  await page.goto(`/admin/species/${ID_KHAC}/edit`);
  await page.getByLabel('Môi trường sống').fill('Không lưu nội dung này');
  await page.getByRole('link', { name: 'Hủy' }).click();
  await expect(page).toHaveURL(/\/admin\/species$/);
  expect(motGiaTri(`SELECT coalesce(habitat, '') FROM species WHERE id = '${ID_KHAC}'`)).toBe(cu);
});

test('TC-SPC-67 Quản trị viên xem chi tiết loài đang ẩn', async ({ page }) => {
  sql(`UPDATE species SET active = FALSE WHERE id = '${ID_KHAC}'`);
  await page.goto('/admin/species/' + ID_KHAC);
  await expect(page.getByRole('heading', { level: 1 })).toHaveText(KHAC);
  await expect(muc(page, 'Trạng thái')).toHaveText('Ngừng hiển thị');
  await expect(page.getByRole('button', { name: 'Kích hoạt lại' })).toBeVisible();
});

test('TC-SPC-68 Bấm Lưu hai lần liên tiếp chỉ tạo một loài', async ({ page }) => {
  await moFormThem(page, 'Loài kiểm thử 68');
  await page.getByRole('button', { name: 'Lưu thông tin' }).dblclick();
  await expect(page.getByText(DA_LUU)).toBeVisible();
  expect(motGiaTri("SELECT count(*) FROM species WHERE display_name = 'Loài kiểm thử 68'")).toBe('1');
});

test('TC-SPC-69 Tên loài chứa thẻ HTML', async ({ page }) => {
  const ten = 'Loài kiểm thử <b>69</b>';
  await moFormThem(page, ten);
  await luu(page);
  await expect(page.getByRole('heading', { level: 1 })).toHaveText(ten); // hiện thành chữ
  await expect(page.locator('h1 b')).toHaveCount(0);
});

test('TC-SPC-70 Lỗi của form loài hiện cạnh ô sai', async ({ page }) => {
  await moFormThem(page, 'Loài kiểm thử 70');
  await page.getByLabel('Tên khoa học').evaluate(o => o.removeAttribute('maxlength')); // để máy chủ kiểm tra
  await page.getByLabel('Tên khoa học').fill('a'.repeat(256));
  await luu(page);
  await expect(page.getByRole('alert').filter({ hasText: 'Thông tin chưa hợp lệ.' })).toBeVisible();
  // NFR-08: lỗi phải hiện cạnh ô liên quan, không chỉ ở đầu trang.
  const o = page.locator('.species-field', { has: page.locator('#scientificName') });
  await expect(o, 'Ô Tên khoa học phải có câu báo lỗi bên cạnh (NFR-08)').toContainText(/255/);
});
