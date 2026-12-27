// NFR-05, NFR-07: tốc độ và bố cục trên ba trình duyệt, tên của nút biểu tượng.
const { test, expect } = require('@playwright/test');
const { napLaiDuLieu } = require('../helpers/db');
const { dangNhapAdmin, dungNenTrong } = require('../helpers/trang');

// Mỗi trang trong menu và dấu hiệu cho biết nội dung đã hiện.
const TRANG = [
  ['Tổng quan', p => expect(p.locator('[data-stat="userCount"]')).toHaveText(/\d+/)],
  ['Đóng góp', p => expect(p.locator('.submission-table tbody tr').first()).toBeVisible()],
  ['Danh mục động vật', p => expect(p.locator('.species-table tbody tr').first()).toBeVisible()],
  ['Người dùng', p => expect(p.locator('[data-users-body] tr').first()).toBeVisible()],
  ['Bản đồ nội bộ', p => expect(p.locator('#mapStatus')).toHaveText(/ghi nhận/i)]
];

// Tìm nút bị phần tử khác che: điểm giữa nút phải thuộc về chính nút đó.
const nutBiChe = page => page.evaluate(() => {
  const loi = [];
  for (const nut of document.querySelectorAll('button, a.button, summary, nav a, select')) {
    if (!nut.checkVisibility({ visibilityProperty: true })) continue;
    nut.scrollIntoView({ block: 'center', inline: 'center', behavior: 'instant' });
    const k = nut.getBoundingClientRect();
    const tren = document.elementFromPoint(k.x + k.width / 2, k.y + k.height / 2);
    if (!tren || !(nut.contains(tren) || tren.contains(nut))) loi.push(nut.getAttribute('aria-label') || nut.textContent.trim() || nut.className);
  }
  return loi;
});

test.beforeAll(() => napLaiDuLieu());

for (const [ma, ten, loai, channel, rong] of [
  ['TC-NFR-05', 'Chrome', 'chromium', 'chrome', 1280],
  ['TC-NFR-06', 'Chrome', 'chromium', 'chrome', 1920],
  ['TC-NFR-07', 'Edge', 'chromium', 'msedge', 1280],
  ['TC-NFR-08', 'Edge', 'chromium', 'msedge', 1920],
  ['TC-NFR-09', 'Firefox', 'firefox', undefined, 1280],
  ['TC-NFR-10', 'Firefox', 'firefox', undefined, 1920]
]) {
  test(`${ma} Trang quản trị trên ${ten} ${rong} px`, async ({ playwright, baseURL }, testInfo) => {
    test.setTimeout(90_000);
    const trinhDuyet = await playwright[loai].launch({ channel, headless: testInfo.project.use.headless !== false });
    try {
      const page = await trinhDuyet.newPage({ baseURL, viewport: { width: rong, height: 900 }, locale: 'vi-VN' });
      await dungNenTrong(page);
      await dangNhapAdmin(page);
      for (const [muc, daHien] of TRANG) {
        const batDau = Date.now();
        await page.getByRole('navigation').getByRole('link', { name: muc }).first().click();
        await daHien(page);
        const ms = Date.now() - batDau;
        testInfo.annotations.push({ type: muc, description: ms + ' ms' });
        console.log(`    ${ma} ${muc}: ${ms} ms`);
        expect.soft(ms, `${muc} hiện nội dung quá 2 giây`).toBeLessThanOrEqual(2000);
        expect.soft(await nutBiChe(page), `${muc} có nút bị che`).toEqual([]);
        await page.evaluate(() => scrollTo(0, 0));
        await testInfo.attach(`${ten} ${rong} - ${muc}`, { body: await page.screenshot(), contentType: 'image/png' });
      }
    } finally {
      await trinhDuyet.close();
    }
  });
}

test('TC-NFR-14 Nút chỉ có biểu tượng có tên đọc được', async ({ page }) => {
  test.setTimeout(60_000);
  await dangNhapAdmin(page);
  for (const duongDan of ['/admin/users', '/admin/species']) {
    await page.goto(duongDan);
    await expect(page.locator('tbody tr').nth(1)).toBeVisible();
    if (duongDan.endsWith('users')) await expect(page.locator('[data-users-loading]')).toBeHidden();
    // Đánh số các nút không có chữ, rồi dùng phím Tab đi qua để chắc chắn bàn phím tới được.
    const soNut = await page.evaluate(() => [...document.querySelectorAll('button:not([disabled]), a[href], summary')]
      .filter(n => n.checkVisibility({ visibilityProperty: true }) && !n.innerText.trim())
      .map((n, i) => n.setAttribute('data-kiem-tra', i)).length);
    expect(soNut).toBeGreaterThan(0);
    const daQua = new Set();
    for (let i = 0; i < 250 && daQua.size < soNut; i++) {
      await page.keyboard.press('Tab');
      const so = await page.evaluate(() => document.activeElement?.getAttribute('data-kiem-tra'));
      if (so !== null && so !== undefined) daQua.add(so);
    }
    expect(daQua.size, `${duongDan}: phím Tab không tới đủ nút biểu tượng`).toBe(soNut);
    for (const so of daQua) await expect(page.locator(`[data-kiem-tra="${so}"]`)).toHaveAccessibleName(/\S/);
  }
});
