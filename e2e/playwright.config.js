// Cấu hình Playwright cho trang quản trị VN Wildlife.
const { defineConfig } = require('@playwright/test');

module.exports = defineConfig({
  testDir: './tests',
  workers: 1,             // các ca dùng chung một database nên phải chạy lần lượt
  fullyParallel: false,
  retries: 0,             // không chạy lại ca lỗi, để thấy đúng kết quả
  timeout: 30_000,
  expect: { timeout: 7_000 },
  globalSetup: './helpers/kiem-tra-truoc.js',
  globalTeardown: './helpers/don-dep.js',
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    // Backend chạy cổng khác thì đặt biến DIA_CHI, ví dụ http://127.0.0.1:8090
    baseURL: process.env.DIA_CHI || 'http://127.0.0.1:8080',
    channel: 'chrome',    // Chrome đã cài trên máy
    viewport: { width: 1280, height: 800 },
    locale: 'vi-VN',
    screenshot: 'only-on-failure',
    trace: 'retain-on-failure'
  }
});
