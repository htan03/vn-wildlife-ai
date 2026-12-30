// NFR-01: 20 người dùng đồng thời gửi đóng góp kèm ảnh khoảng 2 MB, tổng 100 lượt
import http from 'k6/http';
import { check } from 'k6';
import { Counter } from 'k6/metrics';

const BASE = __ENV.BASE || 'http://127.0.0.1:8090';
const photo = open('./photo_2MB.jpg', 'b');
const loi5xx = new Counter('loi_5xx');

export const options = {
  scenarios: {
    gui_anh: { executor: 'shared-iterations', vus: 20, iterations: __ENV.NHAP ? 20 : 100, maxDuration: '3m' },
  },
  thresholds: {
    'http_req_duration{api:gui_anh}': ['p(95)<=3000'],
    'http_req_failed{api:gui_anh}': ['rate==0'],
    loi_5xx: ['count==0'],
    checks: ['rate==1'],
  },
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'max', 'count'],
};

// UUID v4 mới cho mỗi lượt, vì trùng mã thì máy chủ trả lại đóng góp cũ
const uuid = () => 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, c => {
  const r = Math.random() * 16 | 0;
  return (c === 'x' ? r : (r & 0x3 | 0x8)).toString(16);
});

// Đăng nhập một lần, JWT dùng được 15 phút
export function setup() {
  const r = http.post(`${BASE}/api/auth/login`,
    JSON.stringify({ email: 'k6.1@vnwildlife.test', password: __ENV.K6_PASSWORD }),
    { headers: { 'Content-Type': 'application/json' } });
  if (r.status !== 200) throw new Error(`Đăng nhập không được, mã HTTP ${r.status}`);
  return r.json('accessToken');
}

export default function (token) {
  const metadata = JSON.stringify({
    clientSubmissionId: uuid(), capturedAt: new Date().toISOString(),
    modelVersion: 'V3', modelClassCode: 'Ran_Luc', confidence: 0.85,
  });
  const body = {
    metadata: http.file(metadata, 'metadata.json', 'application/json'),
    image: http.file(photo, 'photo.jpg', 'image/jpeg'),
  };
  const r = http.post(`${BASE}/api/submissions`, body,
    { headers: { Authorization: `Bearer ${token}` }, tags: { api: 'gui_anh', name: 'POST /api/submissions' } });
  loi5xx.add(r.status >= 500 ? 1 : 0);
  if (r.status !== 201) console.error(`Mã HTTP ${r.status}`);
  check(r, { 'gửi đóng góp mới trả về 201': x => x.status === 201 });
}
