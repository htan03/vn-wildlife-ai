// Các ca nhỏ của từng màn hình: menu, giá trị mặc định, ô chỉ đọc, giới hạn ô nhập, đường dẫn sai.
const { test, expect } = require('@playwright/test');
const { randomUUID } = require('crypto');
const { sql, motGiaTri, napLaiDuLieu, xoaDongGop } = require('../helpers/db');
const { USER01, USER02, anh, tokenApp, guiDongGop } = require('../helpers/du-lieu');
const { dangNhapAdmin, dungNenTrong, timNguoiDung } = require('../helpers/trang');

const ID_KHAC = '00000000-0000-4000-b000-000000000003';
const loiO = o => o.evaluate(e => !e.checkValidity()); // ô đang sai theo kiểm tra của trình duyệt

test.beforeAll(() => napLaiDuLieu());
test.beforeEach(async ({ page }) => { await dungNenTrong(page); await dangNhapAdmin(page); });

// ---------- Menu và Tổng quan ----------
test('TC-ADM-19 Mở năm màn hình bằng menu', async ({ page }) => {
  const menu = page.getByRole('navigation').first();
  for (const [ten, duongDan] of [['Đóng góp', 'submissions'], ['Danh mục động vật', 'species'], ['Người dùng', 'users'], ['Bản đồ nội bộ', 'map'], ['Tổng quan', 'dashboard']]) {
    await menu.getByRole('link', { name: ten }).click();
    await expect(page).toHaveURL(new RegExp(`/admin/${duongDan}$`));
    await expect(menu.locator('[aria-current="page"]')).toHaveCount(1);
    await expect(menu.locator('[aria-current="page"]')).toContainText(ten);
  }
});
test('TC-DAS-15 Mở chi tiết từ bảng ghi nhận mới', async ({ page, request }) => {
  xoaDongGop();
  const id = await guiDongGop(request, await tokenApp(request, USER01));
  await page.goto('/admin/dashboard');
  await page.getByRole('link', { name: 'Sóc bụng đỏ', exact: true }).click();
  await expect(page).toHaveURL(new RegExp(id));
  xoaDongGop();
});

// ---------- Người dùng ----------
async function moFormNguoiDung(page, ten, email, mk) {
  await page.goto('/admin/users');
  await page.getByRole('button', { name: '+ Thêm người dùng' }).click();
  const form = page.getByRole('dialog', { name: 'Thêm người dùng' });
  await form.getByLabel('Tên hiển thị').fill(ten);
  await form.getByLabel('Email').fill(email);
  await form.getByLabel('Mật khẩu').fill(mk);
  await form.getByRole('button', { name: 'Thêm người dùng' }).click();
  return form;
}
for (const [ma, ten, giaTri, o] of [
  ['TC-USR-58', 'Form thêm người dùng để trống tên', ['', 'tc.usr58@vnwildlife.test', 'Abc12345'], 'Tên hiển thị'],
  ['TC-USR-59', 'Form thêm người dùng với email sai định dạng', ['An', 'khong-phai-email', 'Abc12345'], 'Email'],
  ['TC-USR-60', 'Form thêm người dùng với mật khẩu 7 ký tự', ['An', 'tc.usr60@vnwildlife.test', 'Abc1234'], 'Mật khẩu']
]) {
  test(`${ma} ${ten}`, async ({ page }) => {
    const truoc = motGiaTri('SELECT count(*) FROM users');
    const form = await moFormNguoiDung(page, ...giaTri);
    await expect(form).toBeVisible();
    expect(await loiO(form.getByLabel(o))).toBe(true);
    await expect(form.getByLabel(o)).toBeFocused();
    expect(motGiaTri('SELECT count(*) FROM users')).toBe(truoc);
  });
}
test('TC-USR-61 Ô tên người dùng không nhận ký tự thứ 101', async ({ page }) => {
  await page.goto('/admin/users');
  await page.getByRole('button', { name: '+ Thêm người dùng' }).click();
  const o = page.getByRole('dialog').getByLabel('Tên hiển thị');
  await o.pressSequentially('a'.repeat(101));
  await expect(o).toHaveValue('a'.repeat(100));
});
test('TC-USR-62 Form sửa người dùng không có ô mật khẩu, vai trò, trạng thái', async ({ page }) => {
  await (await timNguoiDung(page, USER02)).getByRole('button', { name: 'Sửa' }).click();
  const form = page.getByRole('dialog', { name: 'Sửa thông tin người dùng' });
  await expect(form.getByLabel('Email')).toBeVisible();
  await expect(form.locator('input:visible, select:visible')).toHaveCount(2); // chỉ có tên và email
});
test('TC-USR-63 Hủy form sửa người dùng', async ({ page }) => {
  await (await timNguoiDung(page, USER02)).getByRole('button', { name: 'Sửa' }).click();
  const form = page.getByRole('dialog', { name: 'Sửa thông tin người dùng' });
  await form.getByLabel('Tên hiển thị').fill('Không lưu');
  await form.getByRole('button', { name: 'Hủy' }).click();
  await expect(form).toBeHidden();
  expect(motGiaTri(`SELECT display_name FROM users WHERE email = '${USER02}'`)).toBe('Người dùng 02');
});
test('TC-USR-64 Người dùng chưa có ảnh hiện ảnh mặc định', async ({ page }) => {
  sql(`UPDATE users SET avatar_image_key = NULL WHERE email = '${USER02}'`);
  await (await timNguoiDung(page, USER02)).getByRole('button', { name: 'Xem' }).click();
  const hinh = page.getByRole('dialog', { name: 'Chi tiết người dùng' }).getByRole('img', { name: 'Ảnh đại diện' });
  await expect(hinh).toBeVisible();
  await expect.poll(() => hinh.evaluate(i => i.naturalWidth)).toBeGreaterThan(0); // ảnh tải được, không bị vỡ
});

// ---------- Danh mục động vật ----------
const dong = (page, tu) => page.goto('/admin/species?keyword=' + encodeURIComponent(tu));
test('TC-SPC-80 Danh sách loài hiện đủ cột và nút', async ({ page }) => {
  await dong(page, 'Te_Te_Java');
  await expect(page.locator('.species-table th')).toHaveText(['ẢNH', 'TÊN ĐỘNG VẬT', 'MÃ LỚP MÔ HÌNH', 'BẢO TỒN', 'TRẠNG THÁI', 'THAO TÁC']);
  const d = page.locator('.species-table tbody tr');
  for (const chu of ['Tê tê Java', 'Te_Te_Java', 'CR', 'Đang hoạt động', 'Xem', 'Sửa', 'Ngừng hiển thị']) await expect(d).toContainText(chu);
});
test('TC-SPC-81 Tìm loài theo tên địa phương trên trang quản trị', async ({ page }) => {
  sql(`INSERT INTO species_local_names (species_id, position, local_name) 
       SELECT '${ID_KHAC}', count(*), 'Tên riêng tám mốt' FROM species_local_names WHERE species_id = '${ID_KHAC}'`);
  await dong(page, 'TÊN RIÊNG TÁM');
  await expect(page.locator('.species-name')).toHaveText(['Loài kiểm thử Khác']);
});
for (const [ma, ten, thamSo] of [
  ['TC-SPC-82', 'Trang danh mục với số trang âm', 'page=-1'],
  ['TC-SPC-83', 'Trang danh mục với cỡ trang 101', 'size=101'],
  ['TC-SPC-84', 'Trang danh mục với nhóm ngoài danh sách', 'animalGroup=DINOSAUR']
]) {
  test(`${ma} ${ten}`, async ({ page }) => expect((await page.goto('/admin/species?' + thamSo)).status()).toBe(400));
}
test('TC-SPC-85 Mở trang loài không tồn tại', async ({ page }) => {
  for (const duoi of ['', '/edit']) expect((await page.goto(`/admin/species/${randomUUID()}${duoi}`)).status()).toBe(404);
});
test('TC-SPC-86 Giá trị mặc định của form thêm loài', async ({ page }) => {
  await page.goto('/admin/species/new');
  const chon = id => page.locator(`#${id} option:checked`);
  await expect(chon('animalGroup')).toHaveText('Chưa phân loại');
  await expect(chon('conservationStatus')).toHaveText('Chưa chuẩn hóa');
  await expect(chon('dangerStatus')).toHaveText('Chưa chuẩn hóa');
  await expect(chon('locationVisibility')).toHaveText('Chỉ quản trị viên');
  await expect(chon('active')).toHaveText('Đang hoạt động');
});
test('TC-SPC-87 Form có đủ 8 nhóm động vật và 10 mức bảo tồn', async ({ page }) => {
  await page.goto('/admin/species/new');
  await expect(page.locator('#animalGroup option')).toHaveCount(8);
  expect(await page.locator('#conservationStatus option').evaluateAll(ds => ds.map(o => o.value)))
    .toEqual(['UNKNOWN', 'NE', 'DD', 'LC', 'NT', 'VU', 'EN', 'CR', 'EW', 'EX']);
});
test('TC-SPC-88 Ô mã lớp mô hình chỉ đọc', async ({ page }) => {
  await page.goto('/admin/species/new');
  await expect(page.locator('#modelClassCode')).not.toBeEditable();
  await page.goto('/admin/species/' + motGiaTri("SELECT id FROM species WHERE model_class_code = 'Te_Te_Java'") + '/edit');
  await expect(page.locator('#modelClassCode')).toHaveValue('Te_Te_Java');
  await expect(page.locator('#modelClassCode')).not.toBeEditable();
});
test('TC-SPC-89 Form thêm loài để trống tên', async ({ page }) => {
  const truoc = motGiaTri('SELECT count(*) FROM species');
  await page.goto('/admin/species/new');
  await page.getByRole('button', { name: 'Lưu thông tin' }).click();
  await expect(page.getByLabel('Tên tiếng Việt chính')).toBeFocused();
  expect(motGiaTri('SELECT count(*) FROM species')).toBe(truoc);
});
test('TC-SPC-90 Ô tên loài không nhận ký tự thứ 151', async ({ page }) => {
  await page.goto('/admin/species/new');
  const o = page.getByLabel('Tên tiếng Việt chính');
  await o.pressSequentially('a'.repeat(151));
  await expect(o).toHaveValue('a'.repeat(150));
});
test('TC-SPC-91 Form lưu ảnh bìa đúng 5 MB', async ({ page }) => {
  await page.goto('/admin/species/new');
  await page.getByLabel('Tên tiếng Việt chính').fill('Loài kiểm thử 91');
  await page.locator('#coverImage').setInputFiles(anh('exact_5MB.jpg'));
  await page.getByRole('button', { name: 'Lưu thông tin' }).click();
  await expect(page.getByText('Đã lưu thông tin động vật.')).toBeVisible();
  expect(motGiaTri("SELECT cover_image_key IS NOT NULL FROM species WHERE display_name = 'Loài kiểm thử 91'")).toBe('t');
});
test('TC-SPC-92 Form chặn ảnh bìa 5 MB cộng 1 byte', async ({ page }) => {
  await page.goto('/admin/species/new');
  await page.getByLabel('Tên tiếng Việt chính').fill('Loài kiểm thử 92');
  await page.locator('#coverImage').setInputFiles(anh('over_5MB.jpg'));
  await page.getByRole('button', { name: 'Lưu thông tin' }).click();
  await expect(page.getByText('Vui lòng chọn ảnh JPG/PNG không vượt quá 5 MB.')).toBeVisible();
  await expect(page.getByLabel('Tên tiếng Việt chính')).toHaveValue('Loài kiểm thử 92');
});
test('TC-SPC-93 Trang chi tiết hiện bài Wiki và hướng dẫn an toàn', async ({ page }) => {
  sql(`UPDATE species SET description_html = '<p>Bài thử 93</p>', safety_advice = 'Giữ khoảng cách', danger_status = 'YES' WHERE id = '${ID_KHAC}'`);
  await page.goto('/admin/species/' + ID_KHAC);
  await expect(page.locator('.species-wiki')).toContainText('Bài thử 93');
  await expect(page.locator('main')).toContainText('Giữ khoảng cách');
  await page.getByRole('link', { name: 'Về danh sách' }).click();
  await expect(page).toHaveURL(/\/admin\/species$/);
});
test('TC-SPC-94 Ảnh bìa trong danh sách không tải được', async ({ page }) => {
  sql(`UPDATE species SET cover_image_key = '${randomUUID()}.jpg' WHERE id = '${ID_KHAC}'`);
  try {
    await dong(page, 'Loài kiểm thử Khác');
    await expect(page.locator('.species-table tbody tr')).toContainText('Chưa có ảnh');
  } finally { sql(`UPDATE species SET cover_image_key = NULL WHERE id = '${ID_KHAC}'`); }
});

// ---------- Đóng góp ----------
test('TC-REV-51 Mở trang đóng góp không tồn tại', async ({ page }) =>
  expect((await page.goto('/admin/submissions/' + randomUUID())).status()).toBe(404));
