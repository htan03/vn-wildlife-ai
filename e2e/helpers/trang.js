// Các thao tác trên trang quản trị được dùng lại ở nhiều ca.
const { expect } = require('@playwright/test');
const { ADMIN, matKhau } = require('./du-lieu');

async function dienDangNhap(page, email, mk) {
  await page.goto('/admin/login');
  await page.getByLabel('Email quản trị').fill(email);
  await page.getByLabel('Mật khẩu', { exact: true }).fill(mk);
  await page.getByRole('button', { name: 'Đăng nhập' }).click();
}

async function dangNhapAdmin(page, email = ADMIN) {
  await dienDangNhap(page, email, matKhau(email));
  await expect(page).toHaveURL(/\/admin\/dashboard$/);
}

// Bấm duyệt trên trang chi tiết. Không truyền tên loài thì giữ loài AI dự đoán.
async function bamDuyet(page, id, tenLoai) {
  await page.goto('/admin/submissions/' + id);
  if (tenLoai) await page.getByLabel('Loài xác nhận').selectOption({ label: tenLoai });
  await page.getByRole('button', { name: 'Duyệt đóng góp' }).click();
}

async function bamTuChoi(page, id, lyDo) {
  await page.goto('/admin/submissions/' + id);
  await page.getByLabel(/^Lý do/).fill(lyDo);
  await page.getByRole('button', { name: 'Từ chối đóng góp' }).click();
}

// Mở trang Người dùng và tìm theo từ khóa, trả về dòng có email cần tìm.
async function timNguoiDung(page, email) {
  await page.goto('/admin/users');
  await expect(page.locator('[data-users-loading]')).toBeHidden();
  await page.getByLabel('Tên hoặc email').fill(email);
  await page.getByRole('button', { name: 'Tìm kiếm' }).click();
  const dong = page.locator('[data-users-body] tr').filter({ hasText: email.toLowerCase() });
  await expect(page.locator('[data-users-body] tr')).toHaveCount(1);
  await expect(dong).toBeVisible();
  return dong;
}

// Thay ảnh nền OpenStreetMap bằng ô trống, để kết quả không phụ thuộc máy chủ bản đồ bên ngoài.
const O_TRONG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==', 'base64');
const dungNenTrong = page =>
  page.route('https://tile.openstreetmap.org/**', r => r.fulfill({ contentType: 'image/png', body: O_TRONG }));

// Tìm chữ, nút, ô nhập, ảnh lòi ra khỏi khung chứa nó (ô bảng, hộp thoại, khung bản đồ, nội dung trang).
// vung: bộ chọn CSS của phần cần xem. Trả về danh sách mô tả; danh sách rỗng là đạt.
const timTran = (page, vung = 'body') => page.evaluate(v => {
  const goc = document.querySelector(v), kq = new Set();
  if (!goc) return ['Không thấy phần cần xem: ' + v]; // trang lỗi thì không được tính là đạt
  if (document.documentElement.scrollWidth > innerWidth + 1)
    kq.add(`Cả trang bị cuộn ngang: rộng ${document.documentElement.scrollWidth} px, màn hình ${innerWidth} px`);
  const KHUNG = 'td, dd, dialog, .leaflet-popup-content, header, .panel, main';
  const xet = (phanTu, hop, ten) => {
    const khung = phanTu.closest(KHUNG);
    if (!khung || !hop.width || !phanTu.checkVisibility() || phanTu.closest('.sr-only, .skip-link, th, option')) return;
    const phai = khung.getBoundingClientRect().right;
    if (hop.right > phai + 1) kq.add(`"${ten.trim().slice(0, 20)}" lòi khỏi <${khung.tagName.toLowerCase()}> ${Math.round(hop.right - phai)} px`);
  };
  const w = document.createTreeWalker(goc, NodeFilter.SHOW_TEXT);
  while (w.nextNode()) if (w.currentNode.data.trim()) {
    const phanTu = w.currentNode.parentElement;
    const r = document.createRange(); r.selectNodeContents(w.currentNode);
    const hopChu = r.getBoundingClientRect();
    const rutGon = phanTu.closest('.list-ellipsis');
    const biCat = rutGon && getComputedStyle(rutGon).overflowX === 'hidden';
    const hop = biCat ? rutGon.getBoundingClientRect() : hopChu;
    xet(phanTu, hop, w.currentNode.data);
  }
  goc.querySelectorAll('button, a.button, select, input, textarea, img').forEach(e => e.closest('.leaflet-tile-pane') || xet(e, e.getBoundingClientRect(), e.textContent || e.id || e.tagName));
  return [...kq];
}, vung);

module.exports = { timTran, dungNenTrong, dienDangNhap, dangNhapAdmin, bamDuyet, bamTuChoi, timNguoiDung };
