// Gọi API quản trị và API gửi đóng góp với dữ liệu tùy ý (dùng cho các ca biên).
const zlib = require('zlib');
const { randomUUID } = require('crypto');
const { ADMIN, matKhau, anhKhacNhau } = require('./du-lieu');

// Đăng nhập trang quản trị bằng HTTP, trả về hàm gọi API có sẵn mã CSRF.
async function phienAdmin(request) {
  const layCsrf = html => html.match(/name="_csrf"[^>]*?(?:value|content)="([^"]+)"/)[1];
  const trangLogin = await (await request.get('/admin/login')).text();
  await request.post('/admin/login', { form: { email: ADMIN, password: matKhau(ADMIN), _csrf: layCsrf(trangLogin) } });
  const csrf = layCsrf(await (await request.get('/admin/users')).text());
  return {
    goi: (method, url, data) => request.fetch(url, { method, data, headers: { 'X-CSRF-TOKEN': csrf } }),
    guiForm: (url, form) => request.post(url, { form: { ...form, _csrf: csrf } }),
    guiAnhBia: (url, buffer, name = 'anh.jpg', mimeType = 'image/jpeg') =>
      request.post(url, { headers: { 'X-CSRF-TOKEN': csrf }, multipart: { file: { name, mimeType, buffer } } })
  };
}

const metadataDung = () => ({ clientSubmissionId: randomUUID(), capturedAt: new Date(Date.now() - 3600_000).toISOString(),
  modelVersion: 'yolov8n-v3', modelClassCode: 'Soc_Bung_Do', confidence: 0.85 });
const viTriDung = () => ({ latitude: 10.762, longitude: 106.66, accuracyMeters: 12.5, recordedAt: new Date(Date.now() - 3600_000).toISOString() });

// Gửi thẳng metadata tùy ý. Trường có giá trị undefined sẽ không được gửi.
function guiThang(request, token, metadata, tep = anhKhacNhau(), name = 'anh.jpg', mimeType = 'image/jpeg') {
  const multipart = {};
  if (metadata !== null) {
    const chu = typeof metadata === 'string' ? metadata : JSON.stringify(metadata);
    multipart.metadata = { name: 'metadata.json', mimeType: 'application/json', buffer: Buffer.from(chu) };
  }
  if (tep) multipart.image = { name, mimeType, buffer: tep };
  return request.post('/api/submissions', { headers: token, multipart });
}

// Tạo ảnh PNG xám, một màu, đúng kích thước cần thử.
function taoPng(rong, cao) {
  const bang = Array.from({ length: 256 }, (_, n) => { for (let k = 0; k < 8; k++) n = n & 1 ? 0xedb88320 ^ (n >>> 1) : n >>> 1; return n >>> 0; });
  const crc = b => { let c = 0xffffffff; for (const x of b) c = bang[(c ^ x) & 255] ^ (c >>> 8); return (c ^ 0xffffffff) >>> 0; };
  const khoi = (ten, d) => {
    const than = Buffer.concat([Buffer.from(ten), d]);
    const dau = Buffer.alloc(4); dau.writeUInt32BE(d.length);
    const cuoi = Buffer.alloc(4); cuoi.writeUInt32BE(crc(than));
    return Buffer.concat([dau, than, cuoi]);
  };
  const h = Buffer.alloc(13); h.writeUInt32BE(rong, 0); h.writeUInt32BE(cao, 4); h[8] = 8;
  return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), khoi('IHDR', h),
    khoi('IDAT', zlib.deflateSync(Buffer.alloc((rong + 1) * cao))), khoi('IEND', Buffer.alloc(0))]);
}
const GIF = Buffer.from('R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7', 'base64');

// Ảnh JPEG có thông tin GPS trong EXIF hay không (thẻ 0x8825).
function coGps(b) {
  const i = b.indexOf(Buffer.from('Exif\0\0', 'latin1'));
  if (i < 0) return false;
  const t = b.subarray(i + 6), le = t.toString('latin1', 0, 2) === 'II';
  const u16 = v => le ? t.readUInt16LE(v) : t.readUInt16BE(v), u32 = v => le ? t.readUInt32LE(v) : t.readUInt32BE(v);
  const ifd = u32(4);
  return Array.from({ length: u16(ifd) }, (_, n) => u16(ifd + 2 + 12 * n)).includes(0x8825);
}

module.exports = { coGps, phienAdmin, metadataDung, viTriDung, guiThang, taoPng, GIF };
