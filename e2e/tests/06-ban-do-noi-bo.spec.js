// REQ-28: bản đồ nội bộ. Cần có mạng vì trang tải thư viện Leaflet từ unpkg.com.
const { test, expect } = require('@playwright/test');
const { napLaiDuLieu, xoaDongGop } = require('../helpers/db');
const { USER01, tokenApp, guiDongGop } = require('../helpers/du-lieu');
const { dangNhapAdmin, bamDuyet, bamTuChoi, dungNenTrong } = require('../helpers/trang');

const DIEM = '#observationMap path.leaflet-interactive';
let token;

test.beforeAll(async ({ playwright, baseURL }) => {
  napLaiDuLieu();
  const api = await playwright.request.newContext({ baseURL });
  token = await tokenApp(api, USER01);
  await api.dispose();
});
test.beforeEach(async ({ page }) => {
  xoaDongGop();
  await dungNenTrong(page);
  await dangNhapAdmin(page);
});

async function taoDaDuyet(page, request, loai, viTri) {
  const id = await guiDongGop(request, token, { loai, viTri });
  await bamDuyet(page, id);
  await expect(page.getByText('Đã duyệt đóng góp.')).toBeVisible();
  return id;
}

test('TC-AMP-01 Hiện ghi nhận của loài nhạy cảm', async ({ page, request }) => {
  const id = await taoDaDuyet(page, request, 'Te_Te_Java', [11.42, 107.43]);
  const phanHoi = page.waitForResponse(r => r.url().includes('/api/admin/map/observations'));
  await page.goto('/admin/map');
  const [diem] = await (await phanHoi).json();
  expect([diem.latitude, diem.longitude]).toEqual([11.42, 107.43]);
  await expect(page.locator('#mapStatus')).toHaveText('1 ghi nhận');
  await page.locator(DIEM).click();
  const khung = page.locator('.map-popup');
  for (const chu of ['Tê tê Java', 'Mã đóng góp: ' + id, 'Ngày quan sát: ', 'Người gửi: Người dùng 01', 'Độ chính xác GPS: ±12,5 m']) {
    await expect(khung).toContainText(chu);
  }
  await expect(khung.getByRole('link', { name: 'Xem chi tiết đóng góp' })).toHaveAttribute('href', new RegExp(id + '$'));
});

test('TC-AMP-02 Đóng góp bị từ chối không hiện', async ({ page, request }) => {
  await bamTuChoi(page, await guiDongGop(request, token, { viTri: [11.42, 107.43] }), 'Ảnh quá mờ');
  await expect(page.getByText('Đã từ chối đóng góp.')).toBeVisible();
  await page.goto('/admin/map');
  await expect(page.locator('#mapStatus')).toHaveText('Chưa có ghi nhận đã duyệt có vị trí.');
  await expect(page.locator(DIEM)).toHaveCount(0);
});

test('TC-AMP-03 Lọc theo loài xác nhận', async ({ page, request }) => {
  await taoDaDuyet(page, request, 'Te_Te_Java', [11.42, 107.43]);
  await taoDaDuyet(page, request, 'Soc_Bung_Do', [12.5, 108.2]);
  await page.goto('/admin/map');
  await expect(page.locator(DIEM)).toHaveCount(2);
  await page.getByLabel('Loài xác nhận').selectOption({ label: 'Tê tê Java' });
  await expect(page.locator('#mapStatus')).toHaveText('1 ghi nhận');
  await expect(page.locator(DIEM)).toHaveCount(1);
  await page.locator(DIEM).click();
  await expect(page.locator('.map-popup strong')).toHaveText('Tê tê Java');
});

test('TC-AMP-04 Hai ghi nhận trùng vị trí', async ({ page, request }) => {
  const a = await taoDaDuyet(page, request, 'Te_Te_Java', [11.42, 107.43]);
  const b = await taoDaDuyet(page, request, 'Soc_Bung_Do', [11.42, 107.43]);
  for (const id of [a, b]) { // mở lần lượt từng ghi nhận từ cùng một điểm
    await page.goto('/admin/map');
    await expect(page.locator(DIEM)).toHaveCount(1);
    await page.locator(DIEM).click();
    await expect(page.locator('.map-popup article')).toHaveCount(2);
    await page.locator(`.map-popup a[href$="${id}"]`).click();
    await expect(page).toHaveURL(new RegExp(id + '$'));
  }
});

test('TC-AMP-06 Chọn lại Tất cả loài', async ({ page, request }) => {
  await taoDaDuyet(page, request, 'Te_Te_Java', [11.42, 107.43]);
  await taoDaDuyet(page, request, 'Soc_Bung_Do', [12.5, 108.2]);
  await page.goto('/admin/map');
  await expect(page.locator(DIEM)).toHaveCount(2);
  const loc = page.getByLabel('Loài xác nhận');
  await expect(loc.locator('option')).toHaveText(['Tất cả loài', 'Sóc bụng đỏ', 'Tê tê Java']); // chỉ loài có điểm
  await loc.selectOption({ label: 'Sóc bụng đỏ' });
  await expect(page.locator(DIEM)).toHaveCount(1);
  await loc.selectOption({ label: 'Tất cả loài' });
  await expect(page.locator(DIEM)).toHaveCount(2);
});

test('TC-AMP-07 Đóng góp chờ duyệt không hiện', async ({ page, request }) => {
  await guiDongGop(request, token, { viTri: [11.42, 107.43] });
  await page.goto('/admin/map');
  await expect(page.locator('#mapStatus')).toHaveText('Chưa có ghi nhận đã duyệt có vị trí.');
  await expect(page.locator(DIEM)).toHaveCount(0);
});

test('TC-AMP-08 Đóng góp đã duyệt không có vị trí không hiện', async ({ page, request }) => {
  await taoDaDuyet(page, request, 'Soc_Bung_Do', null);
  await page.goto('/admin/map');
  await expect(page.locator('#mapStatus')).toHaveText('Chưa có ghi nhận đã duyệt có vị trí.');
});

test('TC-AMP-09 Mất kết nối khi tải ghi nhận', async ({ page }) => {
  await page.route('**/api/admin/map/observations*', r => r.abort());
  await page.goto('/admin/map');
  await expect(page.locator('#mapStatus')).toHaveText('Không tải được dữ liệu bản đồ. Vui lòng tải lại trang.');
});
