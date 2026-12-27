// Tài khoản, ảnh và hàm tạo dữ liệu dùng chung.
const fs = require('fs');
const path = require('path');
const { randomUUID } = require('crypto');
const { GOC } = require('./db');

// Đọc mật khẩu fixture từ 004_test_data.sql, nên mật khẩu chỉ nằm ở một chỗ.
const FIXTURE = fs.readFileSync(path.join(GOC, 'backend/src/main/resources/db/manual/004_test_data.sql'), 'utf8');
function matKhau(email) {
  const dong = FIXTURE.split('\n').find(d => d.includes(`'${email}'`));
  return dong.match(/@vnwildlife\.test',\s*'([^']+)'/)[1];
}

const ADMIN = 'admin@vnwildlife.test';
const ADMIN2 = 'admin2@vnwildlife.test';
const USER01 = 'user01@vnwildlife.test';
const USER02 = 'user02@vnwildlife.test';

const anh = ten => path.join(GOC, 'postman/img', ten);
const anhNho = () => fs.readFileSync(anh('ok_small.jpg'));

// Mỗi lần gọi trả về một ảnh khác byte: chèn một đoạn ghi chú JPEG (FF FE) sau 2 byte đầu.
function anhKhacNhau() {
  const goc = anhNho();
  const chu = Buffer.from(randomUUID());
  const ghiChu = Buffer.concat([Buffer.from([0xff, 0xfe, 0, chu.length + 2]), chu]);
  return Buffer.concat([goc.subarray(0, 2), ghiChu, goc.subarray(2)]);
}

// Đăng nhập API ứng dụng, trả về header để gọi các API cần token.
async function tokenApp(request, email, mk = matKhau(email)) {
  const res = await request.post('/api/auth/login', { data: { email, password: mk } });
  if (!res.ok()) throw new Error(`Đăng nhập API lỗi ${res.status()}`);
  return { Authorization: 'Bearer ' + (await res.json()).accessToken };
}

// Gửi một đóng góp giống như ứng dụng gửi. Trả về mã đóng góp.
async function guiDongGop(request, token, { loai = 'Soc_Bung_Do', diem = 0.91, viTri = null, tep = anhKhacNhau() } = {}) {
  const luc = new Date(Date.now() - 3600_000).toISOString();
  const metadata = { clientSubmissionId: randomUUID(), capturedAt: luc, modelVersion: 'yolov8n-v3',
    modelClassCode: loai, confidence: diem };
  if (viTri) metadata.location = { latitude: viTri[0], longitude: viTri[1], accuracyMeters: 12.5, recordedAt: luc };
  const res = await request.post('/api/submissions', { headers: token, multipart: {
    metadata: { name: 'metadata.json', mimeType: 'application/json', buffer: Buffer.from(JSON.stringify(metadata)) },
    image: { name: 'anh.jpg', mimeType: 'image/jpeg', buffer: tep }
  } });
  if (res.status() !== 201) throw new Error(`Gửi đóng góp lỗi ${res.status()}: ${await res.text()}`);
  return (await res.json()).id;
}

module.exports = { ADMIN, ADMIN2, USER01, USER02, matKhau, anh, anhNho, anhKhacNhau, tokenApp, guiDongGop };
